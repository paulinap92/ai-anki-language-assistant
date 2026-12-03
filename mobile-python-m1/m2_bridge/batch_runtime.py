"""Mobile persistent candidate queue. Original prompts and generation; no automatic approval."""
import json
import uuid
from pathlib import Path
from threading import RLock
from src.ai.prompts import build_ocr_candidate_extraction_prompt
from src.quality import normalize_lexical_value
from .local_library import list_cards
from .mobile_runtime import generate, save_draft, _close, _drafts
from .provider_session import ProviderConfig, ProviderSession

_LOCK = RLock()
KINDS = {"vocabulary", "provided_example", "grammar"}


def _dump(v):
    return json.dumps(v, ensure_ascii=False)


def _path(directory):
    return Path(directory) / "mobile_queue.json"


def _read(directory):
    path = _path(directory)
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else []


def _write(directory, rows):
    path = _path(directory)
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".tmp")
    tmp.write_text(_dump(rows), encoding="utf-8")
    tmp.replace(path)


def list_queue(directory):
    with _LOCK:
        return _dump(_read(directory))


def _identity(kind, target, sentence, language):
    return ["grammar" if kind == "grammar" else "vocabulary",
            language.casefold(), normalize_lexical_value(target or sentence)]


def _candidate(kind, target, sentence="", rule="", metadata=None):
    if kind not in KINDS:
        raise ValueError("Invalid candidate type")
    target, sentence, rule = (str(v or "").strip() for v in (target, sentence, rule))
    if not (target or sentence) or max(len(target), len(sentence), len(rule)) > 2000:
        raise ValueError("Invalid candidate text")
    if kind == "vocabulary" and not target:
        raise ValueError("Vocabulary target required")
    if kind == "provided_example" and not sentence:
        raise ValueError("Example sentence required")
    return {"kind": kind, "target": target, "sentence": sentence, "source_rule": rule,
            "metadata": metadata or {}, "requires_review": True}


def manual_candidates(text, kind):
    result = []
    for line in text.splitlines():
        if not line.strip():
            continue
        left, sep, right = line.partition("|")
        if kind == "provided_example" and not sep:
            result.append(_candidate(kind, "", left))
        else:
            result.append(_candidate(kind, left, right))
    return _dump(result)


def extract(config_json, key, text, language, support, mode):
    if not text.strip() or len(text) > 12000:
        raise ValueError("Select at most 12000 characters")
    if mode not in {"Smart vocabulary", "Vocabulary", "Smart grammar import", "Mixed"}:
        raise ValueError("Invalid extraction mode")
    cfg = ProviderConfig(api_key=key, **json.loads(config_json))
    session = ProviderSession(cfg)
    try:
        prompt = build_ocr_candidate_extraction_prompt(text, language, support, mode)
        raw = session.text._generate_text(prompt, workflow="import").strip()
        if raw.startswith("```"):
            raw = raw.removeprefix("```json").removeprefix("```").removesuffix("```").strip()
        payload = json.loads(raw)
        rows = payload.get("candidates") if isinstance(payload, dict) else payload
        if not isinstance(rows, list) or len(rows) > 180:
            raise ValueError("Invalid or oversized candidate response")
        result = []
        for row in rows:
            if not isinstance(row, dict):
                raise ValueError("Invalid candidate")
            kind = str(row.get("type","")).strip().lower().replace(" ","_")
            if mode == "Vocabulary":
                kind = "vocabulary"
            elif mode == "Smart grammar import":
                kind = "grammar"
            elif mode == "Smart vocabulary" and kind == "grammar":
                kind = "vocabulary"
            if kind not in KINDS:
                raise ValueError("Unknown candidate kind")
            target = row.get("target", "")
            sentence = row.get("sentence") or row.get("source_sentence", "")
            rule = row.get("source_rule", "")
            role = row.get("source_role", "")
            if kind == "provided_example" and role in {"heading_label","definition_context","list_item","fragment","exercise","unknown"}:
                kind = "vocabulary"
            if kind == "grammar" and (role == "grammar_rule" or row.get("source_type") == "rule") and row.get("example_origin") != "generated_from_rule":
                rule, sentence = rule or sentence, ""
            result.append(_candidate(kind, target, sentence, rule, row))
        return _dump(result)
    finally:
        _close(session)


def enqueue(directory, candidates_json, language, support, topic=""):
    candidates = json.loads(candidates_json)
    if not isinstance(candidates, list):
        raise ValueError("Invalid selection")
    with _LOCK:
        queue = _read(directory)
        known = {tuple(row["identity"]) for row in queue}
        known.update((n["kind"], n["identity"][1], n["identity"][2])
                     for n in json.loads(list_cards(directory)))
        added = 0
        for item in candidates:
            row = _candidate(item["kind"], item.get("target"), item.get("sentence"),
                             item.get("source_rule"), item.get("metadata"))
            identity = _identity(row["kind"], row["target"], row["sentence"], language)
            if tuple(identity) in known:
                continue
            known.add(tuple(identity))
            queue.append(dict(row, id=uuid.uuid4().hex, identity=identity, language=language,
                              support=support, topic=topic, status="pending", draft_id=""))
            added += 1
        _write(directory, queue)
        return _dump({"added": added, "duplicates": len(candidates)-added})


def remove(directory, row_id):
    with _LOCK:
        rows = _read(directory)
        _write(directory, [row for row in rows if row["id"] != row_id])


def generate_selected(directory, config_json, key, ids_json):
    ids = json.loads(ids_json)
    if not isinstance(ids, list) or not ids or len(ids) != len(set(ids)):
        raise ValueError("Select unique queue rows")
    with _LOCK:
        rows = _read(directory)
        eligible = {row["id"]: row for row in rows if row["status"] in {"pending", "error"}}
        if any(i not in eligible for i in ids):
            raise ValueError("Only pending or failed items may be generated")
        for row_id in ids:
            row = eligible[row_id]
            # Deterministic draft IDs recover a saved result if the process died
            # after the draft write but before the queue checkpoint.
            existing_id = "batch-" + row_id
            _, drafts = _drafts(directory)
            if any(draft["id"] == existing_id for draft in drafts):
                row["draft_id"] = existing_id
                row["status"] = "draft"
                _write(directory, rows)
                continue
            try:
                # A source example is never silently discarded. Use existing
                # provided-example generator for vocabulary pairs.
                kind = row["kind"]
                target, sentence = row["target"], row["sentence"]
                mode = "provided_example" if kind == "vocabulary" and sentence else kind
                source = (target+" | "+sentence) if target and sentence else target or sentence
                topic = row["topic"]
                if row["source_rule"]:
                    topic = (topic+"\nSource rule/context (not an example): "+row["source_rule"])[:1000]
                raw = generate(config_json, key, mode, source, row["language"], row["support"], topic)
                value = json.loads(raw)
                card = value["card"]
                if target and kind != "grammar" and normalize_lexical_value(card["word_or_phrase"]) != normalize_lexical_value(target):
                    raise ValueError("Generated target differs from source")
                if sentence and (card.get("sentence") if kind=="grammar" else card.get("example")) != sentence:
                    raise ValueError("Generated example differs from source; review required")
                row["draft_id"] = save_draft(directory, raw, existing_id)
                row["status"] = "draft"
            except Exception:
                row["status"] = "error"
                _write(directory, rows)
                # Stop on first failure to avoid repeated paid failures.
                break
            _write(directory, rows)
        return _dump(rows)


def generate_one(directory, config_json, key, row_id):
    """Single foreground checkpoint for the Android pause/resume controller."""
    rows = json.loads(generate_selected(directory, config_json, key, _dump([row_id])))
    row = next(r for r in rows if r["id"] == row_id)
    return _dump({"id": row_id, "status": row["status"]})


def pending_ids(directory):
    with _LOCK:
        return _dump([row["id"] for row in _read(directory)
                      if row["status"] in {"pending", "error"}])
