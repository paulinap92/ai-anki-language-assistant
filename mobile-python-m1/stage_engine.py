"""Stage unmodified original source and regression tests into a generated directory."""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import subprocess

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
DEST = HERE / "app" / "build" / "staged-python"
PURE = (
    "src/__init__.py",
    "src/ai/__init__.py",
    "src/ai/prompts.py",
    "src/domain/__init__.py",
    "src/domain/languages.py",
    "src/practice/__init__.py",
    "src/practice/service.py",
)
FULL = (
    "src/ai/base.py",
    "src/domain/models.py",
    "src/quality",
    "src/conversation",
)
PURE_TESTS = (
    "tests/practice/test_service.py",
    "tests/ai/test_prompts_topics.py",
    "tests/ai/test_conversation_flashcard_prompts.py",
)
FULL_TESTS = (
    "tests/ai/test_prompt_quality_validation.py",
    "tests/ai/test_grammar_contract_v12_4_5.py",
    "tests/conversation/test_feedback_model_fields.py",
    "tests/conversation/test_session_selection.py",
    "tests/conversation/test_suggestion_separation.py",
    "tests/conversation/test_export_and_audio.py",
)

def stage(mode):
    # Only this fixed generated directory is replaced.
    shutil.rmtree(DEST, ignore_errors=True)
    DEST.mkdir(parents=True)
    hashes = {}
    def copy(rel, output):
        source = REPO / rel
        data = source.read_bytes()
        dest = DEST / output
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)
        hashes[rel] = {"output": str(output), "sha256": hashlib.sha256(data).hexdigest()}
    for rel in PURE + (FULL if mode == "full" else ()):
        path = REPO / rel
        if path.is_dir():
            for child in sorted(path.rglob("*.py")):
                relative = child.relative_to(REPO).as_posix()
                copy(relative, relative)
        else:
            copy(rel, rel)
    test_dir = DEST / "m1_regression"
    test_dir.mkdir()
    (test_dir / "__init__.py").write_text("", encoding="utf-8")
    for rel in PURE_TESTS + (FULL_TESTS if mode == "full" else ()):
        name = Path(rel).name
        output = "m1_regression/" + name
        if (DEST / output).exists():
            raise ValueError(f"Duplicate regression filename: {name}")
        copy(rel, output)
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=REPO, text=True).strip()
    manifest = {"mode": mode, "git_commit": commit, "files": hashes}
    (DEST / "m1_manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(f"Staged {len(hashes)} original files ({mode}) from {commit}")
    return manifest

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--mode", choices=("pure", "full"), required=True)
    stage(parser.parse_args().mode)
