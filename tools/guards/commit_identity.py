#!/usr/bin/env python3
"""Fail when a pull request adds a commit that is not authored and committed under one of the user's identities.

Every commit that reaches this repository is supposed to be his: his own git, his editors, and every agent
that works here all commit under the same person, because the history is read by people. A commit under an
agent, a tool, or a machine account reads to anyone browsing it as somebody else's work in his repository,
and the person who has to explain it is him.

Which identities count, and why it is a list and not a rule:

  he has committed under seven name/email pairs on master. The count is there in `git log --format='%an <%ae>'`
  on master, and it is the reason this guard cannot name one address: a guard that allowed only the noreply
  one would fail his own history. It cannot name a name or a domain either - his name has been spelled
  "engahmed121314", "Eng. Ahmed Magdy" and "Eng Ahmed", and one of his addresses is a gmail one, so a rule
  about a name or a domain would admit pairs nobody has ever committed under. The list below is exact and
  case-sensitive, so a new identity is added on purpose, in a diff somebody reads, and never by pattern.

What this judges, and what it deliberately does not:

  it judges only the commits a pull request ADDS - the merge-base..head range;
  it never walks master's history. Master carries hundreds of commits from other identities (agents, tools,
  dependabot, and people who are not him) made before this guard existed. A guard that fails on those is a
  guard everyone learns to ignore, and rewriting history to satisfy a checker is worse than the history;
  it accepts the forge as the COMMITTER of a merge commit, because on a merge made through the GitHub UI the
  committer is GitHub and the author is the person who pressed the button. a8a5b34478d3 is that commit: author
  engahmed121314, which is allowed, committer GitHub <noreply@github.com>, which is not a person at all. He
  merges from the UI, so a push that races a merge was failing for a reason nobody in the repository caused,
  and it looked exactly like a commit carrying an agent author line - the fault this guard exists for. A false
  red teaches people to re-author rather than to read.

  The alternative was to judge only the author side of every commit. That was rejected because the two faults
  are not the same one: a commit authored by him and committed by an agent is the leak this guard is for, and
  dropping the committer check everywhere would admit it. So the committer is still judged on every commit, and
  the single exemption is narrow: the exact pair GitHub uses, on a commit with two or more parents. A GitHub
  committer on an ordinary one-parent commit - a web edit - still fails, and is its own decision if he wants
  web edits allowed.

Usage:
    python tools/guards/commit_identity.py                      # merge-base of origin/master and HEAD
    python tools/guards/commit_identity.py --range A..B
    python tools/guards/commit_identity.py --range A...B     # same thing: resolved from the merge base

Exit code: 0 when every commit in the range carries one of the identities, 1 when any does not, 2 when the
range could not be read at all. 2 is a failure, not a pass: a guard that could not look has not checked
anything.
"""
import argparse
import os
import subprocess
import sys

# His recorded name/email pairs on master, most used first. Both the author and the committer of every
# commit in the range must be one of these pairs. Add a pair only when a real commit by him needs it.
ALLOWED_IDENTITIES = (
    ("engahmed121314", "62630110+engahmed121314@users.noreply.github.com"),
    ("Ahmed Magdy", "62630110+engahmed121314@users.noreply.github.com"),
    ("Eng. Ahmed Magdy", "eng.ahmedmagdy121314@gmail.com"),
    ("engahmed121314", "engahmed121314@users.noreply.github.com"),
    ("Ahmed Magdy", "engahmed121314@gmail.com"),
    ("engahmed121314", "eng.ahmedmagdy121314@gmail.com"),
    ("Eng Ahmed", "eng.ahmedmagdy121314@gmail.com"),
)
SEP = "\x00"


def git(*args, check=True):
    return subprocess.run(
        ["git", *args], capture_output=True, text=True, check=check
    )


# The committer a merge made through the forge carries. Not a person, and never the author of the commit it
# commits: GitHub writes itself into the committer field when a merge is made in its UI.
FORGE_COMMITTERS = {("GitHub", "noreply@github.com")}


def commits_in(rng):
    """Every commit in [rng], with the four identity fields and its parents, in order."""
    out = git("log", "--format=%H%x00%an%x00%ae%x00%cn%x00%ce%x00%P", rng, check=False)
    if out.returncode != 0:
        raise RuntimeError(out.stderr.strip() or ("git log failed for range " + rng))
    rows = []
    for line in out.stdout.splitlines():
        if not line.strip():
            continue
        sha, an, ae, cn, ce, parents = line.split(SEP)
        rows.append((sha, an, ae, cn, ce, parents.split()))
    return rows


def default_range():
    """The commits this branch adds over master, which is what a pull request shows."""
    base = os.environ.get("GITHUB_BASE_REF") or "master"
    for candidate in ("origin/" + base, base):
        if git("rev-parse", "--verify", "--quiet", candidate + "^{commit}", check=False).returncode == 0:
            return merge_base_range(candidate, "HEAD")
    return "HEAD"


def merge_base_range(left, right):
    """`left..right`, counting only the commits the right side adds.

    Three dots are NOT this: A...B is every commit reachable from either side but not both, so once the base
    branch has moved ahead of the fork point, A...B also contains the base's own commits - other people's and
    GitHub's merge commits included. A guard that judged those would fail pull requests for master's history,
    which is exactly what it must not do. So the range is spelled out from the merge base.
    """
    out = git("merge-base", left, right, check=False)
    if out.returncode != 0 or not out.stdout.strip():
        raise RuntimeError(f"no merge base between {left} and {right}")
    return out.stdout.split()[0] + ".." + right


def recorded(name, email):
    return (name, email) in ALLOWED_IDENTITIES


def forge_merge(committer_name, committer_email, parents):
    """True when the committer is the forge on a merge commit, which is a button press and not an author."""
    return (committer_name, committer_email) in FORGE_COMMITTERS and len(parents) >= 2


def check(rng):
    rows = commits_in(rng)
    bad = []
    for sha, an, ae, cn, ce, parents in rows:
        sides = []
        if not recorded(an, ae):
            sides.append("author")
        if not recorded(cn, ce) and not forge_merge(cn, ce, parents):
            sides.append("committer")
        if sides:
            bad.append((sha, an, ae, cn, ce, sides))
    if not rows:
        print(f"commit identity: nothing to check - no commit in {rng}")
        return 0
    if not bad:
        print(
            f"commit identity: OK - {len(rows)} commit(s) in {rng}, all authored and committed under one "
            f"of his {len(ALLOWED_IDENTITIES)} recorded identities"
        )
        return 0
    for sha, an, ae, cn, ce, sides in bad:
        print(f"  {sha[:12]}  author={an} <{ae}>  committer={cn} <{ce}>  [{', '.join(sides)} not recorded]")
    print(
        f"commit identity: FAILED - {len(bad)} of {len(rows)} commit(s) in {rng} are not authored and "
        f"committed under one of his {len(ALLOWED_IDENTITIES)} recorded identities"
    )
    print("  the recorded identities are:")
    for name, email in ALLOWED_IDENTITIES:
        print(f"    {name} <{email}>")
    print(
        "  re-author them: git rebase --exec 'git commit --amend --no-edit --reset-author' <base>\n"
        "  if the commit really is his under a pair missing from that list, add the pair to "
        "ALLOWED_IDENTITIES in tools/guards/commit_identity.py - do not replace the list with a name "
        "or a domain rule"
    )
    return 1


def main(argv):
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument(
        "--range",
        default=None,
        help="the commits to judge, as A...B or A..B (default: the commits this branch adds over master)",
    )
    args = ap.parse_args(argv)
    try:
        if args.range and "..." in args.range:
            left, right = args.range.split("...", 1)
            rng = merge_base_range(left or "HEAD", right or "HEAD")
        else:
            rng = args.range or default_range()
    except Exception as e:
        print(f"commit identity: cannot read the range '{args.range}': {e}")
        return 2
    try:
        return check(rng)
    except Exception as e:  # a range that cannot be read is not a pass
        print(f"commit identity: cannot read the range '{rng}': {e}")
        return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
