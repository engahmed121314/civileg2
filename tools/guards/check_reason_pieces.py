#!/usr/bin/env python3
"""Count the safety checks whose reason has no parts to word it from.

`DesignSafetyCheck.reason` is an English sentence, and the safety card prints it under a localized label. The card
assembles the Arabic from `CheckReasonPieces` when a producer fills it in, and says the reason is not worded yet when
it does not. This guard is the burn-down: the number of producers without pieces may only go down.

A producer is counted when it builds a `DesignSafetyCheck` with a non-empty `reason = "..."` and no `reasonPieces`.

Usage:
    python3 tools/guards/check_reason_pieces.py            # check against the baseline
    python3 tools/guards/check_reason_pieces.py --write-baseline
"""
import json
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SRC = os.path.join(ROOT, "app", "src", "main", "java")
BASELINE = os.path.join(os.path.dirname(__file__), "check_reason_pieces_baseline.json")


def call_spans(src, name):
    """Every `name(` call in src, as (line, text inside the parentheses)."""
    out = []
    for match in re.finditer(re.escape(name) + r"\s*\(", src):
        start = match.end()
        depth = 1
        i = start
        while i < len(src) and depth:
            if src[i] == "(":
                depth += 1
            elif src[i] == ")":
                depth -= 1
            i += 1
        out.append((src[: match.start()].count("\n") + 1, src[start : i - 1]))
    return out


def producers_without_pieces():
    found = []
    for dirpath, _, files in os.walk(SRC):
        for name in files:
            if not name.endswith(".kt"):
                continue
            path = os.path.join(dirpath, name)
            with open(path, encoding="utf-8") as handle:
                src = handle.read()
            if "DesignSafetyCheck(" not in src:
                continue
            for line, body in call_spans(src, "DesignSafetyCheck"):
                # A producer is any construction that passes a reason at all - a literal, a template, or a variable
                # the engine built earlier. `reason = null` is not a producer: there is no sentence to word.
                if not re.search(r"reason\s*=", body):
                    continue
                if re.search(r"reason\s*=\s*null", body):
                    continue
                if "reasonPieces" in body:
                    continue
                found.append((os.path.relpath(path, ROOT), line))
    return sorted(found)


def main():
    found = producers_without_pieces()
    if "--write-baseline" in sys.argv:
        with open(BASELINE, "w", encoding="utf-8") as handle:
            json.dump({"producers_without_pieces": len(found)}, handle, indent=2)
            handle.write("\n")
        print(f"baseline written: {len(found)} producers without pieces")
        return 0

    with open(BASELINE, encoding="utf-8") as handle:
        baseline = json.load(handle)["producers_without_pieces"]

    for path, line in found:
        print(f"  no pieces: {path}:{line}")
    print(f"safety check reasons: {len(found)} producer(s) without pieces, baseline {baseline}")
    if len(found) > baseline:
        print("FAIL: a new check reason was written without parts to word it from")
        return 1
    if len(found) < baseline:
        print("BURN-DOWN: fewer than the baseline - ratchet it with --write-baseline")
    return 0


if __name__ == "__main__":
    sys.exit(main())
