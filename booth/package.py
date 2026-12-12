#!/usr/bin/env python3
"""Package a tested production build; does not build, install or use the network."""
import argparse
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile


ROOT = Path(__file__).resolve().parents[1]
DIST = ROOT / "build/dist/js/productionExecutable"
GAME_FILES = (
    "index.html",
    "shotcall.svg",
    "shotcall.js",
    "shotcall.js.map",
    "styles.css",
    "fonts/barlow-condensed-latin-600-normal.woff2",
    "fonts/barlow-condensed-latin-700-normal.woff2",
    "fonts/barlow-latin-400-normal.woff2",
    "fonts/barlow-latin-500-normal.woff2",
    "fonts/barlow-latin-600-normal.woff2",
    "fonts/OFL.txt",
)


def make_zip(dist: Path, output: Path):
    files = {f"game/{name}": dist / name for name in GAME_FILES}
    files.update({
        "launch.py": ROOT / "booth/launch.py",
        "START-HERE.md": ROOT / "booth/README.md",
        "LICENSE": ROOT / "LICENSE",
    })
    for name, file in files.items():
        if not file.is_file() or file.stat().st_size == 0:
            raise ValueError(f"{name} missing or empty; run ./gradlew jsBrowserDistribution first.")
    output.parent.mkdir(parents=True, exist_ok=True)
    # Exclusive creation protects the operator's previous known-good kit.
    with ZipFile(output, "x", ZIP_DEFLATED) as archive:
        for name, file in sorted(files.items()):
            archive.writestr(name, file.read_bytes())


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("output", type=Path, help="path for a new .zip file")
    options = cli.parse_args()
    try:
        make_zip(DIST, options.output)
    except (OSError, ValueError) as error:
        cli.error(str(error))
    print(options.output)


if __name__ == "__main__":
    main()
