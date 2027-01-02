#!/usr/bin/env python3
"""Fail when a patch in an archive was cut against a tree its pre-images do not match.

A morning went on this: a lane cut five patches in a shallow clone with FETCH_HEAD checked out, so
its local branch still pointed at an old tree. Every patch's pre-image blob came from that old tree,
`git apply --check` passed against the same old tree, and the fold could not three-way any of them
because those blobs are not in the repository at all. The patch looked well-formed and applied to
the tree it was checked against; what was wrong was the tree.

So the check is: for every `diff --git a/<path>` line and the `index <pre>..<post>` line that
follows it, the base tree must actually carry <pre> at <path>. A new file (`index 0000000..`) must
not exist in the base tree; a deletion must.

The archive manifest says what to check:

    {
      "base_ref": "origin/master",
      "patches": [
        {"file": "0001-first.patch",  "base": "<commit or tree>"},
        {"file": "0002-second.patch", "base": "<the first patch's result tree>"}
      ]
    }

A base may be a commit that is an ancestor of base_ref, or the declared result tree of an earlier
patch in the same manifest. That second form is not hypothetical: a stacked patch's base is another
patch's result tree and is by definition not on master yet, so refusing it would refuse every
stacked archive. A base that is neither fails, and the message says which.

Usage:
    patch_base_matches_tree.py --manifest tools/patches/archive.json [--root .]

This is a procedure, not a gate: it is not in gates.txt. CI keeps no patch archive, so a gate there
could never measure anything, and a line in a list that reads "21 gates, 0 failures" while one of
them always says NOT MEASURED is the defect this lane exists to catch. The lane that holds the
archive runs it before every fold, which is the moment a bad base costs a morning.

Two lessons from writing its case test, both the same defect one level up: a checkout inside the test
removed the untracked archive directory and the failure read as a missing patch rather than as a
base; and a stale-base fixture that did not actually differ from the real base made the stale case
pass for the wrong reason. Whoever adds a case there should check that its failure case can fail.

With no manifest the run prints NOT MEASURED and exits 0. That is deliberate and it is the one
place in this guard that passes over nothing: CI has no patch archive, and a gate that fails every
run for the absence of an input nobody keeps in the tree is a gate that gets switched off. NOT
MEASURED is not clean, and it says so on its own line.
"""
import json
import pathlib
import re
import subprocess
import sys

DIFF = re.compile(r"^diff --git a/(\S+) b/(\S+)$")
INDEX = re.compile(r"^index ([0-9a-f]+)\.\.([0-9a-f]+)(?: \d+)?$")
EMPTY_BLOB = "0" * 7


def git(root, *args, check=False):
    done = subprocess.run(["git", "-C", str(root)] + list(args), capture_output=True, text=True)
    if check and done.returncode != 0:
        raise RuntimeError("git %s failed: %s" % (" ".join(args), done.stderr.strip()))
    return done


def resolve_tree(root, base):
    """The tree for a declared base: a commit's tree, or a tree id used as itself."""
    kind = git(root, "cat-file", "-t", base).stdout.strip()
    if kind == "commit":
        return git(root, "rev-parse", base + "^{tree}", check=True).stdout.strip(), True
    if kind == "tree":
        return base, False
    raise RuntimeError("%s is a %s, not a commit or a tree" % (base, kind or "missing object"))


def is_ancestor(root, commit, ref):
    return git(root, "merge-base", "--is-ancestor", commit, ref).returncode == 0


def pre_images(patch_text):
    """(path, pre-image hash) for every file hunk in the patch, in order."""
    found = []
    path = None
    for line in patch_text.splitlines():
        match = DIFF.match(line)
        if match:
            path = match.group(1)
            continue
        match = INDEX.match(line)
        if match and path is not None:
            found.append((path, match.group(1)))
            path = None
    return found


def check_patch(root, patch_path, base_tree):
    problems = []
    text = patch_path.read_text(encoding="utf-8", errors="replace")
    for path, pre in pre_images(text):
        if pre.startswith(EMPTY_BLOB):
            exists = git(root, "cat-file", "-e", "%s:%s" % (base_tree, path)).returncode == 0
            if exists:
                problems.append("%s: %s is new in the patch but exists in the base tree %s"
                                % (patch_path.name, path, base_tree[:12]))
            continue
        actual = git(root, "rev-parse", "%s:%s" % (base_tree, path))
        if actual.returncode != 0:
            problems.append("%s: %s is not in the base tree %s, so its pre-image %s is not in the repository"
                            % (patch_path.name, path, base_tree[:12], pre))
            continue
        if not actual.stdout.strip().startswith(pre):
            problems.append("%s: %s pre-image is %s but the base tree %s carries %s"
                            % (patch_path.name, path, pre, base_tree[:12], actual.stdout.strip()[:12]))
    return problems


def main(argv=None):
    argv = list(sys.argv[1:] if argv is None else argv)
    root = pathlib.Path(".").resolve()
    manifest_path = None
    while argv:
        flag = argv.pop(0)
        if flag == "--root" and argv:
            root = pathlib.Path(argv.pop(0)).resolve()
        elif flag == "--manifest" and argv:
            manifest_path = pathlib.Path(argv.pop(0))
        else:
            print("usage: patch_base_matches_tree.py --manifest <archive.json> [--root <repo>]")
            return 2

    if manifest_path is None:
        print("NOT MEASURED - no patch archive manifest given, so no patch was checked against a tree")
        return 0
    if not manifest_path.is_absolute():
        manifest_path = root / manifest_path
    if not manifest_path.is_file():
        print("NOT MEASURED - %s is not there, so no patch was checked against a tree" % manifest_path)
        return 0

    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except (ValueError, OSError) as error:
        print("MANIFEST %s: unreadable (%s)" % (manifest_path.name, error))
        return 1

    ref = manifest.get("base_ref", "HEAD")
    patches = manifest.get("patches", [])
    if not patches:
        print("MANIFEST %s: no patches listed - nothing was checked" % manifest_path.name)
        return 1

    declared_results = {entry.get("result") for entry in patches if entry.get("result")}
    problems = []
    checked = 0
    for entry in patches:
        name = entry.get("file")
        base = entry.get("base")
        if not name or not base:
            problems.append("a manifest entry is missing its file or its base: %r" % (entry,))
            continue
        patch_path = (manifest_path.parent / name).resolve()
        if not patch_path.is_file():
            problems.append("%s: listed in the manifest but not beside it" % name)
            continue
        try:
            base_tree, is_commit = resolve_tree(root, base)
        except RuntimeError as error:
            problems.append("%s: %s" % (name, error))
            continue
        if is_commit and not is_ancestor(root, base, ref):
            problems.append("%s: base %s is not an ancestor of %s" % (name, base[:12], ref))
            continue
        if not is_commit and base not in declared_results:
            problems.append("%s: base tree %s is not an ancestor of %s and is not another patch's declared result"
                            % (name, base[:12], ref))
            continue
        problems.extend(check_patch(root, patch_path, base_tree))
        checked += 1

    if problems:
        for problem in problems:
            print("FAIL %s" % problem)
        print("\n%d patch(es) checked, %d problem(s)" % (checked, len(problems)))
        return 1
    print("Patch bases: OK - %d patch(es) checked against their declared base trees" % checked)
    return 0


if __name__ == "__main__":
    sys.exit(main())
