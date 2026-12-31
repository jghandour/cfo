#!/usr/bin/env python3
"""Unit tests for tools/comments/same-code.py, tools/coverage/verify.py, and tools/check-scope.py."""

from __future__ import annotations

import importlib.util
import json
import subprocess
import tempfile
import unittest
from pathlib import Path

TOOLS_DIR = Path(__file__).resolve().parent


def load_module(name: str, rel_path: str):
    path = TOOLS_DIR / rel_path
    spec = importlib.util.spec_from_file_location(name, path)
    assert spec is not None and spec.loader is not None
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


same_code = load_module("same_code", "comments/same-code.py")
check_scope = load_module("check_scope", "check-scope.py")
coverage_verify = load_module("coverage_verify", "coverage/verify.py")


class SameCodeTests(unittest.TestCase):
    def test_javadoc_change_is_comments_only_not_formatting_only(self):
        old = "package a;\n/** Old text. */\nclass Foo { int x = 1; }\n"
        new = "package a;\n/** New Javadoc text. */\nclass Foo { int x = 1; }\n"
        self.assertTrue(same_code.java_comments_only(old, new))
        self.assertFalse(same_code.java_formatting_only(old, new))

    def test_whitespace_and_import_order_pass_formatting_only(self):
        old = (
            "package a;\n"
            "import b.Two;\n"
            "import a.One;\n"
            "/** Hello\n *  world. */\n"
            "class Foo {\n  int x = 1 + 2;\n}\n"
        )
        new = (
            "package a;\n"
            "import a.One;\n"
            "import b.Two;\n"
            "/** Hello world. */\n"
            "class Foo { int x = 1+2; }\n"
        )
        self.assertTrue(same_code.java_comments_only(old, new))
        self.assertTrue(same_code.java_formatting_only(old, new))

    def test_unused_javadoc_import_allowed_but_dangerous_imports_rejected(self):
        base = "package a;\n/** See {@link Bar}. */\nclass Foo {\n  int run() { return Baz.value(); }\n}\n"
        with_unused = (
            "package a;\nimport x.Bar;\n/** See {@link Bar}. */\nclass Foo {\n  int run() { return Baz.value(); }\n}\n"
        )
        self.assertTrue(same_code.java_comments_only(base, with_unused))

        # Swapped simple name target must fail
        swap_a = "package a;\nimport pkg1.Bar;\nclass Foo {}\n"
        swap_b = "package a;\nimport pkg2.Bar;\nclass Foo {}\n"
        self.assertFalse(same_code.java_comments_only(swap_a, swap_b))

        # Wildcard import added/removed must fail
        wild = "package a;\nimport pkg1.*;\nclass Foo {}\n"
        self.assertFalse(same_code.java_comments_only(swap_a, wild))
        self.assertFalse(same_code.java_comments_only(wild, swap_a))

        # Adding/removing import whose simple name appears in code_tokens must fail
        with_baz = (
            "package a;\nimport x.Baz;\n/** See {@link Bar}. */\nclass Foo {\n  int run() { return Baz.value(); }\n}\n"
        )
        self.assertFalse(same_code.java_comments_only(base, with_baz))
        self.assertFalse(same_code.java_comments_only(with_baz, base))

    def test_code_change_fails(self):
        old = "class Foo { int x = 1; }\n"
        new = "class Foo { int x = 2; }\n"
        self.assertFalse(same_code.java_comments_only(old, new))
        self.assertFalse(same_code.java_formatting_only(old, new))

    def test_markdown_formatting_only(self):
        old = "# Heading\n\nSome long paragraph text here.\n\n| A | B |\n| --- | --- |\n| 1 | 2 |\n"
        wrapped = "# Heading\n\nSome long\nparagraph text\nhere.\n\n| A  | B |\n|----|---|\n| 1  | 2 |\n"
        self.assertTrue(same_code.markdown_formatting_only(old, wrapped))

        word_changed = "# Heading\n\nSome different paragraph text here.\n\n| A | B |\n| --- | --- |\n| 1 | 2 |\n"
        heading_changed = "# Other Heading\n\nSome long paragraph text here.\n\n| A | B |\n| --- | --- |\n| 1 | 2 |\n"
        self.assertFalse(same_code.markdown_formatting_only(old, word_changed))
        self.assertFalse(same_code.markdown_formatting_only(old, heading_changed))

    def test_json_formatting_only(self):
        old = '{"a":1,"b":[2,3]}\n'
        reindented = '{\n  "a": 1,\n  "b": [\n    2,\n    3\n  ]\n}\n'
        changed = '{"a":2,"b":[2,3]}\n'
        self.assertTrue(same_code.json_formatting_only(old, reindented))
        self.assertFalse(same_code.json_formatting_only(old, changed))

    def test_trailing_ws_formatting_only(self):
        old = "line one   \nline two\t\n"
        new = "line one\nline two\n"
        changed = "line one\nline THREE\n"
        self.assertTrue(same_code.trailing_ws_formatting_only(old, new))
        self.assertFalse(same_code.trailing_ws_formatting_only(old, changed))

    def test_cli_modes_in_temp_repo(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            subprocess.run(["git", "-C", str(repo), "init", "-b", "main"], check=True, capture_output=True)
            subprocess.run(["git", "-C", str(repo), "config", "user.email", "t@e.com"], check=True, capture_output=True)
            subprocess.run(["git", "-C", str(repo), "config", "user.name", "T"], check=True, capture_output=True)
            (repo / "A.java").write_text("/** One. */\nclass A {}\n", encoding="utf-8")
            (repo / "doc.md").write_text("# Title\n\nWord one two.\n", encoding="utf-8")
            subprocess.run(["git", "-C", str(repo), "add", "."], check=True, capture_output=True)
            subprocess.run(["git", "-C", str(repo), "commit", "-m", "init"], check=True, capture_output=True)

            (repo / "A.java").write_text("/** One\n *  wrapped. */\nclass A {}\n", encoding="utf-8")
            (repo / "doc.md").write_text("# Title\n\nWord one\ntwo.\n", encoding="utf-8")
            subprocess.run(["git", "-C", str(repo), "commit", "-am", "comment+fmt"], check=True, capture_output=True)

            script = str(TOOLS_DIR / "comments" / "same-code.py")
            # HEAD~1..HEAD has comment word edit ("wrapped"), so --formatting-only fails while default passes on Java alone.
            res_fmt = subprocess.run(
                ["python3", script, "--formatting-only", "HEAD~1", "HEAD"],
                cwd=repo,
                capture_output=True,
                text=True,
            )
            self.assertEqual(res_fmt.returncode, 1)

            # Reset A.java to exact whitespace-only edit
            (repo / "A.java").write_text("/**  One. */\nclass A   {}\n", encoding="utf-8")
            subprocess.run(["git", "-C", str(repo), "commit", "-am", "fmt only"], check=True, capture_output=True)
            res_fmt_ok = subprocess.run(
                ["python3", script, "--formatting-only", "HEAD~2", "HEAD"],
                cwd=repo,
                capture_output=True,
                text=True,
            )
            self.assertEqual(res_fmt_ok.returncode, 0, res_fmt_ok.stdout + res_fmt_ok.stderr)


class CoverageVerifyTests(unittest.TestCase):
    def test_filter_entries_short_fqn_and_unknown(self):
        entries = [
            {"calculator": "com.jagsits.financial.hst.HstCalculator", "tests": ["A"], "classes": []},
            {"calculator": "com.jagsits.financial.estate.ProbateCalculator", "tests": ["B"], "classes": []},
        ]
        by_short = coverage_verify.filter_entries(entries, "HstCalculator")
        self.assertEqual([e["calculator"] for e in by_short], ["com.jagsits.financial.hst.HstCalculator"])
        by_fqn = coverage_verify.filter_entries(entries, "com.jagsits.financial.estate.ProbateCalculator")
        self.assertEqual([e["calculator"] for e in by_fqn], ["com.jagsits.financial.estate.ProbateCalculator"])
        with self.assertRaises(ValueError):
            coverage_verify.filter_entries(entries, "NoSuchCalculator")
        with self.assertRaises(ValueError):
            coverage_verify.filter_entries(entries, " , ")


class CheckScopeTests(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)
        self._git("init", "-b", "main")
        self._git("config", "user.email", "test@example.com")
        self._git("config", "user.name", "Test")

        # Seed minimal repo structure
        self._write("AGENTS.md", "# Rules\n")
        self._write("README.md", "# README\n")
        self._write("pom.xml", "<project/>\n")
        self._write("docs/testing.md", "# Testing\n\nSome text.\n")
        self._write("docs/roadmap.md", "# Roadmap\n\n## HST\n\n- **Item one:** detail.\n")
        self._write("docs/model/hst.md", "# HST\n\nNot covered: docs/model/README.md, Scope.\n")
        self._write("src/main/resources/guide/hst/hst.md", "# HST\n\nGuide text.\n")
        self._write("src/main/resources/scope/hst.json", '{"entries":[]}\n')
        self._write("src/main/resources/ui/hst/index.html", "<html></html>  \n")
        self._write("src/main/resources/ui/planning/example.json", '{"startDate":"2026-01-01"}\n')
        self._write("src/main/resources/reference/hst/2026.json", '{"rate":0.13}\n')
        self._write("src/main/dist/bin/cfo", "#!/bin/sh\necho ok\n")
        self._write("src/main/resources/api/commands.tsv", "hst\tPOST\t/api/v1/hst\n")

        self._write(
            "src/main/java/com/jagsits/financial/common/Money.java",
            "package com.jagsits.financial.common;\n/** Money. */\npublic record Money(long cents) {}\n",
        )
        self._write(
            "src/main/java/com/jagsits/financial/hst/DefaultHstCalculator.java",
            "package com.jagsits.financial.hst;\npublic class DefaultHstCalculator {}\n",
        )
        self._write(
            "src/main/java/com/jagsits/financial/personal/tax/DefaultPersonalTaxCalculator.java",
            "package com.jagsits.financial.personal.tax;\npublic class DefaultPersonalTaxCalculator {}\n",
        )
        self._write(
            "src/main/java/com/jagsits/financial/planning/projection/DefaultProjectionEngine.java",
            "package com.jagsits.financial.planning.projection;\npublic class DefaultProjectionEngine {}\n",
        )
        self._write(
            "src/main/java/com/jagsits/financial/app/guide/GuideController.java",
            "package com.jagsits.financial.app.guide;\npublic class GuideController {}\n",
        )

        # Rule & contract tests
        for cls in ("CitationsTest", "ScopeRulesTest", "ProvincialRulesTest", "ConventionRulesTest", "SpecificationRulesTest"):
            self._write(
                f"src/test/java/com/jagsits/financial/{cls}.java",
                f'package com.jagsits.financial;\nimport org.junit.jupiter.api.Tag;\n@Tag("rules")\nclass {cls} {{}}\n',
            )
        self._write(
            "src/test/java/com/jagsits/financial/TestPackageRulesTest.java",
            'package com.jagsits.financial;\nimport com.tngtech.archunit.junit.ArchTag;\n@ArchTag("rules")\nclass TestPackageRulesTest {}\n',
        )
        self._write(
            "src/test/java/com/jagsits/financial/app/mcp/McpServerTest.java",
            'package com.jagsits.financial.app.mcp;\nimport org.junit.jupiter.api.Tag;\n@Tag("contract")\nclass McpServerTest {}\n',
        )
        self._write(
            "src/test/java/com/jagsits/financial/app/openapi/OpenApiSpecTest.java",
            'package com.jagsits.financial.app.openapi;\nimport org.junit.jupiter.api.Tag;\n@Tag("contract")\nclass OpenApiSpecTest {}\n',
        )
        self._write(
            "src/test/java/com/jagsits/financial/app/guide/GuideControllerTest.java",
            "package com.jagsits.financial.app.guide;\nclass GuideControllerTest {}\n",
        )
        self._write(
            "src/test/java/com/jagsits/financial/app/SourcesControllerTest.java",
            "package com.jagsits.financial.app;\nclass SourcesControllerTest {}\n",
        )
        self._write(
            "src/test/java/com/jagsits/financial/app/ScenarioTest.java",
            "package com.jagsits.financial.app;\nclass ScenarioTest {}\n",
        )
        self._write(
            "src/test/java/com/jagsits/financial/app/ProjectionScenarioChecksTest.java",
            "package com.jagsits.financial.app;\nclass ProjectionScenarioChecksTest {}\n",
        )
        for i in range(1, 8):
            self._write(
                f"src/test/java/com/jagsits/financial/app/ProjectionScenarioChecksShard{i}Test.java",
                f"package com.jagsits.financial.app;\nclass ProjectionScenarioChecksShard{i}Test extends ProjectionScenarioChecksTest {{}}\n",
            )
        self._write(
            "src/test/java/com/jagsits/financial/app/ValidatingCalculatorsBeanConfig.java",
            "package com.jagsits.financial.app;\nclass ValidatingCalculatorsBeanConfig {}\n",
        )
        self._write(
            "src/test/java/com/jagsits/financial/common/testing/FormPrecision.java",
            "package com.jagsits.financial.common.testing;\npublic class FormPrecision {}\n",
        )
        self._write(
            "src/test/java/com/jagsits/financial/hst/HstTestUtils.java",
            "package com.jagsits.financial.hst;\nclass HstTestUtils {}\n",
        )
        self._write(
            "src/test/java/com/jagsits/financial/hst/HstWorkedExamplesTest.java",
            "package com.jagsits.financial.hst;\nclass HstWorkedExamplesTest {}\n",
        )
        self._write(
            "src/test/java/com/jagsits/financial/personal/tax/PersonalTaxTest.java",
            "package com.jagsits.financial.personal.tax;\nclass PersonalTaxTest {}\n",
        )
        self._write(
            "src/test/java/com/jagsits/financial/planning/projection/PlanningTest.java",
            "package com.jagsits.financial.planning.projection;\nclass PlanningTest {}\n",
        )
        self._write(
            "src/test/java/com/jagsits/financial/planning/projection/EstateReturnWithSharesTest.java",
            'package com.jagsits.financial.planning.projection;\nclass EstateReturnWithSharesTest { String p = "src/test/resources/scenarios/projections/estates"; }\n',
        )
        self._write(
            "src/test/resources/specification/coverage-gates.json",
            json.dumps({
                "calculators": [
                    {
                        "calculator": "com.jagsits.financial.hst.HstCalculator",
                        "tests": ["com.jagsits.financial.hst.HstWorkedExamplesTest"],
                        "classes": ["com/jagsits/financial/hst/DefaultHstCalculator"],
                    }
                ]
            }),
        )
        self._write(
            "src/test/resources/scenarios/projections/estates/donations-at-death/request.json",
            '{"a":1}\n',
        )
        self._write("src/test/resources/citations.json", "{}\n")

        self._git("add", ".")
        self._git("commit", "-m", "initial")

    def tearDown(self):
        self._tmp.cleanup()

    def _git(self, *args: str) -> str:
        res = subprocess.run(["git", "-C", str(self.root), *args], capture_output=True, text=True, check=True)
        return res.stdout

    def _write(self, rel: str, content: str) -> None:
        p = self.root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content, encoding="utf-8")

    def _plan(self, phase: str = "post", force_full: bool = False, jdeps_pkg: str | None = "", jdeps_cls: str | None = "") -> dict:
        return check_scope.compute_plan(
            self.root,
            "HEAD",
            phase=phase,
            force_full=force_full,
            dry_run=False,
            jdeps_bin=None,
            jdeps_pkg_output=jdeps_pkg,
            jdeps_cls_output=jdeps_cls,
        )

    def test_unmatched_and_markdown_meta_docs(self):
        # Non-formatted unmatched file -> no Maven boot, no tests, listed in ignored_paths
        self._write(".gitignore", "target/\n")
        self._write(".claude/skills/foo.md", "# Skill\n")
        ign_plan = self._plan()
        self.assertEqual(ign_plan["scope_tier"], "no-checks")
        self.assertEqual(ign_plan["step0_mode"], "none")
        self.assertEqual(ign_plan["test_mode"], "none")
        self.assertEqual(ign_plan["coverage_mode"], "none")
        self.assertFalse(ign_plan["run_counts"])
        self.assertEqual(ign_plan["ignored_paths"], [".claude/skills/foo.md", ".gitignore"])

        # Unmatched .md file -> Markdown format only, no Spotless or Java compile/tests
        self._write("AGENTS.md", "# Rules\n\nUpdated.\n")
        md_plan = self._plan()
        self.assertEqual(md_plan["scope_tier"], "no-checks")
        self.assertEqual(md_plan["step0_mode"], "format-md")
        self.assertEqual(md_plan["test_mode"], "none")
        self.assertEqual(md_plan["coverage_mode"], "none")
        self.assertFalse(md_plan["run_counts"])

    def test_docs_only_and_markdown_format_only(self):
        # Wrapping only -> format-only (Markdown-only formatter)
        self._write("docs/testing.md", "# Testing\n\nSome\ntext.\n")
        fmt_plan = self._plan()
        self.assertEqual(fmt_plan["scope_tier"], "format-only")
        self.assertEqual(fmt_plan["step0_mode"], "format-md")
        self.assertEqual(fmt_plan["test_mode"], "none")

        # Prose edit preserving headings -> format-only (no Java compile or tests)
        self._write("docs/testing.md", "# Testing\n\nChanged prose text.\n")
        prose_plan = self._plan()
        self.assertEqual(prose_plan["scope_tier"], "format-only")
        self.assertEqual(prose_plan["step0_mode"], "format-md")
        self.assertEqual(prose_plan["test_mode"], "none")

        # New design doc outside docs/model/ -> format-only (cannot break existing citations)
        self._git("checkout", "--", "docs/testing.md")
        self._write("docs/designs/new-idea.md", "# New Idea\n\nDetails.\n")
        new_doc_plan = self._plan()
        self.assertEqual(new_doc_plan["scope_tier"], "format-only")
        self.assertEqual(new_doc_plan["step0_mode"], "format-md")
        self.assertEqual(new_doc_plan["test_mode"], "none")
        (self.root / "docs/designs/new-idea.md").unlink()

        # Heading renamed in docs/testing.md -> docs-only (only CitationsTest, no separate test-compile)
        self._write("docs/testing.md", "# Renamed Testing\n\nChanged prose text.\n")
        doc_plan = self._plan()
        self.assertEqual(doc_plan["scope_tier"], "docs-only")
        self.assertEqual(doc_plan["step0_mode"], "format-md")
        self.assertEqual(doc_plan["test_mode"], "selected")
        self.assertEqual(set(doc_plan["selected_tests"].split(",")), {"com.jagsits.financial.CitationsTest"})

        # docs/roadmap.md prose edit preserving anchors -> format-only
        self._git("checkout", "--", "docs/testing.md")
        self._write("docs/roadmap.md", "# Roadmap\n\n## HST\n\n- **Item one:** updated detail.\n- **Item two:** new.\n")
        roadmap_prose = self._plan()
        self.assertEqual(roadmap_prose["scope_tier"], "format-only")
        self.assertEqual(roadmap_prose["step0_mode"], "format-md")
        self.assertEqual(roadmap_prose["test_mode"], "none")

        # docs/roadmap.md removing an anchor -> CitationsTest + ScopeRulesTest only
        self._write("docs/roadmap.md", "# Roadmap\n\n## HST\n\n")
        roadmap_removed = self._plan()
        self.assertEqual(roadmap_removed["scope_tier"], "docs-only")
        self.assertEqual(roadmap_removed["step0_mode"], "format-md")
        self.assertEqual(
            set(roadmap_removed["selected_tests"].split(",")),
            {"com.jagsits.financial.CitationsTest", "com.jagsits.financial.ScopeRulesTest"},
        )

        # docs/model/* prose edit keeping anchors & Scope pointer -> format-only
        self._git("checkout", "--", "docs/roadmap.md")
        self._write("docs/model/hst.md", "# HST\n\nUpdated text.\n\nNot covered: docs/model/README.md, Scope.\n")
        model_prose = self._plan()
        self.assertEqual(model_prose["scope_tier"], "format-only")
        self.assertEqual(model_prose["step0_mode"], "format-md")
        self.assertEqual(model_prose["test_mode"], "none")

        # docs/model/* removing Scope pointer -> SpecificationRulesTest only
        self._write("docs/model/hst.md", "# HST\n\nUpdated text.\n")
        model_no_scope = self._plan()
        self.assertEqual(model_no_scope["scope_tier"], "docs-only")
        self.assertEqual(model_no_scope["step0_mode"], "format-md")
        self.assertEqual(
            set(model_no_scope["selected_tests"].split(",")),
            {"com.jagsits.financial.SpecificationRulesTest"},
        )

    def test_guide_only(self):
        self._write("src/main/resources/guide/hst/hst.md", "# HST\n\nUpdated guide.\n")
        plan = self._plan()
        self.assertEqual(plan["scope_tier"], "guide-only")
        self.assertEqual(plan["step0_mode"], "openapi")
        tests = set(plan["selected_tests"].split(","))
        self.assertIn("com.jagsits.financial.app.guide.GuideFiguresTest", tests)
        self.assertIn("com.jagsits.financial.ProvincialRulesTest", tests)
        self.assertIn("com.jagsits.financial.app.mcp.McpServerTest", tests)
        self.assertFalse(plan["run_counts"])

    def test_comments_only_even_in_common(self):
        self._write(
            "src/main/java/com/jagsits/financial/common/Money.java",
            "package com.jagsits.financial.common;\n/** Detailed Javadoc for Money. */\npublic record Money(long cents) {}\n",
        )
        plan = self._plan()
        self.assertEqual(plan["scope_tier"], "comments-only")
        self.assertEqual(plan["step0_mode"], "compile")
        self.assertEqual(plan["test_mode"], "selected")
        self.assertEqual(plan["coverage_mode"], "none")
        self.assertFalse(plan["run_counts"])
        tests = set(plan["selected_tests"].split(","))
        self.assertIn("com.jagsits.financial.CitationsTest", tests)
        self.assertIn("com.jagsits.financial.ProvincialRulesTest", tests)
        self.assertIn("com.jagsits.financial.ConventionRulesTest", tests)

    def test_ui_only_with_and_without_example_json(self):
        self._write("frontend/src/App.vue", "<template><div /></template>\n")
        plan = self._plan()
        self.assertEqual(plan["scope_tier"], "ui-only")
        self.assertEqual(plan["step0_mode"], "none")
        self.assertEqual(plan["test_mode"], "none")
        self.assertTrue(plan["auto_pages"])
        self.assertEqual(plan["projections_only"], "")
        self.assertEqual(plan["selected_tests"], "")

        self._write("src/main/resources/ui/planning/example.json", '{"startDate":"2027-01-01"}\n')
        plan2 = self._plan()
        self.assertEqual(plan2["step0_mode"], "compile")
        self.assertEqual(plan2["test_mode"], "selected")
        self.assertEqual(plan2["projections_only"], "src/main/resources/ui/planning/example.json")
        tests2 = set(plan2["selected_tests"].split(","))
        self.assertIn("com.jagsits.financial.app.ProjectionScenarioChecksTest", tests2)
        self.assertIn("com.jagsits.financial.app.CalculatorRequestsTest", tests2)

    def test_tools_only(self):
        self._write("tools/check-scope.py", "# changed\n")
        plan = self._plan()
        self.assertEqual(plan["scope_tier"], "tools-only")
        self.assertEqual(plan["step0_mode"], "format")
        self.assertTrue(plan["run_tool_tests"])
        self.assertEqual(plan["syntax_py"], ["tools/check-scope.py"])

    def test_test_only_transitive_fanout_and_coverage_gate(self):
        self._write("src/test/java/com/jagsits/financial/hst/HstTestUtils.java", "package com.jagsits.financial.hst;\nclass HstTestUtils { int v = 1; }\n")
        cls_graph = (
            "   com.jagsits.financial.hst.HstWorkedExamplesTest$1 -> com.jagsits.financial.hst.HstTestUtils test-classes\n"
        )
        plan = self._plan(jdeps_cls=cls_graph)
        self.assertEqual(plan["scope_tier"], "test-only")
        self.assertEqual(plan["step0_mode"], "compile")
        tests = set(plan["selected_tests"].split(","))
        self.assertIn("com.jagsits.financial.hst.HstWorkedExamplesTest", tests)
        self.assertIn("com.jagsits.financial.TestPackageRulesTest", tests)
        self.assertNotIn("com.jagsits.financial.personal.tax.PersonalTaxTest", tests)
        self.assertEqual(plan["coverage_mode"], "selected")
        self.assertEqual(plan["coverage_calculators"], "com.jagsits.financial.hst.HstCalculator")

    def test_test_only_reaching_global_infra_triggers_full(self):
        self._write(
            "src/test/java/com/jagsits/financial/common/testing/FormPrecision.java",
            "package com.jagsits.financial.common.testing;\npublic class FormPrecision { int x; }\n",
        )
        cls_graph = (
            "   com.jagsits.financial.app.ValidatingCalculatorsBeanConfig -> com.jagsits.financial.common.testing.FormPrecision test-classes\n"
        )
        plan = self._plan(jdeps_cls=cls_graph)
        self.assertEqual(plan["scope_tier"], "full")
        self.assertEqual(plan["test_mode"], "full")

    def test_test_resource_projection_scenario_and_citations_without_jdeps(self):
        self._write(
            "src/test/resources/scenarios/projections/estates/donations-at-death/request.json",
            '{"a":2}\n',
        )
        plan = self._plan(jdeps_cls="")
        self.assertEqual(plan["scope_tier"], "test-only")
        self.assertEqual(plan["scenarios_only"], "projections/estates/donations-at-death")
        self.assertEqual(plan["projections_only"], "estates/donations-at-death")
        tests = set(plan["selected_tests"].split(","))
        self.assertIn("com.jagsits.financial.app.ScenarioTest", tests)
        self.assertIn("com.jagsits.financial.app.ProjectionScenarioChecksTest", tests)
        self.assertIn("com.jagsits.financial.planning.projection.EstateReturnWithSharesTest", tests)
        self.assertNotIn("com.jagsits.financial.app.ProjectionScenarioChecksShard1Test", tests)

        # Reset scenario and test checked.md (only ScenarioTest + CitationsTest, no projections or jdeps)
        self._git("checkout", "--", "src/test/resources/scenarios/projections/estates/donations-at-death/request.json")
        self._write(
            "src/test/resources/scenarios/projections/estates/donations-at-death/checked.md",
            "# Hand check\n\nNumbers.\n",
        )
        checked_plan = self._plan(jdeps_pkg=None, jdeps_cls=None)
        self.assertEqual(checked_plan["scope_tier"], "test-only")
        self.assertEqual(checked_plan["step0_mode"], "format-md")
        self.assertEqual(checked_plan["scenarios_only"], "projections/estates/donations-at-death")
        self.assertEqual(checked_plan["projections_only"], "")
        self.assertEqual(
            set(checked_plan["selected_tests"].split(",")),
            {"com.jagsits.financial.CitationsTest", "com.jagsits.financial.app.ScenarioTest"},
        )
        (self.root / "src/test/resources/scenarios/projections/estates/donations-at-death/checked.md").unlink()

        # Test citations.json with jdeps_cls=None (must not require jdeps!)
        self._write("src/test/resources/citations.json", '{"v":1}\n')
        cit_plan = self._plan(jdeps_pkg=None, jdeps_cls=None)
        self.assertEqual(cit_plan["scope_tier"], "test-only")
        self.assertEqual(cit_plan["step0_mode"], "none")
        self.assertEqual(cit_plan["test_mode"], "selected")
        self.assertIn("com.jagsits.financial.CitationsTest", cit_plan["selected_tests"])

    def test_scoped_main_hst_planning_and_app_guide(self):
        pkg_graph = (
            "   com.jagsits.financial.planning.projection -> com.jagsits.financial.hst classes\n"
            "   com.jagsits.financial.app -> com.jagsits.financial.app.guide classes\n"
            "   com.jagsits.financial.app.mcp -> com.jagsits.financial.app.guide classes\n"
        )
        cls_graph = (
            "   com.jagsits.financial.hst.HstWorkedExamplesTest -> com.jagsits.financial.hst.DefaultHstCalculator classes\n"
            "   com.jagsits.financial.planning.projection.PlanningTest -> com.jagsits.financial.planning.projection.DefaultProjectionEngine classes\n"
            "   com.jagsits.financial.personal.tax.PersonalTaxTest -> com.jagsits.financial.personal.tax.DefaultPersonalTaxCalculator classes\n"
        )

        # 1. hst main change -> hst + planning + app + HstCalculator coverage + counts
        self._write(
            "src/main/java/com/jagsits/financial/hst/DefaultHstCalculator.java",
            "package com.jagsits.financial.hst;\npublic class DefaultHstCalculator { int x; }\n",
        )
        hst_plan = self._plan(jdeps_pkg=pkg_graph, jdeps_cls=cls_graph)
        self.assertEqual(hst_plan["scope_tier"], "scoped-main")
        self.assertEqual(hst_plan["step0_mode"], "openapi")
        self.assertTrue(hst_plan["run_counts"])
        self.assertEqual(hst_plan["coverage_mode"], "selected")
        self.assertEqual(hst_plan["coverage_calculators"], "com.jagsits.financial.hst.HstCalculator")
        hst_tests = set(hst_plan["selected_tests"].split(","))
        self.assertIn("com.jagsits.financial.hst.HstWorkedExamplesTest", hst_tests)
        self.assertIn("com.jagsits.financial.planning.projection.PlanningTest", hst_tests)
        self.assertIn("com.jagsits.financial.app.ProjectionScenarioChecksShard1Test", hst_tests)
        self.assertNotIn("com.jagsits.financial.personal.tax.PersonalTaxTest", hst_tests)

        # 2. planning main change -> planning + app + counts, NO JaCoCo coverage
        self._git("checkout", "--", "src/main/java/com/jagsits/financial/hst/DefaultHstCalculator.java")
        self._write(
            "src/main/java/com/jagsits/financial/planning/projection/DefaultProjectionEngine.java",
            "package com.jagsits.financial.planning.projection;\npublic class DefaultProjectionEngine { int x; }\n",
        )
        plan_plan = self._plan(jdeps_pkg=pkg_graph, jdeps_cls=cls_graph)
        self.assertEqual(plan_plan["scope_tier"], "scoped-main")
        self.assertEqual(plan_plan["coverage_mode"], "none")
        self.assertTrue(plan_plan["run_counts"])
        self.assertNotIn("com.jagsits.financial.hst.HstWorkedExamplesTest", plan_plan["selected_tests"])

        # 3. app.guide main change -> app.guide + app.mcp + SourcesControllerTest, NO counts, NO shards
        self._git("checkout", "--", "src/main/java/com/jagsits/financial/planning/projection/DefaultProjectionEngine.java")
        self._write(
            "src/main/java/com/jagsits/financial/app/guide/GuideController.java",
            "package com.jagsits.financial.app.guide;\npublic class GuideController { int x; }\n",
        )
        guide_plan = self._plan(jdeps_pkg=pkg_graph, jdeps_cls=cls_graph)
        self.assertEqual(guide_plan["scope_tier"], "scoped-main")
        self.assertFalse(guide_plan["run_counts"])
        self.assertEqual(guide_plan["coverage_mode"], "none")
        guide_tests = set(guide_plan["selected_tests"].split(","))
        self.assertIn("com.jagsits.financial.app.guide.GuideControllerTest", guide_tests)
        self.assertIn("com.jagsits.financial.app.mcp.McpServerTest", guide_tests)
        self.assertIn("com.jagsits.financial.app.SourcesControllerTest", guide_tests)
        self.assertNotIn("com.jagsits.financial.app.ProjectionScenarioChecksTest", guide_tests)

    def test_full_triggers_and_jdeps_fallback(self):
        # common/ code change -> full
        self._write(
            "src/main/java/com/jagsits/financial/common/Money.java",
            "package com.jagsits.financial.common;\n/** Money. */\npublic record Money(long cents, int extra) {}\n",
        )
        self.assertEqual(self._plan()["scope_tier"], "full")
        self._git("checkout", "--", "src/main/java/com/jagsits/financial/common/Money.java")

        # pom.xml change -> full
        self._write("pom.xml", "<project><!-- edit --></project>\n")
        self.assertEqual(self._plan()["scope_tier"], "full")
        self._git("checkout", "--", "pom.xml")

        # reference/ change -> full
        self._write("src/main/resources/reference/hst/2026.json", '{"rate":0.14}\n')
        self.assertEqual(self._plan()["scope_tier"], "full")
        self._git("checkout", "--", "src/main/resources/reference/hst/2026.json")

        # jdeps failure on MAIN_JAVA -> conservative fallback to full
        self._write(
            "src/main/java/com/jagsits/financial/hst/DefaultHstCalculator.java",
            "package com.jagsits.financial.hst;\npublic class DefaultHstCalculator { int y; }\n",
        )
        fallback = check_scope.compute_plan(
            self.root,
            "HEAD",
            phase="post",
            force_full=False,
            dry_run=True,
            jdeps_bin="/nonexistent/jdeps",
            jdeps_pkg_output=None,
            jdeps_cls_output=None,
        )
        self.assertEqual(fallback["scope_tier"], "full")
        self.assertEqual(fallback["test_mode"], "full")
        self.assertEqual(fallback["coverage_mode"], "all")
        self.assertTrue(fallback["run_counts"])


if __name__ == "__main__":
    unittest.main()
