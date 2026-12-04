import json
from unittest.mock import Mock
from src.domain.models import VocabularyCard
from m2_bridge import batch_runtime as rt
from m2_bridge.mobile_runtime import list_drafts

def test_queue_dedup_generation_and_no_auto_approval(tmp_path, monkeypatch):
    folder=str(tmp_path)
    items=rt.manual_candidates("aunar\nAUNAR\nunir","vocabulary")
    assert json.loads(rt.enqueue(folder,items,"Spanish","Polish"))["added"]==2
    rows=json.loads(rt.list_queue(folder))
    card=VocabularyCard(word_or_phrase="aunar",target_language="Spanish",
        part_of_speech="verb",definition="unir",example="Debemos aunar esfuerzos.",
        translation="łączyć",example_translation="Połączmy siły.",synonyms=["unir"],
        collocations=[],grammar_note="verbo")
    fake=Mock(return_value=json.dumps({"kind":"vocabulary","card":card.model_dump(mode="json"),"source":"aunar"}))
    monkeypatch.setattr(rt,"generate",fake)
    result=json.loads(rt.generate_selected(folder,"{}","fake",json.dumps([rows[0]["id"]])))
    assert result[0]["status"]=="draft"
    assert result[1]["status"]=="pending"
    assert len(json.loads(list_drafts(folder)))==1
    assert json.loads(rt.list_cards(folder))==[]
    assert "fake" not in (tmp_path/"mobile_queue.json").read_text()

def test_stop_on_first_failure_and_keep_queue(tmp_path, monkeypatch):
    folder=str(tmp_path)
    rt.enqueue(folder,rt.manual_candidates("aunar\nunir","vocabulary"),"Spanish","Polish")
    rows=json.loads(rt.list_queue(folder))
    fake=Mock(side_effect=RuntimeError("provider failure"))
    monkeypatch.setattr(rt,"generate",fake)
    result=json.loads(rt.generate_selected(folder,"{}","fake",json.dumps([r["id"] for r in rows])))
    assert [r["status"] for r in result]==["error","pending"]
    assert fake.call_count==1

def test_grammar_rule_is_not_example(monkeypatch):
    session=Mock()
    session._stt=None
    session.text._generate_text.return_value=json.dumps({"candidates":[{"type":"grammar","target":"have","sentence":"Have is stative.","source_role":"grammar_rule","source_type":"rule"}]})
    monkeypatch.setattr(rt,"ProviderSession",Mock(return_value=session))
    config=json.dumps(dict(provider="Gemini",text_model="text",vision_model="vision",stt_model="stt",tts_model="tts",voice="voice"))
    result=json.loads(rt.extract(config,"fake","Have is stative.","English","Polish","Smart grammar import"))
    assert result[0]["sentence"]==""
    assert result[0]["source_rule"]=="Have is stative."


def test_large_queue_has_no_ten_or_500_item_cap(tmp_path, monkeypatch):
    folder=str(tmp_path)
    rows=rt.manual_candidates("\n".join(f"term {i}" for i in range(620)), "vocabulary")
    assert json.loads(rt.enqueue(folder,rows,"Spanish","Polish"))["added"]==620
    pending=json.loads(rt.pending_ids(folder))
    assert len(pending)==620
    fake=Mock(side_effect=RuntimeError("stop after first"))
    monkeypatch.setattr(rt,"generate",fake)
    rt.generate_selected(folder,"{}","fake",json.dumps(pending))
    assert fake.call_count==1
    assert len(json.loads(rt.pending_ids(folder)))==620


def test_recover_saved_draft_without_repeat_provider_call(tmp_path, monkeypatch):
    from m2_bridge.mobile_runtime import save_draft
    folder=str(tmp_path)
    rt.enqueue(folder,rt.manual_candidates("aunar","vocabulary"),"Spanish","Polish")
    row=json.loads(rt.list_queue(folder))[0]
    card=VocabularyCard(word_or_phrase="aunar",target_language="Spanish",
        part_of_speech="verb",definition="unir",example="Debemos aunar esfuerzos.",
        translation="łączyć",example_translation="Połączmy siły.",synonyms=["unir"],
        collocations=[],grammar_note="verbo")
    raw=json.dumps({"kind":"vocabulary","card":card.model_dump(mode="json")})
    save_draft(folder,raw,"batch-"+row["id"])
    fake=Mock()
    monkeypatch.setattr(rt,"generate",fake)
    assert json.loads(rt.generate_one(folder,"{}","fake",row["id"]))["status"]=="draft"
    fake.assert_not_called()
    assert len(json.loads(list_drafts(folder)))==1
