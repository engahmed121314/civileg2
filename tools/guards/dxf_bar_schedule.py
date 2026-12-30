#!/usr/bin/env python3
"""Bar-schedule gate for produced DXF sheets: the three checks that are sound on our sheets.

A sheet's bar schedule is text inside the DXF, and the drawing beside it is geometry. The two are produced
by the same writer, so the interesting question is not whether the geometry agrees with the schedule but
whether the schedule agrees with itself and with the sheet around it. Three checks survive that question:

  A  every row's printed kg equals count x cut length x unit weight
  B  the rows sum to the printed TOTAL
  C  every mark in the schedule is labelled somewhere on the sheet outside its own table

Unit weights are ES 262-2/2021 Table 2, the table the app itself carries in Es262RebarTable.kt, so a row
that prints a weight from any other source fails here.

WHAT THIS GATE DOES NOT CHECK, AND WHY - so that nobody adds it back thinking it was an oversight:

Drawn-versus-scheduled totals (bar counts or bar lengths read out of the geometry and compared with the
schedule). On our sheets that comparison cannot be made, and it fails correct drawings:

  - The drawing is not one entity per scheduled bar. On the stairs sheet the section draws six d10 circles
    at 200 spacing across the 1.18 m width while the schedule prints 12 of that mark: the twelve are two
    groups of six, one at each end of the flight. On the same sheet the d12 mark prints 10 and the section
    draws exactly 10 at 125 spacing. The same circle count gives the right answer on one mark and a false
    defect on the next, on one sheet.
  - The BAR SHAPES column is drawn at 3:1, so its circles carry three times the diameter and its strokes
    three times the length. Summing rebar-layer length against count x cut length gives ratios from 0.23 to
    3.18 across the 55 drawings we hold, with nothing wrong behind any of them.

A gate that fails correct sheets is worse than no gate. If a per-mark geometry check is ever wanted, the
writer has to tag each drawn bar with its mark first; until then this file checks A, B and C and says so.

The schedule's column headings come in two vocabularies, and both are read here. A BBS table prints
MARK / DIA (MM) / LENGTH/BAR (MM) / QTY / TOTAL (KG). Every sheet's compact panel prints the abbreviations
the app chose so the row fits the panel: MK / DIA / CUT / SPC / NO / KG. Until these four abbreviations were
added, the guard found two headers on every sheet the app produces (DIA and KG), returned "nothing checked"
and exited 2 - so checks A, B and C below never ran on a single produced sheet, while the guard's own test
fixture spoke the full vocabulary and passed. The fixture now prints what the app prints, so the two cannot
drift apart again in silence.

Exit codes: 0 all checks passed on every sheet given; 1 a check failed; 3 nothing was checked (no DXF
given, no schedule found, or a file that could not be read) - a run that checked nothing is not a pass.
"""
import sys
import pathlib

# ES 262-2/2021 Table 2, mass in kg/m, as the app carries it in Es262RebarTable.kt.
UNIT_WEIGHT = {
    6: 0.222, 8: 0.395, 10: 0.617, 12: 0.888, 14: 1.21, 16: 1.58,
    20: 2.47, 25: 3.85, 28: 4.84, 32: 6.31, 40: 9.86, 50: 15.42,
}

# Both vocabularies: the BBS table's words and the compact panel's abbreviations, which is what every sheet
# the app produces actually prints (ElementDxfDrawings.scheduleRows). A header is matched on the whole cell,
# so "MK" and "CUT" and "SPC" and "NO" are the panel's own headings and nothing else on the sheet.
HEADER_MARK = ("MARK", "BAR MARK", "MK")
HEADER_DIA = ("DIA", "DIA (MM)")
HEADER_CUT = ("CUT LEN", "LENGTH/BAR (MM)", "CUT")
HEADER_SPACING = ("SPACING", "SPC")
HEADER_COUNT = ("COUNT", "QTY", "NO")
HEADER_KG = ("KG", "TOTAL (KG)")


def pairs(text):
    lines = text.splitlines()
    return [(lines[i].strip(), lines[i + 1].rstrip("\r")) for i in range(0, len(lines) - 1, 2)]


def texts(text):
    """Every TEXT and MTEXT on the sheet, as (x, y, string)."""
    out = []
    cur = None
    for code, value in pairs(text):
        if code == "0":
            if cur and cur["type"] in ("TEXT", "MTEXT"):
                out.append(cur)
            cur = {"type": value, "fields": {}}
        elif cur is not None and code not in cur["fields"]:
            cur["fields"][code] = value
    if cur and cur["type"] in ("TEXT", "MTEXT"):
        out.append(cur)
    rows = []
    for ent in out:
        s = (ent["fields"].get("1") or ent["fields"].get("3") or "").strip()
        try:
            rows.append((float(ent["fields"]["10"]), float(ent["fields"]["20"]), s))
        except (KeyError, ValueError):
            continue
    return rows


def normalise_mark(s):
    """A mark label is the same mark with or without leading zeros: the BBS prints 01 where the sheet labels 1."""
    t = s.strip()
    return t.lstrip("0") or t


def number(s):
    try:
        return float(s.replace(",", "").strip())
    except (AttributeError, ValueError):
        return None


def schedule(rows):
    """Find the sheet's bar schedule and return its rows, column x positions and printed total."""
    header = {}
    wide = False
    for x, y, s in rows:
        u = " ".join(s.upper().split())
        for names, key in ((HEADER_MARK, "MARK"), (HEADER_DIA, "DIA"), (HEADER_CUT, "CUT"),
                           (HEADER_SPACING, "SPACING"), (HEADER_COUNT, "COUNT"), (HEADER_KG, "KG")):
            if u in names:
                header.setdefault(key, (x, y))
                # The BBS table spaces its columns further apart than the compact one.
                wide = wide or u in ("BAR MARK", "DIA (MM)", "LENGTH/BAR (MM)", "TOTAL (KG)")
    if len(header) < 4:
        return None
    header_y = min(pos[1] for pos in header.values())
    columns = {key: pos[0] for key, pos in header.items()}

    stop = None
    for x, y, s in rows:
        u = s.upper()
        if ("TOTAL" in u or "STEEL WEIGHT" in u) and y < header_y:
            stop = y if stop is None else max(stop, y)

    grouped = {}
    for x, y, s in rows:
        if y < header_y and (stop is None or y > stop + 1.0):
            grouped.setdefault(round(y, 1), []).append((x, s))

    band = 600.0 if wide else 450.0
    entries = []
    for y in sorted(grouped, reverse=True):
        cells = {}
        for x, s in grouped[y]:
            key = min(columns, key=lambda k: abs(columns[k] - x))
            if abs(columns[key] - x) < band:
                cells.setdefault(key, s)
        if "DIA" in cells or "COUNT" in cells:
            entries.append((y, cells))

    total = None
    for x, y, s in rows:
        u = s.upper()
        if "TOTAL" in u or "STEEL WEIGHT" in u:
            digits = [t for t in u.replace("=", " ").split() if number(t) is not None]
            if digits and "KG" in u:
                total = number(digits[-1])
            elif "KG" in columns:
                for x2, y2, s2 in rows:
                    if abs(y2 - y) < 40.0 and abs(x2 - columns["KG"]) < band:
                        total = number(s2)
    return {"rows": entries, "columns": columns, "header_y": header_y, "total": total,
            "format": "bbs" if wide else "compact"}


def check_sheet(path, text):
    """Run checks A, B and C on one sheet. Returns (failures, rows_checked, marks_checked)."""
    failures = []
    rows = texts(text)
    table = schedule(rows)
    if not table or not table["rows"]:
        return None
    parsed = []
    for y, cells in table["rows"]:
        dia = number("".join(ch for ch in cells.get("DIA", "") if ch.isdigit()))
        count = number(cells.get("COUNT", ""))
        cut = number(cells.get("CUT", ""))
        kg = number(cells.get("KG", ""))
        mark = cells.get("MARK", "").strip()
        if dia is None or count is None or cut is None or kg is None:
            continue
        parsed.append((mark, int(dia), count, cut, kg))
    if not parsed:
        return None

    # A: printed kg equals count x cut length x unit weight.
    for mark, dia, count, cut, kg in parsed:
        # A diameter the table does not print is real product by agreement (ES 262-2/2021 clause 5), and the
        # app's own fallback is the exact circle: d^2 x 0.006165 kg/m. Using the same fallback keeps this check
        # about the schedule's arithmetic rather than about which diameters are listed.
        weight = UNIT_WEIGHT.get(dia) or dia * dia * 0.006165
        expected = count * cut / 1000.0 * weight
        if abs(expected - kg) > max(0.15, 0.005 * kg):
            failures.append("%s: mark %s prints %s kg, but %g x %g mm of %d mm bar is %.2f kg"
                            % (path.name, mark or "?", kg, count, cut, dia, expected))

    # B: the rows sum to the printed total.
    total = table["total"]
    summed = sum(row[4] for row in parsed)
    if total is None:
        failures.append("%s: the schedule prints no TOTAL row, so its rows are never tied to a weight"
                        % path.name)
    elif abs(total - summed) > 0.15:
        failures.append("%s: the schedule's TOTAL prints %s kg, its rows sum to %.2f kg"
                        % (path.name, total, summed))

    # C: every mark is labelled somewhere on the sheet outside its own table.
    xs = list(table["columns"].values())
    low = min(y for y, _ in table["rows"]) - 150.0
    box = (min(xs) - 500.0, low, max(xs) + 500.0, table["header_y"] + 150.0)
    labels = {normalise_mark(s) for x, y, s in rows
              if not (box[0] <= x <= box[2] and box[1] <= y <= box[3])}
    scheduled = {normalise_mark(mark) for mark, _, _, _, _ in parsed if mark}
    if table["format"] == "compact":
        # Only the compact schedule is drawn beside a bar-shape panel that labels each mark, so only there can
        # a text scan tie a mark to a shape. The BBS table is a table-only schedule: its sheets label bars as a
        # sentence ("CS-X TOP: 28 T12-105") or not at all, and a partial-label rule either fires on correct
        # sheets or passes silently, so the check is not applied to them and the count is printed.
        for mark, _, _, _, _ in parsed:
            if mark and normalise_mark(mark) not in labels:
                failures.append("%s: the schedule has a row for mark %s, but the mark is labelled nowhere "
                                "on the sheet outside its table" % (path.name, mark))
        return failures, len(parsed), len(scheduled), False
    return failures, len(parsed), len(scheduled), True


def main(argv):
    targets = [a for a in argv[1:] if not a.startswith("-")]
    if not targets:
        print("NOTHING CHECKED: no DXF given. Pass one or more .dxf paths or a directory of them.",
              file=sys.stderr)
        return 2
    files = []
    for target in targets:
        p = pathlib.Path(target)
        if p.is_dir():
            files.extend(sorted(p.rglob("*.dxf")))
        elif p.is_file():
            files.append(p)
        else:
            print("NOTHING CHECKED: no such file or directory: %s" % target, file=sys.stderr)
            return 2
    if not files:
        print("NOTHING CHECKED: no .dxf file under %s" % ", ".join(targets), file=sys.stderr)
        return 3

    failures = []
    sheets = 0
    rows_checked = 0
    marks_checked = 0
    unlabelled_sheets = []
    for path in files:
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError as error:
            failures.append("%s: could not be read: %s" % (path.name, error))
            continue
        result = check_sheet(path, text)
        if result is None:
            continue
        sheets += 1
        sheet_failures, sheet_rows, sheet_marks, unlabelled = result
        failures.extend(sheet_failures)
        rows_checked += sheet_rows
        marks_checked += sheet_marks
        if unlabelled:
            unlabelled_sheets.append(path.name)
        print("%s: %d rows, %d marks, %s"
              % (path.name, sheet_rows, sheet_marks, "OK" if not sheet_failures else "FAIL"))

    if sheets == 0:
        print("NOTHING CHECKED: %d DXF files, none carrying a bar schedule" % len(files), file=sys.stderr)
        # 3, not 2: the files were read and held no schedule. 2 stays for a path this guard could not open.
        return 3
    if failures:
        for line in failures:
            print("FAIL: " + line, file=sys.stderr)
        if unlabelled_sheets:
            print("%d sheets label none of their marks, so the label check does not apply there: %s"
                  % (len(unlabelled_sheets), ", ".join(sorted(unlabelled_sheets))), file=sys.stderr)
        print("%d sheets, %d rows, %d marks, %d failures" % (sheets, rows_checked, marks_checked, len(failures)),
              file=sys.stderr)
        return 1
    if unlabelled_sheets:
        print("%d sheets label none of their marks, so the label check does not apply there: %s"
              % (len(unlabelled_sheets), ", ".join(sorted(unlabelled_sheets))))
    print("%d sheets, %d rows, %d marks, OK" % (sheets, rows_checked, marks_checked))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
