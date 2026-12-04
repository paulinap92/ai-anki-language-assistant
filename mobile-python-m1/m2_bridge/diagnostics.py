"""Safe UI error categories. Never serialize exception messages or response bodies."""
import json


def classify(exc):
    chain = []
    seen = set()
    while exc is not None and id(exc) not in seen and len(chain) < 8:
        chain.append(exc)
        seen.add(id(exc))
        exc = exc.__cause__ or exc.__context__
    for e in chain:
        status = getattr(e, "status_code", None)
        if not isinstance(status, int):
            status = getattr(e, "code", None)
        if isinstance(status, int):
            if status in (401, 403):
                return "AUTH_OR_ACCESS"
            if status == 404:
                return "MODEL_NOT_FOUND"
            if status == 429:
                return "QUOTA_OR_RATE_LIMIT"
            if status == 400 or status == 422:
                return "REQUEST_REJECTED"
            if status >= 500:
                return "PROVIDER_UNAVAILABLE"
        name = type(e).__name__
        if name in {"APIConnectionError", "ConnectError", "NetworkError", "gaierror", "SSLError", "SSLCertVerificationError"}:
            return "NETWORK_OR_TLS"
        if name in {"APITimeoutError", "TimeoutException", "TimeoutError", "ConnectTimeout", "ReadTimeout"}:
            return "NETWORK_TIMEOUT"
        if isinstance(e, (ImportError, ModuleNotFoundError)):
            return "PYTHON_DEPENDENCY"
    if any(isinstance(e, (ValueError, TypeError, KeyError)) for e in chain):
        return "INVALID_DATA"
    return "ENGINE_ERROR"


def _failure(exc, stage):
    return json.dumps({"ok": False, "code": classify(exc), "stage": stage})


def checked_generate(config_json, key, mode, item, language, support, topic=""):
    from .mobile_runtime import generate
    try:
        result = generate(config_json, key, mode, item, language, support, topic)
        return json.dumps({"ok": True, "draft": json.loads(result)}, ensure_ascii=False)
    except Exception as exc:
        return _failure(exc, "generation")


def test_connection(config_json, key):
    """One explicit, small request through the selected existing text client."""
    from .provider_session import ProviderConfig, ProviderSession
    from .mobile_runtime import _close
    session = None
    stage = "configuration"
    try:
        cfg = ProviderConfig(api_key=key, **json.loads(config_json))
        stage = "initialization"
        session = ProviderSession(cfg)
        stage = "text_api"
        answer = session.text._generate_text("Reply with only the word OK.", workflow="card")
        if not answer.strip():
            return json.dumps({"ok": False, "code": "EMPTY_RESPONSE", "stage": stage})
        return json.dumps({"ok": True})
    except Exception as exc:
        return _failure(exc, stage)
    finally:
        if session is not None:
            _close(session)
