#!/usr/bin/env python3
"""Classifies git changes into provable verification tiers for tools/check.sh.

    tools/check-scope.py --base <ref> --phase pre|post [--full] [--dry-run] [--format shell|human] [--root <dir>]
"""

from __future__ import annotations

import argparse
import importlib.util
import json
import os
import re
import shlex
import shutil
import subprocess
import sys
from pathlib import Path

BASE_PKG = "com.jagsits.financial"
COMMON_PKG_PREFIX = "src/main/java/com/jagsits/financial/common/"
MAIN_JAVA_ROOT = "src/main/java/"
TEST_JAVA_ROOT = "src/test/java/"
TEST_RES_ROOT = "src/test/resources/"

# ---------------------------------------------------------------------------
# Declarative inclusion masks (evaluated in order; unmatched files run no checks)
# ---------------------------------------------------------------------------

FULL_JAVA_MASKS = (
    "pom.xml",
    ".mvn/**",
    "mvnw",
    "mvnw.cmd",
    ".sdkmanrc",
    "src/main/resources/application*",
    "src/test/resources/config/**",
    "src/test/resources/META-INF/**",
    f"{COMMON_PKG_PREFIX}**",
)
CLI_MASKS = (
    "src/main/dist/bin/cfo",
    "src/main/resources/api/commands.tsv",
    "src/test/java/com/jagsits/financial/app/CfoScriptTest.java",
)
MAIN_JAVA_MASKS = ("src/main/java/**/*.java",)
TEST_JAVA_MASKS = ("src/test/java/**/*.java",)
MAIN_REFERENCE_MASKS = ("src/main/resources/reference/**",)
GUIDE_MASKS = ("src/main/resources/guide/**",)
SCOPE_MASKS = ("src/main/resources/scope/**",)
MANIFEST_MASKS = ("tools/citations/manifests/**",)
TEST_RESOURCE_MASKS = ("src/test/resources/**",)
DOC_MODEL_MASKS = ("docs/model/**",)
DOC_MASKS = ("docs/**",)
DOC_SCOPE_POINTER = "docs/model/README.md, Scope"
FRONTEND_MASKS = ("frontend/**", "src/main/resources/ui/**", "tools/pages/**")
TOOL_COVERAGE_MASKS = ("tools/coverage/**",)
TOOL_BENCHMARK_MASKS = ("tools/benchmark/**",)
TOOL_MARKDOWN_MASKS = ("tools/markdown/**",)
TOOL_CHECK_MASKS = ("tools/check-scope.py", "tools/comments/same-code.py", "tools/test_*.py")
TOOL_OTHER_MASKS = ("tools/**", ".github/**")

# Exact mirror of pom.xml Spotless + tools/markdown/MarkdownFormat.java:
# Maven step0:format runs only when a non-deleted file matches these masks;
# Markdown-only diffs run step0:format-md (skipping Spotless and Maven boot).
SPOTLESS_FORMAT_MASKS = (
    "**/*.java",
    "src/test/resources/scenarios/**/*.json",
    "tools/**/*.mjs",
    "tools/**/*.sh",
    "tools/**/*.py",
    ".github/**/*.yml",
    "**/*.properties",
)
MARKDOWN_FORMAT_MASKS = ("**/*.md",)
FORMAT_MASKS = SPOTLESS_FORMAT_MASKS + MARKDOWN_FORMAT_MASKS
FORMAT_EXCLUDE_PREFIXES = ("target/", "plans/", ".worktrees/", ".claude/", "node_modules/", "download/", "frontend/")

GLOBAL_TEST_INFRA = {
    "src/test/java/com/jagsits/financial/app/FixedClockBeanConfig.java",
    "src/test/java/com/jagsits/financial/app/ValidatingCalculatorsBeanConfig.java",
    "src/test/java/com/jagsits/financial/ImportedClasses.java",
}
GLOBAL_TEST_INFRA_FQNS = {
    f"{BASE_PKG}.app.FixedClockBeanConfig",
    f"{BASE_PKG}.app.ValidatingCalculatorsBeanConfig",
    f"{BASE_PKG}.ImportedClasses",
}
SPECIAL_TESTS = {
    f"{BASE_PKG}.app.openapi.OpenApiSpecTest",
    f"{BASE_PKG}.app.CfoScriptTest",
    f"{BASE_PKG}.app.ProjectionBenchmarkTest",
    f"{BASE_PKG}.app.ProjectionCountsTest",
    f"{BASE_PKG}.app.PlanDumpTest",
}
PROJECTION_CHECK_MAIN = f"{BASE_PKG}.app.ProjectionScenarioChecksTest"
PROJECTION_CHECK_SHARDS = [PROJECTION_CHECK_MAIN] + [
    f"{BASE_PKG}.app.ProjectionScenarioChecksShard{i}Test" for i in range(1, 8)
]
OPENAPI_SPEC_TEST = "src/test/java/com/jagsits/financial/app/openapi/OpenApiSpecTest.java"

T_CITATIONS = f"{BASE_PKG}.CitationsTest"
T_SCOPE_RULES = f"{BASE_PKG}.ScopeRulesTest"
T_SPEC_RULES = f"{BASE_PKG}.SpecificationRulesTest"
T_PROVINCIAL_RULES = f"{BASE_PKG}.ProvincialRulesTest"
T_CONVENTION_RULES = f"{BASE_PKG}.ConventionRulesTest"
T_WIRING_RULES = f"{BASE_PKG}.CalculatorWiringRulesTest"
T_YEAR_COMPLETENESS = f"{BASE_PKG}.ReferenceYearCompletenessTest"
T_GUIDE_FIGURES = f"{BASE_PKG}.app.guide.GuideFiguresTest"
T_GUIDE_FIELDS = f"{BASE_PKG}.app.guide.GuideFieldsTest"
T_GUIDE_CONTROLLER = f"{BASE_PKG}.app.guide.GuideControllerTest"
T_SCOPE_CATALOG = f"{BASE_PKG}.app.guide.ScopeCatalogTest"
T_MCP_SERVER = f"{BASE_PKG}.app.mcp.McpServerTest"
T_SOURCES_CONTROLLER = f"{BASE_PKG}.app.SourcesControllerTest"
T_SCENARIO = f"{BASE_PKG}.app.ScenarioTest"
T_LIFECYCLE = f"{BASE_PKG}.app.LifecycleEventInvariantsTest"
T_CALC_REQUESTS = f"{BASE_PKG}.app.CalculatorRequestsTest"
T_CALC_LAW_CHANGES = f"{BASE_PKG}.planning.projection.CalculatorRequestsUnderLawChangesTest"
T_PREPARED_PLANS = f"{BASE_PKG}.planning.projection.PreparedPlansTest"
T_PTAX_PUBLISHED = f"{BASE_PKG}.personal.tax.PersonalTaxPublishedExamplesTest"

TAG_RE = re.compile(r'@(?:Arch)?Tag\(\s*"(rules|contract)"\s*\)')
IMPORT_RE = re.compile(r"^import\s+(?:static\s+)?(com\.jagsits\.financial\.[\w.]+);", re.M)
DOC_HEADING_RE = re.compile(r"^#{1,6}\s+(.+?)\s*$", re.M)
DOC_BOLD_LEAD_RE = re.compile(r"^-\s+\*\*([^*]+)\*\*", re.M)
NON_APP_UI_FMT_EXTS = (".css", ".html", ".js", ".mjs")
TOOL_FMT_EXTS = (".sh", ".py", ".mjs", ".yml")

_GLOB_CACHE: dict[str, re.Pattern[str]] = {}


def glob_match(path: str, pattern: str) -> bool:
    compiled = _GLOB_CACHE.get(pattern)
    if compiled is None:
        i = 0
        out = ["^"]
        n = len(pattern)
        while i < n:
            if pattern[i : i + 3] == "**/":
                out.append("(?:.*/)?")
                i += 3
            elif pattern[i : i + 3] == "/**" and i + 3 == n:
                out.append("/.*")
                i += 3
            elif pattern[i : i + 2] == "**":
                out.append(".*")
                i += 2
            elif pattern[i] == "*":
                out.append("[^/]*")
                i += 1
            elif pattern[i] == "?":
                out.append("[^/]")
                i += 1
            else:
                out.append(re.escape(pattern[i]))
                i += 1
        out.append("$")
        compiled = re.compile("".join(out))
        _GLOB_CACHE[pattern] = compiled
    return bool(compiled.match(path))


def matches_any(path: str, masks: tuple[str, ...]) -> bool:
    return any(glob_match(path, m) for m in masks)


def needs_spotless_format(status: str, path: str) -> bool:
    if status == "D":
        return False
    if path.startswith(FORMAT_EXCLUDE_PREFIXES):
        return False
    return matches_any(path, SPOTLESS_FORMAT_MASKS)


def needs_markdown_format(status: str, path: str) -> bool:
    if status == "D":
        return False
    if path.startswith(FORMAT_EXCLUDE_PREFIXES):
        return False
    return matches_any(path, MARKDOWN_FORMAT_MASKS)


def needs_maven_format(status: str, path: str) -> bool:
    return needs_spotless_format(status, path) or needs_markdown_format(status, path)


def doc_anchors(text: str) -> set[str]:
    anchors = {re.sub(r"\s+", " ", m.group(1)).strip() for m in DOC_HEADING_RE.finditer(text)}
    anchors.update(re.sub(r"\s+", " ", m.group(1)).strip() for m in DOC_BOLD_LEAD_RE.finditer(text))
    return anchors


def load_same_code():
    path = Path(__file__).resolve().parent / "comments" / "same-code.py"
    spec = importlib.util.spec_from_file_location("same_code", path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"cannot load {path}")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def run_git(root: Path, *args: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        ["git", "-C", str(root), "-c", "core.quotepath=false", *args],
        capture_output=True,
        text=True,
    )


def git_show(root: Path, ref: str, rel_path: str) -> str | None:
    res = run_git(root, "show", f"{ref}:{rel_path}")
    if res.returncode != 0:
        return None
    return res.stdout


def read_worktree(root: Path, rel_path: str) -> str | None:
    p = root / rel_path
    if not p.is_file():
        return None
    try:
        return p.read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError):
        return None


def git_changes(root: Path, base: str) -> list[tuple[str, str]]:
    diff = run_git(root, "diff", "--name-status", base)
    if diff.returncode != 0:
        raise RuntimeError(diff.stderr.strip() or f"git diff against {base} failed")
    changes: list[tuple[str, str]] = []
    seen: set[tuple[str, str]] = set()

    def add(status: str, path: str) -> None:
        if path and (status, path) not in seen:
            seen.add((status, path))
            changes.append((status, path))

    for line in diff.stdout.splitlines():
        if not line:
            continue
        parts = line.split("\t")
        status = parts[0]
        if status.startswith("R") and len(parts) >= 3:
            add("D", parts[1])
            add("A", parts[2])
        elif status.startswith("C") and len(parts) >= 3:
            add("A", parts[2])
        elif len(parts) >= 2:
            add(status[0], parts[-1])

    untracked = run_git(root, "ls-files", "--others", "--exclude-standard")
    if untracked.returncode != 0:
        raise RuntimeError(untracked.stderr.strip() or "git ls-files failed")
    for path in untracked.stdout.splitlines():
        add("A", path)
    return changes


def resolve_jdeps(root: Path) -> str | None:
    java_home = os.environ.get("JAVA_HOME", "").strip()
    if java_home:
        candidate = Path(java_home) / "bin" / "jdeps"
        if candidate.is_file() and os.access(candidate, os.X_OK):
            return str(candidate)
    sdkmanrc = root / ".sdkmanrc"
    if sdkmanrc.is_file():
        for line in sdkmanrc.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line.startswith("java="):
                ver = line.split("=", 1)[1].strip()
                candidate = Path.home() / ".sdkman" / "candidates" / "java" / ver / "bin" / "jdeps"
                if candidate.is_file() and os.access(candidate, os.X_OK):
                    return str(candidate)
    return shutil.which("jdeps")


def run_jdeps(jdeps_bin: str | None, root: Path, args: list[str]) -> str | None:
    if not jdeps_bin:
        return None
    res = subprocess.run([jdeps_bin, *args], cwd=root, capture_output=True, text=True)
    if res.returncode != 0:
        return None
    return res.stdout


def build_package_reverse_graph(output: str) -> dict[str, set[str]]:
    users: dict[str, set[str]] = {}
    for line in output.splitlines():
        parts = line.split()
        if len(parts) >= 3 and parts[1] == "->" and parts[0] != parts[2]:
            users.setdefault(parts[2], set()).add(parts[0])
    return users


def build_class_reverse_graph(output: str) -> tuple[dict[str, set[str]], set[str]]:
    users: dict[str, set[str]] = {}
    all_targets: set[str] = set()
    for line in output.splitlines():
        parts = line.split()
        if len(parts) < 3 or parts[1] != "->":
            continue
        user = parts[0].split("$", 1)[0]
        target = parts[2].split("$", 1)[0]
        if not user.startswith(BASE_PKG + ".") or not target.startswith(BASE_PKG + "."):
            continue
        all_targets.add(target)
        if user != target:
            users.setdefault(target, set()).add(user)
    return users, all_targets


def bfs(seeds: set[str], rev_graph: dict[str, set[str]], allow_node=None) -> set[str]:
    reached = set(seeds)
    todo = list(seeds)
    while todo:
        cur = todo.pop()
        for nxt in rev_graph.get(cur, ()):
            if nxt in reached:
                continue
            if allow_node is not None and not allow_node(nxt):
                continue
            reached.add(nxt)
            todo.append(nxt)
    return reached


def discover_test_classes(root: Path) -> dict:
    test_root = root / TEST_JAVA_ROOT
    rule_tests: set[str] = set()
    contract_tests: set[str] = set()
    all_tests: set[str] = set()
    by_pkg: dict[str, set[str]] = {}
    java_texts: dict[str, str] = {}
    spec_pkg_imports: dict[str, set[str]] = {}

    if not test_root.is_dir():
        return {
            "rule_tests": rule_tests,
            "contract_tests": contract_tests,
            "all_tests": all_tests,
            "by_pkg": by_pkg,
            "java_texts": java_texts,
            "spec_pkg_imports": spec_pkg_imports,
        }

    for p in sorted(test_root.rglob("*.java")):
        rel = p.relative_to(test_root).as_posix()
        fqn = rel[:-5].replace("/", ".")
        pkg = fqn.rsplit(".", 1)[0] if "." in fqn else ""
        try:
            text = p.read_text(encoding="utf-8")
        except (OSError, UnicodeDecodeError):
            continue
        java_texts[fqn] = text
        for tag in TAG_RE.findall(text):
            if tag == "rules":
                rule_tests.add(fqn)
            elif tag == "contract":
                contract_tests.add(fqn)
        if fqn.endswith("Test"):
            all_tests.add(fqn)
            by_pkg.setdefault(pkg, set()).add(fqn)
        if "/specification/" in f"/{rel}":
            imports = spec_pkg_imports.setdefault(pkg, set())
            for m in IMPORT_RE.finditer(text):
                segments = m.group(1).split(".")
                while segments and not segments[-1][0].islower():
                    segments.pop()
                if segments[:4] != ["com", "jagsits", "financial", "app"]:
                    imports.add(".".join(segments))

    return {
        "rule_tests": rule_tests,
        "contract_tests": contract_tests,
        "all_tests": all_tests,
        "by_pkg": by_pkg,
        "java_texts": java_texts,
        "spec_pkg_imports": spec_pkg_imports,
    }


def load_coverage_gates(root: Path) -> list[dict]:
    path = root / "src/test/resources/specification/coverage-gates.json"
    if not path.is_file():
        return []
    return json.loads(path.read_text(encoding="utf-8")).get("calculators", [])


def path_to_fqn(path: str, prefix: str) -> str:
    rel = path[len(prefix) :]
    if rel.endswith(".java"):
        rel = rel[:-5]
    return rel.replace("/", ".")


def path_to_pkg(path: str, prefix: str) -> str:
    fqn = path_to_fqn(path, prefix)
    return fqn.rsplit(".", 1)[0] if "." in fqn else ""


def is_app_pkg(pkg: str) -> bool:
    return pkg == f"{BASE_PKG}.app" or pkg.startswith(f"{BASE_PKG}.app.")


def is_planning_pkg(pkg: str) -> bool:
    return pkg == f"{BASE_PKG}.planning" or pkg.startswith(f"{BASE_PKG}.planning.")


def classify_file(root: Path, base: str, status: str, path: str, same_code) -> tuple[str, dict]:
    need_spotless = needs_spotless_format(status, path)
    need_markdown = needs_markdown_format(status, path)
    meta: dict = {
        "path": path,
        "status": status,
        "needs_spotless": need_spotless,
        "needs_markdown": need_markdown,
        "needs_format": need_spotless or need_markdown,
    }

    # 1. Java source & test files (check formatting/comments-only before full/main/test masks)
    if matches_any(path, MAIN_JAVA_MASKS) or matches_any(path, TEST_JAVA_MASKS):
        if status == "M":
            old = git_show(root, base, path)
            new = read_worktree(root, path)
            if old is not None and new is not None:
                if same_code.java_formatting_only(old, new):
                    return "JAVA_FORMAT_ONLY", meta
                if same_code.java_comments_only(old, new):
                    return "JAVA_COMMENTS_ONLY", meta
        if matches_any(path, CLI_MASKS):
            return "CLI", meta
        if matches_any(path, FULL_JAVA_MASKS):
            return "FULL_TRIGGER", meta
        if matches_any(path, MAIN_JAVA_MASKS):
            return "MAIN_JAVA", meta
        return "TEST_JAVA", meta

    # 2. Full Java build / JVM / Spring config triggers
    if matches_any(path, FULL_JAVA_MASKS):
        return "FULL_TRIGGER", meta

    # 3. Reference data, guides, scope, manifests, CLI
    if matches_any(path, MAIN_REFERENCE_MASKS):
        return "MAIN_REFERENCE", meta

    if matches_any(path, GUIDE_MASKS):
        if status == "M" and path.endswith(".md"):
            old, new = git_show(root, base, path), read_worktree(root, path)
            if old is not None and new is not None and same_code.markdown_formatting_only(old, new):
                return "FORMAT_ONLY", meta
        return "GUIDE", meta

    if matches_any(path, SCOPE_MASKS):
        return "SCOPE", meta

    if matches_any(path, MANIFEST_MASKS):
        return "MANIFEST", meta

    if matches_any(path, CLI_MASKS):
        return "CLI", meta

    # 4. Frontend & UI assets
    if matches_any(path, FRONTEND_MASKS):
        if status == "M" and path.endswith(NON_APP_UI_FMT_EXTS):
            old, new = git_show(root, base, path), read_worktree(root, path)
            if old is not None and new is not None and same_code.trailing_ws_formatting_only(old, new):
                return "FORMAT_ONLY", meta
        if path == "src/main/resources/ui/planning/example.json":
            meta["ui_example_json"] = True
        return "UI", meta

    # 5. Docs (only removed/renamed anchors, deleted docs, or docs/model/ missing the Scope pointer need Java rule tests)
    if matches_any(path, DOC_MASKS):
        if path == "docs/roadmap.md":
            if status == "M":
                old, new = git_show(root, base, path), read_worktree(root, path)
                if old is not None and new is not None:
                    if same_code.markdown_formatting_only(old, new):
                        return "FORMAT_ONLY", meta
                    if doc_anchors(old) <= doc_anchors(new):
                        return "DOC_PROSE", meta
            meta["doc_tests"] = [T_CITATIONS, T_SCOPE_RULES]
            return "DOC", meta

        if matches_any(path, DOC_MODEL_MASKS):
            if status == "M" and path.endswith(".md"):
                old, new = git_show(root, base, path), read_worktree(root, path)
                if old is not None and new is not None:
                    if same_code.markdown_formatting_only(old, new):
                        return "FORMAT_ONLY", meta
                    anchors_ok = doc_anchors(old) <= doc_anchors(new)
                    scope_ok = (DOC_SCOPE_POINTER not in old) or (DOC_SCOPE_POINTER in new)
                    if anchors_ok and scope_ok:
                        return "DOC_PROSE", meta
                    doc_tests: list[str] = []
                    if not anchors_ok:
                        doc_tests.append(T_CITATIONS)
                    if not scope_ok:
                        doc_tests.append(T_SPEC_RULES)
                    meta["doc_tests"] = doc_tests
                    return "DOC", meta
            if status == "A" and path.endswith(".md"):
                new = read_worktree(root, path)
                if new is not None and DOC_SCOPE_POINTER in new:
                    return "DOC_PROSE", meta
                meta["doc_tests"] = [T_SPEC_RULES]
                return "DOC", meta
            meta["doc_tests"] = [T_CITATIONS, T_SPEC_RULES]
            return "DOC", meta

        if status == "M" and path.endswith(".md"):
            old, new = git_show(root, base, path), read_worktree(root, path)
            if old is not None and new is not None:
                if same_code.markdown_formatting_only(old, new):
                    return "FORMAT_ONLY", meta
                if doc_anchors(old) <= doc_anchors(new):
                    return "DOC_PROSE", meta
        if status == "A" and path.endswith(".md"):
            return "DOC_PROSE", meta
        meta["doc_tests"] = [T_CITATIONS]
        return "DOC", meta

    # 6. Test resources
    if matches_any(path, TEST_RESOURCE_MASKS):
        if path.startswith("src/test/resources/scenarios/") and status == "M":
            old, new = git_show(root, base, path), read_worktree(root, path)
            if old is not None and new is not None:
                if path.endswith(".json") and same_code.json_formatting_only(old, new):
                    return "FORMAT_ONLY", meta
                if path.endswith(".md") and same_code.markdown_formatting_only(old, new):
                    return "FORMAT_ONLY", meta
        return "TEST_RESOURCE", meta

    # 7. Tools & CI workflows
    if matches_any(path, TOOL_COVERAGE_MASKS):
        return "TOOL_COVERAGE", meta
    if matches_any(path, TOOL_BENCHMARK_MASKS):
        return "TOOL_BENCHMARK", meta
    if matches_any(path, TOOL_MARKDOWN_MASKS):
        return "TOOL_MARKDOWN", meta
    if matches_any(path, TOOL_CHECK_MASKS):
        return "TOOL_CHECK", meta
    if matches_any(path, TOOL_OTHER_MASKS):
        if status == "M" and path.endswith(TOOL_FMT_EXTS):
            old, new = git_show(root, base, path), read_worktree(root, path)
            if old is not None and new is not None and same_code.trailing_ws_formatting_only(old, new):
                return "FORMAT_ONLY", meta
        return "TOOL_OTHER", meta

    # 8. Unmatched files require no Java, frontend, or tool tests (only formatting if matched by FORMAT_MASKS)
    return "IGNORED", meta


def compute_step0_mode(classified: list[tuple[str, dict]], force_full: bool) -> str:
    if force_full:
        return "openapi"
    if not classified:
        return "none"
    kinds = {kind for kind, _ in classified}
    paths = {meta["path"] for _, meta in classified}
    if (
        kinds & {"FULL_TRIGGER", "MAIN_REFERENCE", "MAIN_JAVA", "GUIDE", "SCOPE"}
        or "src/main/resources/api/commands.tsv" in paths
        or any(kind == "TEST_JAVA" and meta["path"] == OPENAPI_SPEC_TEST for kind, meta in classified)
    ):
        return "openapi"
    if (
        kinds & {"TEST_JAVA", "JAVA_COMMENTS_ONLY", "CLI", "TOOL_COVERAGE", "TOOL_BENCHMARK"}
        or any(kind == "TEST_RESOURCE" and _test_resource_needs_jdeps(meta["path"]) for kind, meta in classified)
        or any(meta.get("ui_example_json") for _, meta in classified)
    ):
        return "compile"
    if any(meta.get("needs_spotless") for _, meta in classified):
        return "format"
    if any(meta.get("needs_markdown") for _, meta in classified) or "TOOL_MARKDOWN" in kinds:
        return "format-md"
    return "none"


def common_scenario_prefix(items: set[str]) -> str:
    if not items:
        return ""
    if len(items) == 1:
        return next(iter(items))
    split_parts = [item.rstrip("/").split("/") for item in items]
    common: list[str] = []
    for group in zip(*split_parts):
        if len(set(group)) == 1:
            common.append(group[0])
        else:
            break
    if not common:
        return ""
    return "/".join(common) + "/"


def find_matching_test_classes(
    pattern: re.Pattern[str], java_texts: dict[str, str], rev_class_graph: dict[str, set[str]]
) -> set[str]:
    seeds = {fqn for fqn, text in java_texts.items() if pattern.search(text)}
    if not seeds:
        return set()
    reached = bfs(seeds, rev_class_graph)
    return {fqn for fqn in reached if fqn.endswith("Test")}


def _test_resource_needs_jdeps(path: str) -> bool:
    rel = path[len(TEST_RES_ROOT) :]
    if rel == "citations.json":
        return False
    if rel.startswith("scenarios/") and rel.endswith("/checked.md"):
        return False
    return not rel.startswith(("law/", "forms/", "rules/", "specification/", "benchmark/", "config/", "META-INF/"))


def pick_tier(kinds: set[str], full_tests: bool, force_full: bool) -> str:
    if force_full or full_tests or (kinds & {"FULL_TRIGGER", "MAIN_REFERENCE"}):
        return "full"
    if not kinds:
        return "clean"
    if "MAIN_JAVA" in kinds:
        return "scoped-main"
    if "TEST_JAVA" in kinds or "TEST_RESOURCE" in kinds:
        if kinds <= {"TEST_JAVA", "TEST_RESOURCE", "JAVA_FORMAT_ONLY", "JAVA_COMMENTS_ONLY", "FORMAT_ONLY", "DOC_PROSE", "IGNORED"}:
            return "test-only"
        return "mixed"
    meaningful = kinds - {"FORMAT_ONLY", "JAVA_FORMAT_ONLY", "DOC_PROSE", "IGNORED"}
    if not meaningful:
        if "JAVA_FORMAT_ONLY" in kinds or "FORMAT_ONLY" in kinds or "DOC_PROSE" in kinds:
            return "format-only"
        return "no-checks"
    mapping = {
        "JAVA_COMMENTS_ONLY": "comments-only",
        "DOC": "docs-only",
        "GUIDE": "guide-only",
        "SCOPE": "scope-only",
        "UI": "ui-only",
        "CLI": "cli-only",
        "MANIFEST": "tools-only",
        "TOOL_COVERAGE": "tools-only",
        "TOOL_BENCHMARK": "tools-only",
        "TOOL_MARKDOWN": "tools-only",
        "TOOL_CHECK": "tools-only",
        "TOOL_OTHER": "tools-only",
    }
    mapped = {mapping.get(k, "mixed") for k in meaningful}
    if len(mapped) == 1:
        return next(iter(mapped))
    return "mixed"


def compute_plan(
    root: Path,
    base: str,
    phase: str,
    force_full: bool,
    dry_run: bool,
    jdeps_bin: str | None = None,
    jdeps_pkg_output: str | None = None,
    jdeps_cls_output: str | None = None,
) -> dict:
    same_code = load_same_code()
    changes = git_changes(root, base)
    classified = [classify_file(root, base, status, path, same_code) for status, path in changes]
    step0_mode = compute_step0_mode(classified, force_full)

    kinds = {kind for kind, _ in classified}
    syntax_sh: list[str] = []
    syntax_py: list[str] = []
    syntax_mjs: list[str] = []
    for _, meta in classified:
        p = meta["path"]
        if meta["status"] != "D" and p.startswith("tools/"):
            if p.endswith(".sh"):
                syntax_sh.append(p)
            elif p.endswith(".py"):
                syntax_py.append(p)
            elif p.endswith(".mjs"):
                syntax_mjs.append(p)

    if phase == "pre" and not dry_run:
        return {
            "base": base,
            "scope_files_count": len(classified),
            "step0_mode": step0_mode,
        }

    test_info = discover_test_classes(root)
    rule_tests: set[str] = test_info["rule_tests"]
    contract_tests: set[str] = test_info["contract_tests"]
    all_tests: set[str] = test_info["all_tests"]
    by_pkg: dict[str, set[str]] = test_info["by_pkg"]
    java_texts: dict[str, str] = test_info["java_texts"]
    spec_pkg_imports: dict[str, set[str]] = test_info["spec_pkg_imports"]
    gates = load_coverage_gates(root)

    full_tests = bool(force_full)
    coverage_all = bool(force_full)
    run_counts = bool(force_full)
    auto_pages = False
    auto_cli = False
    run_tool_tests = False
    need_all_projection_shards = False
    selected_tests: set[str] = set()
    coverage_calcs: set[str] = set()
    scenarios_only_items: set[str] = set()
    projections_only_items: set[str] = set()
    scenario_test_from_resources = False
    scenario_test_from_non_resources = False
    fallback_reasons: list[str] = []

    if kinds & {"FULL_TRIGGER", "MAIN_REFERENCE"}:
        full_tests = True
        coverage_all = True
        run_counts = True

    if "DOC" in kinds:
        for kind, meta in classified:
            if kind == "DOC":
                selected_tests.update(meta.get("doc_tests") or (T_CITATIONS, T_SCOPE_RULES, T_SPEC_RULES))

    if "GUIDE" in kinds:
        selected_tests.update({
            T_GUIDE_FIGURES,
            T_GUIDE_FIELDS,
            T_GUIDE_CONTROLLER,
            T_PROVINCIAL_RULES,
            T_SCOPE_RULES,
            T_SPEC_RULES,
            T_MCP_SERVER,
        })

    if "SCOPE" in kinds:
        selected_tests.update({
            T_SCOPE_RULES,
            T_CITATIONS,
            T_WIRING_RULES,
            T_SCOPE_CATALOG,
            T_GUIDE_CONTROLLER,
            T_GUIDE_FIELDS,
            T_GUIDE_FIGURES,
            T_MCP_SERVER,
        })

    if "JAVA_COMMENTS_ONLY" in kinds:
        selected_tests.update({T_CITATIONS, T_PROVINCIAL_RULES, T_CONVENTION_RULES, T_SPEC_RULES})

    if "UI" in kinds:
        auto_pages = True
        if any(meta.get("ui_example_json") for _, meta in classified):
            selected_tests.update({T_CALC_REQUESTS, T_PREPARED_PLANS, PROJECTION_CHECK_MAIN})
            projections_only_items.add("src/main/resources/ui/planning/example.json")

    if "CLI" in kinds:
        auto_cli = True
        selected_tests.update(rule_tests)

    if "MANIFEST" in kinds:
        selected_tests.add(T_CITATIONS)

    if "TOOL_COVERAGE" in kinds:
        coverage_all = True
        run_tool_tests = True

    if "TOOL_BENCHMARK" in kinds:
        run_counts = True

    if "TOOL_CHECK" in kinds:
        run_tool_tests = True

    needs_cls_jdeps = not full_tests and (
        bool(kinds & {"MAIN_JAVA", "TEST_JAVA"})
        or any(kind == "TEST_RESOURCE" and _test_resource_needs_jdeps(meta["path"]) for kind, meta in classified)
    )
    needs_pkg_jdeps = not full_tests and ("MAIN_JAVA" in kinds)

    if (needs_cls_jdeps or needs_pkg_jdeps) and jdeps_bin is None:
        jdeps_bin = resolve_jdeps(root)

    rev_pkg_graph: dict[str, set[str]] = {}
    rev_cls_graph: dict[str, set[str]] = {}
    cls_targets: set[str] = set()

    def fallback_full(reason: str) -> None:
        nonlocal full_tests, coverage_all, run_counts
        full_tests = True
        coverage_all = True
        run_counts = True
        fallback_reasons.append(reason)
        if not dry_run:
            print(f"check-scope: warning: {reason}; falling back to full scope", file=sys.stderr)

    if needs_pkg_jdeps:
        if jdeps_pkg_output is None:
            classes_dir = root / "target/classes"
            if classes_dir.is_dir():
                jdeps_pkg_output = run_jdeps(
                    jdeps_bin, root, ["-verbose:package", "-e", r"com\.jagsits\..*", "target/classes"]
                )
        if jdeps_pkg_output is None:
            fallback_full("jdeps package graph unavailable")
        else:
            rev_pkg_graph = build_package_reverse_graph(jdeps_pkg_output)

    if needs_cls_jdeps and not full_tests:
        if jdeps_cls_output is None:
            classes_dir = root / "target/classes"
            test_classes_dir = root / "target/test-classes"
            if classes_dir.is_dir() and test_classes_dir.is_dir():
                jdeps_cls_output = run_jdeps(
                    jdeps_bin,
                    root,
                    [
                        "-verbose:class",
                        "-cp",
                        "target/classes:target/test-classes",
                        "-e",
                        r"com\.jagsits\..*",
                        "target/test-classes",
                    ],
                )
        if jdeps_cls_output is None:
            fallback_full("jdeps class graph unavailable")
        else:
            rev_cls_graph, cls_targets = build_class_reverse_graph(jdeps_cls_output)

    if not full_tests and "TEST_JAVA" in kinds:
        selected_tests.update(rule_tests)
        changed_test_paths = [meta["path"] for kind, meta in classified if kind == "TEST_JAVA"]
        if any(p in GLOBAL_TEST_INFRA for p in changed_test_paths):
            full_tests = True
        if any(
            p.endswith(("/BenchmarkCase.java", "/ProjectionCountsTest.java")) for p in changed_test_paths
        ):
            run_counts = True
        if not full_tests:
            changed_test_fqns = {path_to_fqn(p, TEST_JAVA_ROOT) for p in changed_test_paths}
            reached_test_nodes = bfs(changed_test_fqns, rev_cls_graph)
            if reached_test_nodes & GLOBAL_TEST_INFRA_FQNS:
                full_tests = True
            else:
                for fqn in reached_test_nodes:
                    if fqn.endswith("Test"):
                        selected_tests.add(fqn)
                        if fqn == T_SCENARIO:
                            scenario_test_from_non_resources = True
                if reached_test_nodes & set(PROJECTION_CHECK_SHARDS):
                    need_all_projection_shards = True
                for gate in gates:
                    if set(gate.get("tests", ())) & reached_test_nodes:
                        coverage_calcs.add(gate["calculator"])

    if not full_tests and "TEST_RESOURCE" in kinds:
        for kind, meta in classified:
            if kind != "TEST_RESOURCE":
                continue
            p = meta["path"]
            rel = p[len(TEST_RES_ROOT) :]
            if rel.startswith("scenarios/"):
                parts = rel[len("scenarios/") :].split("/")
                slug = parts[0]
                if rel.endswith("/checked.md"):
                    selected_tests.update({T_CITATIONS, T_SCENARIO})
                    scenario_test_from_resources = True
                    if slug == "projections":
                        topic = parts[1] if len(parts) >= 3 else ""
                        scenario_name = parts[2] if len(parts) >= 4 else ""
                        if topic and scenario_name:
                            scenarios_only_items.add(f"projections/{topic}/{scenario_name}")
                        elif topic:
                            scenarios_only_items.add(f"projections/{topic}/")
                        else:
                            scenarios_only_items.add("projections/")
                    else:
                        scenario_name = parts[1] if len(parts) >= 3 else ""
                        scenarios_only_items.add(f"{slug}/{scenario_name}" if scenario_name else f"{slug}/")
                else:
                    selected_tests.update({T_CITATIONS, T_SCOPE_RULES, T_SPEC_RULES, T_SCENARIO, T_MCP_SERVER})
                    scenario_test_from_resources = True
                    if slug == "projections":
                        selected_tests.update({T_LIFECYCLE, PROJECTION_CHECK_MAIN})
                        topic = parts[1] if len(parts) >= 3 else ""
                        scenario_name = parts[2] if len(parts) >= 4 else ""
                        if topic and scenario_name:
                            scenarios_only_items.add(f"projections/{topic}/{scenario_name}")
                            projections_only_items.add(f"{topic}/{scenario_name}")
                            pat = re.compile(r'scenarios/projections(?:"|/' + re.escape(topic) + r'\b)')
                        elif topic:
                            scenarios_only_items.add(f"projections/{topic}/")
                            projections_only_items.add(f"{topic}/")
                            pat = re.compile(r'scenarios/projections(?:"|/' + re.escape(topic) + r'\b)')
                        else:
                            scenarios_only_items.add("projections/")
                            need_all_projection_shards = True
                            pat = re.compile(r'scenarios/projections(?:["/])')
                    else:
                        scenario_name = parts[1] if len(parts) >= 3 else ""
                        scenarios_only_items.add(f"{slug}/{scenario_name}" if scenario_name else f"{slug}/")
                        pat = re.compile(r"scenarios/" + re.escape(slug) + r'(?:["/])')
                    selected_tests.update(find_matching_test_classes(pat, java_texts, rev_cls_graph))
            elif rel.startswith("published/"):
                selected_tests.update({T_CITATIONS, T_SPEC_RULES})
                parts = rel[len("published/") :].split("/")
                slug = parts[0]
                pat = re.compile(r"published/" + re.escape(slug) + r'(?:["/])')
                matched = find_matching_test_classes(pat, java_texts, rev_cls_graph)
                selected_tests.update(matched)
                for gate in gates:
                    if set(gate.get("tests", ())) & matched:
                        coverage_calcs.add(gate["calculator"])
            elif rel == "citations.json" or rel.startswith(("law/", "forms/", "rules/")):
                selected_tests.update({T_CITATIONS, T_SCOPE_RULES, T_YEAR_COMPLETENESS})
                if rel.startswith("forms/"):
                    selected_tests.add(T_PTAX_PUBLISHED)
            elif rel in ("specification/coverage-gates.json", "specification/coverage-verified.txt"):
                selected_tests.add(T_SPEC_RULES)
                coverage_all = True
            elif rel == "specification/budgets.txt":
                pass
            elif rel.startswith("benchmark/"):
                run_counts = True
                if rel.endswith(".json"):
                    selected_tests.update(
                        {T_CALC_REQUESTS, T_CALC_LAW_CHANGES, PROJECTION_CHECK_MAIN}
                    )
                    projections_only_items.add(p)
                else:
                    selected_tests.update(rule_tests)
            elif rel.startswith(("config/", "META-INF/")):
                full_tests = True
            else:
                top_dir = rel.split("/", 1)[0]
                candidates = [re.escape(rel)]
                if "/" in rel:
                    candidates.append(re.escape(top_dir) + r'(?:["/])')
                pat = re.compile("(?:" + "|".join(candidates) + ")")
                matched = find_matching_test_classes(pat, java_texts, rev_cls_graph)
                if matched:
                    selected_tests.update(rule_tests)
                    selected_tests.update(matched)
                else:
                    full_tests = True

    if not full_tests and "MAIN_JAVA" in kinds:
        selected_tests.update(rule_tests)
        selected_tests.update(contract_tests)
        changed_main_pkgs = {
            path_to_pkg(meta["path"], MAIN_JAVA_ROOT) for kind, meta in classified if kind == "MAIN_JAVA"
        }
        reached_main_pkgs = bfs(changed_main_pkgs, rev_pkg_graph)
        planning_reached = any(is_planning_pkg(p) for p in reached_main_pkgs)
        root_app_changed = f"{BASE_PKG}.app" in changed_main_pkgs

        # Non-app tests whose package is reached or that transitively depend on reached main classes (outside app.*).
        for pkg in reached_main_pkgs:
            if not is_app_pkg(pkg):
                selected_tests.update(by_pkg.get(pkg, ()))

        seed_main_classes = {
            cls for cls in cls_targets if (cls.rsplit(".", 1)[0] if "." in cls else "") in reached_main_pkgs
        }
        reached_non_app_test_classes = bfs(
            seed_main_classes,
            rev_cls_graph,
            allow_node=lambda cls: not is_app_pkg(cls.rsplit(".", 1)[0] if "." in cls else ""),
        )
        for cls in reached_non_app_test_classes:
            if cls.endswith("Test"):
                selected_tests.add(cls)

        # Follow ..specification.. imports as tools/long-running.sh --list does.
        chosen_spec_pkgs = {
            pkg for pkg, imps in spec_pkg_imports.items() if imps & reached_main_pkgs
        }
        grown = True
        while grown:
            more = {
                pkg for pkg, imps in spec_pkg_imports.items() if pkg not in chosen_spec_pkgs and (imps & chosen_spec_pkgs)
            }
            chosen_spec_pkgs |= more
            grown = bool(more)
        for pkg in chosen_spec_pkgs:
            selected_tests.update(by_pkg.get(pkg, ()))

        # Handle com.jagsits.financial.app.* explicitly so CfoApplication doesn't fan out unconditionally.
        if planning_reached or root_app_changed:
            for fqn in all_tests:
                pkg = fqn.rsplit(".", 1)[0]
                if is_app_pkg(pkg):
                    selected_tests.add(fqn)
            need_all_projection_shards = True
            scenario_test_from_non_resources = True
            run_counts = True
        else:
            for pkg in reached_main_pkgs:
                if pkg != f"{BASE_PKG}.app" and is_app_pkg(pkg):
                    selected_tests.update(by_pkg.get(pkg, ()))
            if any(
                p in reached_main_pkgs for p in (f"{BASE_PKG}.app.guide", f"{BASE_PKG}.app.openapi")
            ):
                selected_tests.add(T_SOURCES_CONTROLLER)
            if any(not is_app_pkg(p) for p in reached_main_pkgs):
                selected_tests.add(T_SCENARIO)
                scenario_test_from_non_resources = True

        # Coverage gates reached by main code packages.
        for gate in gates:
            gate_pkgs = {c.rsplit("/", 1)[0].replace("/", ".") for c in gate.get("classes", ()) if "/" in c}
            if gate_pkgs & reached_main_pkgs:
                coverage_calcs.add(gate["calculator"])

    # Finalize test selection & filters.
    selected_tests.discard("")
    selected_tests -= SPECIAL_TESTS

    if full_tests:
        test_mode = "full"
        selected_tests_list: list[str] = []
        scenarios_only = ""
        projections_only = ""
    elif not selected_tests:
        test_mode = "none"
        selected_tests_list = []
        scenarios_only = ""
        projections_only = ""
    else:
        test_mode = "selected"
        if need_all_projection_shards:
            selected_tests.update(PROJECTION_CHECK_SHARDS)
            projections_only = ""
        elif PROJECTION_CHECK_MAIN in selected_tests and projections_only_items:
            for shard in PROJECTION_CHECK_SHARDS[1:]:
                selected_tests.discard(shard)
            projections_only = ",".join(sorted(projections_only_items))
        else:
            projections_only = ""

        if T_SCENARIO in selected_tests and scenario_test_from_resources and not scenario_test_from_non_resources:
            scenarios_only = common_scenario_prefix(scenarios_only_items)
        else:
            scenarios_only = ""

        selected_tests_list = sorted(selected_tests)

    if coverage_all:
        coverage_mode = "all"
        coverage_calculators = ""
    elif coverage_calcs:
        coverage_mode = "selected"
        coverage_calculators = ",".join(sorted(coverage_calcs))
    else:
        coverage_mode = "none"
        coverage_calculators = ""

    scope_tier = pick_tier(kinds, full_tests, force_full)
    ignored_paths = sorted(
        meta["path"] for kind, meta in classified if kind == "IGNORED" and not meta.get("needs_format")
    )
    summary_bits = sorted(kinds) if kinds else ["no changes"]
    if fallback_reasons:
        summary_bits.extend(fallback_reasons)
    scope_summary = ", ".join(summary_bits)

    return {
        "base": base,
        "scope_tier": scope_tier,
        "scope_summary": scope_summary,
        "scope_files_count": len(classified),
        "step0_mode": step0_mode,
        "test_mode": test_mode,
        "selected_tests": ",".join(selected_tests_list),
        "selected_test_count": len(selected_tests_list),
        "scenarios_only": scenarios_only,
        "projections_only": projections_only,
        "coverage_mode": coverage_mode,
        "coverage_calculators": coverage_calculators,
        "run_counts": run_counts,
        "auto_pages": auto_pages,
        "auto_cli": auto_cli,
        "syntax_sh": sorted(syntax_sh),
        "syntax_py": sorted(syntax_py),
        "syntax_mjs": sorted(syntax_mjs),
        "run_tool_tests": run_tool_tests,
        "ignored_paths": ignored_paths,
    }


def format_shell(plan: dict) -> str:
    lines = []
    for key, val in plan.items():
        if isinstance(val, list):
            items = " ".join(shlex.quote(str(x)) for x in val)
            lines.append(f"{key}=({items})")
        elif isinstance(val, bool):
            lines.append(f"{key}={'true' if val else 'false'}")
        else:
            lines.append(f"{key}={shlex.quote(str(val))}")
    if "test_mode" in plan:
        lines.append(f"check_plan_summary={shlex.quote(format_human(plan))}")
    return "\n".join(lines)


def format_human(plan: dict) -> str:
    running = [f"step0:{plan['step0_mode']}"]
    skipping = []

    if plan["syntax_sh"] or plan["syntax_py"] or plan["syntax_mjs"]:
        running.append("script-syntax")
    if plan["run_tool_tests"]:
        running.append("tool-tests")

    if plan["test_mode"] == "full":
        running.append("full-suite")
    elif plan["test_mode"] == "selected":
        detail = f"{plan['selected_test_count']} tests"
        if plan["scenarios_only"]:
            detail += f" (scenarios.only={plan['scenarios_only']})"
        if plan["projections_only"]:
            detail += f" (projections.only={plan['projections_only']})"
        running.append(detail)
    else:
        skipping.append("tests")

    if plan["coverage_mode"] == "all":
        running.append("jacoco:all")
    elif plan["coverage_mode"] == "selected":
        calcs = [c.rsplit(".", 1)[-1] for c in plan["coverage_calculators"].split(",") if c]
        running.append(f"jacoco:{','.join(calcs)}")
    else:
        skipping.append("jacoco")

    if plan["run_counts"]:
        running.append("counts")
    else:
        skipping.append("counts")

    if plan["auto_pages"]:
        running.append("pages")
    if plan["auto_cli"]:
        running.append("cli")
    if plan["step0_mode"] != "openapi":
        skipping.append("OpenApiSpecTest")

    lines = [
        f"== check plan (vs {plan['base']}: {plan['scope_files_count']} file(s))",
        f"  detected: {plan['scope_tier']} ({plan['scope_summary']})",
        f"  running:  {', '.join(running)}",
        f"  skipping: {', '.join(skipping) if skipping else 'none'}",
    ]
    if plan.get("ignored_paths"):
        lines.append(f"  ignored:  {', '.join(plan['ignored_paths'])}")
    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", required=True, help="Git ref to diff against")
    parser.add_argument("--phase", required=True, choices=("pre", "post"), help="Execution phase")
    parser.add_argument("--full", action="store_true", help="Force full check plan")
    parser.add_argument("--dry-run", action="store_true", help="Compute full plan without running Maven")
    parser.add_argument("--format", choices=("shell", "human"), default="human", help="Output format")
    parser.add_argument("--root", default=".", help="Repository root directory")
    args = parser.parse_args()

    root = Path(args.root).resolve()
    plan = compute_plan(root, args.base, args.phase, args.full, args.dry_run)
    if args.format == "shell":
        print(format_shell(plan))
    else:
        print(format_human(plan))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
