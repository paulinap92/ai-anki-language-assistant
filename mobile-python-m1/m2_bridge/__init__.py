"""Thin offline JSON bridge. All learning logic is delegated to the desktop engine.

No API client, credentials, network or Anki writes. Review data is never approved
automatically. Android will supply its own app-private files and provider adapters.
"""
from dataclasses import asdict
import json
from pathlib import Path
import random

from src.ai.base import VocabularyAiClient
from src.anki.field_builder import VocabularyFieldBuilder, GrammarFieldBuilder
from src.core.learning_profile import LearningProfile, load_learning_profile, save_learning_profile
from src.domain.models import VocabularyCard, GrammarAnalysis
from src.ocr.service import extract_text_from_file
from src.practice.service import PracticeService
from src.quality import validate_vocabulary_card


def _dump(value):
    return json.dumps(value, ensure_ascii=False)


def prepare_vocabulary(raw, provider, target="", language="", support="", topic=""):
    card = VocabularyAiClient._parse_card_response(raw, provider)
    warnings = validate_vocabulary_card(
        card, expected_input=target, expected_target_language=language,
        expected_explanation_language=support, topic_context=topic,
    )
    return _dump({"card": card.model_dump(mode="json"), "warnings": warnings, "requires_review": True})


def prepare_grammar(raw, provider, language="", support=""):
    card = VocabularyAiClient._parse_grammar_analysis(raw, provider, language, support)
    return _dump({"card": card.model_dump(mode="json"), "requires_review": True})


def build_note_fields(card_json, kind, audio_metadata_json="{}"):
    """Build preview only; never export or mark a note approved."""
    metadata = json.loads(audio_metadata_json)
    if kind == "vocabulary":
        fields = VocabularyFieldBuilder.build_fields(VocabularyCard.model_validate_json(card_json), metadata)
    elif kind == "grammar":
        fields = GrammarFieldBuilder.build_fields(GrammarAnalysis.model_validate_json(card_json), metadata)
    else:
        raise ValueError("Unsupported card kind")
    return _dump(fields)


def build_exercises(notes_json, seed=None):
    """Reuse the original offline practice algorithm; no LLM request."""
    notes = json.loads(notes_json)
    if not isinstance(notes, list) or len(notes) > 500:
        raise ValueError("Expected at most 500 normalized notes")
    items = PracticeService.from_anki_cards(notes)
    questions = PracticeService.build_questions(items, rng=random.Random(seed))
    return _dump([asdict(q) for q in questions])


def save_profile(profile_json, private_dir):
    profile = LearningProfile(**json.loads(profile_json))
    save_learning_profile(profile, Path(private_dir) / "user_profile.json")
    return _dump(asdict(profile))


def read_profile(private_dir):
    profile = load_learning_profile(Path(private_dir) / "user_profile.json")
    return _dump(asdict(profile) if profile else None)


def import_local_text(private_file):
    """Only explicit TXT/MD/HTML and text PDF import in this offline gate."""
    path = Path(private_file)
    if path.suffix.casefold() not in {".txt", ".md", ".html", ".htm", ".pdf"}:
        raise ValueError("Image OCR requires a later provider adapter")
    if path.stat().st_size > 10 * 1024 * 1024:
        raise ValueError("File exceeds diagnostic size limit")
    return extract_text_from_file(path)
