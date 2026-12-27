#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Refuse a slice whose @Parcelize class the real plugin would reject.

Why this exists: this harness stubs kotlinx.parcelize.Parcelize as a bare annotation, so the
Parcelize plugin never runs. A @Parcelize class that gains a property of a type the plugin
cannot parcel compiles green here and fails at compileDebugKotlin in the app build. It has
already happened once: ColumnResult is @Parcelize and a cut added a plain data class field,
and 46 tests stayed green over code the build refuses.

A @Parcelize file is not by itself a reason to refuse - the beam slice compiles six of them as
dependencies and they are fine. What is refused is the case the plugin rejects: a @Parcelize
class with a primary-constructor property whose type is a class declared in the compiled set
and which is not itself @Parcelize, not an enum, not a data object and not an interface.

  ./parcelize_check.py <repo> <file...>     exit 3 and name the class, the property and the file
"""

from __future__ import annotations

import re
import sys

PARCELIZE = re.compile(r"@Parcelize\b")
CLASS = re.compile(r"^[ \t]*(?:@\w+(?:\([^)]*\))?[ \t]*)*(?:(?:public|internal|private|abstract|open|sealed|data|inner|value)[ \t]+)*class[ \t]+(\w+)[ \t]*(\(([^)]*)\))?", re.M)
DECL = re.compile(r"^[ \t]*(?:@\w+(?:\([^)]*\))?[ \t]*)*(?:(?:public|internal|private|abstract|open|sealed|data|inner|value)[ \t]+)*(class|interface|object)[ \t]+(\w+)([^\n]*)", re.M)
ENUM = re.compile(r"^[ \t]*(?:@\w+[ \t]*)*(?:(?:public|internal|private)[ \t]+)*enum[ \t]+class[ \t]+(\w+)", re.M)
PROP = re.compile(r"^[ \t]*(?:override[ \t]+)?(?:val|var)[ \t]+(\w+)[ \t]*:[ \t]*([\w.]+)", re.M)


def main() -> int:
    repo, paths = sys.argv[1], sys.argv[2:]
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
