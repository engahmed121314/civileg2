#!/usr/bin/env python3
"""Report text that lands on top of other text in an exported sheet.

The two questions this answers, per file, from the geometry in the file itself and never from the
source that drew it:

  notes     does the notes block overlap itself, or the drawing
  schedule  does the schedule's total row overlap a bar row

Usage:
    python3 tools/ci/check-sheet-overlaps.py path/to/report.pdf path/to/drawing.dxf

A DXF is read directly: every TEXT/MTEXT entity becomes a box from its insertion point, its height
and its text, on the character advance the sheet itself wraps to (SheetText.ADVANCE_PER_HEIGHT =
0.62 of the text height). A PDF goes through pdftotext -bbox, so the boxes are the ones the reader
sees. Overlap is measured as the shared area over the smaller of the two boxes, in per cent.

Exit code: 0 when every file is clean, 1 when any overlap is reported, 2 when a file cannot be read.
"""
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

ADVANCE = 0.62          # SheetText.ADVANCE_PER_HEIGHT: width of a character per unit of text height
MIN_OVERLAP_PCT = 15.0  # shared area over the smaller box; below this two boxes are touching, not stacked
SCHEDULE_LAYER = re.compile(r"(?i)bbs|schedule|table")
TOTAL_ROW = re.compile(r"(?i)\btotal\b|grand\s*total|الإجمالي|اجمالي")
NOTE_MIN_CHARS = 25     # a sentence, not a label


def box(x, y, w, h):
    return (x, y, x + w, y + h)


def overlap_pct(a, b):
    ix = min(a[2], b[2]) - max(a[0], b[0])
    iy = min(a[3], b[3]) - max(a[1], b[1])
    if ix <= 0 or iy <= 0:
        return 0.0
    inter = ix * iy
    area_a = (a[2] - a[0]) * (a[3] - a[1])
    area_b = (b[2] - b[0]) * (b[3] - b[1])
    smaller = min(area_a, area_b)
    return 100.0 * inter / smaller if smaller > 0 else 0.0


class Item:
    """One piece of text with its box, and where it came from in the file."""

    def __init__(self, text, b, where, layer=""):
        self.text = text
        self.box = b
        self.where = where
        self.layer = layer

    @property
    def is_schedule(self):
        return bool(SCHEDULE_LAYER.search(self.layer or ""))

    @property
    def is_total(self):
        return bool(TOTAL_ROW.search(self.text))

    @property
    def is_note(self):
        return not self.is_schedule and len(self.text.strip()) >= NOTE_MIN_CHARS


def dxf_items(path):
    """Every TEXT/MTEXT in the file as one line of text, with the line number of its entity start."""
    lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
    pairs = []
    i = 0
    while i + 1 < len(lines):
        pairs.append((lines[i].strip(), lines[i + 1].strip(), i + 1))
        i += 2
    items = []
    idx = 0
    while idx < len(pairs):
        code, value, line_no = pairs[idx]
        if code != "0" or value not in ("TEXT", "MTEXT"):
            idx += 1
            continue
        kind = value
        start = line_no - 1
        ent = {}
        idx += 1
        while idx < len(pairs) and pairs[idx][0] != "0":
            c, v, _ = pairs[idx]
            if c in ("1", "10", "20", "40", "8") and c not in ent:
                ent[c] = v
            elif c == "1":
                ent["1"] = v
            idx += 1
        text = (ent.get("1") or "").strip()
        try:
            x, y, h = float(ent.get("10", "0")), float(ent.get("20", "0")), float(ent.get("40", "0"))
        except ValueError:
            continue
        if text and h > 0:
            items.append(Item(text, box(x, y, len(text) * ADVANCE * h, h),
                              f"{path.name}:{start} ({kind} on layer {ent.get('8', '?')})",
                              ent.get("8", "")))
    return items


def dxf_drawing_boxes(path):
    """Bounding boxes of the drawn geometry, so a note can be checked against the drawing itself."""
    lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
    pairs = []
    i = 0
    while i + 1 < len(lines):
        pairs.append((lines[i].strip(), lines[i + 1].strip(), i + 1))
        i += 2
    out = []
    idx = 0
    while idx < len(pairs):
        code, value, line_no = pairs[idx]
        if code != "0" or value not in ("LINE", "CIRCLE", "ARC", "LWPOLYLINE", "POLYLINE", "SOLID"):
            idx += 1
            continue
        kind = value
        start = line_no - 1
        ent = {}
        idx += 1
        while idx < len(pairs) and pairs[idx][0] != "0":
            c, v, _ = pairs[idx]
            if c not in ent:
                ent[c] = v
            idx += 1
        try:
            if kind == "LINE":
                x0, y0 = float(ent.get("10", "0")), float(ent.get("20", "0"))
                x1, y1 = float(ent.get("11", "0")), float(ent.get("21", "0"))
                out.append((box(min(x0, x1), min(y0, y1), abs(x1 - x0), abs(y1 - y0)),
                            f"{path.name}:{start} ({kind})"))
            elif kind in ("CIRCLE", "ARC"):
                cx, cy, r = float(ent.get("10", "0")), float(ent.get("20", "0")), float(ent.get("40", "0"))
                out.append((box(cx - r, cy - r, 2 * r, 2 * r), f"{path.name}:{start} ({kind})"))
        except ValueError:
            continue
    return out


def pdf_words(path):
    """Every word with the box the PDF reader sees, via pdftotext -bbox."""
    with tempfile.TemporaryDirectory() as td:
        out = Path(td) / "b.xml"
        r = subprocess.run(["pdftotext", "-bbox", str(path), str(out)],
                           capture_output=True, text=True)
        if r.returncode != 0:
            raise RuntimeError("pdftotext failed: " + (r.stderr or "").strip())
        tree = ET.parse(out)
    words = []
    for pno, page in enumerate(tree.iter("{http://www.w3.org/1999/xhtml}page"), start=1):
        for w in page.iter("{http://www.w3.org/1999/xhtml}word"):
            t = (w.text or "").strip()
            if not t:
                continue
            x0, y0 = float(w.get("xMin")), float(w.get("yMin"))
            x1, y1 = float(w.get("xMax")), float(w.get("yMax"))
            words.append((pno, t, box(x0, y0, x1 - x0, y1 - y0)))
    return words


def pdf_lines(path):
    """Words grouped into lines by baseline, so a line of notes is one item, the way a reader sees it."""
    words = pdf_words(path)
    lines = []
    for pno, text, b in words:
        placed = False
        for line in lines:
            if line["page"] == pno and abs(line["y"] - b[1]) <= 1.5:
                line["words"].append((b[0], text, b))
                line["y"] = min(line["y"], b[1])
                placed = True
                break
        if not placed:
            lines.append({"page": pno, "y": b[1], "words": [(b[0], text, b)]})
    items = []
    for line in lines:
        line["words"].sort(key=lambda t: t[0])
        text = " ".join(w[1] for w in line["words"])
        x0 = min(w[2][0] for w in line["words"])
        y0 = min(w[2][1] for w in line["words"])
        x1 = max(w[2][2] for w in line["words"])
        y1 = max(w[2][3] for w in line["words"])
        items.append(Item(text, box(x0, y0, x1 - x0, y1 - y0),
                          f"{path.name}:page {line['page']} line at y={y0:.0f}", "text"))
    return items


def pdf_word_conflicts(path):
    """Word boxes that sit on top of each other with different text, as (pct, textA, textB, where)."""
    words = pdf_words(path)
    out = []
    for i in range(len(words)):
        for j in range(i + 1, len(words)):
            pno_a, ta, ba = words[i]
            pno_b, tb, bb = words[j]
            if pno_a != pno_b or ta == tb:
                continue
            pct = overlap_pct(ba, bb)
            if pct >= MIN_OVERLAP_PCT:
                out.append((pct, ta, tb, f"{path.name}:page {pno_a} at ({ba[0]:.0f},{ba[1]:.0f})"))
    out.sort(key=lambda t: -t[0])
    return out


def findings(items):
    out = []
    for i in range(len(items)):
        for j in range(i + 1, len(items)):
            a, b = items[i], items[j]
            if a.text == b.text:
                continue
            pct = overlap_pct(a.box, b.box)
            if pct >= MIN_OVERLAP_PCT:
                out.append((pct, a, b))
    out.sort(key=lambda t: -t[0])
    return out


def report(path):
    suffix = path.suffix.lower()
    if suffix == ".dxf":
        items = dxf_items(path)
        pairs = findings(items)
        notes = [p for p in pairs if p[1].is_note or p[2].is_note]
        totals = [p for p in pairs if (p[1].is_total and p[1].is_schedule) or (p[2].is_total and p[2].is_schedule)]
        print(f"== {path.name}: {len(items)} text lines, {len(pairs)} overlapping pairs")
        for label, group in (("notes", notes), ("schedule total row", totals)):
            if not group:
                print(f"{label}: none")
                continue
            for pct, a, b in group[:20]:
                print(f"{label}: {pct:.0f}%  A={a.text[:70]!r}  B={b.text[:70]!r}")
                print(f"    {a.where}")
                print(f"    {b.where}")
        if len(notes) + len(totals) < len(pairs):
            print(f"other overlapping text pairs: {len(pairs) - len(notes) - len(totals)}")
        # A note laid over the drawing is the other half of the question, and only the DXF can answer
        # it: a PDF carries no geometry a text extractor can see.
        drawn = dxf_drawing_boxes(path)
        over = []
        for note in [it for it in items if it.is_note]:
            for b, where in drawn:
                # A drawn line has no area, so the shared-area metric says nothing about it. What
                # matters is how much of the note's own band the drawing cuts through: the line is
                # given a half-unit of stroke on each side and the intersection is measured against
                # the note box.
                lb = (b[0] - 0.5, b[1] - 0.5, b[2] + 0.5, b[3] + 0.5)
                ix = min(note.box[2], lb[2]) - max(note.box[0], lb[0])
                iy = min(note.box[3], lb[3]) - max(note.box[1], lb[1])
                if ix > 0 and iy > 0:
                    note_area = (note.box[2] - note.box[0]) * (note.box[3] - note.box[1])
                    pct = 100.0 * (ix * iy) / note_area if note_area > 0 else 0.0
                    if pct >= 5.0:
                        over.append((pct, note, b, where))
        if not over:
            print("notes over the drawing: none")
        else:
            for pct, note, b, where in over[:20]:
                print(f"notes over the drawing: {pct:.0f}% of the note  {note.text[:70]!r}")
                print(f"    {note.where}")
                print(f"    {where}")
        return notes + [(o[0], o[1], Item("drawn geometry", o[2], o[3])) for o in over], totals

    if suffix == ".pdf":
        items = pdf_lines(path)
        pairs = findings(items)
        words = pdf_word_conflicts(path)
        notes = [p for p in pairs if p[1].is_note or p[2].is_note]
        totals = [p for p in pairs if (p[1].is_total and p[1].is_schedule) or (p[2].is_total and p[2].is_schedule)]
        print(f"== {path.name}: {len(items)} text lines, {len(pairs)} overlapping line pairs, "
              f"{len(words)} word boxes on top of another word")
        for label, group in (("notes", notes), ("schedule total row", totals)):
            if not group:
                print(f"{label}: none")
                continue
            for pct, a, b in group[:20]:
                print(f"{label}: {pct:.0f}%  A={a.text[:70]!r}  B={b.text[:70]!r}")
                print(f"    {a.where}")
                print(f"    {b.where}")
        for pct, ta, tb, where in words[:20]:
            print(f"stacked words: {pct:.0f}%  {ta!r} on {tb!r}  ({where})")
        if len(notes) + len(totals) < len(pairs):
            print(f"other overlapping line pairs: {len(pairs) - len(notes) - len(totals)}")
        # A word drawn over another word is the same defect as a line drawn over a line, and in a PDF
        # the two runs often land on one baseline, where line boxes alone cannot see it.
        if words and not (notes or totals):
            print("notes: none at line level, but word boxes are stacked: see the pairs above")
        return notes or words, totals

    print(f"{path}: not a .pdf or .dxf")
    return None


def _self_test():
    """Fixtures written here, so the checks can be verified without a device or a build."""
    import tempfile
    ok = True

    def dxf(path, entities):
        out = ["0", "SECTION", "2", "ENTITIES"]
        for e in entities:
            if e[0] == "LINE":
                _, layer, x0, y0, x1, y1 = e
                out += ["0", "LINE", "8", layer, "10", str(x0), "20", str(y0), "11", str(x1), "21", str(y1)]
            else:
                _, layer, x, y, h, text = e
                out += ["0", "TEXT", "8", layer, "10", str(x), "20", str(y), "40", str(h), "1", text]
        out += ["0", "ENDSEC", "0", "EOF"]
        Path(path).write_text("\n".join(out))

    def pdf(path, runs):
        content = "".join(f"BT /F1 10 Tf 72 {y} Td ({t}) Tj ET\n" for t, y in runs)
        objs = ["<</Type/Catalog/Pages 2 0 R>>", "<</Type/Pages/Kids[3 0 R]/Count 1>>",
                "<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>",
                f"<</Length {len(content)}>>\nstream\n{content}endstream",
                "<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>"]
        body, offs = "%PDF-1.4\n", []
        for i, o in enumerate(objs, start=1):
            offs.append(len(body))
            body += f"{i} 0 obj\n{o}\nendobj\n"
        xref = len(body)
        body += f"xref\n0 {len(objs) + 1}\n0000000000 65535 f \n"
        body += "".join(f"{o:010d} 00000 n \n" for o in offs)
        body += f"trailer\n<</Size {len(objs) + 1}/Root 1 0 R>>\nstartxref\n{xref}\n%%EOF\n"
        Path(path).write_text(body)

    note = "Note one: cover to reinforcement is measured to the face of the bar"
    with tempfile.TemporaryDirectory() as td:
        td = Path(td)
        dxf(td / "dirty.dxf", [
            ("TEXT", "TEXT", 100, 500, 3.5, note),
            ("TEXT", "TEXT", 100, 500, 3.5, "Note two: lap lengths follow the selected code"),
            ("0_BBS_TABLE", "0_BBS_TABLE", 100, 300, 3.5, "B1 4T16 2.10 m 3.30 kg"),
            ("0_BBS_TABLE", "0_BBS_TABLE", 100, 300, 3.5, "TOTAL 12 bars 24.6 kg"),
        ])
        dxf(td / "clean.dxf", [
            ("TEXT", "TEXT", 100, 500, 3.5, note),
            ("TEXT", "TEXT", 100, 490, 3.5, "Note two: lap lengths follow the selected code"),
            ("0_BBS_TABLE", "0_BBS_TABLE", 100, 300, 3.5, "B1 4T16 2.10 m 3.30 kg"),
            ("0_BBS_TABLE", "0_BBS_TABLE", 100, 290, 3.5, "TOTAL 12 bars 24.6 kg"),
        ])
        dxf(td / "over.dxf", [
            ("TEXT", "TEXT", 100, 500, 3.5, note),
            ("LINE", "DRAWING", 90, 501, 400, 501),
        ])
        pdf(td / "dirty.pdf", [("Hello overlapping note text", 700), ("Different words drawn on top", 700)])
        pdf(td / "clean.pdf", [("Hello overlapping note text", 700), ("Different words drawn on top", 680)])

        def verdict(path):
            suffix = path.suffix
            if suffix == ".dxf":
                items = dxf_items(path)
                pairs = findings(items)
                notes = [p for p in pairs if p[1].is_note or p[2].is_note]
                totals = [p for p in pairs if (p[1].is_total and p[1].is_schedule) or (p[2].is_total and p[2].is_schedule)]
                drawn = dxf_drawing_boxes(path)
                over = [n for n in items if n.is_note for b, _ in drawn
                        if min(n.box[2], b[2] + 0.5) - max(n.box[0], b[0] - 0.5) > 0
                        and min(n.box[3], b[3] + 0.5) - max(n.box[1], b[1] - 0.5) > 0]
                return bool(notes), bool(totals), bool(over)
            items = pdf_lines(path)
            pairs = findings(items)
            notes = [p for p in pairs if p[1].is_note or p[2].is_note]
            totals = [p for p in pairs if (p[1].is_total and p[1].is_schedule) or (p[2].is_total and p[2].is_schedule)]
            return bool(notes or pdf_word_conflicts(path)), bool(totals), False

        cases = {
            "dirty.dxf": (True, True, False),
            "clean.dxf": (False, False, False),
            "over.dxf": (False, False, True),
            "dirty.pdf": (True, False, False),
            "clean.pdf": (False, False, False),
        }
        for name, want in cases.items():
            got = verdict(td / name)
            status = "ok" if got == want else "FAIL"
            if got != want:
                ok = False
            print(f"self-test {name}: {status} (notes={got[0]} total_row={got[1]} drawing={got[2]}, wanted {want})")
    print("self-test: " + ("all cases as expected" if ok else "a case did not behave"))
    return 0 if ok else 1


def main(argv):
    if argv and argv[0] == "--self-test":
        return _self_test()
    if not argv:
        print(__doc__)
        return 2
    bad = 0
    dirty = 0
    for arg in argv:
        p = Path(arg)
        if not p.is_file():
            print(f"{arg}: no such file")
            bad = 1
            continue
        try:
            got = report(p)
        except Exception as e:
            print(f"{arg}: cannot read: {e}")
            bad = 1
            continue
        if got is None:
            bad = 1
        elif got[0] or got[1]:
            dirty = 1
    return 2 if bad else (1 if dirty else 0)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
