#!/usr/bin/env python3
"""Fail when a public engine type is added that nothing reads.

A type in a calculations path that no other file names is either a half-finished engine or one whose
consumer was removed. Both read to a person browsing the code as if the app did that work, so the count is
baselined here and the guard's job is to stop it growing.

Definition, so the number means one thing: a top-level class, object or interface declared in
core/calculations/src/main or app/src/main/java/com/civileg/app/domain, whose name appears in no other .kt file
under those roots or under the test source sets.
Textual, so reflection and generated code would read as dead; the baseline records today's set and a new
name fails the run until it is either wired up or baselined with a reason.
"""
import json, os, re, sys

# Where a type is declared, and where its callers may be: a domain type used by a screen is live.
DECL_ROOTS = ["core/calculations/src/main", "app/src/main/java/com/civileg/app/domain"]
SCAN_ROOTS = ["core/calculations/src/main", "app/src/main/java"]
# A test that names a type is a reference: the type is not unread, it is unwired, and that is a different
# judgement. Without these roots the guard would tell a person to delete a type that a test asserts, which is
# how a belief gets thrown away with its code.
TEST_ROOTS = ["core/calculations/src/test", "app/src/test"]
BASELINE = "tools/guards/dead_engine_types_baseline.json"
DECL = re.compile(
    r'^(?:@\w+(?:\([^)]*\))?\s*)*(?:public\s+|internal\s+)?'
    r'(?:data\s+|sealed\s+|abstract\s+|open\s+|enum\s+|value\s+|annotation\s+)*'
    r'(?:class|object|interface)\s+([A-Z]\w+)'
)


def kt_files(roots):
    out = []
    for root in roots:
        for dirpath, _, names in os.walk(root):
            for name in names:
                if name.endswith(".kt"):
                    out.append(os.path.join(dirpath, name))
    return out


def scan():
    files = kt_files(SCAN_ROOTS + TEST_ROOTS)
    declaring = set(kt_files(DECL_ROOTS))
    words, decls = {}, {}
    for path in files:
        text = open(path, encoding="utf8", errors="ignore").read()
        words[path] = set(re.findall(r"[A-Za-z_]\w*", text))
        if path not in declaring:
            continue
        for line in text.split("\n"):
            m = DECL.match(line)
            if m:
                decls.setdefault(m.group(1), set()).add(path)
    dead = {}
    for name, own in decls.items():
        if not any(name in words[other] for other in files if other not in own):
            dead[name] = sorted(own)[0]
    return dead


def main():
    dead = scan()
    baseline = {}
    if os.path.exists(BASELINE):
        baseline = json.load(open(BASELINE, encoding="utf8"))
    new = {n: p for n, p in dead.items() if n not in baseline}
    if new:
        print("FAIL: %d public type(s) in a calculations path that nothing reads:" % len(new))
        for name in sorted(new):
            print("  %s  %s" % (name, new[name]))
        print("Wire it up, delete it, or add it to %s with the reason it stays." % BASELINE)
        return 1
    gone = sorted(n for n in baseline if n not in dead)
    print("Dead engine types: %d baselined, %d new. %s" % (
        len(baseline), len(new), ("Baseline entries no longer dead (remove them): " + ", ".join(gone)) if gone else ""))
    # The baseline is a burn-down list, not a permission: these types are dead today, and every one of them is
    # either an engine a page should have called, an engine a newer one replaced, or work that never finished.
    print("The baseline must fall. %d baselined is the count to bring down, not a set that is allowed to be dead, "
          "and a run that leaves it at %d has stopped making progress." % (len(baseline), len(baseline)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
