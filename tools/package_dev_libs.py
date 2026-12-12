"""Maintainer-only snapshot of local runtime artifacts into the checked-in libs bundle."""

import argparse
import hashlib
import io
import json
from pathlib import Path, PurePosixPath
import shutil
import subprocess
import sys
import zipfile

from audit_dev_libs import decode_metadata, manifest_attrs, parse_mods_toml, tomllib

ROOT = Path(__file__).resolve().parents[1]
MDK = ROOT / "forge-1.20.1-47.4.29-mdk"
LIBS = MDK / "libs"
AE2_FORGE_RELEASE_SHA256 = "fbfee05c6674cb6b00fe425e945ca4818d41eb34069b60dcb4a36221a0390fcc"


def cached(home, group, artifact, version):
    matches = sorted((home / "caches/modules-2/files-2.1" / group / artifact / version)
                     .glob("*/%s-%s.jar" % (artifact, version)))
    if len(matches) != 1:
        raise RuntimeError("Expected one cached artifact: %s:%s:%s, found %d"
                           % (group, artifact, version, len(matches)))
    return matches[0]


def source_revision(path):
    return subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=path, text=True).strip()


def licenses(archive, filename):
    for entry in archive.infolist():
        parts = PurePosixPath(entry.filename).parts
        if entry.is_dir() or ".." in parts or entry.filename.startswith("/"):
            continue
        name = parts[-1].lower()
        if name.startswith(("license", "licence", "copying", "notice")):
            destination = LIBS / "licenses" / filename / Path(*parts)
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes(archive.read(entry))


def stage(path, scope, source, data=None, filename=None):
    if data is None:
        data = path.read_bytes()
    filename = filename or path.name
    destination = LIBS / filename
    if not destination.exists() or destination.read_bytes() != data:
        destination.write_bytes(data)
    checksum = hashlib.sha256(data).hexdigest()
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        attrs = manifest_attrs(archive.read("META-INF/MANIFEST.MF")) if "META-INF/MANIFEST.MF" in archive.namelist() else {}
        text = decode_metadata(archive.read("META-INF/mods.toml")) if "META-INF/mods.toml" in archive.namelist() else ""
        metadata = tomllib.loads(text) if text else {}
        mods, unresolved = parse_mods_toml(text, attrs) if metadata else ([], [])
        if unresolved:
            raise RuntimeError("Unresolved mod versions in %s: %s" % (filename, unresolved))
        licenses(archive, filename)
    return {"file": filename, "scope": scope, "size": len(data), "sha256": checksum,
            "mods": {mod["id"]: mod["version"] or "" for mod in mods},
            "coordinate": "local.immersiveastra:%s:%s" % (filename[:-4], checksum[:16]),
            "license": metadata.get("license", "See embedded notices"), "source": source}


def shader_pack():
    source = ROOT / ".local-cache/gcyr-client/shaderpacks/RocketFlow_ROCKET"
    staging = ROOT / ".local-cache/dev-runtime-transaction/shaderpack-stage"
    shutil.copytree(source, staging, dirs_exist_ok=True)
    subprocess.run([sys.executable, "-B", str(ROOT / "tools/install_rocket_shader.py"),
                    "--source", str(staging), "--destination", str(staging)], check=True)
    destination = LIBS / "shaderpacks/RocketFlow_ROCKET.zip"
    destination.parent.mkdir(exist_ok=True)
    with zipfile.ZipFile(destination, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for path in sorted(staging.rglob("*")):
            if not path.is_file() or path.name.endswith((".bak", ".backup")):
                continue
            entry = zipfile.ZipInfo(path.relative_to(staging).as_posix(), date_time=(2026, 1, 1, 0, 0, 0))
            entry.compress_type = zipfile.ZIP_DEFLATED
            archive.writestr(entry, path.read_bytes())
    data = destination.read_bytes()
    return {"file": destination.relative_to(LIBS).as_posix(), "size": len(data),
            "sha256": hashlib.sha256(data).hexdigest(), "scope": "shader",
            "source": "Existing RocketFlow_ROCKET pack plus repository shaderpack-extension overrides"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workspace", type=Path, default=ROOT.parent)
    parser.add_argument("--gradle-home", type=Path, default=Path.home() / ".gradle")
    args = parser.parse_args()
    workspace, home = args.workspace.resolve(), args.gradle_home.resolve()
    profile = ROOT / ".local-cache/gcyr-client/mods"
    downloaded = ROOT / ".local-cache/dev-runtime-transaction"
    pollution = workspace / "Pollution-Unofficial-1.20.1"
    astral = workspace / "AstralSorcery-1.20.1"
    LIBS.mkdir(exist_ok=True)
    inputs = []
    ae2_release = LIBS / "appliedenergistics2-forge-15.4.10.jar"
    if hashlib.sha256(ae2_release.read_bytes()).hexdigest() != AE2_FORGE_RELEASE_SHA256:
        raise RuntimeError(f"Expected the published AE2 Forge 15.4.10 JAR at {ae2_release}")

    def add(path, scope="runtime", source=None):
        if not path.is_file():
            raise FileNotFoundError(path)
        inputs.append((path, scope, source or {"localArtifact": str(path)}))

    add(LIBS / "gcyr-1.20.1-0.2.9-SNAPSHOT+20260908-160032-2c5f875.jar",
        source={"url": "https://github.com/Argent-Matter/gcyr/tree/2c5f87502ba4357ed3ea9f341535a6ad31d3d4c6", "kind": "upstream-ci"})
    for name in ("gtceu-1.20.1-7.5.3.jar", "modularui-mc1.20.1-3.3.1-SNAPSHOT.jar", "assimploader-1.20.1-1.0.0-forge.jar",
                 "configuration-1.20.1-3.1.0-forge.jar"):
        add(profile / name)
    add(pollution / "build/libs/pollution-1.20.1-1.0.0-1.20.1-port.0.1.0.jar",
        source={"url": "https://github.com/MineRealms/Pollution-Unofficial-1.20.1", "commit": source_revision(pollution), "kind": "local-build"})
    add(astral / "build/libs/AstralSorcery-1.20.1.0.jar",
        source={"repository": subprocess.check_output(["git", "remote", "get-url", "origin"], cwd=astral, text=True).strip(), "commit": source_revision(astral), "kind": "local-build"})
    tc = workspace / "tc4r-72-set/1.20.1-forge-20772/release"
    for name in ("thaumcraft-forge-4.2.3.5-1.20.1-port.0.1.0-20772.jar",
                 "forbidden-magic-forge-0.574-1.20.1-port.0.1.0-20766.jar",
                 "tainted-magic-forge-8.1.1-1.20.1-port.0.1.0-20769.jar",
                 "thaumic-tinkerer-forge-2.5-1.20.1-port.0.1.0-20772.jar"):
        add(tc / name, source={"localDistribution": "tc4r-72-set/1.20.1-forge-20772/release", "originalFilename": name})
    add(workspace / "DIFF/mods/curios-forge-5.14.1+1.20.1.jar")
    add(workspace / "DIFF/mods/TerraBlender-forge-1.20.1-3.0.1.10.jar")
    add(downloaded / "Botania-1.20.1-456-FORGE.jar", source={"url": "https://modrinth.com/mod/botania/version/npY4sRWF"})
    add(downloaded / "jei-1.20.1-forge-15.74.0.234.jar", "runtime", {"url": "https://modrinth.com/mod/jei/version/6E4ps2ER"})
    add(ae2_release, source={"url": "https://modrinth.com/mod/ae2/version/7KVs6HMQ", "kind": "upstream-release"})
    for group, artifact, version in (
        ("vazkii.patchouli", "Patchouli", "1.20.1-85-FORGE"),
        ("org.appliedenergistics", "guideme", "20.1.14"),
        ("maven.modrinth", "jade", "11.13.3+forge"),
        ("dev.latvian.mods", "kubejs-forge", "2001.6.5-build.16"),
        ("dev.latvian.mods", "rhino-forge", "2001.2.3-build.10"),
        ("dev.architectury", "architectury-forge", "9.2.14"),
    ):
        add(cached(home, group, artifact, version), source={"maven": "%s:%s:%s" % (group, artifact, version)})
    add(pollution / "local-repo/local/gtnn/gtnn/1.3.10/gtnn-1.3.10.jar")
    add(workspace / "GTCA/build/libs/gtca-1.20.1-2.3.0.jar")
    for name in ("embeddium-0.3.31+mc1.20.1.jar", "oculus-mc1.20.1-1.8.0.jar"):
        add(profile / name, "shader")
    records = [stage(path, scope, source) for path, scope, source in inputs]
    for name, folder, notices in (
        ("pollution", pollution, ["LICENSE"]),
        ("gtnn", workspace / "GTNN", ["LICENSE", "NOTICE", "licenses/LICENSE-Epimorphism-Modern", "licenses/LICENSE-Toast-Killer"]),
    ):
        for notice in notices:
            path = folder / notice
            if path.is_file():
                destination = LIBS / "licenses" / name / notice
                destination.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(path, destination)
    # These exact compile libraries are supplied at runtime by GTM's jarJar metadata.
    with zipfile.ZipFile(profile / "gtceu-1.20.1-7.5.3.jar") as archive:
        for name in ("ldlib-forge-1.20.1-1.0.40.b.jar", "Registrate-MC1.20-1.3.11.jar"):
            records.append(stage(Path(name), "compile", {"embeddedIn": "gtceu-1.20.1-7.5.3.jar", "entry": "META-INF/jarjar/" + name}, archive.read("META-INF/jarjar/" + name)))
    records.sort(key=lambda item: item["file"].lower())
    manifest = {"schema": 1, "minecraft": "1.20.1", "forge": "47.4.29", "artifacts": records,
                "resources": [shader_pack()]}
    (LIBS / "bundle.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=True) + "\n", encoding="utf-8")
    print(json.dumps({"manifest": str(LIBS / "bundle.json"), "artifacts": len(records), "bytes": sum(item["size"] for item in records)}, indent=2))


if __name__ == "__main__":
    main()
