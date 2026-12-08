# ECP 203-2025 scan: printed page to PDF page

Source of record: the ECP 203-2025 Arabic print, scanned to a 445-page PDF with no
text layer. Every page has to be read as an image; extraction and OCR are not usable
for the Arabic. Each page carries its own folio at the foot, printed as
`صفحة رقم: <chapter>-<page>`, and that folio is the only authority for which printed
page you are looking at.

Add the offset to the printed page number to get the PDF page number:

| Chapter | Offset | Printed page | PDF page |
|---|---|---|---|
| 2 (المواد وخلطات الخرسانة) | +28 | 2-p | 28 + p |
| 4 (التصميم بطريقة حالات الحدود) | +80 | 4-p | 80 + p |
| 6 (التحليل الإنشائي للعناصر الإنشائية) | +191 | 6-p | 191 + p |

Each offset is anchored twice and independently: once on a contents page, which prints
the page number of every section, and once on the folio of a page deep inside the
chapter. A contents page alone is not enough, because a section can be listed under a
different page from the one it starts on, and one folio is not enough either, because a
single reading can be a misread. Two readings that agree are the standard here.

## Chapter 2, offset +28

- Contents, PDF 8 (folio ب): §2-4-3-4-7 الحد الأدنى للغطاء الخرساني listed at printed
  2-30; §2-4-3-4-10 المتطلبات الخاصة للخرسانة المعرضة لصدأ التسليح الناتج عن الكربنة
  listed at printed 2-31.
- Folios: PDF 56 = 2-28, PDF 58 = 2-30 (the §2-4-3-4-7 body text, which names Tables
  2-21 to 2-23), PDF 60 = 2-32 (Table 2-21).

## Chapter 4, offset +80

- Contents, PDF 12 (folio و): §4-4-3-4 listed at printed 4-72; §4-4-3-7 listed at
  printed 4-73.
- Folios: PDF 81 = 4-1 (chapter opener), PDF 100 = 4-20, PDF 102 = 4-22, PDF 104 = 4-24,
  PDF 152 = 4-72 (Table 4-13), PDF 153 = 4-73.

## Chapter 6, offset +191

- Contents, PDF 16 (folio ي): §6-2-2-5-6 التسليح الأفقي listed at printed 6-62; §6-5
  الحوائط listed at printed 6-58.
- Folios: PDF 192 = 6-1 (chapter opener), PDF 248 = 6-57, PDF 249 = 6-58 (§6-5 and
  §6-5-1 in the body), PDF 253 = 6-62 (Table 6-14 and clause 6-5-2-2).

## Two traps this cost time on

1. **A table number and a page number are typographically identical.** `4-13` is a table
   number and `4-13` is also a page number, and nothing but the word in front of it says
   which. Table 4-13 is printed on page 4-72, not on page 4-13. Table 2-21 is printed on
   page 2-32, not on page 2-21. Identify the table from its caption, then read the folio
   to identify the page. Citing the page number where the table number was meant sends
   the next reader to a page that does not contain the table.
2. **Arabic-Indic clause numbers print right to left.** The chapter digit is the
   rightmost one, so the heading printed `٥-٦` is clause 6-5 and `٢-٢-٥-٦` is clause
   6-5-2-2. Read left to right and every clause number in the chapter comes out reversed;
   6-5-2-2 nearly went into a patch as 2-2-5-6 that way.

## Where the cover tables sit

- Table 2-21, durability minimum cover by environmental condition: printed 2-32 = **PDF 60**.
- Table 4-11, the four exposure classes defined: printed 4-68 = **PDF 148**.
- Table 4-12, Wkmax by exposure class (0.30 / 0.20 / 0.15 / 0.10 mm): printed 4-69 = **PDF 149**.
- Table 4-13, absolute minimum cover by exposure class: printed 4-72 = **PDF 152**.

All of them are read row by row in `CLAUSE_LOG.md` (rows T-01 to T-04).
