"""Image OCR only; reuse original transcription prompt and provider adapter."""
import json
from src.ai.prompts import build_multimodal_ocr_prompt
from .provider_session import ProviderConfig, ProviderSession
from .mobile_runtime import _close


def transcribe_image(config_json, key, path):
    config = ProviderConfig(api_key=key, **json.loads(config_json))
    session = ProviderSession(config)
    try:
        text = session.image_ocr([path], build_multimodal_ocr_prompt())
        if not text.strip():
            raise ValueError("No visible text returned")
        return text
    finally:
        _close(session)
