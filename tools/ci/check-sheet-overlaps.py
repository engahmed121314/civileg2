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

A PDF's boxes are per page: two boxes on different pages are not in one coordinate space and can
never overlap. This checker once compared the whole document as one space and reported 61 pairs on a
six-page report, every one of them a footer at the same height on two different pages. Boxes are now
keyed by page and only boxes on the same page are compared. A box that hangs past its own page edge
cannot be placed by that key, so it is reported as a page-edge box rather than dropped; pdftotext
clips at the media box and drops a word that sits wholly outside it, so what this sees is the
overhang, not text placed entirely off the sheet.

What this does not see: HATCH. A hatch keeps its boundary in a path-type flag rather than in a block, neither
app parser draws it, and this checker does not read it - so hatching is uncovered by design, not by accident.

Exit code: 0 when every file is clean, 1 when any overlap is reported, 2 when a file cannot be read.
2 is a failure, not a pass: a file this checker could not open was never checked, and a caller that
treats it as clean is reporting a verdict it does not have.
"""
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

ADVANCE = 0.62          # SheetText.ADVANCE_PER_HEIGHT: width of a character per unit of text height
# The estimate above is the sheet's own wrap metric, and it under-measures what a reader sees. On the plan2d
# sheet it puts the schedule headers 1.1 to 1.3 text heights apart, and the rendered raster has them on top of
# each other: measured with the font the raster draws with, three of those gaps are negative. So when ezdxf is
# importable - it is, in the job that renders the sheet - its measurement of each string is the width compared,
# and the estimate is only the fallback for a tree without it. The counts are printed either way, because a
# verdict measured on the fallback is weaker than one measured on the font and the caller should know which.
MIN_OVERLAP_PCT = 15.0  # shared area over the smaller box: the two strings are drawn through each other
# A clash a reader sees does not have to be a large share of the box. Two schedule headers that overlap by a third
# of a character are two words run together on the sheet, and on the plan2d sheet that is 6.7% of the smaller box -
# well under the area threshold, which is why the sheet came back clean with its headers on top of each other. So
# a pair also fails when the shared width reaches a quarter of the smaller text's height, measured on the width the
# font actually gives the string.
MIN_OVERLAP_WIDTH_H = 0.25
PAGE_EDGE_TOL = 1.0     # points a PDF box may hang past its page edge before it is reported
SCHEDULE_LAYER = re.compile(r"(?i)bbs|schedule|table")
TOTAL_ROW = re.compile(r"(?i)\btotal\b|grand\s*total|الإجمالي|اجمالي")
NOTE_MIN_CHARS = 25     # a sentence, not a label


def box(x, y, w, h):
    return (x, y, x + w, y + h)


def overlap_width_h(a, b):
    """Shared width of two boxes, in units of the smaller text's height: a quarter of a character is a clash."""
    h = min(a[3] - a[1], b[3] - b[1])
    if h <= 0:
        return 0.0
    iy = min(a[3], b[3]) - max(a[1], b[1])
    if iy <= 0:
        return 0.0
    ix = min(a[2], b[2]) - max(a[0], b[0])
    return ix / h if ix > 0 else 0.0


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
    """One piece of text with its box, and where it came from in the file.

    page is the 1-based page a PDF box sits on, and None for a DXF, whose entities share one space.
    """

    def __init__(self, text, b, where, layer="", page=None):
        self.text = text
        self.box = b
        self.where = where
        self.layer = layer
        self.page = page

    @property
    def is_schedule(self):
        return bool(SCHEDULE_LAYER.search(self.layer or ""))

    @property
    def is_total(self):
        return bool(TOTAL_ROW.search(self.text))

    @property
    def is_note(self):
        return not self.is_schedule and len(self.text.strip()) >= NOTE_MIN_CHARS


def _dxf_records(path):
    """(type, codes, line_no) for every entity, with the blocks kept by name.

    A DIMENSION keeps its lines and its number in the anonymous block it names, and an INSERT places a block. A
    reader that walks ENTITIES alone sees neither, so its verdict silently excludes every dimension number on the
    sheet - and once the renderer started drawing those numbers, a green from that reader would have covered
    everything except the text it had just made appear.
    """
    lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
    pairs = []
    i = 0
    while i + 1 < len(lines):
        pairs.append((lines[i].strip(), lines[i + 1].strip(), i + 1))
        i += 2
    blocks = {}
    entities = []
    section = ""
    current = None
    block_name = None

    def close():
        nonlocal current
        if current is None:
            return
        kind, codes, line_no = current
        if section == "BLOCKS" and block_name is not None and kind not in ("BLOCK", "ENDBLK"):
            blocks.setdefault(block_name, []).append(current)
        elif section == "ENTITIES":
            entities.append(current)
        current = None

    idx = 0
    while idx < len(pairs):
        code, value, line_no = pairs[idx]
        idx += 1
        if code == "0":
            close()
            current = (value, {}, line_no)
            if value == "ENDSEC":
                section = ""
            elif value == "ENDBLK":
                block_name = None
            continue
        if current is None:
            continue
        kind, codes, line_no = current
        if code == "2" and kind == "SECTION":
            section = value
            continue
        if code == "2" and kind == "BLOCK" and section == "BLOCKS":
            block_name = value
            continue
        if code not in codes:
            codes[code] = value
    close()
    return blocks, entities


def measured_widths(path):
    """Each text's rendered width, measured with the font the raster is drawn with, or None.

    ezdxf measures a TEXT against the same font metrics the drawing add-on rasterises with, so its width is
    the one a reader sees. Matching is by rounded insertion point and text, so an entity this cannot place is
    left on the estimate rather than given a width from the wrong row.
    """
    try:
        import ezdxf
        from ezdxf.tools.text_size import text_size
    except Exception:
        return None
    try:
        doc = ezdxf.readfile(str(path))
    except Exception:
        return None
    out = {}
    try:
        for e in doc.modelspace():
            if e.dxftype() != "TEXT":
                continue
            text = (e.dxf.text or "").strip()
            if not text:
                continue
            try:
                w = text_size(e).width
                ins = e.dxf.insert
            except Exception:
                continue
            if w and w > 0:
                out[(round(float(ins.x), 1), round(float(ins.y), 1), text)] = float(w)
    except Exception:
        return None
    return out


def dxf_items(path):
    """Every TEXT/MTEXT the sheet draws, including the ones a dimension or an insert keeps in a block."""
    blocks, entities = _dxf_records(path)
    items = []
    widths = measured_widths(path)
    measured = [0]

    def add_text(codes, line_no, kind, tx, ty, sx, sy, layer_default):
        text = (codes.get("1") or "").strip()
        try:
            x = float(codes.get("10", "0")) * sx + tx
            y = float(codes.get("20", "0")) * sy + ty
            h = float(codes.get("40", "0")) * abs(sx)
        except ValueError:
            return
        if text and h > 0:
            layer = codes.get("8", layer_default)
            w = None
            if widths is not None:
                w = widths.get((round(x, 1), round(y, 1), text))
            if w is not None:
                measured[0] += 1
            items.append(Item(text, box(x, y, w if w is not None else len(text) * ADVANCE * h, h),
                              f"{path.name}:{line_no - 1} ({kind} on layer {layer})", layer))

    def emit(kind, codes, line_no, tx=0.0, ty=0.0, sx=1.0, sy=1.0, depth=0):
        if kind in ("TEXT", "MTEXT"):
            add_text(codes, line_no, kind, tx, ty, sx, sy, "?")
            return
        if kind not in ("INSERT", "DIMENSION") or depth > 4:
            return
        name = codes.get("2")
        body = blocks.get(name)
        if not body:
            return
        if kind == "DIMENSION":
            # The block is written in the sheet's own coordinates, so it takes no insertion translation.
            bx = by = 0.0
            bsx = bsy = 1.0
        else:
            try:
                bx, by = float(codes.get("10", "0")), float(codes.get("20", "0"))
                bsx = float(codes.get("41", "1"))
                bsy = float(codes.get("42", "1"))
            except ValueError:
                bx = by = 0.0
                bsx = bsy = 1.0
        for child_kind, child_codes, child_line in body:
            emit(child_kind, child_codes, child_line, tx + bx, ty + by, sx * bsx, sy * bsy, depth + 1)

    for kind, codes, line_no in entities:
        emit(kind, codes, line_no)
    # Say which widths the verdict rests on: the font's, or the sheet's estimate.
    if widths is None:
        print(f"widths: {len(items)} from the sheet's estimate ({ADVANCE} of the text height); "
              f"ezdxf is not importable, so no string was measured against the font")
    else:
        print(f"widths: {measured[0]} of {len(items)} measured against the font, "
              f"{len(items) - measured[0]} on the sheet's estimate")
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
    """Every word with the box the PDF reader sees, via pdftotext -bbox, and the page it sits on."""
    with tempfile.TemporaryDirectory() as td:
        out = Path(td) / "b.xml"
        r = subprocess.run(["pdftotext", "-bbox", str(path), str(out)],
                           capture_output=True, text=True)
        if r.returncode != 0:
            raise RuntimeError("pdftotext failed: " + (r.stderr or "").strip())
        tree = ET.parse(out)
    ns = "{http://www.w3.org/1999/xhtml}"
    words = []
    for pno, page in enumerate(tree.iter(ns + "page"), start=1):
        try:
            size = (float(page.get("width")), float(page.get("height")))
        except (TypeError, ValueError):
            size = (0.0, 0.0)
        for w in page.iter(ns + "word"):
            t = (w.text or "").strip()
            if not t:
                continue
            x0, y0 = float(w.get("xMin")), float(w.get("yMin"))
            x1, y1 = float(w.get("xMax")), float(w.get("yMax"))
            words.append({"page": pno, "text": t, "box": box(x0, y0, x1 - x0, y1 - y0),
                          "page_size": size})
    return words


def pdf_page_edges(path):
    """Word boxes that hang past their own page edge, as items, so they are reported and not dropped.

    A page key can place every box that lies inside its page. A box that crosses the edge is the one
    case it cannot place, and text running off the sheet is a defect a reader sees: silence about it
    would be this checker passing over something it never placed.
    """
    out = []
    for w in pdf_words(path):
        pw, ph = w["page_size"]
        if pw <= 0 or ph <= 0:
            continue
        x0, y0, x1, y1 = w["box"]
        over = []
        if x0 < -PAGE_EDGE_TOL:
            over.append(f"{abs(x0):.1f}pt past the left edge")
        if y0 < -PAGE_EDGE_TOL:
            over.append(f"{abs(y0):.1f}pt past the bottom edge")
        if x1 > pw + PAGE_EDGE_TOL:
            over.append(f"{x1 - pw:.1f}pt past the right edge")
        if y1 > ph + PAGE_EDGE_TOL:
            over.append(f"{y1 - ph:.1f}pt past the top edge")
        if over:
            out.append(Item(w["text"], w["box"],
                            f"{path.name}:page {w['page']} box at ({x0:.0f},{y0:.0f})-({x1:.0f},{y1:.0f}) "
                            f"on a {pw:.0f}x{ph:.0f} page, " + ", ".join(over),
                            "page-edge", page=w["page"]))
    return out


def pdf_lines(path):
    """Words grouped into lines by baseline on the same page, so a line of notes is one item."""
    words = pdf_words(path)
    lines = []
    for w in words:
        pno, text, b = w["page"], w["text"], w["box"]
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
                          f"{path.name}:page {line['page']} line at y={y0:.0f}", "text",
                          page=line["page"]))
    return items


def pdf_word_conflicts(path):
    """Word boxes that sit on top of each other with different text, as (pct, textA, textB, where)."""
    words = pdf_words(path)
    out = []
    for i in range(len(words)):
        for j in range(i + 1, len(words)):
            a, b = words[i], words[j]
            if a["page"] != b["page"] or a["text"] == b["text"]:
                continue
            ba, bb = a["box"], b["box"]
            pct = overlap_pct(ba, bb)
            if pct >= MIN_OVERLAP_PCT:
                out.append((pct, a["text"], b["text"],
                            f"{path.name}:page {a['page']} at ({ba[0]:.0f},{ba[1]:.0f})"))
    out.sort(key=lambda t: -t[0])
    return out


def findings(items):
    out = []
    for i in range(len(items)):
        for j in range(i + 1, len(items)):
            a, b = items[i], items[j]
            if a.text == b.text:
                continue
            # Two boxes on different pages are in different coordinate spaces: their y values mean
            # nothing to each other, and comparing them is what produced 61 phantom pairs.
            if a.page is not None and b.page is not None and a.page != b.page:
                continue
            pct = overlap_pct(a.box, b.box)
            width_h = overlap_width_h(a.box, b.box)
            if pct >= MIN_OVERLAP_PCT or width_h >= MIN_OVERLAP_WIDTH_H:
                out.append((max(pct, width_h), a, b))
    out.sort(key=lambda t: -t[0])
    return out


def print_groups(notes, totals, items, extra=()):
    """Print the sheet questions, and say so when a question had nothing to answer."""
    for label, group in [("notes", notes), ("schedule total row", totals)] + list(extra):
        if not group:
            if label == "notes" or any(it.is_schedule or it.is_total for it in items):
                print(f"{label}: none")
            else:
                # "none" on a sheet with no schedule and no total row would read as a clean schedule.
                # It is a question this file cannot answer, and it says that instead.
                print(f"{label}: nothing to check (no total row and no schedule layer in this file)")
            continue
        for pct, a, b in group[:20]:
            share = overlap_pct(a.box, b.box)
            width_h = overlap_width_h(a.box, b.box)
            print(f"{label}: {share:.0f}% of the smaller box, {width_h:.2f} of a text height across  "
                  f"A={a.text[:70]!r}  B={b.text[:70]!r}")
            print(f"    {a.where}")
            print(f"    {b.where}")


def report(path):
    suffix = path.suffix.lower()
    if suffix == ".dxf":
        items = dxf_items(path)
        pairs = findings(items)
        notes = [p for p in pairs if p[1].is_note or p[2].is_note]
        totals = [p for p in pairs if p[1].is_total or p[2].is_total]
        print(f"== {path.name}: {len(items)} text lines, {len(pairs)} overlapping pairs")
        # The pairs that are neither a note nor a total row are named one by one, with the line each string is
        # drawn at: a count alone is a number the reader has to go and find, and on the plan2d sheet the four
        # behind that count are the schedule headers laid through each other.
        others = [p for p in pairs if p not in notes and p not in totals]
        print_groups(notes, totals, items, [("other overlapping text pairs", others)])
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
        # Every pair fails the file, not only the pairs that fall into one of the printed groups. A label laid
        # over another label is text on text whether or not it is a note or a total row, and printing the count
        # without failing on it is how a sheet with two schedule headers on top of each other came back clean.
        others = [p for p in pairs if p not in notes and p not in totals]
        return (notes + [(o[0], o[1], Item("drawn geometry", o[2], o[3])) for o in over] + others), totals

    if suffix == ".pdf":
        items = pdf_lines(path)
        pairs = findings(items)
        words = pdf_word_conflicts(path)
        edges = pdf_page_edges(path)
        pages = len({it.page for it in items})
        notes = [p for p in pairs if p[1].is_note or p[2].is_note]
        totals = [p for p in pairs if p[1].is_total or p[2].is_total]
        print(f"== {path.name}: {len(items)} text lines on {pages} pages, {len(pairs)} overlapping "
              f"line pairs within a page, {len(words)} word boxes on top of another word, "
              f"{len(edges)} boxes crossing a page edge")
        print_groups(notes, totals, items)
        for pct, ta, tb, where in words[:20]:
            print(f"stacked words: {pct:.0f}%  {ta!r} on {tb!r}  ({where})")
        for e in edges[:20]:
            print(f"crosses the page edge: {e.text[:50]!r}")
            print(f"    {e.where}")

        # A word drawn over another word is the same defect as a line drawn over a line, and in a PDF
        # the two runs often land on one baseline, where line boxes alone cannot see it.
        if words and not (notes or totals):
            print("notes: none at line level, but word boxes are stacked: see the pairs above")
        others = [p for p in pairs if p not in notes and p not in totals]
        if others:
            print_groups([], [], items, [("other overlapping line pairs", others)])
        return (notes or others or words or edges), totals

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

    def pdf_pages(path, pages):
        """A PDF with one page per entry; each page is a list of (text, y) runs at x=72."""
        n = len(pages)
        font = 3 + 2 * n
        objs = [None] * font
        objs[0] = "<</Type/Catalog/Pages 2 0 R>>"
        kids = " ".join(f"{3 + 2 * i} 0 R" for i in range(n))
        objs[1] = f"<</Type/Pages/Kids[{kids}]/Count {n}>>"
        for i, runs in enumerate(pages):
            content = "".join(f"BT /F1 10 Tf 72 {y} Td ({t}) Tj ET\n" for t, y in runs)
            objs[2 + 2 * i] = (f"<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]"
                               f"/Contents {4 + 2 * i} 0 R/Resources<</Font<</F1 {font} 0 R>>>>>>")
            objs[3 + 2 * i] = f"<</Length {len(content)}>>\nstream\n{content}endstream"
        objs[font - 1] = "<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>"
        body, offs = "%PDF-1.4\n", []
        for i, o in enumerate(objs, start=1):
            offs.append(len(body))
            body += f"{i} 0 obj\n{o}\nendobj\n"
        xref = len(body)
        body += f"xref\n0 {len(objs) + 1}\n0000000000 65535 f \n"
        body += "".join(f"{o:010d} 00000 n \n" for o in offs)
        body += f"trailer\n<</Size {len(objs) + 1}/Root 1 0 R>>\nstartxref\n{xref}\n%%EOF\n"
        Path(path).write_text(body)

    def pdf(path, runs):
        pdf_pages(path, [runs])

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
        # The same footer height on two different pages is not an overlap: two pages are two coordinate
        # spaces. This is the defect the page key fixes, as a fixture.
        pdf_pages(td / "twopage.pdf", [
            [("Note on page one: cover to the face of the bar", 800)],
            [("Note on page two: lap lengths follow the code", 800)],
        ])
        pdf_pages(td / "twopage_dirty.pdf", [
            [("Page one body text, nothing near it", 500)],
            [("Note one on page two: cover measured to the bar", 500),
             ("Note two on page two: lap lengths follow the code", 500)],
        ])
        # The plan2d schedule headers, as a fixture: two labels on one baseline, the second placed exactly where
        # the sheet's own 0.62-per-character estimate says the first one ends. On the estimate the two boxes only
        # touch; measured against the font the first label is wider and they are drawn through each other by about
        # a third of a character. A checker that reports this file clean is the checker that passed the sheet.
        dxf(td / "header.dxf", [
            ("TEXT", "TEXT", 0, 0, 130, "Symbol (mm)"),
            ("TEXT", "TEXT", round(len("Symbol (mm)") * ADVANCE * 130, 1), 0, 130, "A (mm)"),
        ])
        # A box that hangs past its page edge cannot be placed by the page key, so it is reported.
        pdf(td / "edge.pdf", [("Bottom of the sheet running long past the edge", 836)])

        def verdict(path):
            suffix = path.suffix
            if suffix == ".dxf":
                items = dxf_items(path)
                pairs = findings(items)
                notes = [p for p in pairs if p[1].is_note or p[2].is_note]
                totals = [p for p in pairs if p[1].is_total or p[2].is_total]
                drawn = dxf_drawing_boxes(path)
                over = [n for n in items if n.is_note for b, _ in drawn
                        if min(n.box[2], b[2] + 0.5) - max(n.box[0], b[0] - 0.5) > 0
                        and min(n.box[3], b[3] + 0.5) - max(n.box[1], b[1] - 0.5) > 0]
                others = [q for q in pairs if q not in notes and q not in totals]
                return bool(notes), bool(totals), bool(over), bool(others)
            items = pdf_lines(path)
            pairs = findings(items)
            notes = [p for p in pairs if p[1].is_note or p[2].is_note]
            totals = [p for p in pairs if p[1].is_total or p[2].is_total]
            edges = pdf_page_edges(path)
            others = [q for q in pairs if q not in notes and q not in totals]
            return bool(notes or others or pdf_word_conflicts(path) or edges), bool(totals), False, bool(others)

        # (a note is involved, a schedule total is involved, a note sits over drawn geometry, two other strings
        # collide). The last field is the one the plan2d sheet needed: a collision between two labels that are
        # neither a note nor a total used to be printed and then dropped, so the sheet passed.
        cases = {
            "dirty.dxf": (True, True, False, False),
            "clean.dxf": (False, False, False, False),
            "over.dxf": (False, False, True, False),
            "header.dxf": (False, False, False, True),
            "dirty.pdf": (True, False, False, False),
            "clean.pdf": (False, False, False, False),
            "twopage.pdf": (False, False, False, False),
            "twopage_dirty.pdf": (True, False, False, False),
            "edge.pdf": (True, False, False, False),
        }
        for name, want in cases.items():
            got = verdict(td / name)
            status = "ok" if got == want else "FAIL"
            if got != want:
                ok = False
            print(f"self-test {name}: {status} (notes={got[0]} total_row={got[1]} drawing={got[2]} "
                  f"other={got[3]}, wanted {want})")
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
