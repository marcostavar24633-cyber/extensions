#!/usr/bin/env python3
"""Package the pilot only; no signing or distribution."""
import argparse
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

here = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
parser.add_argument("--output", type=Path, required=True)
args = parser.parse_args()
with ZipFile(args.output, "w", ZIP_DEFLATED) as out:
    for name, source in (
        ("manifest.json", here / "manifest.json"),
        ("model-picker.js", here.parent / "shared/model-picker.js"),
        ("panel.js", here / "panel.js"),
    ):
        out.writestr(ZipInfo(name), source.read_bytes(), compress_type=ZIP_DEFLATED)
