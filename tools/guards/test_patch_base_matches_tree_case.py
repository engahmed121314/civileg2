#!/usr/bin/env python3
"""patch_base_matches_tree must fail on a stale base and pass on a stacked one.

Both halves are how it goes wrong in practice. A patch cut in a shallow clone declares a tree it was
not cut from, and the pre-images are the tell; a stacked patch's base is the previous patch's result
tree and is by definition not on master, so a guard that refused it would refuse every stacked
archive. The fixtures are real git repositories with real patches, because a fabricated patch body
would not prove that the pre-image hashes are the ones git wrote.

Run: python3 tools/guards/test_patch_base_matches_tree_case.py
"""
import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

GUARD = Path(__file__).with_name("patch_base_matches_tree.py")


def git(root, *args):
    done = subprocess.run(["git", "-C", str(root)] + list(args), capture_output=True, text=True)
    if done.returncode != 0:
        raise RuntimeError("git %s: %s" % (" ".join(args), done.stderr.strip()))
    return done.stdout.strip()


def build_repo(root):
    """A repository with three commits, and two patches: one from master, one stacked on it."""
    git(root, "init", "-q", "-b", "master")
    git(root, "config", "user.name", "Case")
    git(root, "config", "user.email", "case@example.com")
    (root / "a.txt").write_text("one\n", encoding="utf-8")
    git(root, "add", "-A")
    git(root, "commit", "-qm", "first")
    first = git(root, "rev-parse", "HEAD")

    (root / "a.txt").write_text("one\ntwo\n", encoding="utf-8")
    git(root, "add", "-A")
    git(root, "commit", "-qm", "second")
    second = git(root, "rev-parse", "HEAD")

    (root / "a.txt").write_text("one\ntwo and a half\n", encoding="utf-8")
    (root / "b.txt").write_text("bee\n", encoding="utf-8")
    git(root, "add", "-A")
    git(root, "commit", "-qm", "third")
    third = git(root, "rev-parse", "HEAD")

    # The side branch exists before the archive does: a later checkout in the test removes the
    # untracked archive directory, and that failure reads as a missing patch rather than as a base.
    git(root, "checkout", "-q", "-b", "side", first)
    (root / "c.txt").write_text("see\n", encoding="utf-8")
    git(root, "add", "-A")
    git(root, "commit", "-qm", "side")
    side = git(root, "rev-parse", "HEAD")
    git(root, "checkout", "-q", "master")

    archive = root / "archive"
    archive.mkdir()
    # A patch cut from `second`.
    (root / "a.txt").write_text("one\ntwo\nthree\n", encoding="utf-8")
    git(root, "add", "-A")
    git(root, "commit", "-qm", "fourth")
    patch_one = git(root, "format-patch", "-1", "--stdout")
    (archive / "0001-four.patch").write_text(patch_one, encoding="utf-8")
    result_one = git(root, "rev-parse", "HEAD^{tree}")
    # A second patch, cut from the first patch's result: this is the stacked shape.
    (root / "b.txt").write_text("bee\ndouble bee\n", encoding="utf-8")
    git(root, "add", "-A")
    git(root, "commit", "-qm", "fifth")
    (archive / "0002-fifth.patch").write_text(git(root, "format-patch", "-1", "--stdout"), encoding="utf-8")
    result_two = git(root, "rev-parse", "HEAD^{tree}")
    return {"first": first, "second": second, "third": third, "side": side,
            "result_one": result_one, "result_two": result_two}


def run_guard(root, manifest=None):
    args = [sys.executable, str(GUARD), "--root", str(root)]
    if manifest is not None:
        (root / "archive").mkdir(exist_ok=True)
        path = root / "archive" / "archive.json"
        path.write_text(json.dumps(manifest), encoding="utf-8")
        args += ["--manifest", str(path)]
    return subprocess.run(args, capture_output=True, text=True)


def main():
    failures = []
    checks = []

    def check(name, condition, detail=""):
        checks.append(name)
        print(("ok   " if condition else "FAIL ") + name + (("  [" + detail + "]") if not condition and detail else ""))
        if not condition:
            failures.append(name)

    tree = Path(tempfile.mkdtemp(prefix="patch-base-"))
    try:
        shas = build_repo(tree)

        # 1. The patch's real base passes.
        result = run_guard(tree, {"base_ref": "master", "patches": [
            {"file": "0001-four.patch", "base": shas["third"], "result": shas["result_one"]}]})
        check("a patch cut from its declared base passes", result.returncode == 0, result.stdout[-400:])

        # 2. The same patch declaring an older base fails, and the message names the path and both hashes.
        result = run_guard(tree, {"base_ref": "master", "patches": [
            {"file": "0001-four.patch", "base": shas["second"], "result": shas["result_one"]}]})
        check("a stale base exits non-zero", result.returncode != 0, "exit %d" % result.returncode)
        check("the stale base names the path", "a.txt" in result.stdout, result.stdout[-400:])
        check("the stale base names both hashes", "pre-image is" in result.stdout and "carries" in result.stdout,
              result.stdout[-400:])

        # 3. A base commit that is not an ancestor of base_ref fails.
        result = run_guard(tree, {"base_ref": "master", "patches": [
            {"file": "0001-four.patch", "base": shas["side"], "result": shas["result_one"]}]})
        check("a base that is not an ancestor exits non-zero", result.returncode != 0, "exit %d" % result.returncode)
        check("the message says it is not an ancestor", "is not an ancestor of" in result.stdout, result.stdout[-400:])

        # 4. A stacked patch whose base is the earlier patch's declared result tree passes.
        stacked = dict(shas)
        result = run_guard(tree, {"base_ref": "master", "patches": [
            {"file": "0001-four.patch", "base": shas["third"], "result": stacked["result_one"]},
            {"file": "0002-fifth.patch", "base": stacked["result_one"], "result": stacked["result_two"]}]})
        check("a stacked patch on another patch's result tree passes", result.returncode == 0, result.stdout[-400:])

        # 5. No manifest is NOT MEASURED, not clean, and says so.
        result = run_guard(tree, None)
        check("no manifest exits zero", result.returncode == 0, "exit %d" % result.returncode)
        check("no manifest says NOT MEASURED", "NOT MEASURED" in result.stdout, result.stdout[-300:])

        # 6. A manifest that lists a patch which is not beside it fails.
        result = run_guard(tree, {"base_ref": "master", "patches": [
            {"file": "missing.patch", "base": shas["third"]}]})
        check("a missing patch file exits non-zero", result.returncode != 0, "exit %d" % result.returncode)
    finally:
        shutil.rmtree(tree, ignore_errors=True)

    if failures:
        print("\nFAILED: %d case(s): %s" % (len(failures), ", ".join(failures)))
        return 1
    print("\nAll %d checks pass." % len(checks))
    return 0


if __name__ == "__main__":
    sys.exit(main())
