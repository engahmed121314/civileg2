#!/usr/bin/env python3
"""Artifact invariants for the instrumentation sample frames.

The device frames are the only evidence that a page's result and its BOQ
actually rendered. Three rules keep that evidence honest, and all of them are
checked against the files the run produced, never against what the suite
intended:

  1. No two frames of one case may be byte-identical. The suite shoots the form
     as <case>-viewall, then the results card as <case>-results and the BOQ as
     <case>-boq. A frame that repeats another frame of the same case shows
     something it does not claim: the card was not reached and the previous
     viewport was shot again.

  2. A case with no results frame, or no BOQ frame, must carry a note naming the
     frame that is missing and why (<case>-results-note.txt,
     <case>-boq-note.txt). The note must not be empty.

  3. A note and a frame of the same kind must never coexist. A note says the
     card was not found; a frame beside it says the opposite. The note is the
     suite's own statement that the card was missed, so a frame under it is the
     form shot again, even when its bytes differ from the viewall because the
     page had scrolled.

A frame is genuine when it exists, carries no note and repeats no other frame of
its case. Everything else is a fallback. The counts below are computed from the
files, so the number of pages that rendered is never assembled by hand.

Exit 0 when the artifact satisfies the rules and 1 when it does not. When the
sample root is absent nothing was produced to check - the run's own failure
carries that - so this exits 0 with a warning.

Usage:
  check-sample-artifacts.py --root app/build/drawing-samples [--report out.json]
  check-sample-artifacts.py --self-test
"""

import argparse
import hashlib
import json
import os
import sys
import tempfile
from collections import defaultdict

KINDS = ("viewall", "results", "boq")


def md5(path):
    digest = hashlib.md5()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def scan(root):
    """Return {(dir, case): {kind: path}} for frames and for notes."""
    frames = defaultdict(dict)
    notes = defaultdict(dict)
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames.sort()
        for name in sorted(filenames):
            stem, ext = os.path.splitext(name)
            ext = ext.lower()
            if ext == ".png":
                for kind in KINDS:
                    suffix = "-" + kind
                    if stem.endswith(suffix):
                        frames[(dirpath, stem[: -len(suffix)])][kind] = os.path.join(dirpath, name)
                        break
            elif ext == ".txt" and stem.endswith("-note"):
                base = stem[: -len("-note")]
                for kind in KINDS:
                    if base.endswith("-" + kind):
                        notes[(dirpath, base[: -len(kind) - 1])][kind] = os.path.join(dirpath, name)
                        break
    return frames, notes


def check(root):
    frames, notes = scan(root)
    cases = sorted(set(frames) | set(notes))
    problems = []
    counts = defaultdict(int)
    partition = defaultdict(list)

    for key in cases:
        directory, case = key
        label = os.path.join(os.path.basename(directory) or ".", case)
        hashes = {kind: md5(path) for kind, path in frames[key].items()}

        # Rule 1: no two frames of one case may be byte-identical.
        first_seen = {}
        duplicated = set()
        for kind in KINDS:
            if kind not in hashes:
                continue
            if hashes[kind] in first_seen:
                # The later frame of the pair is the one that shows a viewport it
                # does not claim; the earlier one keeps its meaning.
                duplicated.add(kind)
                problems.append(
                    "duplicate-frame: %s - the %s frame is byte-identical to the %s frame "
                    "(md5 %s), so it shows a viewport it does not claim"
                    % (label, kind, first_seen[hashes[kind]], hashes[kind])
                )
            else:
                first_seen[hashes[kind]] = kind

        note_text = {}
        for kind in ("results", "boq"):
            path = notes[key].get(kind)
            note_text[kind] = ""
            if path:
                with open(path, "r", errors="replace") as handle:
                    note_text[kind] = handle.read().strip()

        for kind in ("results", "boq"):
            present = kind in hashes
            noted = kind in notes[key]
            # Rule 2: a missing frame needs a note, and the note needs words.
            if not present:
                if not noted:
                    problems.append(
                        "missing-frame-no-note: %s - no %s frame and no %s-note.txt saying why"
                        % (label, kind, kind)
                    )
                elif not note_text[kind]:
                    problems.append(
                        "empty-note: %s - %s-note.txt is empty, so it names nothing" % (label, kind)
                    )
            # Rule 3: a note and a frame of the same kind contradict each other.
            elif noted:
                problems.append(
                    "note-with-frame: %s - %s-note.txt says the card was not found, but a %s "
                    "frame is there (md5 %s): a fallback must produce no frame"
                    % (label, kind, kind, hashes[kind])
                )

        genuine = {}
        for kind in KINDS:
            if kind not in hashes:
                genuine[kind] = False
                continue
            genuine[kind] = not notes[key].get(kind) and kind not in duplicated
            counts[kind + "_frames"] += 1
            counts[kind + "_genuine"] += 1 if genuine[kind] else 0

        counts["cases"] += 1
        if genuine["results"] and genuine["boq"]:
            partition["both"].append(label)
        elif genuine["boq"]:
            partition["boq_only"].append(label)
        elif genuine["results"]:
            partition["res_only"].append(label)
        else:
            partition["neither"].append(label)

    return {
        "root": os.path.abspath(root),
        "cases": counts["cases"],
        "frames": {
            kind: {
                "frames": counts[kind + "_frames"],
                "genuine": counts[kind + "_genuine"],
                "fallback": counts[kind + "_frames"] - counts[kind + "_genuine"],
            }
            for kind in KINDS
        },
        "positions": {name: len(items) for name, items in sorted(partition.items())},
        "positions_detail": {name: items for name, items in sorted(partition.items())},
        "violations": problems,
    }


def print_report(report, stream=sys.stdout):
    frames = report["frames"]
    positions = report["positions"]
    total_frames = frames["results"]["frames"] + frames["boq"]["frames"]
    genuine = frames["results"]["genuine"] + frames["boq"]["genuine"]
    stream.write(
        "%d cases, %d results frames (%d genuine), %d BOQ frames (%d genuine), "
        "%d of %d frames genuine\n"
        % (
            report["cases"],
            frames["results"]["frames"],
            frames["results"]["genuine"],
            frames["boq"]["frames"],
            frames["boq"]["genuine"],
            genuine,
            total_frames,
        )
    )
    stream.write(
        "positions: %d both, %d BOQ only, %d results only, %d neither\n"
        % (
            positions.get("both", 0),
            positions.get("boq_only", 0),
            positions.get("res_only", 0),
            positions.get("neither", 0),
        )
    )
    for problem in report["violations"]:
        stream.write("FAIL %s\n" % problem)
    if report["violations"]:
        stream.write("%d violation(s)\n" % len(report["violations"]))
    else:
        stream.write("artifact invariants hold\n")


def write_summary(report):
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if not path:
        return
    frames = report["frames"]
    positions = report["positions"]
    lines = [
        "## Sample artifact invariants",
        "",
        "| frame | frames | genuine | fallback |",
        "|---|---|---|---|",
    ]
    for kind in KINDS:
        lines.append(
            "| %s | %d | %d | %d |"
            % (kind, frames[kind]["frames"], frames[kind]["genuine"], frames[kind]["fallback"])
        )
    lines += [
        "",
        "Positions: %d with both, %d with the BOQ only, %d with the result only, "
        "%d with neither."
        % (
            positions.get("both", 0),
            positions.get("boq_only", 0),
            positions.get("res_only", 0),
            positions.get("neither", 0),
        ),
        "",
    ]
    if report["violations"]:
        lines.append("### Violations")
        lines.append("")
        for problem in report["violations"]:
            lines.append("- `%s`" % problem)
    else:
        lines.append("All three rules hold: no case repeats a frame, every missing frame is noted, and no note sits beside a frame.")
    with open(path, "a") as handle:
        handle.write("\n".join(lines) + "\n")


def self_test():
    """Build a fixture that breaks each rule and assert the checker catches it."""
    with tempfile.TemporaryDirectory() as root:
        def frame(page, case, kind, payload):
            directory = os.path.join(root, page)
            os.makedirs(directory, exist_ok=True)
            with open(os.path.join(directory, "%s-%s.png" % (case, kind)), "wb") as handle:
                handle.write(payload)

        def note(page, case, kind, text):
            directory = os.path.join(root, page)
            os.makedirs(directory, exist_ok=True)
            with open(os.path.join(directory, "%s-%s-note.txt" % (case, kind)), "w") as handle:
                handle.write(text)

        # 1: satisfies every rule.
        frame("ok", "1", "viewall", b"form")
        frame("ok", "1", "results", b"result")
        frame("ok", "1", "boq", b"boq")
        # 2: the results frame repeats the form.
        frame("dup", "2", "viewall", b"form")
        frame("dup", "2", "results", b"form")
        frame("dup", "2", "boq", b"boq")
        # 3: no results frame and no BOQ frame, and no notes.
        frame("bare", "3", "viewall", b"form")
        # 4: both missing, both noted: allowed.
        frame("noted", "4", "viewall", b"form")
        note("noted", "4", "results", "the results card never rendered: the engine returned no rows")
        note("noted", "4", "boq", "no BOQ was produced for this case")
        # 5: a note with no words in it.
        frame("empty", "5", "viewall", b"form")
        note("empty", "5", "results", "   ")
        note("empty", "5", "boq", "no BOQ was produced for this case")
        # 6: a note beside a frame that is there, which is the contradiction.
        frame("liar", "6", "viewall", b"form")
        frame("liar", "6", "results", b"result")
        frame("liar", "6", "boq", b"boq")
        note("liar", "6", "results", "card not found")

        report = check(root)
        found = sorted(problem.split(":")[0] for problem in report["violations"])
        expected = [
            "duplicate-frame",
            "empty-note",
            "missing-frame-no-note",
            "missing-frame-no-note",
            "note-with-frame",
        ]
        if found != expected:
            print("SELF-TEST FAILED\n  expected %s\n  found    %s" % (expected, found))
            return 1
        if report["positions"] != {"both": 1, "boq_only": 2, "neither": 3}:
            print("SELF-TEST FAILED: positions %s" % report["positions"])
            return 1
        if report["frames"]["results"]["fallback"] != 2 or report["frames"]["boq"]["fallback"] != 0:
            print("SELF-TEST FAILED: frames %s" % report["frames"])
            return 1
        print("self-test passed: %d violations, %s" % (len(found), report["positions"]))
        return 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", help="sample root, for example app/build/drawing-samples")
    parser.add_argument("--report", help="write the machine-readable report here")
    parser.add_argument("--self-test", action="store_true", help="check the checker")
    args = parser.parse_args()

    if args.self_test:
        return self_test()
    if not args.root:
        parser.error("--root is required unless --self-test is given")
    if not os.path.isdir(args.root):
        print("::warning::no sample root at %s: nothing was produced to check" % args.root)
        return 0

    report = check(args.root)
    print_report(report)
    if args.report:
        os.makedirs(os.path.dirname(os.path.abspath(args.report)), exist_ok=True)
        with open(args.report, "w") as handle:
            json.dump(report, handle, indent=2, sort_keys=True)
    write_summary(report)
    return 1 if report["violations"] else 0


if __name__ == "__main__":
    sys.exit(main())
