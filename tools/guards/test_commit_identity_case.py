#!/usr/bin/env python3
"""The commit-identity guard's own test: it has to fail on a wrong identity and pass on a right one.

A guard that only ever runs green proves nothing, so this builds throwaway repositories with known
commits and asserts both directions. It uses only git and the guard script, so it runs anywhere.

Run: python tools/guards/test_commit_identity_case.py
"""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("commit_identity.py")
NAME = "Ahmed Magdy"
EMAIL = "62630110+engahmed121314@users.noreply.github.com"
OTHER_NAME = "Instinct Agent"
OTHER_EMAIL = "agent@civileg.local"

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


def repo_with(commits):
    """A repository whose first commit is the base and whose later ones are the range."""
    repo = tempfile.mkdtemp(prefix="identity-case-")
    sh(repo, "git", "init", "-q", "-b", "master")
    sh(repo, "git", "config", "user.name", "Base")
    sh(repo, "git", "config", "user.email", "base@example.invalid")
    commit(repo, "base.txt", "base\n", "Base", "base@example.invalid", "base")
    sh(repo, "git", "checkout", "-q", "-b", "feature")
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
    # Right identity: the guard passes and says how many commits it judged.
    repo = repo_with([(NAME, EMAIL), (NAME, EMAIL)])
    code, out = guard(repo, "master..HEAD")
    expect("two correct commits", code, out, 0, "commit identity: OK - 2 commit(s)")

    # Wrong author: the guard fails and names the commit and both identities.
    repo = repo_with([(NAME, EMAIL), (OTHER_NAME, OTHER_EMAIL)])
    code, out = guard(repo, "master..HEAD")
    expect("one wrong author", code, out, 1, "commit identity: FAILED - 1 of 2 commit(s)")
    expect("one wrong author names the identity", code, out, 1, f"author={OTHER_NAME} <{OTHER_EMAIL}>")

    # Wrong committer with a right author: the committer counts too, because the history shows both.
    repo = tempfile.mkdtemp(prefix="identity-case-")
    sh(repo, "git", "init", "-q", "-b", "master")
    sh(repo, "git", "config", "user.name", "Base")
    sh(repo, "git", "config", "user.email", "base@example.invalid")
    commit(repo, "base.txt", "base\n", "Base", "base@example.invalid", "base")
    sh(repo, "git", "checkout", "-q", "-b", "feature")
    (Path(repo) / "f.txt").write_text("x\n", encoding="utf-8")
    sh(repo, "git", "add", "-A")
    sh(
        repo, "git", "commit", "-q", "-m", "wrong committer",
        env={
            "GIT_AUTHOR_NAME": NAME, "GIT_AUTHOR_EMAIL": EMAIL,
            "GIT_COMMITTER_NAME": OTHER_NAME, "GIT_COMMITTER_EMAIL": OTHER_EMAIL,
        },
    )
    code, out = guard(repo, "master..HEAD")
    expect("wrong committer", code, out, 1, f"committer={OTHER_NAME} <{OTHER_EMAIL}>")

    # The base's own commits are never judged: a wrong identity before the range must not fail it.
    repo = repo_with([(NAME, EMAIL)])
    code, out = guard(repo, "HEAD~1..HEAD")
    expect("range excludes the base", code, out, 0, "commit identity: OK - 1 commit(s)")

    # An empty range is not a failure: a PR that adds nothing has nothing to answer for.
    code, out = guard(repo, "HEAD..HEAD")
    expect("empty range", code, out, 0, "nothing to check")

    # A range that cannot be read is a failure, not a pass.
    code, out = guard(repo, "no-such-ref..HEAD")
    expect("unreadable range", code, out, 2, "cannot read the range")

    if failures:
        print("commit identity guard: FAILED")
        for f in failures:
            print("  " + f.replace("\n", "\n  "))
        return 1
    print("commit identity guard: OK - passes on a correct identity, fails on a wrong author and on a wrong committer, ignores the base, and treats an unreadable range as a failure")
    return 0


if __name__ == "__main__":
    sys.exit(main())
