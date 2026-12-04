import json
from unittest.mock import Mock
from m2_bridge import diagnostics as d
from m2_bridge import mobile_runtime as rt

def test_safe_status_categories():
    for status, expected in [(401,"AUTH_OR_ACCESS"),(403,"AUTH_OR_ACCESS"),(404,"MODEL_NOT_FOUND"),(429,"QUOTA_OR_RATE_LIMIT"),(503,"PROVIDER_UNAVAILABLE")]:
        e=RuntimeError("secret API key and private response")
        e.status_code=status
        assert d.classify(e)==expected
        report=d._failure(e,"generation")
        assert "secret" not in report

def test_generation_validation_does_not_disclose_raw_response(monkeypatch):
    monkeypatch.setattr(rt,"generate",Mock(side_effect=ValueError("private grammar response")))
    raw=d.checked_generate("{}","secret","grammar","por mucho que","Spanish","Polish")
    assert json.loads(raw)=={"ok":False,"code":"INVALID_DATA","stage":"generation"}
    assert "private" not in raw and "secret" not in raw

def test_success_draft_passes_through(monkeypatch):
    monkeypatch.setattr(rt,"generate",Mock(return_value='{"kind":"grammar","preview":"ok"}'))
    assert json.loads(d.checked_generate("{}","fake","grammar","por mucho que","Spanish","Polish"))["draft"]["preview"]=="ok"
