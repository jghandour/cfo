#!/usr/bin/env python3
"""Verify JaCoCo branch coverage (>= 95%) for every retired-model calculator in coverage-verified.txt.

tools/check.sh's coverage step: --print-tests names the tests to run under -Pcoverage, then a plain run reads their
target/site/jacoco/jacoco.xml. --calculators restricts both to the comma-separated calculator short names or FQNs.
"""

from __future__ import annotations

import argparse
import json
import pathlib
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
VERIFIED_PATH = ROOT / "src/test/resources/specification/coverage-verified.txt"
GATES_PATH = ROOT / "src/test/resources/specification/coverage-gates.json"
JACOCO_XML = ROOT / "target/site/jacoco/jacoco.xml"


def load_verified() -> list[str]:
    return [
        line.strip()
        for line in VERIFIED_PATH.read_text(encoding="utf-8").splitlines()
        if line.strip() and not line.strip().startswith("#")
    ]


def filter_entries(entries: list[dict], requested_arg: str | None) -> list[dict]:
    if requested_arg is None:
        return entries
    requested = [part.strip() for part in requested_arg.split(",") if part.strip()]
    if not requested:
        raise ValueError("--calculators requires at least one calculator name")
    by_key: dict[str, dict] = {}
    for entry in entries:
        fqn = entry["calculator"]
        short = fqn.rsplit(".", 1)[-1]
        by_key[fqn] = entry
        by_key[short] = entry
    unknown = [name for name in requested if name not in by_key]
    if unknown:
        raise ValueError("unknown calculator(s) for --calculators: " + ", ".join(unknown))
    selected_fqns = {by_key[name]["calculator"] for name in requested}
    return [entry for entry in entries if entry["calculator"] in selected_fqns]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--print-tests", action="store_true", help="Print comma-separated test classes to run")
    parser.add_argument("--calculators", default=None, help="Comma-separated calculator short names or FQNs")
    args = parser.parse_args()

    verified = set(load_verified())
    config = json.loads(GATES_PATH.read_text(encoding="utf-8"))
    default_min = float(config.get("defaultMinBranchPercent", 95.0))
    default_class_min = float(config.get("defaultMinClassBranchPercent", 75.0))
    min_class_branches = int(config.get("minClassBranchesForFloor", 10))
    all_entries = config["calculators"]

    gated = {entry["calculator"] for entry in all_entries}
    missing_from_gates = sorted(verified - gated)
    extra_in_gates = sorted(gated - verified)
    failures: list[str] = []
    if missing_from_gates:
        failures.append(
            "coverage-verified.txt entries missing from coverage-gates.json: "
            + ", ".join(missing_from_gates)
        )
    if extra_in_gates:
        failures.append(
            "coverage-gates.json entries not in coverage-verified.txt: "
            + ", ".join(extra_in_gates)
        )

    try:
        entries = filter_entries(all_entries, args.calculators)
    except ValueError as err:
        print(f"coverage: {err}", file=sys.stderr)
        return 2

    if args.print_tests:
        if failures:
            for f in failures:
                print(f"coverage: {f}", file=sys.stderr)
            return 1
        tests: list[str] = []
        seen: set[str] = set()
        for entry in entries:
            for test in entry["tests"]:
                if test not in seen:
                    seen.add(test)
                    tests.append(test)
        print(",".join(tests))
        return 0

    if not JACOCO_XML.exists():
        print(f"coverage: missing {JACOCO_XML}", file=sys.stderr)
        return 1

    root = ET.parse(JACOCO_XML).getroot()
    # Map internal class name (e.g. com/jagsits/.../DefaultOasCalculator) -> (covered, missed)
    class_branches: dict[str, tuple[int, int]] = {}
    for cls in root.findall(".//class"):
        name = cls.attrib["name"]
        covered = 0
        missed = 0
        for counter in cls.findall("counter"):
            if counter.attrib.get("type") == "BRANCH":
                covered += int(counter.attrib["covered"])
                missed += int(counter.attrib["missed"])
        class_branches[name] = (covered, missed)

    for entry in entries:
        calc = entry["calculator"]
        short = calc.rsplit(".", 1)[-1]
        min_pct = float(entry.get("minBranchPercent", default_min))
        class_min_pct = float(entry.get("minClassBranchPercent", default_class_min))
        prefixes = entry["classes"]
        covered = 0
        missed = 0
        matched = 0
        unmatched_prefixes: list[str] = []
        low_classes: list[str] = []

        for prefix in prefixes:
            hits = [
                name
                for name in class_branches
                if name == prefix or name.startswith(prefix + "$")
            ]
            if not hits:
                unmatched_prefixes.append(prefix)
            prefix_covered = 0
            prefix_missed = 0
            for name in hits:
                c, m = class_branches[name]
                covered += c
                missed += m
                prefix_covered += c
                prefix_missed += m
                matched += 1
            prefix_total = prefix_covered + prefix_missed
            if prefix_total >= min_class_branches:
                prefix_pct = (prefix_covered * 100.0) / prefix_total
                if prefix_pct < class_min_pct:
                    cls_short = prefix.rsplit("/", 1)[-1]
                    low_classes.append(
                        f"{cls_short} {prefix_pct:.1f}% ({prefix_covered}/{prefix_total}, min {class_min_pct:.1f}%)"
                    )

        if unmatched_prefixes:
            failures.append(
                f"{short}: class prefixes matched nothing in jacoco.xml: {', '.join(unmatched_prefixes)}"
            )
            continue

        total = covered + missed
        if total == 0:
            failures.append(f"{short}: 0 total branches across {matched} classes")
            continue

        pct = (covered * 100.0) / total
        status = "OK" if pct >= min_pct and not low_classes else "FAIL"
        print(f"  {short:28s} {pct:5.1f}% ({covered}/{total} branches, min {min_pct:.1f}%) [{status}]")
        if pct < min_pct:
            failures.append(
                f"{short}: branch coverage {pct:.1f}% ({covered}/{total}) is below {min_pct:.1f}%"
            )
        if low_classes:
            failures.append(
                f"{short}: per-class branch coverage below floor: {', '.join(low_classes)}"
            )

    if failures:
        print("\ncoverage gate failed:", file=sys.stderr)
        for f in failures:
            print(f"  - {f}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
