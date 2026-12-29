"""Build unpacked Chrome pilot with pinned, fully local OCR assets. No credentials."""
from pathlib import Path
import gzip
import json
import os
import shutil
import sys

root = Path(__file__).resolve().parent
destination = Path(sys.argv[1]).resolve() if len(sys.argv) == 2 else root / "dist"
destination.mkdir(parents=True, exist_ok=True)
for name in ("manifest.json", "recommendation.js", "response-watcher.js", "chat-scroll.js", "panel.js", "update-background.js", "update.html", "update.css", "update.js", "update-core.js", "visual-reader.js", "visual-background.js", "ocr-result.js", "ocr-page.html", "ocr-page.js"):
    shutil.copyfile(root / name, destination / name)
shutil.copyfile(root / "README.md", destination / "UPDATE.md")
shutil.copyfile(root / "chrome-model-picker.js", destination / "model-picker.js")
modules = Path(os.environ.get("OCR_NODE_MODULES", root.parents[1] / "node_modules"))
for package, version in (("tesseract.js", "7.0.0"), ("tesseract.js-core", "7.0.0")):
    actual = json.loads((modules / package / "package.json").read_text())["version"]
    if actual != version:
        raise ValueError(f"Unexpected {package} version {actual}")
assets = {
    "tesseract.min.js": modules / "tesseract.js/dist/tesseract.min.js",
    "worker.min.js": modules / "tesseract.js/dist/worker.min.js",
    "tesseract-core-lstm.js": modules / "tesseract.js-core/tesseract-core-lstm.js",
    "tesseract-core-lstm.wasm": modules / "tesseract.js-core/tesseract-core-lstm.wasm",
}
for name, source in assets.items():
    shutil.copyfile(source, destination / name)
license_text = ["Tesseract.js 7.0.0", (modules / "tesseract.js/LICENSE.md").read_text(), "Tesseract.js-core 7.0.0", (modules / "tesseract.js-core/LICENSE").read_text()]
for name in ("tesseract.min.js.LICENSE.txt", "worker.min.js.LICENSE.txt"):
    license_text.extend([name, (modules / "tesseract.js/dist" / name).read_text()])
# Local development can use a preinstalled Apache-licensed English tessdata
# file with an explicit license. Only the pinned npm model is used in CI.
if os.environ.get("OCR_ENG_DATA"):
    source = Path(os.environ["OCR_ENG_DATA"])
    license_text.extend(["Local development model (not CI artifact)", Path(os.environ["OCR_ENG_LICENSE"]).read_text()])
    (destination / "eng.traineddata.gz").write_bytes(gzip.compress(source.read_bytes(), mtime=0))
else:
    data = modules / "@tesseract.js-data/eng"
    meta = json.loads((data / "package.json").read_text())
    if meta["version"] != "1.0.0":
        raise ValueError("Unexpected English OCR model version")
    shutil.copyfile(data / "4.0.0_best_int/eng.traineddata.gz", destination / "eng.traineddata.gz")
    license_text.append("@tesseract.js-data/eng 1.0.0: Tesseract English trained data (Apache-2.0), https://github.com/tesseract-ocr/tessdata_best")
    for name in ("LICENSE", "LICENSE.md", "LICENSE.txt", "NOTICE", "NOTICE.md"):
        if (data / name).is_file():
            license_text.extend([name, (data / name).read_text()])
(destination / "OCR-LICENSES.txt").write_text("\n\n".join(license_text), encoding="utf-8")
print(f"Chrome pilot built: {destination}")
