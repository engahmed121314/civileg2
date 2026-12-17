#!/usr/bin/env python3
"""Fail when a pull request adds a commit that is not authored and committed by the user.

Every commit that reaches this repository is supposed to carry one identity:

    Ahmed Magdy <62630110+engahmed121314@users.noreply.github.com>

as both author and committer. A commit from an agent, a tool, or a machine account reads to anyone
browsing the history as somebody else's work in his repository, and the person who has to explain it
is him.

What this judges, and what it deliberately does not:

  it judges only the commits a pull request ADDS - the merge-base..head range;
  it never walks master's history. Master already carries ten commits from two other identities, made
  before this guard existed. A guard that fails on those is a guard everyone learns to ignore, and
  rewriting history to satisfy a checker is worse than the history.

Usage:
    python tools/guards/commit_identity.py                      # merge-base of origin/master and HEAD
    python tools/guards/commit_identity.py --range A...B
    python tools/guards/commit_identity.py --range A..B

Exit code: 0 when every commit in the range carries the identity, 1 when any does not, 2 when the
range could not be read at all. 2 is a failure, not a pass: a guard that could not look has not
checked anything.
"""
import argparse
import os
import subprocess
import sys

EXPECTED_NAME = "Ahmed Magdy"
EXPECTED_EMAIL = "62630110+engahmed121314@users.noreply.github.com"
SEP = "\x00"


def git(*args, check=True):
    return subprocess.run(
        ["git", *args], capture_output=True, text=True, check=check
    )


def commits_in(rng):
    """Every commit in [rng], with the four identity fields, in order."""
    out = git("log", "--format=%H%x00%an%x00%ae%x00%cn%x00%ce", rng, check=False)
    if out.returncode != 0:
        raise RuntimeError(out.stderr.strip() or ("git log failed for range " + rng))
    rows = []
    for line in out.stdout.splitlines():
        if not line.strip():
            continue
        sha, an, ae, cn, ce = line.split(SEP)
        rows.append((sha, an, ae, cn, ce))
    return rows


def default_range():
    """The commits this branch adds over master, which is what a pull request shows."""
    base = os.environ.get("GITHUB_BASE_REF") or "master"
    for candidate in ("origin/" + base, base):
        if git("rev-parse", "--verify", "--quiet", candidate + "^{commit}", check=False).returncode == 0:
            return candidate + "...HEAD"
    return "HEAD"


def check(rng):
    rows = commits_in(rng)
    bad = []
    for sha, an, ae, cn, ce in rows:
        author_ok = an == EXPECTED_NAME and ae == EXPECTED_EMAIL
        committer_ok = cn == EXPECTED_NAME and ce == EXPECTED_EMAIL
        if not (author_ok and committer_ok):
            bad.append((sha, an, ae, cn, ce))
    if not rows:
        print(f"commit identity: nothing to check - no commit in {rng}")
        return 0
    for sha, an, ae, cn, ce in bad:
        print(f"  {sha[:12]}  author={an} <{ae}>  committer={cn} <{ce}>")
    if bad:
        print(
            f"commit identity: FAILED - {len(bad)} of {len(rows)} commit(s) in {rng} are not "
            f"{EXPECTED_NAME} <{EXPECTED_EMAIL}> as author and committer"
        )
        print(
            "  re-author them: git rebase --exec 'git commit --amend --no-edit --reset-author' <base>"
        )
        return 1
    print(f"commit identity: OK - {len(rows)} commit(s) in {rng}, all {EXPECTED_NAME} <{EXPECTED_EMAIL}>")
    return 0


def main(argv):
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument(
        "--range",
        default=None,
        help="the commits to judge, as A...B or A..B (default: the commits this branch adds over master)",
    )
    args = ap.parse_args(argv)
    rng = args.range or default_range()
    try:
        return check(rng)
    except Exception as e:  # a range that cannot be read is not a pass
        print(f"commit identity: cannot read the range '{rng}': {e}")
        return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
