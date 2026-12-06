#!/usr/bin/env python3
"""Package previously built clients and publish matching download checksums."""
from pathlib import Path
import hashlib
import json
import shutil
import zipfile

ROOT = Path(__file__).resolve().parent.parent
DIST = ROOT / "dist"
DIST.mkdir(exist_ok=True)


def archive(destination, base, paths):
    with zipfile.ZipFile(destination, "w", zipfile.ZIP_DEFLATED) as output:
        for path in sorted(paths):
            if path.is_file():
                output.write(path, path.relative_to(base))
    with zipfile.ZipFile(destination) as output:
        assert output.testzip() is None


mac = ROOT / "mac-app"
app = mac / "build/Pocket Clipboard.app"
apk = ROOT / "android-app/app/build/outputs/apk/debug/app-debug.apk"
if not (app / "Contents/MacOS/PocketClipboard").is_file() or not apk.is_file():
    raise SystemExit("Build macOS into mac-app/build/Pocket Clipboard.app and Android assembleDebug first.")

archive(DIST / "pocket-clipboard-macos.zip", app.parent, app.rglob("*"))
archive(DIST / "pocket-clipboard-macos-source.zip", ROOT,
        [*mac.glob("*.swift"), mac / "Info.plist", mac / "build.sh"])
android = ROOT / "android-app"
android_sources = [
    path for path in android.rglob("*")
    if not any(part in {".gradle", "build", ".git"} for part in path.relative_to(android).parts)
    and path.name not in {"local.properties", ".DS_Store"}
    and not path.name.startswith("._")
    and not path.name.endswith((".jks", ".keystore"))
]
archive(DIST / "pocket-clipboard-android-source.zip", ROOT, android_sources)
shutil.copy2(apk, DIST / "pocket-clipboard-android.apk")
shutil.copy2(ROOT / "docs/api.md", DIST / "pocket-clipboard-api.md")
names = ["pocket-clipboard-android-source.zip", "pocket-clipboard-android.apk",
         "pocket-clipboard-api.md", "pocket-clipboard-macos-source.zip", "pocket-clipboard-macos.zip"]
(DIST / "SHA256SUMS.txt").write_text("".join(
    hashlib.sha256((DIST / name).read_bytes()).hexdigest() + "  " + name + "\n" for name in names
))
downloads = ROOT / "public/downloads"
downloads.mkdir(parents=True, exist_ok=True)
for name in [*names, "SHA256SUMS.txt"]:
    shutil.copy2(DIST / name, downloads / name)
version = json.loads((ROOT / "package.json").read_text())["version"]
print(f"Packaged Pocket Clipboard {version}:")
for name in [*names, "SHA256SUMS.txt"]:
    print(f"{name}: {(DIST / name).stat().st_size} bytes")
