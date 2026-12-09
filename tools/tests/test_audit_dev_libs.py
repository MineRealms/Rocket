"""Focused tests for the read-only dev library auditor."""

import contextlib
import hashlib
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
import zipfile

TOOLS = Path(__file__).resolve().parents[1]
if str(TOOLS) not in sys.path:
    sys.path.insert(0, str(TOOLS))

from audit_dev_libs import main  # noqa: E402


def jar_bytes(entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as zf:
        for name, content in entries.items():
            zf.writestr(name, content.encode("utf-8") if isinstance(content, str) else content)
    return buffer.getvalue()


def mods_toml(*mods):
    lines = []
    for mod_id, version in mods:
        lines.extend(("[[mods]]", 'modId="%s"' % mod_id, 'version="%s"' % version))
    return "\n".join(lines) + "\n"


def jar_manifest(version):
    return "Manifest-Version: 1.0\nImplementation-Version: %s\n\n" % version


class AuditDevLibsTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)

    def add_jar(self, name, entries, scope="runtime", mods=None):
        data = jar_bytes(entries)
        (self.root / name).write_bytes(data)
        return {
            "file": name,
            "sha256": hashlib.sha256(data).hexdigest(),
            "size": len(data),
            "scope": scope,
            "mods": mods or {},
        }

    def manifest(self, artifacts, name="manifest.json"):
        path = self.root / name
        path.write_text(json.dumps({"schema": 1, "artifacts": artifacts}), encoding="utf-8")
        return path

    def run_cli(self, path, *extra):
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            code = main(["--manifest", str(path), *extra])
        return code, json.loads(output.getvalue())

    def codes(self, report):
        return {item["code"] for item in report["problems"]}

    def test_root_mods_toml_and_compile_library_pass(self):
        art = self.add_jar("core.jar", {
            "META-INF/MANIFEST.MF": jar_manifest("1.2.3"),
            "META-INF/mods.toml": mods_toml(("demomod", "${file.jarVersion}")),
        }, mods={"demomod": "1.2.3"})
        compile_art = self.add_jar("devlib.jar", {"dev/Class.class": b"x"},
                                   scope="compile")
        code, report = self.run_cli(self.manifest([art, compile_art]))
        self.assertEqual(code, 0)
        self.assertEqual(report["result"], "PASS")
        discovered = report["artifacts"][0]["discovered_mods"]
        self.assertEqual(discovered[0]["version"], "1.2.3")
        self.assertEqual(discovered[0]["source"], "core.jar")
        self.assertEqual(report["artifacts"][1]["discovered_mods"], [])

    def test_legacy_description_encoding_is_reported(self):
        metadata = mods_toml(("legacy", "1")).encode("utf-8") + b'# description: \xc8\xcb\n'
        art = self.add_jar("legacy.jar", {"META-INF/mods.toml": metadata}, mods={"legacy": "1"})
        code, report = self.run_cli(self.manifest([art]))
        self.assertEqual(code, 0)
        self.assertIn("LEGACY_ENCODING", {item["code"] for item in report["not_checked"]})

    def test_actual_mandatory_dependency_is_required(self):
        metadata = mods_toml(("parent", "1")) + (
            '[[dependencies.parent]]\nmodId="child"\nmandatory=true\n'
            'versionRange="[2,)"\nside="BOTH"\n')
        parent = self.add_jar("parent.jar", {"META-INF/mods.toml": metadata}, mods={"parent": "1"})
        code, report = self.run_cli(self.manifest([parent]))
        self.assertEqual(code, 1)
        self.assertIn("DEPENDENCY_MISSING", self.codes(report))
        child = self.add_jar("child.jar", {"META-INF/mods.toml": mods_toml(("child", "2"))}, mods={"child": "2"})
        code, report = self.run_cli(self.manifest([parent, child]))
        self.assertEqual(code, 0)

    def test_undeclared_embedded_jar_does_not_provide_a_mod(self):
        metadata = mods_toml(("parent", "1")) + (
            '[[dependencies.parent]]\nmodId="child"\nmandatory=true\n')
        hidden = jar_bytes({"META-INF/mods.toml": mods_toml(("child", "2"))})
        parent = self.add_jar("parent.jar", {"META-INF/mods.toml": metadata, "hidden.jar": hidden}, mods={"parent": "1"})
        code, report = self.run_cli(self.manifest([parent]))
        self.assertEqual(code, 1)
        self.assertIn("DEPENDENCY_MISSING", self.codes(report))

    def test_size_hash_and_missing_jar_fail(self):
        art = self.add_jar("core.jar", {"META-INF/mods.toml": mods_toml()})
        art["size"] += 1
        art["sha256"] = "0" * 64
        missing = dict(art, file="gone.jar", size=0, sha256="0" * 64)
        code, report = self.run_cli(self.manifest([art, missing]))
        self.assertEqual(code, 1)
        self.assertTrue({"SIZE_MISMATCH", "HASH_MISMATCH"} <= self.codes(report))
        self.assertIn("FILE_MISSING", self.codes(report))

    def test_path_escape_and_symlink_outside_root_rejected(self):
        outside = self.root.parent / "outside_audit_dev_libs.jar"
        outside.write_bytes(jar_bytes({}))
        self.addCleanup(outside.unlink, missing_ok=True)
        art = self.add_jar("core.jar", {"META-INF/mods.toml": mods_toml()})
        escape = dict(art, file="../outside_audit_dev_libs.jar")
        link_path = self.root / "linked.jar"
        try:
            link_path.symlink_to(outside)
        except (OSError, NotImplementedError):
            self.skipTest("symlinks are unavailable")
        linked = dict(art, file="linked.jar")
        code, report = self.run_cli(self.manifest([escape, linked]))
        self.assertEqual(code, 1)
        self.assertIn("PATH_ESCAPE", self.codes(report))
        self.assertIn("SYMLINK_OUTSIDE_ROOT", self.codes(report))

    def test_duplicate_active_mod_fails(self):
        first = self.add_jar("a.jar", {"META-INF/mods.toml": mods_toml(("dup", "1"))},
                             scope="runtime", mods={"dup": "1"})
        second = self.add_jar("b.jar", {"META-INF/mods.toml": mods_toml(("dup", "1"))},
                              scope="client", mods={"dup": "1"})
        code, report = self.run_cli(self.manifest([first, second]))
        self.assertEqual(code, 1)
        self.assertIn("DUPLICATE_MOD", self.codes(report))

    def test_jarjar_embedded_dependencies_satisfy_presence_recursively(self):
        nested = jar_bytes({"META-INF/mods.toml": mods_toml(("nested", "3.0"))})
        dep = jar_bytes({
            "META-INF/mods.toml": mods_toml(("dep", "2.0")),
            "META-INF/jarjar/metadata.json": json.dumps({"jars": ["libs/nested.jar"]}),
            "libs/nested.jar": nested,
        })
        art = self.add_jar("core.jar", {
            "META-INF/mods.toml": mods_toml(("rootmod", "1.0")),
            "META-INF/jarjar/metadata.json": json.dumps({"jars": ["libs/dep.jar"]}),
            "libs/dep.jar": dep,
        }, mods={"rootmod": "1.0", "dep": "2.0", "nested": "3.0"})
        code, report = self.run_cli(self.manifest([art]))
        self.assertEqual(code, 0)
        self.assertEqual(report["result"], "PASS")
        entry = report["artifacts"][0]
        self.assertEqual(len(entry["embedded_jars"]), 2)
        found = {mod["id"]: mod["source"] for mod in entry["discovered_mods"]}
        self.assertEqual(found["dep"], "core.jar!libs/dep.jar")
        self.assertEqual(found["nested"], "core.jar!libs/dep.jar!libs/nested.jar")

    def test_missing_mandatory_mod_and_version_mismatch_fail(self):
        art = self.add_jar("core.jar", {"META-INF/mods.toml": mods_toml(("present", "9"))},
                           mods={"present": "1", "absent": "1"})
        code, report = self.run_cli(self.manifest([art]))
        self.assertEqual(code, 1)
        self.assertIn("MOD_MISSING", self.codes(report))
        self.assertIn("VERSION_MISMATCH", self.codes(report))

    def test_maven_range_is_reported_not_checked(self):
        art = self.add_jar("core.jar", {"META-INF/mods.toml": mods_toml(("demomod", "1.0"))},
                           mods={"demomod": "[1.0,2.0)"})
        code, report = self.run_cli(self.manifest([art]))
        self.assertEqual(code, 0)
        self.assertEqual(report["problems"], [])
        self.assertEqual([item["code"] for item in report["not_checked"]], ["MAVEN_RANGE"])

    def test_shaders_flag_controls_shader_requirements(self):
        art = self.add_jar("shader.jar", {"META-INF/mods.toml": mods_toml(("other", "1"))},
                           scope="shader", mods={"sha": "1"})
        path = self.manifest([art])
        self.assertEqual(self.run_cli(path)[0], 0)
        code, report = self.run_cli(path, "--shaders")
        self.assertEqual(code, 1)
        self.assertIn("MOD_MISSING", self.codes(report))

    def test_ignored_mods_are_skipped(self):
        art = self.add_jar("core.jar", {"META-INF/mods.toml": mods_toml()},
                           mods={"forge": "1", "minecraft": "1", "java": "1"})
        code, report = self.run_cli(self.manifest([art]))
        self.assertEqual(code, 0)
        self.assertEqual(report["problems"], [])

    def test_bad_manifest_is_an_error(self):
        path = self.root / "bad.json"
        path.write_text(json.dumps({"schema": 2, "artifacts": []}), encoding="utf-8")
        code, report = self.run_cli(path)
        self.assertEqual(code, 2)
        self.assertEqual(report["result"], "ERROR")

    def test_cli_does_not_write_files(self):
        art = self.add_jar("core.jar", {"META-INF/mods.toml": mods_toml(("demomod", "1"))},
                           mods={"demomod": "1"})
        path = self.manifest([art])
        before = sorted(item.name for item in self.root.iterdir())
        self.run_cli(path, "--shaders")
        self.assertEqual(sorted(item.name for item in self.root.iterdir()), before)


if __name__ == "__main__":
    unittest.main()
