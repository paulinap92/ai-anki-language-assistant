import json
import pytest
from src.domain.models import VocabularyCard
from src.anki.field_builder import VocabularyFieldBuilder
from m2_bridge.local_library import approve, list_cards, practice, remove_card


def make_card(word="aunar", valid=True):
    return VocabularyCard(
        is_valid=valid, word_or_phrase=word, target_language="Spanish",
        explanation_language="Polish", part_of_speech="verb", definition="unir",
        translation="łączyć", example=f"Debemos {word} esfuerzos.",
        example_translation="Musimy połączyć siły.",
        synonyms=["unir"], collocations=[], grammar_note="verbo",
    )


def test_local_card_approval_delegates_to_original_fields_and_practice(tmp_path):
    card = make_card()
    result = json.loads(approve(str(tmp_path), "vocabulary", card.model_dump_json()))
    notes = json.loads(list_cards(str(tmp_path)))
    assert result == {"note_id": 1, "count": 1}
    assert notes[0]["fields"] == {k: {"value": v} for k,v in VocabularyFieldBuilder.build_fields(card).items()}
    assert notes[0]["card"] == card.model_dump(mode="json")
    questions = json.loads(practice(str(tmp_path), 1))
    assert questions[0]["correct_answer"] == "aunar"
    assert remove_card(str(tmp_path), 1) == "0"
    assert json.loads(list_cards(str(tmp_path))) == []


def test_invalid_and_duplicate_cards_cannot_enter_library(tmp_path):
    with pytest.raises(ValueError):
        approve(str(tmp_path), "vocabulary", make_card(valid=False).model_dump_json())
    approve(str(tmp_path), "vocabulary", make_card().model_dump_json())
    with pytest.raises(ValueError, match="Duplicate"):
        approve(str(tmp_path), "vocabulary", make_card("AUNAR").model_dump_json())
    assert len(json.loads(list_cards(str(tmp_path)))) == 1
