# Clause log (R4)

Every formula or limit used by a new golden vector is recorded here **before**
the test is written. The official ASCE 7-16 text is paywalled and was not
opened; the sources below are public reproductions or engineering publications
that quote the clause/tables. The nature of each source is stated explicitly.

All rows accessed: **2026-11-19**.

| ID | Clause / value | Source (accessed 2026-11-19) | Status |
|---|---|---|---|
| C-01 | ASCE 7-16 §12.8.2.1 Eq. 12.8-7: `Ta = Ct · hn^x`; Table 12.8-2 imperial coefficients: steel MRF 0.028/0.80, concrete MRF 0.016/0.90, all other 0.020/0.75; `hn` in ft | [Bentley RAM Structural System Help — Approximate Fundamental Period (§12.8.2.1)](https://docs.bentley.com/LiveContent/web/RAM%20Structural%20System%20Help-v4/en/GUID-7C0568C6-D473-4EF0-B1A3-25C2CC31A10B.html) | Verified (secondary: software manual quoting the code) |
| C-02 | Metric form used by this repo: `Ct_m = Ct_ft × 3.28084^x` → 0.0724/0.80, 0.0466/0.90, 0.0488/0.75; `hn` in m. Values already used by `CourseTestVectorsTest` | Unit conversion derived from C-01; arithmetic: 0.020·3.28084^0.75 = 0.04875 ≈ 0.0488; 0.016·3.28084^0.90 = 0.0466; 0.028·3.28084^0.80 = 0.0724 | Derived (unit conversion, not a clause) |
| C-03 | ASCE 7-16 Table 12.8-1 `Cu`: `S_D1 ≥ 0.4 → 1.4`, `0.3 → 1.4`, `0.2 → 1.5`, `0.15 → 1.6`, `≤ 0.1 → 1.7` | [ideCAD — Determination of the Building's Fundamental Period per ASCE 7-16](https://help.idecad.com/ideCAD/12-8-2-determination-of-the-building-s-fundamental) | Verified (secondary: software manual reproducing the table) |
| C-04 | ASCE 7-16 §12.9.1.1: at least 90% combined modal mass participation in each orthogonal horizontal direction | [ideCAD — Modal Response Spectrum Analysis per ASCE 7-16 §12.9.1](https://help.idecad.com/ideCAD/12-9-1-modal-response-spectrum-analysis) | Verified (secondary) |
| C-05 | ASCE 7-16 §12.8.6: `δx = Cd · δxe / Ie`; drift = relative displacement / story height | [STRUCTURE Magazine — ASCE 7-16 Provisions for Lateral Drift Determination](https://www.structuremag.org/article/asce-7-16-provisions-for-lateral-drift-determination/) and ideCAD §12.9.1 page ("displacement values multiplied by Cd/Ie") | Verified (secondary) |
| C-06 | ASCE 7-16 §12.8.7: P-Δ effects required when stability coefficient θ > 0.10; θ uses `Px`, story drift, `Ie`, `Vx`, `hsx`, `Cd` | Same STRUCTURE Magazine article (§ "Drift and P-Delta Effects") | **Partial**: threshold 0.10 verified; the exact θ expression was not reproduced in the fetched text — the repo's expression is treated as existing behavior, not as an independently verified clause |
| U-01 | Table 12.12-1 drift limit 0.015 (default in `StoryDriftInput`) | Not opened in an authoritative source | **UNVERIFIED-CLAUSE** — the value is caller-supplied in the golden vector; the engine does not select it |
| U-02 | Table 12.3-1 torsional irregularity ratios 1.2 / 1.4 | Not opened | **UNVERIFIED-CLAUSE** — characterization tests only |
| U-03 | Diaphragm flexibility thresholds 0.5 / 2.0; eccentricity limit 15% | Not opened | **UNVERIFIED-CLAUSE** — characterization tests only |
| U-04 | Base-shear scaling threshold 0.85·V (§12.9.1.4) | Not opened | **UNVERIFIED-CLAUSE** — characterization tests only |

## Use in this batch (Phase 1.3)

- Golden vector: C-01 + C-02 (`Ta`, `Cu·Ta`, `Tused`), C-03 (`Cu`), C-04
  (mass participation), C-05 (story drift ratio), C-06 threshold (P-Δ status).
- Characterization only (no claim of code correctness): U-01…U-04 and the
  exact C-06 θ expression.

No engineering formula was added or changed. No ECP clause was used.

## Phase 1.3, batch 2 — `SBCJoistSlab` (accessed 2026-11-19)

The only publicly accessible full SBC 304 text found is the **2007 edition**
(GDA-hosted PDF, 274 pages), not SBC 304-2024 claimed in the engine comments.
Clause numbers and several limits differ, so every 2024-specific value is
labelled UNVERIFIED-2024 and is tested as characterization only.

| ID | Clause / value | Source (accessed 2026-11-19) | Status |
|---|---|---|---|
| S-01 | SBC 304-2007 §8.11.2: rib width ≥ 100 mm; rib depth ≤ 3.5 × rib width | [SBC 304-2007 official PDF hosted by GDA](https://www.gda.com.sa/pdf/SBC304.pdf), text extracted via [r.jina.ai](https://r.jina.ai/https://www.gda.com.sa/pdf/SBC304.pdf) | Verified for 2007 edition (PDF extraction renders "3½" as "213"; 3.5 is corroborated by S-03) |
| S-02 | SBC 304-2007 §8.11.3: clear spacing between ribs ≤ 800 mm | Same PDF | Verified for 2007. The engine's 700 mm limit attributed to "§8.4.1 (2024)" is **UNVERIFIED-2024**; characterized only |
| S-03 | One-way joist limits per ACI 318M-14 §9.8.1.2-§9.8.1.5: rib width ≥ 100 mm, depth ≤ 3.5 × min rib width, clear spacing ≤ 750 mm (exact metric value; replaces the "~750 mm" approximation), `Vc` may be taken as 1.1 × the §22.5 value. The earlier citation "§8.8" is the TWO-WAY (waffle) joist section of the same code — its dimensional limits (§8.8.1.2-§8.8.1.4, printed) are numerically identical, but the one-way joist engine's authority is §9.8. Edition confirmed ACI 318M-14 by cover render (2026-11-22). SBC 304-CR-18 §9.8.1.2-§9.8.1.5 carries the same limits and is the SBC-side authority. | ACI 318M-14 PDF (bilingual): §9.8.1.2-§9.8.1.3 printed, §9.8.1.4-§9.8.1.5 printed (part 2); SBC 304-CR-18 PDF, printed (rendered 2026-11-22); historical secondary cross-check: [ideCAD — Nonprestressed two-way joist systems per ACI 318-19 §8.8](https://help.idecad.com/ideCAD/nonprestressed-two-way-joist-systems-waffle-slabs) | **Verified (primary; attribution corrected 2026-11-22)** |
| S-04 | SBC 304-2007 §11.3.1.1: `Vc = 0.17·√fc'·bw·d` (N, MPa) | Same PDF | Verified for 2007. The engine's `0.25·√(fcu/1.5)·0.75` partial-factor form and the 10% joist enhancement are **UNVERIFIED-2024**; characterized only |
| S-05 | γc=1.5, γs=1.15, φflex=0.9, φshear=0.75, β₁ 0.85→0.65, min As = max(0.15%·bw·d, 1.3%·As), ρmax = min(4%, 0.375·β₁·fc/fsd) | Engine constants only (`SBCJoistSlab.kt`) | **UNVERIFIED-2024** — characterization only; no compliance claim |

Use in this batch: golden vector and geometry boundaries use S-01/S-03 where
they agree with the engine; S-02's 700 mm, S-04's shear coefficients and S-05
are locked as current behaviour, explicitly not as verified code clauses.
No production formula was added or changed.

## Stability track, batch — `ACIPileFoundation` (accessed 2026-11-21)

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| P-01 | Deep foundation in clay: end bearing `Qb = Nc·cu·Ab` with Skempton `Nc = 9` | [LibreTexts Example 6.1 — pile capacity in clay](https://eng.libretexts.org/Bookshelves/Civil_Engineering/Fundamentals_of_Foundation_Engineering_(Tsiampousi)/06:_Pile_Foundations/6.31:_Example_-_Pile_capacity_in_clay) | Verified (secondary: textbook example) |
| P-02 | Alpha shaft method; API RP 2A-WSD §6.4.2 form `α = 0.5·ψ^-0.5` (ψ≤1), `α = 0.5·ψ^-0.25` (ψ>1), with `α ≤ 1.0`; the engine's high band `α = 0.5·sqrt(100/cu)` matches the ψ≤1 form with p'0 = 100 kPa | [OpenBrIM docs — API RP 2A-WSD clay shaft friction](https://docs.openbrim.org/) (API alpha method page) | Verified for the high band; the engine's middle band `α = 1−(cu−25)/100` and the flat 0.5 band (50–100 kPa) are engine-specific — characterized only |
| P-03 | Beta method (sand) `Qs = K·tan(φ)·σ'v·As`; Berezantzev `Nq = e^(π·tanφ)·tan²(45°+φ/2)` | Standard textbook form (Das, Principles of Foundation Engineering); not re-opened this batch | UNVERIFIED-SOURCE — characterization only |
| P-04 | ACI 318-19 Table 22.6.5.2: two-way shear `vc` = least of (a) 0.33·λ√f'c, (b) 0.17·(1+2/β)·λ√f'c, (c) 0.083·(2+αs·d/bo)·λ√f'c; αs = 40 interior / 30 edge / 20 corner | [ideCAD — two-way (punching) shear per ACI 318-19](https://help.idecad.com/ideCAD/two-way-shear-punching) | Verified (secondary: software manual quoting ACI table structure and αs values) |
| P-05 | One-way shear `Vc = 0.17·λ·√f'c·b·d` (ACI 318-19 §22.5.5.1), φshear = 0.75, φflex = 0.9 (§21.2.1) | ideCAD shear pages + engine constants | Verified (secondary) |
| U-P1 | Alpha curve discontinuity at cu = 50 kPa: middle band yields 0.75 just below 50, next band pins 0.5 | Engine inspection | **KNOWN DEFECT — FLAGGED, not fixed** (needs an engineering decision on curve smoothing) |
| U-P2 | Group efficiency is a Converse-Labarre variant: uses atan(s/d) and only the (m−1) term; standard form uses θ = atan(d/s) with both terms (3×3 @ s=3d: standard ≈0.73, engine ≈0.65) | Engine inspection vs standard formula (Das) | **FLAGGED, not fixed** — conservative direction; pinned by characterization test |

Engineering fixes applied in this batch (documented, with golden vectors):

1. **Pile-cap flexure moment unit error** — `Mu` held kN·mm but was converted to
   N·mm with ×1e6 instead of ×1e3, inflating Rn 1000×, pinning ρ at the 0.025 cap
   and producing As ≈ 7× the correct value (22,720 vs 3,181 mm² on the golden
   vector). Fixed to ×1e3.
2. **Pile-cap bar selection could under-provide** — the selection loop accepted a
   diameter whose bar count fit spacing limits without checking the provided area;
   after spacing coercion it could provide less steel than required. Now a
   diameter is accepted only when provided ≥ required.

No other production formula was added or changed. Group-efficiency and the
alpha-curve shape remain as-is pending engineering decisions (U-P1, U-P2).

## Decision batch — pile alpha curve + group efficiency (accessed 2026-11-21)

Decision on U-P1/U-P2 (from the ACIPileFoundation batch):
apply the correct and most accurate engineering option for both.

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| P-06 | API RP 2A-WSD §6.4.2 alpha method as a continuous curve: `α = 0.5·ψ^-0.5` (ψ ≤ 1), `α = 0.5·ψ^-0.25` (ψ > 1), `α ≤ 1.0`, ψ = cu/p'0; applied with the engine's implicit p'0 = 100 kPa. Replaces the banded curve that jumped 0.75 → 0.5 at cu = 50 kPa (U-P1, RESOLVED). Continuous at cu = 25 (α = 1.0) and cu = 100 (α = 0.5). | OpenBrIM API RP 2A-WSD alpha method page (opened earlier today, this session) | Verified (secondary) |
| P-07 | Standard Converse-Labarre group efficiency: `η = 1 − θ·[(m−1)·nc + (nc−1)·m] / (90·m·nc)`, θ = atan(d/s) in degrees. Replaces the engine variant (atan(s/d), single term; U-P2, RESOLVED). 3×3 @ s=3d: η = 0.7269 (was 0.6466). | [FireCAD — Pile Group Efficiency (Converse–Labarre)](https://calc.firecad.com/civil/foundations/pile-group-efficiency); [Converse-Labarre calculator reference](https://calculatgeek.com/pile-group-efficiency-calculator-converse-labarre/) | Verified (secondary; textbook-standard form) |

Behavior changes (intended):
- Clay shaft capacity for 25 < cu ≤ 100 kPa increases (e.g. cu = 50: α 0.5 →
  0.707); for cu > 100 kPa it also increases slightly (ψ^-0.25 form).
- Group efficiency increases to the standard values (3×3 @ 3d: 0.727; 2×2 @
  3d: 0.795). The engine's 0.5..1.0 clamp is retained.
- Golden vectors updated on this branch: `verified alpha is the continuous
  API RP 2A curve`, `verified clay alpha high-strength band matches API
  psi^-0p25 form`, `verified group efficiency is standard Converse-Labarre`.

## Stability track, batch — `AISCSteelDesignEngine` (accessed 2026-11-21)

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| A-01 | AISC 360-16 D2-1 gross yielding `φt·Fy·Ag`, φt = 0.90 | [ideCAD — Steel Column/Member Design per AISC 360-16](https://help.idecad.com/ideCAD/steel-column-design-aisc-360-16) | Verified (secondary) |
| A-02 | AISC 360-16 D2-2 net rupture `φt·Fu·Ae`, φt = 0.75 | Same page family | Verified (secondary) |
| A-03 | AISC 360-16 E3-2/E3-3/E3-4: `Fe = π²E/(KL/r)²`; inelastic `Fcr = 0.658^(Fy/Fe)·Fy` for KL/r ≤ 4.71√(E/Fy), elastic `Fcr = 0.877·Fe` otherwise; φc = 0.90 | [ideCAD — Flexural Buckling per AISC 360-16](https://help.idecad.com/ideCAD/flexural-buckling) | Verified (secondary) |
| A-04 | AISC 360-16 J4.3 block shear `Rn = min(0.6·Fy·Agv + Ubs·Fu·Ant, 0.6·Fu·Anv + Ubs·Fu·Ant)`, φ = 0.75 | Standard AISC form; engine geometry (gauge/edge/pitch estimates) is an engine simplification | Formula verified; engine geometry CHARACTERIZED |
| A-05 | Section properties: box `Ix = (b·h³−(b−2t)(h−2t)³)/12`, I-shape open-form Ix/Iy | Standard strength-of-materials formulas | Verified |
| U-A1 | Welded tension: engine returns a block-shear "placeholder" `0.75·0.6·Fy·Ag` that GOVERNS the design (cuts welded tension capacity ~50%). AISC J4.3 has no block-shear limit state for full welded connections | Engine inspection | **FLAGGED, not fixed** — conservative direction; deferred engineering decision |
| U-A2 | Torsional buckling (E4) branch selection uses the FLEXURAL slenderness for the E3-3/E3-4 choice and `min(KxLx, KyLy)` as the torsional length instead of Kz·Lz | Engine inspection | **FLAGGED, not fixed** — pinned by characterization test |
| U-A3 | Plastic modulus `Zx = 1.12·Sx` (shape-factor approximation) for I-sections | Engine constant | Approximation, characterized; within typical rolled-shape range |

Golden vectors: A-01/A-02 (tension bolted, net rupture governs), A-03
(RHS inelastic + I-section elastic), A-04 block-shear arithmetic. Torsional
path and welded placeholder pinned as characterization (U-A1/U-A2).
No production formula was added or changed in this batch.

## Decision batch — AISC steel corrections (accessed 2026-11-21)

Applied the engineering-correct fix for all three AISC findings
from the member-design batch (standing rule: fix correctly, document,
separate PR, nothing merges without his OK).

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| A-06 | AISC 360-16 J4.3 block shear applies to BOLTED (holed) connections; welded and pressed connections have no block-shear limit state. The placeholder `0.75·0.6·Fy·Ag` that governed welded tension is removed; those paths now return +infinity (excluded from the governing min). Welded tension capacity rises ~2x to the D2-1/D2-2 value. U-A1 RESOLVED. | [ideCAD — Steel Member Design per AISC 360-16](https://help.idecad.com/ideCAD/steel-column-design-aisc-360-16) (J4.3 scope, secondary) | Verified (secondary) |
| A-07 | AISC 360-16 E4: Fcr for torsional/flexural-torsional buckling comes from the E3 equations applied to the TORSIONAL elastic stress Fe, with the inelastic/elastic branch at Fy/Fe = 2.25. The branch no longer keys on the flexural slenderness. U-A2 RESOLVED. Remaining simplification: L = min(KxLx, KyLy) pending a Kz·Lz input (U-A2a, conservative). | [ideCAD — Flexural Buckling per AISC 360-16](https://help.idecad.com/ideCAD/flexural-buckling) | Verified (secondary) |
| A-08 | Exact plastic section modulus replaces the 1.12·Sx approximation: I-shape `Zx = bf·tf·(h−tf) + tw·(h−2tf)²/4`; CHS/Pipe `(D³−(D−2t)³)/6`; RHS `(w·h²−(w−2t)(h−2t)²)/4`. Singly symmetric shapes (C/L/T/PG) keep shape factors pending plastic-NA work. U-A3 RESOLVED for I/CHS/RHS/Pipe. | Standard strength-of-materials exact forms (Zx of I 300x150x10x7 = 572,200 mm³, shape factor 1.131 vs the old flat 1.12) | Verified (textbook) |

Behavior changes (intended): welded/pressed tension capacity
increases to the correct D2 values; torsional branch selection corrected;
flexural capacities via Zx shift slightly (I-shapes up to ~1%, more accurate).
Golden vectors updated on this branch (welded tension governs D2-1;
torsional-governed compression re-pinned).

## Stability track, batch — `SBCSteelDesignEngine` (accessed 2026-11-21)

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| S-01 | Resistance factors: φt = φc = φb = φv = 0.90; φ = 0.75 for bolt shear/tension, weld, net rupture, plate bearing, block shear; φc(concrete bearing) = 0.65 | Official SBC 306 PDF, alriyadh.gov.sa archive (LRFD design basis, Sections 1.5); equation-factor cross-check via [ideCAD AISC 360 pages](https://help.idecad.com/ideCAD/steel-column-design-aisc-360-16) (secondary) | Verified (official excerpt + secondary) |
| S-02 | Column curve: Fe = π²E/(KL/r)²; Fcr = 0.658^(Fy/Fe)·Fy for KL/r ≤ 4.71√(E/Fy), else Fcr = 0.877·Fe | [ideCAD — Flexural Buckling per AISC 360-16](https://help.idecad.com/ideCAD/flexural-buckling); same curve family in AISC 360-05, the licensed SBC 306 basis | Verified (secondary) |
| S-03 | Compact-section flexure Mn = Fy·Zx (Chapter F2). Engine NONCOMPACT path returns min(Mp, My) — conservative vs the AISC F3 flange-local-buckling interpolation. Engine SLENDER path (My·(1−0.3·…) blend) is not an AISC/SBC equation | AISC 360 F2/F3 forms via ideCAD (secondary) | Compact verified (secondary); NONCOMPACT/SLENDER CHARACTERIZED — U-S1 flagged, conservative direction |
| S-04 | Shear Vn = 0.6·Fy·Aw with Aw = (d−2tf)·tw and no Cv factor. Cv = 1.0 is exact for webs with h/tw ≤ 2.24√(E/Fy) (all standard rolled I-shapes); slender webs are overestimated | AISC 360 G2 via ideCAD (secondary) | Verified for standard sections; CHARACTERIZED otherwise — U-S1 note |
| S-05 | LTB: Lp = 1.76·ry·√(E/Fy), checked against ry (weak axis) | AISC 360 F2 via ideCAD (secondary) | Verified (secondary); LTB vectors deferred to a later batch |
| S-06 | Fillet weld (J2.4): throat = 0.707·w, Fw = 0.60·FEXX, φ = 0.75; base-metal shear check 0.6·Fu with φ = 0.90 | AISC 360 J2 via ideCAD (secondary) | Verified (secondary) |
| S-07 | Bolt shear 0.45·Fu·Ab φ = 0.75 (threads-included value of AISC Table J3.2 — engine has no thread-condition input, conservative for A325-N); bearing 2.4·Fu·d·t φ = 0.75 (J3.10); block shear J4.3 with Ubs = 1.0; engine block-shear geometry lc = 3·db is approximate | AISC 360 J3/J4 via ideCAD (secondary) | Formulas verified (secondary); 0.45Fu and lc = 3db CHARACTERIZED |
| S-08 | Combined loading H1-1a / H1-1b with the 0.2 axial threshold | AISC 360 H1 via ideCAD (secondary) | Verified (secondary) |
| S-09 | Base plate concrete bearing φc·0.85·f'c·A1·√(A2/A1), √ ratio capped at 2 (AISC Design Guide 1 / J8). Engine extras: a 0.5 factor inside requiredArea (plate sizing only, conservative) and cantilever X = max(m, n) without the λn' term | AISC DG1 J8 form (secondary) | Bearing formula verified (secondary); sizing/cantilever CHARACTERIZED — U-S2 flagged, conservative |
| S-10 | Bracing tension D2: φFyAg vs φFuAn with An = 0.85·Ag hole deduction approximation | AISC 360 D2 via ideCAD (secondary) | Formula verified (secondary); 0.85·Ag CHARACTERIZED — U-S3 flagged |
| S-11 | SBC-specific engine constants: coastal corrosion capacity reduction ÷1.1, minimum plate thickness 6 mm in corrosive environments, load factors 1.2D/1.6L, seismic width-thickness limits | No public SBC 306 clause text located for these specific values | **UNVERIFIED** (engine constants; plausible vs common practice, not opened in the source) |
| S-12 | Live-load deflection limit L/360 | Common serviceability practice (AISC 360 Chapter L is non-mandatory guidance) | CHARACTERIZED |
| U-S4 | Bracing CHS radius of gyration r = D/4; exact thin-tube r ≈ D/(2√2) ≈ 0.354·D, so the engine overestimates slenderness ~41% for CHS compression bracing | Engine inspection vs standard formula | **FLAGGED, not fixed** — conservative direction |
| U-S5 | Engine header and codeNotes cite "AISC 360-16" as the SBC 306 basis; the official SBC 306 text licenses AISC 360-05/341-05 and AISC LRFD 1999. The column-curve and φ values used are identical in both, so results are unaffected; the reference label is wrong | Official SBC 306 PDF vs engine comments | **FLAGGED, documentation-only** |

Golden vectors: S-01/S-02 (column inelastic + elastic branches), S-03 compact
(beam flexure), S-04 (beam shear), S-06 (fillet weld), S-08 (H1-1a passing
case), deflection S-12. Characterization pins: coastal factor, bolted
connection governing stack, base-plate sizing, bracing tension.
No production formula was added or changed in this batch.

### S-13 - SBC vector corrections (test-only, engine unchanged) - 2026-11-21

Three SBC golden vectors asserted values the engine never produced (latent since
the batch was authored; masked by the axialRatio compile error fixed in #50):

- Bracing tests used a fillet weld 8x300 E70XX whose engine capacity is 368 kN,
  below the applied loads (600/800 kN), so isSafe could never be true. Welds
  resized to 5x1100 E70XX (capacity 843.5 kN per the engine's AISC J2-4 weld
  path vs 2120.6 kN base-metal path, J4.2) so the member curve governs, as the
  tests intend. Source: engine designWeldedConnection, SBCSteelDesignEngine.kt.
- Base plate anchors at Pu=1000 kN: engine bucket is Pu<1000 -> Ø24 else
  Pu<2000 -> Ø27, so Ø27 x 324 mm (12*27 > 250) is the characterized output.
  Source: designBasePlate anchor bucket, SBCSteelDesignEngine.kt.

No production formula was added or changed in this batch.

### E-01 - ECP beam deflection uses actual fy (salvage) - 2026-11-21

| ID | Claim | Source | Status |
|----|-------|--------|--------|
| E-01 | ECP 203 §6-3-1 deflection modification factor MF = 0.55 + 477 / (fy × ρ%), capped [1.0, 2.5], uses the member's actual design fy. Previously hardcoded fyEff = 360 regardless of the designed steel grade. Interface `BeamDesign.checkDeflection` gained `fy: Double = 360.0` (default preserves prior behavior for unconverted callers); ECP implementation uses the passed fy coerced to [240, 600]; ACI/SBC implementations accept the parameter for parity (their §24.2/§9.5 tables do not use it). | Engine code comments citing ECP 203-2025 §6-3-1; formula shape from salvage branch publish/advanced-quality-fixes | **UNVERIFIED** against the official ECP 203 text (source document not opened); formula unchanged from master's own comment, only the fy source was fixed |

### E-02 - ECP pile cap: strut-and-tie note, the 3D app rule and the thickness floor - 2026-12-04

| ID | Claim | Source | Status |
|----|-------|--------|--------|
| E-02 | ECP 203-2025 6-7-2-4 **permits** a pile cap to be designed by a strut-and-tie (space-truss) model (6-7-2-4-1, 6-7-2-4-3), and 6-7-2-4-2 spreads the main tie steel over 1.5 pile diameters about each pile axis where pile centres are more than 3 pile diameters apart. It does not require strut-and-tie at 3D or less. The pile page does not implement strut-and-tie, so at 3D or less it applies an app rule of its own (no code cite): the cap shear and flexure results are not used for the verdict. The ECP clause text is printed on the ECP page only; the ACI and SBC pages print the code-neutral app-rule note. | ECP 203-2025 6-7-2-4 (printed p.6-73, owner read the scan); engine strings PILE_CAP_STRUT_TIE_NOTE and PILE_CAP_APP_RULE_NOTE | Verified (primary, owner's scan read); the 3D threshold is the app's rule, not the code's |
| E-03 | Cap and footing thickness floor: 300 mm for footings, 400 mm for caps, and not less than the smaller column dimension in both cases (6-7-1 item 5). The pile page starts its thickness iteration at max(spacing/3, 400, min(colW, colL)), so the floor holds by construction. | ECP 203-2025 6-7-1 item 5 (printed p.6-69, owner read the scan); `ECPPileFoundation.designPileCap` | Verified (primary, owner's scan read) |

Golden guard: ECPBeamDeflectionFyTest pins MF behavior at fy = 240/360/400
(span 6 m, depth 500 mm, ρ = 1.0%): ratio 0.240 / 0.320 / 0.344 respectively.
---

## Decision batch - ECPSlab two-way bending coefficients (accessed 2026-11-21)

Replacement of the legacy simplified two-way slab moment table (BS 8110 / IS 456
family values mislabeled as ECP) with the verified ECP 203-2020 method. Source:
the official Arabic ECP 203-2020 PDF
on 2026-11-21. Every row below was read directly from that PDF and is VERIFIED
(primary source, first-party code text).

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| TW-01 | ECP 203-2020 §6-1-2-6-3 (simplified method, two-way solid slabs, uniform loads): `M_a = alpha·w·a²/d`, `M_b = beta·w·b²/d`; d = 8 span simply supported both ends, d = 10 continuous one end, d = 12 continuous both ends [Eq. 6-7a/b/c] | ECP 203-2020 PDF, printed page 6-9 (PDF) | Verified (primary) |
| TW-02 | Table 6-1 (slabs cast monolithically with beams, LL ≤ 5 kN/m²): alpha = 0.35, 0.40, 0.45, 0.50, 0.55, 0.60, 0.65, 0.70, 0.75, 0.80, 0.85 and beta = 0.35, 0.29, 0.25, 0.21, 0.18, 0.16, 0.14, 0.12, 0.11, 0.09, 0.08 for r = 1.0..2.0; closed form Eq. 6-8: `alpha = 0.5r − 0.15`, `beta = 0.35/r²` | Same PDF, printed page 6-9 | Verified (primary) |
| TW-03 | Method scope (§6-1-2-6-3 + §6-2-1-6-1): rectangular panels supported on four sides, cast monolithically with beams, rectangularity ratio r ≤ 2 (r > 2 → design one-way); LL > 5 kN/m² uses Table 6-3 (not yet implemented) | Same PDF, printed pages 6-8/6-9 | Verified (primary) |
| TW-04 | Wall-supported variant: Table 6-1(2a) alpha 0.396..0.849, beta 0.396..0.053 (not yet implemented; engine assumes monolithic-with-beams) | Same PDF, printed page 6-10 (PDF) | Verified (primary), implementation deferred |
| TW-05 | Negative support moment between adjacent panels: `M_c = (M1·L1 + M2·L2)/(L1 + L2)` [Eq. 6-9]; single-panel scope: negative coefficient equals the continuous-span positive coefficient, zero for simply supported spans | Same PDF, printed page 6-10 | Verified (primary); single-panel mapping is an engine convention, stated in code comments |

Removed provenance: the previous table ("جداول مبسطة من الكود المصري (قريبة من قيم
ماركوس)") and the advanced-quality-fixes branch's 8-case table labeled "ECP 203
جدول 6-1" are BS 8110 Table 3.13 / IS 456 Table 26 family values (interior-panel
0.031/0.024 at r = 1.0 fingerprint), not ECP 203. Decision 2026-11-21:
forget the Indian code and remove everything related to it; ECP 203-2020 and
SBC PDFs are the references of record, ACI PDF to follow.

## ACI 318M-14 primary verification batch — ACIPileFoundation structural clauses (accessed 2026-11-21)

Source of record: the ACI 318M-14 Arabic/English edition (4 PDF parts,
801 pages, accessed 2026-11-21). Printed page numbers below are the
code's own page footers; the PDF part/page locators point into the PDF parts.
This batch upgrades P-04/P-05 from secondary-source to primary-source status.

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| A-01 | Table 21.2.1 strength reduction factors: shear φ = 0.75 (row b); moment/axial φ = 0.65–0.90 per §21.2.2 (tension-controlled 0.90). Engine uses φshear = 0.75, φflex = 0.90. **Upgrades P-05 to primary.** | ACI 318M-14 Table 21.2.1, printed (part 3, PDF) | **Verified (primary)** |
| A-02 | §22.5.5.1 one-way shear for nonprestressed members without axial force: Vc = 0.17·λ·√f'c·bw·d (Eq. 22.5.5.1). Engine: 0.17·√f'c·b·d. **Upgrades P-05 to primary.** | ACI 318M-14 §22.5.5.1, printed (part 3, PDF) | **Verified (primary)** |
| A-03 | Table 22.6.5.2 two-way shear: vc = least of (a) 0.33·λ√f'c, (b) 0.17·(1+2/β)·λ√f'c, (c) 0.083·(2+αs·d/bo)·λ√f'c; §22.6.5.3 αs = 40 interior / 30 edge / 20 corner. Engine matches, with αs = 40 (interior). **Upgrades P-04 to primary.** | ACI 318M-14 Table 22.6.5.2, printed (part 3, PDF); §22.6.5.3, printed (part 3, PDF) | **Verified (primary)** |
| A-04 | §22.6.4.1 two-way shear critical section: perimeter bo at d/2 from edges of column / concentrated loads / reaction areas. Engine: punching perimeter at d/2 from column face. | ACI 318M-14 §22.6.4.1, printed (part 3, PDF p. ~175) | **Verified (primary)** |
| A-05 | Table 13.2.7.1 critical section for Mu in shallow foundations and pile caps: column or pedestal → face of column or pedestal; §13.2.7.2 shear critical sections measured from the Mu critical section location. Engine: moment at column face, one-way shear at d from column face. | ACI 318M-14 Table 13.2.7.1 + §13.2.7.2, printed (part 2, PDF) | **Verified (primary)** |
| A-06 | §9.6.1.2 minimum flexural reinforcement: As,min = greater of (a) 0.25·√f'c/fy·bw·d and (b) 1.4/fy·bw·d. Engine's ρmin = 0.0035 = 1.4/400 (fy = 400 MPa); with f'c = 24 MPa, case (a) = 0.0031 < 0.0035, so (b) governs. The engine applies the beam minimum to pile caps — conservative and consistent with the slab-tab note in §9.6.1.1 (engine design choice, not an error). | ACI 318M-14 §9.6.1.2, printed (part 2, PDF) | **Verified (primary)** |

Convention note (not a clause): the engine takes fcu (cube strength) and
converts f'c = 0.8·fcu internally — an app-wide input convention, since ACI
318M-14 works on the specified cylinder strength f'c directly. No code clause
involved; flagged here so future audits don't misread the 0.8 factor as an ACI
provision.

Not in this batch: P-01, P-02, P-03, P-06, P-07 are geotechnical capacity
formulas (Skempton, API RP 2A, Berezantzev, Converse-Labarre). They are not
ACI 318 provisions and remain verified against their own secondary sources.

No production formula was added or changed in this batch.

### ACI combined footing audit — `ACIFooting.designCombinedFooting` (same batch)

Shared checks verified against the ACI 318M-14 PDF (entries A-01..A-06 apply here too):
punching uses b0 = 2(c1+c2)+4d (perimeter at d/2, §22.6.4.1), vc = min of the
three Table 22.6.5.2 cases with αs = 40, one-way Vc = 0.17·√f'c·b·d
(§22.5.5.1), φshear = 0.75 / φflex = 0.90 (Table 21.2.1).

| ID | Finding | Evidence | Status |
|---|---|---|---|
| CF-01 | Longitudinal bending uses the simply-supported simplification M = qu·B·L²/8. ACI 318M-14 §13.2.6.2 permits any procedure satisfying equilibrium and geometric compatibility; this form overstates mid-span sagging (≈ wL²/8 vs wL²/8 − P·S/2 for symmetric loads) but never designs top (hogging) reinforcement at the columns, and computes no transverse reinforcement under each column (beam-strip action). | Engine code; ACI 318M-14 §13.2.6.2, printed (part 2, PDF) | **FLAGGED, not fixed** — needs an engineering decision (invert-beam shear/moment diagram + transverse strips is the recommended correct method) |
| CF-02 | One-way shear check omits the xResultant offset in the shear span (overestimates Vu — conservative direction) and never checks the inner face of column 2. | Engine code (Step 9) | **FLAGGED, not fixed** — bundle with CF-01 |
| CF-03 | The eccentricity/trapezoid block is dead code: the footing centroid is placed at the load resultant by construction, so e ≡ 0 and maxSoilPressure always equals soilPressure. Reported max/min pressures are misleading. | Engine code (Steps 2–4) | **FLAGGED, not fixed** — cosmetic/reporting |

Existing test coverage: ACIFootingTest covers designCombinedFooting with a
smoke test only (valid inputs produce a result; zero distance throws). No
golden vectors pin combined-footing numbers; a fix for CF-01..CF-03 should
land with golden vectors per R4.

No production formula was added or changed in this batch.

### F-08 — ACI column axial-moment interaction (strain compatibility), batch 2026-11-21

**Finding:** `ACIColumn.calculateReinforcement` amplified the axial-formula steel
area by an invented `max(1, 1 + 2e/h)` factor for e > 0.05h. The expression
appears in no code; it ignored section depth, bar position and the actual
interaction-diagram branch, and under-reinforced high-moment cases (e.g.
Pu=1500 kN / Mx=150 kNm on 400×400/fc'=24: heuristic 12Ø14 vs 18Ø14 required by
strain compatibility). **Fixed:** the heuristic is removed; bar count is now
chosen by a uniaxial strain-compatibility interaction check per axis
(φPn(c) = Pu solved by bisection, φMn(c) ≥ Mu), plus the Table 22.4.2.1 axial
cap. Biaxial bending is checked per axis independently (no Bresler combination)
— documented limitation. Sources opened and verified 2026-11-21 against the
bilingual ACI 318M-14 PDF (rendered pages):

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| A-19a | §22.2.1.1 equilibrium + §22.2.1.2 plane sections remain plane | ACI 318M-14 PDF, printed (part 3, PDF) | Verified (PDF, printed page) |
| A-19b | §22.2.2.1 εcu = 0.003; §22.2.2.2 tensile concrete strength neglected | ACI 318M-14 PDF, printed (part 3, PDF) | Verified (PDF, printed page) |
| A-19c | §22.2.2.4.1 stress block 0.85fc' over a = β1·c; Table 22.2.2.4.3 β1 = 0.85 (fc'≤28), 0.85−0.05(fc'−28)/7, 0.65 (fc'≥55) | ACI 318M-14 PDF, printed (part 3, PDF); β1 table first logged A-08 | Verified (PDF, printed page) |
| A-19d | §20.2.2.1 fs = Es·εs below yield else fy; §20.2.2.2 Es = 200 000 MPa | ACI 318M-14 PDF, printed (part 3, PDF) | Verified (PDF, printed page) |
| A-19e | §21.2.2.1 εty = fy/Es (= 0.002 for Gr420); Table 21.2.2 tied-column φ: 0.65 compression-controlled, 0.90 at εt ≥ 0.005, transition φ = 0.65 + 0.25(εt − εty)/(0.005 − εty) | ACI 318M-14 PDF, printed (part 3, PDF) | Verified (PDF, printed page) |
| A-19f | Table 22.4.2.1 design axial cap φPn,max = 0.80·φ·Po (tied), used as the steel-iteration gate | ACI 318M-14 PDF, printed (part 3, PDF); first logged A-14 | Verified (PDF, printed page) |

Golden vectors (hand-computed, `ACIColumnInteractionTest`): 8Ø20/400×400/fc'=24
at Pu=1500 kN → c=283.31, φ=0.65, φMn=144.52 kNm; same at Pu=2000 kN →
φMn=103.49 kNm (descending branch); 10Ø20 at Pu=1500 kN → φMn=162.22 kNm;
8Ø20 at Pu=400 kN → εt=0.005679, φ=0.90, φMn=190.04 kNm (tension-controlled);
null past φPo. End-to-end: Pu=1500/Mx=150 kNm → 18Ø14; Pu=3000 kN axial → 10Ø29.

**F-08 addendum (same day) — biaxial scope and constructibility.** Review found
the first cut checked each axis independently, which is unconservative for
simultaneous Mx/My (8Ø20, Pu=1500 kN: per-axis allows 144.5 kNm each, true 45°
contour radius = 130.60 kNm). Fixed: `checkBiaxial` scans the neutral-axis
orientation, solves φPn(c)=Pu per direction, and tests the demand vector
against the φM contour (§22.2.1.1 equilibrium at each section; §22.2.4.1
compression zone "bounded by edges of the cross section and a line parallel to
the neutral axis" at a=β1c; §22.2.4.2 c perpendicular to the NA — printed
, part 3 PDF, rendered 2026-11-21). Consistency: contour radius
along an axis = the uniaxial solve (144.516 kNm). Bar clear spacing for
columns max(40 mm, 1.5db, (4/3)dagg) per §25.2.3 (printed, part 4 PDF
, text-extracted 2026-11-21; the dagg term is inapplicable without an
aggregate-size input). The design loop escalates bar diameter when spacing
binds before declaring the section inadequate. Vectors: Mx=My=80 kNm passes
8Ø20 (113.14 < 130.595); Mx=My=100 fails 8Ø20 and 10Ø20 (140.024), passes
12Ø20 (149.646); end-to-end Pu=1500/Mx=My=100 → 18Ø16 (Ø14 spacing-blocked).

**F-08 addendum 2 (same day) — independent benchmark, convergence, dagg exposure.**
(a) The contour evaluation is verified against an INDEPENDENT closed-form
derivation (analytic polygon geometry by hand, not the clipping code): 4
corner Ø20, 400×400, fc'=24, θ=45°, c=500 mm → φPn = 2 039 460.215 N,
φMnx = φMny = 45 278 623.759 N·mm; the engine reproduces every digit.
(b) The pass/fail test no longer interpolates a scanned contour polygon (which
would have needed a convexity assumption). It matches the moment-vector
direction to the demand direction (360-direction scan + bisection brackets)
and compares magnitudes at the matched orientation; multiple matches take the
LOWEST capacity and ties fail closed — conservative boundary handling.
Convergence: c-bisection 60 iterations over [1e-3, 1e12] mm (|Δc| < 1e-6 mm),
direction error < 1e-15 rad. Verified equivalence: direction-match capacity
at 45° = 130.5950 kNm (scan+polygon agreed), at 90° = 144.5159 kNm = the
uniaxial solve 144.5159.
(c) Aggregate size: no dagg input exists anywhere in the design path (UI →
CalculatorEngine → engine signature carry none; the pricing module's aggregate
entries are material names only). The §25.2.3 (4/3)dagg term is therefore NOT
checked; every result now carries an explicit code note saying the spacing was
checked against max(40 mm, 1.5db) only and the (4/3)dagg term is UNVERIFIED.
Constructibility is not claimed as fully code-checked.

---

**E-BS-1 (2026-11-21) — ECPBeam shear engine rebuilt against ECP 203-2020 printed pages.**
Source of record: ECP 203-2020 PDF (489-page scan), verified by direct
page renders this date (PDF = printed 4-16..4-22, الباب الرابع).
All page numbers below are the printed page of the PDF of record.

1. **Concrete-only shear threshold** — Eq. [4-29], printed 4-19 (corrected 2026-12-03; this entry first said 4-18):
   q_cu(uncracked) = 0.16 × √(fcu/γc). Applied as the capacity below which only
   minimum web reinforcement is required.
2. **Concrete share in stirrup design** — Eq. [4-30] + Eq. [4-33], printed 4-20:
   q_cu(cracked) = 0.12 × √(fcu/γc); q_su = q_u − q_cu(cracked).
   PREVIOUS CODE USED 0.24 × √(fcu/γc) FOR BOTH ROLES, MIS-CITED AS "§4-3-1-2".
   0.24 exists in the code ONLY as Eq. [4-39] (printed 4-22), a cap on the
   bent-up-bars share q_sub — never a concrete shear resistance. The error
   overstated concrete capacity 1.5–2× and understated required stirrups.
3. **Web reinforcement amount** — Eq. [4-34], printed 4-21:
   μ_st = A_st/(b·s) = q_su/(fy/γs) (algebra unchanged; inputs corrected by 2).
4. **Minimum web reinforcement ratio** — Eq. [4-40] + §4-2-2-1-6(أ), printed 4-22:
   μ_min = 0.4/fy, with floors 0.15% (mild, yield 240) / 0.10% (HSS).
   Previous code hardcoded 0.15% for all grades (understated for mild 240 by ~11%).
5. **Stirrup legs for wide beams** — §4-2-2-1-6(ب), printed 4-22: web width
   ≥ 400 mm → at least 4 legs, leg spacing ≤ 250 mm. Previous code always
   assumed 2 legs ("كانة مغلقة = فرعين"), halving shear steel for wide beams.
6. **Web steel yield cap** — §4-2-2-1-6(هـ), printed 4-22: fy taken ≤ 420 MPa
   in stirrup strength. Previous code used full fy (up to 600).
7. **Maximum stirrup spacing** — §4-2-2-1-6(و), printed 4-22: s ≤ 200 mm along
   the member axis (the ≤ d limit in the same item applies to bent bars, which
   this engine does not provide). Previous code already correct (200 mm).
8. **Maximum shear stress** — Eq. [4-27], printed 4-17: q_umax = 0.70√(fcu/γc)
   with an absolute cap of 4.4 MPa. Previous code missed the 4.4 MPa cap.

Golden vectors: ECPBeamShearTest (6 cases: stirrup design, min-only branch,
4-leg wide beam, fy=600 cap, mild-240 min-ratio floor, q_umax 4.4 cap).

## ACI footing min-steel fix — F-01 (accessed 2026-11-21)

Found while building the combined-footing golden vectors: the shared ACI
footing flexure helper's minimum-steel formula matched no ACI provision.

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| F-01 | ACI 318M-14 Table 7.6.1.1: As,min for nonprestressed one-way slabs and footings on the GROSS area Ag = b·h: deformed bars fy < 420 MPa → 0.0020·Ag; fy ≥ 420 → greater of 0.0018·420/fy·Ag and 0.0014·Ag. The helper's previous `rhoMin = max(0.0018, 1.33·√f'c/fy)` matches no ACI provision (likely a garbled reading of the 4/3 relaxation in §9.6.1.3) and produced a 1.63% "minimum" at f'c = 24, fy = 400 — about 8× the code value, inflating steel in every ACI footing result. Fixed to the table values on b·h; internal design flows now pass the real footing depth (the interface path keeps h = d). | ACI 318M-14, Table 7.6.1.1, printed (part 1, PDF) | **Verified (primary), RESOLVED** |
| F-02 | `SBCFooting` carries the same `max(0.0018, 1.33·√f'c/fy)` formula (line ~274). Not fixed here: SBC 304's own min-steel clause must be verified against the SBC PDF first, and the SBC batch awaits a decision (U-S1..U-S5). | Engine inspection | **FLAGGED, not fixed** |

## ACI combined footing rebuild (accessed 2026-11-21)

Decision 2026-11-21: rebuild
`ACIFooting.designCombinedFooting` with the inverted-beam method, transverse
beam strips, full one-way shear checks, and removal of the dead eccentricity
block. The shared min-steel fix it depends on is F-01 (previous commit).

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| CF-01 | RESOLVED: longitudinal bending now uses the inverted-beam model (upward factored pressure, column point loads), with critical sections at column faces per Table 13.2.7.1 and the zero-shear point between columns. Both sagging (bottom) and hogging (top) reinforcement are designed; transverse beam strips under each column (strip width = column length + d, cantilever (B−c)/2) are designed per the classic combined-footing method. Also removes the old total-moment-passed-as-per-meter conversion error. | ACI 318M-14 §13.2.6.2 + Table 13.2.7.1, printed (verified primary, A-05); transverse strip method: Das, Principles of Foundation Engineering (secondary, textbook-standard) | **RESOLVED** with golden vectors |
| CF-02 | RESOLVED: one-way shear now checked at d from each column face on all four sections (two outer cantilevers + both inner faces), Vu vs φVc = 0.75·0.17·√f'c·B·d (§22.5.5.1, verified A-02). | ACI 318M-14 §13.2.7.2, printed | **RESOLVED** with golden vectors |
| CF-03 | RESOLVED: dead eccentricity/trapezoid block removed; pressure is uniform by construction (centroid at resultant) and reported max = average. | Engine code | **RESOLVED** |
| CF-05 | New finding during the rebuild: the old L = 2·(xR + s1) places column 2 OFF the footing whenever P1 > P2 (xR < S/2). Fixed: L = 2·max(xR + s1, S − xR + s2). | Engine inspection + golden vector B | **RESOLVED** |

Golden guard: ACIFootingTest `designCombinedFooting_goldenVector_symmetric`
(P1 = P2 = 1400 kN, S = 3 m: L = 3700, B = 2750, q = 196.56 kPa, M+ = 805.0
kN·m, bottom/top at the 1400 mm²/m Table 7.6.1.1 minimum, transverse strips
strength-governed at 1604.9 mm²/m, Vu = 518.4 ≤ 1056.4 kN) and
`designCombinedFooting_goldenVector_unequalLoads` (P1 = 2000, P2 = 900 kN:
L = 5665.5 covers column 2 — CF-05 — M− = −549.7 kN·m hogging at column 1).

## ACI isolated footing batch (accessed 2026-11-21)

| ID | Clause / value | Source (accessed 2026-11-21) | Status |
|---|---|---|---|
| A-07 | §13.3.3 two-way isolated footings: square → uniform both directions; rectangular → long-direction uniform, short-direction portion γs = 2/(β+1) of As in the central band of width = short side, remainder outside (β = L/B). | ACI 318M-14 §13.3.3.2–13.3.3.3, printed (part 2, PDF pp. ~119–120) | **Verified (primary)** |
| F-03 | `designIsolatedFooting` evaluates one-way shear at d/2 from the column face (comment cites §22.5) instead of d (§13.2.7.2 → §7.4.3.1/§22.5). The checked demand is LARGER than the code's, so the deviation is conservative. Characterized; relaxation to d needs a decision. | Engine inspection vs verified §13.2.7.2 (A-05) | **FLAGGED (conservative), not fixed** |
| F-04 | `designIsolatedFooting` adds "distribution steel = 20% of main" citing "ACI 318-13.3.4". No such rule exists: §13.3.4 covers combined/mat foundations, and the real distribution rule is the §13.3.3.3(b) band rule (A-07). Affects reporting only (codeNotes); main reinforcement and safety checks are unaffected. | Engine inspection vs verified §13.3.3/§13.3.4 | **FLAGGED, not fixed — replace with the band rule (deferred)** |
| F-05 | `designRaftFoundation` is a crude placeholder: max column load estimated as 15% of total, design moment = q·(√A/3)²/10 (no clause basis), punching checked for a guessed 600×600 column. §13.3.4.3 requires pressure distribution consistent with factored loads; a real raft needs a grid/strip method. | Engine inspection; ACI 318M-14 §13.3.4.1–13.3.4.3, printed | **FLAGGED, not fixed — raft needs a proper method decision** |

Golden guard: ACIFootingTest `designIsolatedFooting_goldenVector_squareNoMoment`
(P = 1500 kN, 400×400 column, qa = 200, h = 600: B = L = 2450 mm, q = 178.50
kPa, Mu = 321.62 kN·m, As = 1200 mm²/m at the Table 7.6.1.1 minimum,
Vu = 469.9 ≤ 719.4 kN, punching φVn = 2086.3 kN).

## Slab detailing citations (ECP 203-2025 scan, read 2026-12-03)

Source of record for every row: the ECP 203-2025 Arabic scan (445 pages, image-only), printed page = PDF page - 40,
read from the page image. Equation numbers on the development-length pages are contested in this edition: the rows log
what the page shows and do not reconcile it.

| ID | Clause / value | Printed page | Status |
|---|---|---|---|
| SL-01 | Table 4-10, solid slab row, clear span / total depth: simply supported 25, continuous one end 28, continuous both ends 31, cantilever 10; notes: spans <= 6 m (cantilever <= 2 m), no deflection-sensitive elements, no heavy or irregular loads | 4-60 | Verified (primary) |
| SL-02 | Eq. [4-81]: for fy other than 420 (fy <= 500) the Table 4-10 values are divided by (0.40 + fy/700); above fy 500 the table does not apply (note b) | 4-60 | Verified (primary) |
| SL-03 | 6-2-1-2-1: one-way solid slab t,min = L/30, L/35, L/40 (simple, one end, both ends), floor 80 mm static loads; L = effective span | 6-4 | Verified (primary) |
| SL-04 | 1-2-6-1-1-1: effective span = max(clear + t, 1.05 clear), not above the distance between support axes | 6-3 | Verified (primary) |
| SL-05 | 4-2-5-4-4-1: clause a splices within 150 mm or 20% of lap (4-57); clause b staggered lb; clause c lap = 1.3 lb when > 50% spliced or As,prov < 2 As,req (4-58); 4-2-5-4-1 item (ح): bars over 32 mm are not lap spliced, joined by welding or mechanical splices (4-59) | 4-57, 4-58, 4-59 | Verified (primary) for a-c; the over-32 mm item read on printed p.4-59 by two independent readers |
| SL-06 | Eq. [4-66] Ld = alpha beta eta (fy/gamma_s) phi / (4 fbu); Eq. [4-67] fbu = 0.30 sqrt(fcu/gamma_c); eta 1.30 top bars; min max(40 phi, 300) | 4-50, 4-51 | Verified (primary); numbering contested in this edition, logged as printed |
| SL-07 | Table 4-9 lb in multiples of phi: 50 phi at fcu 30 deformed fy 400 tension; 55 phi at fcu 25 | 4-53 | Verified (primary) |
| SL-08 | Figure 7-4-b-1 / 7-4-b-2 flat slab straight-bar lengths from the column face | 7-4 | Used from the drawing as printed; figure page not re-read in this pass |
| SL-09 | Crank point L_clear/7 (edge), L_clear/5 (interior), 45 deg, half the bars alternating | n/a | Detailing convention confirmed by the owner, NOT a clause value |

## Slanted (inclined) column batch — ECP 203/2025 scan

All rows read on **2026-12-05** from the ECP 203/2025 PDF held in the workspace (printed page numbers as they appear on
the page). Every row below was read off the page image, not remembered and not quoted from another code.

| ID | Clause / value | Printed page | Status |
|---|---|---|---|
| CO-01 | 6-4-5-1: «H0 هو ارتفاع العمود الخالص» — Ho is the CLEAR height of the column (between the members restraining it), not the node-to-node length; alpha from Eq 6-35, alpha_min the smaller of alpha1 at the lower end and alpha2 at the upper end; alpha is taken between 1 (fully fixed) and 10 (hinged) | 6-44 | Verified (primary) |
| CO-02 | Eq 6-33a/b (braced): He = H0 [0.7 + 0.05 (a1 + a2)] or H0 [0.85 + 0.05 a_min], each <= H0; the smaller governs | 6-44 | Verified (primary) |
| CO-03 | Eq 6-34a/b (unbraced): He = H0 [1.0 + 0.15 (a1 + a2)] or H0 [2.0 + 0.3 a_min], each >= H0; the smaller governs | 6-44 | Verified (primary); the page writes "the smaller of" while each expression carries the >= H0 inequality, so the classifier takes the smaller and then floors at H0 — that is the equations' reading and is labelled a reading |
| CO-04 | Table 6-7 short-column limits: lambda_t / lambda_b 15 braced, 10 unbraced; lambda_D 12 braced, 8 unbraced; lambda_i 50 / 35 | 6-43 | Verified (primary) |
| CO-05 | Table 6-8 slender ceiling: 30 / 23 rectangular, 25 / 18 circular (braced / unbraced); lambda_i 100 / 70 | 6-43 | Verified (primary) |
| CO-06 | Tables 6-9-a / 6-9-b: the cases where a column may EXCEED the Table 6-8 ceiling when e/t <= 0.05 (rectangular 35 / 25 / 30, circular 28 / 20 / 23) | 6-44 | Read, NOT implemented |
| CO-07 | 6-8-1-3 (و): critical zone length L0 = the LARGEST of Ho/6, the larger section side, 500 mm | 6-80 | Verified (primary) |
| CO-08 | 6-8-2-2-6 (أ): tie spacing so in the critical region = the smallest of 8 x the smallest longitudinal bar at a 420 grade (6 x at a 500 grade), 24 x the tie diameter, half the smaller section side, 150 mm; the first tie at so/2 from the beam-column face; elsewhere not more than 2 so and not more than 200 mm | 6-84 | Verified (primary) on the page image. This row earlier carried printed page 6-86 and said "6db in the ductile case": both were wrong. p.6-86 was re-read on 2026-12-05 and carries 6-8-2-3-1-1, the beams of capacity frames; the grade, not ductility, is what the clause branches on |
| CO-09 | 6-8-2-3-2 (هـ): in a ductile column, lap splices are confined to the MIDDLE HALF of the column height | 6-87 | Verified (primary). The owner's video says middle third; the code says middle half, and the page follows the code |
| CO-10 | 6-8-2-3-2 (ط): probable moment Mpr at gamma = 1.0 for the design shear of a ductile column | 6-88 | Verified (primary) |
| CO-11 | No clause found banning lap splices in an inclined column or in its hinge region | n/a | **NOT FOUND**. The rule is the owner's requirement (his video, 2026-12-05). It is printed on the page as his requirement with no clause number, because no number was read |
| CO-12 | For an inclined member 6-4-5 does not define Ho at all; the page uses Ho = the clear length along the axis, L - (beam depth)/cos(theta), and prints that as an assumption with the number it costs | 6-44 (for the vertical definition) | Assumption, labelled on the page |
| CO-13 | Chapter 6 (التحليل الإنشائي) has no column shear clause: 6-4 (الأعمدة) covers axial, minimum eccentricity, short columns, slenderness 6-4-5 and biaxial bending 6-4-6, and never shear. Shear at the ultimate limit state is 4-2-4: nominal shear q_u = Q_u/(b·d) Eq [4-24]; concrete q_cu(uncracked) = 0.16√(f_cu/γ_c) Eq [4-29] and q_cu(cracked) = 0.12√(f_cu/γ_c) Eq [4-30]; under axial compression both are multiplied by δ_c = 1 + 0.07 (P_u/A_c) <= 1.5 Eq [4-31], under tension by δ_t = 1 - 0.3 (P_u/A_c) Eq [4-32]; shear reinforcement q_su = q_u - q_cu(cracked) Eq [4-33]. q_umax = 0.70√(f_cu/γ_c) Eq [4-27], Table 4-3; Table 4-4 when M_u may be neglected | 4-17 to 4-21 | Verified (primary), read on the scan. 4-2-4 is written for beams; Eq [4-31] is the clause's own axial-force factor, which is what makes it the clause that would govern a column - applying a beam clause to a column section is a reading, and the page says so |
| CO-14 | The column shear design takes the section in its WEAKER axis (the direction giving the higher q_u): b is the perpendicular side, d the side along the shear less cover, tie and half a bar. The page records the lean as with/against the frame's horizontal direction, not which of width/depth it acts along, so the weaker axis is taken and no orientation is assumed. A circular section is not shear designed at all: 4-2-4 forms q from a rectangular b and d and no circular equivalent is derived here, so the row stays reported and marked not designed | 4-17 (Eq 4-24) | Assumption, labelled on the page. The combination of the shear components on one section is a reading, not a quoted rule: 4-2-4-1-1 names the largest shear force at the section and does not address two components |
| CO-15 | Detailing of a column's ends, read for the slanted-column case. 6-8-1-3 (و) p.6-80: L0 = the largest of Ho/6, the larger section side, 500 mm, from the beam-column face. 6-8-2-2-6 (أ) p.6-84: so as in CO-08. 6-8-2-2-6 (ب) p.6-84: at least three longitudinal bars on every face. 6-8-2-2-6 (ج) p.6-84: the design shear of a column is computed assuming the maximum bending moments develop in opposite directions at the two ends (Figure 6-39), using the axial load that gives the largest resistance to those moments. 6-8-2-3-1-1 (د) p.6-86, beams of capacity frames: a lap splice is not permitted inside the beam-column joint region, nor in the critical regions | 6-80, 6-84, 6-86 | Verified (primary) on the page images. Read and NOT implemented: (ب) the three-bars-per-face check, and (ج) the design shear from the end moments, which belongs with the shear design row (CO-10) and not with the spacing. (د) is a BEAM clause of the capacity-frame branch and is not the source of the no-lap rule for an inclined column: that rule stays CO-11, the owner's requirement, with no clause number |
| CO-16 | The base moment is not derived and the base is not assumed fixed: the section is designed on the Mx and My the owner enters with the axial load, and the footing at the base is designed on those same two numbers. Nothing infers a moment from the column or from the footing | n/a | The owner's answer, 2026-12-07, via Instinct. Not a clause and not a reading of one |


## SBC 304-CR-18 chapter 18 — column provisions, read on the held print

Print held in the workspace: SBC304_CR_2018_full-6441f282.pdf, 284 PDF pages, printed page = PDF page - 19. Chapter
21 of this print is STRENGTH REDUCTION FACTORS at printed page 168, so no 21.x number names a seismic column rule:
the seismic column rules are chapter 18. Every row below was read on the page (clause text and the printed folio on
the same page), not carried over from ACI 318 because the digits looked alike.

| ID | Clause / value | Printed page | Status |
|---|---|---|---|
| SC-01 | 18.7.2.1(a): the shortest cross-sectional dimension, measured through the centroid, is at least 300 mm; (b) the ratio of the shortest to the perpendicular dimension is at least 0.4 | 137 | Verified (primary) |
| SC-02 | 18.7.4.1: Ast at least 0.01Ag and not more than 0.06Ag | 137 | Verified (primary) |
| SC-03 | 18.7.4.3: lap splices permitted only within the centre half of the member length, designed as tension laps, enclosed per 18.7.5.2 and 18.7.5.3. The clause confines laps to the centre half; it does not ban them in the hinge zone | 137 | Verified (primary) |
| SC-04 | 18.7.5.1: lo is the greatest of the column depth at the joint face, one-sixth of the clear span, and 450 mm | 137 | Verified (primary) |
| SC-05 | 18.7.5.2(f): where Pu > 0.3Ag fc' (or fc' > 70 MPa) in a column with rectilinear hoops, every longitudinal bar or bundle around the perimeter of the core needs support from a hoop corner or a seismic hook, and hx is not over 200 mm. A detailing trigger, not a limit on Pu | 138 | Verified (primary) |
| SC-06 | 18.7.5.3: spacing not over the least of one-quarter of the minimum column dimension, 6db of the smallest longitudinal bar, and so = 100 + (350 - hx)/3, with so not over 150 mm and need not be below 100 mm | 138 | Verified (primary) |
| SC-07 | 18.7.5.4: amount of transverse reinforcement per Table 18.7.5.4 (spiral, circular hoop and rectilinear hoop rows), with kf per Eq (18.7.5.4a) and kn per Eq (18.7.5.4b) | 138; table on 149 | Verified (primary) |
| SC-08 | 18.7.5.5: beyond lo, spiral or hoop reinforcement per 25.7.2 to 25.7.4 with spacing not over the lesser of 6db of the smallest longitudinal bar and 150 mm | 138 | Verified (primary) |
| SC-09 | 18.8.5.1: ldh for a bar terminating in a standard hook, Eq (18.8.5.1), at least the greater of 8db and 150 mm for normal-weight concrete | 139 | Verified (primary) |
| SC-10 | 18.8.5.3: ld for a straight bar terminating at a joint is at least 2.5 times the length of 18.8.5.1, or 3.25 times where the concrete cast in one lift beneath the bar exceeds 300 mm | 140 | Verified (primary) |
| SC-11 | 1.25 x ld appears in the print once: 18.10.2.3(b), development lengths of longitudinal reinforcement of a special structural WALL are 1.25 times the values calculated for fy in tension where yielding is likely under lateral displacement | 141 | Verified (primary). It is a WALL requirement. The print carries no 1.25 x ld rule for a column |
| SC-12 | 16db appears in the print only as a SPACING limit: 9.7.6.4.3 bundled bars, 10.7.6.1.3 prestressed columns, 22.6.7.1(d) stirrups in slabs and footings, 23.6.3.1(c) strut ties, 25.7.2.1 column tie spacing. The compression development minimum is 200 mm, 25.4.9.1(b) | 71, 79, 178, 189, 206; 204 | Verified (primary) |
| SC-13 | SBCAdvancedColumn applies ld = max(1.25 ld, 16 db) for a seismic bar. Neither factor has a column home in the print: 1.25 x ld is 18.10.2.3(b), a wall clause, and 16db is a spacing limit rather than a development length. The value is left exactly as it is; the rule is recorded here as an app assumption, to be settled with the print open | n/a | **NOT SOURCED**. Flagged, value unchanged |

## ACI 318M-14 18.7.2 column dimensional limits — the ACI seismic column check (accessed 2026-12-07)

The ACI column engine carried no 18.7 dimensional check at all, while the SBC engine carried one that no caller could
reach. Both now read the two limits from one implementation (`SeismicColumnDimensions`), so the two codes cannot drift
on a number they share, and a column of a special moment frame is refused a pass it did not earn on either code.

| ID | Clause / value | Source | Status |
|---|---|---|---|
| AC-01 | 18.7.2.1(a): the shortest cross-sectional dimension, measured on a straight line passing through the geometric centroid, is at least 300 mm; (b) the ratio of the shortest cross-sectional dimension to the perpendicular dimension is at least 0.4. The ACI column engine applies 300 mm and 0.4 and names the clause in the result when either fails. | ACI 318-14 printed p. 281 (the imperial printing of the same clause: 12 in. for (a), 0.4 for (b)); the metric printing of the same clause, SBC 304-CR-18 printed p. 137 (300 mm), row SC-01 | Verified (primary) |

The 300 mm figure is the metric print of the 12 in. floor. The 318M-14 printing itself was not held on 2026-12-07 (the
official preview is a table of contents only), so the ACI page cited here is the 318-14 printing of the same clause, and
the metric number is cited from the SBC printing of it. Row SC-01 is the same clause in the SBC batch.

## Buckling length of a column — the three K mechanisms, each against its own code (accessed 2026-12-07)

Before this batch three mechanisms computed an effective length factor, each by a different rule and none of them from a
clause: ECPAdvancedColumn took the larger of two end-condition factors (0.65 fixed, 0.8 partially fixed, 1.0 pinned or
roller, 2.0 free), ACIAdvancedColumn averaged the two ends and clamped the result to [0.5, 1.0] or at least 1.0, and
SBCAdvancedColumn took the larger of the two factors with a floor of 1.0. The plain column page is not one of these: ECP
there takes He from EcpColumnRules.effectiveLengthBraced / effectiveLengthUnbraced on Eq (6-33) and (6-34), and the ACI
and SBC plain pages use k = 1.0 as a stated assumption. Two further copies of the ECP rule sat in methods nothing
called (designSpiralColumn, checkShortColumnVsLongColumn); both are deleted in this batch.

| ID | Clause / value | Source | Status |
|---|---|---|---|
| EL-01 | ECP 203-2025 6-4-5-1-3 permits Tables 6-10-أ and 6-10-ب in ordinary buildings: H0/H by the end case of 6-4-5-1, braced 0.75 (1/1), 0.80 (1/2), 0.90 (1/3), 0.85 (2/2), 0.95 (2/3), 1.00 (3/3); unbraced 1.20 (1/1), 1.30 (1/2), 1.60 (1/3), 1.50 (2/2), 1.80 (2/3), 2.20 (4/1). Case 3 over 3 and case 4 over 2 or 3 are not printed, and the page refuses those pairs with the reason and the way round rather than filling them in | ECP 203/2025 printed pp. 6-44 to 6-45 (transcription of the scan held here, sha256 prefix 322001330e316b4c) | Verified (primary) |
| EL-02 | ACI 318M-14 6.6.4.4.3: k calculated from Ec and I of the framing; for nonsway members k permitted to be 1.0, for sway members k at least 1.0. R6.6.4.4.3: braced behaviour ranges 0.5 to 1.0 and 1.0 is recommended; a lower value needs frame analysis with I per 6.6.3.1.1. The code prints no table of k by end condition. The ACI page now uses max(1.0, the two end factors) | ACI 318-14 printed p. 74 (the imperial printing of the same clause) | Verified (primary) |
| EL-03 | SBC 304-CR-18 6.6.4.4.3, the same wording as EL-02; the SBC page uses the same rule | SBC 304-CR-18 printed p. 35 | Verified (primary) |
| EL-04 | The mapping from the app's EndCondition to the ECP end cases (fixed to 1, partially fixed to 2, pinned or roller to 3, free to 4) is the app's own: the cases are written around member depths and foundation restraint, which the app does not ask for. Every note prints the two cases it used | n/a | **App assumption, stated** |
| EL-05 | The ACI page's sway determination from end conditions (a pinned, roller or free end means sway) is the app's own. 6.2.5 keys braced behaviour on the bracing stiffness of the story and 6.6.4.4.1 on the stability index Q; neither is an input here. Left as it is, and flagged | n/a | **App assumption, flagged** |

The ECP page now takes its slenderness limits from the Table 6-7 row that matches the same braced or unbraced state,
where before it applied the braced row without saying so.

## Table 4-9 (development length) — footnote trap, WARNING not a conclusion (read 2026-12-08)

Table 4-9 on printed 4-53 gives Ld/φ for a single bar, caption «طول التماسك للأسياخ المنفردة Ld مضاعف من قطر السيخ (η=1.0)», in three bar groups: fy = 500, fy = 400 or 420 (or 350), and plain fy = 240 or 280, each with tension and compression columns.

The numbers in the two deformed groups already contain β = 0.75. Checked by hand against Eq [4-66] on printed 4-50 with α = η = 1, γs = 1.15, γc = 1.5: fcu 25 / fy 500 computes 66.6 against a tabulated 67; fcu 35 / fy 500 56.3 against 57; fcu 40 / fy 500 52.6 against 53; fcu 25 / fy 420 55.9 against 55; fcu 30 / fy 420 51.0 against 50. Without β those rows would read about a third higher, so the factor is in the table, not owed on top of it.

Footnote ** under the table says the tabulated values for ribbed bars are multiplied by 0.75. Applied literally to the deformed columns it would take 0.75 twice and land a quarter short — which is the same 25 per cent that is open on the development-length row. The reading here is that footnote ** belongs to the plain-bar group, whose values carry the hook assumption of footnote ***; no line on the page says so. This is recorded as a trap for the next reader, not as a resolved question, and it is the mistake available to anyone implementing from the table rather than from Eq [4-66].

Two cells do not reproduce within rounding: fcu 40 / fy 420 computes 44.2 against a tabulated 42, and fcu 30 / fy 500 computes 60.8 against a tabulated 65. The cells above and below each of them agree, and the highest-grade row agrees best, so neither is a cap on fbu nor a change with grade. Treated as print slips; not used to derive anything.

## Method note — read the next page before calling a modifier invented (2026-12-08)

A modifier in the app that has no page behind it is a finding, but only after the page that would carry it has been read. Twice on the development-length row a factor looked invented on one page and was settled by the next: the excess-As reduction in the rebar tool was absent from printed 4-50 and permitted explicitly by item (ز) on printed 4-51, so the app was right and the reading was incomplete; the confinement factor in the same file was absent from both pages and left with the file it lived in.

The rule: a clause runs until its next heading, and a page break is not a clause boundary. Read forward to the next heading before concluding that a factor, a minimum or an exclusion does not exist.

## SBC 304-CR-18 6.6.5 — redistribution of moments (read 2026-12-08)

Clause **6.6.5**, printed page **38** of SBC 304-CR-18 (PDF page 57 of the held scan; footer "SBC 304-CR-18" and the page number 38). **6.6.4 is slenderness, not redistribution** - the deleted rebar/beam code cited 6.6.4 for redistribution, which is the neighbouring clause.

- 6.6.5.1: redistribution is permitted only for continuous flexural members, and only where the moments were calculated by elastic theory - not where the approximate values of 6.5 are used, not where 6.8 applies, not for two-way slabs with pattern loading under 6.4.3.3 - and only if (a) the members are continuous and (b) epsilon_t is at least 0.0075 at the section where the moment is reduced.
- 6.6.5.2: for prestressed members the moments include those from factored loads and from reactions induced by prestressing.
- 6.6.5.3: at the reduced section the redistribution shall not exceed the lesser of 1000 epsilon_t per cent and 20 per cent.
- 6.6.5.4: the reduced moment is used to calculate redistributed moments at all other sections within the spans, so that static equilibrium is maintained for each loading arrangement.
- 6.6.5.5: shears and support reactions are calculated from static equilibrium considering the redistributed moments.

**No live consumer.** Nothing in the app redistributes moments now; this entry is for the record and for any future row. A flat percentage with no epsilon_t check, and a reduced support moment with no corresponding increase in the span, is what this clause forbids: 6.6.5.3 caps the amount and 6.6.5.4 requires equilibrium to be restored across the spans.

## ECP 203/2025 4-2-1-2-4-ج — the two flexure-limit tables, and which is which (read 2026-12-08)

**Reading a table label on this print.** The chapter number is written last, rightmost, exactly as the footers do it: «٥٠-٤» is page 50 of chapter 4, so «جدول (١-٤)» is Table 4-1 and «جدول (٢-٤)» is Table 4-2. Left digit, table number; right digit, chapter. A chapter-6 page carries «٥٥-٦», which is page 55 of chapter 6: the two-digit page cannot be mistaken for the chapter, so that footer settles the order for every other page. Settle a table's number this way before deciding it is misnumbered.

Printed 4-5, 4-6 and 4-7 were read together, the captions, the two table numbers and the 240 and 420 rows at 600 dpi on each page, and the two table numbers re-read at 900 dpi, footers read on the page. The two tables have identical column headings and are a page apart, which has already caused one lane to read the wrong one.

**Printed 4-5** (footer ٥-٤) carries no table. It gives Eq [4-2] for the block depth, Eq [4-3] for epsilon_y, and in clause 4-2-1-2-4-ج the two definitions: Eq [4-4] Mu,max = Rmax fcu b d^2 / gamma_c and Eq [4-5] mu_max = As,max/(b d).

**Printed 4-6** (footer ٦-٤) carries **Table (4-1)**, the general table, captioned «معامل الحد الأقصى لمقاومة العزم Rmax ونسبة صلب التسليح القصوى mu_max ونسبة العمق الأقصى لمحور الخمول إلى العمق الفعال d/c_max للقطاعات المسلحة جهة الشد فقط». Columns, right to left: Rmax | mu_max | c_max/d | steel grade. Row 240: **Rmax 0.214, mu_max 8.56e-4 f_cu, c_max/d 0.50**. Row 420: **0.186, 4.08e-4 f_cu, 0.41**. The page's only redistribution text is that where redistribution by plus or minus 10 per cent is permitted, Rmax and mu_max must not exceed the Table (4-2) values - a forward reference to the table on the next page, and the print's own statement that the two tables are different tables.

**Printed 4-7** (footer ٧-٤) carries **Table (4-2)**, the same four columns, captioned as the same quantities «... في حالة إعادة توزيع العزوم بمقدار ± ١٠٪». Row 240: **Rmax 0.180, mu_max 6.85e-4 f_cu, c_max/d 0.40**. Row 420: **0.146, 3.03e-4 f_cu, 0.31**. Under it: redistribution by **20 per cent** may be permitted where the chapter 8 concrete quality-control requirements are met, taking mu_max as **one half** of the Table (4-2) values, with the maximum redistribution **interpolated proportionally** where the reinforcement ratio lies between mu_max and half mu_max; and three conditions - equilibrium verified after redistribution, cracking and deflection satisfied, and negative plus positive moment in adjacent spans not less than M0/2.

So Table 4-1 is the general table and Table 4-2 is the 10 per cent table. The app's `ECP2025FlexureLimits` holds Table 4-1 digit for digit (240 at 0.50 / 0.214 / 8.56e-4 through 700 at 0.33 / 0.155 / 1.96e-4), which is the right table while nothing redistributes. Anything that ever implements redistribution needs Table 4-2 for the 10 per cent case and half of Table 4-2 for 20 per cent, so the table identity must travel with the redistribution flag and cannot be a single global constant.

**The footnote under the table, and why the number form matters.** The footnote on printed 4-6 gives the steel yield or proof stress as «طبقاً للجدولين (٧-٢) و(٨-٢) بالباب الثاني» - Tables 7 and 8 of chapter 2. Written the other way round, (2-7) and (2-8) name different tables, and because this print writes the chapter last everywhere, a table number can be turned into another table without a single glyph being misread. That is the same trap the caption on printed 4-7 set today, and the reason the rule above is at the top of this entry. Read (7-2) as table 2 of chapter 7 instead of Table 7 of chapter 2 and it names a different real table, so the chapter-last rule is not a convention: it is the only thing standing between a correct cite and a plausible wrong one.