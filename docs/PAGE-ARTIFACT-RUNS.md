# A red page is not yet a measurement of that page

Run 52372209654 at `42e02c6638`: of the 28 page jobs, 27 completed and all 27 failed. `wall_opening`
never completed: its emulator step ran 29 minutes against five to ten for every other page in the run,
and it was cancelled without a result. Its page is **not measured** on this run. So the count is 27
failed of 28 attempted, with the 28th unmeasured - and those failures are not yet a measurement of 27
pages.

That is the finding, and it is bigger than any single page: **the same commit produced different
results on two consecutive runs.** Both runs are at master `42e02c6638`. On run 52253518014,
`concrete_mix`, `wind_load` and `soil_structure` failed on a `scrollTo` for their own page title and
produced no design dump at all. On run 52372209654 the same three pages at the same sha produced
artifacts: `concrete_mix` a 33625-byte dump and a 418 KB report PDF with `overlaps_exit=0`,
`soil_structure` everything with `missing=none`, `wind_load` a 5255-byte dump.

A check whose result changes between runs on the same commit is measuring the harness, not the page.
Until a page's red reproduces, it says something about the run and nothing about the app, and reading
27 reds as 27 broken pages is the mistake this note exists to prevent.

Tonight the run produced a truncated capture, a capture the case destroyed before uploading it, three
different dump defects, a job that never finished, and a page the harness could not scroll. **Every one
of those is the gate failing to measure, and not one of them is a page failing.**

## What each of the four remaining reds actually is

They are four different kinds of red, and only the first is the gate's own subject.

- **`concrete_mix`** - the declared sentence prints **7 times** where the rule is once. This is a real
  declaration defect: either the page duplicates a sentence it should print once, or the count is
  reading the same text at several scroll offsets. It is the only one of the four that is unambiguously
  about a sentence.
- **`soil_structure`** - `EXPORT 02-report: no node on the page matches this control's label or
  description`. The export control cannot be found. This page declares no required strings, so it
  cannot be failing a declaration it never made.
- **`wind_load`** - the dump is 5255 bytes against 33625 for `concrete_mix`, and the page's first
  failure is that the harness could not scroll it. A viewport-sized dump is not evidence that a page
  omits a sentence. The declaration's own comment says the sentence comes out unless a run that can
  read the whole page confirms it; this run is not that run.
- **`column`** - `SELECTION: the control for 2131821109 is not selected after the tap`. The case cannot
  reach the page, so nothing is being said about it at all.

## Why the seven required-string reds were not seven missing sentences

The class was placed from five dumps and the contract, and the answer was four causes with at most one
page defect:

- two declarations named the wrong language - `post_tensioned` certainly (the page prints
  `تصميم الإجهاد المسبق`, the declaration named `Prestress Design`, and the English half is in the tree
  nowhere), `pile` possibly;
- one assertion ran before the page could satisfy it (`frame`, which asserted a Results tab on the start
  panel, before its own first step);
- one capture disclaimed its own evidence and was used anyway (`footing`: `CAPTURE 01-page: truncated,
  the walk did not reach the end of the page: the soft keyboard was still up over the page` followed by
  two `EXPECT footing required strings: text not found`);
- three pages produced nothing, which is a statement about the run.

No page in that class is "forgot to print a sentence", except possibly `frame`'s tab, which stays open
until a capture exists that was taken after a frame is on the page.

## What would make a run readable

1. A capture that reaches the end of the page, or says it did not and is treated as unmeasured rather
   than as an absence - the `expectMeasured` path in `SampleKit`, and the `CAPTURE ... truncated`
   notice that already exists and was not being read.
2. A page that fails on `scrollTo` for its own title has not been measured; its red should be filed as
   "unreachable", not as a page defect. That is what exit 9 already means, and it needs to be what the
   run reports rather than one of the 27.
3. A diff of a page's artifacts between two runs at the same sha. Every one of the four above would
   have been caught by it, and none of them was caught by reading a single run.
