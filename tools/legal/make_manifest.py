#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Write a SHA-256 manifest of every tracked file at the current commit.

  python3 tools/legal/make_manifest.py > manifest.sha256

Each line is "<sha256>  <path>" for the committed content of one file, sorted by path, followed by a header
comment with the commit id and its author date. The manifest is a record of exactly what the tree contained at
that commit. It is made at release time and kept outside the repository (for example attached to a release), since
a manifest committed inside the tree would change that tree.
"""
import hashlib, subprocess, sys


def run(*args):
    return subprocess.run(args, capture_output=True, check=True).stdout


def main():
    commit = run("git", "rev-parse", "HEAD").decode().strip()
    date = run("git", "show", "-s", "--format=%aI", "HEAD").decode().strip()
    print("# commit %s" % commit)
    print("# author date %s" % date)
    for path in sorted(run("git", "ls-files", "-z").decode().split("\0")):
        if not path:
            continue
        blob = run("git", "show", "HEAD:" + path)
        print("%s  %s" % (hashlib.sha256(blob).hexdigest(), path))


if __name__ == "__main__":
    sys.exit(main())
