# A result that outlives the inputs it was computed from

**Class, not a single bug.** A page that keeps its result in screen state while the fields that produced it change will
show a card, an exported PDF and a DXF sheet that describe the previous design, under fields that describe a new one.
Nothing about the screen looks wrong: the card is the card that was computed, the sheet is the sheet that was exported,
and the only way to notice is to remember what the inputs were when Solve was pressed. A stale result is invisible by
construction, which is why every page that has this gap also passes its own tests: an input-change test that compares
the screen with itself sees the typed field change and calls it a response.

## The rule

Every input that feeds the calculation must invalidate the result, the captured input snapshot and any exported sheet
together, at the moment it changes. A page may also guard the other way round - keep the result and refuse to draw or
export it while the fields disagree with the snapshot it carries - but the guard must cover every input, not the one
the page happened to think of.

## Worked example: the seismic page (fixed 2026-12-27)

The page kept `result`, `inputsUsed` (the PDF's input block) and the DXF sheet across every input change. Nine inputs
fed the base shear and none of them cleared any of the three: seismic zone, soil class, storey count, storey height,
total seismic weight, importance factor I, response modification R, the design code, and (after they were added) the
spectrum type and the Red Sea coast switch. Only the weight had a partial guard: `resultWeight` hid the drawing and the
export when the weight field no longer matched the result, and left the card itself on screen.

The fix is one `invalidateResult()` that nulls all three, called from every one of those inputs.

## The test that did not catch it, and the one that does

`PageArtifactTest`'s seismic case already had an `input change` step: it typed a new storey count, solved again, and
required the visible lines to change. That compares the screen with itself. The typed field is one of the visible
lines, so the step passes whether or not the card was recomputed, and it would have passed with the drawing printing
the old zone beside the new one.

The rule that follows: **a test can only catch staleness if the result carries the thing it was computed from, in a
place the test can read.** Comparing the screen with itself cannot, because the changed field is always one of the
lines that changed.

The step now also compares the result with the fields: after changing the zone it requires that no result card is
present at all, then solves and requires the card to name the new zone and not the old one. The card prints the zone
the result carries (`SeismicBaseShearResult.zoneAndAgLabel`), so a card that outlived the field prints the old zone
there and the test fails.

## Census: screened, not yet a census

A first pass counted, per screen, the inline `onValueChange` / `onCheckedChange` callbacks that also clear a result.
It is a screen, not a census: pages whose inputs go through a custom composable or a ViewModel are under-counted,
and a page can clear in the ViewModel and show zero here. What it does establish:

| Page | What this pass found |
|---|---|
| Seismic | **Had the gap on nine inputs; fixed 2026-12-27.** |
| Column | **Clean, and the model to copy.** The result carries a snapshot of every input it was computed from; `resultIsStale` is true when the snapshot disagrees with the live fields or with the rebar draft (`ColumnViewModel.kt:142`), and every export, BBS/BOQ and save refuses while it is (`:646`, `:676`, `:801`, `:1067`). `updateInputs` also nulls the result, the report and the snapshot for every geometry or load edit; the two rebar-card fields deliberately keep the result and flip `resultIsStale` instead, which is the guard done the other way round and done properly. |
| Retaining wall | **Clean.** `LaunchedEffect(height, wallLength, soilDensity, frictionAngle, surcharge, fcu, fy, selectedCode, excavationDepth, trenchWidth) { viewModel.clearResult() }` clears the result on every input the page holds (`RetainingWallScreen.kt:110`). |
| EcpWind | Clean: clears on every input (`state = null` in each callback, 10 of 10). |
| AdvancedDesign | Clears on 5 of 6 inline callbacks; the sixth was not read. |
| Beam | **Clean.** Every input routes through `touch("<field>")`, which clears the field's validation row, the captured diagram inputs and the result together (`BeamScreen.kt:165-169`), and the controls that do not type a field call `viewModel.clearResult()` directly (`:279`, `:311`, `:343`, `:373`). |
| Footing, Slab, Flat slab, Hordi, Waffle, Stair, Tank, Pile, Raft, Strip, Strap, Post-tensioned, Wall opening, Shear wall, Steel design, Frames, Plan2D, Quality engineer, Soil structure, Wind load, Settings | **Not read.** The ViewModel counters (update functions against `result = null` / `clearResult()`) are the only evidence, and they are not enough to call any of them clean or stale: a ViewModel can clear inside `calculate` and never on input, and a page can clear in the screen instead. |

Read one page at a time, in this order: find the result state, list every input that reaches the calculation, and check
each one against the rule above. The cheap version is Column's: make the result carry a snapshot of its inputs and
refuse to draw or export when the snapshot disagrees with the fields, which catches every input at once instead of
relying on each callback remembering to clear.

## Can Column's pattern be lifted? (read 2026-12-27, not built)

Yes, but only half of it, and the cheap half is not the part that costs.

**What is generic.** The mechanism is three lines of state and one guard: the result travels with a snapshot of the
inputs it was solved with; a getter turns the live inputs into one comparable key; staleness is
`result != null && snapshot.inputKey != liveKey`; and every surface that could carry the result - PDF, DXF, BBS/BOQ,
save - refuses while it is true. Nothing in that is about columns. It lifts into one small holder,
`SolvedSnapshot<T>(values: T, inputKey: List<Any?>, extraKey: String?)` plus `isStale(liveKey, liveExtra)`, and a
`refuseIfStale()` that the export paths call.

**What is not generic.** `inputKey` and the snapshot's fields are per page by nature: the key has to enumerate every
input that reaches that page's calculation, and the snapshot has to carry the parsed values that page's exports read.
A shared base class cannot know either. So each page still pays for: (a) building the snapshot at solve time, (b)
writing the key getter, (c) routing its exports, BBS/BOQ and save through the guard. The lift removes (c) and the
storage, not (a) and (b).

**What it would take.** About 50 lines of shared code, and then one page at a time: 28 ViewModels in `viewmodel/`
hold a `result`, and the ones that export or save (the design pages - beam, column, footing, strip, strap, combined,
raft, pile, slab, flat slab, hordi, waffle, stair, tank, retaining wall, shear wall, wall opening, post-tensioned,
steel, seismic, frames, soil structure) are the ones that gain it. Call it twenty pages, each with the same shape of
work.

**The catch, and the reason it should not be lifted as a refactor alone.** A key that misses one input is silent, and
it produces exactly the defect the pattern exists to prevent - a flag that says fresh while the result is stale, which
is worse than no flag because the export path now trusts it. So the lift has to travel with a per-page test that flips
every input and asserts the flag, which turns the census in this file into a test matrix. That test is the real cost,
and it is per page either way. Lift the holder if you like; do not lift it without the test.

## What a page must produce to claim the pattern

Column's snapshot-and-refuse is the reference. A lane claiming this pattern for a page is held to these four, in this
order - a page with three of them is a page with a flag its tests do not exercise:

1. **The key getter.** One property that turns every input reaching the calculation into a comparable value, reading
   the field text rather than the parsed number where the page has text fields, so an edit that skipped the recompute
   cannot parse to the same key. A second key for a draft that is adopted by an explicit action, where the page has one
   (Column's rebar draft), kept out of the input key on purpose.
2. **The snapshot, taken at solve time.** A record of the parsed values the shown result was computed from - what the
   exports and the save read instead of live UI state - stored beside the result with the key it was solved with.
3. **The guard on every path that could carry the result out.** PDF, DXF and the sheet builders, the BBS/BOQ path, the
   save, and the buttons that start them. A path left ungated is the defect, and it will be the one nobody exercises.
4. **The test that flips every input and asserts the flag**, plus the reverse for the draft fields that are meant to
   keep the result: edit the field, assert the flag is set, assert the export refuses. This is the expensive one, it is
   per page, and it is what makes the key exhaustive instead of merely plausible.
