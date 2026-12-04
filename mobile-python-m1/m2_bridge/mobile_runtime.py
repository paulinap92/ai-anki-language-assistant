"""M4 first product slice: delegate generation to the original Python clients."""
from pathlib import Path
import json
import uuid
from src.domain.models import VocabularyCard, GrammarAnalysis
from src.quality import validate_vocabulary_card
from .provider_session import ProviderConfig, ProviderSession


def _json(value):
    return json.dumps(value, ensure_ascii=False)


def _close(session):
    for owner in (session.text, session._tts, session._stt):
        if owner is None:
            continue
        client = getattr(owner, "_client", None)
        close = getattr(client, "close", None)
        if callable(close):
            try:
                close()
            except Exception:
                pass


def _preview(kind, card):
    if kind == "grammar":
        return "\n\n".join(f"{label}\n{value}" for label, value in (
            ("Target", card.target or card.structure), ("Structure", card.structure),
            ("Rule", card.meaning), ("Example", card.sentence),
            ("Explanation", "\n".join(card.breakdown)),
        ) if value)
    fields = (
        ("Word or phrase", card.word_or_phrase), ("Definition", card.definition),
        ("Translation", card.translation), ("Example", card.example),
        ("Example translation", card.example_translation),
        ("Synonyms", ", ".join(card.synonyms)), ("Collocations", ", ".join(card.collocations)),
        ("Grammar", card.grammar_note),
        ("Validation", card.validation_error if not card.is_valid else ""),
        ("Warnings", "\n".join(card.quality_warnings)),
    )
    return "\n\n".join(f"{label}\n{value}" for label, value in fields if value)


def generate(config_json, key, mode, item, language, support, topic=""):
    """Never automatically approve/export. Only invoked by explicit Generate action."""
    if mode not in {"vocabulary", "provided_example", "grammar"}:
        raise ValueError("Unsupported generation mode")
    if not item.strip() or len(item) > 4000 or len(topic) > 1000:
        raise ValueError("Invalid input length")
    cfg = ProviderConfig(api_key=key, **json.loads(config_json))
    session = ProviderSession(cfg)
    try:
        if mode == "grammar":
            card = session.text.generate_grammar_card(
                item, language, topic, explanation_language=support)
            kind = "grammar"
        elif mode == "provided_example":
            card = session.text.generate_sentence_card(item, language, support, topic)
            kind = "vocabulary"
        else:
            card = session.text.generate_card(item, language, support, topic)
            kind = "vocabulary"
        return _json({"kind": kind, "card": card.model_dump(mode="json"),
                      "preview": _preview(kind, card), "source": item,
                      "requires_review": True})
    finally:
        _close(session)


def _drafts(directory):
    path = Path(directory) / "mobile_drafts.json"
    if not path.exists():
        return path, []
    values = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(values, list):
        raise ValueError("Invalid draft file")
    return path, values


def _validate_draft(value):
    kind = value["kind"]
    if kind == "vocabulary":
        card = VocabularyCard.model_validate(value["card"])
    elif kind == "grammar":
        card = GrammarAnalysis.model_validate(value["card"])
    else:
        raise ValueError("Invalid draft kind")
    return kind, card


def save_draft(directory, raw, draft_id=None):
    value = json.loads(raw)
    kind, card = _validate_draft(value)
    path, values = _drafts(directory)
    draft_id = draft_id or uuid.uuid4().hex
    if any(entry["id"] == draft_id for entry in values):
        return draft_id
    values.append({"id": draft_id, "kind": kind, "card": card.model_dump(mode="json"),
                   "source": str(value.get("source", ""))[:4000], "requires_review": True})
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(".tmp")
    temporary.write_text(_json(values), encoding="utf-8")
    temporary.replace(path)
    return draft_id


def list_drafts(directory):
    _, values = _drafts(directory)
    result = []
    for value in values:
        kind, card = _validate_draft(value)
        result.append({"id": value["id"], "kind": kind, "preview": _preview(kind, card),
                       "requires_review": True})
    return _json(result)


def approve_generated(directory, raw):
    """Only invoked after explicit user confirmation; use the existing local library guard."""
    from .local_library import approve
    value = json.loads(raw)
    kind, card = _validate_draft(value)
    return approve(directory, kind, card.model_dump_json())


def approve_saved_draft(directory, draft_id):
    _, values = _drafts(directory)
    for value in values:
        if value["id"] == draft_id:
            return approve_generated(directory, _json(value))
    raise ValueError("Draft not found")
