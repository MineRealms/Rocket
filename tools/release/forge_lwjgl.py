"""Add the locked LWJGL module path to a separate Forge server argument file."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil


LOCK = json.loads(Path(__file__).with_name("forge-lwjgl.lock.json").read_text(encoding="utf-8"))
PLATFORMS = ("windows", "windows-x86", "windows-arm64", "linux", "linux-arm64", "macos", "macos-arm64")


def verify(path):
    with path.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    if digest != LOCK["sha256"][path.name]:
        raise ValueError(f"SHA-256 mismatch: {path}")


def locate(directory, name):
    matches = [p for p in (directory / name, *directory.glob(f"*/{name}")) if p.is_file()]
    if len(matches) != 1:
        raise ValueError(f"Expected one {name} in {directory} or its immediate subdirectories")
    return matches[0]


def arguments(original, names, windows):
    lines = original.read_text(encoding="utf-8").splitlines()
    if (not lines or not lines[0].startswith("-p libraries/") or
            "--add-modules ALL-MODULE-PATH" not in lines or "--launchTarget forgeserver" not in lines):
        raise ValueError(f"Expected Forge dedicated server arguments: {original}")
    if "lwjgl" in lines[0].lower():
        raise ValueError(f"Module path already contains LWJGL: {original}")
    separator = ";" if windows else ":"
    lines[0] += separator + separator.join(f"libraries/{name}" for name in names)
    newline = "\r\n" if windows else "\n"
    return (newline.join(lines) + newline).encode("utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("server", type=Path, help="Isolated Forge server installation")
    parser.add_argument("--platform", choices=PLATFORMS, required=True, help="Target native library classifier")
    parser.add_argument("--source", type=Path, help="Directory of JARs or Gradle lwjgl/3.3.1 directory")
    parser.add_argument("--check", action="store_true", help="Read-only verification of the existing copy")
    args = parser.parse_args()
    if args.check == bool(args.source):
        parser.error("Choose either --source or --check")
    libraries = args.server / "libraries"
    forge = libraries / "net/minecraftforge/forge" / LOCK["forge"]
    windows = args.platform.startswith("windows")
    prefix = "win" if windows else "unix"
    original = forge / f"{prefix}_args.txt"
    output = forge / f"{prefix}_args-lwjgl.txt"
    version = LOCK["version"]
    names = [f"lwjgl-{version}-natives-{args.platform}.jar", f"lwjgl-{version}.jar"]
    content = arguments(original, names, windows)
    if output.exists() and output.read_bytes() != content:
        raise ValueError(f"Existing arguments differ: {output}")
    inputs = {}
    for name in names:
        path = libraries / name
        if path.exists() or args.check:
            verify(path)
        else:
            source = locate(args.source, name)
            verify(source)
            inputs[path] = source
    for path, source in inputs.items():
        with source.open("rb") as stream, path.open("xb") as target:
            shutil.copyfileobj(stream, target)
        verify(path)
    if not args.check and not output.exists():
        with output.open("xb") as stream:
            stream.write(content)
    if output.read_bytes() != content:
        raise ValueError(f"Argument file mismatch: {output}")
    print(f"Verified {args.platform} LWJGL {version} and Forge {LOCK['forge']}")
    print("@" + output.relative_to(args.server).as_posix())


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError) as exc:
        raise SystemExit(str(exc)) from exc
