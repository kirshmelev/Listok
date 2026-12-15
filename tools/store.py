"""Validate the Fastlane source, export Play metadata and a checksummed release kit."""
import hashlib
import os
from pathlib import Path
import shutil
import xml.etree.ElementTree as ET
import zipfile

from PIL import Image

root = Path(__file__).resolve().parents[1]
manifest = ET.parse(root / "AndroidManifest.xml").getroot()
android = "{http://schemas.android.com/apk/res/android}"
version = manifest.attrib[android + "versionName"]
code = manifest.attrib[android + "versionCode"]
tag = os.environ.get("GITHUB_REF", "")
if tag.startswith("refs/tags/") and tag != "refs/tags/v" + version:
    raise ValueError(f"Expected tag v{version}")
titles = {"en-US": "Listok | Simple Docs Viewer", "ru-RU": "Лист | Просмотр документов"}
out = root / "build" / "distribution"
out.mkdir(exist_ok=True, parents=True)
src = root / "fastlane/metadata/android"
for lang, title in titles.items():
    folder = src / lang
    for field, limit in [("title", 50), ("short_description", 80),
                          ("full_description", 4000), ("changelogs/" + code, 500)]:
        value = (folder / (field + ".txt")).read_text(encoding="utf-8").strip()
        if not 0 < len(value) <= limit or len(title) > 30:
            raise ValueError(f"Invalid length for {lang} {field}")
    images = folder / "images"
    shots = sorted((images / "phoneScreenshots").glob("*.png"))
    if not 2 <= len(shots) <= 8:
        raise ValueError(f"Missing screenshots for {lang}")
    for path, size, mode in [(images / "icon.png", (512, 512), "RGBA"),
                              (images / "featureGraphic.png", (1024, 500), "RGB"),
                              *((shot, (1080, 1920), "RGB") for shot in shots)]:
        with Image.open(path) as image:
            if image.size != size or image.mode != mode:
                raise ValueError(f"{path} {image.size} {image.mode}")
            image.verify()

with zipfile.ZipFile(out / "play-metadata.zip", "w", zipfile.ZIP_DEFLATED) as z:
    for lang, title in titles.items():
        for path in sorted((src / lang).rglob("*")):
            if path.is_file():
                data = title.encode("utf-8") if path.name == "title.txt" else path.read_bytes()
                z.writestr(path.relative_to(root).as_posix(), data)

for ext in ("apk", "aab"):
    shutil.copyfile(root / "build" / f"Listok-unsigned.{ext}", out / f"Listok-{version}-unsigned.{ext}")
for name in ["PRIVACY.md", "LICENSE", "distribution/io.alex.listok.yml", "distribution/PUBLISH.md"]:
    shutil.copy(root / name, out)
notes = []
for locale in ("ru-RU", "en-US"):
    notes.append((src / locale / "changelogs" / f"{code}.txt").read_text(encoding="utf-8").strip())
(out / "release.md").write_text("\n\n".join(notes) + "\n", encoding="utf-8")
with (out / "SHA256SUMS").open("w", encoding="utf-8", newline="") as file:
    for path in sorted(out.iterdir()):
        if path.is_file() and path.name != "SHA256SUMS":
            file.write(f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.name}\n")
