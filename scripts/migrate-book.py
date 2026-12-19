#!/usr/bin/env python3
"""Convert a legacy Manual index to v1 in a new file, preserving unknown fields and recipe order."""
import argparse
import json
from pathlib import Path
import re


def migrate(document, namespace):
    if not re.fullmatch(r"[a-z0-9._-]+", namespace):
        raise ValueError("Invalid resource namespace")
    if document.get("version", 0) not in (0, 1):
        raise ValueError("Unknown manual version")
    identifiers = set()
    mapping = {}
    pages = document.get("pages", [])
    if not pages:
        raise ValueError("No pages")
    for number, page in enumerate(pages, 1):
        key = page.get("key")
        if "id" not in page and not key:
            raise ValueError(f"Page {number} has neither an ID nor a legacy key")
        ident = page["id"] if "id" in page else "article/" + key.replace("@", "")
        if ":" not in ident:
            ident = namespace + ":" + ident
        if not re.fullmatch(r"[a-z0-9._-]+:[a-z0-9._/-]+", ident) or ident in identifiers:
            raise ValueError(f"Invalid or duplicate ID at page {number}: {ident}")
        if key and key in mapping:
            raise ValueError(f"Duplicate key {key}")
        identifiers.add(ident)
        page["id"] = ident
        if key:
            mapping[key] = ident
    for page in pages:
        for part in page.get("parts", []):
            if part.get("type") == "link" and part.get("target") in mapping:
                part["target"] = mapping[part["target"]]
    if "parents" in document:
        rewritten = {mapping.get(k, k): mapping.get(v, v) for k, v in document["parents"].items()}
        if len(rewritten) != len(document["parents"]):
            raise ValueError("Duplicate chapter links after migration")
        document["parents"] = rewritten
    document["version"] = 1
    return document


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("namespace")
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    try:
        book = migrate(json.loads(args.source.read_text(encoding="utf-8")), args.namespace)
        result = json.dumps(book, ensure_ascii=False, indent=2, allow_nan=False) + "\n"
        with args.destination.open("x", encoding="utf-8") as output:
            output.write(result)
        print(f"Converted {len(book['pages'])} pages to Manual v1")
    except (ValueError, TypeError, AttributeError, OSError) as exc:
        parser.error(str(exc))
