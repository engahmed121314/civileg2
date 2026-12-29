#!/usr/bin/env python3
"""The close-carrier guard's own test: it has to fail a promise and pass a proof.

Both directions, because a guard that only ever runs green proves nothing. No network: the two functions
this exercises take data, not a repository, so the cases are literals.

What is pinned:
  a close citing a carrier that never merged is a FAIL;
  a close citing a carrier that merged BEFORE the close is clean;
  a close citing a carrier that merged AFTER the close is LATE, not FAIL - the claim stands today and the
  timeline is what was wrong;
  a close citing a commit sha is not a carrier claim at all and is skipped - ancestry is checkable, a
  promise is not;
  a close with no claim is skipped;
  a bare number after the phrase is a carrier, which is the shape #700 used ("carried by 703 now");
  a number that merely appears in the prose is not.

Run: python tools/guards/test_close_carrier_case.py
"""
import importlib.util
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("close_carrier", HERE / "close_carrier.py")
guard = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)

CASES = []


def case(name, closes, carriers, expect):
    CASES.append((name, closes, carriers, expect))


case(
    "a close resting on a carrier that never merged fails",
    [{"number": 668, "closed_at": "2026-12-11T08:46:22Z",
      "claim": "Carried by #822, whose branch contains this commit history"}],
    {822: None},
    [{"pr": 668, "carrier": 822, "state": "FAIL"}],
)

case(
    "a close citing a carrier that merged before it is clean",
    [{"number": 1400, "closed_at": "2026-12-20T10:00:00Z", "claim": "Carried by #1470"}],
    {1470: "2026-12-19T09:00:00Z"},
    [],
)

case(
    "a close made before its carrier merged is LATE, not FAIL",
    [{"number": 668, "closed_at": "2026-12-11T08:46:22Z", "claim": "Carried by #822"}],
    {822: "2026-12-19T09:52:16Z"},
    [{"pr": 668, "carrier": 822, "state": "LATE"}],
)

case(
    "a commit sha is not a carrier claim",
    [{"number": 21, "closed_at": "2026-12-11T00:00:00Z",
      "claim": "carried by 50f6b0cb6b3c1f8d2a28a41818ec088e60221ef7 (chore(deps): bump hilt)"}],
    {},
    [],
)

case("a close with no claim is skipped", [{"number": 5, "closed_at": "2026-12-11T00:00:00Z", "claim": "superseded"}], {}, [])

case(
    "a bare number after the phrase is a carrier",
    [{"number": 700, "closed_at": "2026-12-11T00:00:00Z", "claim": "carried by 703 now"}],
    {703: None},
    [{"pr": 700, "carrier": 703, "state": "FAIL"}],
)

case(
    "a number that merely appears in the prose is not a carrier",
    [{"number": 900, "closed_at": "2026-12-11T00:00:00Z",
      "claim": "Closed after 15 checks; the 22 files were reviewed"}],
    {},
    [],
)


def main():
    failures = 0
    for name, closes, carriers, expect in CASES:
        got = guard.violations(closes, carriers)
        if got != expect:
            failures += 1
            print(f"FAIL  {name}\n        expected {expect}\n        got      {got}")
        else:
            print(f"ok    {name}")
    if failures:
        print(f"close carrier case: {failures} of {len(CASES)} failed")
        return 1
    print(f"close carrier case: all {len(CASES)} cases as expected")
    return 0


if __name__ == "__main__":
    sys.exit(main())
