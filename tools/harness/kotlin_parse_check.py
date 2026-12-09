#!/usr/bin/env python3
"""Parse check: run kotlinc over a file with the resource ids stubbed, and report SYNTAX errors only.

A file that references R.string.* cannot compile without an Android SDK, but it can be parsed. This writes a stub
`R` object holding every id the file names and compiles the file with it. Unresolved references to androidx and to
the rest of the app are expected and are not reported; what is reported, and what must be zero, is every syntax
error - the class of mistake that text guards cannot see.

  python tools/harness/kotlin_parse_check.py app/src/main/java/.../SomeFile.kt

Requires the harness kotlinc:  ./tools/harness/beam-harness.sh setup
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

KOTLINC = Path("/tmp/kc/kotlinc/bin/kotlinc")
R_REF = re.compile(r"\bR\.(\w+)\.(\w+)")
SYNTAX = re.compile(r"(expecting|syntax error|unexpected token|unexpected symbol)", re.IGNORECASE)


def stub_for(files):
    groups = {}
    for path in files:
        for group, name in R_REF.findall(Path(path).read_text(encoding="utf-8")):
            groups.setdefault(group, set()).add(name)
    body = []
    for group, names in sorted(groups.items()):
        entries = "\n".join(f"        const val {n} = 0" for n in sorted(names))
        body.append(f"    object {group} {{\n{entries}\n    }}")
    return "package com.civileg.app\n\nobject R {\n" + "\n".join(body) + "\n}\n"


def main():
    files = sys.argv[1:]
    if not files:
        print("usage: kotlin_parse_check.py <file.kt>...")
        return 2
    if not KOTLINC.exists():
        print("kotlinc not installed: run ./tools/harness/beam-harness.sh setup")
        return 2
    with tempfile.TemporaryDirectory() as tmp:
        stub = Path(tmp) / "RStub.kt"
        stub.write_text(stub_for(files), encoding="utf-8")
        run = subprocess.run(
            [str(KOTLINC), "-nowarn", "-d", str(Path(tmp) / "out"), *files, str(stub)],
            capture_output=True, text=True,
        )
    output = run.stdout + run.stderr
    syntax = [line for line in output.split("\n") if SYNTAX.search(line)]
    unresolved = sum("unresolved reference" in line for line in output.split("\n"))
    if syntax:
        print(f"SYNTAX ERRORS: {len(syntax)}")
        for line in syntax:
            print("  " + line.strip())
        return 1
    print(f"parse ok: {len(files)} file(s), 0 syntax errors ({unresolved} unresolved references, expected without the SDK)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
