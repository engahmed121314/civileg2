#!/usr/bin/env bash
# One page's device artifacts: run PageArtifactTest for one page id on the connected emulator, pull
# everything the test wrote out of the app, and check the files that page owes before it can be called
# done. What it owes is not a constant list in this script: it is declared per page in
# tools/ci/page-artifact-contract.txt, and a page with no line there fails rather than passes.
#
# Used by .github/workflows/page-artifacts.yml; also runnable by hand where an emulator is up:
#   bash tools/ci/run-page-artifacts.sh stair
#
# Exit codes, because the workflow retries on 3 only:
#   0  the test passed, the five files a finished page has are in the artifact folder, and the sheet
#      questions were answered (04-overlaps.txt)
#   2  the test ran and wrote files, but the page is not complete: read result.txt and the dumps
#   3  nothing usable came back: the emulator, the build or the install failed before the test wrote
#   4  the files are there and the sheet has text stacked on text (a page whose contract line asks for
#      03-drawing.dxf)
#   5  the files are there and the sheet questions were not answered: the checker is missing, it could
#      not read one of the files (its own exit 2), or it returned a code that is not a verdict
#   6  what this page owes was never declared: tools/ci/page-artifact-contract.txt is missing, has no
#      line for this page, or declares that the page owes nothing
#   7  the sheet's own text does not parse: a bar callout is not count, diameter, spacing, a label lost its
#      item letter, a replacement marker stands where a glyph could not be printed, or the check could not
#      read one of the files. "No non-ASCII text" passes every one of those, which is why it is not the check.
#   8  the contract line excuses this page a 02-report.pdf and the page did not prove it may be excused: the
#      case has to write report_control=absent after asserting no report control is on the page. Without that
#      line an edit to the contract file would be enough to silence the PDF half of the page check.
#   9  the page was never measured: the case could not reach its own entry point, so the run produced no evidence
#      about the page at all. It is neither a pass nor a defect, and it used to be reported as 2 - the word for an
#      incomplete page - which sent readers to a page nothing had touched.
set -uo pipefail

PAGE="${1:?usage: run-page-artifacts.sh <page>}"
CLASS="com.civileg.app.PageArtifactTest"
OUT="app/build/page-artifacts/$PAGE"
REPORT="app/build/reports/androidTests"
# Both are this attempt's output only: a stale report from an earlier attempt would make a dead
# emulator look like a test that ran, and the retry is keyed on that difference.
rm -rf "$OUT" "$REPORT"
mkdir -p "$OUT"

# A retry must not pick up the previous attempt's files off the device: the pull below reads the
# page folder, and a folder left by an earlier attempt would make a dead run look complete.
if [ -f app/build/outputs/apk/free/debug/output-metadata.json ]; then
  PREV=$(python3 -c 'import json;print(json.load(open("app/build/outputs/apk/free/debug/output-metadata.json"))["applicationId"])' 2>/dev/null || true)
  if [ -n "$PREV" ]; then
    adb shell run-as "$PREV" rm -rf "files/drawing-samples/page/$PAGE" >/dev/null 2>&1 || true
  fi
fi

ATTEMPT_START_MS=$(( $(date +%s) * 1000 - 60000 ))

./gradlew connectedFreeDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$CLASS" \
  -Pandroid.testInstrumentationRunnerArguments.pageArtifact="$PAGE" \
  -Pandroid.testInstrumentationRunnerArguments.pageArtifactSha="${GITHUB_SHA:-unknown}" \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true \
  --no-daemon
TEST_EXIT=$?

# The real application id, never an assumed suffix.
PACKAGE=""
if [ -f app/build/outputs/apk/free/debug/output-metadata.json ]; then
  PACKAGE=$(python3 -c 'import json;print(json.load(open("app/build/outputs/apk/free/debug/output-metadata.json"))["applicationId"])' 2>/dev/null || true)
fi

if [ -n "$PACKAGE" ]; then
  # The page folder the test writes: files/drawing-samples/page/<page>.
  adb exec-out run-as "$PACKAGE" tar -C "files/drawing-samples/page/$PAGE" -cf - . > "$OUT/pull.tar" 2>/dev/null
  tar -xf "$OUT/pull.tar" -C "$OUT" 2>/dev/null
  # The files as the app wrote them, so a case that failed before copying still leaves the PDF and the DXF.
  adb exec-out run-as "$PACKAGE" tar -C "/storage/emulated/0/Android/data/$PACKAGE/files/Documents" -cf - . > "$OUT/app-documents.tar" 2>/dev/null
  if [ -s "$OUT/app-documents.tar" ]; then
    mkdir -p "$OUT/app-documents"
    tar -xf "$OUT/app-documents.tar" -C "$OUT/app-documents" 2>/dev/null
  fi
  rm -f "$OUT/pull.tar" "$OUT/app-documents.tar"
fi

# The page folder is cleared on the device above, but if that clear could not run the pull would bring
# back the previous attempt's files and a dead run would read as complete. The manifest carries the
# time the test wrote them, so anything older than this attempt is dropped rather than counted.
STAMP=$(sed -n 's/^timestamp_ms=//p' "$OUT/manifest.txt" 2>/dev/null | head -1)
if [ -n "$STAMP" ] && [ "$STAMP" -lt "$ATTEMPT_START_MS" ]; then
  echo "::warning::the pulled page files were written before this attempt started ($STAMP < $ATTEMPT_START_MS): treating them as stale"
  rm -f "$OUT/01-page.png" "$OUT/02-report.pdf" "$OUT/03-drawing.dxf" \
        "$OUT/01-page.txt" "$OUT/04-before-input-change.txt" "$OUT/05-after-input-change.txt"
fi

# What a finished page has, in the owner's own words: the calculations, the device screen, the PDF the
# page exports, the drawing, and a run where an input changed and the page responded. That requirement is
# the same for every page, so it lives in one place - tools/ci/page-artifact-contract.txt - and this
# script asks that file what this page owes instead of carrying its own copy of the list. A page with no
# line in the file, or a line that says NONE, fails below rather than passing an empty gate: an
# undeclared page is not a page that owes nothing, it is a page nobody has said what it owes.
CONTRACT="tools/ci/page-artifact-contract.txt"
REQUIRED=""
if [ -f "$CONTRACT" ]; then
  REQUIRED=$(awk -v p="$PAGE" '$1 == p { $1 = ""; sub(/^[ \t]+/, ""); print; exit }' "$CONTRACT")
fi
CONTRACT_CODE=0
if [ ! -f "$CONTRACT" ]; then
  CONTRACT_CODE=6
  echo "::error::$CONTRACT is missing: without it this page's obligations are undeclared"
elif [ -z "$REQUIRED" ]; then
  CONTRACT_CODE=6
  echo "::error::no artifact contract declared for page '$PAGE' in $CONTRACT: an undeclared page cannot be judged complete"
elif [ "$REQUIRED" = "NONE" ]; then
  CONTRACT_CODE=6
  echo "::error::page '$PAGE' is declared as owing no artifacts: a page that owes nothing is either not a page or an abandoned one, and both need a person"
fi

# A page no run reaches is marked NOT-RUN on its line. The marker is read rather than left as a comment, because
# the failure it prevents is silent: a page whose line is complete and whose case never runs reads exactly like a
# page that passes. Asking for one is a contradiction and says which half is wrong.
case " $REQUIRED " in
  *" NOT-RUN "*)
    CONTRACT_CODE=6
    echo "::error::page '$PAGE' is declared NOT-RUN in $CONTRACT: no matrix entry in .github/workflows/page-artifacts.yml runs it, so nothing has compared these files. Either add the page to that matrix and drop the marker, or stop asking for this page."
    REQUIRED=$(echo "$REQUIRED" | sed -e 's/ NOT-RUN / /' -e 's/^NOT-RUN //' -e 's/ NOT-RUN$//')
    ;;
esac
MISSING=""
for f in $REQUIRED; do
  [ "$f" = "NONE" ] && continue
  [ -s "$OUT/$f" ] || MISSING="$MISSING $f"
done

# A page whose line omits 02-report.pdf is excused the PDF, and the excuse has to be proved by the page: its case
# asserts that no report control is on the screen and then writes report_control=absent. A contract line on its own
# cannot excuse a page, or a one-line edit to a data file would silence the PDF half of the check.
REPORT_EXCUSED=0
case " $REQUIRED " in
  *" 02-report.pdf "*) : ;;
  *) REPORT_EXCUSED=1 ;;
esac
REPORT_CONTROL=$(sed -n 's/^report_control=//p' "$OUT/02-report-absent.txt" 2>/dev/null | head -1)

# Evidence from a step that threw. The harness catches the throw, records it and takes FAILED-<step>.png
# and FAILED-<step>.txt at the moment of the failure (SampleKit.kt:393-399), then carries on with the next
# step. Those files are the only thing that says what happened, and a gate that reports "missing
# 01-page.png" and nothing else throws them away: the page reads as a page that produced nothing rather
# than as a page that failed at the design tap. So the failing steps are named here, carried in result.txt
# and in the step summary, and the verdict stays red - evidence is not completion.
FAILED_STEPS=""
for f in "$OUT"/FAILED-*.txt; do
  [ -f "$f" ] || continue
  ST=$(basename "$f" .txt); ST=${ST#FAILED-}
  FAILED_STEPS="${FAILED_STEPS}${FAILED_STEPS:+,}${ST}"
done
FAILED_FILES=$(ls -1 "$OUT"/FAILED-* 2>/dev/null | wc -l | tr -d ' ')
if [ -n "$FAILED_STEPS" ]; then
  echo "::warning::the page threw in step(s): $FAILED_STEPS - see the FAILED-* frames and failures.txt in the artifact"
fi

# A failure does not have to come from a step that threw. PageArtifactTest records the PDF check with
# k.failures += "PDF: not a readable PDF (bytes=..., pages=...)" after the export step has returned, so no
# FAILED-<step>.txt is written and the line above leaves FAILED_STEPS empty. Run 4e3d13f0f on the retaining wall did
# exactly that: result.txt said failed_steps=none, failures.txt held the PDF failure, and test_exit=1 and exit=2 sat
# beside the summary. A reader who opens result.txt without the exit code is told the page passed every step, which is
# the fake green in its other direction. So the subjects come from failures.txt as well: whatever failed is named,
# whether or not a step threw.
FAILURE_COUNT=0
FAILURE_SUBJECTS=""
if [ -s "$OUT/failures.txt" ] && [ "$(head -1 "$OUT/failures.txt")" != "none" ]; then
  # An entry is a line that names a failure. failures.txt opens with a header block - "# sha=...", "# folder=...",
  # six lines on the beam run - and those lines are not failures: counting every non-empty line reported 9 where the
  # case had recorded 3, and the same six lines were read as subjects, so failed_steps began with "# artifact=failures.txt".
  # A "#" line is the file's own record of how it was captured, and both the count and the subjects skip it.
  FAILURE_LINES=$(awk 'NF && $0 !~ /^#/' "$OUT/failures.txt")
  FAILURE_COUNT=$(printf '%s' "$FAILURE_LINES" | awk 'NF' | wc -l | tr -d ' ')
  # The subject of a line is what it names before the first colon, with a leading "STEP " dropped: a step that threw is
  # also a FAILED-<step> file, and the two have to come out as one entry rather than as "2-design" and "STEP 2-design".
  FAILURE_SUBJECTS=$(printf '%s\n' "$FAILURE_LINES" | awk 'NF { line=$0; sub(/:.*/, "", line); sub(/^STEP /, "", line); print line }' | sort -u | paste -sd, -)
fi
if [ -n "$FAILURE_SUBJECTS" ]; then
  if [ -z "$FAILED_STEPS" ]; then
    FAILED_STEPS="$FAILURE_SUBJECTS"
  else
    FAILED_STEPS="$FAILED_STEPS,$FAILURE_SUBJECTS"
  fi
  # One entry per subject, in a stable order: a step that threw is also a line in failures.txt, and the summary must not
  # say "2-design,2-design" for one failure.
  FAILED_STEPS=$(printf '%s' "$FAILED_STEPS" | tr ',' '\n' | awk 'NF' | sort -u | paste -sd, -)
  echo "::warning::the case recorded failure(s) without a step throwing: $FAILURE_SUBJECTS ($FAILURE_COUNT failure(s)) - see failures.txt in the artifact"
fi

# The device's own clocks, and the case's note when it had to re-open the page, in the one channel a reader
# without a session can open. GitHub shows a run's logs only to a signed-in session ("Sign in to view logs"),
# so evidence printed into the log is evidence nobody can read; annotations are public. The stamps exist to say
# whether the emulator was suspended, and they are useless in a file that needs a token to reach. Two annotations
# per page and no more: a workflow command ends at the newline, and a step that emits more than ten of them has
# the rest dropped, so everything is flattened into one line per kind rather than one line per stamp.
CLOCKS=""
for f in "$OUT"/clock-*.txt; do
  [ -f "$f" ] || continue
  CLOCKS="$CLOCKS$(basename "$f" .txt) $(tr '\n' ' ' < "$f" | sed 's/[[:space:]][[:space:]]*/ /g; s/ $//'); "
done
if [ -n "$CLOCKS" ]; then
  CLOCKS="${CLOCKS% }"; CLOCKS="${CLOCKS%; }"
  echo "::warning::$PAGE clocks (device wall, elapsed and uptime at each step): $CLOCKS"
fi
if [ -s "$OUT/12-recreated.txt" ]; then
  RECREATED=$(tr '\n' '|' < "$OUT/12-recreated.txt" | sed 's/|/ | /g; s/[[:space:]][[:space:]]*/ /g; s/ | $//')
  echo "::warning::$PAGE was re-opened mid-run: ${RECREATED:0:1200}"
fi

# The sheet questions, answered from the files: does any text on the sheet land on other text. The verdict
# follows the files the page produced, not its contract line: the check below already runs on whichever of the
# two the page wrote, so a report with text stacked on text is a defect whether or not the page also owes a
# drawing. It used to be a hand-kept list here (" footing ") and then a set derived from the contract, and both
# readings excused a page that owes only a report - plan2d today - so its stacks were printed into
# 04-overlaps.txt and the run stayed green. The rule: a file the page wrote and a reader reads gets a verdict.
#
# The workflow's own step still derives a list from the contract line, and that branch no longer decides
# anything here: a page whose overlap exit is 1 now fails this script, so the workflow step never reaches its
# own case for that page. Removing the dead branch there is a separate change and is not made by this one.
OVERLAP_EXIT="not-run"
# The check runs on whichever of the two files the page produced. It used to require both, so a page excused a report -
# plan2d is one, and its contract line says why - was never checked at all: 04-overlaps.txt read not-run, which reads
# exactly like a pass, and a sheet with its table printed through its dimension numbers went out under a green.
OVERLAP_INPUTS=""
[ -s "$OUT/02-report.pdf" ] && OVERLAP_INPUTS="$OUT/02-report.pdf"
[ -s "$OUT/03-drawing.dxf" ] && OVERLAP_INPUTS="${OVERLAP_INPUTS:+$OVERLAP_INPUTS }$OUT/03-drawing.dxf"
if [ -n "$OVERLAP_INPUTS" ] && [ -f tools/ci/check-sheet-overlaps.py ]; then
  python3 tools/ci/check-sheet-overlaps.py $OVERLAP_INPUTS > "$OUT/04-overlaps.txt" 2>&1
  OVERLAP_EXIT=$?
  cat "$OUT/04-overlaps.txt"
fi

# The sheet's text, checked for shape rather than for characters. A callout that lost its diameter sign reads
# "3214 @ 250mm", which is ASCII; a label that lost its item letter reads "()", which is a missing character. The
# non-ASCII count is satisfied by both, so the question asked here is whether each string still parses as the thing
# it claims to be. Its own artifact, so a reader can see what the sheet said.
GLYPH_EXIT="not-run"
if [ -s "$OUT/02-report.pdf" ] && [ -s "$OUT/03-drawing.dxf" ] && [ -f tools/ci/check-sheet-glyphs.py ]; then
  python3 tools/ci/check-sheet-glyphs.py "$OUT/02-report.pdf" "$OUT/03-drawing.dxf" > "$OUT/06-glyphs.txt" 2>&1
  GLYPH_EXIT=$?
  cat "$OUT/06-glyphs.txt"
fi

RAN=0
if [ -d "$REPORT" ] && [ -n "$(ls -A "$REPORT" 2>/dev/null)" ]; then RAN=1; fi
if [ "$CONTRACT_CODE" -ne 0 ]; then
  EXIT_CODE=$CONTRACT_CODE
elif [ "$TEST_EXIT" -eq 0 ] && [ -z "$MISSING" ]; then
  EXIT_CODE=0
elif [ "$RAN" -eq 0 ]; then
  EXIT_CODE=3
else
  EXIT_CODE=2
fi
# 4: the page produced a report or a drawing, and that file has text stacked on text. The files stay in the
# artifact; the run is red.
#
# 5: the sheet questions were not answered. The checker's own exit code is a contract: 0 clean, 1 text
# stacked on text, 2 a file could not be read. Only 1 used to turn a page red, so a checker that could
# not open the PDF (exit 2, which is what a missing pdftotext looks like) left the run green: a green
# verdict over a file nobody read. Every code that is not a clean answer fails here.
if [ "$EXIT_CODE" -eq 0 ]; then
  case "$OVERLAP_EXIT" in
    0) : ;;
    1) EXIT_CODE=4 ;;
    3)
      # Read, and not measurable: the sheet has no boxes file beside it, so nothing was compared. A failure for the
      # same reason 1 is - the file was not checked - and named on its own line rather than folded into the catch-all
      # so the job log says which of the two happened.
      EXIT_CODE=5 ;;
    not-run)
      # The checker never ran because the page wrote neither a report nor a drawing, so there is no file to compare
      # and no sheet question to answer. That is not the "nobody read it" case this code exists for: the page's own case has
      # to have proved the excuse, which is the same pair the workflow's sheet step demands before it excuses a page.
      # Without this, a page with no report control could never reach 0: plan2d produced every file it owes, passed
      # its case with no failures, and was still marked 5 (run 49713415560).
      if [ "$REPORT_EXCUSED" -eq 1 ] && [ "$REPORT_CONTROL" = "absent" ]; then : ; else EXIT_CODE=5; fi ;;
    *) EXIT_CODE=5 ;;
  esac
fi
# 7: the sheet's text does not parse. A checker that could not read a file is not a clean answer either, the same
# rule the overlaps check follows: a green verdict over a file nobody read is the defect this exists to catch.
if [ "$EXIT_CODE" -eq 0 ] && [ "$GLYPH_EXIT" != "not-run" ] && [ "$GLYPH_EXIT" -ne 0 ]; then
  EXIT_CODE=7
fi
if [ "$EXIT_CODE" -eq 0 ] && [ "$REPORT_EXCUSED" -eq 1 ] && [ "$REPORT_CONTROL" != "absent" ]; then
  EXIT_CODE=8
fi

# Three states, and a word for each. A case that never got in - its own entry point was never displayed - has
# measured nothing, and until now it borrowed the word for a defect: concrete_mix is red on every run because its
# case cannot find "Concrete Mix" in English or either Arabic form, and that red sends a reader to a page nobody
# has ever photographed. The case names the step it died in as "page <id>", so a run whose ONLY failed step is that
# one measured nothing. It is not a pass, and it is not a page defect either.
MEASURED="yes"
if [ "${FAILED_STEPS}" = "page $PAGE" ]; then
  MEASURED="no"
  if [ "$EXIT_CODE" -eq 2 ]; then
    EXIT_CODE=9
    echo "::warning::page $PAGE was never measured: its case could not find the page's own entry point, so this run says nothing about the page - neither a pass nor a defect. See failures.txt."
  fi
fi

{
  echo "page=$PAGE"
  echo "measured=$MEASURED"
  echo "version_name=$(sed -n 's/^version_name=//p' "$OUT/manifest.txt" 2>/dev/null | head -1)"
  echo "build_sha=$(sed -n 's/^sha=//p' "$OUT/manifest.txt" 2>/dev/null | head -1)"
  echo "test_exit=$TEST_EXIT"
  echo "exit=$EXIT_CODE"
  echo "missing=${MISSING:-none}"
  echo "failed_steps=${FAILED_STEPS:-none}"
  echo "failures=${FAILURE_COUNT}"
  echo "failed_files=${FAILED_FILES:-0}"
  echo "overlaps_exit=$OVERLAP_EXIT"
  echo "report_control=${REPORT_CONTROL:-not-stated}"
  echo "glyphs_exit=$GLYPH_EXIT"
  echo "package=${PACKAGE:-unknown}"
  echo "ci_sha=${GITHUB_SHA:-unknown}"
  for f in "$OUT"/*; do
    [ -f "$f" ] && echo "file=$(basename "$f") bytes=$(stat -c%s "$f")"
  done
} > "$OUT/result.txt"

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "## Page artifacts: $PAGE"
    echo ""
    echo "| file | bytes |"
    echo "|------|-------|"
    for f in "$OUT"/*; do
      [ -f "$f" ] && echo "| $(basename "$f") | $(stat -c%s "$f") |"
    done
    echo ""
    echo "exit=$EXIT_CODE missing=${MISSING:-none}"
  } >> "$GITHUB_STEP_SUMMARY"
fi

if [ -n "$MISSING" ]; then
  echo "::error::page $PAGE produced no:$MISSING"
fi
exit "$EXIT_CODE"
