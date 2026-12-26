#!/usr/bin/env python3
"""Package the signed PixiTV APK and a clean source archive into dist/."""
from __future__ import annotations

import hashlib
import shutil
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VERSION = "1.1.0"
APK_SOURCE = ROOT / "app" / "build" / "outputs" / "apk" / "release" / "app-release.apk"
DIST = ROOT / "dist"
APK_NAME = f"PixiTV-v{VERSION}.apk"
SOURCE_NAME = f"PixiTV-{VERSION}-source.zip"

EXCLUDED_DIRS = {
    ".gradle", ".kotlin", "build", ".idea", "local-only", "debug",
    "__pycache__", ".git",
}
EXCLUDED_FILES = {
    "local.properties", "keystore.properties", "*.jks", "*.keystore", "*.p12", "*.pfx",
    "*.log", "*.tmp", "*.apk", "*.aab", "*.dex", "*.class",
}


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def should_exclude(relative: Path) -> bool:
    parts = relative.parts
    if not parts:
        return True
    if parts[0] == "dist":
        return True
    if any(part in EXCLUDED_DIRS for part in parts[:-1]):
        return True
    name = parts[-1]
    if name.endswith((".jks", ".keystore", ".p12", ".pfx", ".log", ".tmp", ".apk", ".aab")):
        return True
    if name in {"local.properties", "keystore.properties"}:
        return True
    return False


def main() -> int:
    if not APK_SOURCE.is_file():
        print(f"Missing release APK: {APK_SOURCE}", file=sys.stderr)
        return 1
    DIST.mkdir(exist_ok=True)
    apk_target = DIST / APK_NAME
    shutil.copy2(APK_SOURCE, apk_target)

    source_target = DIST / SOURCE_NAME
    files = []
    for path in ROOT.rglob("*"):
        if not path.is_file():
            continue
        relative = path.relative_to(ROOT)
        if should_exclude(relative):
            continue
        files.append((relative, path))
    files.sort(key=lambda item: str(item[0]).lower())
    with zipfile.ZipFile(source_target, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for relative, path in files:
            archive.write(path, Path("PixiTV") / relative)
    entries = [apk_target, source_target]
    checksums = "\n".join(f"{sha256(item)}  {item.name}" for item in entries) + "\n"
    (DIST / "SHA256SUMS.txt").write_text(checksums, encoding="utf-8", newline="\n")
    print(f"Packaged {apk_target.name}: {apk_target.stat().st_size:,} bytes")
    print(f"Packaged {source_target.name}: {source_target.stat().st_size:,} bytes, {len(files)} files")
    print(checksums, end="")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
