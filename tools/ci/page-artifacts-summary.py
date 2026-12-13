#!/usr/bin/env python3
"""One line per page: how many of the five conditions hold, and which one did not.

Reads the artifacts a page-artifacts run uploaded, one directory per page, and prints a table a
human can act on. "Artifact step failed" is what made the 12 December nightly unreadable: fourteen
pages were red and the log named none of them.

  ./page-artifacts-summary.py <dir>      # dir holds page-<id>-artifacts/ folders

Conditions, in the order a page closes:
  calcs         the page designed at all (test_exit 0 and a report text)
  screen        the device screenshot exists
  PDF           the exported PDF exists
  drawing       the exported DXF exists
  input-change  an input was changed and the page responded

Exit 0 when every page is 5 of 5, 1 otherwise, so the job can be fatal without any extra logic.
"""
import os
import sys

CONDITIONS = ["calcs", "screen", "PDF", "drawing", "input-change"]


def read(path):
    try:
        with open(path, encoding="utf-8", errors="replace") as fh:
            return fh.read()
    except OSError:
        return ""


def parse_result(text):
    out = {}
    for line in text.splitlines():
        if "=" in line and not line.startswith("#"):
            k, _, v = line.partition("=")
            out[k.strip()] = v.strip()
    return out


def page_rows(root):
    rows = []
    for name in sorted(os.listdir(root)):
        if not name.startswith("page-") or not name.endswith("-artifacts"):
            continue
        page = name[len("page-"):-len("-artifacts")]
        d = os.path.join(root, name)
        res = parse_result(read(os.path.join(d, "result.txt")))
        has = lambda f: os.path.getsize(os.path.join(d, f)) > 0 if os.path.exists(os.path.join(d, f)) else False
        calcs = res.get("test_exit") == "0" and has("02-report.txt")
        screen = has("01-page.png")
        pdf = has("02-report.pdf")
        dxf = has("03-drawing.dxf")
        change = has("06-input-change.txt")
        got = [calcs, screen, pdf, dxf, change]
        missing = [c for c, g in zip(CONDITIONS, got) if not g]
        note = ""
        if res.get("missing") and res.get("missing") != "none":
            note = "missing:" + res["missing"]
        elif res.get("failed_steps") and res.get("failed_steps") != "none":
            note = "failed:" + res["failed_steps"]
        rows.append((page, sum(got), missing, note))
    return rows


def main(argv):
    root = argv[1] if len(argv) > 1 else "."
    rows = page_rows(root)
    if not rows:
        print("no page-<id>-artifacts directories under %s" % root)
        return 1
    width = max(len(r[0]) for r in rows)
    complete = 0
    for page, score, missing, note in rows:
        if score == 5:
            complete += 1
        tail = "" if not missing else "  no " + ", ".join(missing)
        if note:
            tail += "  (%s)" % note
        print("%-*s  %d of 5%s" % (width, page, score, tail))
    print("")
    print("%d of %d pages hold all five conditions" % (complete, len(rows)))
    return 0 if complete == len(rows) else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
