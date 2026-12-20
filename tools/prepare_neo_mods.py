"""Prepare and verify the locked GCYR NeoForge base or extension profile."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import tempfile
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
LOCKS = ROOT / "docs/audit/1.21"
CACHE = ROOT / ".local-cache/neoforge-1.21.1-official"
PROFILES = {
    "base": ("neoforge-1.21.1.lock.json", "mods"),
    "server": ("server-extras.lock.json", "server-extras"),
    "client": ("client-extras.lock.json", "client-extras"),
}


def verify(path, expected):
    if not path.is_file():
        raise SystemExit(f"Missing artifact: {path}")
    with path.open("rb") as stream:
        digest = hashlib.sha256()
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    if digest.hexdigest() != expected:
        raise SystemExit(f"Incorrect SHA-256 for {path}: expected {expected}, got {digest.hexdigest()}")
    if not zipfile.is_zipfile(path):
        raise SystemExit(f"Invalid archive {path}")


def stage(path, entry, args, archive, download):
    src = args.source / path.name if args.source else None
    if src is not None and src.is_file():
        shutil.copyfile(src, path)
    elif entry.get("archive") == "tc4r" and archive is not None:
        with zipfile.ZipFile(archive) as packed, packed.open(path.name) as contained, path.open("wb") as dst:
            shutil.copyfileobj(contained, dst)
    elif "url" in entry and not args.offline:
        with download.open(entry["url"], timeout=90) as stream, path.open("wb") as dst:
            shutil.copyfileobj(stream, dst)
    else:
        raise SystemExit(f"Missing {entry['file']}. Supply its locked bytes with --source or see docs/audit/1.21/13-local-ports.md.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--profile", choices=PROFILES, default="base")
    parser.add_argument("--output", type=Path, help="Use an isolated output directory instead of the local cache")
    parser.add_argument("--source", type=Path, help="Stage existing artifacts from a directory by their locked names")
    parser.add_argument("--tc-zip", type=Path, help="TC4R runtime archive from the release in the base lock")
    parser.add_argument("--offline", action="store_true", help="Prepare from local files without making network requests")
    parser.add_argument("--check", action="store_true", help="Verify an existing profile without modifying it")
    args = parser.parse_args()
    lock_name, output_name = PROFILES[args.profile]
    lock_path = LOCKS / lock_name
    lock_bytes = lock_path.read_bytes()
    lock = json.loads(lock_bytes)
    output = args.output or CACHE / output_name
    if args.source and not args.source.is_dir():
        parser.error(f"Source directory does not exist: {args.source}")
    if args.tc_zip and args.profile != "base":
        parser.error("--tc-zip is only supported by the base profile")
    if args.check and (args.source or args.tc_zip):
        parser.error("--check verifies --output and does not read a source directory or archive")
    archive = None
    if args.profile == "base" and not args.check:
        release = lock["tc4r"]
        candidate = args.tc_zip or CACHE / release["file"]
        needs_archive = any(
            entry.get("archive") == "tc4r" and not (output / entry["file"]).exists()
            and (not args.source or not (args.source / entry["file"]).is_file())
            for entry in lock["artifacts"]
        )
        if args.tc_zip or needs_archive:
            if not candidate.exists():
                parser.error(f"Pass --tc-zip with {release['file']} from {release['source']}")
            verify(candidate, release["sha256"])
            archive = candidate
    if output.exists() and not output.is_dir():
        parser.error(f"Output is not a directory: {output}")
    locked_jars = {entry["file"] for entry in lock["artifacts"]}
    extra = sorted(path.name for path in output.glob("*") if path.suffix.lower() == ".jar"
                   and path.name not in locked_jars)
    if extra:
        parser.error(f"Unexpected jars in isolated profile: {extra}")
    download = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    for entry in lock["artifacts"]:
        path = output / entry["file"]
        if not args.check and not path.exists():
            output.mkdir(parents=True, exist_ok=True)
            with tempfile.TemporaryDirectory(dir=output) as tmp:
                incoming = Path(tmp) / path.name
                stage(incoming, entry, args, archive, download)
                verify(incoming, entry["sha256"])
                incoming.rename(path)
        else:
            verify(path, entry["sha256"])
        print(f"OK  {entry['modId']}  {entry['file']}")
    marker = output / lock_name
    if args.check:
        if not marker.is_file() or marker.read_bytes() != lock_bytes:
            raise SystemExit(f"Prepare {args.profile} again to refresh {marker}")
    else:
        with tempfile.TemporaryDirectory(dir=output) as tmp:
            staged_lock = Path(tmp) / lock_name
            staged_lock.write_bytes(lock_bytes)
            staged_lock.replace(marker)
    print(output)


if __name__ == "__main__":
    main()
