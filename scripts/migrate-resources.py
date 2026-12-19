#!/usr/bin/env python3
"""Upgrade a PAT resource root in a new directory. Pass relative Manual paths via --book."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import runpy
import shutil
import subprocess
import tempfile

upgrade_book = runpy.run_path(str(Path(__file__).with_name("migrate-book.py")))["migrate"]


def cli(jar, *args):
    process = subprocess.run(["java", "-jar", jar, *args], capture_output=True,
                             text=True, encoding="utf-8")
    if process.returncode:
        raise ValueError(f"{args[0]} {args[1]} failed\n{process.stdout}{process.stderr}")
    return process.stdout


def layout(report, accent):
    size, *cells = report.splitlines()
    result = ["patgui 2 " + accent + " " + size.replace("x", " ")]
    for cell in cells:
        kind, key, x, y, w, h, slot = cell.split()
        if kind == "INVENTORY":
            if key == "inv.9":
                result.append(f"inventory {x} {y}")
        else:
            result.append(f"{kind.lower()}:{key} {x} {y} {w} {h}")
    return "\n".join(result) + "\n"


def upgrade(file, jar):
    lines = file.read_text(encoding="utf-8").splitlines()
    tokens = [(i, s.partition("//")[0].strip()) for i, s in enumerate(lines)]
    commands = [(i, s) for i, s in tokens if s]
    if not commands:
        return False
    i, header = commands[0]
    if not re.fullmatch(file.suffix[1:] + r"\s+1( #[a-fA-F0-9]{6})?", header):
        return False
    if file.suffix == ".patgui":
        original = cli(jar, "layout", file)
        file.write_text(layout(original, header.split()[2]), encoding="utf-8")
        if file.stat().st_size > 8192 or cli(jar, "layout", file) != original:
            raise ValueError(f"Layout changed in {file}")
    else:
        lines[i] = lines[i].replace("1", "2", 1)
        if file.suffix == ".patc":
            split = next((k for k, s in commands[1:] if not s.startswith(("size ", "background "))), len(lines))
            lines.insert(split, "layer legacy")
            lines.append("end")
        file.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return True


def digest(root):
    return {f.relative_to(root): hashlib.sha256(f.read_bytes()).digest()
            for f in root.rglob("*") if f.is_file()}


def migrate(jar, source, destination, books=()):
    if source.is_symlink() or destination.is_symlink() or destination.exists():
        raise ValueError("Choose a regular source and an unused destination")
    source, destination = source.resolve(), destination.resolve()
    if source in destination.parents or not (source / "assets").is_dir():
        raise ValueError("Expected a root containing assets and an external destination")
    if any(f.is_symlink() or not (f.is_file() or f.is_dir()) for f in source.rglob("*")):
        raise ValueError("Links and special files are not supported")
    cli(jar, "validate", source)
    destination.parent.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory(dir=destination.parent) as tmp:
        base = Path(tmp)
        stage = base / "converted"
        shutil.copytree(source, stage)
        changes = []
        compiled = False
        for file in sorted((stage / "assets").rglob("*")):
            if file.is_file() and file.suffix in {".pat", ".patgui", ".patrig", ".patc"}:
                if upgrade(file, jar):
                    compiled |= file.suffix in {".pat", ".patc"}
                    changes.append(file.relative_to(stage))
        for path in map(Path, books):
            if len(path.parts) < 3 or path.parts[0] != "assets" or ".." in path.parts or path.suffix != ".json":
                raise ValueError(f"Expected assets/namespace/manual.json, got {path}")
            file = stage / path
            document = json.loads(file.read_text(encoding="utf-8"))
            if document.get("version", 0) != 1:
                result = upgrade_book(document, path.parts[1])
                file.write_text(json.dumps(result, indent=2, ensure_ascii=False, allow_nan=False) + "\n",
                                encoding="utf-8")
                changes.append(path)
        cli(jar, "validate", stage)
        if compiled:
            cli(jar, "batch", source, base / "before")
            cli(jar, "batch", stage, base / "after")
            if digest(base / "before") != digest(base / "after"):
                raise ValueError("Generated outputs differ. Original files preserved.")
        stage.rename(destination)
        return changes


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    parser.add_argument("--book", action="append", default=[])
    args = parser.parse_args()
    try:
        paths = migrate(args.jar, args.source, args.destination, args.book)
        print(f"Migrated {len(paths)} files", *paths, sep="\n")
    except (ValueError, TypeError, AttributeError, OSError) as exc:
        parser.error(str(exc))
