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
| EcpWind | Clears on every input (`state = null` in each callback, 10 of 10). |
| AdvancedDesign | Clears on 5 of 6 inline callbacks. |
| Beam | Inputs go through `touch("<field>")`; what `touch` does to the result was not read. |
| Column | Every input goes through `ColumnViewModel.updateInputs`, which clears the result for every edit except the two rebar-card fields (its own comment says so). |
| Retaining wall | Inputs are local `mutableStateOf` setters with no visible invalidation; the result feeds a BBS built in `remember(result, ...)`. Not read to the design action. |
| Footing, Slab, Flat slab, Hordi, Waffle, Stair, Tank, Pile, Raft, Strip, Post-tensioned, Wall opening, Steel design, Frames, Plan2D, Quality engineer, Soil structure, Wind load | Not read. The counter above is the only evidence, and it is not enough to call any of them clean or stale. |

Read one page at a time, in this order: find the result state, list every input that reaches the calculation, and check
each one against the rule above. A page with a captured-inputs snapshot is the cheaper case: compare the snapshot with
the fields at draw and export time.
