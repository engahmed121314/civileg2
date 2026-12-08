#!/usr/bin/env python3
"""resource_xml_check.py must fire on each defect it claims to catch, and stay quiet on clean files.

Each case builds a throwaway repo with one strings.xml, runs the checker, and looks at the exit
code and at what it prints (the resource name and the file). The last case runs it over this
repo, which must be clean: that is the known-good baseline the check starts from.

  python3 tools/harness/test_resource_xml_check.py
"""
import os, subprocess, sys, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
CHECK = os.path.join(HERE, "resource_xml_check.py")
REPO = os.path.dirname(os.path.dirname(HERE))


def run(repo):
    p = subprocess.run([sys.executable, CHECK, repo], capture_output=True, text=True)
    return p.returncode, p.stdout + p.stderr


def build(res_dir, body):
    d = tempfile.mkdtemp()
    path = os.path.join(d, "app", "src", *res_dir.split("/"), "strings.xml")
    os.makedirs(os.path.dirname(path))
    with open(path, "w", encoding="utf-8") as fh:
        fh.write('<resources>\n%s\n</resources>\n' % body)
    return d, path


fails = []

def case(name, res_dir, body, want_rc, want_in_output=()):
    repo, path = build(res_dir, body)
    rc, out = run(repo)
    ok = rc == want_rc and all(w in out for w in want_in_output) and (want_rc == 0 or path in out)
    print(("ok   " if ok else "FAIL ") + name)
    if not ok:
        fails.append(name); print(out)


case("clean file passes", "main/res/values", '    <string name="a">It\\\'s fine, \\u0627 and \\n</string>', 0)
case("unescaped apostrophe is flagged with resource name and file", "main/res/values",
     '    <string name="cover_note">Don\'t print the page</string>', 1, ["cover_note", "unescaped apostrophe"])
case("bad \\u escape is flagged", "main/res/values-ar",
     '    <string name="bad_u">value \\u12G4 here</string>', 1, ["bad_u", "bad \\u escape"])
case("bare backslash is flagged", "main/res/values",
     '    <string name="bare">C:\\dir</string>', 1, ["bare", "bare backslash"])
case("values-ar is read", "main/res/values-ar",
     '    <string name="ar_apos">it\'s</string>', 1, ["ar_apos"])
case("debug res is read", "debug/res/values",
     '    <string name="dbg">it\'s</string>', 1, ["dbg"])
case("apostrophe inside a tag attribute is not flagged", "main/res/values",
     '    <string name="ok" formatted=\'false\'>fine</string>', 0)

rc, out = run(REPO)
ok = rc == 0 and "0 problem" in out
print(("ok   " if ok else "FAIL ") + "this repo is clean (baseline)")
if not ok:
    fails.append("baseline"); print(out)
sys.exit(1 if fails else 0)
