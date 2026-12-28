#!/usr/bin/env python3
"""Guard: no line in a Kotlin source may begin with an operator at statement level.

Kotlin ends an expression at a newline, so a line whose first non-space character is
+ - * / % starts a NEW statement rather than continuing the line above it:

    ) + (if (a) mapOf(...) else emptyMap())
        + (if (b) mapOf(...) else emptyMap())      <- this line, in the report's input block,
                                                     stopped the page-artifacts build at 13:29

Inside parentheses and brackets the newline does not end the expression, so the same
shape there is fine and this guard skips it - that is most of the lines it sees.

What it catches, and what it does not:
  * / %  at statement level can never be unary: always a failure.
  + -    at statement level parse as unary on the operand that follows. They are a failure
         unless they are the last expression of a block (the next code line closes it with
         "}"), which is the ordinary shape of an if/else branch value.
  NOT caught: whether a unary minus on an identifier is intended. `-pressBottom + ...` and
  `-0.7 + 0.9 * fraction` both compile and both sit at the end of a block, and only a person
  can say whether the value is used. A green run of this guard means no line has the shape
  that broke the build. It is not proof that no such expression was written.
"""
import sys
from pathlib import Path

ROOTS = ["app/src/main", "app/src/test", "app/src/androidTest", "core"]
EXTS = {".kt"}
OPS = set("+-*/%")
SKIP_DIRS = {"build", ".gradle", ".git"}


def code_lines(path):
    """Yield (lineno, text, first_code_char, depth_at_line_start).

    Block comments (which nest in Kotlin), line comments, "..." and \"\"\"...\"\"\" and
    char literals are tracked so a line inside one is never read as code: a raw string
    containing a line that begins with an operator is the false positive this exists for.
    """
    lines = path.read_text(encoding="utf-8", errors="replace").split("\n")
    depth = 0
    in_block = 0
    in_raw = False
    for i, line in enumerate(lines, 1):
        start_depth = depth
        first = None
        j = 0
        while j < len(line):
            if in_raw:
                k = line.find('"""', j)
                if k == -1:
                    j = len(line)
                    break
                in_raw = False
                j = k + 3
                continue
            if in_block:
                if line[j:j + 2] == "/*":
                    in_block += 1
                    j += 2
                    continue
                if line[j:j + 2] == "*/":
                    in_block -= 1
                    j += 2
                    continue
                j += 1
                continue
            two = line[j:j + 2]
            if two == "/*":
                in_block += 1
                j += 2
                continue
            if two == "//":
                break
            if line[j:j + 3] == '"""':
                in_raw = True
                if first is None:
                    first = '"'
                j += 3
                continue
            c = line[j]
            if c == '"':
                if first is None:
                    first = '"'
                j += 1
                while j < len(line):
                    if line[j] == "\\":
                        j += 2
                        continue
                    if line[j] == '"':
                        j += 1
                        break
                    j += 1
                continue
            if c == "'":
                if first is None:
                    first = "'"
                j += 1
                while j < len(line):
                    if line[j] == "\\":
                        j += 2
                        continue
                    if line[j] == "'":
                        j += 1
                        break
                    j += 1
                continue
            if c in "([":
                depth += 1
            elif c in ")]":
                depth -= 1
            if not c.isspace() and first is None:
                first = c
            j += 1
        yield i, line, first, start_depth


def next_code_is_block_close(rows, idx):
    for k in range(idx + 1, len(rows)):
        if rows[k][2] is not None:
            return rows[k][1].lstrip().startswith("}")
    return True


def scan(root):
    bad = []
    allowed = 0
    read = 0
    for path in sorted(Path(root).rglob("*.kt")):
        if any(part in SKIP_DIRS for part in path.parts) or path.suffix not in EXTS:
            continue
        read += 1
        rows = list(code_lines(path))
        for idx, (ln, line, first, depth) in enumerate(rows):
            if first not in OPS:
                continue
            body = line.lstrip()
            if body.startswith("->"):
                continue
            if depth > 0:
                # Inside parentheses or brackets a newline does not end the expression.
                allowed += 1
                continue
            if first not in "*/%" and next_code_is_block_close(rows, idx):
                # The last expression of a block: a branch value, not a continuation.
                allowed += 1
                continue
            bad.append((str(path), ln, body.strip()[:120]))
    return bad, allowed, read


def main():
    roots = sys.argv[1:] or ROOTS
    bad = []
    allowed = 0
    read = 0
    # A root that is not there is named and fails. It used to be skipped, which is how a renamed
    # folder turns this check off and leaves the green behind.
    missing = [r for r in roots if not Path(r).exists()]
    if missing:
        for gone in missing:
            print("ROOT %s: no such directory - the scan would cover nothing there" % gone)
        return 1
    for root in roots:
        b, a, n = scan(root)
        bad.extend(b)
        allowed += a
        read += n
    # ...and a root that is there but holds nothing this guard reads is the same silence one step
    # further in: the run would report "no leading-operator continuations" having opened no file.
    if read == 0:
        print("SCAN 0 Kotlin file(s) under %s - a guard that read nothing is not a guard that found nothing"
              % ", ".join(roots))
        return 1
    if bad:
        print("FAIL: %d line(s) begin with an operator at statement level." % len(bad))
        print("Kotlin ends the expression at the newline, so these do not continue the line above:")
        for path, ln, text in bad:
            print("  %s:%d  %s" % (path, ln, text))
        print("Fix: move the operator to the end of the previous line, or wrap the chain in parentheses.")
        return 1
    print("OK: no leading-operator continuations (%d line(s) begin with an operator inside "
          "parentheses or as a block value, which is fine; %d file(s) read)." % (allowed, read))
    return 0


if __name__ == "__main__":
    sys.exit(main())
