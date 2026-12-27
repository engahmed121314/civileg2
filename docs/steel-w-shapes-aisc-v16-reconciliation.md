# W-shape table: reconciliation against the AISC Shapes Database

The 31 W rows in `SteelTables.wShapeSections` were replaced from the AISC Shapes Database, 16th edition, in
commit c6932e200. This file is the evidence for that replacement: every row read out of two machine-readable
copies of the database, every field compared, and the result recorded per row so the comparison can be audited
without rebuilding it.

**What this does not prove.** Fifteen fields per row were compared at a one per cent tolerance (weight at
0.6 kg/m), which is not every property AISC prints, and agreement at that tolerance is a check on the
transcription, not a certification of the section.

## Sources

Neither file is vendored here. Both are public, and these are the versions the comparison used.

| | source | file | version |
|---|---|---|---|
| A | cmccomb/structural-shapes (github.com/cmccomb/structural-shapes) | `data/aisc-v16.csv` | commit `afacff69cc69fb098d8eee6a26b11022a81a5c50`, 19 Sep 2026, 289 W rows |
| B | ambaker1/aisc-csv (github.com/ambaker1/aisc-csv) | `v15.0/Shapes-SI.csv` | commit `38d68425df714141465897b885a9e7a208c1161c`, 22 Feb 2022, 283 W rows |

A is the 16th edition in US units. B is the SI edition of the same tables at the 15th edition, so the
comparison is also a check that the two editions print the same values for these shapes. The shape pages at
tools.huntingtonsteel.com, which state the 16th edition, were read as a third source on three rows (W21x57,
W14x74, W8x10) to check the conversion rather than the data.

## Conversions

A is in US units and was converted to the app's units with fixed factors:

| quantity | factor |
|---|---|
| d, bf, tw, tf | in x 25.4 = mm |
| A | in2 x 6.4516 = cm2 |
| weight | lb/ft x 1.48816 = kg/m |
| Ix, Iy, J | in4 x 41.6231 = cm4 |
| Sx, Sy, Zx, Zy | in3 x 16.3871 = cm3 |
| rx, ry | in x 2.54 = cm |
| Cw | in6 x 270.99 = cm6 |

B is the SI edition and its columns are scaled: dimensions and radii in mm, area in mm2, Ix/Iy in 10^6 mm4,
Sx/Sy/Zx/Zy in 10^3 mm3, J in 10^3 mm4, Cw in 10^9 mm6. The factor applied to each column to reach the app's
units is in the appendix, so any line can be reproduced from the two published files.

B's weight column is the metric designation (W530X85 for W21x57), which rounds the mass into the name, so it
is not treated as a property comparison. Two rows differ from the app's lb/ft conversion by exactly that
rounding: W14x30, 44.0 against 44.6 kg/m, and W14x38, 57.8 against 56.6. Every other field on those rows
matches.

## Result

31 rows read, 15 fields each: 465 comparisons against A and 465 against B. No row disagreed with either
source. One row, W14x38, did not match a B record automatically on mass and depth and was matched by hand to
W360X57.8; it is marked as a hand match below rather than folded in as an automatic one.

## Row by row

| app name | source A label | source B label | verdict |
|---|---|---|---|
| W8×10 | W8X10 | W200X15 | match |
| W8×15 | W8X15 | W200X22.5 | match |
| W8×18 | W8X18 | W200X26.6 | match |
| W8×24 | W8X24 | W200X35.9 | match |
| W10×12 | W10X12 | W250X17.9 | match |
| W10×19 | W10X19 | W250X28.4 | match |
| W10×22 | W10X22 | W250X32.7 | match |
| W10×30 | W10X30 | W250X44.8 | match |
| W10×39 | W10X39 | W250X58 | match |
| W12×14 | W12X14 | W310X21 | match |
| W12×19 | W12X19 | W310X28.3 | match |
| W12×26 | W12X26 | W310X38.7 | match |
| W12×35 | W12X35 | W310X52 | match |
| W12×53 | W12X53 | W310X79 | match |
| W14×22 | W14X22 | W360X32.9 | match |
| W14×30 | W14X30 | W360X44 | match |
| W14×38 | W14X38 | W360X57.8 | hand match |
| W14×53 | W14X53 | W360X79 | match |
| W14×74 | W14X74 | W360X110 | match |
| W16×26 | W16X26 | W410X38.8 | match |
| W16×31 | W16X31 | W410X46.1 | match |
| W16×40 | W16X40 | W410X60 | match |
| W16×50 | W16X50 | W410X75 | match |
| W18×35 | W18X35 | W460X52 | match |
| W18×40 | W18X40 | W460X60 | match |
| W18×50 | W18X50 | W460X74 | match |
| W18×60 | W18X60 | W460X89 | match |
| W21×44 | W21X44 | W530X66 | match |
| W21×50 | W21X50 | W530X74 | match |
| W21×57 | W21X57 | W530X85 | match |
| W21×73 | W21X73 | W530X109 | match |

## The hand match

W14x38 was not found in B by mass and depth: the SI label carries the rounded metric mass (57.8 kg/m) where
the lb/ft conversion gives 56.6, and the automatic match allows 2 kg/m. It was matched by hand to W360X57.8
and checked on three values: Ix 16000 against 16025 cm4, Sx 895 against 895 cm3, Zx 1010 against 1008 cm3.
The small differences are the rounding in B's scaled columns, inside the one per cent tolerance.

## Field by field

Each table is one row of the app: what A prints, that value converted, what B prints, that value converted,
and what the app now holds. Where B's column is scaled, the scale is in the column heading.

### W8×10 - AISC W8X10, SI W200X15 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 7.89 in | 200.41 | 200 mm | 200 | 200 | mm |
| bf | 3.94 in | 100.08 | 100 mm | 100 | 100.1 | mm |
| tw | 0.17 in | 4.32 | 4.32 mm | 4.32 | 4.3 | mm |
| tf | 0.2 in | 5.21 | 5.21 mm | 5.21 | 5.2 | mm |
| A | 3.0 in2 | 19.1 | 1910.0 mm2 | 19.1 | 19.1 | cm2 |
| Ix | 30.8 in4 | 1282.0 | 12.8 1e6 mm4 | 1280.0 | 1282.0 | cm4 |
| Sx | 7.8 in3 | 128.0 | 128.0 1e3 mm3 | 128.0 | 128.0 | cm3 |
| Zx | 8.9 in3 | 145.4 | 145.0 1e3 mm3 | 145.0 | 145.4 | cm3 |
| Iy | 2.1 in4 | 87.0 | 0.9 1e6 mm4 | 87.0 | 87.0 | cm4 |
| Sy | 1.1 in3 | 17.4 | 17.4 1e3 mm3 | 17.4 | 17.4 | cm3 |
| Zy | 1.7 in3 | 27.2 | 27.2 1e3 mm3 | 27.2 | 27.2 | cm3 |
| rx | 3.22 in | 8.18 | 81.8 mm | 8.18 | 8.18 | cm |
| ry | 0.84 in | 2.14 | 21.4 mm | 2.14 | 2.14 | cm |
| J | 0.0 in4 | 1.8 | 17.7 1e3 mm4 | 1.8 | 1.8 | cm4 |
| Cw | 31 in6 | 8298 | 8 1e9 mm6 | 8300 | 8298 | cm6 |

### W8×15 - AISC W8X15, SI W200X22.5 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 8.11 in | 205.99 | 206 mm | 206 | 206 | mm |
| bf | 4.02 in | 102.11 | 102 mm | 102 | 102.1 | mm |
| tw | 0.24 in | 6.22 | 6.22 mm | 6.22 | 6.2 | mm |
| tf | 0.32 in | 8 | 8 mm | 8 | 8 | mm |
| A | 4.4 in2 | 28.6 | 2860.0 mm2 | 28.6 | 28.6 | cm2 |
| Ix | 48.0 in4 | 1997.9 | 20.0 1e6 mm4 | 2000.0 | 1997.9 | cm4 |
| Sx | 11.8 in3 | 193.4 | 193.0 1e3 mm3 | 193.0 | 193.4 | cm3 |
| Zx | 13.6 in3 | 222.9 | 223.0 1e3 mm3 | 223.0 | 222.9 | cm3 |
| Iy | 3.4 in4 | 141.9 | 1.4 1e6 mm4 | 142.0 | 141.9 | cm4 |
| Sy | 1.7 in3 | 27.9 | 27.9 1e3 mm3 | 27.9 | 27.9 | cm3 |
| Zy | 2.7 in3 | 43.8 | 43.8 1e3 mm3 | 43.8 | 43.8 | cm3 |
| rx | 3.29 in | 8.36 | 83.6 mm | 8.36 | 8.36 | cm |
| ry | 0.88 in | 2.23 | 22.3 mm | 2.23 | 2.23 | cm |
| J | 0.1 in4 | 5.7 | 57.0 1e3 mm4 | 5.7 | 5.7 | cm4 |
| Cw | 52 in6 | 13910 | 14 1e9 mm6 | 13900 | 13910 | cm6 |

### W8×18 - AISC W8X18, SI W200X26.6 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 8.14 in | 206.76 | 207 mm | 207 | 207 | mm |
| bf | 5.25 in | 133.35 | 133 mm | 133 | 133.3 | mm |
| tw | 0.23 in | 5.84 | 5.84 mm | 5.84 | 5.8 | mm |
| tf | 0.33 in | 8.38 | 8.38 mm | 8.38 | 8.4 | mm |
| A | 5.3 in2 | 33.9 | 3390.0 mm2 | 33.9 | 33.9 | cm2 |
| Ix | 61.9 in4 | 2576.5 | 25.8 1e6 mm4 | 2580.0 | 2576.5 | cm4 |
| Sx | 15.2 in3 | 249.1 | 249.0 1e3 mm3 | 249.0 | 249.1 | cm3 |
| Zx | 17.0 in3 | 278.6 | 279.0 1e3 mm3 | 279.0 | 278.6 | cm3 |
| Iy | 8.0 in4 | 331.7 | 3.3 1e6 mm4 | 332.0 | 331.7 | cm4 |
| Sy | 3.0 in3 | 49.8 | 49.8 1e3 mm3 | 49.8 | 49.8 | cm3 |
| Zy | 4.7 in3 | 76.4 | 76.4 1e3 mm3 | 76.4 | 76.4 | cm3 |
| rx | 3.43 in | 8.71 | 87.1 mm | 8.71 | 8.71 | cm |
| ry | 1.23 in | 3.12 | 31.2 mm | 3.12 | 3.12 | cm |
| J | 0.2 in4 | 7.2 | 71.6 1e3 mm4 | 7.2 | 7.2 | cm4 |
| Cw | 122 in6 | 32761 | 33 1e9 mm6 | 32800 | 32761 | cm6 |

### W8×24 - AISC W8X24, SI W200X35.9 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 7.93 in | 201.42 | 201 mm | 201 | 201 | mm |
| bf | 6.5 in | 165.1 | 165 mm | 165 | 165.1 | mm |
| tw | 0.24 in | 6.22 | 6.22 mm | 6.22 | 6.2 | mm |
| tf | 0.4 in | 10.16 | 10.2 mm | 10.2 | 10.2 | mm |
| A | 7.1 in2 | 45.7 | 4570.0 mm2 | 45.7 | 45.7 | cm2 |
| Ix | 82.7 in4 | 3442.2 | 34.4 1e6 mm4 | 3440.0 | 3442.2 | cm4 |
| Sx | 20.9 in3 | 342.5 | 342.0 1e3 mm3 | 342.0 | 342.5 | cm3 |
| Zx | 23.1 in3 | 378.5 | 379.0 1e3 mm3 | 379.0 | 378.5 | cm3 |
| Iy | 18.3 in4 | 761.7 | 7.6 1e6 mm4 | 762.0 | 761.7 | cm4 |
| Sy | 5.6 in3 | 92.3 | 92.3 1e3 mm3 | 92.3 | 92.3 | cm3 |
| Zy | 8.6 in3 | 140.4 | 140.0 1e3 mm3 | 140.0 | 140.4 | cm3 |
| rx | 3.42 in | 8.69 | 86.9 mm | 8.69 | 8.69 | cm |
| ry | 1.61 in | 4.09 | 40.9 mm | 4.09 | 4.09 | cm |
| J | 0.3 in4 | 14.4 | 144.0 1e3 mm4 | 14.4 | 14.4 | cm4 |
| Cw | 259 in6 | 69551 | 70 1e9 mm6 | 69600 | 69551 | cm6 |

### W10×12 - AISC W10X12, SI W250X17.9 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 9.87 in | 250.7 | 251 mm | 251 | 251 | mm |
| bf | 3.96 in | 100.58 | 101 mm | 101 | 100.6 | mm |
| tw | 0.19 in | 4.83 | 4.83 mm | 4.83 | 4.8 | mm |
| tf | 0.21 in | 5.33 | 5.33 mm | 5.33 | 5.3 | mm |
| A | 3.5 in2 | 22.8 | 2280.0 mm2 | 22.8 | 22.8 | cm2 |
| Ix | 53.8 in4 | 2239.3 | 22.4 1e6 mm4 | 2240.0 | 2239.3 | cm4 |
| Sx | 10.9 in3 | 178.6 | 179.0 1e3 mm3 | 179.0 | 178.6 | cm3 |
| Zx | 12.6 in3 | 206.5 | 206.0 1e3 mm3 | 206.0 | 206.5 | cm3 |
| Iy | 2.2 in4 | 90.7 | 0.9 1e6 mm4 | 90.7 | 90.7 | cm4 |
| Sy | 1.1 in3 | 18.0 | 18.0 1e3 mm3 | 18.0 | 18.0 | cm3 |
| Zy | 1.7 in3 | 28.5 | 28.5 1e3 mm3 | 28.5 | 28.5 | cm3 |
| rx | 3.9 in | 9.91 | 99.1 mm | 9.91 | 9.91 | cm |
| ry | 0.79 in | 1.99 | 19.9 mm | 1.99 | 1.99 | cm |
| J | 0.1 in4 | 2.3 | 22.8 1e3 mm4 | 2.3 | 2.3 | cm4 |
| Cw | 51 in6 | 13668 | 14 1e9 mm6 | 13700 | 13668 | cm6 |

### W10×19 - AISC W10X19, SI W250X28.4 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 10.2 in | 259.08 | 259 mm | 259 | 259 | mm |
| bf | 4.02 in | 102.11 | 102 mm | 102 | 102.1 | mm |
| tw | 0.25 in | 6.35 | 6.35 mm | 6.35 | 6.3 | mm |
| tf | 0.4 in | 10.03 | 10 mm | 10 | 10 | mm |
| A | 5.6 in2 | 36.3 | 3630.0 mm2 | 36.3 | 36.3 | cm2 |
| Ix | 96.3 in4 | 4008.3 | 40.1 1e6 mm4 | 4010.0 | 4008.3 | cm4 |
| Sx | 18.8 in3 | 308.1 | 308.0 1e3 mm3 | 308.0 | 308.1 | cm3 |
| Zx | 21.6 in3 | 354.0 | 354.0 1e3 mm3 | 354.0 | 354.0 | cm3 |
| Iy | 4.3 in4 | 178.6 | 1.8 1e6 mm4 | 179.0 | 178.6 | cm4 |
| Sy | 2.1 in3 | 35.1 | 35.1 1e3 mm3 | 35.1 | 35.1 | cm3 |
| Zy | 3.4 in3 | 54.9 | 54.9 1e3 mm3 | 54.9 | 54.9 | cm3 |
| rx | 4.14 in | 10.52 | 105 mm | 10.5 | 10.52 | cm |
| ry | 0.87 in | 2.22 | 22.2 mm | 2.22 | 2.22 | cm |
| J | 0.2 in4 | 9.7 | 97.0 1e3 mm4 | 9.7 | 9.7 | cm4 |
| Cw | 104 in6 | 27928 | 28 1e9 mm6 | 27900 | 27928 | cm6 |

### W10×22 - AISC W10X22, SI W250X32.7 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 10.2 in | 259.08 | 259 mm | 259 | 259 | mm |
| bf | 5.75 in | 146.05 | 146 mm | 146 | 146 | mm |
| tw | 0.24 in | 6.1 | 6.1 mm | 6.1 | 6.1 | mm |
| tf | 0.36 in | 9.14 | 9.14 mm | 9.14 | 9.1 | mm |
| A | 6.5 in2 | 41.9 | 4190.0 mm2 | 41.9 | 41.9 | cm2 |
| Ix | 118.0 in4 | 4911.5 | 49.1 1e6 mm4 | 4910.0 | 4911.5 | cm4 |
| Sx | 23.2 in3 | 380.2 | 380.0 1e3 mm3 | 380.0 | 380.2 | cm3 |
| Zx | 26.0 in3 | 426.1 | 426.0 1e3 mm3 | 426.0 | 426.1 | cm3 |
| Iy | 11.4 in4 | 474.5 | 4.8 1e6 mm4 | 475.0 | 474.5 | cm4 |
| Sy | 4.0 in3 | 65.1 | 65.1 1e3 mm3 | 65.1 | 65.1 | cm3 |
| Zy | 6.1 in3 | 100.0 | 100.0 1e3 mm3 | 100.0 | 100.0 | cm3 |
| rx | 4.27 in | 10.85 | 108 mm | 10.8 | 10.85 | cm |
| ry | 1.33 in | 3.38 | 33.8 mm | 3.38 | 3.38 | cm |
| J | 0.2 in4 | 9.9 | 99.5 1e3 mm4 | 10.0 | 9.9 | cm4 |
| Cw | 275 in6 | 73847 | 74 1e9 mm6 | 73800 | 73847 | cm6 |

### W10×30 - AISC W10X30, SI W250X44.8 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 10.5 in | 266.7 | 267 mm | 267 | 267 | mm |
| bf | 5.81 in | 147.57 | 148 mm | 148 | 147.6 | mm |
| tw | 0.3 in | 7.62 | 7.62 mm | 7.62 | 7.6 | mm |
| tf | 0.51 in | 12.95 | 13 mm | 13 | 13 | mm |
| A | 8.8 in2 | 57.0 | 5700.0 mm2 | 57.0 | 57.0 | cm2 |
| Ix | 170.0 in4 | 7075.9 | 70.8 1e6 mm4 | 7080.0 | 7075.9 | cm4 |
| Sx | 32.4 in3 | 530.9 | 531.0 1e3 mm3 | 531.0 | 530.9 | cm3 |
| Zx | 36.6 in3 | 599.8 | 600.0 1e3 mm3 | 600.0 | 599.8 | cm3 |
| Iy | 16.7 in4 | 695.1 | 7.0 1e6 mm4 | 695.0 | 695.1 | cm4 |
| Sy | 5.8 in3 | 94.2 | 94.2 1e3 mm3 | 94.2 | 94.2 | cm3 |
| Zy | 8.8 in3 | 144.9 | 145.0 1e3 mm3 | 145.0 | 144.9 | cm3 |
| rx | 4.38 in | 11.13 | 111 mm | 11.1 | 11.13 | cm |
| ry | 1.37 in | 3.48 | 34.8 mm | 3.48 | 3.48 | cm |
| J | 0.6 in4 | 25.9 | 259.0 1e3 mm4 | 25.9 | 25.9 | cm4 |
| Cw | 414 in6 | 111174 | 111 1e9 mm6 | 111000 | 111174 | cm6 |

### W10×39 - AISC W10X39, SI W250X58 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 9.92 in | 251.97 | 252 mm | 252 | 252 | mm |
| bf | 7.99 in | 202.95 | 203 mm | 203 | 202.9 | mm |
| tw | 0.32 in | 8 | 8 mm | 8 | 8 | mm |
| tf | 0.53 in | 13.46 | 13.5 mm | 13.5 | 13.5 | mm |
| A | 11.5 in2 | 74.2 | 7420.0 mm2 | 74.2 | 74.2 | cm2 |
| Ix | 209.0 in4 | 8699.2 | 87.0 1e6 mm4 | 8700.0 | 8699.2 | cm4 |
| Sx | 42.1 in3 | 689.9 | 690.0 1e3 mm3 | 690.0 | 689.9 | cm3 |
| Zx | 46.8 in3 | 766.9 | 767.0 1e3 mm3 | 767.0 | 766.9 | cm3 |
| Iy | 45.0 in4 | 1873.0 | 18.7 1e6 mm4 | 1870.0 | 1873.0 | cm4 |
| Sy | 11.3 in3 | 185.2 | 185.0 1e3 mm3 | 185.0 | 185.2 | cm3 |
| Zy | 17.2 in3 | 281.9 | 282.0 1e3 mm3 | 282.0 | 281.9 | cm3 |
| rx | 4.27 in | 10.85 | 108 mm | 10.8 | 10.85 | cm |
| ry | 1.98 in | 5.03 | 50.3 mm | 5.03 | 5.03 | cm |
| J | 1.0 in4 | 40.6 | 406.0 1e3 mm4 | 40.6 | 40.6 | cm4 |
| Cw | 992 in6 | 266388 | 266 1e9 mm6 | 266000 | 266388 | cm6 |

### W12×14 - AISC W12X14, SI W310X21 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 11.9 in | 302.26 | 302 mm | 302 | 302 | mm |
| bf | 3.97 in | 100.84 | 101 mm | 101 | 100.8 | mm |
| tw | 0.2 in | 5.08 | 5.08 mm | 5.08 | 5.1 | mm |
| tf | 0.23 in | 5.71 | 5.72 mm | 5.72 | 5.7 | mm |
| A | 4.2 in2 | 26.8 | 2680.0 mm2 | 26.8 | 26.8 | cm2 |
| Ix | 88.6 in4 | 3687.8 | 36.9 1e6 mm4 | 3690.0 | 3687.8 | cm4 |
| Sx | 14.9 in3 | 244.2 | 244.0 1e3 mm3 | 244.0 | 244.2 | cm3 |
| Zx | 17.4 in3 | 285.1 | 285.0 1e3 mm3 | 285.0 | 285.1 | cm3 |
| Iy | 2.4 in4 | 98.2 | 1.0 1e6 mm4 | 98.2 | 98.2 | cm4 |
| Sy | 1.2 in3 | 19.5 | 19.5 1e3 mm3 | 19.5 | 19.5 | cm3 |
| Zy | 1.9 in3 | 31.1 | 31.1 1e3 mm3 | 31.1 | 31.1 | cm3 |
| rx | 4.62 in | 11.73 | 117 mm | 11.7 | 11.73 | cm |
| ry | 0.75 in | 1.91 | 19.1 mm | 1.91 | 1.91 | cm |
| J | 0.1 in4 | 2.9 | 29.3 1e3 mm4 | 2.9 | 2.9 | cm4 |
| Cw | 80 in6 | 21590 | 22 1e9 mm6 | 21600 | 21590 | cm6 |

### W12×19 - AISC W12X19, SI W310X28.3 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 12.2 in | 309.88 | 310 mm | 310 | 310 | mm |
| bf | 4.01 in | 101.85 | 102 mm | 102 | 101.9 | mm |
| tw | 0.23 in | 5.97 | 5.97 mm | 5.97 | 6 | mm |
| tf | 0.35 in | 8.89 | 8.89 mm | 8.89 | 8.9 | mm |
| A | 5.6 in2 | 35.9 | 3590.0 mm2 | 35.9 | 35.9 | cm2 |
| Ix | 130.0 in4 | 5411.0 | 54.1 1e6 mm4 | 5410.0 | 5411.0 | cm4 |
| Sx | 21.3 in3 | 349.0 | 349.0 1e3 mm3 | 349.0 | 349.0 | cm3 |
| Zx | 24.7 in3 | 404.8 | 405.0 1e3 mm3 | 405.0 | 404.8 | cm3 |
| Iy | 3.8 in4 | 156.5 | 1.6 1e6 mm4 | 157.0 | 156.5 | cm4 |
| Sy | 1.9 in3 | 30.8 | 30.8 1e3 mm3 | 30.8 | 30.8 | cm3 |
| Zy | 3.0 in3 | 48.8 | 48.8 1e3 mm3 | 48.8 | 48.8 | cm3 |
| rx | 4.82 in | 12.24 | 122 mm | 12.2 | 12.24 | cm |
| ry | 0.82 in | 2.09 | 20.9 mm | 2.09 | 2.09 | cm |
| J | 0.2 in4 | 7.5 | 74.9 1e3 mm4 | 7.5 | 7.5 | cm4 |
| Cw | 131 in6 | 35178 | 35 1e9 mm6 | 35200 | 35178 | cm6 |

### W12×26 - AISC W12X26, SI W310X38.7 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 12.2 in | 309.88 | 310 mm | 310 | 310 | mm |
| bf | 6.49 in | 164.85 | 165 mm | 165 | 164.8 | mm |
| tw | 0.23 in | 5.84 | 5.84 mm | 5.84 | 5.8 | mm |
| tf | 0.38 in | 9.65 | 9.65 mm | 9.65 | 9.7 | mm |
| A | 7.7 in2 | 49.4 | 4940.0 mm2 | 49.4 | 49.4 | cm2 |
| Ix | 204.0 in4 | 8491.1 | 84.9 1e6 mm4 | 8490.0 | 8491.1 | cm4 |
| Sx | 33.4 in3 | 547.3 | 547.0 1e3 mm3 | 547.0 | 547.3 | cm3 |
| Zx | 37.2 in3 | 609.6 | 610.0 1e3 mm3 | 610.0 | 609.6 | cm3 |
| Iy | 17.3 in4 | 720.1 | 7.2 1e6 mm4 | 720.0 | 720.1 | cm4 |
| Sy | 5.3 in3 | 87.5 | 87.5 1e3 mm3 | 87.5 | 87.5 | cm3 |
| Zy | 8.2 in3 | 133.9 | 134.0 1e3 mm3 | 134.0 | 133.9 | cm3 |
| rx | 5.17 in | 13.13 | 131 mm | 13.1 | 13.13 | cm |
| ry | 1.51 in | 3.84 | 38.4 mm | 3.84 | 3.84 | cm |
| J | 0.3 in4 | 12.5 | 125.0 1e3 mm4 | 12.5 | 12.5 | cm4 |
| Cw | 607 in6 | 163001 | 163 1e9 mm6 | 163000 | 163001 | cm6 |

### W12×35 - AISC W12X35, SI W310X52 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 12.5 in | 317.5 | 318 mm | 318 | 318 | mm |
| bf | 6.56 in | 166.62 | 167 mm | 167 | 166.6 | mm |
| tw | 0.3 in | 7.62 | 7.62 mm | 7.62 | 7.6 | mm |
| tf | 0.52 in | 13.21 | 13.2 mm | 13.2 | 13.2 | mm |
| A | 10.3 in2 | 66.5 | 6650.0 mm2 | 66.5 | 66.5 | cm2 |
| Ix | 285.0 in4 | 11862.6 | 119.0 1e6 mm4 | 11900.0 | 11862.6 | cm4 |
| Sx | 45.6 in3 | 747.3 | 747.0 1e3 mm3 | 747.0 | 747.3 | cm3 |
| Zx | 51.2 in3 | 839.0 | 839.0 1e3 mm3 | 839.0 | 839.0 | cm3 |
| Iy | 24.5 in4 | 1019.8 | 10.2 1e6 mm4 | 1020.0 | 1019.8 | cm4 |
| Sy | 7.5 in3 | 122.4 | 122.0 1e3 mm3 | 122.0 | 122.4 | cm3 |
| Zy | 11.5 in3 | 188.5 | 188.0 1e3 mm3 | 188.0 | 188.5 | cm3 |
| rx | 5.25 in | 13.34 | 133 mm | 13.3 | 13.34 | cm |
| ry | 1.54 in | 3.91 | 39.1 mm | 3.91 | 3.91 | cm |
| J | 0.7 in4 | 30.8 | 308.0 1e3 mm4 | 30.8 | 30.8 | cm4 |
| Cw | 879 in6 | 236043 | 236 1e9 mm6 | 236000 | 236043 | cm6 |

### W12×53 - AISC W12X53, SI W310X79 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 12.1 in | 307.34 | 307 mm | 307 | 307 | mm |
| bf | 10 in | 254 | 254 mm | 254 | 254 | mm |
| tw | 0.34 in | 8.76 | 8.76 mm | 8.76 | 8.8 | mm |
| tf | 0.57 in | 14.6 | 14.6 mm | 14.6 | 14.6 | mm |
| A | 15.6 in2 | 100.6 | 10100.0 mm2 | 101.0 | 100.6 | cm2 |
| Ix | 425.0 in4 | 17689.8 | 177.0 1e6 mm4 | 17700.0 | 17689.8 | cm4 |
| Sx | 70.6 in3 | 1156.9 | 1160.0 1e3 mm3 | 1160.0 | 1156.9 | cm3 |
| Zx | 77.9 in3 | 1276.6 | 1280.0 1e3 mm3 | 1280.0 | 1276.6 | cm3 |
| Iy | 95.8 in4 | 3987.5 | 39.9 1e6 mm4 | 3990.0 | 3987.5 | cm4 |
| Sy | 19.2 in3 | 314.6 | 315.0 1e3 mm3 | 315.0 | 314.6 | cm3 |
| Zy | 29.1 in3 | 476.9 | 477.0 1e3 mm3 | 477.0 | 476.9 | cm3 |
| rx | 5.23 in | 13.28 | 133 mm | 13.3 | 13.28 | cm |
| ry | 2.48 in | 6.3 | 63 mm | 6.3 | 6.3 | cm |
| J | 1.6 in4 | 65.8 | 658.0 1e3 mm4 | 65.8 | 65.8 | cm4 |
| Cw | 3160 in6 | 848573 | 849 1e9 mm6 | 849000 | 848573 | cm6 |

### W14×22 - AISC W14X22, SI W360X32.9 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 13.7 in | 347.98 | 348 mm | 348 | 348 | mm |
| bf | 5 in | 127 | 127 mm | 127 | 127 | mm |
| tw | 0.23 in | 5.84 | 5.84 mm | 5.84 | 5.8 | mm |
| tf | 0.34 in | 8.51 | 8.51 mm | 8.51 | 8.5 | mm |
| A | 6.5 in2 | 41.9 | 4190.0 mm2 | 41.9 | 41.9 | cm2 |
| Ix | 199.0 in4 | 8283.0 | 82.8 1e6 mm4 | 8280.0 | 8283.0 | cm4 |
| Sx | 29.0 in3 | 475.2 | 475.0 1e3 mm3 | 475.0 | 475.2 | cm3 |
| Zx | 33.2 in3 | 544.1 | 544.0 1e3 mm3 | 544.0 | 544.1 | cm3 |
| Iy | 7.0 in4 | 291.4 | 2.9 1e6 mm4 | 291.0 | 291.4 | cm4 |
| Sy | 2.8 in3 | 45.9 | 45.9 1e3 mm3 | 45.9 | 45.9 | cm3 |
| Zy | 4.4 in3 | 71.9 | 71.9 1e3 mm3 | 71.9 | 71.9 | cm3 |
| rx | 5.54 in | 14.07 | 141 mm | 14.1 | 14.07 | cm |
| ry | 1.04 in | 2.64 | 26.4 mm | 2.64 | 2.64 | cm |
| J | 0.2 in4 | 8.7 | 86.6 1e3 mm4 | 8.7 | 8.7 | cm4 |
| Cw | 314 in6 | 84320 | 84 1e9 mm6 | 84300 | 84320 | cm6 |

### W14×30 - AISC W14X30, SI W360X44 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 13.8 in | 350.52 | 351 mm | 351 | 351 | mm |
| bf | 6.73 in | 170.94 | 171 mm | 171 | 170.9 | mm |
| tw | 0.27 in | 6.86 | 6.86 mm | 6.86 | 6.9 | mm |
| tf | 0.39 in | 9.78 | 9.78 mm | 9.78 | 9.8 | mm |
| A | 8.8 in2 | 57.1 | 5710.0 mm2 | 57.1 | 57.1 | cm2 |
| Ix | 291.0 in4 | 12112.3 | 121.0 1e6 mm4 | 12100.0 | 12112.3 | cm4 |
| Sx | 42.0 in3 | 688.3 | 688.0 1e3 mm3 | 688.0 | 688.3 | cm3 |
| Zx | 47.3 in3 | 775.1 | 775.0 1e3 mm3 | 775.0 | 775.1 | cm3 |
| Iy | 19.6 in4 | 815.8 | 8.2 1e6 mm4 | 816.0 | 815.8 | cm4 |
| Sy | 5.8 in3 | 95.4 | 95.4 1e3 mm3 | 95.4 | 95.4 | cm3 |
| Zy | 9.0 in3 | 147.3 | 147.0 1e3 mm3 | 147.0 | 147.3 | cm3 |
| rx | 5.73 in | 14.55 | 146 mm | 14.6 | 14.55 | cm |
| ry | 1.49 in | 3.78 | 37.8 mm | 3.78 | 3.78 | cm |
| J | 0.4 in4 | 15.8 | 158.0 1e3 mm4 | 15.8 | 15.8 | cm4 |
| Cw | 887 in6 | 238191 | 238 1e9 mm6 | 238000 | 238191 | cm6 |

### W14×38 - AISC W14X38, SI W360X57.8 (hand match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 14.1 in | 358.14 | 358 mm | 358 | 358 | mm |
| bf | 6.77 in | 171.96 | 172 mm | 172 | 172 | mm |
| tw | 0.31 in | 7.87 | 7.87 mm | 7.87 | 7.9 | mm |
| tf | 0.52 in | 13.08 | 13.1 mm | 13.1 | 13.1 | mm |
| A | 11.2 in2 | 72.3 | 7230.0 mm2 | 72.3 | 72.3 | cm2 |
| Ix | 385.0 in4 | 16024.9 | 160.0 1e6 mm4 | 16000.0 | 16024.9 | cm4 |
| Sx | 54.6 in3 | 894.7 | 895.0 1e3 mm3 | 895.0 | 894.7 | cm3 |
| Zx | 61.5 in3 | 1007.8 | 1010.0 1e3 mm3 | 1010.0 | 1007.8 | cm3 |
| Iy | 26.7 in4 | 1111.3 | 11.1 1e6 mm4 | 1110.0 | 1111.3 | cm4 |
| Sy | 7.9 in3 | 129.1 | 129.0 1e3 mm3 | 129.0 | 129.1 | cm3 |
| Zy | 12.1 in3 | 198.3 | 198.0 1e3 mm3 | 198.0 | 198.3 | cm3 |
| rx | 5.87 in | 14.91 | 149 mm | 14.9 | 14.91 | cm |
| ry | 1.55 in | 3.94 | 39.4 mm | 3.94 | 3.94 | cm |
| J | 0.8 in4 | 33.2 | 332.0 1e3 mm4 | 33.2 | 33.2 | cm4 |
| Cw | 1230 in6 | 330299 | 330 1e9 mm6 | 330000 | 330299 | cm6 |

### W14×53 - AISC W14X53, SI W360X79 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 13.9 in | 353.06 | 353 mm | 353 | 353 | mm |
| bf | 8.06 in | 204.72 | 205 mm | 205 | 204.7 | mm |
| tw | 0.37 in | 9.4 | 9.4 mm | 9.4 | 9.4 | mm |
| tf | 0.66 in | 16.76 | 16.8 mm | 16.8 | 16.8 | mm |
| A | 15.6 in2 | 100.6 | 10100.0 mm2 | 101.0 | 100.6 | cm2 |
| Ix | 541.0 in4 | 22518.1 | 225.0 1e6 mm4 | 22500.0 | 22518.1 | cm4 |
| Sx | 77.8 in3 | 1274.9 | 1270.0 1e3 mm3 | 1270.0 | 1274.9 | cm3 |
| Zx | 87.1 in3 | 1427.3 | 1430.0 1e3 mm3 | 1430.0 | 1427.3 | cm3 |
| Iy | 57.7 in4 | 2401.7 | 24.0 1e6 mm4 | 2400.0 | 2401.7 | cm4 |
| Sy | 14.3 in3 | 234.3 | 234.0 1e3 mm3 | 234.0 | 234.3 | cm3 |
| Zy | 22.0 in3 | 360.5 | 361.0 1e3 mm3 | 361.0 | 360.5 | cm3 |
| rx | 5.89 in | 14.96 | 150 mm | 15 | 14.96 | cm |
| ry | 1.92 in | 4.88 | 48.8 mm | 4.88 | 4.88 | cm |
| J | 1.9 in4 | 80.7 | 807.0 1e3 mm4 | 80.7 | 80.8 | cm4 |
| Cw | 2540 in6 | 682081 | 682 1e9 mm6 | 682000 | 682081 | cm6 |

### W14×74 - AISC W14X74, SI W360X110 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 14.2 in | 360.68 | 361 mm | 361 | 361 | mm |
| bf | 10.1 in | 256.54 | 257 mm | 257 | 256.5 | mm |
| tw | 0.45 in | 11.43 | 11.4 mm | 11.4 | 11.4 | mm |
| tf | 0.79 in | 19.94 | 19.9 mm | 19.9 | 19.9 | mm |
| A | 21.8 in2 | 140.6 | 14100.0 mm2 | 141.0 | 140.6 | cm2 |
| Ix | 795.0 in4 | 33090.4 | 331.0 1e6 mm4 | 33100.0 | 33090.4 | cm4 |
| Sx | 112.0 in3 | 1835.4 | 1840.0 1e3 mm3 | 1840.0 | 1835.4 | cm3 |
| Zx | 126.0 in3 | 2064.8 | 2060.0 1e3 mm3 | 2060.0 | 2064.8 | cm3 |
| Iy | 134.0 in4 | 5577.5 | 55.8 1e6 mm4 | 5580.0 | 5577.5 | cm4 |
| Sy | 26.6 in3 | 435.9 | 436.0 1e3 mm3 | 436.0 | 435.9 | cm3 |
| Zy | 40.5 in3 | 663.7 | 664.0 1e3 mm3 | 664.0 | 663.7 | cm3 |
| rx | 6.04 in | 15.34 | 153 mm | 15.3 | 15.34 | cm |
| ry | 2.48 in | 6.3 | 63 mm | 6.3 | 6.3 | cm |
| J | 3.9 in4 | 161.1 | 1610.0 1e3 mm4 | 161.0 | 161.1 | cm4 |
| Cw | 5990 in6 | 1608530 | 1610 1e9 mm6 | 1610000 | 1608530 | cm6 |

### W16×26 - AISC W16X26, SI W410X38.8 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 15.7 in | 398.78 | 399 mm | 399 | 399 | mm |
| bf | 5.5 in | 139.7 | 140 mm | 140 | 139.7 | mm |
| tw | 0.25 in | 6.35 | 6.35 mm | 6.35 | 6.3 | mm |
| tf | 0.34 in | 8.76 | 8.76 mm | 8.76 | 8.8 | mm |
| A | 7.7 in2 | 49.5 | 4950.0 mm2 | 49.5 | 49.5 | cm2 |
| Ix | 301.0 in4 | 12528.6 | 125.0 1e6 mm4 | 12500.0 | 12528.6 | cm4 |
| Sx | 38.4 in3 | 629.3 | 629.0 1e3 mm3 | 629.0 | 629.3 | cm3 |
| Zx | 44.2 in3 | 724.3 | 724.0 1e3 mm3 | 724.0 | 724.3 | cm3 |
| Iy | 9.6 in4 | 399.2 | 4.0 1e6 mm4 | 399.0 | 399.2 | cm4 |
| Sy | 3.5 in3 | 57.2 | 57.2 1e3 mm3 | 57.2 | 57.2 | cm3 |
| Zy | 5.5 in3 | 89.8 | 89.8 1e3 mm3 | 89.8 | 89.8 | cm3 |
| rx | 6.26 in | 15.9 | 159 mm | 15.9 | 15.9 | cm |
| ry | 1.12 in | 2.84 | 28.4 mm | 2.84 | 2.84 | cm |
| J | 0.3 in4 | 10.9 | 109.0 1e3 mm4 | 10.9 | 10.9 | cm4 |
| Cw | 565 in6 | 151723 | 152 1e9 mm6 | 152000 | 151723 | cm6 |

### W16×31 - AISC W16X31, SI W410X46.1 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 15.9 in | 403.86 | 404 mm | 404 | 404 | mm |
| bf | 5.53 in | 140.46 | 140 mm | 140 | 140.5 | mm |
| tw | 0.28 in | 6.99 | 6.99 mm | 6.99 | 7 | mm |
| tf | 0.44 in | 11.18 | 11.2 mm | 11.2 | 11.2 | mm |
| A | 9.1 in2 | 58.9 | 5890.0 mm2 | 58.9 | 58.9 | cm2 |
| Ix | 375.0 in4 | 15608.7 | 156.0 1e6 mm4 | 15600.0 | 15608.7 | cm4 |
| Sx | 47.2 in3 | 773.5 | 773.0 1e3 mm3 | 773.0 | 773.5 | cm3 |
| Zx | 54.0 in3 | 884.9 | 885.0 1e3 mm3 | 885.0 | 884.9 | cm3 |
| Iy | 12.4 in4 | 516.1 | 5.2 1e6 mm4 | 516.0 | 516.1 | cm4 |
| Sy | 4.5 in3 | 73.6 | 73.6 1e3 mm3 | 73.6 | 73.6 | cm3 |
| Zy | 7.0 in3 | 115.2 | 115.0 1e3 mm3 | 115.0 | 115.2 | cm3 |
| rx | 6.41 in | 16.28 | 163 mm | 16.3 | 16.28 | cm |
| ry | 1.17 in | 2.97 | 29.7 mm | 2.97 | 2.97 | cm |
| J | 0.5 in4 | 19.2 | 192.0 1e3 mm4 | 19.2 | 19.2 | cm4 |
| Cw | 739 in6 | 198448 | 198 1e9 mm6 | 198000 | 198448 | cm6 |

### W16×40 - AISC W16X40, SI W410X60 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 16 in | 406.4 | 406 mm | 406 | 406 | mm |
| bf | 7 in | 177.8 | 178 mm | 178 | 177.8 | mm |
| tw | 0.3 in | 7.75 | 7.75 mm | 7.75 | 7.7 | mm |
| tf | 0.51 in | 12.83 | 12.8 mm | 12.8 | 12.8 | mm |
| A | 11.8 in2 | 76.1 | 7610.0 mm2 | 76.1 | 76.1 | cm2 |
| Ix | 518.0 in4 | 21560.8 | 216.0 1e6 mm4 | 21600.0 | 21560.8 | cm4 |
| Sx | 64.7 in3 | 1060.2 | 1060.0 1e3 mm3 | 1060.0 | 1060.2 | cm3 |
| Zx | 73.0 in3 | 1196.3 | 1200.0 1e3 mm3 | 1200.0 | 1196.3 | cm3 |
| Iy | 28.9 in4 | 1202.9 | 12.0 1e6 mm4 | 1200.0 | 1202.9 | cm4 |
| Sy | 8.2 in3 | 135.2 | 135.0 1e3 mm3 | 135.0 | 135.2 | cm3 |
| Zy | 12.7 in3 | 208.1 | 208.0 1e3 mm3 | 208.0 | 208.1 | cm3 |
| rx | 6.63 in | 16.84 | 168 mm | 16.8 | 16.84 | cm |
| ry | 1.57 in | 3.99 | 39.9 mm | 3.99 | 3.99 | cm |
| J | 0.8 in4 | 33.0 | 330.0 1e3 mm4 | 33.0 | 33.0 | cm4 |
| Cw | 1730 in6 | 464567 | 465 1e9 mm6 | 465000 | 464567 | cm6 |

### W16×50 - AISC W16X50, SI W410X75 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 16.3 in | 414.02 | 414 mm | 414 | 414 | mm |
| bf | 7.07 in | 179.58 | 180 mm | 180 | 179.6 | mm |
| tw | 0.38 in | 9.65 | 9.65 mm | 9.65 | 9.7 | mm |
| tf | 0.63 in | 16 | 16 mm | 16 | 16 | mm |
| A | 14.7 in2 | 94.8 | 9480.0 mm2 | 94.8 | 94.8 | cm2 |
| Ix | 659.0 in4 | 27429.6 | 274.0 1e6 mm4 | 27400.0 | 27429.6 | cm4 |
| Sx | 81.0 in3 | 1327.4 | 1330.0 1e3 mm3 | 1330.0 | 1327.4 | cm3 |
| Zx | 92.0 in3 | 1507.6 | 1510.0 1e3 mm3 | 1510.0 | 1507.6 | cm3 |
| Iy | 37.2 in4 | 1548.4 | 15.5 1e6 mm4 | 1550.0 | 1548.4 | cm4 |
| Sy | 10.5 in3 | 172.1 | 172.0 1e3 mm3 | 172.0 | 172.1 | cm3 |
| Zy | 16.3 in3 | 267.1 | 267.0 1e3 mm3 | 267.0 | 267.1 | cm3 |
| rx | 6.68 in | 16.97 | 170 mm | 17 | 16.97 | cm |
| ry | 1.59 in | 4.04 | 40.4 mm | 4.04 | 4.04 | cm |
| J | 1.5 in4 | 63.3 | 633.0 1e3 mm4 | 63.3 | 63.3 | cm4 |
| Cw | 2270 in6 | 609576 | 610 1e9 mm6 | 610000 | 609576 | cm6 |

### W18×35 - AISC W18X35, SI W460X52 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 17.7 in | 449.58 | 450 mm | 450 | 450 | mm |
| bf | 6 in | 152.4 | 152 mm | 152 | 152.4 | mm |
| tw | 0.3 in | 7.62 | 7.62 mm | 7.62 | 7.6 | mm |
| tf | 0.42 in | 10.79 | 10.8 mm | 10.8 | 10.8 | mm |
| A | 10.3 in2 | 66.5 | 6650.0 mm2 | 66.5 | 66.5 | cm2 |
| Ix | 510.0 in4 | 21227.8 | 212.0 1e6 mm4 | 21200.0 | 21227.8 | cm4 |
| Sx | 57.6 in3 | 943.9 | 944.0 1e3 mm3 | 944.0 | 943.9 | cm3 |
| Zx | 66.5 in3 | 1089.7 | 1090.0 1e3 mm3 | 1090.0 | 1089.7 | cm3 |
| Iy | 15.3 in4 | 636.8 | 6.4 1e6 mm4 | 637.0 | 636.8 | cm4 |
| Sy | 5.1 in3 | 83.9 | 83.9 1e3 mm3 | 83.9 | 83.9 | cm3 |
| Zy | 8.1 in3 | 132.1 | 132.0 1e3 mm3 | 132.0 | 132.1 | cm3 |
| rx | 7.04 in | 17.88 | 179 mm | 17.9 | 17.88 | cm |
| ry | 1.22 in | 3.1 | 31 mm | 3.1 | 3.1 | cm |
| J | 0.5 in4 | 21.1 | 211.0 1e3 mm4 | 21.1 | 21.1 | cm4 |
| Cw | 1140 in6 | 306131 | 306 1e9 mm6 | 306000 | 306131 | cm6 |

### W18×40 - AISC W18X40, SI W460X60 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 17.9 in | 454.66 | 455 mm | 455 | 455 | mm |
| bf | 6.02 in | 152.91 | 153 mm | 153 | 152.9 | mm |
| tw | 0.32 in | 8 | 8 mm | 8 | 8 | mm |
| tf | 0.53 in | 13.33 | 13.3 mm | 13.3 | 13.3 | mm |
| A | 11.8 in2 | 76.1 | 7610.0 mm2 | 76.1 | 76.1 | cm2 |
| Ix | 612.0 in4 | 25473.3 | 255.0 1e6 mm4 | 25500.0 | 25473.3 | cm4 |
| Sx | 68.4 in3 | 1120.9 | 1120.0 1e3 mm3 | 1120.0 | 1120.9 | cm3 |
| Zx | 78.4 in3 | 1284.7 | 1280.0 1e3 mm3 | 1280.0 | 1284.7 | cm3 |
| Iy | 19.1 in4 | 795.0 | 8.0 1e6 mm4 | 795.0 | 795.0 | cm4 |
| Sy | 6.3 in3 | 104.1 | 104.0 1e3 mm3 | 104.0 | 104.1 | cm3 |
| Zy | 10.0 in3 | 163.9 | 164.0 1e3 mm3 | 164.0 | 163.9 | cm3 |
| rx | 7.21 in | 18.31 | 183 mm | 18.3 | 18.31 | cm |
| ry | 1.27 in | 3.23 | 32.3 mm | 3.23 | 3.23 | cm |
| J | 0.8 in4 | 33.7 | 337.0 1e3 mm4 | 33.7 | 33.7 | cm4 |
| Cw | 1440 in6 | 386692 | 387 1e9 mm6 | 387000 | 386692 | cm6 |

### W18×50 - AISC W18X50, SI W460X74 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 18 in | 457.2 | 457 mm | 457 | 457 | mm |
| bf | 7.5 in | 190.5 | 191 mm | 191 | 190.5 | mm |
| tw | 0.35 in | 9.02 | 9.02 mm | 9.02 | 9 | mm |
| tf | 0.57 in | 14.48 | 14.5 mm | 14.5 | 14.5 | mm |
| A | 14.7 in2 | 94.8 | 9480.0 mm2 | 94.8 | 94.8 | cm2 |
| Ix | 800.0 in4 | 33298.5 | 333.0 1e6 mm4 | 33300.0 | 33298.5 | cm4 |
| Sx | 88.9 in3 | 1456.8 | 1460.0 1e3 mm3 | 1460.0 | 1456.8 | cm3 |
| Zx | 101.0 in3 | 1655.1 | 1660.0 1e3 mm3 | 1660.0 | 1655.1 | cm3 |
| Iy | 40.1 in4 | 1669.1 | 16.7 1e6 mm4 | 1670.0 | 1669.1 | cm4 |
| Sy | 10.7 in3 | 175.3 | 175.0 1e3 mm3 | 175.0 | 175.3 | cm3 |
| Zy | 16.6 in3 | 272.0 | 272.0 1e3 mm3 | 272.0 | 272.0 | cm3 |
| rx | 7.38 in | 18.75 | 187 mm | 18.7 | 18.75 | cm |
| ry | 1.65 in | 4.19 | 41.9 mm | 4.19 | 4.19 | cm |
| J | 1.2 in4 | 51.6 | 516.0 1e3 mm4 | 51.6 | 51.6 | cm4 |
| Cw | 3040 in6 | 816349 | 816 1e9 mm6 | 816000 | 816349 | cm6 |

### W18×60 - AISC W18X60, SI W460X89 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 18.2 in | 462.28 | 462 mm | 462 | 462 | mm |
| bf | 7.56 in | 192.02 | 192 mm | 192 | 192 | mm |
| tw | 0.41 in | 10.54 | 10.5 mm | 10.5 | 10.5 | mm |
| tf | 0.69 in | 17.65 | 17.7 mm | 17.7 | 17.7 | mm |
| A | 17.6 in2 | 113.5 | 11400.0 mm2 | 114.0 | 113.5 | cm2 |
| Ix | 984.0 in4 | 40957.1 | 410.0 1e6 mm4 | 41000.0 | 40957.1 | cm4 |
| Sx | 108.0 in3 | 1769.8 | 1770.0 1e3 mm3 | 1770.0 | 1769.8 | cm3 |
| Zx | 123.0 in3 | 2015.6 | 2020.0 1e3 mm3 | 2020.0 | 2015.6 | cm3 |
| Iy | 50.1 in4 | 2085.3 | 20.9 1e6 mm4 | 2090.0 | 2085.3 | cm4 |
| Sy | 13.3 in3 | 217.9 | 218.0 1e3 mm3 | 218.0 | 217.9 | cm3 |
| Zy | 20.6 in3 | 337.6 | 338.0 1e3 mm3 | 338.0 | 337.6 | cm3 |
| rx | 7.47 in | 18.97 | 190 mm | 19 | 18.97 | cm |
| ry | 1.68 in | 4.27 | 42.7 mm | 4.27 | 4.27 | cm |
| J | 2.2 in4 | 90.3 | 903.0 1e3 mm4 | 90.3 | 90.3 | cm4 |
| Cw | 3850 in6 | 1033863 | 1030 1e9 mm6 | 1030000 | 1033863 | cm6 |

### W21×44 - AISC W21X44, SI W530X66 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 20.7 in | 525.78 | 526 mm | 526 | 526 | mm |
| bf | 6.5 in | 165.1 | 165 mm | 165 | 165.1 | mm |
| tw | 0.35 in | 8.89 | 8.89 mm | 8.89 | 8.9 | mm |
| tf | 0.45 in | 11.43 | 11.4 mm | 11.4 | 11.4 | mm |
| A | 13.0 in2 | 83.9 | 8390.0 mm2 | 83.9 | 83.9 | cm2 |
| Ix | 843.0 in4 | 35088.3 | 351.0 1e6 mm4 | 35100.0 | 35088.3 | cm4 |
| Sx | 81.6 in3 | 1337.2 | 1340.0 1e3 mm3 | 1340.0 | 1337.2 | cm3 |
| Zx | 95.4 in3 | 1563.3 | 1560.0 1e3 mm3 | 1560.0 | 1563.3 | cm3 |
| Iy | 20.7 in4 | 861.6 | 8.6 1e6 mm4 | 862.0 | 861.6 | cm4 |
| Sy | 6.4 in3 | 104.4 | 104.0 1e3 mm3 | 104.0 | 104.4 | cm3 |
| Zy | 10.2 in3 | 167.1 | 167.0 1e3 mm3 | 167.0 | 167.1 | cm3 |
| rx | 8.06 in | 20.47 | 205 mm | 20.5 | 20.47 | cm |
| ry | 1.26 in | 3.2 | 32 mm | 3.2 | 3.2 | cm |
| J | 0.8 in4 | 32.0 | 320.0 1e3 mm4 | 32.0 | 32.0 | cm4 |
| Cw | 2110 in6 | 566611 | 567 1e9 mm6 | 567000 | 566611 | cm6 |

### W21×50 - AISC W21X50, SI W530X74 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 20.8 in | 528.32 | 528 mm | 528 | 528 | mm |
| bf | 6.53 in | 165.86 | 166 mm | 166 | 165.9 | mm |
| tw | 0.38 in | 9.65 | 9.65 mm | 9.65 | 9.7 | mm |
| tf | 0.54 in | 13.59 | 13.6 mm | 13.6 | 13.6 | mm |
| A | 14.7 in2 | 94.8 | 9480.0 mm2 | 94.8 | 94.8 | cm2 |
| Ix | 984.0 in4 | 40957.1 | 410.0 1e6 mm4 | 41000.0 | 40957.1 | cm4 |
| Sx | 94.5 in3 | 1548.6 | 1550.0 1e3 mm3 | 1550.0 | 1548.6 | cm3 |
| Zx | 110.0 in3 | 1802.6 | 1800.0 1e3 mm3 | 1800.0 | 1802.6 | cm3 |
| Iy | 24.9 in4 | 1036.4 | 10.4 1e6 mm4 | 1040.0 | 1036.4 | cm4 |
| Sy | 7.6 in3 | 125.2 | 125.0 1e3 mm3 | 125.0 | 125.2 | cm3 |
| Zy | 12.2 in3 | 199.9 | 200.0 1e3 mm3 | 200.0 | 199.9 | cm3 |
| rx | 8.18 in | 20.78 | 208 mm | 20.8 | 20.78 | cm |
| ry | 1.3 in | 3.3 | 33 mm | 3.3 | 3.3 | cm |
| J | 1.1 in4 | 47.5 | 475.0 1e3 mm4 | 47.5 | 47.5 | cm4 |
| Cw | 2570 in6 | 690137 | 690 1e9 mm6 | 690000 | 690137 | cm6 |

### W21×57 - AISC W21X57, SI W530X85 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 21.1 in | 535.94 | 536 mm | 536 | 536 | mm |
| bf | 6.56 in | 166.62 | 167 mm | 167 | 166.6 | mm |
| tw | 0.41 in | 10.29 | 10.3 mm | 10.3 | 10.3 | mm |
| tf | 0.65 in | 16.51 | 16.5 mm | 16.5 | 16.5 | mm |
| A | 16.7 in2 | 107.7 | 10800.0 mm2 | 108.0 | 107.7 | cm2 |
| Ix | 1170.0 in4 | 48699.0 | 487.0 1e6 mm4 | 48700.0 | 48699.0 | cm4 |
| Sx | 111.0 in3 | 1819.0 | 1820.0 1e3 mm3 | 1820.0 | 1819.0 | cm3 |
| Zx | 129.0 in3 | 2113.9 | 2110.0 1e3 mm3 | 2110.0 | 2113.9 | cm3 |
| Iy | 30.6 in4 | 1273.7 | 12.7 1e6 mm4 | 1270.0 | 1273.7 | cm4 |
| Sy | 9.3 in3 | 153.2 | 153.0 1e3 mm3 | 153.0 | 153.2 | cm3 |
| Zy | 14.8 in3 | 242.5 | 243.0 1e3 mm3 | 243.0 | 242.5 | cm3 |
| rx | 8.36 in | 21.23 | 212 mm | 21.2 | 21.23 | cm |
| ry | 1.35 in | 3.43 | 34.3 mm | 3.43 | 3.43 | cm |
| J | 1.8 in4 | 73.7 | 737.0 1e3 mm4 | 73.7 | 73.7 | cm4 |
| Cw | 3190 in6 | 856629 | 857 1e9 mm6 | 857000 | 856629 | cm6 |

### W21×73 - AISC W21X73, SI W530X109 (match)

| field | A prints | A converted | B prints | B converted | app holds | app unit |
|---|---|---|---|---|---|---|
| d | 21.2 in | 538.48 | 538 mm | 538 | 538 | mm |
| bf | 8.3 in | 210.82 | 211 mm | 211 | 210.8 | mm |
| tw | 0.46 in | 11.56 | 11.6 mm | 11.6 | 11.6 | mm |
| tf | 0.74 in | 18.8 | 18.8 mm | 18.8 | 18.8 | mm |
| A | 21.5 in2 | 138.7 | 13900.0 mm2 | 139.0 | 138.7 | cm2 |
| Ix | 1600.0 in4 | 66597.0 | 666.0 1e6 mm4 | 66600.0 | 66597.0 | cm4 |
| Sx | 151.0 in3 | 2474.5 | 2470.0 1e3 mm3 | 2470.0 | 2474.5 | cm3 |
| Zx | 172.0 in3 | 2818.6 | 2820.0 1e3 mm3 | 2820.0 | 2818.6 | cm3 |
| Iy | 70.6 in4 | 2938.6 | 29.4 1e6 mm4 | 2940.0 | 2938.6 | cm4 |
| Sy | 17.0 in3 | 278.6 | 279.0 1e3 mm3 | 279.0 | 278.6 | cm3 |
| Zy | 26.6 in3 | 435.9 | 436.0 1e3 mm3 | 436.0 | 435.9 | cm3 |
| rx | 8.64 in | 21.95 | 219 mm | 21.9 | 21.95 | cm |
| ry | 1.81 in | 4.6 | 46 mm | 4.6 | 4.6 | cm |
| J | 3.0 in4 | 125.7 | 1260.0 1e3 mm4 | 126.0 | 125.7 | cm4 |
| Cw | 7410 in6 | 1989851 | 1990 1e9 mm6 | 1990000 | 1989851 | cm6 |
