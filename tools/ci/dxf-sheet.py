#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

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
that guard is invoked with a directory of the repository, where no DXF is ever checked in, so it walked nothing
and exited 0 - a pass that checked nothing. The audit belongs here, on the produced sheet.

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


def render(doc, png):
    """Black on white, the way the sheet prints. A dark render hides a black line and is not a sheet."""
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    from ezdxf.addons.drawing import Frontend, RenderContext
    from ezdxf.addons.drawing.config import BackgroundPolicy, ColorPolicy, Configuration
    from ezdxf.addons.drawing.matplotlib import MatplotlibBackend

    dpi = 150
    fig = plt.figure()
    fig.patch.set_facecolor("white")
    ax = fig.add_axes((0, 0, 1, 1))
    ax.set_facecolor("white")
    cfg = Configuration(background_policy=BackgroundPolicy.WHITE, color_policy=ColorPolicy.BLACK)
    try:
        Frontend(RenderContext(doc), MatplotlibBackend(ax), config=cfg).draw_layout(
            doc.modelspace(), finalize=True
        )
        # The backend sizes the figure to the drawing's extents; double it so a dense schedule stays
        # readable at 100 per cent, which is the size a reader opens it at.
        w, h = fig.get_size_inches()
        fig.set_size_inches(w * 2, h * 2)
        w, h = fig.get_size_inches()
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
        size, w, h = render(doc, png)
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
