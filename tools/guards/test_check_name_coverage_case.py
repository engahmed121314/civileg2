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

def check_axis_expansion():
    """A "Rib $axis: ..." literal stands for the two names the map spells out."""
    src = ('SafetyCheckItem("Rib $axis: shear (ECP 203-2025 Eq 4-29)", 1.0, 2.0, "", true)')
    got = g.names_in_source(src)
    failures = []
    for want in ("Rib X: shear (ECP 203-2025 Eq 4-29)", "Rib Y: shear (ECP 203-2025 Eq 4-29)"):
        if want not in got:
            failures.append("did not expand $axis to %r" % want)
    if any("$axis" in n for n in got):
        failures.append("kept the raw placeholder as a name: %r" % sorted(got))
    return failures

def check_split():
    """A name built only by a QC module is not reachable through the map; anything else is."""
    found = {
        "Fire extinguishers present": {"app/src/main/java/com/civileg/app/utils/QualityControlEngineNew.kt"},
        "Heel Flexure": {"app/src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt"},
        "Mixed": {"app/src/main/java/com/civileg/app/utils/QualityControlEngine.kt",
                  "app/src/main/java/com/civileg/app/viewmodel/SteelViewModel.kt"},
    }
    reach, unwired = g.split(found)
    failures = []
    if "Fire extinguishers present" not in unwired:
        failures.append("a QC-only name must be listed as not wired yet")
    if "Heel Flexure" not in reach:
        failures.append("a design-engine name must be listed as reachable")
    if "Mixed" not in reach:
        failures.append("one non-QC builder is enough to make a name reachable")
    return failures

def main():
    failures = check_finds() + check_unmapped() + check_compare() + check_axis_expansion() + check_split()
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
