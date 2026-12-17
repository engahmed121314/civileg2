#!/usr/bin/env python3
"""drawing_frame_required must flag a page that draws a sheet bare, and not one that wraps it.

Run: python3 tools/guards/test_drawing_frame_required_case.py
"""
import importlib.util
from pathlib import Path

spec = importlib.util.spec_from_file_location("g", Path(__file__).with_name("drawing_frame_required.py"))
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

CASES = {
    "bare sheet in a Box, the defect": (
        'Box(Modifier.height(520.dp)) { DxfSheetView(sheet, Modifier.fillMaxSize()) }', True),
    "wrapped in the frame": (
        'InteractiveDrawingScreen(showViewModes = false) { DxfSheetView(sheet, Modifier.fillMaxSize()) }', False),
    "no sheet at all": (
        'Column { AppText("nothing") }', False),
    "the frame only, no sheet": (
        'InteractiveDrawingScreen(showViewModes = false) { OtherDrawing() }', False),
}


def main():
    failures = []
    for name, (source, expected) in CASES.items():
        got = g.offenders(source)
        if got != expected:
            failures.append("%s: expected offenders=%s, got %s" % (name, expected, got))
    if failures:
        print("drawing_frame_required guard test FAILED:")
        for f in failures:
            print("  " + f)
        return 1
    print("drawing_frame_required guard test passed (%d cases)." % len(CASES))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
