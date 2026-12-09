#!/usr/bin/env python3
"""Survey: every check name the app can print, against the map that translates it.

A name the map does not hold is printed in English on an Arabic screen. This walks the domain - the construction
sites of every check type and the label lists those sites pass - rather than the screens, because a grep of the
screens is how a name gets missed: a page renders whatever the engine handed it.

Two kinds of name:
  * literal, taken from the first string argument at a construction site, or from a label list;
  * dynamic, where the name is built at run time. Those are NOT skipped: a name is recorded as a prefix pattern, the
    same way the reason map handles the stair refusal, so the prefix has to be mapped too.

Run with no arguments for the count (always exits 0). Run with --fail to exit 1 on any unmapped name; that is the
mode CI will use once the map is complete.
"""
import re
import sys
from pathlib import Path

ROOTS = ["app/src/main/java", "core/calculations/src/main/kotlin"]
CHECK_TYPES = [
    "SafetyCheckItem", "ShearWallSafetyCheck", "DesignSafetyCheck", "GenericSafetyCheck",
    "TankSafetyCheck", "StairSafetyCheck", "WallSafetyCheck", "DeepBeamCheck",
    "PileGroupCheck", "SettlementCheck", "WaffleReviewCheck",
]
CTOR = re.compile(r"\b(" + "|".join(CHECK_TYPES) + r")\(")
LABEL_PAIR = re.compile(r'"((?:[^"\\]|\\.)*)"\s+to\s+(?!\s*")')
# A row name is one line of text: no escape sequence, no brace, no bracket.
LABEL_LIKE = re.compile(r"^[^\n\\{}\[\]]{3,90}$")
# A name built at run time carries an interpolation or a printf specifier. A bare percent sign in a label ("≥ 95%")
# is text, not a placeholder.
BUILT_AT_RUNTIME = re.compile(r"\$|%[.\d]*[sdf]")
ARABIC = re.compile(r"[\u0600-\u06FF]")
LIT = re.compile(r'"((?:[^"\\]|\\.)*)"')
MAP_FILE = "app/src/main/java/com/civileg/app/ui/compose/components/LocalizedCheckNames.kt"


def kotlin_files():
    for root in ROOTS:
        for path in sorted(Path(root).rglob("*.kt")):
            if any(part in {"build", ".gradle", ".git"} for part in path.parts):
                continue
            yield path


def map_keys():
    text = Path(MAP_FILE).read_text(encoding="utf-8")
    keys = set()
    for name in ("checkNameResources", "checkReasonResources"):
        start = text.index(f"private val {name}")
        depth, position = 0, text.index("mapOf(", start) + len("mapOf(")
        for index in range(position, len(text)):
            depth += text[index] in "(["
            depth -= text[index] in ")]"
            if depth == 0:
                keys |= set(LIT.findall(text[position:index]))
                break
    return keys


def survey():
    literal, dynamic = {}, {}
    for path in kotlin_files():
        text = path.read_text(encoding="utf-8", errors="replace")
        lines = text.split("\n")
        for index, line in enumerate(lines):
            if line.strip().startswith("//"):
                continue
            for match in CTOR.finditer(line):
                window = "\n".join(lines[index:index + 8])[match.end():]
                found = LIT.search(window)
                if not found:
                    continue
                name = found.group(1)
                where = f"{path}:{index + 1}"
                if BUILT_AT_RUNTIME.search(name):
                    dynamic.setdefault(name, where)
                elif name.strip() not in {"---", " ("} and LABEL_LIKE.match(name):
                    literal.setdefault(name, where)
        # Label lists: a `listOf("Name" to value, ...)` whose strings are handed to a check as the row's name. Only
        # lists in a file that constructs a check are read, and only the pairs inside the listOf, so a map entry or a
        # comment cannot pass itself off as a check name.
        if not CTOR.search(text):
            continue
        for block_start in [m.start() for m in re.finditer(r"listOf\(", text)]:
            depth, end = 0, None
            for position in range(block_start + len("listOf"), len(text)):
                depth += text[position] == "("
                depth -= text[position] == ")"
                if depth == 0:
                    end = position
                    break
            if end is None:
                continue
            block = text[block_start:end]
            if " to " not in block:
                continue
            for found in LABEL_PAIR.finditer(block):
                name = found.group(1)
                if not BUILT_AT_RUNTIME.search(name) and LABEL_LIKE.match(name):
                    literal.setdefault(name, f"{path}:{text[:block_start].count(chr(10)) + 1}")
    return literal, dynamic


def main():
    literal, dynamic = survey()
    keys = map_keys()
    # A name already written in Arabic needs no entry: it is the language the map exists to produce.
    missing = sorted(n for n in literal if n not in keys and not ARABIC.search(n))
    missing_dynamic = sorted(n for n in dynamic if not any(n.startswith(k) for k in keys))
    print(f"check names: {len(literal)} literal, {len(dynamic)} built at run time")
    print(f"unmapped: {len(missing)} literal, {len(missing_dynamic)} dynamic")
    for name in missing:
        print(f"  literal  {name!r}  <- {literal[name]}")
    for name in missing_dynamic:
        print(f"  dynamic  {name!r}  <- {dynamic[name]}")
    if "--fail" in sys.argv and (missing or missing_dynamic):
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
