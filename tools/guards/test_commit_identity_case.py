#!/usr/bin/env python3
"""commit_identity must judge only what a branch adds, and both sides of every commit it adds.

The fixture is a throwaway git repository, because the guard's whole question is a commit range:
 - a foreign identity already sits on master (the repository really has ten such commits), and a
   branch that adds a correct commit on top of it must be GREEN: master's history is never judged;
 - a commit whose author is not the owner must be RED, and named;
 - a commit whose author is the owner but whose committer is not must also be RED: the identity is
   claimed on both sides, so both sides are checked;
 - a branch that adds nothing is GREEN.

Run: python tools/guards/test_commit_identity_case.py
"""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

SCRIPT = Path(__file__).resolve().with_name("commit_identity.py")
OWNER = ("Ahmed Magdy", "62630110+engahmed121314@users.noreply.github.com")
FOREIGN = ("scratch", "x@x")


def git(repo, env, *args):
    r = subprocess.run(["git"] + list(args), cwd=repo, env=env, capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError("git " + " ".join(args) + " failed: " + (r.stderr or "").strip())
    return r.stdout


def commit(repo, env, message, author, committer):
    e = dict(env)
    e.update({
        "GIT_AUTHOR_NAME": author[0], "GIT_AUTHOR_EMAIL": author[1],
        "GIT_COMMITTER_NAME": committer[0], "GIT_COMMITTER_EMAIL": committer[1],
    })
    (Path(repo) / "file.txt").write_text(message + "\n", encoding="utf-8")
    git(repo, e, "add", "file.txt")
    git(repo, e, "commit", "-m", message)


def guard(repo, env, *args):
    r = subprocess.run([sys.executable, str(SCRIPT)] + list(args), cwd=repo, env=env,
                       capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


def main():
    ok = True

    def case(name, got, want, must=()):
        nonlocal ok
        missing = [m for m in must if m not in got[1]]
        good = got[0] == want and not missing
        if not good:
            ok = False
        print(f"case {name}: {'ok' if good else 'FAIL'} (exit {got[0]}, wanted {want}"
              + (f", output missing {missing}" if missing else "") + ")")

    with tempfile.TemporaryDirectory() as td:
        repo = td
        env = dict(os.environ)
        # The machine's own git config must not decide a case: the identities are set per commit.
        env.update({
            "GIT_CONFIG_NOSYSTEM": "1",
            "GIT_CONFIG_GLOBAL": str(Path(td) / "no-global-config"),
            "GIT_AUTHOR_DATE": "2026-12-17T10:00:00 +0200",
            "GIT_COMMITTER_DATE": "2026-12-17T10:00:00 +0200",
        })
        git(repo, env, "init", "-b", "master")
        commit(repo, env, "base: a foreign identity master already carries", FOREIGN, FOREIGN)
        git(repo, env, "checkout", "-b", "feature")

        commit(repo, env, "feature: a correct commit", OWNER, OWNER)
        case("a correct commit on top of foreign history is green", guard(repo, env, "master", "HEAD"), 0,
             ["every added commit"])

        commit(repo, env, "feature: the wrong author", ("ahmed", "ahmed@example.com"), OWNER)
        got = guard(repo, env, "master", "HEAD")
        case("a foreign author is red and named", got, 1, ["author ahmed <ahmed@example.com>", "NOT the owner's identity"])

        # Put the author back and get the committer wrong: the branch now carries two bad commits.
        git(repo, env, "checkout", "-b", "clean-author", "HEAD~1")
        commit(repo, env, "feature: the wrong committer", OWNER, ("Instinct Agent", "agent@instinct.com"))
        case("a foreign committer is red and named", guard(repo, env, "master", "HEAD"), 1,
             ["committer Instinct Agent <agent@instinct.com>"])

        git(repo, env, "checkout", "-b", "nothing-added", "master")
        case("a branch that adds nothing is green", guard(repo, env, "master", "HEAD"), 0, ["no commit this branch adds"])

        case("a range that cannot be read is exit 2", guard(repo, env, "no-such-branch", "HEAD"), 2, ["cannot read the range"])

    print("self-test: " + ("all cases as expected" if ok else "a case did not behave"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
