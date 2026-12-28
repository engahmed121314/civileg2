#!/usr/bin/env python3
"""no_inline_utilization_divisions must count a utilization written as a division in a val/var initializer,
including the multi-line forms, and must not count a division inside a string, a commented-out declaration, a
ratio that is not named "util", or a utilization assembled from other utilizations.

Dec 28: this case used to import the guard and call `sites_in_source()` on each snippet. That proved the matcher
and nothing else - the program CI runs was never started, so its argument handling, its baseline ratchet and its
exit code were untested. Each snippet is now a file in a tree, and the guard is run against that tree as a
program: what is asserted is the exit code and the count the program itself reports.

The guard resolves its baseline beside itself (`Path(__file__).with_name(...)`), so the tree the case builds is a
whole miniature repository: the guard file is copied into <tree>/tools/guards/, the fixture baseline is written
next to that copy, and the guard then reads <tree> as its root with no argument at all - which is exactly the way
CI runs it.

Run: python3 tools/guards/test_no_inline_utilization_divisions_case.py
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("no_inline_utilization_divisions.py")
BASELINE_NAME = "utilization_division_baseline.json"

# The two trees the guard scans; both must exist or the program names the missing one and refuses.
DOMAIN = "app/src/main/java/com/civileg/app/domain/calculations"
CORE = "core/calculations/src/main/kotlin"

MUST_CATCH = {
    "one line": "    val flexUtil = m / mr",
    "var, with a type": "    var punchUtil: Double = vu / phiVc",
    "name contains util mid-word": "    val axialUtilization = pu / phiPn",
    "util as a whole name": "    val util = demand / capacity",
    "util with a trailing word": "    val minThkUtil = t / tMin",
    "else 2.0 fallback": "    val shearUtil = if (phiVc > 0) vu / phiVc else 2.0",
    "divisor floored": "    val util = vu / phiVc.coerceAtLeast(1e-9)",
    "multi-line if body": "    val boltUtil = if (capacity > 0) {\n        required / capacity\n    } else 2.0",
    "multi-line maxOf": "    val utilization = maxOf(\n        if (soil > 0) maxOf(q1, q2) / soil else 0.0,\n        0.0\n    )",
}

MUST_NOT_CATCH = {
    "division in a string": '    val utilText = "a/b"',
    "commented out": "    // val util = a / b",
    "block comment": "    /*\n    val util = a / b\n    */",
    "no division": "    val util = a * b",
    # A slash inside a char literal is not a division, and a // after a char literal is still a comment.
    "slash inside a char literal": "    val utilFlag = if (c == '/') 1.0 else 2.0",
    "comment after a char literal": '    val utilText = if (c == \'"\') "x" else "y" // val util = a / b',
    "not named util": "    val ratio = a / b",
    "assembled from other utilizations": "    val assessedMaxUtil = listOf(\n        flexUtil,\n        shearUtil\n    )",
    "utilization read off a list, no division": "    val utilization = checks.maxOfOrNull { it.utilization }",
    "function call, not a declaration": "    return demand / capacity",
    "empty": "",
}

SHOULD_COUNT_TWO = {
    "two on one line": "    val utilA = a / b; val utilB = c / d",
    "two declarations, one line apart": "    val flexUtil = m / mr\n    val shearUtil = v / vc",
}

NEW = re.compile(r"NEW\s+(\S+): (\d+) utilization division")


def repo(root: Path, baseline: dict):
    """A miniature repository: the guard, its baseline beside it, and both scan trees."""
    (root / "tools" / "guards").mkdir(parents=True, exist_ok=True)
    shutil.copyfile(GUARD, root / "tools" / "guards" / GUARD.name)
    (root / "tools" / "guards" / BASELINE_NAME).write_text(json.dumps(baseline), encoding="utf-8")
    (root / DOMAIN).mkdir(parents=True, exist_ok=True)
    (root / CORE).mkdir(parents=True, exist_ok=True)
    return root / "tools" / "guards" / GUARD.name


def run(source, baseline=None, argv=(), rel="core/calculations/src/main/kotlin/Sample.kt"):
    """Write one Kotlin file into a fresh tree and run the guard against it as a program."""
    with tempfile.TemporaryDirectory(prefix="niud-") as tmp:
        root = Path(tmp)
        program = repo(root, baseline or {})
        if source is not None:
            p = root / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text("package fixture\n\nfun f() {\n%s\n}\n" % source, encoding="utf-8")
        return subprocess.run([sys.executable, str(program), *argv],
                              capture_output=True, text=True, timeout=180)


bad = []


def report(label, proc, want_code, want_count=None):
    out = proc.stdout + proc.stderr
    ok = proc.returncode == want_code
    if ok and want_count is not None:
        found = [int(n) for _, n in NEW.findall(out)]
        ok = found == [want_count]
    print(("ok   " if ok else "FAIL ") + label + ("" if ok else " -> exit %d: %s" % (proc.returncode, out.strip()[:300])))
    ok or bad.append(label)


for name, source in MUST_CATCH.items():
    report("catch   " + name, run(source), 1, want_count=1)
for name, source in MUST_NOT_CATCH.items():
    report("ignore  " + name, run(source), 0)
for name, source in SHOULD_COUNT_TWO.items():
    report("count   " + name, run(source), 1, want_count=2)

# The ratchet, as a program: an entry the file still matches passes, one the file outgrew fails, and one the file
# fell below fails because a repair has to be recorded. These were never exercised by the import-only version.
SITE = "    val flexUtil = m / mr"
report("ratchet an entry that matches the file", run(SITE, {"core/calculations/src/main/kotlin/Sample.kt": 1}), 0)
proc = run(SITE + "\n" + "    val shearUtil = v / vc", {"core/calculations/src/main/kotlin/Sample.kt": 1})
out = proc.stdout + proc.stderr
print(("ok   " if proc.returncode == 1 and "GREW" in out else "FAIL ")
      + "ratchet a file that grew past its entry"
      + ("" if proc.returncode == 1 and "GREW" in out else " -> exit %d: %s" % (proc.returncode, out.strip()[:300])))
(proc.returncode == 1 and "GREW" in out) or bad.append("ratchet a file that grew past its entry")

proc = run(SITE, {"core/calculations/src/main/kotlin/Sample.kt": 2})
out = proc.stdout + proc.stderr
print(("ok   " if proc.returncode == 1 and "FELL" in out else "FAIL ")
      + "ratchet a file that fell below its entry"
      + ("" if proc.returncode == 1 and "FELL" in out else " -> exit %d: %s" % (proc.returncode, out.strip()[:300])))
(proc.returncode == 1 and "FELL" in out) or bad.append("ratchet a file that fell below its entry")

# A tree with both roots present and no Kotlin in them: the program must refuse rather than report clean.
proc = run(None)
out = proc.stdout + proc.stderr
print(("ok   " if proc.returncode == 1 and "SCAN 0" in out else "FAIL ")
      + "refuse   a tree that holds no Kotlin file"
      + ("" if proc.returncode == 1 and "SCAN 0" in out else " -> exit %d: %s" % (proc.returncode, out.strip()[:300])))
(proc.returncode == 1 and "SCAN 0" in out) or bad.append("refuse a tree that holds no Kotlin file")

if bad:
    print("\n%d case(s) failed" % len(bad))
    sys.exit(1)
print("\n%d case(s) passed" % (len(MUST_CATCH) + len(MUST_NOT_CATCH) + len(SHOULD_COUNT_TWO) + 4))
