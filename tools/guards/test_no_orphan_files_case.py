#!/usr/bin/env python3
"""no_orphan_files must resolve names, not count them.

The guard exists because a name-based count called 117 top-level types dead and
called two dead engines live. So the cases that matter are the ones where a
name is present in the tree but the reference is not real (a comment, a string,
a same-named type in another package) and the ones where a reference is real
but easy to miss (a wildcard import, a nested import, an alias, a private
declaration, a class the framework instantiates).

Run: python3 tools/guards/test_no_orphan_files_case.py
"""
import importlib.util
import sys
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("no_orphan_files.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)


def build(sources):
    files = {}
    for rel, (pkg, code) in sources.items():
        stripped = g.strip_code(code)
        files[rel] = {
            "package": pkg,
            "imports": [(m.group(1), m.group(2)) for m in g.IMPORT_RE.finditer(stripped)],
            "code": stripped,
            "decls": g.declarations(stripped),
        }
    return files


def orphans(sources, xml=frozenset()):
    """File paths the guard reports as orphans for this synthetic tree."""
    files = build(sources)
    index = g.build_index(files)
    found = set()
    for rel, f in files.items():
        dead, considered, live = {}, 0, False
        for name, (kind, ann, header, private) in f["decls"].items():
            if private or kind in ("val", "var"):
                continue
            considered += 1
            if g.is_framework(name, kind, ann, header, xml):
                live = True
                continue
            if not g.referenced(rel, name, files, index):
                dead[name] = kind
        if dead and len(dead) == considered and not live:
            found.add(rel)
    return found


DEAD = ("com.core", "package com.core\n\nclass Dead { fun x() = 1 }\n")

MUST_CATCH = {
    "nothing references it at all": {
        "dead.kt": DEAD,
        "user.kt": ("com.app", "package com.app\n\nclass User { fun y() = 2 }\n"),
    },
    "named only in a comment": {
        "dead.kt": DEAD,
        "user.kt": ("com.app", "package com.app\n\n// Dead was replaced by Live in March\nclass User { fun y() = 2 }\n"),
    },
    "named only inside a string": {
        "dead.kt": DEAD,
        "user.kt": ("com.app", 'package com.app\n\nval note = "Dead"\nclass User { fun y() = 2 }\n'),
    },
    "named only inside a raw string": {
        "dead.kt": DEAD,
        "user.kt": ("com.app", 'package com.app\n\nval note = """\nDead\n"""\nclass User { fun y() = 2 }\n'),
    },
    "a same-named live type in another package keeps it alive by name only": {
        "dead.kt": DEAD,
        "live.kt": ("com.base", "package com.base\n\nclass Dead { fun x() = 9 }\n"),
        "user.kt": (
            "com.app",
            "package com.app\n\nimport com.base.Dead\n\nclass User { val d = Dead() }\n",
        ),
    },
    "a wildcard import of another package does not cover it": {
        "dead.kt": DEAD,
        "live.kt": ("com.base", "package com.base\n\nclass Dead { fun x() = 9 }\n"),
        "user.kt": (
            "com.app",
            "package com.app\n\nimport com.base.*\n\nclass User { val d = Dead() }\n",
        ),
    },
    "an import of a same-named type in a third package does not cover it": {
        "dead.kt": DEAD,
        "live.kt": ("com.base", "package com.base\n\nclass Dead { fun x() = 9 }\n"),
        "user.kt": (
            "com.app",
            "package com.app\n\nimport com.base.Dead as Live\n\nclass User { val d = Live() }\n",
        ),
    },
}

MUST_NOT = {
    "same package, used without an import": {
        "dead.kt": DEAD,
        "user.kt": ("com.core", "package com.core\n\nclass User { val d = Dead() }\n"),
    },
    "explicit import": {
        "dead.kt": DEAD,
        "user.kt": (
            "com.app",
            "package com.app\n\nimport com.core.Dead\n\nclass User { val d = Dead() }\n",
        ),
    },
    "wildcard import of the declaring package": {
        "dead.kt": DEAD,
        "user.kt": (
            "com.app",
            "package com.app\n\nimport com.core.*\n\nclass User { val d = Dead() }\n",
        ),
    },
    "fully qualified use with no import": {
        "dead.kt": DEAD,
        "user.kt": ("com.app", "package com.app\n\nclass User { val d = com.core.Dead() }\n"),
    },
    "nested import of a type inside the declaring file": {
        "dead.kt": ("com.core", "package com.core\n\nclass Outer {\n    class Inner { fun x() = 1 }\n}\n"),
        "user.kt": (
            "com.app",
            "package com.app\n\nimport com.core.Outer.Inner\n\nclass User { val d = Inner() }\n",
        ),
    },
    "aliased import": {
        "dead.kt": DEAD,
        "user.kt": (
            "com.app",
            "package com.app\n\nimport com.core.Dead as D\n\nclass User { val d = D() }\n",
        ),
    },
    "a quoted key inside a string template does not blank the rest of the file": {
        "dead.kt": DEAD,
        "user.kt": (
            "com.app",
            'package com.app\n\nimport com.core.Dead\n\nclass User {\n'
            '    val label = "${map["k"]}"\n    val d = Dead()\n}\n',
        ),
    },
    "one live declaration keeps the whole file alive": {
        "dead.kt": ("com.core", "package com.core\n\nclass Dead { fun x() = 1 }\n\nclass Live { fun y() = 2 }\n"),
        "user.kt": (
            "com.app",
            "package com.app\n\nimport com.core.Live\n\nclass User { val d = Live() }\n",
        ),
    },
    "a private declaration is not evidence of anything": {
        "dead.kt": ("com.core", "package com.core\n\nprivate class Helper { fun x() = 1 }\n"),
        "user.kt": ("com.app", "package com.app\n\nclass User { fun y() = 2 }\n"),
    },
}

EXCLUDED = {
    "Room entity": ("package com.core\n\n@Entity\nclass Row { fun x() = 1 }\n", "Row"),
    "Hilt module": ("package com.core\n\n@Module\nobject Di { fun x() = 1 }\n", "Di"),
    "framework supertype": ("package com.core\n\nclass Screen : AppCompatActivity() { fun x() = 1 }\n", "Screen"),
    "named in a layout": ("package com.core\n\nclass FancyBar { fun x() = 1 }\n", "FancyBar"),
}

bad = []
for name, sources in MUST_CATCH.items():
    got = orphans(sources)
    ok = "dead.kt" in got
    print(("ok   " if ok else "FAIL ") + "catch   " + name + ("" if ok else f"  -> {sorted(got)}"))
    ok or bad.append(name)
for name, sources in MUST_NOT.items():
    got = orphans(sources)
    ok = "dead.kt" not in got
    print(("ok   " if ok else "FAIL ") + "ignore  " + name + ("" if ok else f"  -> {sorted(got)}"))
    ok or bad.append(name)
for name, (code, cls) in EXCLUDED.items():
    xml = frozenset({cls}) if name == "named in a layout" else frozenset()
    got = orphans({"dead.kt": ("com.core", code)}, xml=xml)
    ok = "dead.kt" not in got
    print(("ok   " if ok else "FAIL ") + "exclude " + name + ("" if ok else f"  -> {sorted(got)}"))
    ok or bad.append(name)

sys.exit(1 if bad else 0)
