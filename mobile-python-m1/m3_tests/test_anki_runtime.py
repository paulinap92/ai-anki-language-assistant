import json
from m2_bridge.anki_runtime import normalize_notes, conversation_material
from m2_bridge.practice_runtime import build
from src.practice.service import PracticeService


def fixture():
    return json.dumps([{"note": 123, "modelName": PracticeService.VOCABULARY_MODEL,
                       "fields": {key: {"value": value} for key,value in {
                           "Word":"aunar", "Translation":"łączyć", "Definition":"unir",
                           "Example":"Debemos aunar esfuerzos.", "TargetLanguage":"Spanish"
                       }.items()}}])


def test_external_deck_practice(tmp_path):
    raw = fixture()
    notes = normalize_notes(raw, "Spanish")
    assert len(notes)==1 and notes[0]["card"]["translation"]=="łączyć"
    assert normalize_notes(raw,"English")==[]
    questions=json.loads(build(str(tmp_path),"Spanish","translation",1,20,raw))
    assert questions[0]["correct_answer"]=="aunar"
    assert "łączyć" in questions[0]["prompt"]
    assert not list(tmp_path.iterdir())


def test_conversation_fields_are_plain_strings():
    rows, targets, total=conversation_material(fixture(),"Spanish")
    assert targets==["aunar"] and total==1
    assert "TARGET: aunar" in rows[0]
    assert "{'value':" not in rows[0]
