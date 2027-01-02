#!/usr/bin/env python3
"""The pages the page-artifact contract excuses a drawing are the pages the case excuses one, in both directions.

tools/ci/page-artifact-contract.txt says which files each page owes, and a line that omits 03-drawing.dxf says the page
owes no drawing. The case cannot read that file - it runs on a device against the app's assets, not the repository
tree - so it keeps the same answer in PageArtifactTest.pagesOwingNoDxf. A second list is the only option there, and a
second list drifts. Two ways that drift has teeth:

  - a page in the case's set whose contract line asks for 03-drawing.dxf: the case skips the drawing the contract
    requires, so the page can read complete with the file missing. A check that is quietly not asked is worse than one
    that fails, because nothing in the run says which question went unasked.
  - a page whose contract line omits 03-drawing.dxf and which is not in the set: the case demands a drawing nobody
    owes and fails the page for it. That is what concrete_mix did on run 53276953745 - no DXF control on the screen, no
    contract line asking for one, and a red step whose own sentence, "the page offers no export button, and its
    contract still asks for 03-drawing", named the contract as the thing asking.

Neither list is the authority over the other; they have to agree, and this exits non-zero when they do not. A file it
cannot read is not an agreement either: a renamed declaration or a missing contract would otherwise pass this check by
having nothing to compare, which is the same silent-pass shape the two failures above are about.

Usage: python3 tools/ci/check-dxf-obligations.py [root]
Exit: 0 the two agree, 1 they disagree (each disagreement named), 2 one of the two could not be read.
"""

import re
import sys
from pathlib import Path

CONTRACT = "tools/ci/page-artifact-contract.txt"
CASE = "app/src/androidTest/java/com/civileg/app/PageArtifactTest.kt"
DXF = "03-drawing.dxf"

# The declaration is matched as a declaration, not as the name anywhere in the file: the property is referenced at the
# boxes verdict, and a search for the name alone would find that reference and read an empty set out of it.
DECLARATION = re.compile(
    r"pagesOwingNoDxf\s*:\s*Set<String>\s*=\s*(?:setOf\(([^)]*)\)|emptySet\(\))"
)


def contract_pages_owing_no_drawing(root):
    """The pages whose contract line does not ask for 03-drawing.dxf, or (None, why) if the file cannot be read."""
    path = root / CONTRACT
    if not path.is_file():
        return None, "%s is missing, so no page's obligations are declared" % CONTRACT
    owing = set()
    for line in path.read_text(encoding="utf-8").splitlines():
        s = line.strip()
        if not s or s.startswith("#"):
            continue
        fields = s.split()
        # The page id is the first field; NOT-RUN sits where a file name would, and is not one.
        if DXF not in fields[1:]:
            owing.add(fields[0])
    return owing, None


def case_pages_owing_no_drawing(root):
    """The pages PageArtifactTest excuses a drawing, or (None, why) if the declaration cannot be read."""
    path = root / CASE
    if not path.is_file():
        return None, "%s is missing" % CASE
    text = path.read_text(encoding="utf-8")
    match = DECLARATION.search(text)
    if not match:
        return None, ("no `pagesOwingNoDxf: Set<String> = setOf(...)` declaration in %s: this check cannot read the"
                      " case's list, so it cannot compare it" % CASE)
    return set(re.findall(r'"([^"]+)"', match.group(1) or "")), None


def main(argv):
    root = Path(argv[1]) if len(argv) > 1 else Path.cwd()
    contract, contract_error = contract_pages_owing_no_drawing(root)
    case, case_error = case_pages_owing_no_drawing(root)
    errors = [e for e in (contract_error, case_error) if e]
    if errors:
        for e in errors:
            print("FAIL " + e)
        print("dxf obligations: not compared")
        return 2

    failures = []
    for page in sorted(case - contract):
        failures.append(
            "%s is excused a drawing by PageArtifactTest.pagesOwingNoDxf, but its contract line asks for %s: the case"
            " skips a file the contract requires, so the page can read complete with its drawing missing" % (page, DXF)
        )
    for page in sorted(contract - case):
        failures.append(
            "%s owes no drawing by its contract line, but it is not in PageArtifactTest.pagesOwingNoDxf: the case"
            " demands a drawing nobody owes and fails the page for it" % page
        )
    if failures:
        for f in failures:
            print("FAIL " + f)
        print("dxf obligations: %d disagreement(s) between %s and %s" % (len(failures), CONTRACT, CASE))
        return 1
    print("dxf obligations: %d page(s) owe no drawing in both files (%s)"
          % (len(contract), ", ".join(sorted(contract)) or "none"))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
