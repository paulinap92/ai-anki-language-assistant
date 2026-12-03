import json
from unittest.mock import Mock
from src.ai.prompts import build_multimodal_ocr_prompt
from m2_bridge import import_runtime as rt

def test_image_ocr_reuses_original_prompt_and_one_key(monkeypatch, tmp_path):
    p = tmp_path / "lesson.png"
    p.write_bytes(b"fixture")
    fake = Mock()
    fake._stt = None
    fake.image_ocr.return_value = "Visible lesson text"
    factory = Mock(return_value=fake)
    monkeypatch.setattr(rt, "ProviderSession", factory)
    config = dict(provider="Gemini", text_model="text", vision_model="vision",
        stt_model="stt", tts_model="tts", voice="voice")
    assert rt.transcribe_image(json.dumps(config), "fake-key", str(p)) == "Visible lesson text"
    assert factory.call_args.args[0].api_key == "fake-key"
    fake.image_ocr.assert_called_once_with([str(p)], build_multimodal_ocr_prompt())
