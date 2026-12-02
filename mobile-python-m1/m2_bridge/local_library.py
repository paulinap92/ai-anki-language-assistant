"""App-private approved-card library for M4A.

This is a local preview, NOT the AnkiDroid database. Every card is validated by
the existing domain models, and its fields come from the original Anki builders.
"""
import json
import os
from pathlib import Path
import tempfile
from threading import RLock

from m2_bridge import build_exercises, build_note_fields
from src.domain.models import VocabularyCard, GrammarAnalysis
from src.quality import normalize_lexical_value
from src.practice.service import PracticeService

_LOCK = RLock()
MAX_NOTES = 500


def _path(private_dir):
    return Path(private_dir) / "approved_cards.json"


def _read(private_dir):
    path = _path(private_dir)
    if not path.exists():
        return []
    value = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(value, list):
        raise ValueError("Invalid local library")
    return value


def _write(private_dir, notes):
    path = _path(private_dir)
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, temp = tempfile.mkstemp(dir=path.parent, prefix=".cards-", suffix=".tmp")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as file:
            json.dump(notes, file, ensure_ascii=False, indent=2)
            file.flush()
            os.fsync(file.fileno())
        os.replace(temp, path)
    finally:
        Path(temp).unlink(missing_ok=True)


def approve(private_dir, kind, card_json):
    """Explicit approval from the UI; reject invalid or duplicate cards."""
    if kind == "vocabulary":
        card = VocabularyCard.model_validate_json(card_json)
        if not card.is_valid:
            raise ValueError("Invalid vocabulary card")
        identity = card.word_or_phrase
        model = PracticeService.VOCABULARY_MODEL
    elif kind == "grammar":
        card = GrammarAnalysis.model_validate_json(card_json)
        if not card.target_is_valid or not card.example_demonstrates_target:
            raise ValueError("Invalid grammar card")
        identity = card.target or card.structure
        model = PracticeService.GRAMMAR_MODEL
    else:
        raise ValueError("Unsupported card kind")
    normalized = normalize_lexical_value(identity)
    if not normalized:
        raise ValueError("Empty card target")
    language = card.target_language.casefold().strip()
    fields = json.loads(build_note_fields(card.model_dump_json(), kind))
    with _LOCK:
        notes = _read(private_dir)
        if len(notes) >= MAX_NOTES:
            raise ValueError("Local preview limit reached")
        key = [model, language, normalized]
        if any(note.get("identity") == key for note in notes):
            raise ValueError("Duplicate local card")
        note_id = max((n["note"] for n in notes), default=0) + 1
        notes.append({"note": note_id, "modelName": model,
                      "fields": {k: {"value": v} for k, v in fields.items()},
                      "identity": key, "kind": kind, "card": card.model_dump(mode="json")})
        _write(private_dir, notes)
        return json.dumps({"note_id": note_id, "count": len(notes)})


def list_cards(private_dir):
    with _LOCK:
        return json.dumps(_read(private_dir), ensure_ascii=False)


def practice(private_dir, seed=None):
    with _LOCK:
        return build_exercises(json.dumps(_read(private_dir)), seed)


def remove_card(private_dir, note_id):
    with _LOCK:
        notes = _read(private_dir)
        updated = [note for note in notes if note["note"] != int(note_id)]
        if len(updated) == len(notes):
            raise ValueError("Card not found")
        _write(private_dir, updated)
        return str(len(updated))
