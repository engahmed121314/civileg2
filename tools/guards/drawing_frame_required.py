#!/usr/bin/env python3
"""Guard: a page that shows an issued DXF sheet shows it inside the drawing frame.

Every page's drawing carries the same chrome - the dark frame, the title bar and the info toggle - and that
chrome lives in InteractiveDrawingScreen. A page that calls DxfSheetView directly draws a sheet on white with
no frame, no title and no way to the info panel, which is what the raft and strip footing pages both did: the
same complaint arrived twice, four minutes apart, from two pages that had each been written the quick way.

The view chips are a separate question and this guard does not touch it. A page whose drawing IS the issued
sheet passes showViewModes = false, because the sheet already carries every view the chips would switch
between; what this requires is that the frame component is the one wrapping the sheet.

Run: python3 tools/guards/drawing_frame_required.py
"""
import sys
from pathlib import Path

ROOTS = ["app/src/main"]
SHEET = "DxfSheetView("
FRAME = "InteractiveDrawingScreen("


DECLARES = "fun DxfSheetView("


def offenders(source):
    """True when this file draws a sheet without the frame around it. The component's own file declares it."""
    if DECLARES in source:
        return False
    return SHEET in source and FRAME not in source


def main():
    bad = []
    for root in ROOTS:
        for path in Path(root).rglob("*.kt"):
            if offenders(path.read_text(encoding="utf-8", errors="ignore")):
                bad.append(str(path))
    if bad:
        print("A DXF sheet drawn without the drawing frame (wrap it in InteractiveDrawingScreen):")
        for f in sorted(bad):
            print("  %s" % f)
        return 1
    print("Drawing frame guard: every page that draws an issued DXF sheet wraps it in InteractiveDrawingScreen.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
