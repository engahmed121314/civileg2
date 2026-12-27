#!/usr/bin/env python3
"""resource_apostrophes must catch the apostrophe aapt2 rejects, in any element
of any values file, and must not fire on the forms aapt2 reads literally.

It runs the guard's own entry point against a temporary resource tree, so the
check CI depends on is proven through main() rather than around it.

Run: python3 tools/guards/test_resource_apostrophes_case.py
"""
import contextlib
import importlib.util
import io
import sys
import tempfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("resource_apostrophes.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)


def run(files):
    """Run main() over a temporary resource tree made of {relative path: text}."""
    old_root = g.ROOT
    out = io.StringIO()
    try:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for rel, text in files.items():
                path = root / rel
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(text, encoding="utf-8")
            g.ROOT = root
            with contextlib.redirect_stdout(out):
                code = g.main([])
    finally:
        g.ROOT = old_root
    return code, out.getvalue()


RES = "app/src/main/res"


def check_catches():
    failures = []
    cases = {
        "a <string> body": f'''<resources>
    <string name="a">the bar schedule's total</string>
</resources>
''',
        "a <string-array> item, in a file the aapt2 step never compiles": f'''<resources>
    <string-array name="notes">
        <item>It's the schedule's total</item>
    </string-array>
</resources>
''',
        "a wrapped <string> body": f'''<resources>
    <string name="a">the bar schedule's
        total for this stair</string>
</resources>
''',
        "a <plurals> item": f'''<resources>
    <plurals name="bars">
        <item quantity="one">one bar's length</item>
    </plurals>
</resources>
''',
        # Dec 27: a body that OPENS a double quote and never closes it. The exemption is "wrapped in double
        # quotes at both ends"; the case for a body wrapped at both ends already existed, but nothing pinned
        # the ends as a pair - with the three tests joined by "or" instead of "and" this body was exempted
        # and passed, though aapt2 reads its opening quote as the start of a quote and rejects the file.
        "a body with an opening quote and no closing one": '''<resources>
    <string name="a">"the bar schedule's total</string>
</resources>
''',
    }
    for name, text in cases.items():
        file = "values/arrays.xml" if "array" in name else "values/strings.xml"
        code, out = run({f"{RES}/{file}": text})
        if code != 1 or "FAILED" not in out:
            failures.append(f"should catch {name}; exit {code}: {out.strip()[:160]}")
        elif f"{RES}/{file}" not in out:
            failures.append(f"should name the file for {name}: {out.strip()[:160]}")
    return failures


def check_does_not_catch():
    failures = []
    cases = {
        "an escaped apostrophe": '''<resources>
    <string name="a">Press \\'Solve\\' to start</string>
</resources>
''',
        "a body wrapped in double quotes": '''<resources>
    <string name="a">"It's the schedule's total"</string>
</resources>
''',
        "an apostrophe in an XML comment": '''<resources>
    <!-- the old string was the bar schedule's total -->
    <string name="a">the bar schedule total</string>
</resources>
''',
        "no apostrophe at all": '''<resources>
    <string name="a">the bar schedule total</string>
</resources>
''',
    }
    for name, text in cases.items():
        code, out = run({f"{RES}/values/strings.xml": text})
        if code != 0:
            failures.append(f"should pass {name}; exit {code}: {out.strip()[:160]}")
    return failures


def check_reads_every_values_file():
    """The aapt2 step compiles strings.xml only; this guard must read the rest."""
    failures = []
    code, out = run({
        f"{RES}/values/strings.xml": '<resources>\n    <string name="a">clean</string>\n</resources>\n',
        f"{RES}/values-ar/strings.xml": '<resources>\n    <string name="a">نظيف</string>\n</resources>\n',
        f"{RES}/values/waffle_scope.xml": '<resources>\n    <string name="a">the waffle\'s scope</string>\n</resources>\n',
    })
    if code != 1 or "values/waffle_scope.xml" not in out:
        failures.append(f"should read waffle_scope.xml; exit {code}: {out.strip()[:200]}")

    code, out = run({"app/src/main/res/values/strings.xml": '<resources>\n</resources>\n'})
    if code != 0:
        failures.append(f"a tree with no violation should pass; exit {code}: {out.strip()[:160]}")

    old_root = g.ROOT
    try:
        with tempfile.TemporaryDirectory() as tmp:
            g.ROOT = Path(tmp)
            with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
                code = g.main([])
    finally:
        g.ROOT = old_root
    if code != 2:
        failures.append(f"a tree with no values files should exit 2, not {code}")
    return failures


def main():
    failures = check_catches() + check_does_not_catch() + check_reads_every_values_file()
    if failures:
        print("resource_apostrophes case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("resource_apostrophes case test: OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
