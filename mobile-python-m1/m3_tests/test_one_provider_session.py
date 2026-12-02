import wave
from types import SimpleNamespace
from unittest.mock import Mock
import pytest
import m2_bridge.provider_session as module

KEY = "synthetic-secret-test-only"

def config(provider):
    return module.ProviderConfig(provider, KEY, "text-model", "vision-model", "stt-model", "tts-model", "voice")

@pytest.mark.parametrize("provider", ["Gemini", "OpenAI"])
def test_one_key_and_no_fallback(monkeypatch, provider, tmp_path):
    factories = {name: Mock() for name in (
        "GeminiVocabularyClient", "GeminiTtsProvider", "OpenAiVocabularyClient",
        "OpenAiTtsProvider", "OpenAiSttService", "extract_text_with_multimodal")}
    for name, factory in factories.items():
        monkeypatch.setattr(module, name, factory)
    session = module.ProviderSession(config(provider))
    assert KEY not in repr(config(provider))
    image = tmp_path / "image.png"
    image.write_bytes(b"fixture")
    session.image_ocr([image], "Read")
    factories["extract_text_with_multimodal"].assert_called_once_with(
        [image], provider=provider, prompt="Read", api_key=KEY, model="vision-model")
    if provider == "Gemini":
        factories["GeminiVocabularyClient"].assert_called_once_with(KEY, "text-model")
        factories["GeminiTtsProvider"].assert_called_once_with(KEY, "tts-model", "voice")
        for name in ("OpenAiVocabularyClient", "OpenAiTtsProvider", "OpenAiSttService"):
            factories[name].assert_not_called()
    else:
        factories["OpenAiVocabularyClient"].assert_called_once_with(KEY, "text-model")
        factories["OpenAiTtsProvider"].assert_called_once_with(KEY, "tts-model", "voice")
        factories["OpenAiSttService"].assert_called_once_with(KEY, model_name="stt-model")
        factories["GeminiVocabularyClient"].assert_not_called()
        factories["GeminiTtsProvider"].assert_not_called()

def test_gemini_stt_uses_same_client_and_audio(monkeypatch, tmp_path):
    client = Mock()
    client._client.models.generate_content.return_value = SimpleNamespace(text=" Hola, ¿qué tal? ")
    monkeypatch.setattr(module, "GeminiVocabularyClient", Mock(return_value=client))
    monkeypatch.setattr(module, "GeminiTtsProvider", Mock())
    path = tmp_path / "sample.wav"
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(16000)
        w.writeframes(b"\x00\x00" * 160)
    session = module.ProviderSession(config("Gemini"))
    assert session.transcribe_wav(path, "es", "Tenerife") == "Hola, ¿qué tal?"
    args = client._client.models.generate_content.call_args.kwargs
    assert args["model"] == "stt-model"
    assert "Do not translate" in args["contents"][0]
    assert args["contents"][1].inline_data.data == path.read_bytes()
    assert args["contents"][1].inline_data.mime_type == "audio/wav"

def test_other_provider_rejected():
    with pytest.raises(ValueError):
        config("ElevenLabs")
