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
known dead. A baselined rule that starts matching again is a burn-down: the note it targets now reaches
the page, so it is printed and the guard passes. It used to fail, which sent the lane that repaired the
rule into editing the baseline it was trying to empty. The baseline still cannot rot, because a rule
that goes dead and is not in it still fails.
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


def _skip_char(text, i):
    """[i] points at a single quote. Return the index just past the char literal.

    A char literal may hold a quote - s.contains('"') is ordinary Kotlin - and a scanner that ignores char
    literals reads that quote as the start of a string and runs to the end of the line. Three files on master
    were reported as unparseable for exactly this reason, so it is handled here rather than assumed away.
    """
    n = len(text)
    if i + 1 < n and text[i + 1] == "\\":
        return min(i + 4, n)
    return min(i + 3, n)


def _skip_string(text, i):
    """[i] points at a quote. Return the index just past the string's closing quote.

    A raw string (three quotes) closes on the next three quotes. An ordinary string honours a backslash escape,
    so a \" inside it does not end it. The end of the file is the end of the string when it never closes: a
    broken literal must not make the scanner loop or pretend it read something.
    """
    n = len(text)
    if text.startswith('"""', i):
        j = text.find('"""', i + 3)
        return n if j < 0 else j + 3
    j = i + 1
    while j < n:
        if text[j] == "\\":
            j += 2
            continue
        if text.startswith("${", j):
            # An interpolation belongs to the literal, and it may carry a quoted literal of its own:
            # "He = ${if (braced) "6-33" else "6-34"}". Skipping it whole is what keeps the outer quote
            # pairing right; without it the quote inside the interpolation ends the literal early.
            j = interpolation_end(text, j)
            continue
        if text[j] == '"':
            return j + 1
        j += 1
    return n


def strip_comments(text):
    """Blank out // and /* */ comments, keeping every character position and line break.

    Kotlin allows a block comment to nest, so the block scanner counts depth. A comment is skipped only when it
    starts outside a string: a // inside a literal is text, and a quote inside a comment is not a quote.

    This exists because a comment that carries a quotation - "DID NOT RUN", "about each axis" - used to open a
    phantom literal that ran to the next quote in the file, which put the scanner one literal out of step for
    everything after it. That is how a valid patch to CalculatorEngine made two note rules match nothing.
    """
    out = []
    i, n = 0, len(text)
    while i < n:
        c = text[i]
        if c == '"':
            j = _skip_string(text, i)
            out.append(text[i:j])
            i = j
            continue
        if c == "'" and i + 1 < n and text[i + 1] != "'":
            j = _skip_char(text, i)
            out.append(text[i:j])
            i = j
            continue
        if text.startswith("//", i):
            j = text.find("\n", i)
            if j < 0:
                j = n
            out.append(" " * (j - i))
            i = j
            continue
        if text.startswith("/*", i):
            depth, j = 1, i + 2
            while j < n and depth:
                if text.startswith("/*", j):
                    depth += 1
                    j += 2
                    continue
                if text.startswith("*/", j):
                    depth -= 1
                    j += 2
                    continue
                j += 1
            out.append("".join("\n" if ch == "\n" else " " for ch in text[i:j]))
            i = j
            continue
        out.append(c)
        i += 1
    return "".join(out)


def interpolation_end(text, i):
    """[i] points at '${'. Return the index just past the matching '}'.

    Braces are counted, and a string literal inside the interpolation is skipped whole, so the braces a quoted
    alternative carries - ${if (x) "a{b}" else "c"} - cannot close the interpolation early. This is the pairing
    that broke: an interpolation carrying a quoted literal used to end the outer literal at the quote inside it,
    and every literal after it in the file was mis-read.
    """
    n = len(text)
    k, depth = i + 2, 1
    while k < n:
        c = text[k]
        if c == '"':
            k = _skip_string(text, k)
            continue
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return k + 1
        k += 1
    return n


def raw_literals(text):
    """Every Kotlin string literal, with ${...} kept verbatim (it may contain quotes and braces)."""
    text = strip_comments(text)
    out, i, n = [], 0, len(text)
    while i < n:
        if text.startswith('"""', i):
            j = text.find('"""', i + 3)
            if j < 0:
                break
            out.append(text[i + 3:j])
            i = j + 3
            continue
        if text[i] == "'" and i + 1 < n and text[i + 1] != "'":
            i = _skip_char(text, i)
            continue
        if text[i] == '"':
            j, buf = i + 1, []
            while j < n:
                if text[j] == "\\":
                    buf.append(text[j:j + 2])
                    j += 2
                    continue
                if text.startswith("${", j):
                    k = interpolation_end(text, j)
                    buf.append(text[j:k])
                    j = k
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


def unterminated_literals(text):
    """(line, reason) for every ordinary string literal that runs past the end of its line.

    A Kotlin string written with one pair of quotes cannot contain a newline. When one does, the file does not
    parse - and a scanner that keeps going anyway mis-reads everything after it, which is how a broken file was
    reported as "this rule matches nothing an engine writes" instead of "this file does not compile". Saying which
    it is matters: the first sends someone to the guard, the second to the code.

    Raw strings (three quotes) may span lines and are not judged here.
    """
    text = strip_comments(text)
    out = []
    i, n = 0, len(text)
    while i < n:
        if text.startswith('"""', i):
            j = text.find('"""', i + 3)
            if j < 0:
                out.append((text.count("\n", 0, i) + 1, "a raw string is never closed"))
                break
            i = j + 3
            continue
        if text[i] == "'" and i + 1 < n and text[i + 1] != "'":
            i = _skip_char(text, i)
            continue
        if text[i] == '"':
            line = text.count("\n", 0, i) + 1
            j = i + 1
            closed = False
            while j < n:
                if text[j] == "\n":
                    break
                if text[j] == "\\":
                    j += 2
                    continue
                if text.startswith("${", j):
                    j = interpolation_end(text, j)
                    continue
                if text[j] == '"':
                    closed = True
                    j += 1
                    break
                j += 1
            if not closed:
                # One per file is enough to say the file does not parse, and stopping here keeps the output honest:
                # everything after this point would be a cascade of the same mis-pairing, not a second defect.
                out.append((line, "an ordinary string literal is not closed on its line"))
                return out
            i = j
            continue
        i += 1
    return out


def interpolations(lit):
    """Split a literal into plain segments and interpolation bodies."""
    parts, i, n, cur = [], 0, len(lit), []
    while i < n:
        if lit.startswith("${", i):
            k = interpolation_end(lit, i) - 1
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


# ── Dec 18: a probe is not a value ──────────────────────────────────────────
# candidates() replaces every interpolation with the probe "1". That is right for a number and
# wrong for a word: the column steel note reads "the 4.0% limit of an interior column", the
# position comes from EcpColumnRules.positionLabel, and a rule that names the three positions it
# can return - the better rule, because the ceiling is not the same number on every position -
# matched nothing once that position became a "1". The guard then called a correct rule a rule
# with no engine string behind it, and the parity guard said the same thing more strongly.
#
# An interpolation whose value set is known is expanded here, so both guards see the sentences the
# engine really writes. Everything else keeps the probe, and is reported as unexpanded rather than
# passed off as a sentence the guard is sure about.
EXPANSIONS = [
    (re.compile(r"\bpositionLabel\s*\("), ["an interior column", "an edge column", "a corner column"]),
]


def expand(interp):
    """The values a known interpolation can take, or None when this guard cannot expand it."""
    for matcher, values in EXPANSIONS:
        if matcher.search(interp):
            return values
    return None


def fragments(pattern_source):
    """The plain word runs in a rule's source, longest first.

    Used only to say which interpolation a failing rule was probably up against: a rule that names
    a value shares its static words with the literal it is meant to match.
    """
    runs = re.findall(r"[A-Za-z][A-Za-z0-9 ,.%]{7,}", pattern_source)
    return sorted({r.strip() for r in runs}, key=len, reverse=True)


def gaps_near(pattern, entries):
    """[(interpolation, location or None)] the guard could not expand, in the sentences closest to a rule.

    entries are (text, gaps, static) or (text, gaps, static, location). A rule with no match is scored
    against every sentence by the longest run of the rule's own words that sentence carries; the
    sentences sharing the longest run are the ones the rule was written against, and the interpolations
    they could not expand are the reason it matched nothing. At most three are named, so the message
    stays a pointer to the code rather than a dump of the corpus.
    """
    frags = fragments(pattern.pattern)
    best, best_len = [], 0
    for entry in entries:
        if not entry[1]:
            continue
        static = entry[2]
        # Score by every run the sentence shares with the rule, not just the longest: "increase the
        # section" is common to several notes, while the sentence the rule was written against shares
        # "Provided steel" and "mm2 exceeds the" with it as well.
        hit = sum(len(f) for f in frags if f in static)
        if hit > best_len:
            best, best_len = [entry], hit
        elif hit == best_len and hit:
            best.append(entry)
    if not best:
        return []
    out = []
    for entry in best:
        location = entry[3] if len(entry) > 3 else None
        for gap in entry[1]:
            item = (gap, location)
            if item not in out:
                out.append(item)
    return out[:3]


def expand_literal(lit):
    """(concrete strings, interpolations this guard could not expand, the static text)."""
    variants = [""]
    static = []
    gaps = []
    for plain, interp in interpolations(lit):
        plain = unescape(plain)
        static.append(plain)
        if interp is None:
            variants = [v + plain for v in variants]
            continue
        alts = [unescape(a) for a in re.findall(r'"((?:[^"\\]|\\.)*)"', interp)][:4]
        # Only a branch chooses between quoted alternatives - ${if (x) "within" else "outside"}. A format
        # string such as ${"%.1f".format(v)} is not one of the values, so it gets the probe instead.
        branched = len(alts) >= 2 and re.search(r"\bif\b", interp) is not None
        if branched:
            fills = alts
        else:
            known = expand(interp)
            if known is None:
                fills = ["1"]
                gaps.append(interp.strip())
            else:
                fills = known
        variants = [v + plain + f for v in variants for f in fills]
        if len(variants) > 16:
            variants = variants[:16]
    return [v for v in variants if v.strip()], gaps, "".join(static)


def candidates(lit):
    """1..N concrete strings this literal can produce, interpolations replaced by a probe, by each
    quoted alternative inside them, or by every value of a known interpolation."""
    return expand_literal(lit)[0]


def main():
    if not os.path.isfile(RULES_FILE):
        print("note-rule guard: %s not found (run from the repo root)" % RULES_FILE)
        return 2
    problems = [f"ROOT {r}: no such directory - the scan would cover nothing there"
                for r in ROOTS if not os.path.isdir(r)]
    if not problems and not any(f.endswith(".kt") for r in ROOTS for _, _, fs in os.walk(r) for f in fs):
        problems.append("SCAN 0 Kotlin files under " + ", ".join(ROOTS)
                        + " - a guard that read nothing is not a guard that found nothing")
    if problems:
        print("note-rule guard: FAILED - the scan covers nothing, so a clean result would mean nothing")
        for b in problems:
            print("  " + b)
        return 1
    rules = read_rules(RULES_FILE)
    if not rules:
        print("note-rule guard: FAILED - no rules were read from " + RULES_FILE
              + ", so every rule matching an engine string means nothing")
        return 1
    cands = []
    broken = []
    for root in ROOTS:
        for dp, _, fs in os.walk(root):
            for f in fs:
                if not f.endswith(".kt"):
                    continue
                path = os.path.join(dp, f)
                text = open(path, encoding="utf-8", errors="ignore").read()
                for line, reason in unterminated_literals(text):
                    broken.append("%s:%d: %s" % (path, line, reason))
                for lit in raw_literals(text):
                    variants, gaps, static = expand_literal(lit)
                    cands.extend((v, gaps, static) for v in variants)

    baseline = {}
    if os.path.isfile(BASELINE):
        baseline = json.load(open(BASELINE, encoding="utf-8")).get("known_dead", {})

    live, dead, bad = [], [], []
    compiled = {}
    for res, pattern, flags in rules:
        try:
            rx = re.compile(pattern, flags)
        except re.error as e:
            bad.append((res, str(e)))
            continue
        compiled[res] = rx
        (live if any(rx.search(c[0]) for c in cands) else dead).append(res)

    new_dead = [r for r in dead if r not in baseline]
    stale = [r for r in live if r in baseline]

    print("note-rule guard: %d rules, %d match an engine string, %d known dead, %d candidates"
          % (len(rules), len(live), len(dead), len(cands)))
    for b in broken:
        print("  UNPARSED %s - a file that does not parse cannot be searched, so the dead rules below may be a "
              "symptom of this and not of the code" % b)
    for r in new_dead:
        # A rule can match nothing because the engine writes nothing that fits it, or because this
        # guard could not rebuild the sentence it was written against. Those are different findings
        # and must not share a message: the second one is the guard's blind spot, not the rule's.
        gaps = gaps_near(compiled[r], cands) if r in compiled else []
        if gaps:
            print("  UNVERIFIED %s matches nothing only with an interpolation this guard cannot expand (%s), "
                  "so the rule is unverified rather than dead"
                  % (r, ", ".join(g if not where else "%s in %s" % (g, where) for g, where in gaps)))
        else:
            print("  DEAD  %s matches nothing an engine writes" % r)
    for r in stale:
        # Baselined dead, now matching: the repair landed. Printed as the burn-down.
        print("  BURNED DOWN %s is baselined dead but now matches - ratchet the baseline when the batch lands" % r)
    for r, e in bad:
        print("  BAD   %s has an invalid pattern: %s" % (r, e))
    if new_dead or bad or broken:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
