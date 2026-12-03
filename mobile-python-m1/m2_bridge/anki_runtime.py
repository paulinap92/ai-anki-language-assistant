"""Read-only conversion of AnkiDroid provider records into existing learning workflows."""
import json
from src.practice.service import PracticeService, strip_html

SUPPORTED = {PracticeService.VOCABULARY_MODEL, PracticeService.GRAMMAR_MODEL}


def normalize_notes(raw, language):
    notes = json.loads(raw)
    if not isinstance(notes, list):
        raise ValueError("Invalid deck records")
    result = []
    for note in notes:
        fields = note["fields"]
        if not isinstance(fields, dict):
            raise ValueError("Invalid note fields")
        model = note["modelName"]
        if model not in SUPPORTED:
            continue
        def value(name):
            return str(fields.get(name, {}).get("value", ""))
        explicit = strip_html(value("Language") or value("TargetLanguage"))
        if explicit and explicit.casefold() != language.casefold():
            continue
        result.append(dict(note, card={"target_language": language,
                                       "translation": strip_html(value("Translation") or value("TranslationPL"))}))
    return result


def conversation_material(raw, language):
    """Preserve the desktop helper's expected string-field representation."""
    from src.conversation.flashcard_context import build_anki_note_conversation_material
    notes = json.loads(raw)
    material = []
    for note in notes:
        fields = {k: str(v.get("value", "")) for k, v in note["fields"].items()}
        explicit = strip_html(fields.get("Language", "") or fields.get("TargetLanguage", ""))
        if explicit and explicit.casefold() != language.casefold():
            continue
        material.append({"model": note["modelName"], "fields": fields})
    return build_anki_note_conversation_material(material, limit=15)
