#!/usr/bin/env python3
"""Write a sheet's own text, with the coordinates it sits at, and a raster of the drawing.

A sheet is counted from what it prints, not from the code that drew it. This tool reads the exported
DXF and reports two things the ledger needs:

  the text      every TEXT, MTEXT and ATTRIB string, with its insertion point, its height and its layer,
                in reading order, so a row can be cited as a label and the value under it. It also names
                anything on the sheet this reader could not place, so a short list is never mistaken for
                a complete one.
  the raster    a PNG of the drawing, because an overlap, a block drawn on top of itself and a label that
                hangs off the sheet are only visible in the image. The geometric question is answered by
                tools/ci/check-sheet-overlaps.py; this is the picture a person looks at.

Usage:
    python3 tools/ci/dxf-sheet.py drawing.dxf drawing.png

The report goes to stdout so a caller can append it to the page's own 03-drawing.txt rather than replace
what the instrument wrote.

It also audits the drawing, which is the one thing tools/guards/dxf_validate.py was written to do and could not:
that guard was invoked with a directory of the repository, where no DXF is ever checked in, so it walked nothing
and exited 0 - a pass that checked nothing. The audit belongs here, on the produced sheet. The guard and its
workflow step were deleted on 28 December; this is where the audit lives.

The audit reports and does not fail yet. No sheet has been measured against it, and turning it into a red page job
before that number exists would trade a known defect for a stalled press queue. It prints `audit_errors=N` on its
own line, with the first errors under it, so the count is in the job log from the first run. The flip to a failing
exit is one line in audit_verdict(), marked where it belongs.

Exit codes: 0 read, 2 not read (the module is missing or the file did not open), 4 reserved for a drawing the
audit rejects - see the note in audit_verdict() for when that becomes the answer.
"""
import contextlib
import io
import sys
from pathlib import Path

READING_TYPES = ("TEXT", "MTEXT", "ATTRIB")


def collect(doc):
    """Every text entity on the sheet, INSERTs expanded, with its own placement."""
    from ezdxf.disassemble import recursive_decompose

    msp = doc.modelspace()
    raw = [e.dxftype() for e in msp]
    rows = []
    unplaced = []
    for e in recursive_decompose(msp):
        t = e.dxftype()
        if t not in READING_TYPES:
            continue
        try:
            if t == "MTEXT":
                text = e.plain_text()
                height = float(e.dxf.char_height)
            else:
                text = e.dxf.text
                height = float(e.dxf.height)
            p = e.dxf.insert
            x, y = float(p[0]), float(p[1])
        except Exception as exc:  # a text entity this reader cannot place is reported, never dropped
            unplaced.append(f"{t}: {type(exc).__name__}: {exc}")
            continue
        text = (text or "").strip()
        if not text:
            continue
        rows.append({"type": t, "layer": str(e.dxf.layer), "x": x, "y": y, "h": height, "text": text})
    rows.sort(key=lambda r: (-round(r["y"], 1), round(r["x"], 1)))
    return raw, rows, unplaced


def report(dxf, doc, raw, rows, unplaced):
    from collections import Counter

    types = Counter(raw)
    layers = sorted({str(l.dxf.name) for l in doc.layers})
    out = []
    out.append(f"dxf={dxf.name} bytes={dxf.stat().st_size}")
    out.append(f"entities={len(raw)} types=" + "|".join(f"{k}={v}" for k, v in sorted(types.items())))
    out.append(f"layers={len(layers)} " + "|".join(layers))
    out.append(f"texts={len(rows)}")
    non_ascii = sum(1 for r in rows if any(ord(c) > 127 for c in r["text"]))
    out.append(f"non_ascii_texts={non_ascii}")
    if non_ascii:
        out.append(
            "render_text_note=the sheet carries " + str(non_ascii) +
            " string(s) outside ASCII; the raster draws them with whatever font the renderer has, so read"
            " the text list for those, not the image"
        )
    for u in unplaced:
        out.append("unplaced=" + u)
    out.append("# one line per text entity, in reading order (top to bottom, left to right):")
    out.append("# type layer x y height text")
    for r in rows:
        out.append(
            f"{r['type']} {r['layer']} x={r['x']:.1f} y={r['y']:.1f} h={r['h']:.2f} {r['text']}"
        )
    return "\n".join(out)


# The advance the device sheet paint uses per character, as a fraction of the text height: DxfSheetView paints at
# height * TEXT_SCALE (1.2) in a monospace face that advances 0.6 em, so 0.72 of the DXF height. Stated here rather
# than read from whatever font matplotlib happens to resolve, because the font is the thing that drifts.
DEVICE_ADVANCE_PER_HEIGHT = 0.72


def draw_text(ax, doc, renderer, dpi):
    """Place the sheet's text with matplotlib itself, and return the boxes it drew: (x, y, w, h, text).

    ezdxf draws text as filled paths - TextPolicy offers FILLING, OUTLINE, REPLACE_RECT, REPLACE_FILL and IGNORE,
    and no policy leaves a matplotlib Text artist behind. Measured on the wall-opening sheet: ax.texts was empty
    while the same file printed 18 strings, so a producer that reads extents off Text artists has nothing to read.
    This tool therefore draws the text itself, tells ezdxf to skip it, and measures the artists it just placed. The
    box is then the ink in the picture rather than a model of it, and it cannot drift from the raster, because the
    raster is what it was measured from.

    The face is monospace at the height the DXF asks for, which is the paint the device sheet uses, so the picture
    and the boxes agree with each other.
    """
    bb = ax.get_window_extent(renderer)
    y0, y1 = ax.get_ylim()
    px_per_data = bb.height / (y1 - y0) if y1 != y0 else 0.0
    inv = ax.transData.inverted()
    items = []
    for e in doc.modelspace():
        kind = e.dxftype()
        if kind == "TEXT":
            text, height, insert = e.dxf.text, float(e.dxf.height), e.dxf.insert
        elif kind == "MTEXT":
            text, height, insert = e.plain_text(), float(e.dxf.char_height), e.dxf.insert
        elif kind == "DIMENSION":
            # A dimension's text is either an override on the entity or generated from its measurement, and it sits at
            # the dimension's own text midpoint. These were the strings this producer did not place: on the soil
            # structure sheet 44 strings printed and 39 were boxed, and the five missing ones were exactly the
            # dimension labels - the strings most likely to sit outside the geometry, and so the ones nearest a
            # border. A gate that cannot see them passes a sheet on the strength of the strings it did measure.
            override = (e.dxf.get("text", "") or "").strip()
            # A DIMENSION has no height of its own: the text height and the decimal count come from the dimstyle it
            # names, which is where the sheet's dimension text is actually set.
            try:
                style = e.doc.dimstyles.get(e.dxf.dimstyle)
                height = float(style.dxf.get("dimtxt", 0.0) or 0.0)
                decimals = int(style.dxf.get("dimdec", 2))
            except Exception:
                height, decimals = 0.0, 2
            insert = e.dxf.get("text_midpoint", None)
            if height <= 0.0 or insert is None:
                continue
            if override and override != "<>":
                text = override.replace("<>", "")
            else:
                text = f"{e.get_measurement():.{decimals}f}"
        else:
            continue
        if not text.strip() or height <= 0 or px_per_data <= 0:
            continue
        rotation = float(getattr(e.dxf, "rotation", 0.0) or 0.0)
        # One glyph at a time, at the advance the device paint uses. The device draws the sheet with a monospace paint
        # at height * TEXT_SCALE and advances 0.72 of the height per character - SheetTextRecorder says so in its own
        # docstring - while matplotlib's monospace advances 0.575 to 0.687 depending on the glyph. A single artist
        # measured here is therefore up to a fifth narrower than the ink the device puts on the paper, which is the
        # defect the recorded-box rule exists to prevent. Placing each glyph at DEVICE_ADVANCE_PER_HEIGHT * height
        # makes the picture and the box the device's paint rather than matplotlib's font.
        advance = DEVICE_ADVANCE_PER_HEIGHT * height
        drawn = []
        for i, ch in enumerate(text):
            if ch == " ":
                continue
            drawn.append(ax.text(
                insert[0] + i * advance, insert[1], ch,
                fontsize=height * px_per_data * 72.0 / dpi,
                family="monospace", ha="left", va="baseline",
                rotation=rotation, color="black",
            ))
        if not drawn:
            continue
        extents = [a.get_window_extent(renderer) for a in drawn]
        (x0, ya) = inv.transform((min(b.x0 for b in extents), min(b.y0 for b in extents)))
        (x1, yb) = inv.transform((max(b.x1 for b in extents), max(b.y1 for b in extents)))
        items.append((min(x0, x1), min(ya, yb), abs(x1 - x0), abs(yb - ya), text))
    return items


def write_boxes(path, items, source):
    """Write the boxes beside the DXF, in the form tools/ci/check-sheet-overlaps.py reads: `x y w h text`."""
    lines = [
        f"# boxes recorded by tools/ci/dxf-sheet.py from the artists it drew, for {source}",
        "# x y w h text, one line per text run, sheet units (the DXF's own coordinates)",
    ]
    for x, y, w, h, text in items:
        lines.append(f"{x:.3f} {y:.3f} {w:.3f} {h:.3f} {text}")
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return len(items)


def boxes_path_for(dxf):
    """The boxes file beside a DXF: 03-drawing.dxf -> 03-drawing-boxes.txt, the name check-sheet-overlaps.py reads."""
    return dxf.with_name(dxf.stem + "-boxes.txt")


def render(doc, png, boxes=None, source=""):
    """Black on white, the way the sheet prints. A dark render hides a black line and is not a sheet."""
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    from ezdxf.addons.drawing import Frontend, RenderContext
    from ezdxf.addons.drawing.config import BackgroundPolicy, ColorPolicy, Configuration, TextPolicy
    from ezdxf.addons.drawing.matplotlib import MatplotlibBackend

    dpi = 150
    fig = plt.figure()
    fig.patch.set_facecolor("white")
    ax = fig.add_axes((0, 0, 1, 1))
    ax.set_facecolor("white")
    cfg = Configuration(
        background_policy=BackgroundPolicy.WHITE,
        color_policy=ColorPolicy.BLACK,
        text_policy=TextPolicy.IGNORE,
    )
    try:
        Frontend(RenderContext(doc), MatplotlibBackend(ax), config=cfg).draw_layout(
            doc.modelspace(), finalize=True
        )
        # The backend sizes the figure to the drawing's extents; double it so a dense schedule stays
        # readable at 100 per cent, which is the size a reader opens it at.
        w, h = fig.get_size_inches()
        fig.set_size_inches(w * 2, h * 2)
        w, h = fig.get_size_inches()
        # The text is placed here, after the figure has its final size, so the boxes are measured against the
        # transform that is actually saved. Autoscale goes off first: adding an artist must not move the drawing
        # under it.
        ax.set_autoscale_on(False)
        renderer = fig.canvas.get_renderer()
        items = draw_text(ax, doc, renderer, dpi)
        if boxes is not None:
            written = write_boxes(boxes, items, source or png.name)
            print(f"boxes={written} file={boxes.name}")
        fig.savefig(str(png), facecolor="white", dpi=dpi)
    finally:
        plt.close(fig)
    size = png.stat().st_size if png.exists() else 0
    return size, int(round(w * dpi)), int(round(h * dpi))


def audit_verdict(doc, name="the drawing"):
    """Report ezdxf's audit of this drawing. Returns 0 today; see the note at the return.

    ezdxf's audit is the structural check: dangling owner handles, entities that point at a missing block, a table
    entry that is not there. A drawing that fails it may still render, which is why it is checked and not inferred
    from the picture.

    The findings go to stdout as `audit_errors=N` plus one line per error, so they land in the page's own
    03-drawing.txt next to the text list rather than in a stream nobody reads.
    """
    auditor = doc.audit()
    print(f"audit_errors={len(auditor.errors)} {name}")
    for error in auditor.errors[:20]:
        print(f"  audit_error: {type(error).__name__}: {getattr(error, 'message', error)}")
    # REPORTING ONLY, ON PURPOSE. The count above is the baseline nobody has measured yet: no sheet has been put
    # through this audit, and a page job that goes red on it before that number exists would stall the press queue
    # for a defect of unknown size. When the first runs have printed audit_errors for every page, change the next
    # line to `return 4 if auditor.errors else 0` - that is the whole flip, and it belongs with whoever owns the
    # workflow batch, because it is the moment the page jobs start failing on structure.
    return 0


def read(dxf, png):
    try:
        import ezdxf
    except ImportError:
        print("cannot read: the ezdxf module is not installed (python3 -m pip install ezdxf)", file=sys.stderr)
        return 2
    if not dxf.exists() or dxf.stat().st_size == 0:
        print(f"cannot read: {dxf} is missing or empty", file=sys.stderr)
        return 2
    try:
        doc = ezdxf.readfile(str(dxf))
    except Exception as exc:
        print(f"cannot read {dxf.name}: {type(exc).__name__}: {exc}", file=sys.stderr)
        return 2
    verdict = audit_verdict(doc, dxf.name)
    raw, rows, unplaced = collect(doc)
    body = report(dxf, doc, raw, rows, unplaced)
    try:
        size, w, h = render(doc, png, boxes_path_for(dxf), dxf.name)
        body += f"\nrender={png.name} bytes={size} px={w}x{h}\n"
    except Exception as exc:
        body += f"\nrender=none reason={type(exc).__name__}: {exc}\n"
    print(body)
    return verdict


def self_test():
    """A sheet this tool writes and then reads back, so the reader is exercised on every change."""
    import tempfile

    import ezdxf

    with tempfile.TemporaryDirectory() as d:
        p = Path(d) / "t.dxf"
        doc = ezdxf.new()
        doc.layers.add("NOTES")
        msp = doc.modelspace()
        msp.add_line((0, 0), (1000, 0), dxfattribs={"layer": "FRAME"})
        msp.add_text("MARK 1: 29 dia 18 @ 111", dxfattribs={"height": 25, "layer": "BBS", "insert": (20, 300)})
        msp.add_text("MARK 2: 21 dia 16 @ 100", dxfattribs={"height": 25, "layer": "BBS", "insert": (20, 250)})
        msp.add_mtext("Notes: cover 50 mm", dxfattribs={"char_height": 20, "layer": "NOTES", "insert": (20, 200)})
        blk = doc.blocks.new(name="STAMP")
        blk.add_text("NOT FOR EXECUTION", dxfattribs={"height": 15})
        msp.add_blockref("STAMP", (700, 50))
        doc.saveas(str(p))

        png = Path(d) / "t.png"
        assert read(p, png) == 0, "a sheet this tool wrote must read back and audit clean"
        text = report(p, ezdxf.readfile(str(p)), *collect(ezdxf.readfile(str(p))))
        assert "texts=4" in text, text
        assert "NOT FOR EXECUTION" in text, "a block's own text must be read, not skipped"
        assert text.index("MARK 1") < text.index("MARK 2"), "reading order is top to bottom"
        assert "x=20.0 y=300.0 h=25.00" in text, text
        assert png.exists() and png.stat().st_size > 1000, "the raster was not written"

        # The audit's reporting branch, through the function the reader calls: a document whose audit reports
        # errors must print the count and the first error, and must not fail the job yet.
        class _Error:
            message = "entity 3 references a block that is not in the file"

        class _Audit:
            errors = [_Error()]

        class _Doc:
            def audit(self):
                return _Audit()

        printed = io.StringIO()
        with contextlib.redirect_stdout(printed):
            verdict = audit_verdict(_Doc(), "broken.dxf")
        assert verdict == 0, "the audit reports today; the flip to a failing exit is a separate, marked change"
        assert "audit_errors=1 broken.dxf" in printed.getvalue(), printed.getvalue()
        assert "references a block that is not in the file" in printed.getvalue(), printed.getvalue()
    print("self test: ok")


def main(argv):
    if len(argv) == 2 and argv[1] == "--self-test":
        self_test()
        return 0
    if len(argv) != 3:
        print(__doc__.strip().splitlines()[-1], file=sys.stderr)
        return 64
    return read(Path(argv[1]), Path(argv[2]))


if __name__ == "__main__":
    sys.exit(main(sys.argv))
