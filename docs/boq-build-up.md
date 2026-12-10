# The build-up sheet (المقايسة)

The quantities page carries a build-up sheet beside the estimate. It is organised by the workbook's
own trade structure rather than as a list of items, and it is read in three layers: the element, the
quantity, and the rate.

## The three layers

| layer | what it is | where it comes from |
| --- | --- | --- |
| element | one line of the workbook: its line id, its position, its wording and its unit | the workbook structure (imported), or the catalogue's trade sections when no structure is imported |
| quantity | what the user measured, always in the line's own unit | typed on the row |
| rate | the price of one unit, with the four values below | typed on the row, or read from an .xlsx |

## A rate is four values

A rate is the value, its currency, the region it was priced in, and the date it was valid on. None of
them is optional and none is filled in behind the user: a rate with no date is refused with the reason,
not stamped with today's date.

The **region is one decision for the whole project** — the country and the currency at the top of the
page. A rate stamped in another region does not price a row in this project; it is shown on the row
with the gap `WRONG_REGION` and it enters no subtotal. Changing the project region re-reads every row,
which is the point: one decision instead of one question per row.

The region decision resolves the region question and nothing else. It never supplies a unit the
workbook does not print, and it never overrides an item whose unit contradicts its own description in
the source (`b034` is priced per m³ in the workbook while its description and every one of its
components are per m²).

## Rows that cannot be priced

A row that cannot be priced is a named gap. It is never zero, it is never averaged, and it never enters
a subtotal.

| gap | meaning |
| --- | --- |
| `BLANK_UNIT` | the workbook prints no unit for this line |
| `UNMATCHED` | the line is not matched to a catalogue item |
| `ELEMENT_UNIT_CONFLICT` | the line's unit is not its catalogue item's unit |
| `SOURCE_UNIT_CONFLICT` | the item's unit contradicts its own description in the source |
| `NO_RATE` | no rate has been entered or imported for this line |
| `UNIT_MISMATCH` | the rate's unit is not the element's unit |
| `WRONG_REGION` | the rate is priced in another region |

A row can also be priced and not yet measured. That is not a gap: it is counted separately, it stays
out of every total, and the sheet is not complete until it is measured.

## Money never crosses currencies

Rows are subtotalled per currency. One currency gives a subtotal and a total; more than one gives a
subtotal per currency and a combined total that is blocked with the reason, never a silent sum.

## The rate file

An .xlsx whose first row of headings names the columns. Headings are recognised in English and in
Arabic, so the user's own sheet does not have to be rewritten.

| column | required | what it is |
| --- | --- | --- |
| `line` or `item` | one of them | the workbook line id, or the catalogue key when exactly one line carries it |
| `rate` | yes | the value of the rate |
| `currency` | yes | the three-letter code the value is in |
| `region` | yes | the country the rate was priced in |
| `date` | yes | the day the price was valid, `yyyy-MM-dd`, or a date cell (read as the day count the file format stores) |
| `quantity` | no | a measured quantity, in the line's own unit |
| `unit` | no | the unit the rate is per; when it is given it must be the line's unit |

Every row is taken whole or refused with its row number and its reason. A row that names an item
carried by more than one workbook line is refused rather than guessed at, because only the user knows
which line the rate belongs to.

The file may carry every line or only the lines the user selected: a line with no row keeps whatever it
already had.

## The workbook structure

The structure is the workbook's own: its sheets, their order, and the lines each sheet carries. A line
keeps the workbook's line id and position, and it points at a catalogue key when one matches. The key
is a separate field, so a workbook id is never rewritten into a catalogue id, and two workbook lines may
carry the same catalogue item without collapsing into one row.

With no structure imported the page opens on a structure derived from the catalogue: one sheet per trade
section, one line per item, in the workbook's printed item order. It is labelled as derived everywhere
it is shown, because it is not the workbook's own sheet names and line ids.

A structure imported by mistake does not destroy what was measured: entries for lines the new structure
does not have are kept and counted, not deleted.

## What is proved, and what is not

The rules and the arithmetic are proved on the sheet in `BoqBuildUpProofTest`: a mixed-unit sheet read
from a real .xlsx, compared row by row (line order, quantity, unit, the rate with its stamp, the amount,
the subtotal, and the gaps by name), and the whole catalogue carried in workbook order with each item's
own unit, with a missing-rate case, a wrong-region case and the item whose unit contradicts its
description.

What is **not** proved here: a comparison against the original workbook file itself. The workbook is
the user's own file, it is not in this repository, and nothing of it is bundled. The reference used for
the catalogue-wide comparison is the sanitized catalogue extracted from that workbook, with illustrative
quantities and rates.
