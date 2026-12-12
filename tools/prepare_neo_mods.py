"""Prepare the verified 1.21.1 add-on set for the GCYR NeoForge development runtime."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import tempfile
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
LOCK = ROOT / "docs/audit/1.21/neoforge-1.21.1.lock.json"
CACHE = ROOT / ".local-cache/neoforge-1.21.1-official"


def verify(path, expected):
    if not path.is_file() or hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise SystemExit(f"Missing or incorrect SHA-256 for {path}")
    if not zipfile.is_zipfile(path):
        raise SystemExit(f"Invalid archive {path}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tc-zip", type=Path, help="TC4R runtime archive from the release in the lock")
    parser.add_argument("--check", action="store_true", help="Verify only, without network access")
    args = parser.parse_args()
    lock = json.loads(LOCK.read_text(encoding="utf-8"))
    output = CACHE / "mods"
    release = lock["tc4r"]
    archive = args.tc_zip or CACHE / release["file"]
    missing = [entry for entry in lock["artifacts"] if not (output / entry["file"]).exists()]
    if not args.check and any("archive" in entry for entry in missing):
        if not archive.exists():
            parser.error(f"Pass --tc-zip with {release['file']} from {release['source']}")
        verify(archive, release["sha256"])
    extra = {p.name for p in output.glob("*.jar")} - {e["file"] for e in lock["artifacts"]}
    if extra:
        parser.error(f"Unexpected jars in isolated profile: {sorted(extra)}")
    direct = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    for entry in lock["artifacts"]:
        path = output / entry["file"]
        if not args.check and not path.exists():
            output.mkdir(parents=True, exist_ok=True)
            with tempfile.TemporaryDirectory(dir=output) as tmp:
                incoming = Path(tmp) / path.name
                if entry.get("archive") == "tc4r":
                    with zipfile.ZipFile(archive) as z:
                        incoming.write_bytes(z.read(path.name))
                else:
                    with direct.open(entry["url"], timeout=90) as src, incoming.open("wb") as dst:
                        shutil.copyfileobj(src, dst)
                verify(incoming, entry["sha256"])
                incoming.rename(path)
        verify(path, entry["sha256"])
        print(f"OK  {entry['modId']}  {entry['version']}")
    if not args.check:
        shutil.copyfile(LOCK, output / LOCK.name)
    elif not (output / LOCK.name).is_file() or (output / LOCK.name).read_bytes() != LOCK.read_bytes():
        raise SystemExit("Run prepare_neo_mods.py to refresh the profile lock")
    print(output)


if __name__ == "__main__":
    main()
