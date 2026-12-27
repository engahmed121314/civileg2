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

  One of those seven is NOT below, and the omission is the point: `engahmed121314 <62630110+...noreply>` is the
  account handle standing where the person's name goes. It is on master because commits were made under it
  before anyone read the pair, and this guard never walks master, so those are untouched. It is not a shape a
  new commit may carry: a lane that sets the address correctly and leaves the name as the handle has produced
  a commit that reads as a machine account in his repository, which is the failure this guard exists for. The
  handle is right for the ADDRESS and wrong for the NAME, and this guard now says so by refusing the pair.

What this judges, and what it deliberately does not:

  it judges only the commits a pull request ADDS - the merge-base..head range;
  it never walks master's history. Master carries hundreds of commits from other identities (agents, tools,
  dependabot, and people who are not him) made before this guard existed. A guard that fails on those is a
  guard everyone learns to ignore, and rewriting history to satisfy a checker is worse than the history.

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
# His two addresses, and only these two. The name is not checked: it is a display string anyone can set, it has
# been spelled four ways on master, and checking it would refuse his own history while stopping nobody - the
# address is what a commit is attributable to.
#
# The GitHub noreply address stays because it is his account's own address: GitHub writes it on commits made in
# its own interface, 5311 commits on master carry it, and refusing it would turn every open pull request red on a
# check that is doing its job.
HIS_ADDRESS = "engahmed121314@gmail.com"
HIS_NOREPLY = "62630110+engahmed121314@users.noreply.github.com"
# The name AND the address, both, as an exact pair. The name is checked because his name on the code is the point
# of this work: a commit authored as the account handle with his address behind it is the shape that lets somebody
# else's work read as his, or his read as nobody's, and a guard that accepted it would be optimising the check
# instead of the goal.
#
# The spellings of his name that count. The misspellings on master - `ahmed magdy` in lowercase and
# `enghamed121314` with a transposition, two commits each - are deliberately NOT here, and the guard never walks
# master's history, so leaving them out costs nothing: it judges the commits a pull request adds, and a
# misspelling added today is a commit to fix rather than a history to protect. The account handle as a name is not
# here either, even though 4337 commits on master carry it: new commits must not.
HIS_ADDRESS = "engahmed121314@gmail.com"
HIS_NOREPLY = "62630110+engahmed121314@users.noreply.github.com"
ALLOWED_IDENTITIES = (
    ("Ahmed Magdy", HIS_NOREPLY),
    ("Ahmed Magdy", HIS_ADDRESS),
)

# Gmail ignores dots in the local part, so `eng.ahmed121314@gmail.com` and `engahmed121314@gmail.com` are the same
# mailbox: mail to either reaches him. The dot-prefixed twin is therefore a near miss, and an exact-string list
# would have to be edited to refuse it - a check being taught to agree. Normalising is the rule that refuses it
# without anyone listing it. This is a fact about Gmail, not about addresses, so other domains are compared
# exactly, and Gmail is case-insensitive so the comparison lowercases.
DOT_INSENSITIVE_DOMAINS = ("gmail.com", "googlemail.com")


def gmail_key(address):
    local, _, domain = address.rpartition("@")
    domain = domain.lower()
    if domain in DOT_INSENSITIVE_DOMAINS:
        local = local.lower().replace(".", "")
    else:
        local = local.lower()
    return local + "@" + domain


NOREPLY_DOMAIN = "users.noreply.github.com"


def noreply_account(address):
    """The numeric account id a GitHub noreply address carries, or "" when it carries none."""
    local, _, domain = address.rpartition("@")
    if domain.lower() != NOREPLY_DOMAIN:
        return ""
    return local.split("+", 1)[0]


def near_miss(address):
    """An address that reaches his account but is not the recorded string.

    Two shapes, and the second is the one a careful reader passes over. Gmail ignores dots, so
    `eng.ahmed121314@gmail.com` normalises to his mailbox name. And a GitHub noreply address carries the account id
    in its numeric prefix, so `62630114+engahmed121314@users.noreply.github.com` is one digit from his `62630110`:
    a different domain, so the Gmail rule never sees it, and one character, so it reads as his at a glance. Both are
    refused by rule rather than by being listed.
    """
    if address in (HIS_ADDRESS, HIS_NOREPLY):
        return False
    if address.lower().endswith("@" + NOREPLY_DOMAIN):
        theirs = noreply_account(address)
        return bool(theirs) and theirs != noreply_account(HIS_NOREPLY)
    return gmail_key(address) == gmail_key(HIS_ADDRESS)

GITHUB_COMMITTER = ("GitHub", "noreply@github.com")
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
    """True when this exact name/address pair is one he has committed under."""
    return (name, email) in ALLOWED_IDENTITIES


def is_merge(sha):
    """A commit with two or more parents: the shape a merge has, whoever made it."""
    out = git("rev-list", "--parents", "-n", "1", sha, check=False)
    if out.returncode != 0:
        return False
    return len(out.stdout.split()) >= 3


def base_of(rng):
    """The commit the range starts from, as a sha, so a red log says which base it judged against.

    A range the guard computes itself is merge-base..HEAD, and the merge base comes from whatever origin/master
    this clone has. When that ref is stale and the branch has been rebased onto a newer master, the range contains
    commits master already has - and the failure then reads like a commit problem when it is a stale fetch. The
    sha in the log is what makes that visible without a fetch the guard does not do.
    """
    if ".." not in rng:
        return ""
    left = rng.split("..", 1)[0]
    if not left:
        return ""
    out = git("rev-parse", "--verify", "--quiet", left + "^{commit}", check=False)
    return out.stdout.strip() if out.returncode == 0 else ""


def check(rng):
    base = base_of(rng)
    if base:
        tip = git("rev-parse", "--verify", "--quiet", "origin/master^{commit}", check=False)
        tip_sha = tip.stdout.strip() if tip.returncode == 0 else ""
        behind = ""
        if tip_sha and tip_sha != base:
            behind = f"; origin/master here is {tip_sha[:12]}, so if that ref is stale this range contains commits it already has"
        print(f"commit identity: base {base[:12]} ({rng}){behind}")
    rows = commits_in(rng)
    bad = []
    for sha, an, ae, cn, ce in rows:
        sides = []
        if not recorded(an, ae):
            sides.append("author")
        if not recorded(cn, ce) and not (
            (cn, ce) == GITHUB_COMMITTER and recorded(an, ae) and is_merge(sha)
        ):
            sides.append("committer")
        if sides:
            bad.append((sha, an, ae, cn, ce, sides))
    if not rows:
        print(f"commit identity: nothing to check - no commit in {rng}")
        return 0
    if not bad:
        print(
            f"commit identity: OK - {len(rows)} commit(s) examined in {rng}, all authored and committed "
            f"under one of his {len(ALLOWED_IDENTITIES)} recorded identities"
        )
        return 0
    for sha, an, ae, cn, ce, sides in bad:
        print(f"  {sha[:12]}  author={an} <{ae}>  committer={cn} <{ce}>  [{', '.join(sides)} not recorded]")
        for addr in (ae, ce):
            if near_miss(addr):
                print(f"    {addr} is a near miss of his address: Gmail ignores dots, so this delivers to his "
                      f"mailbox and is not the recorded string {HIS_ADDRESS}")
    print(
        f"commit identity: FAILED - {len(bad)} of {len(rows)} commit(s) in {rng} are not authored and "
        f"committed under one of his {len(ALLOWED_IDENTITIES)} recorded addresses"
    )
    print("  the recorded identities are:")
    for name, email in ALLOWED_IDENTITIES:
        print(f"    {name} <{email}>")
    # The instruction has to be one somebody can follow. A commit whose author is recorded is his to fix: only
    # the committer is wrong, and amending it is a rewrite of his own work. A commit whose author is not recorded
    # was not created here, and telling the pusher to re-author it is telling them to put somebody else's commit
    # under his name - which is the thing this guard exists to prevent, done by hand.
    his = [b for b in bad if recorded(b[1], b[2])]
    not_his = [b for b in bad if not recorded(b[1], b[2])]
    if his:
        print("  re-author these, they are his and only the committer is wrong: "
              "git rebase --exec 'git commit --amend --no-edit --reset-author' <base>")
    if not_his:
        print("  these were not created under one of his identities, so nobody here can re-author them:")
        for sha, an, ae, _, _, _ in not_his:
            print(f"    {sha[:12]}  author={an} <{ae}>")
        print("  drop them from the branch (git rebase --onto <base> <their first commit>^) or have their author")
        print("  commit again under one of his identities. Do not amend them into his name.")
    print(
        "  if a commit really is his under a pair missing from that list, add the pair to "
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
