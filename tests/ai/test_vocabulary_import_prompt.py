from src.ai.prompts import build_ocr_candidate_extraction_prompt


SAMPLE = """
02 · Vocabulary
8 Key Terms
echo chamber
confirmation bias

03 · Facts
The finding may strengthen entrenched beliefs rather than weaken them.

04 · Common Expressions
to cut through the noise

05 · Guided Discussion
Could a selection effect explain the result, or are we digging in because the evidence is uncomfortable?
"""


def _prompt(mode: str = "Vocabulary") -> str:
    return build_ocr_candidate_extraction_prompt(
        extracted_text=SAMPLE,
        target_language="English",
        explanation_language="Polish",
        extraction_mode=mode,
    )


def test_vocabulary_prompt_uses_high_recall_with_review_metadata() -> None:
    prompt = _prompt()

    assert "HIGH-RECALL candidate extraction, not ranking" in prompt
    assert "scan sentence by sentence from the beginning to the end of the source" in prompt
    assert "phrasal verbs, idioms, collocations" in prompt
    assert "For continuous prose" in prompt
    assert "Ranking happens later in the UI" in prompt
    assert "Omit only obvious basic/function vocabulary" in prompt


def test_vocabulary_prompt_scans_all_prose_without_arbitrary_cutoff() -> None:
    prompt = _prompt()

    assert "First identify candidates exhaustively across the ENTIRE source" in prompt
    assert "Never stop early because enough candidates have already been found" in prompt
    assert "Do NOT choose an arbitrary top-N subset" in prompt


def test_vocabulary_modes_keep_their_existing_type_contracts() -> None:
    vocabulary = _prompt("Vocabulary")
    with_examples = _prompt("Vocabulary + source examples")
    smart = _prompt("Smart vocabulary")

    assert 'Use type="vocabulary" for every candidate.' in vocabulary
    assert 'Never return type="provided_example" or type="grammar"' in vocabulary
    assert 'Use type="vocabulary" for every candidate.' in with_examples
    assert 'source examples when they are clearly available' in with_examples
    assert 'may mix vocabulary candidates and provided_example candidates' in smart
    assert 'Never return type="grammar" in Smart vocabulary mode.' in smart


def test_smart_vocabulary_prompt_requires_semantic_source_role() -> None:
    prompt = _prompt("Smart vocabulary")

    assert 'source_role="usage_example"' in prompt
    assert 'heading_label' in prompt
    assert 'definition_context' in prompt
    assert 'list_item' in prompt
    assert 'fragment' in prompt
    assert 'exercise' in prompt
    assert '"A PLANNER or SPONTANEOUS"' in prompt
    assert 'must remain type="vocabulary"' in prompt
