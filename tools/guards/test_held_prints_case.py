#!/usr/bin/env python3
"""A document record has to point at a print somebody holds, not at a title and a hash.

The guard checked that a record was complete - title, edition, page count, sha256 - and that was all. Ten AISC
360-16 entries passed it while naming a 676-page file with a hash that no copy in any workspace had, because a
complete-looking record and a backed record were the same thing to the check. This case pins the difference:

  1. A complete record for an edition the manifest does not list is refused, which is the AISC case.
  2. A record whose hash disagrees with the manifest's copy is refused.
  3. A record whose edition the manifest lists, with the manifest's own hash, is accepted.

Run: python3 tools/guards/test_held_prints_case.py
"""
import importlib.util
import pathlib
import sys

HERE = pathlib.Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("no_printed_edition_year", HERE / "no_printed_edition_year.py")
guard = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)

prints, problem = guard.load_held_prints()
assert problem is None, "the manifest has to be readable: " + str(problem)

# 1. Complete but unbacked: the record the AISC entries carried.
aisc = {
    "title": "AISC 360-16 Specification for Structural Steel Buildings",
    "edition": "AISC 360-16",
    "pages": 676,
    "sha256": "8" * 64,
}
assert guard.document_problem(aisc) is None, "the record is complete; completeness is what it was failing on"
refusal = guard.held_print_problem(aisc, prints)
assert refusal, "a record for an edition no print backs must be refused"
assert "AISC 360-16" in refusal, refusal

# 2. The right edition, the wrong copy.
edition, print_ = sorted(prints.items())[0]
wrong = {"title": print_["title"], "edition": edition, "pages": print_["pages"], "sha256": "a" * 64}
assert guard.held_print_problem(wrong, prints), "a hash that disagrees with the manifest's copy must be refused"

# 3. The right edition and the manifest's own hash.
right = {"title": print_["title"], "edition": edition, "pages": print_["pages"], "sha256": print_["sha256"]}
assert guard.held_print_problem(right, prints) is None, "the manifest's own record has to be accepted"

# 4. A record naming an edition the manifest lists but a different document is not silently accepted either:
#    the manifest is keyed by edition, and a record has to carry the manifest's copy of it.
print("held-prints case test: OK")
