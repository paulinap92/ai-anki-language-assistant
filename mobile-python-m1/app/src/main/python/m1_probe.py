"""Offline runtime regression probe. No credentials, network or production data."""
import contextlib
import hashlib
import io
import json
import os
from pathlib import Path
import platform
import sys
import tempfile

def run(expected_mode):
    import pytest
    import m1_regression
    root = Path(__file__).parent
    manifest = json.loads((root / "m1_manifest.json").read_text(encoding="utf-8"))
    if manifest["mode"] != expected_mode:
        raise RuntimeError("Engine mode mismatch")
    # Chaquopy may load Python code from an archive. Read exact packaged source
    # bytes via the loader if a normal filesystem path is not available.
    import pkgutil
    verified = 0
    for original, info in manifest["files"].items():
        output = info["output"]
        package, _, name = output.rpartition("/")
        data = pkgutil.get_data(package.replace("/", "."), name)
        if data is None or hashlib.sha256(data).hexdigest() != info["sha256"]:
            raise RuntimeError("Original source hash mismatch: " + original)
        verified += 1
    tests = Path(m1_regression.__file__).parent
    count = {"passed": 0, "failed": 0, "skipped": 0, "collected": 0}
    class Reporter:
        def pytest_collection_finish(self, session):
            count["collected"] = len(session.items)
        def pytest_runtest_logreport(self, report):
            if report.failed:
                count["failed"] += 1
            elif report.skipped:
                count["skipped"] += 1
            elif report.when == "call" and report.passed:
                count["passed"] += 1
    capture = io.StringIO()
    os.environ["PYTEST_DISABLE_PLUGIN_AUTOLOAD"] = "1"
    with tempfile.TemporaryDirectory() as work, contextlib.redirect_stdout(capture), contextlib.redirect_stderr(capture):
        code = pytest.main(["-q", "-p", "no:cacheprovider", "--basetemp", work,
                            "--rootdir", str(tests), "--confcutdir", str(tests),
                            str(tests)], plugins=[Reporter()])
    report = {
        "mode": expected_mode, "python": sys.version, "machine": platform.machine(),
        "commit": manifest["git_commit"], "verified_original_files": verified,
        "exit_code": int(code), **count, "output": capture.getvalue(),
    }
    if expected_mode in ("full", "m2", "m3", "m4"):
        import pydantic
        import pydantic_core
        report["pydantic_version"] = pydantic.__version__
        report["pydantic_core_version"] = pydantic_core.__version__
        if (pydantic.__version__, pydantic_core.__version__) != ("2.14.3", "2.50.4"):
            raise RuntimeError("Unexpected Pydantic dependency versions")
    if expected_mode in ("m3", "m4"):
        from importlib.metadata import version
        report["sdk_versions"] = {name: version(name) for name in ("openai", "google-genai", "jiter")}
    report["ok"] = (int(code) == 0 and count["collected"] > 0
                    and count["passed"] == count["collected"]
                    and count["failed"] == count["skipped"] == 0)
    return json.dumps(report, ensure_ascii=False)
