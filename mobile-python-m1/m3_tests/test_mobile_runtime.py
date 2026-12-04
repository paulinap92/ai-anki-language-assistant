"""Validate product bridge without any real AI request."""
import json
from unittest.mock import Mock
import pytest
from src.domain.models import VocabularyCard
from m2_bridge import mobile_runtime as rt

def test_generation_and_local_draft(monkeypatch, tmp_path):
    card = VocabularyCard(word_or_phrase="aunar", target_language="Spanish",
        part_of_speech="verb", definition="unir", example="Debemos aunar esfuerzos.",
        translation="łączyć", example_translation="Połączmy siły.",
        synonyms=["unir"], collocations=["aunar esfuerzos"], grammar_note="verbo")
    fake = Mock()
    fake.text.generate_card.return_value = card
    fake._stt = None
    factory = Mock(return_value=fake)
    monkeypatch.setattr(rt, "ProviderSession", factory)
    config = {"provider": "Gemini", "text_model": "text", "vision_model": "vision",
              "stt_model": "stt", "tts_model": "tts", "voice": "voice"}
    raw = rt.generate(json.dumps(config), "fake-key", "vocabulary", "aunar", "Spanish", "Polish", "travel")
    fake.text.generate_card.assert_called_once_with("aunar", "Spanish", "Polish", "travel")
    assert factory.call_args.args[0].api_key == "fake-key"
    assert json.loads(raw)["requires_review"]
    assert json.loads(rt.list_drafts(str(tmp_path))) == []
    draft_id = rt.save_draft(str(tmp_path), raw)
    saved = json.loads(rt.list_drafts(str(tmp_path)))
    assert saved[0]["id"] == draft_id
    assert "aunar" in saved[0]["preview"]
    assert saved[0]["requires_review"]
    assert "fake-key" not in (tmp_path / "mobile_drafts.json").read_text()
    from m2_bridge.local_library import practice, list_cards
    assert json.loads(rt.approve_saved_draft(str(tmp_path), draft_id))["count"] == 1
    assert json.loads(practice(str(tmp_path), 1))[0]["correct_answer"] == "aunar"
    with pytest.raises(ValueError, match="Duplicate"):
        rt.approve_generated(str(tmp_path), raw)
    assert len(json.loads(list_cards(str(tmp_path)))) == 1
    assert len(json.loads(rt.list_drafts(str(tmp_path)))) == 1
    with pytest.raises(ValueError):
        rt.generate(json.dumps(config), "fake-key", "unsupported", "aunar", "Spanish", "Polish")
