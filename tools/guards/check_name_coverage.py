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
LABEL_RE = re.compile(r'CheckNameRule\.withLabel\(\s*"([^"]*)"\s*,\s*"([^"]*)"\s*\)')
POSITION_RE = re.compile(r'CheckNameRule\.withPosition\(\s*"([^"]*)"\s*,\s*"([^"]*)"\s*\)')
SEPARATOR = " - "
# The engine's affixes are stripped before the head is looked up, the way CheckNameRule parses them.
AFFIXES = ("Assumption/model flag: ", "Geometry limit: ")


def mapped_keys(map_source):
    """The keys the screen has a localized name for."""
    return set(KEY_RE.findall(map_source))


def names_in_source(source):
    """Every check name a source file builds: plain literals, and the helper's two forms."""
    names = set(PLAIN_RE.findall(source))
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


def all_names():
    names = set()
    for root in ROOTS:
        for path in Path(root).rglob("*.kt"):
            names |= names_in_source(path.read_text(encoding="utf-8", errors="ignore"))
    return names


def main():
    write = "--write-baseline" in sys.argv
    keys = mapped_keys(MAP_FILE.read_text(encoding="utf-8"))
    found = unmapped(all_names(), keys)

    if write:
        BASELINE.write_text(json.dumps({"names": found}, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        print("check-name coverage baseline written: %d name(s) without a localized entry." % len(found))
        return 0

    baseline = json.loads(BASELINE.read_text(encoding="utf-8"))["names"] if BASELINE.exists() else []
    new, fixed = compare(found, baseline)

    if new or fixed:
        if new:
            print("Check names with no localized entry that the baseline does not list "
                  "(an Arabic screen prints these in English):")
            for name in new:
                print("  %s" % name)
        if fixed:
            print("Baseline entries that have a localized entry now - shrink the baseline with --write-baseline:")
            for name in fixed:
                print("  %s" % name)
        return 1

    print("Check-name coverage: %d name(s) without a localized entry, all inside the baseline. "
          "The baseline may only shrink." % len(found))
    return 0


if __name__ == "__main__":
    sys.exit(main())
