# Wind load and concrete mix page evidence

Two instrumentation tests that produce the device-side evidence for the wind load page and the concrete mix page, and
nothing else. They run on base head `e7209d6b` on branch `ci/ecp-weld-page-2`.

## Files

- `app/src/androidTest/java/com/civileg/app/WindLoadSampleUiTest.kt`
- `app/src/androidTest/java/com/civileg/app/ConcreteMixSampleUiTest.kt`

No production code, no `SampleKit.kt` change, no workflow change.

## What each test does

1. Opens the page from home and proves it opened: the page's own title is on a screen that did not carry it before the
   tap, and the notes record whether the title was already up (which would make the title alone inconclusive).
2. Sets a fixed input set and writes it to `<page>-inputs.txt` together with the values it left at the page's own
   defaults, named by file and line so the artifact does not rest on them silently.
3. Runs the page's own calculate action and waits for its results card.
4. Captures the screen and dumps the page's text.
5. Taps the page's own export button, copies the PDF the app wrote, and writes the PDF's extracted text next to it.

There are no value assertions and no layout assertions. The job is to produce the artifact for a human to read. What the
test does fail on is the artifact not existing: a missing or empty report, a page that never opened, and a calculate
that produced no result are all reported by name.

## Files each page leaves in `files/drawing-samples/<page>/`

| File | Wind load | Concrete mix | What it is |
| --- | --- | --- | --- |
| `<page>-screen.png` | `windload-screen.png` | `concretemix-screen.png` | Screen capture of the page at the top, after the run |
| `<page>-result.txt` | `windload-result.txt` | `concretemix-result.txt` | The page's text, walked to the end |
| `<page>-inputs.txt` | `windload-inputs.txt` | `concretemix-inputs.txt` | The fixed input set and the defaults it did not set |
| `<page>-report.pdf` | `windload-report.pdf` | `concretemix-report.pdf` | The page's own exported report |
| `<page>-report-pdf.txt` | `windload-report-pdf.txt` | `concretemix-report-pdf.txt` | That report's text, extracted with iText |
| `notes.txt`, `failures.txt` | shared per folder | shared per folder | What the test chose and what it found |

## Where the artifact goes

`tools/ci/run-instrumentation-samples.sh` pulls `files/drawing-samples` into `app/build/drawing-samples` before it checks
the test exit code, and `.github/workflows/android.yml:299-305` uploads `app/build/drawing-samples/` as
`actual-drawing-samples` with `if: always()`. Both subfolders ride along, so no workflow change is needed for the
artifact to survive the run.

The `test -s` guard is in `wind-concrete-samples-check.txt`. Append it to the end of
`tools/ci/run-instrumentation-samples.sh`. Without it a page whose artifact never got written is a green run.

## Fixed input sets

Wind load sets Basic Speed 45, Building Height 30, Building Width 20, Building Depth 15, No. of Floors 10. Everything
else is the ViewModel's initial value (`WindLoadViewModel.kt:56-70`): terrain SUBURBAN, shape RECTANGULAR, roof FLAT,
slope 0.0, importance 1.0, topography 1.0, windward openings off, flexible off, frequency 1.0 Hz, damping 0.02.

Concrete mix sets Target fc' 35 and Std. Deviation 4.0. Everything else is the screen's initial value
(`ConcreteMixScreen.kt:78-90`): exposure MODERATE, max aggregate 20.0 mm, fineness modulus 2.70, fine SG 2.65, coarse
SG 2.70, slump 75-100 mm, cement OPC, admixtures off, dosage 1.0 %.

## Two findings these tests carry

1. **Neither page exports a drawing as a file.** Both ViewModels pass `drawingBitmap` to
   `ExportManager.exportReportAndDxf` and no `DxfDrawable` (`WindLoadViewModel.kt:349`, `ConcreteMixViewModel.kt:176`),
   and `ExportManager` writes the DXF sibling only when a `DxfDrawable` is supplied (`ExportManager.kt:268`). So the
   "drawing" for these two pages is the three-section image inside the PDF, and there is no `.dxf` to hand to a
   reviewer. That is recorded in `notes.txt` rather than worked around. If a separate drawing file is required, it is a
   page change, not a test change.
2. **Neither page is reachable through `SampleKit.open()`.** Both are home quick tools (`HomeScreen.kt:172-173`), not
   design-hub cards, and `open()` walks home -> design hub -> hub card. Bending `open()` to also look on home would
   weaken the one open check the whole suite rests on, so each test carries its own home-card open with the same proof.

## Unverified

Not run on a device or through CI. This is source, not evidence: the artifact exists only after an emulator run on a
branch that carries these two files. Until then there is no screen capture and no PDF for either page.
