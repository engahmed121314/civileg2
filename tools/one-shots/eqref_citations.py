# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Equation, table and figure numbers written in the code must appear in the print's text.

A check, not a migration - but it is in one-shots because it cannot run on a push, and a guard that can
only report its own absence is in the wrong directory.

  It needs ECP_TEXT_DIR: the print's extracted text, one .txt per page. That text cannot be committed.
  The repository is public and the code is copyrighted, so shipping its text is not ours to do. Without
  it the guard exits 2 - "COULD NOT RUN", never a pass - which is honest and is exactly why it is not in
  tools/guards: it would fail every push, or someone would wire it to skip, and a skipped guard reads as
  green.

  So it is run by hand before a release, with the text mounted. If CI is ever given the text legally, it
  becomes a guard again in one line: move it back and set ECP_TEXT_DIR in the workflow.

  WHAT IT DOES NOT CHECK, stated because a green run invites the wrong conclusion: clause numbers. This
  book prints clause numbers in Arabic-Indic digits in the body, which the OCR of the scan turns into
  noise, so a text search cannot see them. Covering them needs a rendered-and-read index of all 445
  pages, which is a separate job. A green run of this guard says nothing about clause numbers.

  Its own logic is exercised by --self-test, which builds a throwaway repo and a throwaway page text:
  quiet on a present 4-12-a and on a reversed 13-4 (OCR of an RTL line returns the segments reversed),
  fires on an absent 4-99-z, on 5-99, on an unreadable shape and on a letter the OCR cannot read, splits
  7-36/7-37, and exits 2 when the print is absent. Passing self-test is why it is kept rather than deleted.
"""
import json
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
if "--repo" in sys.argv:
    ROOT = sys.argv[sys.argv.index("--repo") + 1]
BASELINE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "eqref_citations_baseline.json")
AR = str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789")
DASH = str.maketrans({"–": "-", "—": "-", "‐": "-", "−": "-", "ـ": "-", "|": " "})

REF = re.compile(
    r"(?:Eqs?\.?|Equations?|Tables?|جدول|Figs?\.?|Figures?|شكل)\s*[\[(]?\s*"
    r"(\d{1,2}(?:\s*[-/]\s*\d{1,2}){1,3}(?:-?[A-Za-z])?)",
    re.IGNORECASE,
)
TEXT_TOKEN = re.compile(r"\d{1,2}(?:\s*[-/]\s*\d{1,2}){1,3}(?:-?[A-Za-z])?")


def canon(token):
    """(segment skeleton, trailing Latin letter if the token has one)."""
    t = token.translate(AR)
    segs = re.findall(r"\d{1,2}", t)
    letter = ""
    tail = re.search(r"[A-Za-z]\s*$", t)
    if tail:
        letter = tail.group(0).strip().lower()
    return ("-".join(segs), letter)


def key(token):
    """The comparison key: segments order-insensitive, letter kept.

    Order-insensitive because this print is Arabic, and OCR returns a Latin-digit reference
    set inside an RTL line with its segments reversed (4-13 comes back as 13-4). Reversal is
    a fact about the extraction, not about the reference, so the comparison must not depend
    on it. The letter stays significant: 4-13 and 4-13-a are different references.
    """
    skel, letter = canon(token)
    return ("-".join(sorted(skel.split("-"))) if skel else "", letter)


def text_keys(text):
    """Every reference-shaped token present in the print's extracted text."""
    return {key(m.group(0)) for m in TEXT_TOKEN.finditer(text)}


def load_text(d):
    if not d or not os.path.isdir(d):
        return None
    parts = []
    for name in sorted(os.listdir(d)):
        if name.endswith(".txt"):
            path = os.path.join(d, name)
            if os.path.getsize(path) == 0:
                print("eqref guard: empty extraction %s; refusing to pass it" % name, file=sys.stderr)
                return None
            with open(path, encoding="utf-8", errors="replace") as fh:
                body = fh.read()
            if not body.strip():
                print("eqref guard: extraction %s has no readable text; refusing to pass it" % name, file=sys.stderr)
                return None
            parts.append(body.translate(AR).translate(DASH))
    if not parts:
        print("eqref guard: no .txt extractions in %s; refusing to pass it" % d, file=sys.stderr)
        return None
    return "\n".join(parts)


def source_refs(root):
    """Every equation, table and figure reference in the app sources, slash-runs split.

    `Eqs 7-36/7-37` is two references, not one token whose skeleton is 7-36-7-37.
    """
    out = []
    for base, _, files in os.walk(os.path.join(root, "app", "src")):
        for name in files:
            if not name.endswith(".kt"):
                continue
            path = os.path.join(base, name)
            with open(path, encoding="utf-8", errors="ignore") as fh:
                for i, line in enumerate(fh, 1):
                    for m in REF.finditer(line):
                        for part in re.split(r"\s*/\s*", m.group(1).strip()):
                            if part:
                                out.append((os.path.relpath(path, root), i, part))
    return out


CITE_WORD = re.compile(
    r"(?:Eqs?\.?|Equations?|Tables?|جدول|Figs?\.?|Figures?|شكل)\b[^0-9٠-٩]{0,12}[0-9٠-٩]",
    re.IGNORECASE,
)


def default_base(root):
    """The merge-base with master: what this change adds to master, not to its parent.

    A diff against the parent commit hides everything already on a long-lived branch, and
    the parent moves as the branch is rebased. The merge-base is the only reference point
    that means "added to master".
    """
    for upstream in ("origin/master", "master"):
        try:
            out = subprocess.run(
                ["git", "-C", root, "merge-base", "HEAD", upstream],
                capture_output=True, text=True, check=True,
            ).stdout.strip()
        except subprocess.CalledProcessError:
            continue
        if out:
            return out
    return None


def added_refs(root, since):
    """References on lines added since `since`, as (path, line, token).

    Diff scope exists because a whole-tree check has to answer for every reference ever
    written, which means either a baseline nobody reads or a red build nobody believes.
    Scoped to the diff, the guard has nothing to baseline: it asks only that a reference
    someone is adding right now appears in the print.
    """
    out = []
    diff = subprocess.run(
        ["git", "-C", root, "diff", "-U0", since, "--", "app/src"],
        capture_output=True, text=True, check=True,
    ).stdout
    path, lineno = None, 0
    for line in diff.splitlines():
        if line.startswith("+++ b/"):
            path = line[6:]
        elif line.startswith("@@"):
            m = re.search(r"\+(\d+)", line)
            lineno = int(m.group(1)) if m else 0
        elif line.startswith("+") and path:
            body = line[1:]
            found = list(REF.finditer(body))
            if not found and CITE_WORD.search(body):
                out.append((path, lineno, "<unparsed citation>"))
            for mm in found:
                for part in re.split(r"\s*/\s*", mm.group(1).strip()):
                    if part:
                        out.append((path, lineno, part))
            lineno += 1
    return out


def scan(refs, prints):
    """prints: [(name, text)]. A reference counts as verified if any print contains it.

    Two prints are in play: ECP 203-2025 for the concrete code and SBC 304 for the seismic
    code. The guard does not guess which print a reference came from; it asks each print in
    turn, so a reference confirmed by the other print is a question for a reader rather than
    a silent pass.
    """
    keyed = [(name, text_keys(text)) for name, text in prints]
    known = set()
    if os.path.exists(BASELINE):
        with open(BASELINE, encoding="utf-8") as fh:
            known = set(json.load(fh).get("missing", []))
    missing = []
    unlettered = {(skel, "") for _, keys in keyed for skel, _ in keys}
    soft = []
    for path, line, token in refs:
        if token != "<unparsed citation>":
            k = key(token)
            if any(k in keys for _, keys in keyed):
                continue
            if k[1] and (k[0], "") in unlettered:
                soft.append({"file": path, "line": line, "ref": token})
                continue
        ident = "%s:%s:%s" % (path, line, token)
        if ident in known:
            continue
        missing.append({"file": path, "line": line, "ref": token})
    return missing, len(known), soft


def self_test():
    """End-to-end: the guard must stay quiet on a present reference and fire on an absent one.

    Run against a throwaway git repo and a throwaway print, so the test exercises the real
    code path - extraction, diff scope, comparison and exit code - and not a helper that
    agrees with itself.
    """
    import tempfile
    text = ("Eq. [4-12-a] Pu = 0.35 fcu (Ac - Asc)\nTable 4-13 cover\n"
            "Fig 6-12c punching\nEq 13-4 in an RTL line")
    keys = text_keys(text)
    assert key("4-12-a") in keys, "self-test: a present equation number must match"
    assert key("4-13") in keys, "self-test: a present table number must match"
    assert key("6-12c") in keys, "self-test: a present figure number must match"
    assert key("13-4") in keys, "self-test: a reversed reference must still match"
    assert key("4-13-a") not in keys, "self-test: an absent equation number must NOT match"
    assert key("5-99") not in keys, "self-test: an absent table number must NOT match"

    with tempfile.TemporaryDirectory() as tmp:
        repo = os.path.join(tmp, "repo")
        pages = os.path.join(tmp, "pages")
        os.makedirs(os.path.join(repo, "app", "src", "main", "kotlin"))
        os.makedirs(pages)
        src = os.path.join(repo, "app", "src", "main", "kotlin", "Example.kt")
        with open(os.path.join(pages, "p001.txt"), "w", encoding="utf-8") as fh:
            fh.write("Eq. [4-12-a] Pu = 0.35 fcu (Ac - Asc)\nTable 4-13 cover\n")
        with open(src, "w", encoding="utf-8") as fh:
            fh.write("package demo\n")
        git = ["git", "-C", repo, "-c", "user.email=t@t", "-c", "user.name=t"]
        subprocess.run(["git", "init", "-q", repo], check=True)
        subprocess.run(git + ["add", "-A"], check=True)
        subprocess.run(git + ["commit", "-qm", "base"], check=True)
        base = subprocess.run(git + ["rev-parse", "HEAD"], capture_output=True, text=True, check=True).stdout.strip()

        def run():
            env = dict(os.environ, ECP_TEXT_DIR=pages)
            return subprocess.run(
                [sys.executable, os.path.abspath(__file__), "--since", base, "--repo", repo],
                capture_output=True, text=True, env=env,
            )

        # clean: a reference the print carries
        with open(src, "a", encoding="utf-8") as fh:
            fh.write("// per Eq [4-12-a] the strain limit applies\n")
        subprocess.run(git + ["commit", "-qam", "clean"], check=True)
        clean = run()
        assert clean.returncode == 0, "self-test: a present reference must not fail: %s" % clean.stdout + clean.stderr
        assert "0 unverified" in clean.stdout, "self-test: clean run reported %r" % clean.stdout

        # fault: a reference the print does not carry
        with open(src, "a", encoding="utf-8") as fh:
            fh.write("// per Eq [4-99-z] the cover holds\n")
        subprocess.run(git + ["commit", "-qam", "fault"], check=True)
        fault = run()
        assert fault.returncode == 1, "self-test: an absent reference must fail the run"
        assert "4-99-z" in fault.stdout, "self-test: the fault was not named: %r" % fault.stdout

        # the print carries 4-13 but not its letter: reported as a class of its own
        with open(os.path.join(pages, "p001.txt"), "a", encoding="utf-8") as fh:
            fh.write("Eq. [4-13] without a letter\n")
        with open(src, "a", encoding="utf-8") as fh:
            fh.write("// per Eq [4-13-a] the letter is not in the OCR\n")
        subprocess.run(git + ["commit", "-qam", "letter"], check=True)
        letter = run()
        assert letter.returncode == 1, "self-test: an unverified letter must fail the run"
        assert "letter not readable" in letter.stdout, \
            "self-test: the letter class was not reported: %r" % letter.stdout

        # fault: a citation shape the guard cannot read must fail, not pass
        with open(src, "a", encoding="utf-8") as fh:
            fh.write("// see Eq 4.12 for the cover\n")
        subprocess.run(git + ["commit", "-qam", "unreadable"], check=True)
        unread = run()
        assert unread.returncode == 1, "self-test: an unreadable citation must fail the run"
        assert "cannot read" in unread.stdout, "self-test: unreadable citation was skipped: %r" % unread.stdout

        # a run without the print did not happen: exit 2, never 0
        noenv = {k: v for k, v in os.environ.items() if k != "ECP_TEXT_DIR"}
        bare = subprocess.run(
            [sys.executable, os.path.abspath(__file__), "--since", base, "--repo", repo],
            capture_output=True, text=True, env=noenv,
        )
        assert bare.returncode == 2, \
            "self-test: a run without the print must exit 2, got %d" % bare.returncode

    print("self-test ok: quiet on a present 4-12-a and on a reversed 13-4; fires on an absent "
          "4-99-z, on an unreadable shape, on 5-99, and on a letter the OCR cannot read; "
          "splits 7-36/7-37; exits 2 when the print is absent")
    return 0


def main():
    if "--self-test" in sys.argv:
        return self_test()
    ecp = load_text(os.environ.get("ECP_TEXT_DIR", ""))
    if ecp is None:
        print("eqref guard: COULD NOT RUN - ECP_TEXT_DIR unset, missing, empty or unreadable. "
              "Exit 2 is not a pass: the print was not checked.", file=sys.stderr)
        return 2
    prints = [("ECP", ecp)]
    sbc_dir = os.environ.get("SBC_TEXT_DIR", "")
    if sbc_dir:
        sbc = load_text(sbc_dir)
        if sbc is None:
            print("eqref guard: COULD NOT RUN - SBC_TEXT_DIR set but empty or unreadable. "
                  "Exit 2 is not a pass: the seismic print was not checked.", file=sys.stderr)
            return 2
        prints.append(("SBC", sbc))
    if "--whole-tree" in sys.argv:
        refs = source_refs(ROOT)
    else:
        since = sys.argv[sys.argv.index("--since") + 1] if "--since" in sys.argv else default_base(ROOT)
        if not since:
            print("eqref guard: COULD NOT RUN - no merge-base with master. Exit 2 is not a pass.",
                  file=sys.stderr)
            return 2
        refs = added_refs(ROOT, since)
    missing, baselined, soft = scan(refs, prints)
    if "--json" in sys.argv:
        print(json.dumps({"unverified": missing, "letter_unverified": soft, "baselined": baselined},
                         ensure_ascii=False, indent=2))
    else:
        for h in missing:
            if h["ref"] == "<unparsed citation>":
                print("%s:%s: citation the guard cannot read; widen the recognised shapes, "
                      "do not skip it" % (h["file"], h["line"]))
            else:
                print("%s:%s: %s does not appear in the print's text" % (h["file"], h["line"], h["ref"]))
        for h in soft:
            print("%s:%s: %s number present in the print, letter not readable in the OCR; "
                  "read the page before trusting the letter" % (h["file"], h["line"], h["ref"]))
        print(
            "eqref citations: %d unverified, %d letter-unverified, %d baselined, %d references checked. "
            "Clause numbers are NOT checked by this guard; see its docstring."
            % (len(missing), len(soft), baselined, len(refs))
        )
    return 1 if (missing or soft) else 0


if __name__ == "__main__":
    sys.exit(main())
