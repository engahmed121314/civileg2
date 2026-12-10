#!/usr/bin/env python3
"""Every note rule in LocalizedEngineNotes.kt must match a string an engine actually writes.

A rule that matches nothing is silent: the note it targets shows English inside an Arabic screen, and
no test notices. That is the same class of defect as a test that passes over an empty collection, so it
is a guard rather than a comment.

What this proves, and what it does not:

  proves  - each rule's pattern matches at least one string literal in the engine sources under
            app/src/main/java and core/calculations/src/main/kotlin, after Kotlin interpolation is
            replaced by a probe ("1"). An interpolation whose body carries quoted alternatives - the
            shape ${if (x) "within" else "outside"} - is expanded into one candidate per alternative,
            because the note that reaches the page is one of them.

  does not prove - that the note is reachable at runtime, or that a literal with a variable
            interpolation would produce the digits the pattern wants. A rule that passes here still
            needs a test at the call site if the note is load-bearing.

A rule that matches nothing is allowed only when it is listed in the baseline, with the reason it is
known dead. A baselined rule that starts matching again fails too, so the baseline cannot rot.
"""
import json
import os
import re
import sys

RULES_FILE = "app/src/main/java/com/civileg/app/ui/compose/components/LocalizedEngineNotes.kt"
ROOTS = ("app/src/main/java", "core/calculations/src/main/kotlin")
BASELINE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "note_rule_coverage_baseline.json")

RULE_RE = re.compile(
    r'NoteRule\(Regex\("""(.*?)"""(?:,\s*RegexOption\.(\w+))?\)\s*,\s*R\.string\.(\w+)\)', re.S)


def read_rules(path):
    text = open(path, encoding="utf-8").read()
    rules = []
    for m in RULE_RE.finditer(text):
        pattern, option, res = m.group(1), m.group(2), m.group(3)
        flags = re.S if option == "DOT_MATCHES_ALL" else 0
        rules.append((res, pattern, flags))
    return rules


def raw_literals(text):
    """Every Kotlin string literal, with ${...} kept verbatim (it may contain quotes and braces)."""
    out, i, n = [], 0, len(text)
    while i < n:
        if text.startswith('"""', i):
            j = text.find('"""', i + 3)
            if j < 0:
                break
            out.append(text[i + 3:j])
            i = j + 3
            continue
        if text[i] == '"':
            j, buf = i + 1, []
            while j < n:
                if text[j] == "\\":
                    buf.append(text[j:j + 2])
                    j += 2
                    continue
                if text.startswith("${", j):
                    depth, k = 0, j + 1
                    while k < n:
                        if text[k] == "{":
                            depth += 1
                        elif text[k] == "}":
                            depth -= 1
                            if depth == 0:
                                break
                        k += 1
                    buf.append(text[j:k + 1])
                    j = k + 1
                    continue
                if text[j] == '"':
                    break
                buf.append(text[j])
                j += 1
            out.append("".join(buf))
            i = j + 1
            continue
        i += 1
    return out


def interpolations(lit):
    """Split a literal into plain segments and interpolation bodies."""
    parts, i, n, cur = [], 0, len(lit), []
    while i < n:
        if lit.startswith("${", i):
            depth, k = 0, i + 1
            while k < n:
                if lit[k] == "{":
                    depth += 1
                elif lit[k] == "}":
                    depth -= 1
                    if depth == 0:
                        break
                k += 1
            parts.append(("".join(cur), None))
            cur = []
            parts.append(("", lit[i + 2:k]))
            i = k + 1
            continue
        if lit[i] == "$" and i + 1 < n and (lit[i + 1].isalpha() or lit[i + 1] == "_"):
            j = i + 1
            while j < n and (lit[j].isalnum() or lit[j] == "_"):
                j += 1
            parts.append(("".join(cur), None))
            cur = []
            parts.append(("", lit[i + 1:j]))
            i = j
            continue
        cur.append(lit[i])
        i += 1
    parts.append(("".join(cur), None))
    return parts


def unescape(s):
    return s.replace('\\"', '"').replace("\\n", "\n").replace("\\'", "'").replace("\\$", "$")


def candidates(lit):
    """1..N concrete strings this literal can produce, interpolations replaced by a probe or by each
    quoted alternative inside them."""
    variants = [""]
    for plain, interp in interpolations(lit):
        plain = unescape(plain)
        if interp is None:
            variants = [v + plain for v in variants]
            continue
        alts = [unescape(a) for a in re.findall(r'"((?:[^"\\]|\\.)*)"', interp)][:4]
        # Only a branch chooses between quoted alternatives - ${if (x) "within" else "outside"}. A format
        # string such as ${"%.1f".format(v)} is not one of the values, so it gets the probe instead.
        branched = len(alts) >= 2 and re.search(r"\bif\b", interp) is not None
        fills = alts if branched else ["1"]
        variants = [v + plain + f for v in variants for f in fills]
        if len(variants) > 16:
            variants = variants[:16]
    return [v for v in variants if v.strip()]


def main():
    if not os.path.isfile(RULES_FILE):
        print("note-rule guard: %s not found (run from the repo root)" % RULES_FILE)
        return 2
    rules = read_rules(RULES_FILE)
    cands = []
    for root in ROOTS:
        for dp, _, fs in os.walk(root):
            for f in fs:
                if not f.endswith(".kt"):
                    continue
                text = open(os.path.join(dp, f), encoding="utf-8", errors="ignore").read()
                for lit in raw_literals(text):
                    cands.extend(candidates(lit))

    baseline = {}
    if os.path.isfile(BASELINE):
        baseline = json.load(open(BASELINE, encoding="utf-8")).get("known_dead", {})

    live, dead, bad = [], [], []
    for res, pattern, flags in rules:
        try:
            rx = re.compile(pattern, flags)
        except re.error as e:
            bad.append((res, str(e)))
            continue
        (live if any(rx.search(c) for c in cands) else dead).append(res)

    new_dead = [r for r in dead if r not in baseline]
    stale = [r for r in live if r in baseline]

    print("note-rule guard: %d rules, %d match an engine string, %d known dead, %d candidates"
          % (len(rules), len(live), len(dead), len(cands)))
    for r in new_dead:
        print("  DEAD  %s matches nothing an engine writes" % r)
    for r in stale:
        print("  STALE %s is baselined dead but now matches: remove it from the baseline" % r)
    for r, e in bad:
        print("  BAD   %s has an invalid pattern: %s" % (r, e))
    if new_dead or stale or bad:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
