#!/usr/bin/env python3
"""Report a pull request closed against a carrier that never merged.

The defect this exists for: a close comment saying "carried by #822" was counted as proof the work had
landed. #822 was still open when the close was made, and it was closed unmerged eight days later. Nothing
re-derived the closes made against it, so 35 pull requests read as carried and none of their work was on
master.

What it checks: every closed, unmerged pull request whose closing comment names a carrier - `carried by
#N`, or a bare `carried by N` - is a violation unless that carrier's `merged_at` is set. A close that
names a commit sha instead of a pull request is not this check's business: a sha can be tested for
ancestry, a promise cannot.

What it cannot see: whether the carrier, once merged, actually contained the close's change. That is a
content comparison against master's tree, and it is a different check. This one only refuses the claim.

Two states, and the difference matters:
  FAIL   the named carrier is not merged, now - the close is resting on a promise.
  LATE   the carrier merged after the close was made - the claim stands today, but it was made early, and
         a reviewer reading the timeline sees a close that preceded its proof.

Run against the GitHub API, which is the only place `merged_at` exists:

    GITHUB_TOKEN=... python3 tools/guards/close_carrier.py --repo owner/name --since 2026-12-01

The token needs `pull_requests: read` and `issues: read`. Without a token the script exits 2 rather than
guessing, because an unauthenticated run would report every close as unverifiable and a check that cannot
verify is worse than one that does not run.

Its own test, which needs no network, is tools/guards/test_close_carrier_case.py.
"""
import argparse
import json
import os
import re
import sys
import urllib.error
import urllib.request
from concurrent import futures

API = "https://api.github.com"

# "carried by #822", "Carried by #976, whose branch contains this commit history", "carried by 703 now".
# A bare number is accepted only directly after the phrase, so prose that mentions other numbers is not
# mistaken for a carrier.
CLAIM = re.compile(r"carried\s+by\s+#?(\d{1,5})\b", re.I)
SHA = re.compile(r"\b[0-9a-f]{7,40}\b", re.I)


def carriers_in(text):
    """The pull-request numbers a closing comment names as its carrier.

    A comment that names a commit sha and no pull request returns an empty list: ancestry is checkable
    and this check does not apply to it.
    """
    if not text:
        return []
    out = []
    for m in CLAIM.finditer(text):
        start = max(0, m.start() - 40)
        window = text[start:m.start()]
        # "carried by 50f6b0cb6b3c..." is a sha, not a number: the phrase is followed by hex, and the
        # regex above would have matched the leading digits of it.
        if SHA.fullmatch(m.group(1)) or len(m.group(1)) > 5:
            continue
        if re.search(r"#?$", window) is None:
            continue
        out.append(int(m.group(1)))
    return out


def violations(closes, carriers):
    """The closes that rest on a carrier which had not merged when the close was made, or has not since.

    closes   - [{number, closed_at, claim}] where claim is the closing comment's text
    carriers - {number: merged_at or None}

    Returns [{pr, carrier, state}] with state FAIL (carrier unmerged now) or LATE (merged after the close).
    """
    bad = []
    for c in closes:
        for n in carriers_in(c.get("claim", "")):
            merged_at = carriers.get(n)
            if merged_at is None:
                bad.append({"pr": c["number"], "carrier": n, "state": "FAIL"})
            elif c.get("closed_at") and merged_at > c["closed_at"]:
                bad.append({"pr": c["number"], "carrier": n, "state": "LATE"})
    return bad


def _get(url, token):
    req = urllib.request.Request(
        url, headers={"Authorization": "Bearer " + token, "Accept": "application/vnd.github+json"}
    )
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def fetch(repo, since, token, limit):
    """Closed pull requests merged or not since `since`, with the comment that closed each one."""
    closes, carriers, pending = [], {}, []
    page = 1
    while page * 100 <= limit:
        pulls = _get(f"{API}/repos/{repo}/pulls?state=closed&per_page=100&page={page}"
                     f"&sort=updated&direction=desc", token)
        if not pulls:
            break
        # The listing is ordered by updated_at, not closed_at, so an old close can appear on a late
        # page: the page is exhausted only when every entry on it is older than the window.
        if since and all((p.get("updated_at") or "") < since for p in pulls):
            break
        for p in pulls:
            closed_at = p.get("closed_at") or ""
            if since and closed_at and closed_at < since:
                continue
            carriers[p["number"]] = p.get("merged_at")
            if p.get("merged_at") is None:
                pending.append({"number": p["number"], "closed_at": closed_at})
        page += 1
    # The comment reads are the whole cost of this check - one request per unmerged close, 1,127 of them
    # on this repo - so they go out together rather than one after another.
    def with_claim(c):
        comments = _get(f"{API}/repos/{repo}/issues/{c['number']}/comments?per_page=100", token)
        c["claim"] = "\n".join(x.get("body") or "" for x in comments)
        return c

    with futures.ThreadPoolExecutor(max_workers=8) as pool:
        closes = list(pool.map(with_claim, pending))
    return closes, carriers


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", required=True)
    ap.add_argument("--since", default="", help="ISO date; closes before it are not examined")
    ap.add_argument("--limit", type=int, default=3000, help="most pull requests to read")
    args = ap.parse_args(argv)

    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    if not token:
        print("close carrier: no GITHUB_TOKEN or GH_TOKEN, so merged_at cannot be read", file=sys.stderr)
        return 2

    closes, carriers = fetch(args.repo, args.since, token, args.limit)
    bad = violations(closes, carriers)
    fails = [b for b in bad if b["state"] == "FAIL"]
    late = [b for b in bad if b["state"] == "LATE"]
    print(f"close carrier: {len(closes)} unmerged closes examined, {len(carriers)} carriers known")
    print(f"close carrier: {len(fails)} close(s) resting on a carrier that never merged")
    print(f"close carrier: {len(late)} close(s) made before their carrier merged")
    for b in bad[:20]:
        print(f"  {b['state']}  #{b['pr']} cites #{b['carrier']}")
    if len(bad) > 20:
        print(f"  ... {len(bad) - 20} more")
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
