#!/usr/bin/env python3
"""Refuse @Parcelize files this harness cannot prove, because the Parcelize plugin never runs here.

Why: the harness stubs kotlinx.parcelize.Parcelize as a bare annotation, so the plugin that
the app build runs never runs. A @Parcelize class that gains a property type the plugin
cannot parcel compiles green here and fails at compileDebugKotlin. It has already happened
once: ColumnResult is @Parcelize and a cut added a plain data class field, and 46 tests
stayed green over code the build refuses.

The rule, in order:

  1. A file carrying @Parcelize is REFUSED (exit 3, "needs a real build") unless the caller
     names a base with HARNESS_CUT_BASE=<commit it already holds>.
  2. With a base, a @Parcelize file CHANGED since that commit, or not present at it, is
     REFUSED. There is no flag to skip this.
  3. With a base, a @Parcelize file unchanged since it is compiled, and every run that does
     so prints the UNPROVEN line with the count. The line is the qualification a lane must
     carry into its own report when it claims green over those files.
  4. The older heuristic below (a @Parcelize class with a primary-constructor property whose
     type is a plain class in the compiled set) still runs. It can only add a refusal.

The heuristic is NOT the decision. It was the whole check before, and it passes what the
plugin rejects: `@Parcelize data class R(val items: List<Plain>)` passes, and only the first
property of a single-line constructor is read. A test that passes over nothing is the defect.
Paths are taken relative to <repo>; a file that cannot be read is refused, not skipped.

  HARNESS_CUT_BASE=<commit> ./parcelize_check.py <repo> <file...>
"""

from __future__ import annotations

import os
import re
import subprocess
import sys

PARCELIZE = re.compile(r"@Parcelize\b")
PARCELIZE_LINE = re.compile(r"^[ \t]*@(?:kotlinx\.parcelize\.)?Parcelize\b", re.M)
CLASS = re.compile(r"^[ \t]*(?:@\w+(?:\([^)]*\))?[ \t]*)*(?:(?:public|internal|private|abstract|open|sealed|data|inner|value)[ \t]+)*class[ \t]+(\w+)[ \t]*(\(([^)]*)\))?", re.M)
DECL = re.compile(r"^[ \t]*(?:@\w+(?:\([^)]*\))?[ \t]*)*(?:(?:public|internal|private|abstract|open|sealed|data|inner|value)[ \t]+)*(class|interface|object)[ \t]+(\w+)([^\n]*)", re.M)
ENUM = re.compile(r"^[ \t]*(?:@\w+[ \t]*)*(?:(?:public|internal|private)[ \t]+)*enum[ \t]+class[ \t]+(\w+)", re.M)
PROP = re.compile(r"^[ \t]*(?:override[ \t]+)?(?:val|var)[ \t]+(\w+)[ \t]*:[ \t]*([\w.]+)", re.M)


def git(repo: str, *args: str) -> subprocess.CompletedProcess:
    return subprocess.run(["git", "-C", repo, *args], capture_output=True, text=True)


def parcelize_gate(repo: str, paths: list[str], rels: dict[str, str], base: str) -> int:
    carrying = []
    for p in paths:
        try:
            txt = open(p, encoding="utf-8", errors="ignore").read()
        except OSError:
            continue
        if PARCELIZE_LINE.search(txt):
            carrying.append(p)
    if not carrying:
        return 0
    if not base:
        for p in carrying:
            print("REFUSED: %s carries @Parcelize. This harness stubs the annotation, so the plugin"
                  " never runs and a green result would not mean the app compiles. It needs a real"
                  " build (Gradle). To compile an unchanged one as a dependency, set"
                  " HARNESS_CUT_BASE=<commit you hold>." % rels[p], file=sys.stderr)
        return 3
    if git(repo, "cat-file", "-e", base + "^{commit}").returncode != 0:
        print("REFUSED: HARNESS_CUT_BASE=%s is not a commit this checkout holds (the harness never"
              " fetches), so no @Parcelize file can be shown unchanged." % base, file=sys.stderr)
        return 3
    changed, unchanged = [], []
    for p in carrying:
        rel = rels[p]
        at_base = git(repo, "cat-file", "-e", "%s:%s" % (base, rel)).returncode == 0
        same = at_base and git(repo, "diff", "--quiet", base, "--", rel).returncode == 0
        (unchanged if same else changed).append(rel)
    if changed:
        for rel in changed:
            print("REFUSED: %s carries @Parcelize and is changed since %s (or not present there)."
                  " The plugin does not run here, so this cut needs a real build (Gradle)."
                  % (rel, base[:9]), file=sys.stderr)
        return 3
    print("UNPROVEN: %d @Parcelize file(s) compiled without the Parcelize plugin; unchanged since %s,"
          " which the real build already accepted. A green result is not evidence about them."
          % (len(unchanged), base[:9]))
    for rel in unchanged:
        print("  " + rel)
    return 0


def main() -> int:
    repo, paths = sys.argv[1], sys.argv[2:]
    base = os.environ.get("HARNESS_CUT_BASE", "").strip()
    rels: dict[str, str] = {}
    abspaths: list[str] = []
    for p in paths:
        ap = p if os.path.isabs(p) else os.path.join(repo, p)
        if "/_stubs/" in ap:
            continue
        rels[ap] = os.path.relpath(ap, repo)
        abspaths.append(ap)
    paths = abspaths
    unreadable = [rels[p] for p in paths if not os.path.isfile(p)]
    if unreadable:
        for r in unreadable:
            print("REFUSED: %s cannot be read, so it cannot be checked for @Parcelize." % r, file=sys.stderr)
        return 3
    gate = parcelize_gate(repo, paths, rels, base)
    if gate != 0:
        return gate
    decls: dict[str, str] = {}
    parcelized: set[str] = set()
    enums: set[str] = set()
    parcelable_like: set[str] = set()
    texts: dict[str, str] = {}
    for p in paths:
        try:
            txt = open(p, encoding="utf-8", errors="ignore").read()
        except OSError:
            continue
        texts[p] = txt
        for kind, name, tail in DECL.findall(txt):
            decls.setdefault(name, kind)
            # A class that is itself Parcelable, Serializable or sealed is fine: the plugin
            # parcels it, or the hierarchy does, and this harness cannot tell otherwise.
            if "Parcelable" in tail or "Serializable" in tail or "sealed" in txt[max(0, txt.rfind(name, 0, txt.find(name)) - 120):txt.find(name)]:
                parcelable_like.add(name)
        for name in ENUM.findall(txt):
            enums.add(name); decls[name] = "enum"
        for m in CLASS.finditer(txt):
            if PARCELIZE.search(txt[max(0, m.start() - 200):m.start()]):
                parcelized.add(m.group(1))
    problems = []
    for p, txt in texts.items():
        for m in CLASS.finditer(txt):
            name = m.group(1)
            if name not in parcelized:
                continue
            body = m.group(3) or ""
            for prop, ptype in PROP.findall(body):
                base = ptype.split(".")[-1]
                if base in enums or base in parcelable_like or base not in decls:
                    continue
                if decls[base] != "class":
                    continue
                if base in parcelized:
                    continue
                rel = p[len(repo) + 1:] if p.startswith(repo + "/") else p
                problems.append("%s: @Parcelize class %s has property %s: %s, and %s is a plain class"
                                % (rel, name, prop, ptype, base))
    if problems:
        print("REFUSED: this slice would not compile in the app build.", file=sys.stderr)
        print("  The Parcelize plugin does not run in this harness, so it cannot check these.", file=sys.stderr)
        for x in problems:
            print("  " + x, file=sys.stderr)
        print("  Build the file with Gradle before claiming the cut compiles.", file=sys.stderr)
        return 3
    print("parcelize check: %d file(s), %d @Parcelize class(es), 0 refused"
          % (len(texts), len(parcelized)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
