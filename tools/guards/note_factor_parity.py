#!/usr/bin/env python3
"""Every localized engine note must carry the factors, coefficients and numbers its engine sentence carries.

Why this exists: the column shear note was written from the engine's meaning and lost its strength reduction
factor on both sides at once. The engines write "Vu (...) > φVc -> Stirrups required"; the English resource said
"> Vc" and the Arabic said "أكبر من Vc". Comparing English with Arabic would have found nothing, because the two
agreed with each other and disagreed with the code. So the comparison here is three-way: the engine sentence, the
English string, and the Arabic string.

What it compares, per rule in LocalizedEngineNotes.kt:

  engine   the string literal an engine actually writes that the rule's pattern matches, with each ${...}
           interpolation replaced by a probe or by the quoted alternatives it chooses between. This is the real
           sentence, not the pattern: the pattern for the column shear note writes the factor as optional
           (?:φ)?Vc, so reading the pattern would have hidden the very factor this guard exists to protect;
  english  the resource body, with %1$s-style placeholders removed;
  arabic   the same, after the normalisation below.

and it fails when a symbol or a number of two or more digits in the engine sentence is missing from the English
string or from the Arabic one. A missing one is a note that states a different rule from the one the engine applied.

What it normalises before comparing, so a reader knows what it does not see:

  Arabic-Indic digits ٠-٩ and the Arabic decimal separator ٫ become ASCII digits and ".";
  the Arabic percent sign ٪ becomes "%";
  the Arabic comparison words become their signs: أكبر من ">", أقل من "<", أكبر من أو يساوي "≥",
  أقل من أو يساوي "≤", لا يزيد عن "≤", لا يقل عن "≥";
  درجة becomes "°", and معامل / عامل are ignored because they name a coefficient rather than being one;
  bidi marks (RLM, LRM, embeddings) are removed, and the XML entities &lt; &gt; &amp; are decoded, because a
  resource writes its comparison signs that way and the engine writes them raw.

What it cannot see: a factor that is written as a word in both languages (the Arabic "معامل" for "factor"), a
constant spelled out in words ("one third"), and any note that no rule matches - those are the coverage guard's
business, not this one.

How an interpolation is read, because this is where the guard used to lie. The engine sentence is rebuilt from
the source literal, and a ${...} in it is replaced by the probe "1" unless its value set is known: the
expansion table in note_rule_coverage.py holds the interpolations this repo can name, starting with
EcpColumnRules.positionLabel, whose three values are the three column positions. A rule that names a value the
table can produce is matched against every value, so the better rule - the one that says "of an interior
column" rather than accepting any tail - verifies instead of being reported as a rule with no engine string.
Where a value cannot be expanded, the guard says "interpolation not expandable, rule unverified" and names it.
It never falls through to "no engine string matches" in that case: that sentence is a claim about the engine,
and a guard that cannot rebuild a sentence is in no position to make it.

Wired into guards.yml by 473d72dcc, which added the guard and its case test as two steps in the Export Guard
Checks job, so a green CI does cover this guard. (This paragraph used to say the opposite: that the two steps
were held as a patch because the push credential had no workflow scope. That was true when it was written and
stopped being true when the wiring landed; a docstring that keeps saying a guard does not run is how people stop
looking at what it checks.) Known legitimate differences live in note_factor_parity_baseline.json, one entry per
resource name with the reason it differs. The file is a ceiling, not a set: an entry that stops differing does
not fail. It is printed as the burn-down and the guard passes, so the lane that repaired the note is not sent to
edit the baseline it is trying to empty. The cost is that a dead entry keeps its slot, and the difference it
excused may return without failing - so the baseline is re-ratcheted by hand once a batch of repairs lands
(--write-baseline), and an entry whose recorded reason describes code that has since changed is stale, not
legitimate.
"""
import importlib.util
import json
import re
import sys
from pathlib import Path

_coverage = importlib.util.spec_from_file_location(
    "note_rule_coverage", Path(__file__).with_name("note_rule_coverage.py"))
coverage = importlib.util.module_from_spec(_coverage)
_coverage.loader.exec_module(coverage)

ROOT = Path(__file__).resolve().parents[2]
BASELINE = Path(__file__).with_name("note_factor_parity_baseline.json")

RULES_FILE = "app/src/main/java/com/civileg/app/ui/compose/components/LocalizedEngineNotes.kt"
EN_RES = "app/src/main/res/values/strings.xml"
AR_RES = "app/src/main/res/values-ar/strings.xml"
RULE_RE = re.compile(
    r'NoteRule\(Regex\("""(.*?)"""(?:,\s*RegexOption\.(\w+))?\)\s*,\s*R\.string\.(\w+)\)', re.S)
STRING_RES = re.compile(r'<string name="([^"]+)"[^>]*>(.*?)</string>', re.S)
ENGINE_ROOTS = ("app/src/main/java", "core/calculations/src/main/kotlin")
PLACEHOLDER = re.compile(r'%\d+\$[sd]')
BIDI = re.compile("[\u061c\u200e\u200f\u202a-\u202e\u2066-\u2069\ufeff]")

SYMBOLS = set("φλγμαβθδΔ≤≥<>×√±÷°%")
ARABIC_DIGITS = {chr(0x0660 + i): str(i) for i in range(10)}
ARABIC_WORDS = [
    ("أكبر من أو يساوي", "≥"),
    ("أقل من أو يساوي", "≤"),
    ("لا يزيد عن", "≤"),
    ("لا يقل عن", "≥"),
    ("أكبر من", ">"),
    ("أقل من", "<"),
    ("درجة", "°"),
    ("معامل", ""),
    ("عامل", ""),
]


def normalise(text: str) -> str:
    text = BIDI.sub("", text)
    text = (text.replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", '"').replace("&apos;", "'").replace("&amp;", "&"))
    for word, sign in ARABIC_WORDS:
        text = text.replace(word, sign)
    for digit, ascii_digit in ARABIC_DIGITS.items():
        text = text.replace(digit, ascii_digit)
    text = text.replace("\u066b", ".").replace("\u066a", "%")
    return text.replace("<=", "\u2264").replace(">=", "\u2265")
    for word, sign in ARABIC_WORDS:
        text = text.replace(word, sign)
    for digit, ascii_digit in ARABIC_DIGITS.items():
        text = text.replace(digit, ascii_digit)
    return text.replace("٫", ".").replace("٪", "%")


def math_tokens(text: str):
    """The symbols and the numbers of two or more digits a sentence carries."""
    symbols = {c for c in text if c in SYMBOLS}
    numbers = {n for n in re.findall(r"\d+(?:\.\d+)?", text) if len(n.replace(".", "")) >= 2}
    return symbols, numbers


def read_resources(path: Path):
    text = path.read_text(encoding="utf-8")
    text = re.sub(r"<!--.*?-->", "", text, flags=re.S)
    return {name: body for name, body in STRING_RES.findall(text)}


def read_rules():
    text = (ROOT / RULES_FILE).read_text(encoding="utf-8")
    rules = []
    for pattern, option, res in RULE_RE.findall(text):
        flags = re.S if option == "DOT_MATCHES_ALL" else 0
        rules.append((res, re.compile(pattern, flags)))
    return rules


def engine_sentences():
    """Every concrete string an engine can write: (sentence, unexpanded interpolations, static text, file).

    The gaps matter as much as the sentences. A rule that names a value cannot be matched against a
    sentence rebuilt with a probe, and the guard must be able to say that instead of reporting that no
    engine string matches - which is a claim about the engine, and would be false.
    """
    out = []
    for base in ENGINE_ROOTS:
        root = ROOT / base
        if not root.exists():
            continue
        for path in root.rglob("*.kt"):
            text = path.read_text(encoding="utf-8", errors="replace")
            for literal in coverage.raw_literals(text):
                variants, gaps, static = coverage.expand_literal(literal)
                out.extend((v, gaps, static, str(path)) for v in variants)
    return out


def main(argv):
    global ROOT, BASELINE
    if "--root" in argv:
        ROOT = Path(argv[argv.index("--root") + 1]).resolve()
        BASELINE = ROOT / "tools" / "guards" / "note_factor_parity_baseline.json"

    # The three files this guard reads, named before it reads them. Pointed at a tree that is not the
    # repository - a renamed checkout, a wrong --root - it raised FileNotFoundError and the log carried
    # a stack frame instead of a finding, which reads as the guard being broken when the call was.
    needed = [ROOT / RULES_FILE, ROOT / EN_RES, ROOT / AR_RES]
    absent = [str(path) for path in needed if not path.is_file()]
    if absent:
        for path in absent:
            print("ROOT %s: no such file - the guard reads it and would compare nothing" % path)
        return 2
    absent_engines = [str(ROOT / base) for base in ENGINE_ROOTS if not (ROOT / base).is_dir()]
    if absent_engines:
        for path in absent_engines:
            print("ROOT %s: no such directory - the scan would cover nothing there" % path)
        return 2

    english = read_resources(ROOT / EN_RES)
    arabic = read_resources(ROOT / AR_RES)
    baseline = json.loads(BASELINE.read_text(encoding="utf-8")) if BASELINE.exists() else {}
    sentences = engine_sentences()
    texts = [s for s, _, _, _ in sentences]
    entries = [(t, g, st) for t, g, st, _ in sentences]

    problems = []
    seen = set()
    for res, pattern in read_rules():
        matched = sorted({s for s in texts if pattern.search(s)})
        if not matched:
            # Two different findings share one message here until Dec 18, and the wrong one won: a
            # rule that names a real value ("of an interior column") matched nothing because the
            # value had been replaced by a probe, and the guard called that a missing engine string.
            # The engine string exists; the guard could not rebuild it.
            gaps = coverage.gaps_near(pattern, entries)
            if gaps:
                problems.append(
                    "%s: interpolation not expandable, rule unverified: %s - the guard cannot rebuild this "
                    "sentence, so it cannot say the rule matches nothing"
                    % (res, ", ".join(g if not where else "%s in %s" % (g, where) for g, where in gaps)))
            else:
                problems.append("%s: no engine string matches the rule, so there is nothing to compare (the coverage guard owns this)" % res)
            continue
        if res not in english or res not in arabic:
            problems.append("%s: the resource is missing from values or values-ar" % res)
            continue
        engine_symbols, engine_numbers = set(), set()
        for sentence in matched:
            # A value the rule captures is filled in by the engine at runtime - the code name and its number in
            # "ACI 318 §22.5: Column Shear Design", the eccentricity in the e_min note - so it is not a constant of
            # the sentence and the resource carries it as a placeholder instead. Blank the captured spans before
            # reading what the sentence states.
            stated = sentence
            for found in pattern.finditer(sentence):
                spans = sorted(
                    ((found.start(g), found.end(g)) for g in range(1, (found.re.groups or 0) + 1)
                     if found.group(g) is not None),
                    reverse=True,
                )
                for start, end in spans:
                    stated = stated[:start] + " " * (end - start) + stated[end:]
            symbols, numbers = math_tokens(normalise(stated))
            engine_symbols |= symbols
            engine_numbers |= numbers
        for language, table in (("values", english), ("values-ar", arabic)):
            body = normalise(PLACEHOLDER.sub("", table[res]))
            symbols, numbers = math_tokens(body)
            missing = sorted((engine_symbols - symbols) | (engine_numbers - numbers))
            if missing:
                key = "%s:%s" % (res, language)
                seen.add(key)
                if key in baseline:
                    continue
                problems.append(
                    "%s in %s is missing %s that the engine sentence carries: %r"
                    % (res, language, ", ".join(missing), matched[0].strip()[:120])
                )

    # A baselined difference that no longer differs is a repair, not a failure: the
    # resource now carries what the engine sentence carries. It is printed as the
    # burn-down and the guard passes, so the lane that fixed it is not sent to edit
    # the baseline it is trying to empty.
    burned = [key for key in sorted(baseline) if key not in seen]

    if problems:
        print("Note factor parity: FAILED")
        for problem in problems:
            print("  " + problem)
        print(
            "\n%d rule(s) compared across the engine sentence, values and values-ar; %d baselined difference(s)."
            % (len(read_rules()), len(baseline))
        )
        return 1

    print(
        "Note factor parity: OK - %d rule(s), engine sentence against values and values-ar, %d baselined difference(s)%s."
        % (len(read_rules()), len(baseline),
           "; %d burned down, ratchet the baseline when the batch lands" % len(burned) if burned else "")
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
