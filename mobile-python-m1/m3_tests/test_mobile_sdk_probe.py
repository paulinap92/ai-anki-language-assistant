"""No real API traffic: test actual SDK imports/constructors and existing adapters."""
from importlib.metadata import version
from types import SimpleNamespace
import wave
from unittest.mock import Mock

import pytest
import jiter
from google import genai
from google.genai import types
from openai import OpenAI

from src.ai.providers.gemini import GeminiVocabularyClient
from src.ai.providers.openai_provider import OpenAiVocabularyClient
from src.speech.tts.gemini_tts import GeminiTtsProvider
from src.speech.tts.openai_tts import OpenAiTtsProvider
from src.speech.stt import OpenAiSttService
from src.speech.models import TtsRequest
from src.ocr.multimodal_service import extract_text_with_multimodal

KEY = "offline-test-only"
MODEL = "offline-fixture-model"

def test_sdk_versions_and_native_json_parser():
    assert version("google-genai") == "3.6.1"
    assert version("openai") == "3.62.0"
    assert version("jiter") == "0.19.0"
    assert jiter.from_json(b'{"ok": true}') == {"ok": True}

def test_original_clients_initialize_with_real_sdk():
    gemini = GeminiVocabularyClient(KEY, MODEL)
    openai = OpenAiVocabularyClient(KEY, MODEL)
    gemini_tts = GeminiTtsProvider(KEY, MODEL, "Kore")
    openai_tts = OpenAiTtsProvider(KEY, MODEL, "alloy")
    stt = OpenAiSttService(KEY, model_name=MODEL)
    assert isinstance(gemini._client, genai.Client)
    assert isinstance(gemini_tts._client, genai.Client)
    assert isinstance(openai._client, OpenAI)
    assert isinstance(openai_tts._client, OpenAI)
    assert isinstance(stt._load_client(), OpenAI)
    for client in (gemini._client, gemini_tts._client, openai._client,
                   openai_tts._client, stt._client):
        close = getattr(client, "close", None)
        if callable(close):
            close()

def test_original_gemini_tts_writes_wav(tmp_path, monkeypatch):
    fake = Mock()
    pcm = b"\x00\x00" * 24
    fake.models.generate_content.return_value = SimpleNamespace(
        candidates=[SimpleNamespace(content=SimpleNamespace(
            parts=[SimpleNamespace(inline_data=SimpleNamespace(data=pcm))]))])
    factory = Mock(return_value=fake)
    monkeypatch.setattr(genai, "Client", factory)
    provider = GeminiTtsProvider(KEY, MODEL, "Kore")
    output = tmp_path / "sample.wav"
    provider.synthesize(TtsRequest("Hola", "Spanish", MODEL, "Kore"), output)
    factory.assert_called_once_with(api_key=KEY)
    config = fake.models.generate_content.call_args.kwargs["config"]
    assert isinstance(config, types.GenerateContentConfig)
    with wave.open(str(output), "rb") as audio:
        assert audio.getframerate() == 24000
        assert audio.readframes(24) == pcm

def test_original_openai_tts_writes_stream(tmp_path, monkeypatch):
    import src.speech.tts.openai_tts as module
    client = Mock()
    response = Mock()
    response.stream_to_file.side_effect = lambda path: path.write_bytes(b"fixture-audio")
    client.audio.speech.with_streaming_response.create.return_value.__enter__ = Mock(return_value=response)
    client.audio.speech.with_streaming_response.create.return_value.__exit__ = Mock(return_value=False)
    factory = Mock(return_value=client)
    monkeypatch.setattr(module, "OpenAI", factory)
    provider = OpenAiTtsProvider(KEY, MODEL, "alloy")
    path = tmp_path / "sample.mp3"
    provider.synthesize(TtsRequest("Hola", "Spanish", MODEL, "alloy"), path)
    factory.assert_called_once_with(api_key=KEY)
    assert path.read_bytes() == b"fixture-audio"

@pytest.mark.parametrize("provider", ["Gemini", "OpenAI"])
def test_original_image_ocr_explicit_key(tmp_path, monkeypatch, provider):
    import openai
    image = tmp_path / "sample.png"
    image.write_bytes(b"synthetic-image-fixture")
    fake = Mock()
    fake.models.generate_content.return_value = SimpleNamespace(text="Hola")
    fake.responses.create.return_value = SimpleNamespace(output_text="Hola")
    factory = Mock(return_value=fake)
    if provider == "Gemini":
        monkeypatch.setattr(genai, "Client", factory)
    else:
        monkeypatch.setattr(openai, "OpenAI", factory)
    result = extract_text_with_multimodal([image], provider=provider,
                                          prompt="Read text", api_key=KEY, model=MODEL)
    factory.assert_called_once_with(api_key=KEY)
    assert result == "Hola"
