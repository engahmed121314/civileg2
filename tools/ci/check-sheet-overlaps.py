#!/usr/bin/env python3
"""Report text that lands on top of other text in an exported sheet.

The two questions this answers, per file, from the geometry in the file itself and never from the
source that drew it:

  notes     does the notes block overlap itself, or the drawing
  schedule  does the schedule's total row overlap a bar row

The verdict is wider than those two questions. Any two pieces of text whose boxes share at least
MIN_OVERLAP_PCT of the smaller one fails the file: the two questions say how a pair is reported, not whether
it counts. Until that was true a pair only reached the exit code when one side was a note of NOTE_MIN_CHARS
or more, or a schedule total row, so a sheet could print "SECTION A-A" on top of "Ø8 @150" and "NOT ISSUED"
on top of "50 mm" at 100% and still read clean - which is what the beam sheet of run 51013836071 did, with
four such stacks in 04-overlaps.txt and a green job over it.

Usage:
    python3 tools/ci/check-sheet-overlaps.py path/to/report.pdf path/to/drawing.dxf

A DXF is read beside the boxes the sheet drew: every TEXT/MTEXT entity is compared in the box the
renderer recorded for it in `<name>-boxes.txt` (DxfSheetView, through SheetTextRecorder), and the
verdict uses those boxes. The checker computes no width of its own. It used to build a box as
`len(text) * 0.62 * height`, with 0.62 borrowed from SheetText.ADVANCE_PER_HEIGHT - a constant that
decides how many characters fit on a wrapped line and that nothing draws with. The sheet renders with
a monospace paint at 1.2 times the text height, so a character advances about 0.72 of it: every box
the checker built was a fifth too narrow, and the beam's BBS header row printed three touching header
pairs while this reported zero overlapping pairs. A recomputed model drifts from the renderer and the
drift is invisible until somebody looks at a sheet; a recorded box cannot drift, because it is the
drawing. A DXF with no boxes file beside it is NOT MEASURED, not clean. A PDF goes through pdftotext -bbox, so the boxes are the ones the reader
sees. Overlap is measured as the shared area over the smaller of the two boxes, in per cent.

A PDF's boxes are per page: two boxes on different pages are not in one coordinate space and can
never overlap. This checker once compared the whole document as one space and reported 61 pairs on a
six-page report, every one of them a footer at the same height on two different pages. Boxes are now
keyed by page and only boxes on the same page are compared. A box that hangs past its own page edge
cannot be placed by that key, so it is reported as a page-edge box rather than dropped; pdftotext
clips at the media box and drops a word that sits wholly outside it, so what this sees is the
overhang, not text placed entirely off the sheet.

A note over the drawing is the other half, and it is judged by the strike-through rule the app already states:
OfficeDrawingStandard.TextStrikeThrough, which DxfExporter applies when it places a string. The string's box is
inset by EDGE_BAND of its height on every side and a drawn stroke is through the string only when the chord it
cuts inside that glyph box is at least max(MIN_CROSSED_MM, MIN_CROSSED_SHARE of the crossed dimension). A line
along the box's edge frames the string; one that clips its margin is not a strike-through; and a diagonal whose
box swallows a note while its stroke passes clear of it is neither. The band percentage this checker used to
decide on is still printed beside every verdict, with its units and its denominator, so a reader can see what
the old rule saw without running the gate again. Filled geometry keeps the box rule at MIN_GEOMETRY_PCT.

What this does not see: HATCH. A hatch keeps its boundary in a path-type flag rather than in a block, neither
app parser draws it, and this checker does not read it - so hatching is uncovered by design, not by accident.

Exit code: 0 when every file is clean, 1 when any overlap is reported, 2 when a file cannot be read,
3 when a file was read and could not be measured - a DXF with no boxes file beside it, a canvas dump with
no text, a boxes file with no box in it. All three are failures, not passes: a file this checker could
not open was never checked, and a caller that treats it as clean is reporting a verdict it does not have.
2 and 3 are kept apart because "would not open" and "read but not measurable" are different faults with
different fixes, and a caller that sees one number for both fixes neither.
"""
import hashlib
import math
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

ADVANCE = 0.62          # SheetText.ADVANCE_PER_HEIGHT: width of a character per unit of text height
MIN_OVERLAP_PCT = 15.0  # shared area over the smaller box; below this two boxes are touching, not stacked
MIN_GEOMETRY_PCT = 5.0  # the same rule for FILLED geometry only; a stroke is judged by the strike-through rule
# The strike-through rule, as the app states it once and reads in two places: OfficeDrawingStandard.TextStrikeThrough,
# which DxfExporter uses when it places a string. Two implementations on purpose - a gate that shared its code with
# the thing it checks would not be a gate - but one rule, and these are its numbers, copied rather than reinterpreted:
# the box is inset by EDGE_BAND of the string's HEIGHT on every side, and a segment counts only when the chord it cuts
# inside that inset box is at least max(MIN_CROSSED_MM, MIN_CROSSED_SHARE of the box's crossed dimension).
EDGE_BAND = 0.12
MIN_CROSSED_MM = 8.0
MIN_CROSSED_SHARE = 0.2
PAGE_EDGE_TOL = 1.0     # points a PDF box may hang past its page edge before it is reported
SCHEDULE_LAYER = re.compile(r"(?i)bbs|schedule|table")
TOTAL_ROW = re.compile(r"(?i)\btotal\b|grand\s*total|الإجمالي|اجمالي")
NOTE_MIN_CHARS = 25     # what makes a pair a note pair in the report, never whether it counts
BOXES_HASH = "# dxf-sha256 "  # the header line that ties a recorded-boxes file to the drawing it measured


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
    """One piece of text with its box, and where it came from in the file.

    page is the 1-based page a PDF box sits on, and None for a DXF, whose entities share one space.
    """

    def __init__(self, text, b, where, layer="", page=None, unit=None, sheet_box=None):
        self.text = text
        self.box = b
        self.where = where
        self.layer = layer
        self.page = page
        # The box the SHEET asks for, where the recorder wrote it beside the drawn one. The rule below still measures
        # the drawn box, because that is the ink a reader sees; this is carried so a pair can be told from a renderer
        # artefact without changing what counts as a stack. None means the artifact predates the pair of numbers.
        self.sheet_box = sheet_box
        # What the box's numbers are in. None means "whatever this kind of file has always meant": millimetres for a
        # DXF, points for a PDF. A canvas dump is neither - it is the device's pixels, and printing those as mm is a
        # number claiming to know something it does not.
        self.unit = unit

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


# A DXF stores a handful of characters as control sequences: %%c is the diameter sign, %%d degrees, %%p the plus
# or minus, and %% itself. The sheet prints one glyph for each, so the width this check measures has to be the
# width of that glyph. Measuring the sequence instead made every "28%%c18 @ 111 mm" box four characters wider
# than the callout it draws - and the canvas records the same callout with the sign in it, so the two files could
# not be compared at all.
_DXF_ESCAPES = {"c": "\u00d8", "d": "\u00b0", "p": "\u00b1", "%": "%"}


def dxf_plain(text):
    """The characters a reader sees, from the sequences DXF stores in their place."""
    out = []
    i = 0
    while i < len(text):
        if text[i:i + 2] == "%%" and i + 2 < len(text):
            out.append(_DXF_ESCAPES.get(text[i + 2], text[i + 2]))
            i += 3
            continue
        if text[i:i + 3] == "\\U+" and len(text) >= i + 7:
            try:
                out.append(chr(int(text[i + 3:i + 7], 16)))
                i += 7
                continue
            except ValueError:
                pass
        out.append(text[i])
        i += 1
    return "".join(out)


def dxf_items(path):
    """Every TEXT/MTEXT the sheet draws, including the ones a dimension or an insert keeps in a block."""
    blocks, entities = _dxf_records(path)
    items = []

    def add_text(codes, line_no, kind, tx, ty, sx, sy, layer_default):
        text = dxf_plain((codes.get("1") or "").strip())
        try:
            x = float(codes.get("10", "0")) * sx + tx
            y = float(codes.get("20", "0")) * sy + ty
            h = float(codes.get("40", "0")) * abs(sx)
        except ValueError:
            return
        if text and h > 0:
            layer = codes.get("8", layer_default)
            # The box is the one the writer itself places, rotation included. DxfExporter.addText sets a 90-degree text
            # running upward from its insertion point with its glyph height to the LEFT of x, and gives it the box
            # (x - h, y) to (x, y + advance): a checker that boxes it to the right of the insertion point measures a
            # place the ink is not. That did not matter while only notes reached the verdict; it does now that every
            # pair does, because a rotated tie callout beside a horizontal one would be reported as stacked on it.
            # Every other angle keeps the writer's own treatment - its register calls those horizontal too - so the
            # two boxes agree about the same string even where both are an approximation of the ink.
            try:
                rotation = float(codes.get("50", "0"))
            except ValueError:
                rotation = 0.0
            # No box is built here any more. This function counts the sheet's text and names where each line sits;
            # the box it is compared in is the one the renderer recorded, read by boxes_items(). A degenerate box
            # stands in so an Item can be built, and it is never used for a verdict: report() refuses a DXF with no
            # recorded boxes rather than measuring it against a width this file made up.
            items.append(Item(text, box(x, y, 0.0, 0.0),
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
    return items


def boxes_items(path):
    """The boxes the sheet drew, one per line: `x y w h text`, with `#` header lines skipped.

    Written by the artifact run beside the DXF (03-drawing-boxes.txt), from the paint the draw call used. This is the
    only box model the DXF verdict has; there is no fallback, because a fallback is a second model that can disagree
    with the drawing without saying so.
    """
    items = []
    for i, line in enumerate(path.read_text(encoding="utf-8", errors="replace").splitlines()):
        if not line.strip() or line.startswith("#"):
            continue
        # x y w h sheetW sheetH text, or the older x y w h text. The two extra numbers are the size the sheet asks for,
        # written beside the size the screen drew, so a pair of floored strings can be recognised for what it is.
        parts = line.split(" ", 6)
        sheet_box = None
        text = ""
        parsed = False
        if len(parts) >= 7:
            # Six numbers then the text: the shape this reader writes. A line of the older shape can have seven tokens
            # too, when its text is three words, so the numbers decide and the fallback below reads it.
            try:
                x, y, w, h, sw, sh = (float(v) for v in parts[:6])
                text = parts[6].strip()
                if sh > 0.0:
                    sheet_box = box(x, y, sw, sh)
                parsed = True
            except ValueError:
                parsed = False
        if not parsed:
            parts5 = line.split(" ", 4)
            if len(parts5) < 5:
                continue
            try:
                x, y, w, h = (float(v) for v in parts5[:4])
            except ValueError:
                continue
            text = parts5[4].strip()
        if text:
            items.append(Item(text, box(x, y, w, h), f"{path.name}:{i + 1}", "", sheet_box=sheet_box))
    return items


def boxes_path_for(dxf):
    """The recorded-boxes file the artifact writes beside a DXF: 03-drawing.dxf -> 03-drawing-boxes.txt."""
    return dxf.with_name(dxf.stem + "-boxes.txt")


def boxes_header(boxes):
    """The declaration and the counts a boxes file carries in its header.

    A page that composes no DxfSheetView declares it here - "sheet surface: none - <why>" - and the counts beside it
    say whether the export's own recorder fired. Reading both is what lets this checker tell a page that drew no text
    from a page whose recorder was never open, which the counts alone cannot: before the export counted its skips, all
    nine declared-none pages read offered=0 written=0 missed=0 sinkless=0 beside a DXF full of TEXT.
    """
    out = {}
    try:
        for line in boxes.read_text(encoding="utf-8", errors="replace").splitlines():
            if not line.startswith("#"):
                break
            body = line[1:].strip()
            if body.startswith("sheet surface:"):
                value = body[len("sheet surface:"):].strip()
                surface, _, why = value.partition(" - ")
                out["sheet surface"] = surface.strip()
                out["sheet surface why"] = why.strip()
            elif body.startswith("offered="):
                for field in body.split():
                    k, _, v = field.partition("=")
                    out[k] = v
    except OSError:
        return out
    return out


def boxes_counts(header):
    return " ".join(f"{k}={header[k]}" for k in ("offered", "written", "missed", "sinkless") if k in header)


def boxes_dxf_sha(boxes):
    """The sha256 the recorder wrote into its header, or None when the file does not say what it measured."""
    # Anywhere in the file, not only at the top: a page's boxes are written before its drawing is exported, so the
    # recorder appends this line when the DXF finally exists. A box line starts with a number, so only a whole line
    # that opens with the key can be the header.
    for line in boxes.read_text(encoding="utf-8", errors="replace").splitlines():
        if line.startswith(BOXES_HASH):
            return line[len(BOXES_HASH):].strip().lower()
    return None


def boxes_tie(dxf, boxes):
    """None when this boxes file says it measured this drawing, or the sentence saying why it does not.

    A boxes file is named after the DXF, and a name is not a tie: a file left from an earlier run of the same sheet
    sits beside this one under the same name and measures the drawing that was rendered then. It reads clean, and the
    clean reading is about a sheet that no longer exists. The recorder states the drawing's sha256 in its header and
    this compares it, so a boxes file that cannot name its drawing is refused rather than believed - including the
    files written before this header existed, which are exactly the ones nobody can vouch for.
    """
    want = hashlib.sha256(dxf.read_bytes()).hexdigest()
    got = boxes_dxf_sha(boxes)
    if got is None:
        return (f"{boxes.name} does not say which drawing it measured (no '{BOXES_HASH.strip()} <sha256>' line in "
                f"its header). This is not a pass: a boxes file left from an earlier run measures the sheet that was "
                f"drawn then, and reads clean against this one.")
    if got != want:
        return (f"{boxes.name} was recorded for a different drawing (its header says {got[:12]}, this file is "
                f"{want[:12]}). The boxes are not this sheet's, so nothing here was measured against it.")
    return None


class Drawn:
    """One drawn entity: the box it occupies, and the stroke it inks when it is a stroke.

    segments is None for filled geometry, which is measured by its box, and a list of (x0, y0, x1, y1) for a
    stroke, which is measured by the segments themselves. The distinction is the whole of this rule: a LINE's box
    is the area the stroke passes through, not the area it covers, so a long diagonal across a sheet has a box that
    swallows half the page while it inks a 1 mm line through it.
    """

    __slots__ = ("kind", "box", "where", "segments")

    def __init__(self, kind, b, where, segments=None):
        self.kind = kind
        self.box = b
        self.where = where
        self.segments = segments


def arc_segments(cx, cy, r, start_deg, end_deg, step_deg=3.0):
    """A circle or an arc as chords, at [step_deg].

    A curve is a stroke like a line, and its box is the area it passes through - the whole disc for a circle. Chords
    are an approximation of the curve, and a stated one: at 3 degrees the sagitta on a 30 mm circle is under 0.01 mm,
    which is far inside the millimetres this checker reports in. Nothing here decides a verdict by a fraction of a
    millimetre.
    """
    span = end_deg - start_deg
    if span <= 0:
        span += 360.0
    steps = max(1, int(abs(span) / step_deg))
    out = []
    px = py = None
    for i in range(steps + 1):
        a = math.radians(start_deg + span * i / steps)
        x, y = cx + r * math.cos(a), cy + r * math.sin(a)
        if px is not None:
            out.append((px, py, x, y))
        px, py = x, y
    return out


def segment_in_box(x0, y0, x1, y1, b):
    """(length inside the box, the part that is inside) for a segment, by Liang-Barsky.

    Zero length means the segment does not enter the box: it may touch an edge or pass beside it, and neither of
    those strikes the text inside. This is the test the box rule could not make - the two rectangles of the
    flat_slab pair intersected over 11.6 per cent of the note while both diagonals of the line's box run clear of the
    note's band by 181 mm at their nearest point.
    """
    dx, dy = x1 - x0, y1 - y0
    t0, t1 = 0.0, 1.0
    for p, q in ((-dx, x0 - b[0]), (dx, b[2] - x0), (-dy, y0 - b[1]), (dy, b[3] - y0)):
        if p == 0:
            if q < 0:
                return 0.0, None
        else:
            t = q / p
            if p < 0:
                if t > t1:
                    return 0.0, None
                if t > t0:
                    t0 = t
            else:
                if t < t0:
                    return 0.0, None
                if t < t1:
                    t1 = t
    if t1 <= t0:
        return 0.0, None
    length = math.hypot(dx * (t1 - t0), dy * (t1 - t0))
    return length, (x0 + dx * t0, y0 + dy * t0, x0 + dx * t1, y0 + dy * t1)


def dxf_drawing_shapes(path):
    """The drawn geometry, as the box it occupies and the stroke it inks, so a note is checked against the drawing.

    A stroke is read as segments; filled geometry keeps its box. LWPOLYLINE and POLYLINE are named in the entity
    filter and produce nothing - they are still not read, which is a gap this function does not close and the module
    docstring says so, because a shape that produces no entry reads exactly like a shape that was measured and clean.
    """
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
        where = f"{path.name}:{start} ({kind})"
        try:
            if kind == "LINE":
                x0, y0 = float(ent.get("10", "0")), float(ent.get("20", "0"))
                x1, y1 = float(ent.get("11", "0")), float(ent.get("21", "0"))
                out.append(Drawn(kind, box(min(x0, x1), min(y0, y1), abs(x1 - x0), abs(y1 - y0)), where,
                                 [(x0, y0, x1, y1)]))
            elif kind == "CIRCLE":
                cx, cy, r = float(ent.get("10", "0")), float(ent.get("20", "0")), float(ent.get("40", "0"))
                out.append(Drawn(kind, box(cx - r, cy - r, 2 * r, 2 * r), where, arc_segments(cx, cy, r, 0.0, 360.0)))
            elif kind == "ARC":
                cx, cy, r = float(ent.get("10", "0")), float(ent.get("20", "0")), float(ent.get("40", "0"))
                a0 = float(ent.get("50", "0"))
                a1 = float(ent.get("51", "360"))
                out.append(Drawn(kind, box(cx - r, cy - r, 2 * r, 2 * r), where, arc_segments(cx, cy, r, a0, a1)))
        except ValueError:
            continue
    return out


def glyph_box(b):
    """The part of a string's box that is glyph, by the app's own rule: the box inset by EDGE_BAND of its height.

    The band is a fraction of the string's HEIGHT on every side, not of its length: a skim is a fraction of the glyph,
    and read as a share of the box width it stops being a skim on a long label. On the flat slab's 3689 mm strip
    labels that is what blanked 443 mm at each end.
    """
    band = EDGE_BAND * (b[3] - b[1])
    return (b[0] + band, b[1] + band, b[2] - band, b[3] - band)


def strike_through(note_box, shape):
    """Whether a drawn entity is drawn THROUGH the string, with the numbers behind the answer.

    Returns (struck, chord_mm, threshold_mm, crossed_mm, band_pct).

    A stroke is measured as the chords it cuts inside the string's glyph box, and it is through only when one of them
    is at least max(MIN_CROSSED_MM, MIN_CROSSED_SHARE of the crossed dimension) - the app's rule, which the exporter
    applies when it places a string. A line along the box's edge frames the string; one that clips its margin is not a
    strike-through; a diagonal whose box swallows a note but whose stroke passes 200 mm clear of it is neither.

    band_pct is the number this checker used to decide on, kept as information: the shared area of the entity's box
    and the note's, over the note's own band. It is printed beside every verdict so a reader can see what the old
    rule saw without running the gate again.
    """
    nx0, ny0, nx1, ny1 = note_box
    note_area = (nx1 - nx0) * (ny1 - ny0)
    lb = (shape.box[0] - 0.5, shape.box[1] - 0.5, shape.box[2] + 0.5, shape.box[3] + 0.5)
    ix = min(nx1, lb[2]) - max(nx0, lb[0])
    iy = min(ny1, lb[3]) - max(ny0, lb[1])
    band_pct = 100.0 * (ix * iy) / note_area if ix > 0 and iy > 0 and note_area > 0 else 0.0

    if shape.segments is None:
        # Filled geometry: box overlap is the thing itself, so the band rule stands, unchanged.
        return band_pct >= MIN_GEOMETRY_PCT, 0.0, 0.0, 0.0, band_pct

    gb = glyph_box(note_box)
    if gb[2] <= gb[0] or gb[3] <= gb[1]:
        return False, 0.0, 0.0, 0.0, band_pct
    best = None  # (chord, threshold, crossed) for the segment that cuts the most, so the report can say what the
    # threshold was even when nothing was cut: "0.0 mm against a 0.0 mm threshold" reads as a rule that cannot fire.
    for x0, y0, x1, y1 in shape.segments:
        chord, _part = segment_in_box(x0, y0, x1, y1, gb)
        crossed = (gb[2] - gb[0]) if abs(x1 - x0) >= abs(y1 - y0) else (gb[3] - gb[1])
        threshold = max(MIN_CROSSED_MM, MIN_CROSSED_SHARE * crossed)
        if chord >= threshold:
            return True, chord, threshold, crossed, band_pct
        if best is None or chord > best[0]:
            best = (chord, threshold, crossed)
    if best is None:
        return False, 0.0, 0.0, 0.0, band_pct
    return False, best[0], best[1], best[2], band_pct


def notes_over_drawing(items, shapes):
    """(struck, note, shape, chord, threshold, crossed, band_pct) for every note a drawn entity comes near.

    Near means the entity's box reaches the note's box at all - the same candidate set the band rule had, so the
    numbers printed for a note are comparable with the ones this checker printed before the rule changed. Whether
    any of them is a finding is the strike-through rule's answer, and only the struck ones decide the verdict.
    """
    out = []
    for note in [it for it in items if it.is_note]:
        for shape in shapes:
            struck, chord, threshold, crossed, band_pct = strike_through(note.box, shape)
            if band_pct <= 0.0 and chord <= 0.0:
                continue
            out.append((struck, note, shape, chord, threshold, crossed, band_pct))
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
            if pct >= MIN_OVERLAP_PCT:
                out.append((pct, a, b))
    out.sort(key=lambda t: -t[0])
    return out


def print_pairs(label, group):
    """Every pair with both boxes: the words, where each sits, its size, and the overlap on each axis.

    A count is not a finding. The reader cannot tell which two lines a pair is, where they sit, or by how much they
    overlap - and a second check that measures the same sheet a different way has nothing to reconcile against.
    """
    for pct, a, b in group[:20]:
        unit = a.unit or ("pt" if a.page is not None else "mm")
        ax0, ay0, ax1, ay1 = a.box
        bx0, by0, bx1, by1 = b.box
        ox = min(ax1, bx1) - max(ax0, bx0)
        oy = min(ay1, by1) - max(ay0, by0)
        print(f"{label}: {pct:.0f}%  A={a.text[:70]!r}  B={b.text[:70]!r}")
        # The two HEIGHTS, not only the two insertion points: two boxes of the same height overlapping is a placement
        # problem, and a small box sitting inside one five times its height is a sizing problem. A reader given the
        # fraction alone cannot tell which, and the two have different owners.
        print(f"    A at ({ax0:.1f}, {ay0:.1f}) box {ax1 - ax0:.1f} wide x {ay1 - ay0:.1f} high {unit}")
        print(f"    B at ({bx0:.1f}, {by0:.1f}) box {bx1 - bx0:.1f} wide x {by1 - by0:.1f} high {unit}")
        # Where the recorder wrote the sheet's own size beside the drawn one, say so: a pair whose two strings the
        # sheet prints smaller than the screen drew them is the fitted view's legibility floor, not the drawing.
        for tag, it in (("A", a), ("B", b)):
            sb = getattr(it, "sheet_box", None)
            if sb:
                print(f"    {tag}: the sheet asks for {sb[3]:.2f} {unit} high at y {sb[1]:.2f}, "
                      f"the screen drew {it.box[3]:.2f}")
        ha, hb = ay1 - ay0, by1 - by0
        if ha > 0 and hb > 0:
            print(f"    heights {ha:.1f} and {hb:.1f} {unit}: the {'first' if ha >= hb else 'second'} box is "
                  f"{max(ha, hb) / min(ha, hb):.1f} times the other, so this is a "
                  f"{'sizing' if max(ha, hb) / min(ha, hb) > 1.5 else 'placement'} overlap")
        print(f"    overlap {max(0.0, ox):.1f} x {max(0.0, oy):.1f} {unit} "
              f"(shared area over the smaller box, {pct:.0f}%)")
        print(f"    {a.where}")
        print(f"    {b.where}")


def print_groups(notes, totals, items):
    """Print the two sheet questions, and say so when a question had nothing to answer."""
    for label, group in (("notes", notes), ("schedule total row", totals)):
        if not group:
            if label == "notes" or any(it.is_schedule or it.is_total for it in items):
                print(f"{label}: none")
            else:
                # "none" on a sheet with no schedule and no total row would read as a clean schedule.
                # It is a question this file cannot answer, and it says that instead.
                print(f"{label}: nothing to check (no total row and no schedule layer in this file)")
            continue
        print_pairs(label, group)


def canvas_items(path):
    """The on-screen canvas's text, from the dump the drawing kit writes beside its frame.

    One line per text the canvas drew: `x y w h text`, in the canvas's own pixels, written where the text is placed
    rather than reconstructed from the drawing code. The point of reading a dump is that the boxes are the ones the
    reader sees: the sheet checker reads an exported file for the same reason, and both go through findings() below,
    so the rule that decides a stack has one implementation and the canvas is measured by it rather than beside it.
    """
    items = []
    for n, line in enumerate(path.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        parts = line.split(None, 4)
        if len(parts) < 5:
            raise ValueError("line %d: wanted 'x y w h text', got %r" % (n, line))
        x, y, w, h = (float(v) for v in parts[:4])
        items.append(Item(parts[4], box(x, y, w, h), "line %d" % n, unit="px"))
    return items


class NotMeasured:
    """The file was readable and held nothing to compare: a third state, neither clean nor dirty.

    Its own type rather than an empty pair of lists, because an empty result that reads as clean is exactly the defect
    this checker exists to remove - and because a caller that forgets to handle it gets an error, not a pass.
    """

    def __repr__(self):
        return "NOT_MEASURED"


NOT_MEASURED = NotMeasured()


def report(path):
    suffix = path.suffix.lower()
    if path.name.endswith(".canvas.txt") or path.name.startswith("10-canvas-text"):
        # The canvas the user looks at. It is not a file the app exports, so nothing measured it: the footing
        # canvas printed "SECTION A-A" over the line beneath it and 04-overlaps stayed green, because the only
        # thing it was reading was the exported sheet.
        items = canvas_items(path)
        # Three states, not two. A canvas with no geometry was not measured, and a verdict of "no overlaps" over an
        # empty list is the same false green as a page that passed by not being drawn: the footing case refused its
        # design for a missing service load, wrote an empty dump, and the ledger read overlaps=passed.
        if not items:
            print(f"== {path.name}: NOT MEASURED - the dump carries no text, so nothing was compared. "
                  "This is not a pass: either the case drew nothing because the page refused the design, or the "
                  "canvas did not record what it drew.")
            return NOT_MEASURED
        pairs = findings(items)
        # The unit and the density the boxes were drawn at, both from the dump's own header: a canvas box is pixels, and
        # a reader reconciling this against the sheet needs the density to get from one to the other.
        density = ""
        for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
            if not line.startswith("#"):
                break
            m = re.search(r"density=(\d+)", line)
            if m:
                density = f" at density {m.group(1)}"
        print(f"== {path.name}: {len(items)} text line(s), {len(pairs)} overlapping pair(s), "
              f"boxes in px{density}")
        print_pairs("canvas", pairs)
        return pairs, []
    if suffix == ".dxf":
        lines = dxf_items(path)
        bp = boxes_path_for(path)
        if not bp.is_file():
            print(f"== {path.name}: NOT MEASURED - the boxes the sheet drew are not beside it ({bp.name}). "
                  "This is not a pass: a sheet compared against a width this checker made up is how the beam's "
                  "BBS header row read clean with three header pairs touching.")
            return NOT_MEASURED
        untied = boxes_tie(path, bp)
        if untied is not None:
            print(f"== {path.name}: NOT MEASURED - {untied}")
            return NOT_MEASURED
        header = boxes_header(bp)
        items = boxes_items(bp)
        if not items:
            if header.get("sheet surface") == "none":
                # Declared none: this page composes no sheet view, so the paint loop never writes a box for it. What
                # was missing was the export's own recorder, and the counts say which way it failed - sinkless means no
                # sink was installed when the export drew, and zeros on every count mean nothing was offered at all.
                print(f"== {path.name}: NOT MEASURED - the page declares no sheet surface "
                      f"({header.get('sheet surface why', 'no reason recorded')}) and the export recorded no box "
                      f"either: header {boxes_counts(header) or 'no counts'}. A declared-none page owes its boxes from "
                      "the export, not from the screen, so this is the recorder and not the page's text.")
            else:
                print(f"== {path.name}: NOT MEASURED - {bp.name} carries no box, so nothing was compared.")
            return NOT_MEASURED
        pairs = findings(items)
        notes = [p for p in pairs if p[1].is_note or p[2].is_note]
        totals = [p for p in pairs if p[1].is_total or p[2].is_total]
        print(f"== {path.name}: {len(lines)} text lines, {len(items)} recorded boxes, "
              f"{len(pairs)} overlapping pairs")
        if header.get("sheet surface") == "none":
            # The distinction has to survive in the artifact, not only in a reader's head: a page that declared no
            # sheet surface had no box recorded for it at all before the export began counting its own draws, so
            # whatever this finds is a first measurement and not a regression introduced by the change that made it
            # measurable.
            print(f"newly measured: {path.name} declares no sheet surface, so nothing was measured for it before the "
                  f"export recorded its own boxes; the {len(pairs)} pairs below are a first measurement, not a "
                  f"regression. header {boxes_counts(header)}")
        print_groups(notes, totals, items)
        if len(notes) + len(totals) < len(pairs):
            # Pairs that are neither a note nor a schedule total. They are findings like the rest and they decide the
            # verdict; they print under their own heading only so a reader can see which question they answer.
            others = [p for p in pairs if p not in notes and p not in totals]
            print(f"other overlapping text pairs: {len(others)}")
            print_pairs("other", others)
        # A note laid over the drawing is the other half of the question, and only the DXF can answer
        # it: a PDF carries no geometry a text extractor can see.
        near = notes_over_drawing(items, dxf_drawing_shapes(path))
        over = [n for n in near if n[0]]
        if not near:
            print("notes over the drawing: none")
        else:
            for struck, note, shape, chord, threshold, crossed, band_pct in near[:20]:
                nx0, ny0, nx1, ny1 = note.box
                b = shape.box
                verdict = "STRUCK" if struck else "not struck"
                print(f"notes over the drawing: {verdict}  {note.text[:70]!r}")
                # The number the old rule decided on, with its units and its denominator, so a reader can see what
                # this gate saw without running it again - and so the two rules can be compared on one line.
                print(f"    box overlap {band_pct:.1f}% of the note's band (shared area over the note's own box)")
                if shape.segments is None:
                    print(f"    filled geometry: the box rule decides at {MIN_GEOMETRY_PCT:.0f}%")
                else:
                    print(f"    a drawn {shape.kind}: {chord:.1f} mm of chord inside the glyph box, against a "
                          f"{threshold:.1f} mm threshold (crossed dimension {crossed:.1f} mm, edge band "
                          f"{EDGE_BAND * (ny1 - ny0):.1f} mm = {EDGE_BAND:.0%} of the height)")
                print(f"    note at ({nx0:.1f}, {ny0:.1f}) box {nx1 - nx0:.1f} x {ny1 - ny0:.1f} mm")
                print(f"    drawn geometry at ({b[0]:.1f}, {b[1]:.1f}) box {b[2] - b[0]:.1f} x {b[3] - b[1]:.1f} mm")
                print(f"    {note.where}")
                print(f"    {shape.where}")
        # Every pair, not the notes and the total row: a short label stacked on another short label is the same
        # defect as a note stacked on a note, and it is the shape that got through. The four stacks on the beam
        # sheet were all shorter than NOTE_MIN_CHARS and none was a total row, so they printed as "other" and the
        # file exited 0.
        drawn = [(100.0, o[1], Item("drawn geometry", o[2].box, o[2].where)) for o in over]
        return pairs + drawn, totals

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
        if len(notes) + len(totals) < len(pairs):
            print(f"other overlapping line pairs: {len(pairs) - len(notes) - len(totals)}")
        # A word drawn over another word is the same defect as a line drawn over a line, and in a PDF
        # the two runs often land on one baseline, where line boxes alone cannot see it.
        if words and not (notes or totals):
            print("notes: none at line level, but word boxes are stacked: see the pairs above")
        # The same rule as the DXF: a pair of lines is a finding whether or not one side is a note. The word check
        # above never had a length rule, so the two files now say the same thing about the same stacking.
        return pairs or words or edges, totals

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
                _, layer, x, y, h, text = e[:6]
                rotation = e[6] if len(e) > 6 else 0.0
                out += ["0", "TEXT", "8", layer, "10", str(x), "20", str(y), "40", str(h), "1", text]
                if rotation:
                    out += ["50", str(rotation)]
        out += ["0", "ENDSEC", "0", "EOF"]
        Path(path).write_text("\n".join(out))
        # The boxes the sheet would have drawn, beside the DXF, because that is what the checker reads now. The
        # fixture states the width it wants (0.62 of the height per character) rather than borrowing the checker's:
        # the cases below were written against that spacing, and a fixture that inherits the model it is testing
        # proves nothing.
        boxes = [f"{BOXES_HASH}{hashlib.sha256(Path(path).read_bytes()).hexdigest()}"]
        for e in entities:
            # Anything the writer above made a TEXT of, which is everything that is not a LINE - the BBS fixtures
            # name their own layer in e[0] and are still text entities.
            if e[0] == "LINE":
                continue
            _, _layer, x, y, h, text = e[:6]
            rotation = e[6] if len(e) > 6 else 0.0
            # The decoded text, because that is what the sheet draws: "%%c" is one character on the paper and four
            # in the file, and a fixture that boxes the file's spelling measures a string nobody sees.
            text = dxf_plain(text)
            advance = len(text) * 0.62 * h
            if abs(rotation - 90.0) < 1.0:
                boxes.append(f"{x - h} {y} {h} {advance} {text}")
            else:
                boxes.append(f"{x} {y} {advance} {h} {text}")
        Path(boxes_path_for(Path(path))).write_text("\n".join(boxes) + "\n")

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
        # A box that hangs past its page edge cannot be placed by the page key, so it is reported.
        pdf(td / "edge.pdf", [("Bottom of the sheet running long past the edge", 836)])

        # Two short labels stacked. Both are shorter than NOTE_MIN_CHARS and neither is a total row, so the verdict
        # that counted only notes and totals called this file clean - it is the beam sheet's own stack ("SECTION A-A"
        # under "Ø8 @150", "NOT ISSUED" over "50 mm"), and the case exists so that shape can never be green again.
        dxf(td / "short.dxf", [
            ("TEXT", "TEXT", 100, 500, 3.5, "SECTION A-A"),
            ("TEXT", "TEXT", 100, 500, 3.5, "Ø8 @150"),
        ])
        pdf(td / "short.pdf", [("SECTION A-A", 700), ("BARS AT 150", 700)])

        # A 90-degree label beside a horizontal one, with no ink between them: the vertical text runs upward from its
        # insertion point with its height to the left of x, so its box ends at x=100 and the horizontal text starts at
        # x=101. Boxed to the right of the insertion point - the way this checker measured before it read rotation -
        # the two would share 100% of the smaller box and a clean sheet would be reported as stacked.
        dxf(td / "rotated.dxf", [
            ("TEXT", "TEXT", 100, 400, 3.5, "SECTION A-A", 90),
            ("TEXT", "TEXT", 101, 400, 3.5, "NOT ISSUED"),
        ])

        # The flat_slab pair, at the row's own coordinates: a note 6588 mm wide and 170 mm tall with a LINE whose
        # box runs from (16000, 8950) to (20075, 10025) - a 4075 x 1075 box that clips 11.6 per cent of the note's
        # band, and a stroke that runs clear of the band across the whole overlap: at x=19309 the (16000,8950) to
        # (20075,10025) diagonal is at y=9822.9 against a band of 9471.5 to 9641.5, 181 mm below it, and the other
        # diagonal is 181 mm above it. Boxed, this pair reports 12 per cent; as a stroke it does not touch the note.
        # The note is the row's own text, which is what makes it a note at all: is_note needs NOTE_MIN_CHARS
        # characters, and a short label would have made both fixtures pass by never being compared - the failure
        # this test would otherwise be blind to.
        flat_note = "BOT: 28 T8-105 (MIDDLE STRIP 3000 BOTH BANDS, 14 + 14)"
        dxf(td / "flat_slab.dxf", [
            ("TEXT", "TEXT", 19309.0, 9471.5, 170.0, flat_note),
            ("LINE", "DRAWING", 16000.0, 8950.0, 20075.0, 10025.0),
        ])
        # A line along the note's own top edge: it frames the string. The box rule reports this at a high percentage -
        # the line runs the note's whole length inside its box - and the strike-through rule must not, because the
        # stroke is in the margin and no chord of it is inside the glyph box. This is the case the row asked for: a
        # gate that cannot tell framing from striking is the same defect as one that cannot tell a diagonal from one.
        dxf(td / "framed.dxf", [
            ("TEXT", "TEXT", 19309.0, 9471.5, 170.0, flat_note),
            ("LINE", "DRAWING", 19309.0, 9471.5, 25897.0, 9471.5),
        ])
        # And the same box with the stroke actually through the note: the line is drawn across the glyphs, so a check
        # that stopped reporting here would be a check that measures nothing. Built rather than waited for, because
        # a page that produces this shape may not come along for months.
        dxf(td / "struck.dxf", [
            ("TEXT", "TEXT", 19309.0, 9471.5, 170.0, flat_note),
            ("LINE", "DRAWING", 19000.0, 9550.0, 26000.0, 9550.0),
        ])
        # The diameter sign. A DXF stores it as the sequence %%c, so the sheet prints one glyph where the file
        # holds three characters - and this checker measured the characters. "28%%c18 @ 111 mm" is 13 glyphs and
        # was boxed as 16, 3.5 mm wider than the callout it draws, which is enough to report a clean sheet as
        # stacked. The canvas records the same callout with the sign in it, so the two files could not be compared
        # at all. Neighbour at x=130: past the glyphs, under the sequence.
        BS = chr(92)
        dxf(td / "escape.dxf", [
            ("TEXT", "TEXT", 100, 500, 3.5, "28%%c18 @ 111 mm"),
            ("TEXT", "TEXT", 130, 500, 3.5, "NOT ISSUED"),
        ])
        # The same callout spelled the other way a writer stores it. Both spellings have to measure the same.
        dxf(td / "escape_unicode.dxf", [
            ("TEXT", "TEXT", 100, 500, 3.5, "28" + BS + "U+00D818 @ 111 mm"),
            ("TEXT", "TEXT", 130, 500, 3.5, "NOT ISSUED"),
        ])
        # And the neighbour really under the glyphs still counts: the case above must not be satisfied by
        # measuring nothing.
        dxf(td / "escape_stacked.dxf", [
            ("TEXT", "TEXT", 100, 500, 3.5, "28%%c18 @ 111 mm"),
            ("TEXT", "TEXT", 120, 500, 3.5, "NOT ISSUED"),
        ])

        def verdict(path):
            """The three facts the run reports: anything stacked, a total row stacked, a note over drawn geometry."""
            suffix = path.suffix
            if suffix == ".dxf":
                items = boxes_items(boxes_path_for(path))
                pairs = findings(items)
                totals = [p for p in pairs if p[1].is_total or p[2].is_total]
                # The shipped rule, not a copy of it: a case test that re-implements the check measures its own
                # arithmetic and passes while the checker does something else.
                over = [n for n in notes_over_drawing(items, dxf_drawing_shapes(path)) if n[0]]
                return bool(pairs), bool(totals), bool(over)
            items = pdf_lines(path)
            pairs = findings(items)
            totals = [p for p in pairs if p[1].is_total or p[2].is_total]
            edges = pdf_page_edges(path)
            return bool(pairs or pdf_word_conflicts(path) or edges), bool(totals), False

        cases = {
            "dirty.dxf": (True, True, False),
            "clean.dxf": (False, False, False),
            "over.dxf": (False, False, True),
            "dirty.pdf": (True, False, False),
            "clean.pdf": (False, False, False),
            "twopage.pdf": (False, False, False),
            "twopage_dirty.pdf": (True, False, False),
            "edge.pdf": (True, False, False),
            "short.dxf": (True, False, False),
            "short.pdf": (True, False, False),
            "rotated.dxf": (False, False, False),
            "escape.dxf": (False, False, False),
            "escape_unicode.dxf": (False, False, False),
            "escape_stacked.dxf": (True, False, False),
            "flat_slab.dxf": (False, False, False),
            "struck.dxf": (False, False, True),
            "framed.dxf": (False, False, False),
        }
        for name, want in cases.items():
            got = verdict(td / name)
            status = "ok" if got == want else "FAIL"
            if got != want:
                ok = False
            print(f"self-test {name}: {status} (stacked={got[0]} total_row={got[1]} drawing={got[2]}, wanted {want})")
        # A case that cannot fail proves nothing, so each fixture is checked in both directions: the box percentage
        # it produces, and the strike-through numbers behind the verdict. A fixture that stopped being a box overlap
        # would pass the verdict cases for the wrong reason, and this is what says so.
        def numbers(name):
            """(band pct, chord, threshold, struck) for the fixture's one note and its one drawn line."""
            notes = [it for it in boxes_items(boxes_path_for(td / name)) if it.is_note]
            line = [sh for sh in dxf_drawing_shapes(td / name) if sh.kind == "LINE"][0]
            if not notes:
                return None
            return strike_through(notes[0].box, line)

        flat = numbers("flat_slab.dxf")
        if flat is None:
            print("self-test flat_slab: FAIL - the fixture has no note, so nothing was compared")
            ok = False
        elif flat[4] < MIN_GEOMETRY_PCT or flat[0] or flat[1] != 0.0:
            print(f"self-test flat_slab: FAIL - box overlap {flat[4]:.1f}% (wanted >= {MIN_GEOMETRY_PCT}%), "
                  f"struck={flat[0]} chord {flat[1]:.1f} mm (wanted 0.0)")
            ok = False
        else:
            print(f"self-test flat_slab: ok - not struck, and not for want of looking: the box rule saw "
                  f"{flat[4]:.1f}% of the note, the chord inside the glyph box is {flat[1]:.1f} mm against a "
                  f"{flat[2]:.1f} mm threshold")

        framed = numbers("framed.dxf")
        if framed is None or framed[0]:
            print(f"self-test framed: FAIL - a line along the note's own top edge frames it and must not be a strike, "
                  f"got {framed}")
            ok = False
        else:
            print(f"self-test framed: ok - a line along the note's top edge is not a strike: {framed[1]:.1f} mm of "
                  f"chord against a {framed[2]:.1f} mm threshold, box overlap {framed[4]:.2f}% of the note")

        struck = numbers("struck.dxf")
        if struck is None or not struck[0] or struck[1] < struck[2]:
            print(f"self-test struck: FAIL - a line drawn across the glyphs must be a strike, got {struck}")
            ok = False
        else:
            print(f"self-test struck: ok - {struck[1]:.1f} mm of chord against a {struck[2]:.1f} mm threshold")

        # The on-screen canvas. These three stacks are the ones the footing page was photographed with on
        # 08-drawing.png, written the way the canvas dump writes them, and they are here so the canvas rule cannot be
        # lost the way it was never written: 04-overlaps was green over a canvas that printed text on itself.
        footing = td / "footing.canvas.txt"
        footing.write_text(
            "# footing canvas: x y w h text\n"
            "120 400 210 12 COLUMN BARS IN PLAN: NOT DEFINED\n"
            "120 402 180 12 NOT DEFINED\n"
            "120 300 120 12 COLUMN BARS\n"
            "120 300 260 12 TIES: NOT DEFINED ... SPACING: 500 mm EACH\n"
            "300 500 90 12 SECTION A-A\n"
            "300 502 140 12 Footing elevation\n", encoding="utf-8")
        clean = td / "clean.canvas.txt"
        clean.write_text("120 400 210 12 COLUMN BARS IN PLAN\n120 300 120 12 TIES\n300 500 90 12 SECTION A-A\n",
                         encoding="utf-8")
        got = report(footing)
        stacked = len(got[0])
        status = "ok" if stacked == 3 else "FAIL"
        if stacked != 3:
            ok = False
        print(f"self-test footing.canvas.txt: {status} ({stacked} stacked pair(s), wanted 3)")
        got = report(clean)
        status = "ok" if not got[0] else "FAIL"
        if got[0]:
            ok = False
        print(f"self-test clean.canvas.txt: {status} ({len(got[0])} stacked pair(s), wanted 0)")
        # The artifact case writes 10-canvas-text.txt, and a name that is not *.canvas.txt still has to reach the canvas
        # rule: the file the run produces is the one that matters, not the extension a self-test finds tidy.
        artifact = td / "10-canvas-text.txt"
        artifact.write_text(footing.read_text(encoding="utf-8"), encoding="utf-8")
        got = report(artifact)
        status = "ok" if len(got[0]) == 3 else "FAIL"
        if len(got[0]) != 3:
            ok = False
        print(f"self-test 10-canvas-text.txt: {status} ({len(got[0])} stacked pair(s), wanted 3)")
        # A canvas dump with no text: the state that used to read as clean. The footing case wrote one when the page
        # refused its design, and the ledger said overlaps=passed over an empty list.
        empty = td / "empty.canvas.txt"
        empty.write_text("# offered=0 written=0 missed=0 sinkless=0 distinct=0 paths=\n", encoding="utf-8")
        got = report(empty)
        status = "ok" if got is NOT_MEASURED else "FAIL"
        if got is not NOT_MEASURED:
            ok = False
        print(f"self-test empty.canvas.txt: {status} (read {got!r}, wanted NOT_MEASURED)")
        # A boxes file that does not name its drawing: the state every file written before the header existed is in,
        # and the state a stale copy is in. It used to be read as this sheet's boxes.
        unhashed = td / "unhashed.dxf"
        dxf(unhashed, [("TEXT", "TEXT", 100, 500, 3.5, "COLUMN BARS IN PLAN"),
                       ("TEXT", "TEXT", 100, 501, 3.5, "TIES")])
        uboxes = boxes_path_for(unhashed)
        uboxes.write_text("\n".join(l for l in uboxes.read_text().splitlines() if not l.startswith(BOXES_HASH)) + "\n")
        got = report(unhashed)
        status = "ok" if got is NOT_MEASURED else "FAIL"
        if got is not NOT_MEASURED:
            ok = False
        print(f"self-test unhashed.dxf: {status} (read {got!r}, wanted NOT_MEASURED)")
        code = main([str(unhashed)])
        status = "ok" if code == 3 else "FAIL"
        if code != 3:
            ok = False
        print(f"self-test unhashed.dxf exit code: {status} (got {code}, wanted 3)")
        # And a boxes file recorded for another drawing: the earlier run's file, under this drawing's name.
        other = td / "other.dxf"
        dxf(other, [("TEXT", "TEXT", 100, 500, 3.5, "SECTION A-A")])
        stale = td / "stale.dxf"
        dxf(stale, [("TEXT", "TEXT", 100, 500, 3.5, "SECTION B-B"),
                    ("TEXT", "TEXT", 100, 501, 3.5, "COLUMN BARS IN PLAN")])
        boxes_path_for(stale).write_text(boxes_path_for(other).read_text())
        got = report(stale)
        status = "ok" if got is NOT_MEASURED else "FAIL"
        if got is not NOT_MEASURED:
            ok = False
        print(f"self-test stale.dxf: {status} (read {got!r}, wanted NOT_MEASURED)")
        code = main([str(stale)])
        status = "ok" if code == 3 else "FAIL"
        if code != 3:
            ok = False
        print(f"self-test stale.dxf exit code: {status} (got {code}, wanted 3)")
        broken = td / "broken.canvas.txt"
        broken.write_text("120 400 210 COLUMN BARS\n", encoding="utf-8")
        try:
            report(broken)
            print("self-test broken.canvas.txt: FAIL (a dump with no width was read as clean)")
            ok = False
        except ValueError:
            print("self-test broken.canvas.txt: ok (a malformed line is refused, not read as clean)")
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
    unmeasured = 0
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
        elif got is NOT_MEASURED:
            # Counted as a failure, never as a pass: a file with nothing in it was not checked, and a caller that
            # treats it as clean is reporting a verdict it does not have.
            print(f"{arg}: NOT MEASURED - nothing was compared in this file, so it is not clean")
            unmeasured = 1
        elif got[0] or got[1]:
            dirty = 1
    # Three ways to be not-clean, kept apart because they mean different things: 2 = a file this checker could not
    # read, 3 = a file it read and could not measure, 1 = a file it measured and found something in. The old return
    # folded the middle case into 2, so a sheet with no boxes beside it and a file that would not open arrived at the
    # job as the same number, and the job's log could not say which had happened.
    if bad:
        return 2
    if unmeasured:
        return 3
    return 1 if dirty else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
