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
