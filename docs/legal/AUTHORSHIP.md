# Authorship evidence

Copyright holder: Ahmed Magdy. See `LICENSE` and `NOTICE`.

This describes how the repository records who owns the code. It changes no behaviour and no build output.

## 1. Notice
`NOTICE` names the holder and the year. `LICENSE` states that the repository is public for viewing only.

## 2. Header line in each source file (`tools/legal/copyright_headers.py`)
One comment line at the top of each tracked `.kt`, `.kts`, `.java`, `.py` and `.sh` file:

    Copyright (c) 2026 Ahmed Magdy. All rights reserved. See LICENSE.

- `python3 tools/legal/copyright_headers.py` reports counts and changes nothing.
- `--check` exits 1 when a file lacks the line. `--apply` adds it where missing and is safe to run twice.
- It is a comment, so compiled code, resources and strings are unchanged. Line numbers inside each touched file move
  down by one, so a quoted stack trace or lint line differs by one.
- Files starting with a shebang line and generated paths are skipped.
- Applying it touches every source file, so it conflicts with any open branch. It is applied last, after the open
  pull requests are merged.

## 3. Manifest of the tree (`tools/legal/make_manifest.py`)
A list of SHA-256 hashes of every tracked file at one commit, with the commit id and date. It is generated at release
time and kept outside the tree (attached to a release). If a copy of the code appears, the hashes show which files
are identical to the committed ones. A free OpenTimestamps proof of the manifest file can be added to fix its date.

## 4. Commit history
The commit history carries author and committer dates. Several author identities appear in it, so it is supporting
evidence next to the header line and the manifest, not the only record.

## Not used
Hidden markers inside strings, output or calculation code. They could change behaviour or output and are not
proposed.
