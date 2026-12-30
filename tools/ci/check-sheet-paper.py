#!/usr/bin/env python3
"""Measure a drawing sheet against the paper it claims, on the built file.

A sheet is a piece of paper. What makes it one is measurable in the DXF alone:

  paper    the SHEET-layer border is A4 landscape, 297 x 210 mm, divided by the scale the title block prints
  inside   everything that is not the border (including the title block) sits inside the margins, 10 mm from each edge
  scale    the title block prints a scale, and it is a standard drafting denominator
  text     every text prints at 2.0 mm or more on paper, and the body size is the sheet's own 2.5 mm
  dims     every dimension style the file uses prints its text at the paper height its scale implies

Those are the properties A4 paper and a printed scale are supposed to guarantee, and none of them is visible from
the app's own screen: the sheet is only wrong on paper. Run 48992444163 measured 307.4 x 288.7 mm of paper at 1:50
on strap_footing and 312.7 x 307.6 mm on retaining_wall, with body text at 1.20 mm and 0.90 mm.

An earlier version of this check compared the border against the paper MINUS its margins, so a correct sheet whose
border is the paper edge measured 297.0 x 210.0 and failed. The border is the paper; the margins are where the
content has to stay. That distinction is the whole reason this file exists.

  margin   geometry stays MARGIN_MM inside the border; text is measured against the TRIM, not the margin

The margin rule is stated here rather than left to be discovered, because the two kinds of content are held to
different lines on purpose:

  - the sheet's own geometry (the drawing, the title block, the table) has to sit inside the margins, and a sheet
    whose geometry is inside the border but inside the margin fails, naming the distance;
  - a text line is measured against the trim. The notes are laid out from the sheet's left edge and the wrap fills
    the usable width, so a full-width note legitimately ends a few millimetres inside the border and inside the
    margin. The case named "full" in test_check_sheet_paper_case.py is exactly that sheet and it must pass. What
    must not happen is a line crossing the border, which is what a reader sees run off the paper.

If the wrap is ever changed to stop at the margin, the "full" case flips to a failure and this rule tightens with
it: the case is where that decision lives, not a comment here.

Usage:
  python3 check-sheet-paper.py <dir> [<dir> ...]      # page artifact folders, or a directory of them
Exit: 0 every sheet measures as paper, 1 a sheet does not, 2 nothing was examined (not a pass).
"""
import collections
import os
import re
import sys

# The paper sizes the app prints, by the name the sheet's title block declares. The check reads the declaration and
# requires the border to match IT, rather than carrying one size as a constant: a constant would pass an A3 border
# round an A4 layout on the day the app changed size, which is a gate that cannot fail.
PRINTED_PAPER = {
    "A3 LANDSCAPE": (420.0, 297.0),
    "A4 LANDSCAPE": (297.0, 210.0),
    "A4 PORTRAIT": (210.0, 297.0),
}
MARGIN_MM = 10.0
BODY_TEXT_MM = 2.5
MIN_TEXT_MM = 2.0
TOL_MM = 1.0
STANDARD_SCALES = {1, 2, 5, 10, 20, 25, 50, 100, 200, 250, 500, 1000, 2000}
BORDER_LAYERS = {"SHEET"}
# The width a character takes, as a fraction of its text height, when a text box is measured off the file.
#
# 0.68 is the factor the notes are wrapped at (ElementDxfDrawings: maxChars = notesWidth / (textHeight * 0.68)), so a
# line this check measures at 0.68 is exactly as wide as the wrap believed it was: a line the writer broke to the
# paper's usable width measures the usable width here and passes, which is what keeps this check from failing every
# sheet on the day it lands.
#
# It is also the conservative end of what the glyphs actually take. The seven sheets whose notes ran off the paper
# give the painted advance directly - each overflow of 31 to 60 mm on a 277 mm usable width is a full-width line
# painting 1.12 to 1.22 times the width it was wrapped to, which is 0.59 to 0.65 of the text height. So 0.68 is
# slightly wider than the ink, and 0.73 - the all-caps title advance measured on the column sheet - is wider still,
# by about 19 per cent, which is enough to fail a full-width body line that ends inside the border.
TEXT_ADVANCE = 0.68


def pairs(path):
    with open(path, encoding="utf-8", errors="replace") as fh:
        lines = [line.strip() for line in fh.read().splitlines()]
    return [(lines[i], lines[i + 1]) for i in range(0, len(lines) - 1, 2)]


def read_dxf(path):
    """Border box, content box, text heights by layer, the scale label, and the dimension styles used."""
    cur = layer = None
    border_x, border_y = [], []
    content_x, content_y = [], []
    heights = collections.defaultdict(collections.Counter)
    texts = []
    # Every TEXT/MTEXT with the place it is written: (x, y, height, text). A note's box is its insertion point, its
    # height and its text at TEXT_ADVANCE, and the box is what has to stay on the paper - the heights alone cannot
    # say whether the line ends inside the border.
    text_boxes = []
    pending = None
    styles_used = set()
    dimstyle_text, dimstyle_scale = {}, {}
    style_name = None
    for code, value in pairs(path):
        if code == "0":
            if pending is not None:
                text_boxes.append(pending)
                pending = None
            cur = value
            layer = None
            if cur == "DIMSTYLE":
                style_name = None
        elif code == "2" and cur == "DIMSTYLE":
            style_name = value
        elif code == "8":
            layer = value or ""
        elif code == "3" and cur == "DIMENSION":
            styles_used.add(value)
        elif code == "1" and cur in ("TEXT", "MTEXT"):
            texts.append(value)
            if pending is not None:
                pending[3] = value
        elif code == "40" and cur in ("TEXT", "MTEXT"):
            try:
                heights[layer or ""][float(value)] += 1
                if pending is not None:
                    pending[2] = float(value)
            except ValueError:
                pass
        elif code in ("10", "11", "20", "21"):
            # A VIEWPORT (paper space) and anything written before a layer is set are page furniture, not drawing:
            # #1292's viewport spans the whole paper, and counting it made the drawing look like it ran off the sheet
            # on a file whose real content is 208 x 148 mm of paper at 1:50.
            if cur in ("VIEWPORT", "SEQEND") or not layer:
                continue
            try:
                v = float(value)
            except ValueError:
                continue
            if code in ("10", "11"):
                (border_x if layer in BORDER_LAYERS else content_x).append(v)
            else:
                (border_y if layer in BORDER_LAYERS else content_y).append(v)
            if code == "10" and cur in ("TEXT", "MTEXT") and layer:
                # A text entity's insertion point is 10/20; 11/21 is its alignment or direction point, which is not
                # where the glyphs start. A fresh text entity opens a new box.
                pending = [v, 0.0, 0.0, ""]
            elif code == "20" and cur in ("TEXT", "MTEXT") and layer and pending is not None:
                pending[1] = v
        if cur == "DIMSTYLE" and style_name is not None:
            if code == "140":
                try:
                    dimstyle_text[style_name] = float(value)
                except ValueError:
                    pass
            elif code == "40":
                try:
                    dimstyle_scale[style_name] = float(value)
                except ValueError:
                    pass
    if pending is not None:
        text_boxes.append(pending)
    border = (min(border_x), max(border_x), min(border_y), max(border_y)) if border_x and border_y else None
    content = (min(content_x), max(content_x), min(content_y), max(content_y)) if content_x and content_y else None
    denominator = None
    declared_paper = None
    for text in texts:
        match = re.search(r"SCALE:\s*1\s*:\s*(\d+)", text)
        if match:
            denominator = int(match.group(1))
        declared = re.match(r"^\s*(A\d)\s+(LANDSCAPE|PORTRAIT)\s*$", text.upper())
        if declared:
            declared_paper = text.strip().upper()
    return border, content, heights, texts, denominator, declared_paper, styles_used, dimstyle_text, dimstyle_scale, text_boxes
def trim_problems(text_boxes, border, denominator):
    """Text that crosses the border, in millimetres where the sheet prints a scale and as a share of the border
    where it does not.

    An NTS sheet has no denominator, so nothing on it can be measured in millimetres - which is why this check used
    to return before measuring anything on such a sheet. But the border is still the paper, and a note that crosses
    it has run off the page whatever the scale is: the share of the border it overruns by is the measurement that
    survives a missing scale. A rule that skips the one sheet nobody can measure is the same shape as the check that
    could not see text at all.
    """
    out = []
    width = border[1] - border[0]
    for x, y, h, text in text_boxes:
        if not text or h <= 0:
            continue
        right = x + len(text) * TEXT_ADVANCE * h
        # The TRIM, not the margin: the notes are laid out from the sheet's left edge and legitimately run to within a
        # few millimetres of the right border, so a margin rule would fail a full-width line that is on the paper.
        # What must not happen is text crossing the border, which is what a reader sees run off the sheet.
        over = (
            ("right", right - border[1]),
            ("left", border[0] - x),
            ("top", (y + h) - border[3]),
            ("bottom", border[2] - y),
        )
        side, worst = max(over, key=lambda t: t[1])
        tol_model = TOL_MM * denominator if denominator else width * TOL_MM / PRINTED_PAPER["A4 LANDSCAPE"][0]
        if worst <= tol_model:
            continue
        # The share, not millimetres, and the share is named as an upper bound.
        #
        # Millimetres on paper would need a scale, and on an NTS sheet there is none. But the deeper reason is that
        # the box is not the ink: on flat_slab this box crosses by 9.0 per cent of the border while a measurement of
        # the dark pixels crosses by about 2.5 per cent, because the line was never wrapped and the 0.68 advance
        # carries further than the glyphs. On a wrapped line the box is calibrated against the wrap and the two
        # agree, which is why the rule is safe there. What survives both methods, on every line, is the verdict:
        # the box crosses the border. The magnitude is stated as what it is - a bound - so nobody reads a number
        # beside a sheet and finds it three times the ink.
        # Millimetres where the sheet prints a scale, because that is the unit the sheet lane's own reports use and
        # the unit a reader measures on the paper; the share on every sheet, because an NTS sheet has no denominator.
        if denominator:
            out.append("a text line's box crosses the border's %s edge, by at most %.1f mm of paper at 1:%d "
                       "(%.1f%% of the border's width; the box advance is an upper bound on the ink): %r"
                       % (side, worst / denominator, denominator, 100.0 * worst / width, text[:60]))
        else:
            out.append("a text line's box crosses the border's %s edge, by at most %.1f%% of the border's width "
                       "(the box advance is an upper bound on the ink): %r"
                       % (side, 100.0 * worst / width, text[:60]))
    return out


def check(path):
    page = os.path.basename(os.path.dirname(path))
    border, content, heights, texts, denominator, declared_paper, styles, style_text, style_scale, text_boxes = read_dxf(path)
    problems = []
    if denominator is None:
        problems.append("the title block prints no scale, so nothing on the sheet can be measured")
    elif denominator not in STANDARD_SCALES:
        problems.append("the title block prints 1:%d, which is not a drafting scale anyone can measure off the page"
                        % denominator)
    if border is None:
        problems.append("no SHEET-layer geometry: the file carries no border")
        return page, None, None, None, problems
    if denominator is None:
        # No scale printed: the sheet cannot be measured in millimetres, but its text can still be measured against
        # the border it crosses.
        return page, None, None, None, problems + trim_problems(text_boxes, border, None)

    paper_w, paper_h = (border[1] - border[0]) / denominator, (border[3] - border[2]) / denominator
    if declared_paper is None:
        problems.append("the title block does not state its paper size, so the border cannot be checked against one")
    elif declared_paper not in PRINTED_PAPER:
        problems.append("the sheet declares %s, which is not a size this app prints" % declared_paper)
    else:
        want_w, want_h = PRINTED_PAPER[declared_paper]
        if abs(paper_w - want_w) > TOL_MM or abs(paper_h - want_h) > TOL_MM:
            problems.append("the sheet declares %s but its border is %.1f x %.1f mm of paper at 1:%d, which is not "
                            "the paper it says it prints on" % (declared_paper, paper_w, paper_h, denominator))
    # Containment is measured WHERE the geometry sits, not by the size of its box. A notes band 34 mm below the
    # border has a box that still fits the paper and prints off the sheet entirely - that sheet passed an earlier
    # version of this check, which is why it now asks the question this way.
    if content is not None:
        # Distances are reported from the BORDER EDGE, because that is the line a reader sees on the paper. A margin
        # is how far inside that edge the content has to stay, so a failure reads "38.0 mm outside the bottom edge"
        # rather than as an absolute coordinate the reader has to subtract the border from.
        edges = (
            ("left", content[0], border[0], 1.0),
            ("right", content[1], border[1], -1.0),
            ("bottom", content[2], border[2], 1.0),
            ("top", content[3], border[3], -1.0),
        )
        for name, got, edge, inward in edges:
            inside = (got - edge) * inward / denominator          # mm inside the border, negative = outside
            if inside < MARGIN_MM - 0.05:
                if inside < 0:
                    problems.append("the sheet's own geometry is %.1f mm outside the border's %s edge" %
                                    (-inside, name))
                else:
                    problems.append("the sheet's own geometry is %.1f mm inside the border's %s edge, and the margin "
                                    "is %.0f mm" % (inside, name, MARGIN_MM))

    else:
        problems.append("no content geometry was measured")

    # Every text box against the paper trim. The geometry check above measures where the CONTENT sits, and a note is
    # not geometry: it runs from its insertion point for as long as its characters take, and on seven sheets it ran
    # past the border and off the paper while the content box still fitted.
    problems.extend(trim_problems(text_boxes, border, denominator))

    body = None
    all_heights = collections.Counter()
    for layer, counter in heights.items():
        all_heights.update(counter)
    if not all_heights:
        problems.append("the file has no text entities")
    else:
        model_mm, _ = all_heights.most_common(1)[0]
        body = model_mm / denominator
        if body < BODY_TEXT_MM - 0.05:
            problems.append("body text is %.2f mm on paper (%g model mm at 1:%d), under the %.1f mm the sheet sets "
                            "its own text in" % (body, model_mm, denominator, BODY_TEXT_MM))
        small = sorted({round(h / denominator, 2) for h in all_heights if h / denominator < MIN_TEXT_MM - 0.05})
        if small:
            problems.append("text below %.1f mm on paper: %s (model mm at 1:%d)" % (
                MIN_TEXT_MM, ", ".join("%g" % (mm * denominator) for mm in small[:4]), denominator))

    for style in sorted(styles):
        paper_mm = style_text.get(style, 0.0) * style_scale.get(style, 1.0) / denominator
        if style not in style_text or style not in style_scale:
            problems.append("dimension style %s has no measured text height or scale" % style)
        elif paper_mm < MIN_TEXT_MM - 0.05:
            problems.append("dimension style %s prints its text at %.2f mm on paper" % (style, paper_mm))
    return page, denominator, (paper_w, paper_h), body, problems


def frame_family(border, denominator):
    """Which of the three frame paths drew this sheet, from the border and the scale alone.

    A  the paper path: the border is a paper edge at the declared scale, so the sheet is the paper multiplied by the
       denominator and its text is BODY_TEXT_MM * denominator. A3 at 1:100 is a 42000 x 29700 border.
    B  a model-space frame that states a scale: the border is no paper's edge at that scale, so the sheet is however
       many model millimetres its content takes, and the scale line describes the drawing inside it rather than the
       sheet. The seismic sheet is 470 x 580 model mm with a title block reading 1:100.
    C  no scale at all: the composer fitted no standard denominator, kept the model drawing and wrote NTS. Its text is
       sized as a fraction of the drawing - min(w, h) * 0.025 - so what it prints at depends on the drawing's aspect
       ratio and not on any paper.

    The declared paper name is deliberately not part of this. A sheet can be on the paper path and carry no
    declaration, because the line that states the paper was added after the runs whose artifacts are being read.
    """
    if border is None:
        return None
    if not denominator:
        return "C"
    width = (border[1] - border[0]) / denominator
    height = (border[3] - border[2]) / denominator
    for paper_w, paper_h in PRINTED_PAPER.values():
        if abs(width - paper_w) <= TOL_MM and abs(height - paper_h) <= TOL_MM:
            return "A"
    return "B"


def census_row(path):
    """One sheet's numbers, with no verdict.

    The census exists because the paper check's failure is a symptom of one defect - the composer decides how big the
    sheet is, and today it draws for a sheet several times the paper it declares - so a pass or fail per page sizes
    nothing. What sizes it is the numbers: how much paper the sheet actually measures, how small its body text comes
    out on it, how many of its texts are under the legible minimum, and how many run past the border. The last column
    is deliberately separate from the text heights: a sheet can be correctly scaled and still run a line off its
    border, and those are two different fixes.
    """
    page = os.path.basename(os.path.dirname(path))
    border, content, heights, texts, denominator, declared_paper, styles, style_text, style_scale, text_boxes = read_dxf(path)
    measured = None
    if border is not None and denominator:
        measured = ((border[1] - border[0]) / denominator, (border[3] - border[2]) / denominator)
    family = frame_family(border, denominator)
    body = None
    under = 0
    if heights and denominator:
        all_heights = collections.Counter()
        for counter in heights.values():
            all_heights.update(counter)
        if all_heights:
            body = all_heights.most_common(1)[0][0] / denominator
            under = sum(n for h, n in all_heights.items() if h / denominator < MIN_TEXT_MM - 0.05)
    crossings = 0
    if border is not None:
        # The same box trim_problems builds: an insertion point, the height, and the run of characters from it.
        for x, y, h, text in text_boxes:
            if not text or h <= 0:
                continue
            right = x + len(text) * TEXT_ADVANCE * h
            if (right > border[1] + 0.5 or x < border[0] - 0.5
                    or (y + h) > border[3] + 0.5 or y < border[2] - 0.5):
                crossings += 1
    return page, declared_paper, measured, body, under, crossings, denominator, family


def census(roots):
    """Print the census table and always succeed: this sizes the damage, it does not judge it."""
    found = sorted(find_drawings(roots))
    if not found:
        print("no 03-drawing.dxf found under: %s" % " ".join(roots))
        print("nothing was examined - the census has no rows")
        return 0
    rows = [census_row(path) for path in found]
    print("paper census - what each sheet measures, with no verdict")
    print("%-14s %-12s %-6s %-5s %-18s %-10s %-9s %s"
          % ("page", "decl", "scale", "frame", "measured", "body mm", "under 2mm", "border crossings"))
    for page, declared, measured, body, under, crossings, denominator, family in rows:
        print("%-14s %-12s %-6s %-5s %-18s %-10s %-9d %d"
              % (page,
                 declared or "-",
                 ("1:%d" % denominator) if denominator else "-",
                 family or "-",
                 ("%.1f x %.1f mm" % measured) if measured
                 else ("no scale" if family else "no border"),
                 ("%.2f" % body) if body is not None else "-",
                 under,
                 crossings))
    smallest = [(b, p) for p, _d, _m, b, _u, _c, _s, _f in rows if b is not None]
    off = [(c, p) for p, _d, _m, _b, _u, c, _s, _f in rows if c]
    families = collections.Counter(f for _p, _d, _m, _b, _u, _c, _s, f in rows if f)
    print()
    print("%d page(s) in the census; %d print body text under the %.1f mm minimum; %d run text past their border"
          % (len(rows), sum(1 for _b, _p in smallest if _b < BODY_TEXT_MM - 0.05), BODY_TEXT_MM, len(off)))
    print("frames: A (paper x scale) %d, B (model frame with a scale) %d, C (no scale) %d"
          % (families["A"], families["B"], families["C"]))
    if smallest:
        body, page = min(smallest)
        print("smallest body text: %s at %.2f mm" % (page, body))
    if off:
        crossings, page = max(off)
        print("most border crossings: %s at %d" % (page, crossings))
    return 0


def find_drawings(roots):
    for root in roots:
        candidate = os.path.join(root, "03-drawing.dxf")
        if os.path.isfile(candidate):
            yield candidate
            continue
        for dirpath, _dirnames, filenames in os.walk(root):
            if "03-drawing.dxf" in filenames:
                yield os.path.join(dirpath, "03-drawing.dxf")


def main(argv):
    # argv carries the script's own name at [0], so the mode flag is argv[1] and the roots start at argv[2].
    if len(argv) > 1 and argv[1] == "--census":
        if len(argv) < 3:
            print("usage: check-sheet-paper.py --census <dir> [<dir> ...]")
            return 2
        return census(argv[2:])
    if len(argv) < 2:
        print("usage: check-sheet-paper.py <dir> [<dir> ...]")
        return 2
    found = sorted(find_drawings(argv[1:]))
    if not found:
        print("no 03-drawing.dxf found under: %s" % " ".join(argv[1:]))
        print("nothing was examined - this is not a pass")
        # 3, not 2: the caller could read the directory and found nothing to measure. 2 is kept for a file this
        # checker could not read at all, so a log can say which of the two happened.
        return 3
    failed = 0
    for path in found:
        page, denominator, paper, body, problems = check(path)
        if problems:
            failed += 1
            print("FAIL %s" % page)
            for problem in problems:
                print("     " + problem)
            if paper:
                print("     measured: 1:%d, %.1f x %.1f mm of paper, body text %s"
                      % (denominator, paper[0], paper[1], "%.2f mm" % body if body else "unknown"))
        else:
            print("ok   %s  1:%d  %.1f x %.1f mm of paper  body text %.2f mm"
                  % (page, denominator, paper[0], paper[1], body))
    print()
    print("%d page(s) examined, %d failed" % (len(found), failed))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
