"""Read-only audit of development library jars listed in a JSON manifest.

The manifest is read from --manifest and every "file" is resolved next to
that manifest. For each jar this tool verifies size and SHA-256, parses Forge
META-INF/mods.toml (tomllib with a tomli fallback), resolves the
${file.jarVersion} token through the jar manifest headers, and walks embedded
jars described by jarjar metadata. Active modIds declared by runtime/client
artifacts (and shader artifacts with --shaders) must be present, and root
level active modIds must be unique. Compile-only libraries may omit
mods.toml entirely.

Maven version ranges are deliberately not evaluated; they are listed under
"not_checked". forge, minecraft and java are ignored. Nothing is written.
"""

import argparse
import hashlib
import io
import json
import re
import sys
import zipfile
from pathlib import Path

try:
    import tomllib
except ImportError:
    try:
        import tomli as tomllib
    except ImportError:
        tomllib = None

SCHEMA = 1
SCOPES = frozenset(("runtime", "client", "shader", "compile"))
ACTIVE_BASE = frozenset(("runtime", "client"))
IGNORED_MODS = frozenset(("forge", "minecraft", "java"))
HASH_RE = re.compile(r"^[0-9a-fA-F]{64}$")
JAR_VERSION_TOKEN = "${file.jarVersion}"
MAX_EMBED_DEPTH = 8


class ManifestError(Exception):
    """Raised when the manifest itself cannot be trusted."""


def add_problem(report, code, file, message):
    report["problems"].append({"code": code, "file": file, "message": message})


def add_not_checked(report, code, file, message):
    report["not_checked"].append({"code": code, "file": file, "message": message})


def valid_basename(name):
    return (isinstance(name, str) and bool(name) and name not in (".", "..")
            and "/" not in name and "\\" not in name and ":" not in name
            and Path(name).name == name)


def is_version_range(value):
    if not isinstance(value, str):
        return False
    value = value.strip()
    return len(value) >= 2 and value[0] in "[(" and value[-1] in "])"


def is_within(root, path):
    try:
        path.relative_to(root)
        return True
    except ValueError:
        return False


def load_manifest(path):
    manifest = Path(path)
    if not manifest.is_file():
        raise ManifestError("manifest not found: %s" % manifest)
    try:
        data = json.loads(manifest.read_text(encoding="utf-8-sig"))
    except (OSError, UnicodeError, ValueError) as error:
        raise ManifestError("cannot read manifest: %s" % error)
    if not isinstance(data, dict):
        raise ManifestError("manifest must be a JSON object")
    if data.get("schema") != SCHEMA:
        raise ManifestError("unsupported schema: %r" % (data.get("schema"),))
    artifacts = data.get("artifacts")
    if not isinstance(artifacts, list):
        raise ManifestError("artifacts must be a list")
    for index, artifact in enumerate(artifacts):
        if not isinstance(artifact, dict):
            raise ManifestError("artifact %d must be an object" % index)
        if not isinstance(artifact.get("file"), str) or not artifact["file"]:
            raise ManifestError("artifact %d has no file name" % index)
        if not isinstance(artifact.get("sha256"), str) or not HASH_RE.match(artifact["sha256"]):
            raise ManifestError("artifact %d has an invalid sha256" % index)
        size = artifact.get("size")
        if isinstance(size, bool) or not isinstance(size, int) or size < 0:
            raise ManifestError("artifact %d has an invalid size" % index)
        if artifact.get("scope") not in SCOPES:
            raise ManifestError("artifact %d has an invalid scope" % index)
        mods = artifact.get("mods")
        if not isinstance(mods, dict) or any(
                not isinstance(key, str) or not key or not isinstance(value, str)
                for key, value in mods.items()):
            raise ManifestError("artifact %d has an invalid mods map" % index)
    return manifest.resolve(), artifacts


def find_entry(names, target):
    wanted = target.lower()
    for name in names:
        if name.lower() == wanted:
            return name
    return None


def manifest_attrs(data):
    text = data.decode("utf-8", "replace")
    unfolded = []
    for line in text.splitlines():
        if not line:
            break
        if line[0] in " \t" and unfolded:
            unfolded[-1] += line.strip()
        else:
            unfolded.append(line)
    attrs = {}
    for line in unfolded:
        if ":" in line:
            key, value = line.split(":", 1)
            attrs[key.strip().lower()] = value.strip()
    return attrs


def parse_mods_toml(text, attrs):
    if tomllib is None:
        raise RuntimeError("no TOML parser available (need Python 3.11 tomllib or tomli)")
    data = tomllib.loads(text)
    mods, unresolved = [], []
    jar_version = attrs.get("implementation-version")
    for entry in data.get("mods", []):
        if not isinstance(entry, dict):
            continue
        mod_id = entry.get("modId")
        if not isinstance(mod_id, str) or not mod_id:
            continue
        raw = entry.get("version")
        version = raw
        if isinstance(raw, str) and JAR_VERSION_TOKEN in raw:
            if jar_version:
                version = raw.replace(JAR_VERSION_TOKEN, jar_version)
            else:
                unresolved.append(mod_id)
                version = raw.replace(JAR_VERSION_TOKEN, "")
        if not isinstance(version, str):
            version = "" if version is None else str(version)
        version = version.strip()
        mods.append({"id": mod_id, "version": version or None})
    return mods, unresolved


def decode_metadata(data):
    # Forge's UTF-8 Reader replaces malformed description bytes in legacy ports.
    return data.decode("utf-8-sig", errors="replace")


def metadata_paths(raw):
    if isinstance(raw, list):
        items = raw
    elif isinstance(raw, dict):
        items = []
        for key in ("jars", "embedded", "embeddedJars", "entries", "files"):
            if isinstance(raw.get(key), list):
                items = raw[key]
                break
        else:
            if any(key in raw for key in ("path", "file", "name", "jar")):
                items = [raw]
    else:
        items = []
    paths = []
    for item in items:
        if isinstance(item, str):
            paths.append(item)
        elif isinstance(item, dict):
            for key in ("path", "file", "name", "jar"):
                if isinstance(item.get(key), str):
                    paths.append(item[key])
                    break
    return paths


def normalize_entry(name):
    name = name.replace("\\", "/").strip()
    while name.startswith("./"):
        name = name[2:]
    return name.lstrip("/")


def embedded_names(zf, names):
    meta = find_entry(names, "META-INF/jarjar/metadata.json")
    candidates = []
    if meta:
        try:
            raw = json.loads(zf.read(meta).decode("utf-8-sig"))
        except (OSError, UnicodeError, ValueError):
            raw = None
        candidates = metadata_paths(raw)
    found = []
    for item in candidates:
        if not isinstance(item, str) or not item.lower().endswith(".jar"):
            continue
        wanted = normalize_entry(item)
        actual = find_entry(names, wanted)
        if actual and actual not in found:
            found.append(actual)
    return found


def collect_mods(data, label, depth, report, embedded):
    mods = []
    try:
        zf = zipfile.ZipFile(io.BytesIO(data))
    except (zipfile.BadZipFile, OSError) as error:
        add_problem(report, "JAR_ERROR", label, "cannot open jar: %s" % error)
        return mods
    with zf:
        names = zf.namelist()
        mf_name = find_entry(names, "META-INF/MANIFEST.MF")
        attrs = manifest_attrs(zf.read(mf_name)) if mf_name else {}
        toml_name = find_entry(names, "META-INF/mods.toml")
        if toml_name:
            try:
                raw_metadata = zf.read(toml_name)
                text = decode_metadata(raw_metadata)
                try:
                    raw_metadata.decode("utf-8-sig")
                except UnicodeError:
                    add_not_checked(report, "LEGACY_ENCODING", label,
                                    "malformed UTF-8 in upstream metadata; original jar bytes retained")
                parsed, unresolved = parse_mods_toml(text, attrs)
                metadata = tomllib.loads(text)
            except (ValueError, UnicodeError, RuntimeError) as error:
                add_problem(report, "TOML_ERROR", label, "invalid mods.toml: %s" % error)
            else:
                for mod in parsed:
                    mod["source"] = label
                    mods.append(mod)
                for owner, dependencies in metadata.get("dependencies", {}).items():
                    for dependency in dependencies:
                        if dependency.get("mandatory") and dependency.get("modId") not in IGNORED_MODS:
                            report.setdefault("dependencies", []).append({
                                "source": label, "owner": owner,
                                "id": dependency["modId"],
                                "range": dependency.get("versionRange", "*"),
                            })
                for mod_id in unresolved:
                    add_not_checked(
                        report, "JARVERSION_UNRESOLVED", label,
                        "no manifest header for %s of mod %s" % (JAR_VERSION_TOKEN, mod_id))
        if depth >= MAX_EMBED_DEPTH:
            add_not_checked(report, "EMBED_DEPTH_LIMIT", label, "embedded jar depth limit reached")
            return mods
        for name in embedded_names(zf, names):
            child_label = "%s!%s" % (label, name)
            embedded.append(child_label)
            try:
                child = zf.read(name)
            except (OSError, RuntimeError) as error:
                add_problem(report, "JAR_ERROR", child_label, "cannot read embedded jar: %s" % error)
                continue
            mods.extend(collect_mods(child, child_label, depth + 1, report, embedded))
    return mods


def audit(manifest_path, shaders=False):
    manifest, artifacts = load_manifest(manifest_path)
    root = manifest.parent
    report = {
        "schema": SCHEMA,
        "manifest": str(manifest),
        "root": str(root),
        "shaders": bool(shaders),
        "result": "PASS",
        "artifacts": [],
        "problems": [],
        "not_checked": [],
    }
    active = set(ACTIVE_BASE)
    if shaders:
        active.add("shader")
    pairs = []

    for artifact in artifacts:
        file = artifact["file"]
        entry = {
            "file": file,
            "scope": artifact["scope"],
            "declared_mods": dict(artifact["mods"]),
            "discovered_mods": [],
            "embedded_jars": [],
        }
        report["artifacts"].append(entry)
        pairs.append((artifact, entry))
        if not valid_basename(file):
            add_problem(report, "PATH_ESCAPE", file, "file must be a basename without separators")
            continue
        path = root / file
        try:
            resolved = path.resolve(strict=False)
        except OSError:
            resolved = path
        if path.is_symlink() and not is_within(root, resolved):
            add_problem(report, "SYMLINK_OUTSIDE_ROOT", file, "symlink points outside manifest root")
            continue
        if not is_within(root, resolved):
            add_problem(report, "PATH_ESCAPE", file, "jar resolves outside manifest root")
            continue
        if not path.is_file():
            add_problem(report, "FILE_MISSING", file, "jar does not exist or is not a file")
            continue
        actual_size = path.stat().st_size
        if actual_size != artifact["size"]:
            add_problem(report, "SIZE_MISMATCH", file,
                        "expected %d bytes, found %d" % (artifact["size"], actual_size))
        try:
            data = path.read_bytes()
        except OSError as error:
            add_problem(report, "FILE_MISSING", file, "cannot read jar: %s" % error)
            continue
        if hashlib.sha256(data).hexdigest().lower() != artifact["sha256"].lower():
            add_problem(report, "HASH_MISMATCH", file, "sha256 does not match manifest")
        embedded = []
        entry["discovered_mods"] = collect_mods(data, file, 0, report, embedded)
        entry["embedded_jars"] = embedded

    discovered = {}
    discovered_root = {}
    for artifact, entry in pairs:
        if entry["scope"] not in active:
            continue
        for mod in entry["discovered_mods"]:
            discovered.setdefault(mod["id"], []).append((mod["version"], entry["file"]))
            if mod["source"] == entry["file"]:
                discovered_root.setdefault(mod["id"], set()).add(entry["file"])

    declared = {}
    for artifact, entry in pairs:
        if entry["scope"] not in active:
            continue
        for mod_id in artifact["mods"]:
            if mod_id.lower() in IGNORED_MODS:
                continue
            declared.setdefault(mod_id, []).append(entry["file"])
    for mod_id, files in declared.items():
        if len(files) > 1:
            add_problem(report, "DUPLICATE_MOD", None,
                        "mod %s declared by multiple active artifacts: %s"
                        % (mod_id, ", ".join(files)))
    for mod_id, files in discovered_root.items():
        if len(files) > 1:
            add_problem(report, "DUPLICATE_MOD", None,
                        "mod %s found in multiple active root jars: %s"
                        % (mod_id, ", ".join(sorted(files))))

    for artifact, entry in pairs:
        if entry["scope"] not in active:
            continue
        for mod_id, version in artifact["mods"].items():
            if mod_id.lower() in IGNORED_MODS:
                continue
            if is_version_range(version):
                add_not_checked(report, "MAVEN_RANGE", entry["file"],
                                "version range %s for mod %s not checked" % (version, mod_id))
                continue
            matches = discovered.get(mod_id, [])
            if not matches:
                add_problem(report, "MOD_MISSING", entry["file"],
                            "mod %s is not present in active jars" % mod_id)
                continue
            if not version:
                continue
            found = sorted({value for value, _ in matches if value})
            if any(value == version.strip() for value in found):
                continue
            if found:
                add_problem(report, "VERSION_MISMATCH", entry["file"],
                            "mod %s declared %s, found %s"
                            % (mod_id, version.strip(), ", ".join(found)))
            else:
                add_not_checked(report, "VERSION_UNRESOLVED", entry["file"],
                                "no resolvable version for mod %s" % mod_id)

    active_files = {entry["file"] for artifact, entry in pairs if entry["scope"] in active}
    for dependency in report.get("dependencies", []):
        if dependency["source"].split("!", 1)[0] not in active_files:
            continue
        if dependency["id"] not in discovered:
            add_problem(report, "DEPENDENCY_MISSING", dependency["source"],
                        "%s requires %s %s" % (dependency["owner"], dependency["id"], dependency["range"]))
        else:
            add_not_checked(report, "DEPENDENCY_RANGE", dependency["source"],
                            "%s requires %s %s; range checked by Forge, not this auditor"
                            % (dependency["owner"], dependency["id"], dependency["range"]))

    report["result"] = "FAIL" if report["problems"] else "PASS"
    return report


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True, type=Path,
                        help="JSON manifest; jars resolve next to this file")
    parser.add_argument("--shaders", action="store_true",
                        help="also require modIds declared by shader artifacts")
    args = parser.parse_args(argv)
    try:
        report = audit(args.manifest, args.shaders)
    except ManifestError as error:
        report = {
            "schema": SCHEMA, "manifest": str(args.manifest), "root": None,
            "shaders": bool(args.shaders), "result": "ERROR",
            "artifacts": [], "problems": [], "not_checked": [],
            "error": str(error),
        }
    report["summary"] = {
        "artifacts": len(report["artifacts"]),
        "problems": len(report["problems"]),
        "not_checked": len(report["not_checked"]),
    }
    if report["result"] == "ERROR":
        code = 2
    elif report["result"] == "FAIL":
        code = 1
    else:
        code = 0
    print(json.dumps(report, indent=2, sort_keys=True))
    return code


if __name__ == "__main__":
    sys.exit(main())
