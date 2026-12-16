#!/usr/bin/env python3
"""Make a separate local test copy. The original JAR and content files stay untouched."""
from pathlib import Path
import argparse
import hashlib
import re
import zipfile

descriptor = "META-INF/neoforge.mods.toml"
version = "1.1.0"


def convert(source: Path, dest: Path):
    with zipfile.ZipFile(source) as jar:
        names = jar.namelist()
        if len(set(names)) != len(names):
            raise ValueError("Duplicate ZIP entries")
        if any(re.match(r"^META-INF/[^/]+\.(SF|RSA|DSA|EC)$", n, re.I) for n in names):
            raise ValueError("Signed archive. Rebuild from source instead.")
        old = jar.read(descriptor)
        if b'modId="mineenergy"\nversion="0.11.0"' not in old:
            raise ValueError("Expected MineEnergy 0.11.0")
        pin = b'[[dependencies.mineenergy]]\nmodId="pat"\ntype="required"\nversionRange="[1.0.0]"'
        if old.count(pin) != 1:
            raise ValueError("Expected exactly one PAT 1.0.0 dependency")
        updated = old.replace(pin, pin.replace(b"1.0.0", version.encode()))
        with zipfile.ZipFile(dest, "x") as out:
            for info in jar.infolist():
                payload = updated if info.filename == descriptor else jar.read(info)
                out.writestr(info, payload)
        with zipfile.ZipFile(dest) as result, zipfile.ZipFile(source) as original:
            if result.testzip() or result.namelist() != names:
                raise ValueError("Invalid archive")
            for name in names:
                if result.read(name) != (updated if name == descriptor else original.read(name)):
                    raise ValueError("Unexpected change: " + name)
    print("Only the PAT version constraint changed. Keep one MineEnergy JAR in mods/.")
    print(hashlib.sha256(dest.read_bytes()).hexdigest(), dest)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("--out", type=Path, default=Path(f"mineenergy-0.11.0-pat-{version}.jar"))
    args = parser.parse_args()
    convert(args.source, args.out)
