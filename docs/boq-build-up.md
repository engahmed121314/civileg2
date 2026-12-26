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

## The price table both pages read

The estimate tab imports a price file: one row per price, each with its own date. A row is accepted
only when it carries all four values, so the file has to state a currency for every country it prices;
a row whose country has no stated currency is refused with its reason rather than carried into the page
as a number in no currency.

| column | required | what it is |
| --- | --- | --- |
| `country` | yes | the country block the row belongs to |
| `no` | yes | the row's number inside its country block |
| `description` | no | what the price is for; a row with none is kept and shown by its number |
| `unit` | yes | the unit the price is per |
| `price` | yes | the value |
| `date` | yes | the day the price was valid, `yyyy-MM-dd` |
| `currencies` | yes | one three-letter code per country the file prices |

The build-up sheet takes its rates from the same file: a line names the row it takes its rate from, and
the row brings its currency, region, date and unit with it. A row priced in another region, or in
another unit than the line's, refuses on the line with its gap. It is never dropped from the sheet and
never re-stamped with the project's region.

A composite rate is a sum of rows, and its rows are normally priced on different days: labour one day,
material another, plant on the invoice date. The sum is stamped with the day its newest component was
priced, which is the date of the newest evidence in it, and it carries the range the rest of it reaches
back over. It never prints one bare day as though every component was priced on it: the range is part of
the stamp, so every surface that prints the rate prints the range too, and no surface works it out again
from rows that may have been edited since. A composite whose rows share one day prints that day and says
nothing about a range.

The old BOQ rate a user types carries all four values too: the value and the day it was priced are
typed, the region is the project's, and the currency is the project's. A stored old rate that has none
of them is not a rate and reads back as no rate at all.

## One total for both pages

Both tabs add money up in one place and print it in one bar: a subtotal per currency, a combined total
only when there is one currency to print it in, and the rows that are missing named by their gap. A row
priced but not yet measured is counted beside the total and never added as a zero.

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

## Reading the office's own files

The page reads two spreadsheets, and nothing else, out of the files the office already keeps.

### The price table

`BoqPriceSheet` reads the price file as it is sent: one sheet per country (`مصر`, `السعودية`,
`الإمارات`), a title line, a row of headings, the section headings the file prints between the blocks
of prices, and one column of prices per month (`سعر يونيو 2026`, `سعر أكتوبر 2026`, `سعر نوفمبر 2026`).

The sheet a row sits on is the row's region. The column its price sits in is the row's date, because
that column's heading names the month. The newest month the file states is the one read; an older one
can be asked for by name.

A month is not a day, so a rate carries how well its date is known. A price read from a month heading
is `MONTH`: the row holds that month's first day so the four values still travel together, and every
surface prints the month — "November 2026" — never a day. A file that states the day gives `DAY`, and
then the day prints. The import also says, once per sheet and in the heading's own words, that the
month is what the file stated. A file that prices its rows in a column stating no month, with no
date column to fall back on, is refused rather than dated.

The currency is the one the sheet's title states (`الأسعار بالجنيه المصري`), and the country's
currency only when the title states none, which the import also says.

The estimate tab stores the same table whichever way it arrived: a workbook read by `BoqPriceSheet`
is written back out as the one JSON payload both imports use (`BoqPriceJson`), so the stored record
has one shape and one parser, and a table stored from a workbook comes back with its precision. A row that prints `-` for its
price, prints no unit, or carries a price with no row number is refused with its number and the
reason; it never becomes a zero.

### The workbook

`BoqWorkbookSheet` reads the BOQ workbook sheet by sheet, in the workbook's own order, and keeps its
line order and its line ids. What it takes out of a sheet is the sheet's items: under each item the
workbook prints that item's own price analysis, whose numbering restarts at 1, so an item is a
numbered row whose number is greater than the item before it in the same sheet. The count of the rows
that turned out to be part of an analysis is reported, so the reading can be checked against the file.

The line id keeps the sheet's position and the number the workbook prints (`7-49`), because the
workbook prints the same number for two different items: 53 is both a ceiling and a handrail, and 63
and 67 repeat as well. Two lines that print 53 stay two lines, and neither is collapsed into the
other. A line points at a catalogue item only when the number it prints reaches exactly one item, or
exactly one item in the line's own unit; anything else stays unmatched and is named in the report.

A line whose unit cell the workbook leaves blank keeps a blank unit and is never priced. The reader
does not read a unit out of the description.

## What is proved, and what is not

The rules and the arithmetic are proved on the sheet in `BoqBuildUpProofTest`: a mixed-unit sheet read
from a real .xlsx, compared row by row (line order, quantity, unit, the rate with its stamp, the amount,
the subtotal, and the gaps by name), and the whole catalogue carried in workbook order with each item's
own unit, with a missing-rate case, a wrong-region case and the item whose unit contradicts its
description.

The four values are proved to travel together across both pages: one price row resolved through the
estimate tab and through the build-up sheet's bridge produces the same stamp (value, currency, region,
date). An old rate stamped in another region refuses, a price row whose country states no currency is
refused at import, two currencies give two subtotals with no combined total, and a composite built from
rows dated differently is stamped with the latest day, carries the range, and prints the range on both
pages. The range is proved to survive a save and a reload inside the stamp itself, so a stored sheet
cannot print a date it worked out again.

Both readers are proved against files built to the recorded structure of the office's own two files:
`BoqPriceSheetTest` reads a price file laid out as the price table is laid out, refuses the rows that
cannot carry all four values, and reads 1,543 rows in one file whole; `BoqWorkbookSheetTest` reads a
workbook laid out as the BOQ workbook is laid out, keeps its sheet order and its line ids, and keeps
the two items that print 53 apart. `BoqXlsxImportProofTest` puts the two together: a workbook and a
price file go in, and the page's own rows, amounts, subtotals and named gaps come out.

What is **not** proved here: a comparison against the original files themselves. The workbook and the
price table are the user's own files, they are not in this repository, and nothing of them is bundled.
The reference used for the catalogue-wide comparison is the sanitized catalogue extracted from that
workbook, with illustrative quantities and rates.
