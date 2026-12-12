#!/usr/bin/env python3
"""Pair check for note twins: the English must say what the Arabic says, and no more.

The split-equivalence check (text_split_equivalence.py) proves a string was moved, not written. A note
twin is written, so it needs a different net: for every Arabic note and its English twin in a commit,
the two must carry the same numbers, the same units, the same code and table references, and the same
interpolations. A twin that drops a number, or adds a clause the Arabic does not cite, is not a
translation of that note - it is a different sentence that will be read as the same one.

What it compares, per pair:

  numbers        every digit run, on both sides, as a multiset
  units          mm, kN, kN.m, MPa, %, and the mm2/mm3/mm4 spellings
  references     SBC 301/306/304, AISC 360-16 and its clauses (H1, E2, J7, J3.4), ECP 203/205,
                 ACI 318, Table B4.1a, Chapter F, Equation H1-1a
  interpolations every ${...} expression, with displayNameAr and displayNameEn treated as the one
                 name each side is entitled to use

What it does not compare: wording, order, punctuation, or the ✓ and ✗ marks a note may end with. Those
belong to a reader, not to a checker.

Usage:
  tools/checks/note_pair_equivalence.py --from <rev> --to <rev>
  tools/checks/note_pair_equivalence.py --from <rev> --to <rev> --self-test
"""

import argparse
import collections
import re
import subprocess
import sys

ARABIC = re.compile('[\u0600-\u06FF]')
ADD = re.compile(r'\b(\w+)\.add\("(.*)"\)\s*$')

NUM = re.compile(r'\d+(?:\.\d+)?')
# The Arabic unit مم, bounded on both sides. The two letters also sit inside an ordinary word - مُصمم (designed)
# ends in them - and a plain replace read that word as a millimetre, which failed a twin that carries no unit at
# all. A unit is a word of its own.
# Arabic letters and their diacritics are the in-word class; the Arabic comma (، U+060C) and the other marks
# are punctuation, so "مم،" is the unit followed by a comma and not part of a word.
ARABIC_MM = re.compile('(?<![\u0621-\u0652])\u0645\u0645(?![\u0621-\u0652])')
UNIT = re.compile(r'(?<![A-Za-z])(mm|kN\.m|kN|MPa|%)(?![A-Za-z])|mm[²³⁴234]')
REF = re.compile(
    r'\b(?:SBC|AISC|ECP|ACI)\s*[-–]?\s*\d+(?:\.\d+)*[A-Za-z0-9.\-]*'
    # Not \bTable: the Arabic conjunction و is a word character, so "وTable 9.2" has no boundary before the
    # name and the reference vanished from the Arabic side. The lookbehind asks only that no Latin letter runs
    # into the name, which is what a word boundary was being used for.
    r'|(?<![A-Za-z])Table\s+[A-Z]?\d[\w.\-]*'
    r'|\bChapter\s+[A-Z]\b'
    r'|\bEquation\s+[\w.\-]+'
)
INTERP = re.compile(r'\$\{[^}]*\}')
INTERP_STR = re.compile(r'"[^"]*"')
NAME_SIDE = re.compile(r'displayName(?:Ar|En)|description(?:Ar|En)?')


def tokens(text):
    text = re.sub(r'per ?cent', '%', text, flags=re.IGNORECASE)
    text = ARABIC_MM.sub('mm', text)
    # An interpolation may carry a word that is itself being translated
    # (${if (isDoubleShear) " x 2 (double shear)" else ""}); the expression must match and so must any
    # format specifier, but the word inside is the translation. Quoted literals that carry a % are
    # format strings and are kept; the rest are folded.
    text = INTERP_STR.sub(lambda m: m.group(0) if '%' in m.group(0) else '"STR"', text)
    return {
        'numbers': collections.Counter(NUM.findall(text)),
        'units': collections.Counter(m.group(0) for m in UNIT.finditer(text)),
        'references': collections.Counter(REF.findall(text)),
        'interpolations': collections.Counter(NAME_SIDE.sub('NAME', m) for m in INTERP.findall(text)),
    }


def compare(arabic, english):
    """Return a list of human-readable differences; empty means the pair is equivalent."""
    a, e = tokens(arabic), tokens(english)
    problems = []
    for kind in ('numbers', 'units', 'references', 'interpolations'):
        if a[kind] != e[kind]:
            missing = a[kind] - e[kind]
            extra = e[kind] - a[kind]
            detail = []
            if missing:
                detail.append('only in Arabic: ' + ', '.join(sorted(missing)))
            if extra:
                detail.append('only in English: ' + ', '.join(sorted(extra)))
            problems.append('%s (%s)' % (kind, '; '.join(detail)))
    return problems


HUNK = re.compile(r'^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@')


def added_line_numbers(diff_text):
    """Map each changed file to the set of line numbers added in its new version."""
    out, current = {}, None
    for raw in diff_text.split('\n'):
        if raw.startswith('+++ b/'):
            current = raw[6:]
            out.setdefault(current, set())
            continue
        m = HUNK.match(raw)
        if m and current:
            start = int(m.group(1))
            count = int(m.group(2)) if m.group(2) is not None else 1
            out[current].update(range(start, start + count))
    return out


def file_lines(path, rev_to):
    if rev_to == 'WORKTREE':
        with open(path, encoding='utf-8') as f:
            return f.read().split('\n')
    return subprocess.run(['git', 'show', '%s:%s' % (rev_to, path)],
                          capture_output=True, text=True, check=True).stdout.split('\n')


def pairs_from_diff(diff_text, rev_to):
    """Yield (arabic, english) for every newly added En twin that sits under its Arabic note."""
    out = []
    for path, numbers in added_line_numbers(diff_text).items():
        if not path.endswith('.kt'):
            continue
        lines = file_lines(path, rev_to)
        for n in sorted(numbers):
            if n < 2 or n > len(lines):
                continue
            twin = ADD.search(lines[n - 1])
            if not twin or not twin.group(1).endswith('En'):
                continue
            base = ADD.search(lines[n - 2])
            if not base or not ARABIC.search(base.group(2)):
                continue
            if base.group(1) + 'En' != twin.group(1):
                continue
            out.append((base.group(2), twin.group(2)))
    return out


SELF_TEST = [
    ('"العزم ${String.format("%.1f", m)} kN.m > ${String.format("%.1f", cap)} kN.m"',
     '"Moment ${String.format("%.1f", m)} kN.m > ${String.format("%.1f", cap)} kN.m"', True),
    ('"الحد ${String.format("%.1f", a)} mm حسب SBC 306 E2"',
     '"Limit ${String.format("%.1f", a)} mm per SBC 306 E2"', True),
    ('"الحد ${String.format("%.1f", a)} mm حسب SBC 306 E2"',
     '"Limit ${String.format("%.1f", a)} mm per SBC 306"', False),
    ('"تخفيض 10% في القدرات"', '"10% reduction in capacities"', True),
    ('"تخفيض 10% في القدرات"', '"10 percent reduction"', True),
    ('"تصنيف المقطع: ${c.displayNameAr} (${c.codeRef})"',
     '"Section classification: ${c.displayNameEn} (${c.codeRef})"', True),
    ('"الحد ${String.format("%.0f", a)} mm"', '"Limit ${String.format("%.1f", a)} mm"', False),
    ('"المسافة (${d} مم) أقل من ${m} مم"', '"Spacing (${d} mm) is below ${m} mm"', True),
    # The word مُصمم ends in the two letters of the unit; a twin with no unit must not fail on it.
    ('"هذا الفحص مُصمم للحام التفريغي فقط"', '"This check is written for a fillet weld only"', True),
    # ... and the unit before an Arabic comma is still a unit.
    ('"الحد 70 s = 14 مم، β = 1.000"', '"the limit 70 s = 14 mm, β = 1.000"', True),
    # The Arabic conjunction attaches to the table name; the same table on the English side is the same reference.
    ('"حسب ECP 205 LRFD 9.6.4.1 وTable 9.2"', '"per ECP 205 LRFD 9.6.4.1 and Table 9.2"', True),
    # ... and a twin that drops the table still fails, so the two normalisations above did not open a hole.
    ('"حسب ECP 205 LRFD 9.6.4.1 وTable 9.2"', '"per ECP 205 LRFD 9.6.4.1"', False),
]


def self_test():
    bad = 0
    for arabic, english, should_match in SELF_TEST:
        problems = compare(arabic.strip('"'), english.strip('"'))
        ok = (not problems) == should_match
        if not ok:
            bad += 1
            print('FAIL: %s / %s -> %s' % (arabic, english, problems or 'no difference'))
    print('self-test: %d case(s), %d failure(s)' % (len(SELF_TEST), bad))
    return 1 if bad else 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--from', dest='rev_from', required=True)
    ap.add_argument('--to', dest='rev_to', required=True)
    ap.add_argument('--self-test', action='store_true')
    args = ap.parse_args()

    if args.self_test:
        return self_test()

    if args.rev_to == 'WORKTREE':
        cmd = ['git', 'diff', '--unified=0', '--no-color', args.rev_from]
    else:
        cmd = ['git', 'diff', '--unified=0', '--no-color', '%s..%s' % (args.rev_from, args.rev_to)]
    diff = subprocess.run(cmd, capture_output=True, text=True, check=True).stdout
    pairs = pairs_from_diff(diff, args.rev_to)
    mismatched = 0
    for arabic, english in pairs:
        problems = compare(arabic, english)
        if problems:
            mismatched += 1
            print('MISMATCH')
            print('  ar: ' + arabic)
            print('  en: ' + english)
            for p in problems:
                print('  - ' + p)
    print('checked %d pair(s): %d mismatch(es)' % (len(pairs), mismatched))
    return 1 if mismatched else 0


if __name__ == '__main__':
    sys.exit(main())
