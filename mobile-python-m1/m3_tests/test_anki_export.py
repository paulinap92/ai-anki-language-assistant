import json
from src.domain.models import VocabularyCard
from src.anki.field_builder import VocabularyFieldBuilder
from src.practice.service import PracticeService
from m2_bridge.local_library import approve
from m2_bridge.anki_export import plan

def sample(tmp_path):
    card=VocabularyCard(word_or_phrase="aunar",target_language="Spanish",
        explanation_language="Polish",part_of_speech="verb",definition="unir",
        translation="łączyć",example="Debemos aunar esfuerzos.",
        example_translation="Połączmy siły.",synonyms=["unir"],collocations=[],
        grammar_note="verbo",audio="[sound:unverified.wav]")
    approve(str(tmp_path),"vocabulary",card.model_dump_json())
    fields=list(VocabularyFieldBuilder.build_fields(card))
    return [{"id":123,"name":PracticeService.VOCABULARY_MODEL,"fields":list(reversed(fields))}]

def test_export_existing_model_field_order_and_no_audio(tmp_path):
    models=sample(tmp_path)
    report=json.loads(plan(str(tmp_path),"[1]",json.dumps(models),"[]"))
    assert not report["skipped"]
    row=report["ready"][0]
    assert row["model_id"]==123
    assert row["fields"][models[0]["fields"].index("Word")]=="aunar"
    assert row["fields"][models[0]["fields"].index("Audio")]==""
    assert len(row["fields"])==len(models[0]["fields"])

def test_global_duplicate_and_missing_template_block(tmp_path):
    models=sample(tmp_path)
    existing=[{"note":99,"modelName":PracticeService.VOCABULARY_MODEL,
               "fields":{"Word":{"value":"<b>AUNAR</b>"},"Language":{"value":"Spanish"}}}]
    report=json.loads(plan(str(tmp_path),"[1]",json.dumps(models),json.dumps(existing)))
    assert not report["ready"] and report["skipped"][0]["reason"]=="duplicate"
    report=json.loads(plan(str(tmp_path),"[1]","[]","[]"))
    assert not report["ready"]
    models[0]["fields"].remove("Example")
    report=json.loads(plan(str(tmp_path),"[1]",json.dumps(models),"[]"))
    assert not report["ready"] and "incompatible" in report["skipped"][0]["reason"]


def test_audio_attachment_uses_verified_media_and_original_fields(tmp_path):
    from m2_bridge.anki_export import with_audio
    import pytest
    models=sample(tmp_path)
    row=json.loads(plan(str(tmp_path),"[1]",json.dumps(models),"[]"))["ready"][0]
    cfg=json.dumps({"provider":"Gemini","tts_model":"model","voice":"Kore"})
    result=json.loads(with_audio(json.dumps(row),"la_test.wav",cfg))
    assert result["fields"][row["schema"].index("Audio")]=="[sound:la_test.wav]"
    assert result["fields"][row["schema"].index("AudioSourceText")]=="Debemos aunar esfuerzos."
    assert result["fields"][row["schema"].index("AudioProvider")]=="Gemini"
    with pytest.raises(ValueError):
        with_audio(json.dumps(row),"../secret.wav",cfg)


def test_missing_templates_are_exact_desktop_templates():
    from m2_bridge.anki_templates import missing_templates
    from src.anki import templates as t
    models=json.loads(missing_templates("[]"))
    assert models[0]["fields"]==t.MODEL_FIELDS
    assert models[0]["front"]==t.FRONT_TEMPLATE
    assert models[0]["back"]==t.BACK_TEMPLATE
    assert models[0]["css"]==t.CARD_CSS
    assert models[1]["fields"]==t.GRAMMAR_MODEL_FIELDS
    assert models[1]["back"]==t.GRAMMAR_BACK_TEMPLATE
    remaining=json.loads(missing_templates(json.dumps([{"name":t.MODEL_NAME}])))
    assert [m["name"] for m in remaining]==[t.GRAMMAR_MODEL_NAME]
