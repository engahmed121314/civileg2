#!/usr/bin/env python3
"""Guard: no printed edition year reaches a reader.

Ahmed's rule: no printed edition year appears anywhere a reader sees. The code is
still named - "ECP 203", "SBC 304", "الكود المصري" - but the edition year printed
on the cover of the copy we read is not part of the code's name, and printing it
tells a reader we checked a specific edition we may not have checked.

What this guard looks at, and what it deliberately does not:

- It reads STRING CONTENT only: the text inside Kotlin string literals, and the
  text of Android string resources. A comment is not a
  string, so comments are outside this count by construction - they are a separate
  job with a separate number, and mixing them would make the burn-down meaningless.
- Dead code is not separated here. A string literal in a file nobody calls is
  counted the same as one on a sheet. That is the honest count of what the app
  could print; reachability is a different sweep.

The shapes it counts:

    "ECP 203-2025 ..."          "SBC 304-CR-2018 ..."       "ACI 318-2019 ..."
    "ACI 318-14 ..."            "ACI 318M-19 ..."           "SBC 304-CR-18 ..."
    "AISC 360-16 ..."           "ASCE 7-16 ..."             "IBC 2021 ..."
    "الكود المصري ٢٠٢٥"          "... 2025 ..." beside a code family name

A bare clause number such as 24.2, a table number such as 7.3.1.1, and a copyright
year with no code family in front of it are outside this guard.

The two-digit edition suffix was outside this guard until it was widened, and that
was a mistake worth recording: a shear wall sheet printed "ACI 318-14 evaluated from
SBC 304-CR-18 text" - the only edition years on any surface - and this guard was
green, because it only knew the four-digit shape. A green guards job was therefore
no evidence at all for that row, and the string went red on a unit test instead.
The shape is now read as: the code's own number, then a two-digit suffix, with or
without M and CR - and NOT followed by a dot or another digit, so a clause
reference such as "ACI 318-22.4" (section 22.4 of ACI 318) is still not a year.
Widening it moved the recorded count from 385 to 666 strings, which is the measure
of how much of the class the old shape could not see.

Every printed string that carries a code designation and an edition year must be listed in
edition_year_allowlist.json, one entry per (file, printed fragment), and each entry names the held
print the year was read from:

    {"file": "...", "fragment": "ECP 203-2025", "count": 1, "document": null}
    {"file": "...", "fragment": "ECP 203-2025", "count": 1,
     "document": {"title": "Egyptian Code for Design and Construction of Concrete Structures",
                  "edition": "ECP 203-2025", "pages": 269, "sha256": "..."}}

The record replaces the path this field used to hold, and the reason is not a preference. The codes
these entries cite - ECP 203, ACI 318, SBC 301 and 304, AISC 360 - are copyrighted documents sold by
their publishers, and this repository is public: committing them is a copyright problem and a takedown
risk, so they are not in the tree and never will be. A field that can only be satisfied by a path in
the tree is a field that can only stay null.

A held print is the stronger claim anyway. A path says a file exists; the record says which document,
which edition, how long it is, and which copy - so two people holding different scans of the same
edition can tell whether they read the same one. The hash is taken from the copy the entry was read
from, outside this tree:

    sha256sum "ECP 203-2025.pdf"

What this guard can and cannot check: it checks that the record is complete and that the hash is a
sha256, every run. It cannot recompute the hash, because it has no copy - that is the price of keeping
the documents out of the repository, and the compensation is that anyone who does hold the print can
check the claim in one command.

Filling one in, for whoever has the print in front of them and is not the person who wrote this guard:

  1. find the entry by its file and fragment in tools/guards/edition_year_allowlist.json - the fragment is
     the printed text with its whitespace collapsed, e.g. "ECP 203-2025";
  2. put the document's title and edition in title and edition as they appear on the cover;
  3. count the pages of the copy you are holding and put that number in pages;
  4. run sha256sum on the file of that copy - `sha256sum "ECP 203-2025.pdf"` - and paste the 64
     lowercase characters it prints into sha256.

  If the print is a scan, the hash is the hash of the scan file, not of the paper: a re-scan of the same
  document is a different file with a different hash, and that is the point. Record the copy that was
  actually read. When someone later reads the same clause from a different copy, the record changes to
  that copy's hash - the entry is a statement about which file was read, not about the document in the
  abstract - and the title is the place to say which scan it was ("scanned, 269 pp") so two people can
  tell whether they are holding the same one.

  Nothing in this guard can tell a real hash from a plausible one. That is deliberate: the alternative
  was a path that could never be filled at all. What the record buys is that the claim is checkable by
  the one person who can check it, in one command, without the document entering this repository.

A count is there because one file can print the same fragment more than once. The fragment is the
matched text with its whitespace collapsed, not the whole literal: an entry keyed to a long sentence
orphans on the first comma anybody edits, and the entry would then have to be rewritten for a reason
that has nothing to do with the year.

What fails:

  - a printed fragment that is not listed at all, named with its file and line;
  - a listed fragment that now appears more often in that file than its count;
  - an uncovered entry, one whose document is still null, when the uncovered total is above the
    ceiling the file records;
  - an entry whose document is named but is not a complete held-print record - a title, an edition, a
    page count and a sha256 - because a record missing any of them does not say which copy was read.

The ceiling is the ratchet. It may only fall: a new string cannot be added uncovered, because that
raises the uncovered total over the ceiling and fails; it is added with the document that supports it,
which is the only way a citation earns its year. A disclosure is legitimate and is listed the same
way - "ACI 318-14 evaluated from SBC 304-CR-18 text" names the edition the equations target and says
where the text came from, so it is an entry with its document, not an exemption from the rule. A rule
that special-cased the word "evaluated" would be a rule the next author words around.

--write-allowlist (also spelled --ratchet) regenerates the file from the tree: entries are kept with
their documents, new ones are added uncovered, entries whose strings are gone are dropped, and the
ceiling is set to the uncovered total as it stands. That is a deliberate act, run when a batch lands,
never automatic - until it is run, the guard keeps allowing the old ceiling, which is the safe
direction, since it can never stop noticing growth.
"""
import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ALLOWLIST = Path(__file__).with_name("edition_year_allowlist.json")
HELD_PRINTS = Path(__file__).with_name("held_prints.json")
DOCUMENT_FIELDS = ("title", "edition", "pages", "sha256")

def scan_dirs(root=None):
    """The trees the guard reads, under `root` - the repository this file lives in by default.

    A function rather than a constant, and one that takes a root, so the guard can be pointed at a
    tree that is not its own: without that the only tree it could ever be asked about was the real
    one, and what it does with an empty tree could not be measured.
    """
    base = Path(root) if root else ROOT
    return [
        base / "app" / "src" / "main",
        base / "core" / "calculations" / "src" / "main",
    ]

YEAR = r"(?:19|20)\d{2}"
ARABIC_YEAR = r"[\u0660-\u0669]{4}"

# A code family name, then a year within a short distance. The distance is bounded
# so that a copyright line at the other end of a long sentence is not swept in.
# The families whose own number is not a year. ASCE and IBC are here because both print an edition the same way the
# others do ("ASCE 7-16", "IBC 2021") and neither was covered: the family list was ECP, SBC, ACI and AISC, so a sheet
# that cited ASCE's edition was invisible. EN is deliberately NOT here - a Eurocode's number is year-shaped (EN 1992,
# EN 1993), so a family-plus-year rule would read the code's own name as an edition and the count would be a lie.
LATIN = re.compile(
    r"\b(?:ECP|SBC|ACI|AISC|ASCE|IBC)\b[^\n]{0,24}?(?:" + YEAR + r")\b",
    re.IGNORECASE,
)
ARABIC = re.compile(
    r"(?:\u0627\u0644\u0643\u0648\u062f\s+\u0627\u0644\u0645\u0635\u0631\u064a|\u0643\u0648\u062f)"
    r"[^\n]{0,24}?(?:" + YEAR + r"|" + ARABIC_YEAR + r")",
)
# The Arabic two-digit edition. A recent revision is named "\u0662\u0665" on its cover as often as
# "\u0662\u0660\u0662\u0665", and the four-digit shape above could not see it. It is allowed only after the code's full
# name and only when the digits are not the number of a clause, a table or an equation inside the code - those are
# references to the code's contents, not the edition of it, and reading them as years would make the count a lie.
ARABIC_SHORT_EDITION = re.compile(
    r"\u0627\u0644\u0643\u0648\u062f\s+\u0627\u0644\u0645\u0635\u0631\u064a[^\n]{0,24}?"
    r"(?<!\u0627\u0644\u0628\u0646\u062f )(?<!\u062c\u062f\u0648\u0644 )(?<!\u0645\u0639\u0627\u062f\u0644\u0629 )"
    r"[\u0660-\u0669]{2}(?![\u0660-\u0669\d.])"
)
# The code's own number, then a two-digit edition suffix: ACI 318-14, ACI 318M-19, SBC 304-CR-18, AISC 360-16.
# The suffix must not be followed by a dot or a digit, which is what keeps "ACI 318-22.4" - section 22.4 of ACI
# 318 - out of the count while "ACI 318-14 22.5" stays in it.
# The digit count is per family on purpose. ECP, SBC, ACI and AISC number their codes with three digits (203, 304, 318,
# 360), so a two-digit minimum keeps an equation reference such as "ECP 6-47" out of the count - allowing one digit
# everywhere swept five equation numbers into the total the first time this was tried. ASCE's number is a single digit
# ("ASCE 7-16"), which is the shape the two-digit rule could never see.
EDITION_SUFFIX = re.compile(
    r"\b(?:(?:ECP|SBC|ACI|AISC)\s*\d{2,3}[A-Z]?|(?:ASCE|IBC)\s*\d{1,3}[A-Z]?)"
    r"\s*(?:-|/)\s*(?:CR\s*-\s*)?\d{2}(?![\d.])",
    re.IGNORECASE,
)

KT_STRING = re.compile(r'"((?:[^"\\]|\\.)*)"')

_ESCAPES = {"n": "\n", "t": "\t", "r": "\r", '"': '"', "\\": "\\", "'": "'", "$": "$"}


def kotlin_unescape(text: str) -> str:
    """Decode a Kotlin string literal's escapes before the patterns read it.

    Without this, a bidi isolate written as \u2069 reaches the year pattern as the four digits 2069, so two Arabic
    strings that print no year at all were listed as edition-year citations because of it.
    """
    out = []
    i = 0
    n = len(text)
    while i < n:
        c = text[i]
        if c != "\\" or i + 1 >= n:
            out.append(c)
            i += 1
            continue
        nxt = text[i + 1]
        if nxt == "u" and i + 6 <= n and re.fullmatch(r"[0-9a-fA-F]{4}", text[i + 2:i + 6]):
            out.append(chr(int(text[i + 2:i + 6], 16)))
            i += 6
            continue
        out.append(_ESCAPES.get(nxt, nxt))
        i += 2
    return "".join(out)

# A Kotlin string literal is not the text it prints: "\u2069" is a bidi isolate mark, not the year 2069, and
# "\u0643\u0648\u062f" is the Arabic word for code. Reading the source text instead of the value made two strings
# in this tree count as citations - "\u2069" was read as the year 2069 next to the word "code" - and an entry that
# names a phantom string cannot be filled with a document, because there is nothing to read. The escapes below are
# the ones a printed string uses; everything else is left alone rather than guessed at.
_KT_ESCAPES = {"n": "\n", "t": "\t", "r": "\r", '"': '"', "'": "'", "\\": "\\", "$": "$"}


def unescape_kt(value: str) -> str:
    """The text a Kotlin string literal prints."""
    out = []
    i, n = 0, len(value)
    while i < n:
        c = value[i]
        if c != "\\" or i + 1 >= n:
            out.append(c)
            i += 1
            continue
        nxt = value[i + 1]
        if nxt == "u" and i + 5 < n:
            try:
                out.append(chr(int(value[i + 2:i + 6], 16)))
                i += 6
                continue
            except ValueError:
                pass
        out.append(_KT_ESCAPES.get(nxt, "\\" + nxt))
        i += 2
    return "".join(out)

XML_TEXT = re.compile(r">([^<]+)<")


def matches(text: str) -> bool:
    """True when this string content prints an edition year.

    The text a Kotlin literal prints is its value, not its source: \\u2069 is a bidi isolate mark, and reading it as
    the year 2069 is how two entries came to name a string that prints no edition. The same rule read the other
    way: Arabic spelled in escapes is still Arabic, so the value is what gets matched.
    """
    text = unescape_kt(text)
    return bool(
        LATIN.search(text)
        or ARABIC.search(text)
        or EDITION_SUFFIX.search(text)
        or ARABIC_SHORT_EDITION.search(text)
    )


def _skip_char(text, i):
    """Index just past the Kotlin char literal that opens at text[i].

    A char literal may hold a quote - s.contains('"') is ordinary Kotlin - and a scanner that reads that
    quote as the start of a string swallows everything after it on the line. Two guards were blind to real
    code because of this: a string after s.contains('"') was never read, and a constructor argument list
    holding one was never closed. The same helper exists in note_rule_coverage.py, which learned it first.
    """
    n = len(text)
    j = i + 1
    if j < n and text[j] == "\\":
        j += 2
    else:
        j += 1
    while j < n and text[j] != "'":
        j += 1
    return min(j + 1, n)


def _kt_strings_with_lines(lines):
    """(line number, literal) for every string literal outside a comment."""
    in_block = False
    for number, line in enumerate(lines, start=1):
        out = []
        i, n = 0, len(line)
        in_string = False
        while i < n:
            c = line[i]
            two = line[i:i + 2]
            if in_block:
                if two == "*/":
                    in_block = False
                    i += 2
                    continue
                i += 1
                continue
            if in_string:
                if c == "\\" and i + 1 < n:
                    out.append(line[i:i + 2])
                    i += 2
                    continue
                if c == '"':
                    in_string = False
                out.append(c)
                i += 1
                continue
            if two == "//":
                break
            if two == "/*":
                in_block = True
                i += 2
                continue
            if c == "'" and i + 1 < n and line[i + 1] != "'":
                i = _skip_char(line, i)
                continue
            if c == '"':
                in_string = True
            out.append(c)
            i += 1
        for m in KT_STRING.finditer("".join(out)):
            yield number, kotlin_unescape(m.group(1))


def printed_fragment(text: str):
    """The fragment this string prints, or None.

    One per string, and the longest one, so the count stays the number of STRINGS that print a year - the number
    the burn-down row and this guard have to agree on. Two patterns can read the same string (the four-digit shape
    and the two-digit edition suffix), and counting both would make this guard's denominator a different number
    from the one it replaced.
    """
    best = None
    text = unescape_kt(text)
    for pattern in (LATIN, ARABIC, ARABIC_SHORT_EDITION, EDITION_SUFFIX):
        for m in pattern.finditer(text):
            fragment = re.sub(r"\s+", " ", m.group(0)).strip()
            if fragment and (best is None or len(fragment) > len(best)):
                best = fragment
    return best


def strings_in_xml(text: str):
    """(offset, text) for every element body in an Android resource file."""
    for m in XML_TEXT.finditer(text):
        raw = m.group(1)
        body = raw.strip()
        if body:
            yield m.start(1) + (len(raw) - len(raw.lstrip())), body


# A citation is not always one line. A comment wraps, and a string is assembled from pieces:
#
#     // printed page
#     // 4-6
#     val s = "printed p." + "4-58"
#
# Both read as a page citation to a person and neither matched, because the scan read one physical line at a time.
# Measured before this: a green tree stayed at 167 lines in 69 files with all of the above added to it.
#
# The count does not move. A physical line that carries a citation still counts as it did, and a run of lines counts
# once MORE only when the joined text carries a citation that none of its own lines does. Joining two lines that each
# carry one would otherwise fold two citations into one and lower a ceiling by accident, which is the same defect as
# raising one. A comment run is joined only while the text so far does not end a sentence: a citation does not resume
# after a full stop.
SENTENCE_END = (".", ":", "!", "?")


def logical_runs(lines, comments=False):
    """(first index, member indexes, joined text) for every '+' continuation, and for comment runs when asked.

    This guard reads printed strings, so a comment run is not joined: a quoted phrase inside a comment is not a
    literal, and joining comments turned two of them into edition years the tree does not print.
    """
    runs = []
    i = 0
    while i < len(lines):
        text = lines[i]
        stripped = text.strip()
        if comments and stripped.startswith("//"):
            members = [i]
            acc = stripped[2:].strip()
            j = i + 1
            while j < len(lines) and lines[j].strip().startswith("//") and not acc.endswith(SENTENCE_END):
                acc = (acc + " " + lines[j].strip()[2:].strip()).strip()
                members.append(j)
                j += 1
            if len(members) > 1:
                # The seam: "ECP 203-" + "2025" is one printed string, so the quotes and the plus between the two
                # pieces go. Leaving them in reads two literals, and the year in the second one is not a citation.
                runs.append((i, members, re.sub(r'"\s*\+\s*"', '', acc)))
            i = j
            continue
        # Only a string concatenation, and only between lines that each carry a literal. Joining arbitrary code
        # lines produced 366 edition-year strings in 93 files the first time this was written: a code family on one
        # line and a year on the next are two unrelated facts, and a join that reads them as one is a false positive
        # machine. A literal on both sides of the plus is the shape a printed string is assembled in.
        if text.rstrip().endswith("+") and '"' in text and i + 1 < len(lines) and '"' in lines[i + 1]:
            members = [i]
            acc = text.rstrip()[:-1].rstrip()
            j = i + 1
            while j < len(lines) and '"' in lines[j]:
                nxt = lines[j].strip().lstrip("+").strip()
                # The seam across the line break: the first piece's closing quote and the next piece's opening
                # quote are one string, so they go and the two texts meet.
                if acc.rstrip().endswith('"') and nxt.startswith('"'):
                    acc = acc.rstrip()[:-1] + nxt[1:]
                else:
                    acc = acc.rstrip() + " " + nxt
                members.append(j)
                continued = lines[j].rstrip().endswith("+")
                j += 1
                if not continued:
                    break
            if len(members) > 1:
                runs.append((i, members, re.sub(r'"\s*\+\s*"', '', acc)))
            i = j
            continue
        i += 1
    return runs


def scan_file(path: Path):
    hits = []
    try:
        text = path.read_text(encoding="utf-8")
    except (UnicodeDecodeError, OSError):
        return hits
    if path.suffix == ".kt":
        # "ECP 203-" + "2025" is one printed string whether the plus ends a line or sits inside one, so the seam
        # goes before the literals are read.
        lines = [re.sub(r'"\s*\+\s*"', '', line) for line in text.splitlines()]
        by_line = {}
        # strings_in_kt yields in file order; map each literal back to its line by
        # rescanning line by line with the same state machine.
        seen_lines = set()
        for number, literal in _kt_strings_with_lines(lines):
            fragment = printed_fragment(literal)
            if fragment:
                hits.append((number, fragment))
                seen_lines.add(number - 1)
        # An edition assembled from pieces - "ECP 203-" + "2025" - prints a year that no single literal carries.
        # The literals are read out of the joined line, not the joined line itself: this guard reads strings, and
        # matching the raw text turned a code family in one comment and a year in the next into 366 "strings".
        for first, members, joined in logical_runs(lines):
            if seen_lines & set(members):
                continue
            for _number, literal in _kt_strings_with_lines([joined]):
                fragment = printed_fragment(literal)
                if fragment:
                    hits.append((first + 1, fragment))
                    seen_lines.add(first)
                    break
    elif path.suffix == ".xml":
        # XML comments are stripped before the text is read, so a commented-out
        # string is not counted. The whole file is read at once, so a resource
        # whose text wraps over several lines is counted, and two violating
        # strings on one line are two hits rather than one.
        body = re.sub(r"<!--.*?-->", "", text, flags=re.S)
        for offset, value in strings_in_xml(body):
            fragment = printed_fragment(value)
            if fragment:
                number = body.count("\n", 0, offset) + 1
                hits.append((number, fragment))
    return hits


def collect(root=None):
    """{file: [(line, fragment)]}, how many files were read, and which trees were not there.

    The count is returned rather than assumed: "0 strings in 0 files, all on the allowlist" was this
    guard's answer to a tree it could not find, and that sentence is indistinguishable from a tree
    with nothing in it. A scan that read no file is a failure; a tree that is missing is named.
    """
    base_root = Path(root) if root else ROOT
    found = {}
    scanned = 0
    missing = []
    for base in scan_dirs(root):
        if not base.is_dir():
            missing.append(str(base))
            continue
        for path in sorted(base.rglob("*")):
            if path.suffix not in (".kt", ".xml"):
                continue
            if "build" in path.parts:
                continue
            scanned += 1
            hits = scan_file(path)
            if hits:
                found[str(path.relative_to(base_root))] = hits
    return found, scanned, missing


def load_allowlist():
    if not ALLOWLIST.exists():
        return {"uncovered_ceiling": 0, "entries": []}
    return json.loads(ALLOWLIST.read_text(encoding="utf-8"))


def keyed(entries):
    return {(e["file"], e["fragment"]): e for e in entries}


def document_problem(document):
    """Why a held-print record is not usable, or None when it is.

    A record has to say which document, which edition, how long it is and which copy, because those four are what
    let someone holding the print check the claim without the print being in this repository.
    """
    if not isinstance(document, dict):
        return ("is not a held-print record - it has to be an object with title, edition, pages and sha256, not "
                + ("a path" if isinstance(document, str) else type(document).__name__))
    missing = [field for field in DOCUMENT_FIELDS if field not in document]
    if missing:
        return "is missing " + ", ".join(missing)
    for field in ("title", "edition"):
        value = document[field]
        if not isinstance(value, str) or not value.strip():
            return "has no " + field
    pages = document["pages"]
    if not isinstance(pages, int) or isinstance(pages, bool) or pages <= 0:
        return "has no page count"
    sha = document["sha256"]
    if not isinstance(sha, str) or not re.fullmatch(r"[0-9a-f]{64}", sha):
        return "has no sha256 of the copy that was read (64 lowercase hex characters)"
    return None


def load_held_prints():
    """The manifest of prints this project holds, keyed by edition, and why it could not be read.

    The allowlist says which print a citation was read from; this file says whether that print exists, where the
    copy is, and the hash of the copy. Without it a document record is a self-attestation, which is how ten AISC
    360-16 entries came to name a 676-page file with a hash and no file.
    """
    try:
        data = json.loads(HELD_PRINTS.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return None, "no %s beside this guard: every document record is unbacked until the prints are listed" % HELD_PRINTS.name
    except (OSError, ValueError) as exc:
        return None, "%s could not be read (%s)" % (HELD_PRINTS.name, exc)
    prints = data.get("prints")
    if not isinstance(prints, list) or not prints:
        return None, "%s lists no prints" % HELD_PRINTS.name
    keyed = {}
    for print_ in prints:
        edition = print_.get("edition") if isinstance(print_, dict) else None
        if not isinstance(edition, str) or not edition.strip():
            return None, "%s has a line with no edition" % HELD_PRINTS.name
        keyed[edition] = print_
    return keyed, None


def held_print_problem(document, prints):
    """Why this document record is not backed by a print we hold, or None when it is."""
    edition = document["edition"]
    print_ = prints.get(edition)
    if print_ is None:
        return ("names edition '%s', which no line of %s backs: a record earns its year by pointing at a print, "
                "and a title, a page count and a hash for a file nobody has is not one" % (edition, HELD_PRINTS.name))
    recorded = document["sha256"]
    claimed = print_.get("sha256")
    if isinstance(claimed, str) and claimed and claimed != recorded:
        return ("carries sha256 %s for '%s' while %s records %s: the record has to name the copy that was read"
                % (recorded[:12], edition, HELD_PRINTS.name, claimed[:12]))
    path = print_.get("path")
    if isinstance(path, str) and path:
        copy = Path(path)
        if copy.is_file():
            actual = hashlib.sha256(copy.read_bytes()).hexdigest()
            if actual != recorded:
                return ("carries sha256 %s for '%s' but the copy at %s hashes to %s"
                        % (recorded[:12], edition, path, actual[:12]))
            print_["verified"] = True
    return None


def main(argv):
    root = None
    if "--root" in argv:
        i = argv.index("--root")
        if i + 1 >= len(argv):
            print("usage: --root takes the path of the repository to read")
            return 2
        root = argv[i + 1]
        del argv[i:i + 2]

    found, scanned, missing = collect(root)

    # Before any result is reported and before --write-allowlist may write: a tree that is not there,
    # and a scan that read no file, are the two silences this guard used to answer with a pass.
    if missing:
        for gone in missing:
            print("ROOT %s: no such directory - the scan would cover nothing there" % gone)
        return 1
    if scanned == 0:
        print("SCAN 0 file(s) under %s - a guard that read nothing is not a guard that found nothing"
              % ", ".join(str(d) for d in scan_dirs(root)))
        return 1
    printed = {}
    for path, hits in found.items():
        for _, fragment in hits:
            printed[(path, fragment)] = printed.get((path, fragment), 0) + 1

    allow = load_allowlist()
    entries = allow.get("entries", [])
    ceiling = allow.get("uncovered_ceiling", 0)
    listed = keyed(entries)
    total = sum(printed.values())
    uncovered = sum(1 for e in entries if not e.get("document"))

    if "--write-allowlist" in argv or "--ratchet" in argv:
        merged = []
        for (path, fragment), count in sorted(printed.items()):
            old = listed.get((path, fragment))
            merged.append({
                "file": path,
                "fragment": fragment,
                "count": count,
                "document": (old or {}).get("document"),
            })
        uncovered = sum(1 for e in merged if not e.get("document"))
        ALLOWLIST.write_text(
            json.dumps({"uncovered_ceiling": uncovered, "entries": merged}, indent=2, ensure_ascii=False) + "\n",
            encoding="utf-8")
        print(f"wrote {ALLOWLIST.name}: {total} strings in {len(found)} files, {len(merged)} entries, "
              f"{uncovered} uncovered; the ceiling is now {uncovered}")
        return 0

    problems = []
    for (path, fragment), count in sorted(printed.items()):
        entry = listed.get((path, fragment))
        where = [f"{path}:{line}: {fragment}" for line, f in found[path] if f == fragment]
        if entry is None:
            problems.append(f"UNLISTED {path}: '{fragment}' prints a code and an edition year and is not on the allowlist")
            problems.extend(f"       {w}" for w in where)
        elif count > entry.get("count", 0):
            problems.append(f"GREW     {path}: '{fragment}' prints {count} time(s), the allowlist says "
                            f"{entry.get('count', 0)}")
            problems.extend(f"       {w}" for w in where)

    # A document an entry names has to be a complete held-print record. The field exists so that a citation
    # earns its year by saying which print it was read from, and the codes are not in this repository - they are
    # copyrighted and the repository is public - so the record names the document and the copy instead of a path.
    # The guard checks that the record is whole; it cannot recompute the hash, because it has no copy. A record
    # missing a field is the same failure as a string written down: it would let an entry read as covered while
    # nothing says which print supports it.
    prints, manifest_problem = load_held_prints()
    if manifest_problem:
        problems.append("HELD PRINTS " + manifest_problem)

    for entry in entries:
        document = entry.get("document")
        if document is None:
            continue
        problem = document_problem(document)
        if problem:
            problems.append(
                f"DOCUMENT {entry.get('file')}: '{entry.get('fragment')}' {problem}: an entry earns its year by "
                f"naming the print it was read from")
            continue
        if prints is not None:
            backing = held_print_problem(document, prints)
            if backing:
                problems.append(
                    f"UNBACKED {entry.get('file')}: '{entry.get('fragment')}' {backing}")

    if uncovered > ceiling:
        problems.append(
            f"UNCOVERED {uncovered} entries have no document, the ceiling is {ceiling}: a new citation earns its year "
            f"by showing the print, and only a deliberate ratchet may raise this number")

    # Every run, pass or fail: the uncovered count and its ceiling, so the ratchet is visible to whoever reads the
    # CI log rather than only to whoever opens the allowlist. A number nobody sees is a number nobody tightens.
    uncovered_line = (f"uncovered citations: {uncovered} of a ceiling {ceiling} "
                      f"({len(entries)} entries, {total} strings in {len(found)} files)")
    if prints is not None:
        # Three states, not two, because they are three different claims: a hash recorded from a file somebody read,
        # a hash this guard recomputed from a copy it could reach, and a line with no hash at all. Folding the first
        # into the third would let a recorded-but-unreachable hash read like nothing was recorded, and folding it into
        # the second would let it read like the bytes had been checked here.
        verified = sum(1 for print_ in prints.values() if print_.get("verified"))
        recorded = sum(1 for print_ in prints.values()
                       if isinstance(print_.get("sha256"), str) and print_.get("sha256"))
        unreachable = len(prints) - verified
        uncovered_line += (f"\nheld prints: {len(prints)} listed, {recorded} recorded, {verified} hashed and checked here, "
                           f"{unreachable} with no copy reachable from this tree"
                           + (f", {len(prints) - recorded} with no hash at all" if len(prints) - recorded else ""))

    if problems:
        print("Printed edition year guard: FAILED")
        print("\n".join(problems))
        print(uncovered_line)
        return 1

    burned = ceiling - uncovered
    note = f"; {burned} covered since the last ratchet, ratchet the ceiling when the batch lands" if burned > 0 else ""
    print(f"Printed edition year guard: OK - {total} strings in {len(found)} files, all on the allowlist{note}.")
    print(uncovered_line)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
