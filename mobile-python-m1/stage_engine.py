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

M2 = (
    "src/anki",
    "src/core",
    "src/ocr",
    "src/observability",
    "src/ai/factory.py",
    "src/ai/providers/__init__.py",
    "src/speech/__init__.py",
    "src/speech/factory.py",
    "src/speech/stt.py",
    "src/speech/models.py",
    "src/speech/cache.py",
    "src/speech/service.py",
    "src/speech/voice_presets.py",
    "src/speech/tts/__init__.py",
    "src/speech/tts/base.py",
)
M2_TESTS = (
    "tests/ai/test_batch_grammar_prompt.py",
    "tests/ai/test_grammar_target_first_v12_4_4.py",
    "tests/ai/test_smart_grammar_import_prompt.py",
    "tests/ai/test_vocabulary_import_prompt.py",
    "tests/ai/test_v12_2_4_original_smart_vocab_contract.py",
    "tests/ai/test_v12_2_6_content_driven_candidate_counts.py",
    "tests/anki/test_conversation_deck_reader.py",
    "tests/anki/test_existing_notes.py",
    "tests/anki/test_grammar_target_first_template_v12_4_4.py",
    "tests/core/test_learning_profile.py",
    "tests/core/test_languages.py",
    "tests/ocr/test_html_text_import.py",
    "tests/speech/test_cache.py",
    "tests/speech/test_service.py",
    "tests/speech/test_voice_presets.py",
)

M3 = (
    "src/ai/providers/gemini.py",
    "src/ai/providers/openai_provider.py",
    "src/speech/tts/gemini_tts.py",
    "src/speech/tts/openai_tts.py",
)
M3_TESTS = (
    "tests/ai/test_gemini.py",
    "tests/ai/test_vocabulary_batch_generation.py",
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
    for rel in PURE + (FULL if mode in ("full", "m2", "m3", "m4") else ()) + (M2 if mode in ("m2", "m3", "m4") else ()) + (M3 if mode in ("m3", "m4") else ()):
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
    for rel in PURE_TESTS + (FULL_TESTS if mode in ("full", "m2", "m3", "m4") else ()) + (M2_TESTS if mode in ("m2", "m3", "m4") else ()) + (M3_TESTS if mode in ("m3", "m4") else ()):
        # M2 includes practice/test_service.py and speech/test_service.py.
        # Preserve source bytes and give staged modules unique pytest names.
        # Keep the already validated M1 modes unchanged.
        test_path = Path(rel)
        name = (f"test_{test_path.parent.name}_{test_path.stem.removeprefix('test_')}.py"
                if mode in ("m2", "m3", "m4") else test_path.name)
        output = "m1_regression/" + name
        if (DEST / output).exists():
            raise ValueError(f"Duplicate regression filename: {name}")
        copy(rel, output)
    if mode in ("m2", "m3", "m4"):
        shutil.copytree(HERE / "m2_bridge", DEST / "m2_bridge")
        for path in (HERE / "m2_tests").glob("*.py"):
            dest = test_dir / path.name
            if dest.exists():
                raise ValueError(f"Duplicate M2 bridge test filename: {path.name}")
            shutil.copyfile(path, dest)
    if mode in ("m3", "m4"):
        for path in (HERE / "m3_tests").glob("*.py"):
            dest = test_dir / path.name
            if dest.exists():
                raise ValueError(f"Duplicate M3 regression filename: {path.name}")
            shutil.copyfile(path, dest)
    if mode == "m4":
        for path in (HERE / "m4_tests").glob("*.py"):
            dest = test_dir / path.name
            if dest.exists():
                raise ValueError(f"Duplicate M4 regression filename: {path.name}")
            shutil.copyfile(path, dest)
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=REPO, text=True).strip()
    manifest = {"mode": mode, "git_commit": commit, "files": hashes}
    (DEST / "m1_manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(f"Staged {len(hashes)} original files ({mode}) from {commit}")
    return manifest

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--mode", choices=("pure", "full", "m2", "m3", "m4"), required=True)
    stage(parser.parse_args().mode)
