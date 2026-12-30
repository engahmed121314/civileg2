#!/usr/bin/env python3
"""Guard: a bare apostrophe in a values file fails the build, so it fails here first.

aapt2 reads a bare apostrophe in a resource body as the start of a quoted section
and rejects the whole file with "unescaped apostrophe in string" and "not a valid
string". That happens in mergeFreeDebugResources, before a single test runs, and
the message names the line but not the two characters that fix it. The fix is
always the same: \\' instead of ', or the body wrapped in double quotes.

Where this sits next to resource_strings_compile.py:

- that guard compiles `values*/strings.xml` with the exact aapt2 AGP resolves, and
  it is the only check that proves a resource compiles. It is the authority.
- it reads strings.xml only. This tree also carries values/arrays.xml,
  values/waffle_scope.xml and values-ar/waffle_scope.xml, and no CI step compiles
  those, so an apostrophe in a <string-array> item or in waffle_scope.xml reaches
  the build with nothing in front of it. This guard reads every `values*/*.xml`.
- this one needs python and nothing else: no SDK, no network, no aapt2 jar. It is
  the floor a lane without an Android toolchain can stand on before it asks for a
  build.

What counts: a ' in the body of a <string> or <item> element that is not escaped
as \\' and whose body is not wrapped in double quotes, which is the form aapt2
reads literally. XML comments are stripped before the bodies are read, so a
commented-out string is not counted. The file is read once rather than line by
line, so a body that wraps over several lines is read whole.

There is no baseline. This class either appears in the tree or it does not, and a
file that cannot compile must not be recorded as accepted.

Usage: python3 tools/guards/resource_apostrophes.py     (from the repo root)
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

COMMENT = re.compile(r"<!--.*?-->", re.S)
ELEMENT = re.compile(r"<(string|item)\b[^>]*>(.*?)</\1>", re.S)


def res_dir() -> Path:
    """The resource tree. A function, not a constant, so a case test can point
    ROOT at a temporary tree and run the real scan."""
    return ROOT / "app" / "src" / "main" / "res"


def values_files():
    return sorted(res_dir().glob("values*/*.xml"))


def offending(body: str) -> bool:
    """True when aapt2 will read this body's apostrophe as the start of a quote."""
    text = body.strip()
    if len(text) >= 2 and text.startswith('"') and text.endswith('"'):
        return False
    return "'" in text.replace("\\'", "")


def scan_file(path: Path):
    """[(line number, body)] for every body aapt2 would reject."""
    hits = []
    try:
        text = path.read_text(encoding="utf-8")
    except (UnicodeDecodeError, OSError):
        return hits
    text = COMMENT.sub(lambda m: "\n" * m.group(0).count("\n"), text)
    for match in ELEMENT.finditer(text):
        body = match.group(2)
        if offending(body):
            line = text.count("\n", 0, match.start()) + 1
            hits.append((line, " ".join(body.split())[:120]))
    return hits


def collect():
    found = {}
    for path in values_files():
        hits = scan_file(path)
        if hits:
            found[str(path.relative_to(ROOT))] = hits
    return found


def main(argv):
    global ROOT
    argv = list(argv)
    if "--root" in argv:
        i = argv.index("--root")
        if i + 1 >= len(argv):
            print("resource_apostrophes: --root takes the path of the repository to read", file=sys.stderr)
            return 2
        ROOT = Path(argv[i + 1]).resolve()
        del argv[i:i + 2]
    files = values_files()
    if not files:
        print(f"resource_apostrophes: no values files under {res_dir()}", file=sys.stderr)
        return 2

    found = collect()
    if found:
        print("Resource apostrophe guard: FAILED")
        for path, hits in sorted(found.items()):
            for line, body in hits:
                print(f"  {path}:{line}: unescaped apostrophe in a resource body: {body}")
        total = sum(len(h) for h in found.values())
        print(
            f"\n{total} unescaped apostrophe(s) in {len(found)} file(s). aapt2 rejects each of these "
            "in mergeFreeDebugResources. Escape it as \\' or wrap the body in double quotes."
        )
        return 1

    print(f"Resource apostrophe guard: OK - {len(files)} values files, no bare apostrophe in a resource body.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
