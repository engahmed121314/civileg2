#!/usr/bin/env python3
"""Fail when a named argument is passed to a function that has no such parameter.

Why this exists: a parameter added to one overload of a function and passed at a call site
that resolves to a different overload does not compile, and no compile of a subset of files
can see it. That is how "No parameter with name 'calculationNotes' found" reached CI while the
slice it came from compiled green. This checks the call sites themselves, without a compiler.

Limits, stated so nobody reads a green here as a green build:
  - it checks argument NAMES against parameter names, not types, not overload resolution, not
    anything else a compiler does;
  - it only covers the functions listed in TARGETS.

CI's compileFreeDebugKotlin stays the build of record.
"""
import os
import re
import sys

REPORTER = "app/src/main/java/com/civileg/app/utils/exporters/ProfessionalEnglishPdfReporter.kt"
EXPORT_MANAGER = "app/src/main/java/com/civileg/app/utils/ExportManager.kt"

# (function name, file that declares it)
TARGETS = [
    ("generateReport", REPORTER),
    ("generateReportLegacy", REPORTER),
    ("addCalculationMethodology", REPORTER),
    ("exportReportAndDxf", EXPORT_MANAGER),
]


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def _block(text, open_index):
    """Text between the parenthesis at open_index and its match."""
    depth = 0
    for i in range(open_index, len(text)):
        if text[i] == "(":
            depth += 1
        elif text[i] == ")":
            depth -= 1
            if depth == 0:
                return text[open_index + 1:i]
    return ""


def _top_level_parts(body):
    parts, depth, cur = [], 0, ""
    for ch in body:
        if ch in "([{":
            depth += 1
        elif ch in ")]}":
            depth -= 1
        if ch == "," and depth == 0:
            parts.append(cur)
            cur = ""
        else:
            cur += ch
    parts.append(cur)
    return parts


def parameter_names(path, function):
    text = strip_comments(open(path, encoding="utf-8").read())
    at = text.find("fun " + function + "(")
    if at < 0:
        return None
    body = _block(text, text.index("(", at))
    names = []
    for part in _top_level_parts(body):
        m = re.match(r"\s*(?:@\w+\s+)?(?:val |var )?(\w+)\s*:", part)
        if m:
            names.append(m.group(1))
    return names


def call_sites(text, function):
    pattern = r"(?<![\w.])(?:[\w.]+\s*\.\s*)?" + function + r"\s*\("
    for m in re.finditer(pattern, text):
        yield m.start(), _block(text, m.end() - 1)


def check(root):
    """Return a list of findings: (file, line, function, argument)."""
    findings = []
    signatures = {}
    for function, declared_in in TARGETS:
        names = parameter_names(os.path.join(root, declared_in), function)
        if names is None:
            print("skip: %s not found in %s" % (function, declared_in))
            continue
        signatures[function] = names
    for dirpath, _, files in os.walk(os.path.join(root, "app/src/main/java")):
        for name in sorted(files):
            if not name.endswith(".kt"):
                continue
            path = os.path.join(dirpath, name)
            text = strip_comments(open(path, encoding="utf-8").read())
            for function, params in signatures.items():
                for offset, body in call_sites(text, function):
                    for part in _top_level_parts(body):
                        m = re.match(r"\s*(\w+)\s*=", part)
                        if m and m.group(1) not in params:
                            findings.append((os.path.relpath(path, root),
                                             text[:offset].count("\n") + 1,
                                             function, m.group(1)))
    return findings


def main(argv):
    root = "."
    if len(argv) > 1:
        if argv[1] in ("-h", "--help"):
            print(__doc__)
            return 0
        root = argv[1]
    findings = check(root)
    for path, line, function, arg in findings:
        print("%s:%d: %s(... %s = ...) is not a parameter of %s" % (path, line, function, arg, function))
    if findings:
        print("named-argument check: %d finding(s)" % len(findings))
        return 1
    print("named-argument check: 0 findings")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
