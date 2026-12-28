#!/usr/bin/env bash
# Produce each page's drawing without a device, then ask the sheet questions about it.
#
# A page's DXF is a text file and its builder is a plain Kotlin object, so the drawing half of a page's
# evidence does not need an emulator. This script renders the pages registered in
# app/src/test/java/com/civileg/app/utils/SheetArtifactHarness.kt into the folder shape the page-artifact
# gate already reads (app/build/page-artifacts/<page>/03-drawing.dxf) and runs the same two checkers the
# gate runs:
#
#   check-sheet-paper.py <folder>     paper, border, title block, scale, text heights, margins
#   check-sheet-overlaps.py <dxf>     whether any string is printed on top of another
#
# What this does NOT produce, and must never be read as producing:
#   02-report.pdf      the report is iText and would render, but the drawing it embeds comes from
#                      PdfDrawingGenerator through android.graphics Canvas and Bitmap, which Robolectric
#                      shadows rather than renders. A scripted PDF would be the real report with a blank
#                      drawing in it. Nobody should sign that.
#   01-page.png        the screen, which is the emulator's.
#   the glyph verdict  check-sheet-glyphs.py is run on the report and the drawing together, so it needs
#                      the PDF above. A callout that lost its diameter sign only shows up there.
#   the wiring         every harness entry says whether it called the builder directly (DIRECT) or went
#                      through the page's own build path (PAGE_PATH). A sheet correct in isolation and
#                      never wired to the page is the defect this row started with: the seismic page
#                      exported no DXF because nothing called its builder, and no sheet check could see it.
#
# Exit codes:
#   0  every page produced its sheet and both checkers answered clean
#   3  nothing usable came back: the harness could not be built or run, so nothing was measured
#   4  a sheet has text stacked on text
#   5  a sheet question was not answered: a checker could not read the file, or exited something that is
#      not a verdict. A green over a file nobody read is the failure this code exists for.
set -uo pipefail

PAGE="${1:?usage: run-sheet-artifacts.sh <page|all>}"
OUT="${SHEET_ARTIFACT_DIR:-app/build/page-artifacts}"
export SHEET_ARTIFACT_DIR="$OUT"
mkdir -p "$OUT"

# ── Produce the sheets ───────────────────────────────────────────────────────────────────────────────
# The Gradle path is the real one: it compiles the app's own sources, so a sheet that builds here is a
# sheet the app builds.
if [ -x ./gradlew ]; then
  ./gradlew --no-daemon :app:testFreeDebugUnitTest --tests '*SheetArtifactHarness*'
  PRODUCED=$?
  if [ "$PRODUCED" -ne 0 ]; then
    echo "::error::the sheet harness did not build or run (gradle exit $PRODUCED): nothing was measured"
    exit 3
  fi
else
  # No Gradle, no Android SDK. tools/harness/beam-harness.sh compiles a slice of this repo without
  # either, and it is the right tool here - except that the slice this harness needs reaches
  # BbsGenerator.kt through DxfExporter's BbsEntry import, and that file carries @Parcelize. The beam
  # harness refuses such a slice on purpose: it stubs the annotation, the Parcelize plugin never runs,
  # and a green there would not mean the app compiles. Refusing is correct, so this script says why
  # rather than producing a sheet nothing compiled.
  echo "::error::no ./gradlew here, and the no-Gradle path is refused by tools/harness/beam-harness.sh:" \
       "the slice reaches BbsGenerator.kt (@Parcelize) through DxfExporter's BbsEntry import. Run this" \
       "script on a machine with the Android SDK, or teach the beam harness a real Parcelize plugin first."
  exit 3
fi

# What the harness did not draw, beside what it did. A page that is neither drawn nor declared is the reading this
# file exists to prevent: the loop below reads the folders that exist, so an absent folder would be measured by
# nothing and would sit in the log looking exactly like a sheet that came back clean.
if [ -s "$OUT/00-undrawn.txt" ]; then
  echo "pages this harness does not draw, declared with their reason:"
  sed 's/^/  /' "$OUT/00-undrawn.txt"
else
  echo "::warning::the harness wrote no 00-undrawn.txt: this run cannot say which pages it did not draw"
fi

# ── Ask the sheet questions ──────────────────────────────────────────────────────────────────────────
PAGES="$PAGE"
if [ "$PAGE" = "all" ]; then
  PAGES=$(ls -1 "$OUT" 2>/dev/null | tr '\n' ' ')
fi

WORST=0
MODES=""
for p in $PAGES; do
  DIR="$OUT/$p"
  DXF="$DIR/03-drawing.dxf"
  if [ ! -s "$DXF" ]; then
    echo "page=$p sheet=none (the harness registered no sheet for this page, or it threw: see its output)"
    [ "$WORST" -lt 3 ] && WORST=3
    continue
  fi
  MODE=$(sed -n 's/^mode=//p' "$DIR/03-drawing-source.txt" 2>/dev/null | head -1)
  NOTE=$(sed -n 's/^note=//p' "$DIR/03-drawing-source.txt" 2>/dev/null | head -1)
  # The mode is on the verdict line and not only in the source note: when a verdict reaches a person, the
  # first question is whether the sheet was reached the way the app reaches it. DIRECT says it was not.
  MODES="$MODES$p:${MODE:-unknown} "
  echo "page=$p mode=${MODE:-unknown} bytes=$(stat -c%s "$DXF")"
  echo "  what the harness reached: ${NOTE:-not stated}"

  PAPER=not-run
  if [ -f tools/ci/check-sheet-paper.py ]; then
    python3 tools/ci/check-sheet-paper.py "$DIR" > "$DIR/04-paper.txt" 2>&1
    PAPER=$?
  fi
  OVERLAP=not-run
  if [ -f tools/ci/check-sheet-overlaps.py ]; then
    python3 tools/ci/check-sheet-overlaps.py "$DXF" > "$DIR/04-overlaps.txt" 2>&1
    OVERLAP=$?
  fi
  echo "  paper=$PAPER overlaps=$OVERLAP (0 clean, 1 a sheet does not measure / text stacked, 2 unreadable)"
  sed -n '1,6p' "$DIR/04-paper.txt" 2>/dev/null | sed 's/^/    paper: /'
  sed -n '1,6p' "$DIR/04-overlaps.txt" 2>/dev/null | sed 's/^/    overlaps: /'

  case "$PAPER" in 0) : ;; *) [ "$WORST" -lt 5 ] && WORST=5 ;; esac
  case "$OVERLAP" in
    0) : ;;
    1) [ "$WORST" -lt 4 ] && WORST=4 ;;
    *) [ "$WORST" -lt 5 ] && WORST=5 ;;
  esac
done

echo "verdict=$WORST (0 clean, 3 nothing measured, 4 text stacked, 5 a question not answered) pages=${MODES% }"
echo "note: this measured the sheet, not the page. The screen, the exported report and the input-change pair"
echo "      still need the device run (tools/ci/run-page-artifacts.sh)."
exit "$WORST"
