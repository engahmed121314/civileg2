#!/usr/bin/env python3
"""Report a named argument a call passes to a function that does not declare it.

The defect this exists for: a call site gained `landingSpanDirection = ...` while the receiver's parameter list
never gained the parameter. The patch applied, the tree matched, the citation guard was clean, and the Kotlin did
not compile - and none of those checks can see it.

What it does: collects every `fun name(...)` declared in the tree and the names of its parameters, then walks every
call `name(...)` that passes named arguments and reports one the declaration does not have. Overloads and overrides
are unioned by name, so a call is only reported when NO declaration of that name has the parameter - the check is
permissive on purpose, because a false positive here blocks someone's PR.

What it cannot see: types, arity, positional arguments, and any function declared outside the tree. A positional
call shifted by a new parameter compiles past this check and fails at the compiler, which is why the two are not
substitutes.

What it deliberately does not report: a named argument whose name no declaration in the tree uses as a parameter.
That argument belongs to a library declaration this check cannot see - `it.name.contains("Thickness", ignoreCase =
true)` is CharSequence.contains beside this repository's own `fun contains(o: Box, tol: Double)` - and Kotlin
reports an unknown named argument itself. What stays reported is the silent case: a name the repository does
declare, carried to a receiver whose declaration does not have it.

Usage: python3 tools/guards/named_argument_parity.py [paths...]
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
DEFAULT_PATHS = ["app/src/main/java", "app/src/test/java", "core"]


def strip_noise(text):
    """Comments and string literals out, with newlines kept so line numbers survive."""
    out = []
    i = 0
    n = len(text)
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            j = text.find("\n", i)
            j = n if j < 0 else j
            out.append(" " * (j - i))
            i = j
        elif c == "/" and i + 1 < n and text[i + 1] == "*":
            j = text.find("*/", i + 2)
            j = n if j < 0 else j + 2
            out.append("".join("\n" if ch == "\n" else " " for ch in text[i:j]))
            i = j
        elif c == '"' and text[i:i + 3] == '"""':
            j = text.find('"""', i + 3)
            j = n if j < 0 else j + 3
            out.append("".join("\n" if ch == "\n" else " " for ch in text[i:j]))
            i = j
        elif c == '"':
            j = i + 1
            while j < n and text[j] != '"':
                j += 2 if text[j] == "\\" else 1
            out.append(" " * (min(j + 1, n) - i))
            i = min(j + 1, n)
        elif c == "'":
            j = i + 1
            while j < n and text[j] != "'":
                j += 2 if text[j] == "\\" else 1
            out.append(" " * (min(j + 1, n) - i))
            i = min(j + 1, n)
        else:
            out.append(c)
            i += 1
    return "".join(out)


def balanced(text, open_idx):
    """Text inside the parenthesis that opens at open_idx, and the index after its match."""
    depth = 0
    i = open_idx
    while i < len(text):
        if text[i] == "(":
            depth += 1
        elif text[i] == ")":
            depth -= 1
            if depth == 0:
                return text[open_idx + 1:i], i + 1
        i += 1
    return "", len(text)


def split_top(text):
    # Brackets, not angle brackets: "() -> Unit" and "Map<String, Int>" both appear in parameter lists, and counting
    # < > would leave the depth negative and swallow every following comma.
    parts, depth, cur = [], 0, ""
    for c in text:
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth = max(0, depth - 1)
        if c == "," and depth == 0:
            parts.append(cur)
            cur = ""
        else:
            cur += c
    parts.append(cur)
    return [p.strip() for p in parts if p.strip()]


DECL = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(")
PACKAGE = re.compile(r"^\s*package\s+([\w.]+)", re.M)
CLASS = re.compile(r"^\s*(?:open\s+|abstract\s+|sealed\s+|data\s+|internal\s+|private\s+)*class\s+(\w+)", re.M)
IMPORT = re.compile(r"^\s*import\s+([\w.]+)", re.M)
NAMED = re.compile(r"^(\w+)\s*=(?!=)")
# A qualified call is the one that matters: viewModel.calculateStairPro(...) is exactly the shape the defect took.
CALL = re.compile(r"(?<![\w.])(?:\w+\s*\.\s*)*(\w+)\s*\(")


def declared_params(text):
    out = {}
    for m in DECL.finditer(text):
        body, _ = balanced(text, m.end() - 1)
        names = set()
        for part in split_top(body):
            name = re.match(r"\s*(?:@\w+\s+)*(?:val\s+|var\s+)?(\w+)\s*:", part)
            if name:
                names.add(name.group(1))
        out.setdefault(m.group(1), set()).update(names)
    return out


def ownership(text):
    """The package, the classes it declares, and what it imports: how a call is tied to a declaration.

    A name alone is not enough. `item`, `drawText` and `AppButton` exist in Compose and in this repo, so a call to
    one of them is only this repo's if the file declares it, imports the class that declares it, or sits in the same
    package as it. Without that, the check reports 173 library calls on master and nobody can use it.
    """
    pkg = PACKAGE.search(text)
    return (pkg.group(1) if pkg else "",
            set(CLASS.findall(text)),
            set(IMPORT.findall(text)))


def check(paths):
    files = []
    for p in paths:
        base = ROOT / p
        if base.is_file():
            files.append(base)
        elif base.is_dir():
            files.extend(sorted(base.rglob("*.kt")))
    sources = {}
    declared = {}
    owners = {}
    for f in files:
        raw = f.read_text(encoding="utf-8", errors="replace")
        text = strip_noise(raw)
        sources[f] = text
        pkg, classes, imports = ownership(text)
        owners[f] = (pkg, classes, imports)
        for name, params in declared_params(text).items():
            declared.setdefault(name, set()).update(params)
    # package -> classes that declare a function, and fully qualified class -> the function names it declares
    class_names = set()
    for f, text in sources.items():
        class_names.update(CLASS.findall(text))
    foreign = set()
    for f, (_pkg, _classes, imports) in owners.items():
        for imp in imports:
            simple = imp.rsplit(".", 1)[-1]
            if imp.startswith(("androidx.", "android.", "kotlin.", "java.", "com.google.")):
                foreign.add(simple)
    declared_by_class = {}
    declared_by_package = {}
    for f, text in sources.items():
        pkg, classes, _imports = owners[f]
        for name in declared_params(text):
            for c in classes or {""}:
                declared_by_class.setdefault(pkg + "." + c if c else pkg, set()).add(name)
            declared_by_package.setdefault(pkg, set()).add(name)

    # Every parameter name the tree declares, anywhere. A named argument outside this set cannot be a parameter
    # this repository forgot to add to a declaration: it is the library's (CharSequence.contains(ignoreCase = ...)
    # on a String property), and the Kotlin compiler reports an unknown named argument itself. Without this the
    # check reports two library calls on master - both `it.name.contains(..., ignoreCase = true)` against this
    # repo's own `fun contains(o: Box, tol: Double)` in the same package - and a guard that blocks on those is a
    # guard people turn off. What stays reported is the silent case: a name the repo does declare, carried to a
    # receiver whose declaration does not have it.
    vocabulary = set()
    for params in declared.values():
        vocabulary |= params

    findings = []
    for f, text in sources.items():
        for m in CALL.finditer(text):
            name = m.group(1)
            if name not in declared:
                continue
            # A name that is also a class in this repo is a constructor call as often as a function call, and this
            # check cannot tell which without types: SafetyCheckRow is a data class in ProfessionalComponents and a
            # composable in SharedComponents, and the data-class call was reported as a missing parameter.
            if name in class_names:
                continue
            # And a name this file imports from a framework package is the framework's, not ours: drawText is
            # androidx.compose.ui.text.drawText in the screens that call it.
            pkg0, _c0, imports0 = owners[f]
            if name in foreign and not any(i.endswith("." + name) and not i.startswith(("androidx.", "android.", "kotlin.", "java.", "com.google.")) for i in imports0):
                continue
            body, _ = balanced(text, m.end() - 1)
            if not body.strip():
                continue
            for part in split_top(body):
                named = NAMED.match(part)
                if not named:
                    continue
                arg = named.group(1)
                if arg in declared[name]:
                    continue
                if arg not in vocabulary:
                    continue
                pkg, classes, imports = owners[f]
                ours = (name in declared_params(text)
                        or name in declared_by_package.get(pkg, set())
                        or any(imp in declared_by_class and name in declared_by_class[imp] for imp in imports))
                if not ours:
                    continue
                line = text[:m.start()].count("\n") + 1
                try:
                    rel = str(f.relative_to(ROOT))
                except ValueError:
                    # A path argument outside the repository (the case test's temp trees): print it as given
                    # rather than crashing on relative_to.
                    rel = str(f)
                findings.append((rel, line, name, arg))
    return findings


def scan_problems(paths):
    """Why this run measured nothing, or an empty list when it measured the tree.

    A guard whose paths are gone reports the same words as a clean tree - "0 named argument(s)" - and exits 0.
    Nothing downstream can tell that from a pass, which is the one failure a guard cannot survive.
    """
    problems = []
    for path in paths:
        if not Path(path).is_dir():
            problems.append(f"PATH {path}: no such directory - the scan would cover nothing there")
    if not problems:
        files = sum(1 for path in paths for _ in Path(path).rglob("*.kt"))
        if files == 0:
            problems.append("SCAN 0 Kotlin files under " + ", ".join(paths)
                            + " - a guard that read nothing is not a guard that found nothing")
    return problems


def main(argv):
    paths = argv or DEFAULT_PATHS
    broken = scan_problems(paths)
    if broken:
        print("FAILED: the scan covers nothing, so a clean result would mean nothing")
        for b in broken:
            print("  " + b)
        return 1
    findings = check(paths)
    for f, line, name, arg in findings:
        print("%s:%d: %s(...) is passed %s =, which no declaration of %s has" % (f, line, name, arg, name))
    print("%d named argument(s) with no parameter behind them" % len(findings))
    return 1 if findings else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
