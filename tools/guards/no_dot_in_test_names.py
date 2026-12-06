#!/usr/bin/env python3
"""Fail when a backticked Kotlin method name contains a dot.

The JVM rejects '.' in a method name, and Kotlin backticks do not exempt a method from that rule, so

    @Test fun `0.8 fcu`() { }

is INVALID_CHARACTERS at compile time. One such name takes the whole file's tests with it, so the run
reports a compile error and nothing says that the guards in that file quietly stopped existing. That is
worse than a failing test: a failure names itself, a compile error hides what it removed.

Usage:
    python tools/guards/no_dot_in_test_names.py            # every Kotlin test source in the repo
    python tools/guards/no_dot_in_test_names.py PATH ...   # only these files or directories

Exit status 1 and one line per offender, as file:line: name, when a name contains a dot.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TEST_DIRS = ("src/test", "src/androidTest")
SKIP_PARTS = {".git", "build", ".gradle", ".idea", "node_modules"}

# A backticked span that is immediately followed by "(" is a call or a declaration, and that is where a
# method name sits. Backticks elsewhere in Kotlin (imports, escapes) are left alone.
BACKTICKED_CALL = re.compile(r"`([^`\n]+)`\s*\(")


def test_sources():
    for base in (ROOT,):
        for path in base.rglob("*.kt"):
            if SKIP_PARTS & set(path.parts):
                continue
            parts = path.parts
            if any(
                f"{parts[i]}/{parts[i + 1]}" in TEST_DIRS
                for i in range(len(parts) - 1)
            ):
                yield path


def sources_from_args(args):
    for arg in args:
        p = Path(arg)
        if p.is_dir():
            for path in p.rglob("*.kt"):
                if not SKIP_PARTS & set(path.parts):
                    yield path
        elif p.is_file():
            yield p


def offenders(paths):
    for path in paths:
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError as exc:
            print(f"cannot read {path}: {exc}", file=sys.stderr)
            continue
        for number, line in enumerate(text.splitlines(), 1):
            for match in BACKTICKED_CALL.finditer(line):
                name = match.group(1)
                if "." not in name:
                    continue
                try:
                    shown = path.relative_to(ROOT)
                except ValueError:
                    shown = path
                yield f"{shown}:{number}: `{name}`"


def main(argv):
    paths = list(sources_from_args(argv)) if argv else list(test_sources())
    bad = list(offenders(paths))
    if not bad:
        print(f"no dotted names in {len(paths)} Kotlin test sources")
        return 0
    print("A backticked method name may not contain a dot: the JVM rejects it and the whole file's")
    print("tests fail to compile, so every guard in that file stops running. Use an underscore.")
    for line in bad:
        print(line)
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
