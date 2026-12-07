# End plate thickness and prying: the inputs ECP 205 requires

Source: ECP 205 LRFD (Load and Resistance Factor Design of Steel Structures, 1st
edition, 2008, decree 359/2007), §8.8 Prying Force, printed pages 8-19 to 8-24.
Page images: PDF pages 104 to 109 of the held volume. Every number below is read
from those pages. Nothing here is taken from another code.

The title, the code number, the decree and the edition are read from the volume's
own cover, PDF page 1, which prints: "ARAB REPUBLIC OF EGYPT / Ministry of Housing,
Utilities and Urban Development / Housing and Building National Research Center";
"EGYPTIAN CODE OF PRACTICE FOR STEEL CONSTRUCTION (LOAD AND RESISTANCE FACTOR
DESIGN) (LRFD)"; "(205)"; "Ministerial Decree No 359 - 2007"; "Permanent Committee
for the Code of Practice for Steel Construction and Bridges"; "First Edition /
2008". The decree itself is PDF page 2, in Arabic: "قرار وزاري رقم (٣٥٩) لسنة ٢٠٠٧",
dated 5/9/2007. The volume therefore carries two dates that are not the same year:
the decree is 2007, the edition is 2008. It is the first edition of 2008, issued by
ministerial decree 359 of 2007 - "2007" names the decree, not the edition.

## What the clause covers

§8.8.1 defines prying as a tension force produced by differential deformation of
the connected parts. §8.8.2 and Fig. 8.7 (printed 8-21) give the three
configurations the clause is written for:

- (a) beam-to-beam connection in the orthogonal direction
- (b) tee stub moment connection
- (c) end plate moment connection

A concentric base plate is none of these. §8.11 covers column bases.

## The method in §8.8.4 (printed 8-22 and 8-23)

- (a) Put the bolt rows as close as possible to the tension flange: two bolts per
  row (four bolts around the flange) or four per row (eight around the flange).
- (b) Keep a row of bolts near the beam compression flange at C-C so that part
  does not spring.
- (c) Take an approximate end plate thickness from Fig. 8.9.b or from Eq. 8.28
  (four bolts, flange breadth 2w) or Eq. 8.29 (eight bolts, breadth 4w):

  t_p = 0.50 * sqrt( gamma_i M_i (2b + 2s + t_b) / (d_b w F_y) )      (8.28)
  t_p = 0.353 * sqrt( gamma_i M_i (2b + 2s + t_b) / (d_b w F_y) )     (8.29)

- (d) Compute the induced prying force P from Eq. 8.26 at that t_p. §8.8.3
  (printed 8-19) also gives a refined form, Eq. 8.27.
- (e) M1 = P * a and M2 = P * a - (gamma_i T_i)_ext,b,M * b            (8.30)
- (f) The exact required thickness and the bolt check:

  t_p = sqrt( 4 * max(M1, M2) / (w F_y) )                              (8.31)
  (gamma_i T_i)_ext,b,M + P <= phi R_nt = 0.70 * 0.8 F_ub A_s          (8.32)

Symbols, as printed on 8-20 and 8-23:

| Symbol | Meaning | Unit in the code |
| --- | --- | --- |
| gamma_i M_i | factored beam moment | cm.t |
| gamma_i T_i ext,b | factored external tension force per bolt | t |
| gamma_i T_i ext,b,M | same, due to the factored applied moment | t |
| a | bolt outer overhang, w.r.t. the stem of the tee stub | cm |
| b | inner bolt dimension, w.r.t. the stem of the tee stub | cm |
| w | tee stub or end plate breadth tributary to one column of bolts | cm |
| s | fillet weld size | cm |
| t_b | beam flange thickness | cm |
| d_b | beam depth, d_b = h - t_b | cm |
| t_p | end plate thickness | cm |
| F_y | specified minimum yield stress of the plate | t/cm2 |
| F_ub | specified minimum tensile strength of the bolt | t/cm2 |
| A_s | tensile stress area of the bolt | cm2 |

## The inputs the page must ask for, with no default

Every one of these is a fact about the connection that the page does not know.
None of them may start with a value, be derived from the section alone, or be
substituted from a minimum. Each one is refused when it is missing, the way the
connection page already refuses an empty end distance and an empty bolt spacing.

1. **Bolt row layout relative to the tension flange.** Which case of §8.8.4(a)
   applies (four bolts around the flange, breadth 2w; or eight, breadth 4w), and
   the row geometry that gives a, b and w. These are the inputs Eqs. 8.26 to
   8.31 are written in; nothing in the app can supply them.
2. **Fillet weld size s.** Eq. 8.28 and 8.29 carry it. A weld size chosen for
   the drawing is not an input to this method.
3. **The factored beam moment gamma_i M_i at the connection.** The member
   design produces a moment along the span; the moment at the connection is a
   different number and the page has no input for it today.
4. **Bolt tensile stress area A_s and strength F_ub.** From the selected bolt,
   not assumed: Eq. 8.32 checks the bolt with the prying force added.

Taken from the section, not asked for: d_b and t_b. Taken from the plate grade:
F_y.

## Where the app stands today

- Prying is not computed anywhere in the ECP domain. `git grep -i prying` over
  `app/src/main/java/com/civileg/app/domain/` returns nothing.
- `endPlateThickness` is the connected plate thickness passed straight through:
  `endPlateThickness = plateThickness` in `SteelConnectionDesign.kt` (master
  line 1353), and the drawing reads it from there. It is a drawing parameter,
  not a design result.
- So a card built on §8.8.4 replaces a pass-through. It does not extend a
  method that exists.

## Open item before the equations go into code

Eq. 8.27 (the refined prying force, printed 8-19) is set as a fraction whose
numerator and denominator both carry the term `w t_p^4 / (30 a b^2 A_s)`. `w` is
defined on 8-20 as the tee stub breadth tributary to one bolt, which fits, but
the page image needs one more read at higher magnification before the expression
is transcribed into code. Eqs. 8.28 to 8.32 above are unambiguous at the
resolution read.

Units: the code works in cm and tonnes. The app works in mm and kN. Any
implementation converts once, at the boundary, and a test pins a worked case in
both unit systems rather than trusting the conversion by inspection.
