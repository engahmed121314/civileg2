#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Exit 0 only when the instrumentation run failed and every failure is the
emulator not launching the Activity ("No compose hierarchies found").

Any other failure, an unreadable report, or no failure at all exits 1, so a
real test failure is never retried away.
"""
import glob
import sys
import xml.etree.ElementTree as ET

PHRASE = "No compose hierarchies found"
ROOT = "app/build/outputs/androidTest-results"


def head_lines(text):
    """Message lines before the stack trace."""
    out = []
    for line in text.splitlines():
        if line.strip().startswith("at "):
            break
        if line.strip():
            out.append(line.strip())
    return out


def failure_is_launch_only(text):
    if PHRASE not in text:
        return False
    for line in head_lines(text):
        looks_like_error = (
            line.startswith("STEP ")
            or line.startswith("java.")
            or line.startswith("kotlin.")
            or line.startswith("androidx.")
            or "Exception:" in line
            or "Error:" in line
        )
        if looks_like_error and PHRASE not in line:
            return False
    return True


def main():
    files = glob.glob(ROOT + "/**/TEST-*.xml", recursive=True)
    if not files:
        print("no result xml found; not retrying")
        return 1
    failures = 0
    for path in files:
        try:
            tree = ET.parse(path)
        except ET.ParseError:
            print("unreadable report " + path + "; not retrying")
            return 1
        for case in tree.iter("testcase"):
            for kind in ("failure", "error"):
                for node in case.findall(kind):
                    failures += 1
                    text = (node.get("message") or "") + "\n" + (node.text or "")
                    if not failure_is_launch_only(text):
                        print("real failure in " + (case.get("classname") or "") + "." + (case.get("name") or "") + "; not retrying")
                        return 1
    if failures == 0:
        print("no failures in the report; not retrying")
        return 1
    print(str(failures) + " failure(s), all '" + PHRASE + "'; retrying once")
    return 0


if __name__ == "__main__":
    sys.exit(main())
