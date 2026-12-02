from src.ai.prompts import build_ocr_candidate_extraction_prompt


def _smart_prompt() -> str:
    return build_ocr_candidate_extraction_prompt(
        extracted_text="A lesson with ordinary prose.",
        target_language="English",
        explanation_language="Polish",
        extraction_mode="Smart vocabulary",
        topic_context="",
    )


def test_smart_vocab_uses_current_high_recall_contract() -> None:
    prompt = _smart_prompt()
    assert "HIGH-RECALL candidate extraction, not ranking" in prompt
    assert "For continuous prose, scan sentence by sentence from the beginning to the end of the source" in prompt
    assert "Candidate count must be driven by the source content" in prompt
    assert "never by a fixed quota or target number" in prompt
    assert "Omit only obvious basic/function vocabulary" in prompt
    assert "Do NOT choose an arbitrary top-N subset" in prompt
    assert "Smart vocabulary <= 80" not in prompt


def test_smart_vocab_scans_whole_document_but_excludes_noise() -> None:
    prompt = _smart_prompt()
    assert "First identify candidates exhaustively across the ENTIRE source" in prompt
    assert "OCR garbage, duplicate items, page furniture" in prompt
    assert "Never stop early because enough candidates have already been found" in prompt
