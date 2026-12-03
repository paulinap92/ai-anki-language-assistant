import json
from unittest.mock import Mock
import pytest
from src.domain.models import ConversationStart, ConversationFeedback
from m2_bridge import conversation_runtime as rt

@pytest.mark.parametrize("status,advance,expected", [
    ("valid_answer", True, True), ("non_answer", True, False),
    ("wrong_language", True, False), ("valid_answer", False, False)])
def test_conversation_preserves_question_until_valid_turn(monkeypatch, tmp_path, status, advance, expected):
    session = Mock()
    session._stt = None
    session.text.start_conversation.return_value = ConversationStart(question="¿Dónde vives?")
    session.text.review_conversation_answer.return_value = ConversationFeedback(
        answer_status=status, should_advance=advance, corrected_version="Vivo en Valencia.",
        advanced_answer="Resido en Valencia.", next_question="¿Te gusta la ciudad?")
    monkeypatch.setattr(rt, "_session", Mock(return_value=session))
    state = rt.start("{}", "fake", "Travel", "Spanish", str(tmp_path))
    result = json.loads(rt.review("{}", "fake", state, "Vivo en Valencia.", "C1", "Polish"))
    session.text.review_conversation_answer.assert_called_once_with(
        "Travel", "¿Dónde vives?", "Vivo en Valencia.", "Spanish", "C1", "Polish", "", "")
    assert result["feedback"]["should_advance"] is expected
    assert result["state"]["question"] == ("¿Te gusta la ciudad?" if expected else "¿Dónde vives?")
    assert len(result["state"]["history"]) == int(expected)
    assert "fake" not in json.dumps(result)

def test_empty_local_card_context_does_not_call_provider(monkeypatch, tmp_path):
    factory = Mock()
    monkeypatch.setattr(rt, "_session", factory)
    with pytest.raises(ValueError):
        rt.start("{}", "fake", "Travel", "Spanish", str(tmp_path), True)
    factory.assert_not_called()
