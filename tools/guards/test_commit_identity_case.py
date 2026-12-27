#!/usr/bin/env python3
"""The commit-identity guard's own test: it has to pass on his identities and fail on anything else.

A guard that only ever runs green proves nothing, so this builds throwaway repositories with known commits
and asserts both directions. The identities are the ones the guard allows; this test reads them from the
guard itself, so a pair added there is covered here without a second edit.

Both directions means all of these:
  every one of his six recorded pairs passes, as author and as committer;
  the account handle standing in for his name, under his own noreply address, fails - the pair a lane
  produces when it sets the address and leaves the name as the handle;
  an eighth identity fails;
  the two shapes a rule about a name or a domain would wrongly admit also fail - his address under another
  name, and his name under an address he has never used - which is what makes the list exact rather than a
  pattern;
  the base commit's own identity is never judged, even when the base branch has moved ahead of the fork point
  since the branch was cut, which is the case three dots get wrong;
  an empty range is not a failure, and an unreadable range is.

Run: python tools/guards/test_commit_identity_case.py
"""
import importlib.util
import os
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
GUARD = HERE / "commit_identity.py"

spec = importlib.util.spec_from_file_location("commit_identity", GUARD)
guard_module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard_module)
IDENTITIES = list(guard_module.ALLOWED_IDENTITIES)

HIS_NOREPLY = "62630110+engahmed121314@users.noreply.github.com"
HIS_NAME = "Ahmed Magdy"
OTHER_NAME = "Instinct Agent"
OTHER_EMAIL = "agent@instinct.com"

failures = []


def sh(cwd, *args, env=None):
    e = dict(os.environ)
    e.update(env or {})
    r = subprocess.run(args, cwd=cwd, capture_output=True, text=True, env=e)
    if r.returncode != 0:
        raise RuntimeError(f"{' '.join(args)} failed: {r.stderr.strip()}")
    return r.stdout


def commit(repo, path, text, name, email, message):
    (Path(repo) / path).write_text(text, encoding="utf-8")
    sh(repo, "git", "add", "-A")
    env = {
        "GIT_AUTHOR_NAME": name,
        "GIT_AUTHOR_EMAIL": email,
        "GIT_COMMITTER_NAME": name,
        "GIT_COMMITTER_EMAIL": email,
    }
    sh(repo, "git", "commit", "-q", "-m", message, env=env)


def empty_repo():
    repo = tempfile.mkdtemp(prefix="identity-case-")
    sh(repo, "git", "init", "-q", "-b", "master")
    sh(repo, "git", "config", "user.name", "Base")
    sh(repo, "git", "config", "user.email", "base@example.invalid")
    commit(repo, "base.txt", "base\n", "Base", "base@example.invalid", "base")
    sh(repo, "git", "checkout", "-q", "-b", "feature")
    return repo


GITHUB = ("GitHub", "noreply@github.com")


def merge(repo, branch, author, message):
    """The merge commit the GitHub button press makes: authored by the person, committed by GitHub."""
    sh(repo, "git", "merge", "--no-ff", "-q", branch, "-m", message, env={
        "GIT_AUTHOR_NAME": author[0], "GIT_AUTHOR_EMAIL": author[1],
        "GIT_COMMITTER_NAME": GITHUB[0], "GIT_COMMITTER_EMAIL": GITHUB[1],
    })


def rebase_onto(repo, onto, committer):
    """Rebase, keeping the author and giving the rewritten commits a committer of his own."""
    sh(repo, "git", "rebase", "-q", onto, env={
        "GIT_COMMITTER_NAME": committer[0], "GIT_COMMITTER_EMAIL": committer[1],
    })


def repo_with(commits):
    """A repository whose first commit is the base and whose later ones are the range."""
    repo = empty_repo()
    for i, (name, email) in enumerate(commits):
        commit(repo, f"f{i}.txt", f"{i}\n", name, email, f"change {i}")
    return repo


def guard(repo, rng):
    r = subprocess.run(
        [sys.executable, str(GUARD), "--range", rng],
        cwd=repo, capture_output=True, text=True,
    )
    return r.returncode, r.stdout + r.stderr


def expect(label, code, out, want_code, want_text):
    if code != want_code:
        failures.append(f"{label}: exit {code}, wanted {want_code}\n{out}")
        return
    if want_text not in out:
        failures.append(f"{label}: output does not contain {want_text!r}\n{out}")


def main():
    if len(IDENTITIES) < 2:
        failures.append(f"the guard allows {len(IDENTITIES)} identities; this test needs several to be worth anything")

    # Direction one: every recorded pair passes, alone on its branch, as author and as committer.
    for i, (name, email) in enumerate(IDENTITIES):
        repo = repo_with([(name, email)])
        code, out = guard(repo, "master..HEAD")
        expect(f"recorded identity {i} {name} <{email}>", code, out, 0, "commit identity: OK - 1 commit(s)")
    print(f"  checked {len(IDENTITIES)} recorded identities pass")

    # And several of his own commits in a row, mixed across the recorded pairs, still pass.
    repo = repo_with(IDENTITIES[:4] if len(IDENTITIES) >= 4 else IDENTITIES)
    code, out = guard(repo, "master..HEAD")
    expect("a branch of his commits under different recorded pairs", code, out, 0,
           f"commit identity: OK - {len(IDENTITIES[:4] if len(IDENTITIES) >= 4 else IDENTITIES)} commit(s)")

    # Direction two: an eighth identity fails, and the guard names it and both sides.
    repo = repo_with([(IDENTITIES[0]), (OTHER_NAME, OTHER_EMAIL)])
    code, out = guard(repo, "master..HEAD")
    expect("one commit under an eighth identity", code, out, 1, "commit identity: FAILED - 1 of 2 commit(s)")
    expect("the eighth identity is named", code, out, 1, f"author={OTHER_NAME} <{OTHER_EMAIL}>")
    expect("the failure says which side is wrong", code, out, 1, "[author, committer not recorded]")
    expect("the failure lists the recorded identities", code, out, 1, f"{HIS_NAME} <{HIS_NOREPLY}>")

    # The account handle where his name goes, under his own address: the shape a lane produces when it sets the
    # address correctly and never sets the name. It is on master from before anyone read the pair, and it must
    # not pass on a new commit - a commit that reads as a machine account in his repository is the failure this
    # guard exists for.
    repo = repo_with([(IDENTITIES[0]), ("engahmed121314", HIS_NOREPLY)])
    code, out = guard(repo, "master..HEAD")
    expect("the account handle as the author name", code, out, 1, "commit identity: FAILED - 1 of 2 commit(s)")
    expect("the handle is named with his address", code, out, 1, f"author=engahmed121314 <{HIS_NOREPLY}>")
    expect("the handle is named as the wrong side", code, out, 1, "[author, committer not recorded]")

    # The shapes a rule about a name or a domain would wrongly admit: these must fail.
    repo = repo_with([(IDENTITIES[0]), ("enghamed121314", HIS_NOREPLY)])
    code, out = guard(repo, "master..HEAD")
    expect("his address under a misspelled name", code, out, 1, "commit identity: FAILED - 1 of 2 commit(s)")

    repo = repo_with([(IDENTITIES[0]), (HIS_NAME, "ahmed@civileg.local")])
    code, out = guard(repo, "master..HEAD")
    expect("his name under an address he has never used", code, out, 1, "commit identity: FAILED - 1 of 2 commit(s)")

    repo = repo_with([(IDENTITIES[0]), ("ahmed magdy", "engahmed121314@gmail.com")])
    code, out = guard(repo, "master..HEAD")
    expect("a lowercase spelling of a recorded pair", code, out, 1, "commit identity: FAILED - 1 of 2 commit(s)")

    # The near miss that a careful reader passes over: a noreply address one digit from his account id. It is a
    # different domain, so the Gmail dot rule never sees it, and one character, so it reads as his at a glance.
    # The fixture is the near miss and not the placeholder author, because a rule built on an obvious wrong
    # string proves the guard can see what a person would see.
    near = "62630114+engahmed121314@users.noreply.github.com"
    repo = repo_with([(IDENTITIES[0]), ("Ahmed Magdy", near)])
    code, out = guard(repo, "master..HEAD")
    expect("a noreply address one digit from his account", code, out, 1, "commit identity: FAILED - 1 of 2 commit(s)")
    expect("the near miss is named as one", code, out, 1, "is a near miss of his address")

    # Wrong committer with a right author: the committer counts too, because the history shows both.
    repo = empty_repo()
    (Path(repo) / "f.txt").write_text("x\n", encoding="utf-8")
    sh(repo, "git", "add", "-A")
    name, email = IDENTITIES[0]
    sh(
        repo, "git", "commit", "-q", "-m", "wrong committer",
        env={
            "GIT_AUTHOR_NAME": name, "GIT_AUTHOR_EMAIL": email,
            "GIT_COMMITTER_NAME": OTHER_NAME, "GIT_COMMITTER_EMAIL": OTHER_EMAIL,
        },
    )
    code, out = guard(repo, "master..HEAD")
    expect("wrong committer", code, out, 1, f"committer={OTHER_NAME} <{OTHER_EMAIL}>")
    expect("wrong committer is named as the wrong side", code, out, 1, "[committer not recorded]")

    # The base's own commits are never judged: a wrong identity before the range must not fail it.
    repo = repo_with([(IDENTITIES[0])])
    commit(repo, "after.txt", "after\n", OTHER_NAME, OTHER_EMAIL, "not his")
    code, out = guard(repo, "HEAD~1..HEAD")
    expect("range excludes the base", code, out, 1, "commit identity: FAILED - 1 of 1 commit(s)")
    code, out = guard(repo, "HEAD~1..HEAD~1")
    expect("empty range", code, out, 0, "nothing to check")

    # The base branch moving ahead of the fork point must not put its commits in the verdict.
    # A...B is "reachable from either side but not both", so once master has a commit the branch does not,
    # A...B contains master's commit too - and it would be judged. The range has to be the merge base..HEAD.
    repo = empty_repo()
    commit(repo, "his.txt", "his\n", *IDENTITIES[0], "his work")
    sh(repo, "git", "checkout", "-q", "master")
    commit(repo, "theirs.txt", "theirs\n", OTHER_NAME, OTHER_EMAIL, "master moves on")
    sh(repo, "git", "checkout", "-q", "feature")
    code, out = guard(repo, "master..HEAD")
    expect("base moved ahead, two dots", code, out, 0, "commit identity: OK - 1 commit(s)")
    code, out = guard(repo, "master...HEAD")
    expect("base moved ahead, three dots", code, out, 0, "commit identity: OK - 1 commit(s)")
    if "not recorded" in out:
        failures.append(f"three dots judged the base branch's own commit:\n{out}")

    # A red log names the base it judged against, so a stale origin/master reads as itself rather than as a commit
    # problem: the range starts from the merge base this clone's origin/master gave.
    repo = repo_with([(IDENTITIES[0]), (OTHER_NAME, OTHER_EMAIL)])
    base_sha = sh(repo, "git", "rev-parse", "master").strip()
    code, out = guard(repo, "master..HEAD")
    expect("the base is named in the log", code, out, 1, f"commit identity: base {base_sha[:12]} (master..HEAD)")

    # A range that cannot be read is a failure, not a pass.
    code, out = guard(repo, "no-such-ref..HEAD")
    expect("unreadable range", code, out, 2, "cannot read the range")

    # The race the guard met in real work: a merge commit GitHub created lands on master while a branch is being
    # pushed, and the branch is rebased onto it. A range computed from the pre-merge base then contains that merge
    # commit - authored by him, committed by GitHub. Against master's guard this case fails on the committer; it is
    # not a commit anybody can re-author, and the branch did not write it.
    repo = empty_repo()
    commit(repo, "his.txt", "his\n", *IDENTITIES[0], "his work")
    sh(repo, "git", "checkout", "-q", "-b", "side", "master")
    commit(repo, "side.txt", "side\n", *IDENTITIES[1], "side work")
    sh(repo, "git", "checkout", "-q", "master")
    merge(repo, "side", IDENTITIES[0], "Merge pull request #1 from side")
    pre_merge_base = sh(repo, "git", "rev-parse", "master~1").strip()
    sh(repo, "git", "checkout", "-q", "feature")
    rebase_onto(repo, "master", IDENTITIES[0])
    code, out = guard(repo, f"{pre_merge_base}..HEAD")
    expect("racing range, GitHub merge commit in it", code, out, 0, "commit identity: OK - 3 commit(s)")
    code, out = guard(repo, "master...HEAD")
    expect("settled range, the merge commit is the base", code, out, 0, "commit identity: OK - 1 commit(s)")

    # The exemption is a merge commit and nothing else: an ordinary commit committed by GitHub still fails.
    repo = repo_with([(IDENTITIES[0])])
    (Path(repo) / "g.txt").write_text("g\n", encoding="utf-8")
    sh(repo, "git", "add", "-A")
    sh(repo, "git", "commit", "-q", "-m", "not a merge", env={
        "GIT_AUTHOR_NAME": IDENTITIES[0][0], "GIT_AUTHOR_EMAIL": IDENTITIES[0][1],
        "GIT_COMMITTER_NAME": GITHUB[0], "GIT_COMMITTER_EMAIL": GITHUB[1],
    })
    code, out = guard(repo, "master..HEAD")
    expect("an ordinary commit committed by GitHub", code, out, 1, "[committer not recorded]")

    # And a merge commit whose author is not recorded still fails, on the author side.
    repo = empty_repo()
    sh(repo, "git", "checkout", "-q", "-b", "side", "master")
    commit(repo, "side.txt", "side\n", OTHER_NAME, OTHER_EMAIL, "somebody else")
    sh(repo, "git", "checkout", "-q", "master")
    merge(repo, "side", (OTHER_NAME, OTHER_EMAIL), "Merge pull request #2 from side")
    code, out = guard(repo, "master~1..HEAD")
    # Both sides are unrecorded here, and both are named: the committer exemption is for a merge commit authored
    # under one of his identities, so a foreign merge gets no exemption and no quiet half.
    expect("a merge commit under a foreign author", code, out, 1, "[author, committer not recorded]")

    # The message: a commit the pusher did not create is not one to re-author, so that instruction is not printed
    # for it, and the instruction is still printed for his own commit whose committer is wrong.
    repo = repo_with([(IDENTITIES[0]), (OTHER_NAME, OTHER_EMAIL)])
    code, out = guard(repo, "master..HEAD")
    expect("a foreign commit", code, out, 1, "nobody here can re-author them")
    if "git rebase --exec" in out:
        failures.append(f"the re-author instruction was printed for a commit the pusher did not create:\n{out}")
    repo = repo_with([(IDENTITIES[0])])
    (Path(repo) / "h.txt").write_text("h\n", encoding="utf-8")
    sh(repo, "git", "add", "-A")
    sh(repo, "git", "commit", "-q", "-m", "his work, wrong committer", env={
        "GIT_AUTHOR_NAME": IDENTITIES[0][0], "GIT_AUTHOR_EMAIL": IDENTITIES[0][1],
        "GIT_COMMITTER_NAME": OTHER_NAME, "GIT_COMMITTER_EMAIL": OTHER_EMAIL,
    })
    code, out = guard(repo, "master..HEAD")
    expect("his commit, wrong committer", code, out, 1, "git rebase --exec")

    if failures:
        print("commit identity guard: FAILED")
        for f in failures:
            print("  " + f.replace("\n", "\n  "))
        return 1
    print(
        "commit identity guard: OK - passes on all "
        f"{len(IDENTITIES)} recorded identities, fails on an eighth, fails on his name or his address "
        "alone, ignores the base even when it moved ahead, and treats an unreadable range as a failure"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
