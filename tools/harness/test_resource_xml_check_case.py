#!/usr/bin/env python3
"""resource_xml_check must flag a real unescaped apostrophe and must not flag one in a comment.

The check runs line by line and names the last <string name> it saw, so a comment is doubly dangerous
there: its prose is read as resource content, and a name written inside one is attributed to the next
line. Both were live - the comment above footing_punching_interior_only carries "footing's" and
"engine's" and the check reported them against frame_model_summary - so both are pinned here.

Run: python3 tools/harness/test_resource_xml_check_case.py
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
CHECK = os.path.join(HERE, "resource_xml_check.py")


def run(files):
    """Run the real check over a temporary repo layout made of {relative path: text}."""
    tmp = tempfile.mkdtemp()
    try:
        for rel, text in files.items():
            path = os.path.join(tmp, rel)
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path, "w", encoding="utf-8") as f:
                f.write(text)
        r = subprocess.run([sys.executable, CHECK, tmp], capture_output=True, text=True)
        return r.returncode, r.stdout
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


STRINGS = "app/src/main/res/values/strings.xml"

CASES = {
    "a one-line comment carrying an apostrophe": (
        '<resources>\n'
        '    <string name="frame_model_summary">Frame model</string>\n'
        '    <!-- Scope of the footing\'s punching check. -->\n'
        '    <string name="footing_punching">The punching check covers an interior column.</string>\n'
        '</resources>\n',
        0,
        None,
    ),
    "a two-line comment carrying apostrophes, as in values/strings.xml": (
        '<resources>\n'
        '    <string name="frame_model_summary">Frame model</string>\n'
        '    <!-- Scope of the isolated footing\'s punching check. The engine states it on every isolated result;\n'
        '         the page prints this resource and the report prints the engine\'s sentence. -->\n'
        '    <string name="footing_punching">The punching check covers an interior column.</string>\n'
        '</resources>\n',
        0,
        None,
    ),
    "a comment inside a string body": (
        '<resources>\n'
        '    <string name="a">before<!-- the row\'s note -->after</string>\n'
        '</resources>\n',
        0,
        None,
    ),
    "a real unescaped apostrophe in a body": (
        '<resources>\n'
        '    <string name="bar_total">the schedule\'s total</string>\n'
        '</resources>\n',
        1,
        "bar_total",
    ),
    "a name inside a comment must not be the attributed key": (
        '<resources>\n'
        '    <string name="frame_model_summary">Frame model</string>\n'
        '    <!-- <string name="ghost">a note -->\n'
        '    <string name="bar_total">the schedule\'s total</string>\n'
        '</resources>\n',
        1,
        "bar_total",
    ),
    "a bad \\u escape": (
        '<resources>\n'
        '    <string name="a">\\u12</string>\n'
        '</resources>\n',
        1,
        "a",
    ),
    "a bare backslash": (
        '<resources>\n'
        '    <string name="a">C:\\path</string>\n'
        '</resources>\n',
        1,
        "a",
    ),
}


def main():
    failures = []
    for name, (body, want_code, want_name) in CASES.items():
        code, out = run({STRINGS: body})
        if code != want_code:
            failures.append("%s: exit %d, wanted %d: %s" % (name, code, want_code, out.strip()[:200]))
            continue
        if want_name is not None and want_name not in out:
            failures.append("%s: the report should name %r: %s" % (name, want_name, out.strip()[:200]))
        if want_name is not None and "ghost" in out:
            failures.append("%s: a name written inside a comment was used: %s" % (name, out.strip()[:200]))
    if failures:
        print("resource_xml_check case test: FAILED")
        for f in failures:
            print("  " + f)
        return 1
    print("resource_xml_check case test: OK - %d case(s)" % len(CASES))
    return 0


if __name__ == "__main__":
    sys.exit(main())
