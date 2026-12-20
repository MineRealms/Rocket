"""Check D0 Java package boundaries without loading any optional mod.

This is a lexical source check, not Java type resolution or a bytecode audit.
It checks explicit imports and qualified references, ignoring comments and
string/character/text-block literals. It does not resolve simple names or
reflection strings, and Java's pre-lexing Unicode escapes are not expanded.
--root is the cn/minerealms/ImmersiveAstra source package directory.
"""

import argparse
import json
from pathlib import Path
import re
import sys


REPOSITORY = Path(__file__).resolve().parents[1]
DEFAULT_ROOTS = tuple(REPOSITORY / loader / "src/main/java/cn/minerealms/ImmersiveAstra"
                      for loader in ("forge", "common"))
OPTIONAL_PACKAGES = (
    "argent_matter.gcyr", "earth.terrarium.adastra",
    "com.gregtechceu", "com.gtolib",
)
OWN_GCYR_PACKAGES = (
    "cn.minerealms.ImmersiveAstra.gcyr",
    "cn.minerealms.ImmersiveAstra.compat.gcyr",
)
CONSUMERS = frozenset((
    "dimension/PlanetRegistry.java", "rocket/RocketEntity.java",
    "client/render/EarthOrbitVisuals.java", "launch/gt/LaunchComplexMachine.java",
))
TOKEN = re.compile(r"[\w$]+|[^\s]", re.UNICODE)


def tokenize_java(source):
    """Yield (token, line) pairs; literals remain a non-identifier barrier."""
    i, line = 0, 1
    while i < len(source):
        if source.startswith("//", i):
            end = source.find("\n", i + 2)
            i = len(source) if end == -1 else end
        elif source.startswith("/*", i):
            end = source.find("*/", i + 2)
            end = len(source) if end == -1 else end + 2
            line += source.count("\n", i, end)
            i = end
        elif source[i] in "\"'":
            start_line = line
            delimiter = '"""' if source.startswith('"""', i) else source[i]
            end = i + len(delimiter)
            while end < len(source):
                if source[end] == "\\":
                    end += 2
                elif source.startswith(delimiter, end):
                    end += len(delimiter)
                    break
                else:
                    end += 1
            end = min(end, len(source))
            line += source.count("\n", i, end)
            i = end
            yield "<literal>", start_line
        elif source[i].isspace():
            line += source[i] == "\n"
            i += 1
        else:
            match = TOKEN.match(source, i)
            yield match.group(), line
            i = match.end()


def source_violations(source, forbidden):
    tokens = list(tokenize_java(source))
    patterns = [(package, package.replace(".", " . ").split()) for package in forbidden]
    for index, (token, line) in enumerate(tokens):
        # A package starts at the beginning of a qualified name, not in its middle.
        if index and tokens[index - 1][0] == ".":
            continue
        for package, pattern in patterns:
            if token != pattern[0]:
                continue
            candidate = [value for value, _ in tokens[index:index + len(pattern)]]
            if candidate == pattern:
                yield {"line": line, "package": package}


def check(root):
    root = Path(root)
    if not root.is_dir():
        raise ValueError(f"Source package directory does not exist: {root}")
    files = sorted(root.rglob("*.java"))
    violations, scanned = [], 0
    for path in files:
        relative = path.relative_to(root)
        core = relative.parts[0] == "core"
        consumer = relative.as_posix() in CONSUMERS
        if not (core or consumer):
            continue
        scanned += 1
        forbidden = OPTIONAL_PACKAGES + OWN_GCYR_PACKAGES if core else OWN_GCYR_PACKAGES
        for violation in source_violations(path.read_text(encoding="utf-8-sig"), forbidden):
            violations.append({"file": relative.as_posix(), **violation})
    if not scanned:
        raise ValueError(f"No scoped Java sources found in: {root}")
    return {"scanned": scanned, "violations": violations,
            "result": "FAIL" if violations else "PASS"}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, help="Java package root to check instead of Forge and common sources")
    parser.add_argument("--json", action="store_true", help="Emit a machine-readable summary")
    args = parser.parse_args(argv)
    try:
        if args.root is not None:
            report = check(args.root)
        else:
            reports = [(root, check(root)) for root in DEFAULT_ROOTS]
            violations = [
                {**violation, "file": (root / violation["file"]).relative_to(REPOSITORY).as_posix()}
                for root, result in reports for violation in result["violations"]
            ]
            report = {"scanned": sum(result["scanned"] for _, result in reports),
                      "violations": violations, "result": "FAIL" if violations else "PASS"}
    except (OSError, UnicodeError, ValueError) as error:
        report = {"result": "ERROR", "error": str(error)}
        code = 2
    else:
        code = bool(report["violations"])
    if args.json:
        print(json.dumps(report, indent=2))
    elif code == 2:
        print(f"ERROR: {report['error']}", file=sys.stderr)
    else:
        print(f"{report['result']}: {report['scanned']} scoped Java files, "
              f"{len(report['violations'])} violations")
        for violation in report["violations"]:
            print(f"{violation['file']}:{violation['line']}: {violation['package']}")
    return code


if __name__ == "__main__":
    sys.exit(main())
