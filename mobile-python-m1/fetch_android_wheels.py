"""Fetch only the pinned native pydantic-core wheel for each Android ABI.
Experimental Flet binaries; not approved for production deployment.
"""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parent
DEST = ROOT / "wheelhouse"
VERSION = "2.50.4"
INDEX = "https://pypi.flet.dev/"
ABIS = ("arm64_v8a", "x86_64")

def main():
    DEST.mkdir(exist_ok=True)
    env = {k: v for k, v in os.environ.items() if not k.startswith("PIP_")}
    env["PIP_CONFIG_FILE"] = os.devnull
    manifest = []
    for abi in ABIS:
        platform = "android_24_" + abi
        expected = f"pydantic_core-{VERSION}-1-cp313-cp313-{platform}.whl"
        wheel = DEST / expected
        # Always fetch anew so stale local artifacts cannot satisfy the probe.
        for previous in DEST.glob(f"pydantic_core-*-{platform}.whl"):
            previous.unlink()
        subprocess.run(
            [sys.executable, "-m", "pip", "download", "--disable-pip-version-check",
             "--no-cache-dir", "--no-deps", "--only-binary=:all:",
             "--index-url", INDEX, "--platform", platform,
             "--python-version", "3.13", "--implementation", "cp",
             "--abi", "cp313", "--dest", str(DEST), f"pydantic-core=={VERSION}"],
            env=env, check=True,
        )
        if not wheel.is_file():
            raise RuntimeError(f"Expected exact Flet build: {expected}")
        with zipfile.ZipFile(wheel) as archive:
            native = [n for n in archive.namelist() if n.startswith("pydantic_core/") and n.endswith(".so")]
            if not native:
                raise RuntimeError("Missing compiled native extension")
        manifest.append({"filename": expected, "sha256": hashlib.sha256(wheel.read_bytes()).hexdigest(),
                         "source_index": INDEX, "native_files": native})
    (DEST / "wheel_manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(json.dumps(manifest, indent=2))

if __name__ == "__main__":
    main()
