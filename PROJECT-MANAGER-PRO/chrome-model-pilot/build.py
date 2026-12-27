"""Create the minimal unpacked Chrome pilot. No account data or credentials."""
from pathlib import Path
import shutil
import sys

root = Path(__file__).resolve().parent
destination = Path(sys.argv[1]).resolve() if len(sys.argv) == 2 else root / "dist"
destination.mkdir(parents=True, exist_ok=True)
for name in ("manifest.json", "recommendation.js", "response-watcher.js", "chat-scroll.js", "panel.js", "update-background.js", "update.html", "update.css", "update.js", "update-core.js"):
    shutil.copyfile(root / name, destination / name)
shutil.copyfile(root / "README.md", destination / "UPDATE.md")
shutil.copyfile(root / "chrome-model-picker.js", destination / "model-picker.js")
print(f"Chrome pilot built: {destination}")
