import json
from dataclasses import asdict
from pathlib import Path
import random

from m2_bridge import build_exercises, build_note_fields, import_local_text, prepare_vocabulary, read_profile, save_profile
from src.anki.field_builder import VocabularyFieldBuilder
from src.domain.models import VocabularyCard
from src.practice.service import PracticeService
from src.quality import validate_vocabulary_card


def sample_card():
    return VocabularyCard(
        word_or_phrase="aunar", target_language="Spanish", part_of_speech="verb",
        definition="unir esfuerzos", translation="łączyć", example="Debemos aunar esfuerzos.",
        example_translation="Musimy połączyć siły.", synonyms=["unir"],
        collocations=["aunar esfuerzos"], grammar_note="Czasownik.",
        explanation_language="Polish",
    )


def test_review_and_field_parity():
    card = sample_card()
    result = json.loads(prepare_vocabulary(card.model_dump_json(), "mock", "aunar", "Spanish", "Polish"))
    parsed = VocabularyCard.model_validate(result["card"])
    assert parsed == card
    assert result["requires_review"] is True
    assert result["warnings"] == validate_vocabulary_card(card, expected_input="aunar", expected_target_language="Spanish", expected_explanation_language="Polish")
    fields = json.loads(build_note_fields(card.model_dump_json(), "vocabulary"))
    assert fields == VocabularyFieldBuilder.build_fields(card)


def test_exercises_use_original_service():
    fields = VocabularyFieldBuilder.build_fields(sample_card())
    notes = [{"note": 1, "modelName": PracticeService.VOCABULARY_MODEL,
              "fields": {k: {"value": v} for k, v in fields.items()}}]
    expected = PracticeService.build_questions(PracticeService.from_anki_cards(notes), rng=random.Random(3))
    assert json.loads(build_exercises(json.dumps(notes), 3)) == json.loads(json.dumps([asdict(q) for q in expected]))


def test_private_profile_roundtrip(tmp_path):
    profile = {"learning_language": "Spanish", "level": "C1", "support_language": "Polish"}
    assert json.loads(read_profile(str(tmp_path))) is None
    assert json.loads(save_profile(json.dumps(profile), str(tmp_path))) == profile
    assert json.loads(read_profile(str(tmp_path))) == profile


def test_local_html_import(tmp_path):
    file = tmp_path / "lesson.html"
    file.write_text("<h1>Español</h1><p>Debemos aunar esfuerzos.</p>", encoding="utf-8")
    assert import_local_text(str(file)) == "Español\nDebemos aunar esfuerzos."


def test_local_text_pdf_import(tmp_path):
    # Small valid text PDF built without native tooling.
    stream = b"BT /F1 12 Tf 20 100 Td (Hola mundo) Tj ET"
    objects = [b"<< /Type /Catalog /Pages 2 0 R >>",
               b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
               b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
               b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
               b"<< /Length " + str(len(stream)).encode() + b" >>\nstream\n" + stream + b"\nendstream"]
    data = b"%PDF-1.4\n"
    offsets = []
    for i, obj in enumerate(objects, 1):
        offsets.append(len(data))
        data += str(i).encode() + b" 0 obj\n" + obj + b"\nendobj\n"
    xref = len(data)
    data += b"xref\n0 6\n0000000000 65535 f \n"
    for off in offsets:
        data += f"{off:010d} 00000 n \n".encode()
    data += b"trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n" + str(xref).encode() + b"\n%%EOF\n"
    file = tmp_path / "lesson.pdf"
    file.write_bytes(data)
    assert "Hola mundo" in import_local_text(str(file))
