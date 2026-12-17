#!/usr/bin/env python3
"""check_name_coverage must read every shape an engine builds a check name in, and must
fail both when a new unmapped name appears and when a baselined name gets mapped.

Run: python3 tools/guards/test_check_name_coverage_case.py
"""
import importlib.util
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("check_name_coverage.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

KEYS = {"Punching Shear", "Soil Bearing", "Flexure Steel", "Flexure", "Riser limit"}

MUST_FIND = {
    "plain literal": ('DesignSafetyCheck("Punching Shear", v, c, "kN", true)', "Punching Shear"),
    "named argument": ('GenericSafetyCheck(name = "Punching Shear", calculated = 1.0)', "Punching Shear"),
    "member label through the helper": (
        'DesignSafetyCheck(CheckNameRule.withLabel("Soil Bearing", "Footing 1"), q, s, "kPa", true)',
        "Soil Bearing - Footing 1"),
    "position through the helper": (
        'DesignSafetyCheck(CheckNameRule.withPosition("Flexure", "Top"), m, mc, "kN", true)',
        "Flexure - Top"),
    "affixed name": ('SafetyCheckItem("Assumption/model flag: Riser limit", 1.0, 2.0, "", true)',
                     "Assumption/model flag: Riser limit"),
}

def check_finds():
    failures = []
    for name, (source, expected) in MUST_FIND.items():
        got = g.names_in_source(source)
        if expected not in got:
            failures.append("%s: did not read %r (read %r)" % (name, expected, sorted(got)))
    return failures

def check_unmapped():
    failures = []
    names = {"Punching Shear", "Settlement", "Flexure - Top", "Soil Bearing - Footing 1",
             "Assumption/model flag: Riser limit", "Assumption/model flag: Settlement"}
    got = g.unmapped(names, KEYS)
    for want in ("Settlement", "Assumption/model flag: Settlement"):
        if want not in got:
            failures.append("did not report %r as unmapped" % want)
    for unwanted in ("Punching Shear", "Flexure - Top", "Soil Bearing - Footing 1",
                     "Assumption/model flag: Riser limit"):
        if unwanted in got:
            failures.append("wrongly reported %r as unmapped" % unwanted)
    return failures

def check_compare():
    failures = []
    new, fixed = g.compare(["Settlement", "Punching Shear"], ["Punching Shear", "Slenderness"])
    if new != ["Settlement"]:
        failures.append("new should be the names to add, got %r" % (new,))
    if fixed != ["Slenderness"]:
        failures.append("fixed should be the baseline entries now mapped, got %r" % (fixed,))
    return failures

def main():
    failures = check_finds() + check_unmapped() + check_compare()
    if failures:
        print("check_name_coverage guard test FAILED:")
        for f in failures:
            print("  " + f)
        return 1
    print("check_name_coverage guard test passed (%d shapes, the baseline's two directions)."
          % len(MUST_FIND))
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
