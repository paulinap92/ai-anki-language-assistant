"""Read-only export planning: existing templates, original validated fields, global duplicate guard."""
import json
from src.domain.models import VocabularyCard, GrammarAnalysis
from src.anki.field_builder import VocabularyFieldBuilder, GrammarFieldBuilder, AUDIO_METADATA_FIELD_NAMES
from src.practice.service import PracticeService, strip_html
from src.quality import normalize_lexical_value
from .local_library import list_cards

VOCAB = PracticeService.VOCABULARY_MODEL
GRAMMAR = PracticeService.GRAMMAR_MODEL
REQUIRED = {
    VOCAB: {"Word", "Language", "Definition", "Example", "PartOfSpeech",
            "Synonyms", "Collocations", "GrammarNote"},
    GRAMMAR: {"Target", "Sentence", "Language", "Meaning", "Structure",
              "Breakdown", "Usage", "ContextExample", "Contrasts", "CommonMistakes"},
}
EMPTY_MEDIA = {"Audio", "ExampleAudio", *AUDIO_METADATA_FIELD_NAMES}


def _identity(note):
    model = note.get("modelName")
    fields = note["fields"]
    def value(name):
        return strip_html(str(fields.get(name, {}).get("value", "")))
    if model == VOCAB:
        target = value("Word")
    elif model == GRAMMAR:
        target = value("Target") or value("Structure") or value("Sentence")
    else:
        return None
    language = value("Language").strip().casefold()
    return model, language, normalize_lexical_value(target)


def plan(directory, ids_json, models_json, existing_json):
    """Plan only, never write to Anki. Unknown language on an existing note blocks duplicates conservatively."""
    ids = json.loads(ids_json)
    if not isinstance(ids, list) or not ids or len(ids) != len(set(ids)):
        raise ValueError("Select unique approved cards")
    local = {n["note"]: n for n in json.loads(list_cards(directory))}
    if any(n not in local for n in ids):
        raise ValueError("Approved card not found")
    models = json.loads(models_json)
    existing = set()
    for note in json.loads(existing_json):
        key = _identity(note)
        if key and key[2]:
            existing.add(key)
    ready, skipped = [], []
    for note_id in ids:
        note = local[note_id]
        kind, payload = note["kind"], note["card"]
        if kind == "vocabulary":
            card = VocabularyCard.model_validate(payload)
            model = VOCAB
            if not card.is_valid:
                raise ValueError("Invalid vocabulary card")
            fields = VocabularyFieldBuilder.build_fields(card)
        elif kind == "grammar":
            card = GrammarAnalysis.model_validate(payload)
            model = GRAMMAR
            if not card.target_is_valid or not card.example_demonstrates_target:
                raise ValueError("Invalid grammar card")
            fields = GrammarFieldBuilder.build_fields(card)
        else:
            raise ValueError("Unsupported card kind")
        for field in EMPTY_MEDIA & fields.keys():
            fields[field] = ""  # media transfer requires a separate gate
        identity = _identity({"modelName": model, "fields": {
            k: {"value": v} for k, v in fields.items()}})
        _, language, target = identity
        if not target:
            raise ValueError("Empty card target")
        label = card.word_or_phrase if kind == "vocabulary" else card.target or card.structure
        if identity in existing or (model, "", target) in existing:
            skipped.append({"id": note_id, "target": label, "reason": "duplicate"})
            continue
        matching = [m for m in models if m["name"] == model]
        if len(matching) != 1:
            skipped.append({"id": note_id, "target": label, "reason": "missing or ambiguous note type"})
            continue
        schema = matching[0]["fields"]
        names = set(schema)
        if (len(names) != len(schema) or not REQUIRED[model] <= names or not names <= fields.keys()
                or (model == VOCAB and not ({"Translation", "TranslationPL"} & names))
                or (model == VOCAB and not ({"ExampleTranslation", "ExamplePL"} & names))):
            skipped.append({"id": note_id, "target": label, "reason": "incompatible note type fields"})
            continue
        ordered = [fields[name] for name in schema]
        if any("\x1f" in v for v in ordered):
            raise ValueError("Unsafe field separator")
        ready.append({"id": note_id, "target": label, "model": model,
                      "model_id": matching[0]["id"], "fields": ordered,
                      "schema": schema})
        existing.add(identity)
    return json.dumps({"ready": ready, "skipped": skipped}, ensure_ascii=False)
