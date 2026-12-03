"""Mobile conversation orchestration: original clients, models and context helpers."""
import json
from pathlib import Path
from src.domain.languages import get_language_tag
from src.conversation.flashcard_context import build_anki_note_conversation_material
from src.conversation.suggestions import filter_new_flashcard_candidates
from .local_library import list_cards
from .mobile_runtime import _close
from .provider_session import ProviderConfig, ProviderSession


def _session(config_json, key):
    return ProviderSession(ProviderConfig(api_key=key, **json.loads(config_json)))


def _dump(value):
    return json.dumps(value, ensure_ascii=False)


def start(config_json, key, topic, language, directory, from_cards=False, external_notes_json=""):
    if not topic.strip() or len(topic) > 500:
        raise ValueError("Invalid topic")
    context, targets = "", []
    if external_notes_json:
        from .anki_runtime import conversation_material
        rows, targets, _ = conversation_material(external_notes_json, language)
        if not rows:
            raise ValueError("No compatible cards in selected deck")
        context = "\n".join(rows)[:12000]
    elif from_cards:
        notes = json.loads(list_cards(directory))
        notes = [note for note in notes if note.get("card", {}).get("target_language", "").casefold() == language.casefold()]
        material = [{"model": note["modelName"], "fields": {k: v.get("value", "") for k, v in note["fields"].items()}} for note in notes]
        rows, targets, _ = build_anki_note_conversation_material(material, limit=15)
        if not rows:
            raise ValueError("Approve cards in the selected learning language first")
        context = "\n".join(rows)[:12000]
    session = _session(config_json, key)
    try:
        result = session.text.start_conversation(topic, language, context)
        if not result.question.strip():
            raise ValueError("Empty conversation question")
        return _dump({"topic": topic, "language": language, "question": result.question,
                      "context": context, "targets": targets, "history": []})
    finally:
        _close(session)


def review(config_json, key, state_json, answer, level, support):
    state = json.loads(state_json)
    if not answer.strip() or len(answer) > 4000:
        raise ValueError("Invalid answer")
    history = state["history"][-6:]
    history_text = "\n".join(
        "Tutor: " + t["question"] + "\nLearner: " + t["answer"] for t in history
    )[-10000:]
    session = _session(config_json, key)
    try:
        feedback = session.text.review_conversation_answer(
            state["topic"], state["question"], answer, state["language"], level, support,
            state["context"], history_text)
        result = feedback.model_dump(mode="json")
        advance = (feedback.answer_status.strip().casefold() == "valid_answer"
                   and feedback.should_advance and bool(feedback.next_question.strip()))
        result["should_advance"] = advance
        if state["targets"]:
            exchange = "\n".join((state["question"], answer, feedback.corrected_version,
                                  feedback.advanced_answer, feedback.tutor_reply))
            result["new_flashcard_candidates"] = filter_new_flashcard_candidates(
                feedback.new_flashcard_candidates, existing_expressions=state["targets"],
                exchange_text=exchange)
            result["suggested_vocabulary"] = []
        if advance:
            state["history"] = (history + [{"question": state["question"], "answer": answer}])[-6:]
            state["question"] = feedback.next_question
        return _dump({"state": state, "feedback": result})
    finally:
        _close(session)


def speech(config_json, key, text, language, directory):
    if not text.strip() or len(text) > 4000:
        raise ValueError("Invalid speech input")
    session = _session(config_json, key)
    try:
        return str(session.speak(text, language, Path(directory)))
    finally:
        _close(session)


def transcribe(config_json, key, file_path, language, context=""):
    session = _session(config_json, key)
    try:
        return session.transcribe_wav(file_path, get_language_tag(language), context)
    finally:
        _close(session)
