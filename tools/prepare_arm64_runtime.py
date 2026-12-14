#!/usr/bin/env python3
"""Prepare the upstream Android ARM64 runtimes used by V1.0.0."""
import hashlib
import io
import shutil
import tarfile
from pathlib import Path
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1] / "app_pojavlauncher/src/main/assets/components"
RELEASES = "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download"
RUNTIMES = (
    (8, "jre", "9a59124d9791957d55c68be664ab76831f336cf2e1e1cd4414220c6fdbf0e06d"),
    (21, "jre-21", "8d41ec401ee59f7722df60ed991f81ad146e130452804bfdd8a05d3436f7bbfe"),
)

def digest(path):
    sha = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            sha.update(chunk)
    return sha.hexdigest()

for version, component, expected in RUNTIMES:
    destination = ROOT / component
    destination.mkdir(parents=True, exist_ok=True)
    runtime = destination / "bin-arm64.tar.xz"
    if not runtime.is_file() or digest(runtime) != expected:
        partial = destination / "bin-arm64.tar.xz.tmp"
        url = f"{RELEASES}/download_jre{version}/jre{version}-android-arm64.tar.xz"
        try:
            with urlopen(Request(url, headers={"User-Agent": "Amethyst-Android-build"}), timeout=60) as source:
                with partial.open("wb") as target:
                    shutil.copyfileobj(source, target)
            if digest(partial) != expected:
                raise RuntimeError(f"Java {version} runtime SHA-256 mismatch")
            partial.replace(runtime)
        finally:
            partial.unlink(missing_ok=True)
    # The launcher expects a universal archive as well. The ARM64 image already contains all files.
    archive = io.BytesIO()
    with tarfile.open(fileobj=archive, mode="w:xz"):
        pass
    (destination / "universal.tar.xz").write_bytes(archive.getvalue())
    (destination / "version").write_text(f"android-arm64-{runtime.stat().st_size}\n", encoding="utf-8")
    print(f"Prepared Java {version} ARM64")

