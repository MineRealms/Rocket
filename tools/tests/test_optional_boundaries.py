"""Architecture guard behavior using isolated Java source fixtures."""

import contextlib
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest

TOOLS = Path(__file__).resolve().parents[1]
if str(TOOLS) not in sys.path:
    sys.path.insert(0, str(TOOLS))

from check_optional_boundaries import (  # noqa: E402
    CONSUMERS, OPTIONAL_PACKAGES, check, main, source_violations,
)


class OptionalBoundaryTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)

    def source(self, relative, code):
        target = self.root / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(code, encoding="utf-8")

    def test_neutral_core_requires_no_optional_mod_sources(self):
        self.source("core/body/Body.java", "import net.minecraft.resources.ResourceLocation;\n"
                    "import net.minecraftforge.common.MinecraftForge; class Body {}")
        self.assertEqual(check(self.root), {"scanned": 1, "violations": [], "result": "PASS"})

    def test_all_optional_imports_and_fully_qualified_references_fail(self):
        for package in OPTIONAL_PACKAGES:
            with self.subTest(package=package):
                for code in (f"import {package}.Thing;", f"class X {{ {package}.Thing x; }}",
                             f"import static {package}.Thing.VALUE;"):
                    found = list(source_violations(code, OPTIONAL_PACKAGES))
                    self.assertEqual([item["package"] for item in found], [package])

    def test_comments_literals_and_text_blocks_are_ignored(self):
        self.source("core/Body.java", '''// import argent_matter.gcyr.X;
/* earth.terrarium.adastra.X
   com.gregtechceu.X */
class Body {
 String x = "com.gtolib.X and escaped \\\" argent_matter.gcyr.X";
 char quote = '\\'';
 String block = """
   argent_matter.gcyr.X com.gregtechceu.X
   escaped closing \\""" earth.terrarium.adastra.X
   """;
}
''')
        self.assertEqual(check(self.root)["violations"], [])

    def test_comment_and_whitespace_gaps_preserve_line_numbers(self):
        code = "/* ignored\n comment */\nimport argent_matter /* gap */ .\n gcyr.X;"
        self.assertEqual(list(source_violations(code, OPTIONAL_PACKAGES)),
                         [{"line": 3, "package": "argent_matter.gcyr"}])

    def test_package_segment_boundaries_and_literal_barrier(self):
        code = ('argent_matter.gcyrish.X; com.gtolibrary.X; '
                'other.argent_matter.gcyr.X; argent_matter "literal" .gcyr.X;')
        self.assertEqual(list(source_violations(code, OPTIONAL_PACKAGES)), [])

    def test_named_consumers_cannot_reach_own_gcyr_adapters(self):
        for consumer in CONSUMERS:
            self.source(consumer, "import cn.minerealms.ImmersiveAstra.gcyr.GcyrPlanets;")
        report = check(self.root)
        self.assertEqual({item["file"] for item in report["violations"]}, CONSUMERS)

    def test_core_cannot_reach_own_optional_adapters(self):
        self.source("core/Body.java", "import cn.minerealms.ImmersiveAstra.compat.gcyr.Provider;")
        self.assertEqual(len(check(self.root)["violations"]), 1)

    def test_gt_is_allowed_for_concrete_consumers_but_not_core(self):
        self.source("launch/gt/LaunchComplexMachine.java", "import com.gregtechceu.gtceu.Machine;")
        self.source("gcyr/GcyrPlanets.java", "import argent_matter.gcyr.Planet;")
        self.assertEqual(check(self.root)["violations"], [])
        self.source("core/Body.java", "import com.gregtechceu.gtceu.Machine;")
        self.assertEqual([item["file"] for item in check(self.root)["violations"]], ["core/Body.java"])

    def run_cli(self):
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            code = main(["--root", str(self.root), "--json"])
        return code, json.loads(output.getvalue())

    def test_cli_success_and_violation_exit_codes(self):
        self.source("core/Body.java", "class Body {}")
        self.assertEqual(self.run_cli()[0], 0)
        self.source("core/Body.java", "import com.gtolib.X;")
        code, report = self.run_cli()
        self.assertEqual(code, 1)
        self.assertEqual(report["result"], "FAIL")

    def test_missing_and_empty_roots_fail_closed(self):
        self.assertEqual(self.run_cli()[0], 2)
        self.root = self.root / "missing"
        self.assertEqual(self.run_cli()[0], 2)


if __name__ == "__main__":
    unittest.main()
