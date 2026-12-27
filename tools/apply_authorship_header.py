#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Put the authorship header at the top of every source file, idempotently.

The header is a statement of authorship, not a lock: a public repository cannot
stop a copy, it can only make the copy attributable. This script makes the
attribution uniform and repeatable.

Run it from the repository root:

    python3 tools/apply_authorship_header.py            # write
    python3 tools/apply_authorship_header.py --check    # report only, exit 1 if any file lacks it

A file that already carries the header is skipped, so a second run changes
nothing. The comment style follows the file: // for Kotlin, Java and Gradle
scripts, # for Python and shell, and an XML comment after the declaration for
resource files - an XML comment before `<?xml ... ?>` is not a legal document.
"""
import os
import sys

TEXT = [
    "Copyright (c) 2026 Ahmed Magdy. All rights reserved.",
    "Proprietary and confidential. No copying, modification, distribution,",
    "or use in training any AI model without written permission.",
]
MARKER = "Copyright (c) 2026 Ahmed Magdy"
ROOTS = ["app/src", "tools", "build.gradle.kts", "settings.gradle.kts", "gradle.properties"]
SLASH = (".kt", ".kts", ".java", ".pro")
HASH = (".py", ".sh")


def wanted():
    for root in ROOTS:
        if os.path.isfile(root):
            yield root
            continue
        for dirpath, dirnames, filenames in os.walk(root):
            dirnames[:] = [d for d in dirnames if d not in ("build", ".gradle", ".git")]
            for name in sorted(filenames):
                if name.endswith(SLASH + HASH + (".xml",)):
                    yield os.path.join(dirpath, name)


def header_for(path):
    if path.endswith(SLASH):
        return "\n".join("// " + line for line in TEXT) + "\n\n"
    if path.endswith(HASH):
        return "\n".join("# " + line for line in TEXT) + "\n\n"
    return "<!--\n" + "\n".join("  " + line for line in TEXT) + "\n-->\n"


def insert(path, text):
    if path.endswith(".xml"):
        if "<?xml" in text.split("\n", 1)[0]:
            first, rest = text.split("\n", 1)
            return first + "\n" + header_for(path) + rest
    if path.endswith(HASH) and text.startswith("#!"):
        first, rest = text.split("\n", 1)
        return first + "\n" + header_for(path) + rest
    return header_for(path) + text


def repair(path, text):
    """Move a header that sits above a shebang back below it.

    A comment before `#!` is not a comment: the kernel reads the first line to
    find the interpreter, so a header placed above it turns an executable script
    into `OSError: Exec format error`. Same rule as the XML declaration, and it
    was learned the same way - by a guard that stopped running.
    """
    header = header_for(path)
    if text.startswith(header):
        rest = text[len(header):]
        if path.endswith(HASH) and rest.startswith("#!"):
            first, remainder = rest.split("\n", 1)
            return first + "\n" + header + remainder
    return text


def main():
    check_only = "--check" in sys.argv
    written = skipped = moved = 0
    for path in wanted():
        try:
            with open(path, encoding="utf-8") as fh:
                text = fh.read()
        except (OSError, UnicodeDecodeError):
            continue
        head = "\n".join(text.split("\n")[:12])
        if MARKER in head:
            fixed = repair(path, text)
            if fixed != text:
                with open(path, "w", encoding="utf-8") as fh:
                    fh.write(fixed)
                print("moved below the shebang: " + path)
                moved += 1
                continue
            skipped += 1
            continue
        if check_only:
            print("missing: " + path)
            written += 1
            continue
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(insert(path, text))
        written += 1
    verb = "would add" if check_only else "added"
    print("authorship header: %s %d file(s), %d already had it, %d examined" % (verb, written, skipped, written + skipped))
    return 1 if (check_only and written) else 0


if __name__ == "__main__":
    sys.exit(main())
