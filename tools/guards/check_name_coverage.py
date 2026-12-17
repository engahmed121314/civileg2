#!/usr/bin/env python3
"""Guard: every check name an engine emits has a localized name, and the list without one can only shrink.

A safety check is named in English by the engine and shown on screen through
LocalizedCheckNames. When the map there has no entry, the screen prints the engine's
English name - correct for an English build, and half an Arabic page for an Arabic one.
That fallback is silent by construction, so this guard is what makes it visible: it
collects the check names the engines emit, compares their heads with the map's keys, and
fails when a name without a mapping appears that the baseline does not already list.

Known ones live in check_name_coverage_baseline.json and must burn down: the guard fails
on (a) an unmapped name that is not in the baseline and (b) a baseline entry that is
mapped now, because a baseline that outlives its defects stops measuring anything.

The baseline has two lists, because an entry only means something if removing it changes a
screen. "reachable" names are built by a surface that renders them through the map, so a
mapping entry fixes them. "not_wired_yet" names are built only by the QC engines: the QC
screens print check.name directly and never call the map, so an Arabic entry for one of
them would change nothing until that surface is wired. Both lists may only shrink, and a
name that moves from the second to the first is a wiring change, not a naming one.

A suffixed name is read the way CheckNameRule reads it: "head - qualifier", where the
qualifier is a position word or a member label, and the head is what needs the mapping.
The engine builds those through CheckNameRule.withLabel / withPosition, and the guard
reads those two forms as well as the plain literals, so a name cannot leave its sight by
being built through the helper.

Run: python3 tools/guards/check_name_coverage.py [--write-baseline]
"""
import json
import re
import sys
from pathlib import Path

ROOTS = ["app/src/main"]
BASELINE = Path("tools/guards/check_name_coverage_baseline.json")
MAP_FILE = Path("app/src/main/java/com/civileg/app/ui/compose/components/LocalizedCheckNames.kt")

KEY_RE = re.compile(r'^\s*"([^"]+)" to R\.string\.', re.M)
PLAIN_RE = re.compile(
    r'(?:DesignSafetyCheck|SafetyCheckItem|GenericSafetyCheck)\(\s*(?:name\s*=\s*)?"([^"]*)"')
# The waffle engine writes "Rib $axis: ..." and the map keys spell the axis out. A static scanner has to
# substitute the values the engine can put there, or it reports four names as unmapped that are mapped.
AXIS_PLACEHOLDERS = ("$axis", "${'$'}axis")
AXIS_VALUES = ("X", "Y")
QC_MODULES = ("QualityControl",)
LABEL_RE = re.compile(r'CheckNameRule\.withLabel\(\s*"([^"]*)"\s*,\s*"([^"]*)"\s*\)')
POSITION_RE = re.compile(r'CheckNameRule\.withPosition\(\s*"([^"]*)"\s*,\s*"([^"]*)"\s*\)')
SEPARATOR = " - "
# The engine's affixes are stripped before the head is looked up, the way CheckNameRule parses them.
AFFIXES = ("Assumption/model flag: ", "Geometry limit: ")


def mapped_keys(map_source):
    """The keys the screen has a localized name for."""
    return set(KEY_RE.findall(map_source))


def expand_axes(name):
    """The names a literal can stand for at runtime: an axis placeholder is X or Y."""
    for ph in AXIS_PLACEHOLDERS:
        if ph in name:
            return {name.replace(ph, v) for v in AXIS_VALUES}
    return {name}


def names_in_source(source):
    """Every check name a source file builds: plain literals, the helper's two forms, axes expanded."""
    names = set()
    for n in PLAIN_RE.findall(source):
        names |= expand_axes(n)
    for key, qualifier in LABEL_RE.findall(source):
        names.add(key + SEPARATOR + qualifier)
    for key, qualifier in POSITION_RE.findall(source):
        names.add(key + SEPARATOR + qualifier)
    return names


def head(name):
    for affix in AFFIXES:
        while name.startswith(affix):
            name = name[len(affix):]
    return name.split(SEPARATOR, 1)[0]


def unmapped(names, keys):
    """The names whose head has no localized entry, sorted."""
    return sorted({n for n in names if head(n) not in keys})


def compare(found, baseline):
    """(new, fixed): names to add, and baseline entries that are mapped now."""
    found, baseline = set(found), set(baseline)
    return sorted(found - baseline), sorted(baseline - found)


def all_names_by_file():
    """name -> the files that build it."""
    out = {}
    for root in ROOTS:
        for path in Path(root).rglob("*.kt"):
            for name in names_in_source(path.read_text(encoding="utf-8", errors="ignore")):
                out.setdefault(name, set()).add(str(path))
    return out


def reachable(files):
    """False when every file that builds this name is a QC module, whose screens do not use the map."""
    return not files or any(not any(m in f for m in QC_MODULES) for f in files)


def split(found_by_file):
    """(reachable, not_wired_yet) unmapped names."""
    reach, unwired = [], []
    for name, files in found_by_file.items():
        (reach if reachable(files) else unwired).append(name)
    return sorted(reach), sorted(unwired)


def main():
    write = "--write-baseline" in sys.argv
    keys = mapped_keys(MAP_FILE.read_text(encoding="utf-8"))
    by_file = all_names_by_file()
    found = {n: f for n, f in by_file.items() if head(n) not in keys}
    reach, unwired = split(found)

    if write:
        BASELINE.write_text(json.dumps({"reachable": reach, "not_wired_yet": unwired},
                                       indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        print("check-name coverage baseline written: %d reachable, %d not wired yet."
              % (len(reach), len(unwired)))
        return 0

    baseline = json.loads(BASELINE.read_text(encoding="utf-8")) if BASELINE.exists() else {"reachable": [], "not_wired_yet": []}
    new_r, fixed_r = compare(reach, baseline.get("reachable", []))
    new_u, fixed_u = compare(unwired, baseline.get("not_wired_yet", []))

    if new_r or fixed_r or new_u or fixed_u:
        if new_r:
            print("Check names on a surface that uses the map, with no localized entry and no baseline entry:")
            for name in new_r:
                print("  %s" % name)
        if new_u:
            print("Check names from a surface that does not use the map yet, not in the baseline:")
            for name in new_u:
                print("  %s" % name)
        if fixed_r or fixed_u:
            print("Baseline entries that have a localized entry now - shrink the baseline with --write-baseline:")
            for name in sorted(fixed_r + fixed_u):
                print("  %s" % name)
        return 1

    print("Check-name coverage: %d reachable and %d not-wired-yet name(s) without a localized entry, "
          "all inside the baseline. Both lists may only shrink." % (len(reach), len(unwired)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
