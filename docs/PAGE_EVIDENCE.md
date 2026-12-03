# Page evidence: sample cases and artifact map

A page is closed only with calculations, a device screen frame, the exported PDF, the drawing and an
input-change test. This file defines how CI produces those, and where to cite them.

## Convention

1. One test class per page, `<Page>SampleUiTest`, one `SampleKit(rule, "<folder>")`. The folder is the page id in
   `docs/page-evidence.json`.
2. Inputs come from the page's documented example or a hand calculation. State the source in the class comment.
   A case that produces NOT ASSESSED is valid if its artifacts exist and the case says so.
3. Every case id (`C1`, `R4`, `1`, `3a`) writes, in the folder: a frame (`<case>-...png`), a text dump of the whole
   page (`<case>-result.txt`, including the checks block), and a PDF named after the case when the page exports.
4. Expected values are written before the run, in the test (`k.expect`, `k.expectAbsent`) and in
   `docs/page-evidence.json` (`expect`, `forbid`, `pdf_expect`, `pdf_forbid`, page-level `forbid`). The forbid list
   proves a page does not show content it must not have (a settlement row, a stress bulb, a cover value, a code name).
5. An input change is a pair of dumps taken before and after changing one field. CI writes
   `<page>/change<N>-diff.txt` from the pair and marks it CHANGED or NO-EFFECT.
6. Mismatches never hide: `failures.txt` per page, and `expectation-mismatches.txt` from CI. A test may set
   `k.soft = true` to publish a mismatch as evidence instead of failing the instrumentation run.
7. The map is edited in the same PR that adds, renames or removes a case.

## Where the artifacts are

Each Android CI run on a branch or PR publishes:

| artifact | content |
|---|---|
| `actual-drawing-samples` | `<page>/<file>`: frames, dumps, PDFs, DXFs, `failures.txt` exactly as the app wrote them |
| `page-evidence` | `INDEX.md`, `index.json`, and per page: change diffs, `expectation-mismatches.txt`, `<pdf>.txt` (pdftotext), `<pdf>-page-N.png` |

Cite as: run id, artifact name, path. Example: `run 123456 / actual-drawing-samples / wallopening/C1-ecp.pdf`.
The PDF and DXF are delivered as files. The checks block of each page is in its dump.

## Page status

See `docs/page-evidence.json`. `active`: case on master, CI fails when a mapped file is missing. `pending`: case not
on master or expectations not yet confirmed on this build, reported but never failing. `none`: no case yet.
