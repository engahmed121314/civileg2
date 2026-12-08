#!/usr/bin/env python3
"""parcelize_check.py must refuse what the plugin would reject, say what it did not prove, and
never skip a file silently. Each case builds a throwaway git repo: a base commit, then a cut.

  python3 tools/harness/test_parcelize_check.py
"""
import os, subprocess, sys, tempfile

CHECK = os.path.join(os.path.dirname(os.path.abspath(__file__)), "parcelize_check.py")

PZ = "package x\nimport kotlinx.parcelize.Parcelize\nimport android.os.Parcelable\n@Parcelize\ndata class Res(val a: Int) : Parcelable\n"
PLAIN = "package x\ndata class Plain(val a: Int)\n"


def sh(cwd, *a):
    subprocess.run(a, cwd=cwd, check=True, capture_output=True)


def repo(files):
    d = tempfile.mkdtemp()
    sh(d, "git", "init", "-q")
    for n, t in files.items():
        open(os.path.join(d, n), "w").write(t)
    sh(d, "git", "add", "-A")
    sh(d, "git", "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "base")
    head = subprocess.run(["git", "rev-parse", "HEAD"], cwd=d, capture_output=True, text=True).stdout.strip()
    return d, head


def run(d, files, base=None, cwd=None):
    env = dict(os.environ)
    env.pop("HARNESS_CUT_BASE", None)
    if base is not None:
        env["HARNESS_CUT_BASE"] = base
    p = subprocess.run([sys.executable, CHECK, d] + files, cwd=cwd or d, env=env, capture_output=True, text=True)
    return p.returncode, p.stdout + p.stderr


fails = []
def check(name, ok, out=""):
    print(("ok   " if ok else "FAIL ") + name)
    if not ok:
        fails.append(name); print(out)

d, head = repo({"Res.kt": PZ, "Plain.kt": PLAIN})

rc, out = run(d, ["Res.kt"])
check("no base: a @Parcelize file is refused and the output says it needs a real build",
      rc == 3 and "Res.kt" in out and "real build" in out, out)

rc, out = run(d, ["Plain.kt"])
check("no @Parcelize file: passes, no UNPROVEN line", rc == 0 and "UNPROVEN" not in out, out)

rc, out = run(d, ["Res.kt"], base=head)
check("base set, file unchanged: compiled, UNPROVEN line with the count and the base",
      rc == 0 and "UNPROVEN: 1 @Parcelize" in out and head[:9] in out and "already accepted" in out, out)

rc, out = run(d, ["Res.kt"], base=head, cwd=tempfile.mkdtemp())
check("relative path from another cwd is still resolved against the repo", rc == 0 and "UNPROVEN: 1" in out, out)

open(os.path.join(d, "Res.kt"), "w").write(PZ.replace("val a: Int", "val a: Int, val items: List<Plain>"))
rc, out = run(d, ["Res.kt", "Plain.kt"], base=head)
check("the incident shape: a field added to an existing @Parcelize class is refused, even as List<Plain>"
      " which the old heuristic passes", rc == 3 and "changed since" in out, out)
rc, out = run(d, ["Res.kt", "Plain.kt"])
check("same file without a base is refused too", rc == 3, out)

open(os.path.join(d, "Res.kt"), "w").write(PZ)
open(os.path.join(d, "New.kt"), "w").write(PZ.replace("Res", "Fresh"))
rc, out = run(d, ["Res.kt", "New.kt"], base=head)
check("a new @Parcelize file (not at the base) is refused", rc == 3 and "New.kt" in out, out)
os.remove(os.path.join(d, "New.kt"))

rc, out = run(d, ["Res.kt"], base="0" * 40)
check("a base this checkout does not hold is refused, never fetched", rc == 3 and "never" in out, out)

rc, out = run(d, ["Missing.kt"], base=head)
check("a file that cannot be read is refused, not skipped", rc == 3 and "Missing.kt" in out, out)

d2, head2 = repo({"C.kt": "package x\n// @Parcelize is described here\n/**\n * @Parcelize\n */\nclass C\n"})
rc, out = run(d2, ["C.kt"])
check("@Parcelize in a comment is not a carrier", rc == 0 and "UNPROVEN" not in out, out)

d3, head3 = repo({"Plain.kt": PLAIN, "Res.kt": PZ.replace("val a: Int", "\n    val p: Plain")})
rc, out = run(d3, ["Res.kt", "Plain.kt"], base=head3)
check("the old heuristic still runs on unchanged files and can add a refusal", rc == 3 and "plain class" in out, out)

sys.exit(1 if fails else 0)
