"""Offline SDK dependency experiment, only pinned Flet jiter for both ABIs."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import zipfile

DEST = Path(__file__).resolve().parent / "wheelhouse"
INDEX = "https://pypi.flet.dev/"
VERSION = "0.19.0"

def main():
    DEST.mkdir(exist_ok=True)
    env = {k: v for k, v in os.environ.items() if not k.startswith("PIP_")}
    env["PIP_CONFIG_FILE"] = os.devnull
    manifest = []
    for abi in ("arm64_v8a", "x86_64"):
        platform = "android_24_" + abi
        expected = f"jiter-{VERSION}-1-cp313-cp313-{platform}.whl"
        wheel = DEST / expected
        for previous in DEST.glob(f"jiter-*-{platform}.whl"):
            previous.unlink()
        subprocess.run(
            [sys.executable, "-m", "pip", "download", "--disable-pip-version-check",
             "--no-cache-dir", "--no-deps", "--only-binary=:all:",
             "--index-url", INDEX, "--platform", platform,
             "--python-version", "3.13", "--implementation", "cp",
             "--abi", "cp313", "--dest", str(DEST), f"jiter=={VERSION}"],
            env=env, check=True,
        )
        if not wheel.is_file():
            raise RuntimeError(f"Expected exact Flet build: {expected}")
        with zipfile.ZipFile(wheel) as archive:
            native = [n for n in archive.namelist() if n.startswith("jiter/") and n.endswith(".so")]
            if not native:
                raise RuntimeError("Missing compiled native extension")
        manifest.append({"filename": expected, "sha256": hashlib.sha256(wheel.read_bytes()).hexdigest(),
                         "source_index": INDEX, "native_files": native})
    (DEST / "jiter_manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(json.dumps(manifest, indent=2))

if __name__ == "__main__":
    main()
