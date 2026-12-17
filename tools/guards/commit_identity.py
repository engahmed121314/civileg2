#!/usr/bin/env python3
"""Guard: every commit a pull request adds must be Ahmed Magdy's identity, author and committer.

The rule is about what a PR adds, not about the repository's history. Master already carries
commits by other identities (a boolean field on BeamResult, a scratch validation commit, the
container user's old commits), and a guard that fails on those is a guard everyone learns to
ignore. So the range judged is merge-base(master, HEAD)..HEAD: the commits this branch introduces,
and nothing master already has.

Both sides of each commit are judged. A commit authored by the right person but committed by
someone else was still written by the other person's tool, and a commit committed by the right
person but authored by another is the wrong claim about who wrote it.

Usage:
    python tools/guards/commit_identity.py                 # merge-base origin/master..HEAD
    python tools/guards/commit_identity.py <base> <head>   # an explicit range, for a test

Exit code: 0 when every commit in the range carries the identity, 1 when any does not (each one is
named with its short sha, author and committer), 2 when the range cannot be read.
"""
import subprocess
import sys

IDENTITY_NAME = "Ahmed Magdy"
IDENTITY_EMAIL = "62630110+engahmed121314@users.noreply.github.com"


def git(*args):
    r = subprocess.run(["git"] + list(args), capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError("git " + " ".join(args) + " failed: " + (r.stderr or "").strip())
    return r.stdout


def merge_base(base="origin/master", head="HEAD"):
    """The commit where this branch left the base; the range starts after it."""
    return git("merge-base", base, head).strip()


def commits_in(base_sha, head_sha):
    """(sha, author name, author email, committer name, committer email) for every commit in the range."""
    out = git("log", "--format=%H%x1f%an%x1f%ae%x1f%cn%x1f%ce", f"{base_sha}..{head_sha}")
    rows = []
    for line in out.splitlines():
        if line.strip():
            sha, an, ae, cn, ce = line.split("\x1f")
            rows.append((sha, an, ae, cn, ce))
    return rows


def wrong_identity(rows):
    """The commits whose author or committer is not the one identity, each with the field that is wrong."""
    bad = []
    for sha, an, ae, cn, ce in rows:
        wrong = []
        if an != IDENTITY_NAME or ae != IDENTITY_EMAIL:
            wrong.append(f"author {an} <{ae}>")
        if cn != IDENTITY_NAME or ce != IDENTITY_EMAIL:
            wrong.append(f"committer {cn} <{ce}>")
        if wrong:
            bad.append((sha, wrong))
    return bad


def main(argv):
    try:
        if len(argv) == 2:
            base_sha = merge_base(argv[0], argv[1])
            head_sha = git("rev-parse", argv[1]).strip()
        else:
            base_sha = merge_base()
            head_sha = git("rev-parse", "HEAD").strip()
    except RuntimeError as e:
        print(f"cannot read the range: {e}")
        return 2
    rows = commits_in(base_sha, head_sha)
    print(f"commit identity: {len(rows)} commit(s) in {base_sha[:10]}..{head_sha[:10]}")
    if not rows:
        print("no commit this branch adds, so there is no identity to judge (master's history is never judged)")
        return 0
    bad = wrong_identity(rows)
    if not bad:
        print(f"every added commit is {IDENTITY_NAME} <{IDENTITY_EMAIL}> as author and committer")
        return 0
    print("commits this branch adds that are NOT the owner's identity:")
    for sha, wrong in bad:
        print(f"  {sha[:10]}  " + "; ".join(wrong))
    print(f"rewrite each one with: git commit --amend --reset-author  (or an interactive rebase), "
          f"so both author and committer are {IDENTITY_NAME} <{IDENTITY_EMAIL}>")
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
