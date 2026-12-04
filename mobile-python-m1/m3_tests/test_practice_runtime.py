import json
import pytest
from src.domain.models import VocabularyCard
from m2_bridge.local_library import approve
from m2_bridge.practice_runtime import build, check_answer


def card(word, language="Spanish"):
    return VocabularyCard(word_or_phrase=word, target_language=language,
        explanation_language="Polish", part_of_speech="verb", definition="unir",
        translation="łączyć", example=f"Debemos {word} esfuerzos.",
        example_translation="Musimy połączyć siły.", synonyms=["unir"],
        collocations=[], grammar_note="verbo")

@pytest.mark.parametrize("mode", ["choice", "typing", "translation", "listening", "mixed"])
def test_practice_modes_use_local_original_notes(tmp_path, mode):
    approve(str(tmp_path), "vocabulary", card("aunar").model_dump_json())
    approve(str(tmp_path), "vocabulary", card("unir").model_dump_json())
    approve(str(tmp_path), "vocabulary", card("combine", "English").model_dump_json())
    questions = json.loads(build(str(tmp_path), "Spanish", mode, 3))
    assert len(questions) == 2
    assert {q["review_target"] for q in questions} == {"aunar", "unir"}
    if mode == "translation":
        assert all("łączyć" in q["prompt"] and not q["options"] for q in questions)
    if mode == "listening":
        assert all(q["audio_text"] == q["correct_answer"] and q["audio_text"] not in q["prompt"] for q in questions)
    if mode == "typing":
        assert all(not q["options"] for q in questions)

def test_single_card_and_accent_sensitive_answer(tmp_path):
    approve(str(tmp_path), "vocabulary", card("aunar").model_dump_json())
    assert json.loads(build(str(tmp_path), "Spanish", "choice"))[0]["options"] == []
    assert check_answer("  ÁRBOL ", "árbol")
    assert not check_answer("arbol", "árbol")
    assert json.loads(build(str(tmp_path), "English", "choice")) == []

def test_invalid_mode(tmp_path):
    with pytest.raises(ValueError):
        build(str(tmp_path), "Spanish", "invalid")
