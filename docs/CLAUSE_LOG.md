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
| U-01 | Story drift limit 0.015 (2.0%), the app's assumption for Risk Category I or II (default in `StoryDriftInput`) | No table is claimed. The allowable drift differs by risk category, and no page that uses this limit carries a risk category field, so none is selected; the app's own implementation of the table is `SBC301SeismicElf.allowableDriftRatioAllOthers` | **APP-ASSUMPTION** — not a clause read; the row states the assumption and names no table it did not read. Resolved 2026-12-18: the false Table 12.12-1 citation was removed from `ComplianceMatrix` and `QualityControlEngine`, and the duplicate engine that carried it was deleted |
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
| E-04 | ECP 203-2025 4-2-4-3 (punching shear) defines one depth and no rule for two directions: the حيث block of Eq 4-46 says only "d هو عمق البلاطة الفعال كما هو مبين في شكل (4-15)", and the clause nowhere says whether d is the mean of the two directions' effective depths or the smaller of them when the two directions carry different bars. The app takes the mean and prints the value it used on the page; the mean is the app's reading of an undefined case, not a requirement of the code. | ECP 203-2025 4-2-4-3, printed pp. 4-25 to 4-31 (pdf 105 to 111 at the chapter-4 offset pdf − 80); `ECPFlatSlab.design` | Verified (primary, scan read 2026-12-15): the absence of the rule is verified against the clause; the mean itself is not a clause |
| E-05 | ECP 203-2025 6-2-5-7-2 waives the requirements of 6-2-5-7-1 only. Eq 6-25 for the eccentricity factor beta is in 6-2-5-7-3, so the waiver does not remove beta or the resulting shear amplification. | 6-2-5-7-2: printed pp. 6-30 to 6-31; Eq 6-25 in 6-2-5-7-3: printed p. 6-31; there is NO constant PDF-page offset in this scan - measured pairs are folio 4-25 at pdf 105, folio 4-35 at pdf 133, folio 4-46 at pdf 154, folio 6-20 at pdf 216, folio 6-77 at pdf 268 - so read the folio printed on the page instead of computing it | Verified (primary, lane read of the printed scan, 2026-12-16). The app note preserves beta after the waiver and names the clause basis. Page map is stored here, not in app strings or code |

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

Source of record for every row: the ECP 203-2025 Arabic scan (445 pages, image-only). Every page number in this table
was read from the footer of the page it names, digit by digit, at native magnification, and never derived from the PDF
index: the offsets differ by part (part 4 is PDF - 80, part 6 is PDF - 191, part 7 is PDF - 305), so a formula that fits
one part gives a wrong page in another. The table was re-read row by row for that reason: the earlier preamble stated
one such formula (PDF - 40) and two rows had been filled from it instead of from a footer. Equation numbers on the
development-length pages are contested in this edition: the rows log what the page shows and do not reconcile it.

| ID | Clause / value | Printed page | Status |
|---|---|---|---|
| SL-01 | Table 4-10, solid slab row, clear span / total depth: simply supported 25, continuous one end 28, continuous both ends 31, cantilever 10; notes: spans <= 6 m (cantilever <= 2 m), no deflection-sensitive elements, no heavy or irregular loads | 4-65 | Verified (primary); re-read 2026-12-17 on PDF 145, footer folio 4-65, where the table is printed |
| SL-02 | Eq. [4-81]: for fy other than 420 (fy <= 500) the Table 4-10 values are divided by (0.40 + fy/700); above fy 500 the table does not apply (note b) | 4-65 | Verified (primary); re-read 2026-12-17 on PDF 145, Eq [4-81] printed directly under the table's note ب |
| SL-03 | 6-2-1-2-1: one-way solid slab t,min = L/30, L/35, L/40 (simple, one end, both ends), floor 80 mm static loads; L = effective span | 6-4 | Verified (primary); re-read 2026-12-17 on PDF 195, footer folio 6-4, heading 6-2-1-2-1 السُمك الأدنى with the three L/ ratios and the 80 mm / 120 mm floors |
| SL-04 | 6-2-1-1-1: effective span = max(clear + t, 1.05 clear), not above the distance between support axes. The clause number in this row was wrong: it read 1-2-6-1-1-1, and the page heads the clause 6-2-1-1-1 | 6-3 | Verified (primary); re-read 2026-12-17 on PDF 194, footer folio 6-3, heading 6-2-1-1-1 البحور |
| SL-05 | 4-2-5-4-4-1: clause a splices within 150 mm or 20% of lap (4-57); clause b staggered lb; clause c lap = 1.3 lb when > 50% spliced or As,prov < 2 As,req (4-58); 4-2-5-4-1 item (ح): bars over 32 mm are not lap spliced, joined by welding or mechanical splices (4-59) | 4-57, 4-58, 4-59 | Verified (primary) for a-c; the over-32 mm item read on printed p.4-59 by two independent readers; re-read 2026-12-17 on the footers: 4-57 (PDF 137), 4-58 (PDF 138), 4-59 (PDF 139) |
| SL-06 | Eq. [4-66] Ld = alpha beta eta (fy/gamma_s) phi / (4 fbu); Eq. [4-67] fbu = 0.30 sqrt(fcu/gamma_c); eta 1.30 top bars; min max(40 phi, 300) | 4-50, 4-51 | Verified (primary); numbering contested in this edition, logged as printed; re-read 2026-12-17 on PDF 130 (footer folio 4-50, Eq [4-66] on the page) and PDF 131 (footer folio 4-51) |
| SL-07 | Table 4-9 lb in multiples of phi: 50 phi at fcu 30 deformed fy 400 tension; 55 phi at fcu 25 | 4-53 | Verified (primary); re-read 2026-12-17 on PDF 133, footer folio 4-53 |
| SL-08 | Figure 7-4-b-1 / 7-4-b-2 flat slab straight-bar lengths from the column face | n/a | NOT READ: printed 7-4 (PDF 309, footer folio 7-4) was read on 2026-12-17 and carries clause 7-3 with Table 7-4 (bar ends and hooks), 7-3-2 (bar ends, anchorage length, splices) and 7-3-3 (lap splices); it carries neither Figure 7-4-b-1 nor 7-4-b-2. The figure's page is unidentified and needs a content search, not arithmetic |
| SL-09 | Crank point L_clear/7 (edge), L_clear/5 (interior), 45 deg, half the bars alternating | n/a | Detailing convention confirmed by the owner, NOT a clause value |

Correction, 2026-12-17: SL-01 and SL-02 were logged at 4-60 and are corrected to 4-65. Page 4-65 (PDF 145) carries
Table 4-10, its notes ب to هـ, Eq. [4-81] as note ب's divisor, and Figure (4-32); page 4-60 (PDF 140) is clause
3-4-1 / 4-3-1 on serviceability with Eq. [4-70] and carries neither the table nor the equation. The 4-60 in both
rows was PDF 100 minus the 40 of the old preamble formula, which is why neither row had a footer read behind it.
The rest of the table was re-read the same day and holds, with two exceptions now recorded in the rows themselves:
SL-04's clause number was written wrongly (1-2-6-1-1-1, corrected to 6-2-1-1-1) and SL-08's figure page was never
read, so it is marked NOT READ rather than carried as if verified.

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

## SBC advanced column — the seismic development length of a column bar (read 2026-12-08)

Source of record: the ACI 318-14 copy held in the workspace (`aci318_14_peshtaz.pdf`, 524 pages, licensed IHS print). Its
code pages carry no printed folio in the text layer, so the rows below cite section numbers and quoted text. No page number
is recorded rather than one inferred from the PDF index: the folios do not follow a single offset in this copy, and a page
number nobody read is the same defect as a clause number nobody read.

| ID | Clause / value | Source (accessed 2026-12-08) | Status |
|---|---|---|---|
| SC-01 | 18.10.2.3(b): "At locations where yielding of longitudinal reinforcement is likely to occur as a result of lateral displacements, development lengths of longitudinal reinforcement shall be 1.25 times the values calculated for fy in tension" | `aci318_14_peshtaz.pdf`, 18.10.2.3(b), text layer | Verified (primary). It is a STRUCTURAL WALL clause — reinforcement in structural walls developed for fy in tension — and is not the source for a column bar |
| SC-02 | 25.4.9.1(b): the compression development length is the greater of 25.4.9.2 and 8 in. (200 mm in the metric edition) | `aci318_14_peshtaz.pdf`, 25.4.9.1(b) | Verified (primary). This is the print's compression minimum, and it is not 16 db |
| SC-03 | The engine's seismic development length, max(1.25 ld, 16 db), has no home in the print. 16 db appears only as a spacing or tie limit: 9.7.6.4.3(a) spacing of longitudinal bars in a wall, 10.7.6.1.3 tie or hoop spacing, 22.6.7.1(b) minimum stirrup depth, 23.6.3.1(c) 16 db of compression reinforcement, 25.7.2.1 spacing of longitudinal bars | search of the whole text layer of `aci318_14_peshtaz.pdf`: every occurrence of 1.25 and of 16db | **APP ASSUMPTION**. The value is carried as the app's rule with no clause number printed anywhere a user reads. 1.25 ld exists in the code only as SC-01, under structural walls, and citing it on a column would be mapping by resemblance |

The label inside `SBCAdvancedColumn.calculateDevelopmentLength` used to read "SBC 304-CR-18 18.7.4.3". That is a real
clause, and the same file cites it correctly for lap locations (18.7.4.3: lap splices permitted only within the centre half
of the member length). A cite that resolves to the wrong subject is worse than one that resolves to nothing: the reader has
to open a real clause to discover that it says something else. The label now states the rule and no clause number.
## ECP 201 soil classes — Table 8-3 (ECP 201-2012 loads code scan, read 2026-12-10)

The ECP 201-2012 loads code is now held as a scan of the printed code (230 pp). Printed page numbers are the ones
on the page; the PDF page is the printed page + 25. Every row below was read off the page image, not remembered.

| ID | Clause / value | Printed page | Status |
|---|---|---|---|
| SE-01 | Table 8-3, spectrum Type (1) — subsoil classes A to E with S / TB / TC / TD: A 1.0 / 0.05 / 0.25 / 1.2; B 1.35 / 0.05 / 0.25 / 1.2; C 1.5 / 0.10 / 0.25 / 1.2; D 1.8 / 0.10 / 0.30 / 1.2; E 1.6 / 0.05 / 0.25 / 1.2. The sentence above the table says the values of S, TB, TC and TD are taken for soil types A, B, C, D & E as given in Table 8-3 | 123 | Verified (primary), read on the page image. The engine's A-D rows already matched the table. Class E was refused by a message saying the code stops at D, which this page contradicts; the refusal and the message both came out, and E now computes from its own row |
| SE-02 | Table 8-3, spectrum Type (2) — A 1.0 / 0.15 / 0.4 / 2.0; B 1.2 / 0.15 / 0.5 / 2.0; C 1.15 / 0.20 / 0.6 / 2.0; D 1.35 / 0.20 / 0.8 / 2.0; E 1.4 / 0.15 / 0.5 / 2.0 | 123 | Verified (primary). Implemented as the seismic page's spectrum-type input, with Type (1) as the default so every earlier result is unchanged; the result carries the type it was computed on and the DXF subtitle prints it beside the code and the zone |
| SE-03 | 8-4-2-1 (printed p. 120): every structure in the Republic is designed with the spectrum of Figure 8-2, using Type (1) for all zones and Type (2) for the coastal strip within 40 km of the Mediterranean; the Red Sea coast south of Safaga up to 40 km inland is designed for ag not less than 0.15 g | 120 | Verified (primary). The page now offers the choice this clause describes: Type (1) is the default and is the right column for every zone the page offers, and Type (2) is the engineer's statement about a coastal site, never inferred by the app from a city name. Item 4's floor is carried as well: a switch states the site is on the Red Sea coast south of Safaga within 40 km, ag is raised to 0.15 g there, and the clause is cited beside the base shear it changes; the switch is the engineer's statement too, never a lookup |
| SE-04 | Table 8-4, correction damping factors η and ηv by structural system — welded steel 1.20 / 1.00; riveted or bolted steel 1.05 / 0.75; reinforced concrete 1.00 / 0.70; prestressed concrete 1.05 / 0.75; reinforced masonry walls 0.95 / 0.65. η is defined against the horizontal response spectrum and ηv against the vertical one | 123 | Verified (primary). η belongs to the horizontal ELASTIC spectrum Se (Eqs 8-2 to 8-5, p. 122) and ηv to the elastic VERTICAL spectrum Sve (Eqs 8-6 to 8-9, p. 124, Table 8-5 parameters); the horizontal DESIGN spectrum Sd the base shear is computed from (Eqs 8-11 to 8-14, p. 125) carries no damping factor. The page computes neither elastic spectrum, and the result now says so. Conflict in the print, reported and not resolved in the engine: Figure 8-2's Type (2) legend (p. 121) prints ηv where the equation set uses η |
| SE-05 | Table 8-2(a), the seismic zones of the Republic with their design ground acceleration ag: zone 1 0.10 g, zone 2 0.125 g, zone 3 0.15 g, zone 4 0.20 g, zone 5(a) 0.25 g, zone 5(b) 0.30 g. Table 8-2(b) maps each governorate and city to a zone, and Figure 8-1 is the map they come from | 116 (table), 119 (cities), 118 (map) | Verified (primary). The engine held all six values correctly and cited them to Table 8-1 and to the lecture note; the table is 8-2(a). Citation corrected, no value changed |
| SE-06 | Table 8-9 in clause 8-7-6, importance categories and factors gamma_I: Group I 1.40 (must stay operational during and after the earthquake, major public importance: hospitals, fire stations, power stations, police, emergency centres, communications), Group II 1.20 (collapse would cost lives: schools, gathering halls, places of worship, cultural centres, tanks, chimneys, silos), Group III 1.0 (ordinary structures), Group IV 0.80 (little public importance: agricultural and temporary structures) | 149 | Verified (primary). The engine held 1.40 / 1.20 / 1.00 / 0.80 correctly and cited the lecture note; the source is Table 8-9. Citation corrected, no value changed |
| SE-07 | Annex (8-B), Eq. B-1: T1 = Ct H^0.75, in seconds, H in metres above the foundation level, for structures up to 60.0 m in height, with Ct = 0.085 steel frames resisting moments, 0.075 reinforced concrete frames with moment-resisting beams and columns, 0.050 all other structures. Method 3 of the same annex is the Rayleigh formula (Eq. B-2), whose result must not exceed 1.2 times the B-1 value | 156 (B-1 and the Ct values), 157 (B-2 and the 1.2 cap) | Verified (primary). The three Ct values the engine holds are the code's own, and it cited them to the lecture note. The 60.0 m limit was never stated: the page applied B-1 at any height, and now the result carries a note above 60.0 m, with no replacement period invented. The Rayleigh route and the 1.2 cap are not implemented |

## SBC 304-CR-2018 Tables 25.3.1 and 25.3.2 - hook geometry and minimum inside bend diameter (read 2026-12-11)

Read off the page images of the SBC 304-CR-2018 print, not the text layer: PDF pages 230 and 231, printed pages
211 and 212. These are the tables the app's single bend table is checked against, and the tables two sheet notes
name. Nothing in this entry changes a number.

| ID | Clause / value | Printed page | Status |
|---|---|---|---|
| SBC-B1 | Table 25.3.1, minimum inside bend diameter for a deformed bar in tension: Dia 10 through Dia 25 -> 6 db; Dia 28 through Dia 36 -> 8 db; Dia 45 and Dia 60 -> 10 db. 90 degree hook straight extension 12 db; 180 degree hook straight extension the greater of 4 db and 65 mm | 211 | Verified (primary), read on the page image. These are the rows behind `Detailing.mainBendDia` (6 db to 25, 8 db to 36, 10 db above). The table has no row between Dia 36 and Dia 45 |
| SBC-B2 | Table 25.3.2, stirrups, ties and hoops: minimum inside bend diameter 4 db for Dia 8 through Dia 16 and 6 db for Dia 18 through Dia 25, on the 90, 135 and 180 degree hooks. 135 degree hook straight extension the greater of 6 db and 75 mm; 90 degree hook 6 db/75 mm up to Dia 16 and 12 db for Dia 18 through Dia 25; 180 degree hook the greater of 4 db and 65 mm | 212 | Verified (primary). These are the rows behind `Detailing.stirrupBendDia` (4 db to 16 mm, 6 db from 18 mm) and `Detailing.stirrupExt` (6 db or 75 mm) |
| SBC-B3 | The two sentences the app prints - the column schedule note and the stair quantity review - say that Table 25.3.1 carries the standard hook geometry and minimum inside bend diameter for the main bars and Table 25.3.2 the same for stirrups, ties and hoops. Both tables carry exactly that | 211, 212 | Verified (primary). No change to either sentence: the notes name the table the numbers were read from |

## ECP 203-2025 6-8-2-2-3 item (أ) - the confined-length tie spacing, and a citation the print does not carry (read 2026-12-11)

The chapter-6 register corrected the 6-8-1-4-x numbering on 10 December: the column confinement clause prints as
6-8-2-2-3, and 6-8-1-4-5 does not exist in the print. InclinedColumnDetailing.kt cited 6-8-1-4-5 in four places. Three
were the citation alone; the fourth carried a rule, so the rule was checked before the number was changed.

| ID | Clause / value | Printed page | Status |
|---|---|---|---|
| CO-TIE-1 | 6-8-2-2-3 (أ): the hoop spacing inside the confined length is the least of eight times the smallest longitudinal bar at a 420 grade or six times it at a 500 grade, 24 times the tie diameter, half the smaller column dimension, and 150 mm; the first hoop at half that spacing from the beam-column face, and elsewhere not more than twice it and not more than 200 mm | not cited here: the printed pages of this clause sit in the 6-84 to 6-87 stretch whose four footers are still unsettled, so the clause number is given without a page | Verified against the clause lane's item-level reading of the print (10 December, 600 dpi, digit-reversal rule applied, checked against the neighbouring headings). The rule in the KDoc matches that reading term for term, including the first hoop and the elsewhere spacing, so only the citation changed and no value moved. One consequence recorded: the 500-grade branch becomes unreachable from the column page once the ECP column fy refusal (4-2-1-5 item ٤) lands, because that refusal rejects any grade above 420 before the detailing is formed; the branch stays for a direct caller |
| MS-01 | Minimum flexural steel of sections in flexure, ECP 203-2025: Eq [4-9] mu_min = 0.225 sqrt(fcu)/fy, not less than 1.1/fy, with the percentage floors on the actual concrete area Ac (0.25% ordinary mild steel; 0.15% at fcu <= 30, 0.18% at fcu >= 40, linear between) and item 1's 1.3x relief on the calculated ratio, capped at the Eq [4-9] value. Code reads this rule through EcpMinSteel.ratioEq49 only. The clause LETTER recorded by this row is SUPERSEDED: the row was written when the app read the item as ج, and ca9ff708a then established from the print that the flexure letter series hangs directly off 4-2-1-2 with no 4-2-1-2-4 node and that ح is minimum flexural steel, so the live citation is 4-2-1-2-ح and this row's letter claim is history, not the current reading. What survives from the original reading is the method and the equation: the equation identifies the clause, the number alone does not | 4-10 (minimum steel); 4-5 (maximum values) | Verified (primary) on the page image of the 2025 sixth-update scan, 445 pp, sha256 322001330e316b4caf0adf09b9f7bf982b8e13e37f5956961f548957b4a8ec84, read at the scan's native 2368 x 1640 px, 200 ppi: the headings, the letter's dot position, Eq [4-9], the Ac floors and the 1.3x relief. Page labels are read from the footer at native magnification, digit by digit, because 4 and 5 in the code's own numerals are indistinguishable at whole-page scale and a whole-page read of this very page got it wrong once. The chapter's PDF-index offset is 80 (PDF 81 is printed 4-1, PDF 85 is 4-5, PDF 90 is 4-10), but a page number is read from the footer and never derived |

## ECP 205 LRFD — grades of steel, §1.3.3 (read 2026-12-16)

Read off the page image of the ECP 205 LRFD first-edition scan at 400 dpi, not from an OCR layer; the PDF is
`ECP-205-LRFD-First-Edition-2008`, 269 pages, sha256 3e7d61d2395db086223e80c1fe9aa7f6f128c4cae1002403259154af750b4247.
The table carries no number of its own; its heading is printed above it.

| ID | Clause / value | Printed page | Status |
|---|---|---|---|
| ECP205-G1 | §1.3.3 "Grades of Steel", table "Minimum Values of Yield Stress (Fy) and Ultimate Strength (Fu)", in t/cm2. For t <= 40 mm: St 37 Fy 2.40 / Fu 3.70; St 44 Fy 2.80 / Fu 4.40; St 52 Fy 3.60 / Fu 5.20. For 40 mm < t <= 100 mm: St 37 2.15 / 3.40; St 44 2.55 / 4.10; St 52 3.35 / 4.90 | 1-3 | Verified (primary), read on the page image at 400 dpi. The table is thickness-dependent in two bands, so a single value per grade cannot represent it |
| ECP205-G2 | §1.3.2 mechanical constants printed on the same page: mass density 7.85 t/m3, E = 2100 t/cm2, G = 810 t/cm2, Poisson 0.3, alpha = 1.2e-5 /°C | 1-3 | Verified (primary). Recorded for the record; the tree's E_STEEL is a separate row |

## ECP 205 LRFD: section classification, member shear, and the flexure reductions (read 2026-12-17)

Read off the page images of the ECP 205 LRFD first-edition scan, not from an OCR layer; the PDF is
`ECP-205-LRFD-First-Edition-2008`, 269 pages, sha256 3e7d61d2395db086223e80c1fe9aa7f6f128c4cae1002403259154af750b4247.
Page labels were read from the footers. The PDF index offsets used to reach these pages are 30 in chapter 2,
77 in chapter 5 and 85 in chapter 6 (PDF 54 is printed 2-24, PDF 82 is 5-5, PDF 84 is 5-7, PDF 87 is 6-2,
PDF 89 is 6-4).

Every limit in these clauses is a tabulated coefficient over sqrt(Fy) with Fy in t/cm2. None of them is written
over sqrt(E/Fy), and E does not enter the classification at all.

| ID | Clause / value | Printed page | Status |
|---|---|---|---|
| ECP205-C1 | 2.3.1 Classification of Steel Sections: class 1 compact, limiting width to thickness ratios (lambda_p) of compression elements given in Table 2.12; class 2 non-compact, limiting ratios (lambda_r) given in Table 2.12; 2.3.1.3 class 3 slender, designed as non-compact but with effective widths be of compression elements from Table 2.13 (stiffened) and Table 2.14 (unstiffened), be = rho b, rho from Eq 2.17 (stiffened) and Eq 2.19 (unstiffened), normalized plate slenderness Eq 2.18 and Eq 2.20 | 2-24, 2-25 | Verified (primary). 5.1.3, printed 5-5, sends lambda_p and lambda_r to "Chapter 2" in its own words, so the flexure chapter's classification is chapter 2's, not AISC's Table B4.1b. The class 3 effective width route is recorded but not implemented in the tree |
| ECP205-T212a | Table 2.12a Maximum Width to Thickness Ratios for Stiffened Compression Elements, (a) webs: compact 127/sqrt(Fy) (web in bending, alpha = 0.5), 58/sqrt(Fy) (web in compression, alpha = 1.0), 699/sqrt(Fy)/(13 alpha - 1) (alpha > 0.5), 63.6/(alpha sqrt(Fy)) (alpha <= 0.5); non-compact 222/sqrt(Fy) (psi = -1), 64/sqrt(Fy) (psi = 1), 222/sqrt(Fy)/(2 + psi) (-1 < psi < 1), 111(1 - psi)sqrt(|psi|)/sqrt(Fy) (psi < -1) | 2-27 | Verified (primary). The general cells reproduce the two boundary cells: 699/(13 x 0.5 - 1) = 127.09 against the printed 127, 63.6/0.5 = 127.2 against 127, 699/12 = 58.25 against 58. The tree carries each printed cell as its own constant and uses the printed 127 and 58 at the boundaries |
| ECP205-T212b | Table 2.12b, (b) internal flange elements: b/tf <= 58/sqrt(Fy) compact, <= 64/sqrt(Fy) non-compact, one pair for both the bending and the compression column | 2-28 | Verified (primary) |
| ECP205-T212c | Table 2.12c, (c) outstand flanges: compact, rolled 16.9/sqrt(Fy) (flange in compression due to Mx), 16.9/sqrt(Fy) (compression and bending, tip in compression), 16.9/sqrt(alpha Fy) (tip in tension), welded 15.3/sqrt(Fy), 15.3/sqrt(Fy), 15.3/sqrt(alpha Fy); non-compact, rolled 33/sqrt(Fy) (compression), 50 sqrt(Ksigma)/sqrt(Fy) (bending), welded 28/sqrt(Fy) and 43 sqrt(Ksigma)/sqrt(Fy), Ksigma from Tables 2.14 and 2.15 | 2-29 | Verified (primary). A rolled flange uniformly compressed reads 50 sqrt(0.43) = 32.787, which is the table's separate 33 cell to the print's rounding, the check that the Ksigma cell is read right |
| ECP205-T214 | Table 2.14 Effective Width and Buckling Factor for Unstiffened Compression Elements: buckling factor Ksigma at psi = f2/f1 of 1 gives 0.43, 1 > psi > 0 gives 0.578/(psi + 0.34), psi = 0 gives 1.70, 0 > psi > -1 gives 1.7 - 5 psi + 17.1 psi^2, psi = -1 gives 23.8; the second block (f1 at the free edge) gives 0.43, 0.57, 0.85 and 0.57 - 0.21 psi + 0.07 psi^2 | 2-32 | Verified (primary). The uniform value 0.43 is the one the tree carries |
| ECP205-S1 | 5.2.1 Web Area Determination: "The web area Aw shall be taken as the overall depth d times the web thickness tw" | 5-7 | Verified (primary). The tree's checkBeamShear still takes Aw as the clear web depth (h - 2 tf) times tw, which is neither this clause nor AISC's d tw. Recorded as an open defect, not changed by the classification and shear patch |
| ECP205-S2 | 5.2.2 Design Shear Strength: design shear strength of unstiffened webs with h/tw <= 260 is phi_v Vn with phi_v = 0.85 and Vn in tons, Vn = 0.6 Fyw Aw for h/tw <= 112/sqrt(Fyw) (Eq 5.22), Vn = 0.6 Fyw Aw (112/sqrt(Fyw))/(h/tw) for 112/sqrt(Fyw) < h/tw <= 139/sqrt(Fyw) (Eq 5.23), Vn = Aw 9500/(h/tw)^2 for 139/sqrt(Fyw) < h/tw <= 260 (Eq 5.24) | 5-7, 5-8 | Verified (primary). No kv appears in 5.2.2. Derived check, this log's arithmetic and not the print's: with kv = 5.0 and E = 2100 t/cm2 the AISC G2 expressions give 50 sqrt(5.0) = 111.8 and 1.10 sqrt(5.0 x 2100) = 112.7 against the printed 112, 62 sqrt(5.0) = 138.6 and 1.37 sqrt(5.0 x 2100) = 140.4 against the printed 139, and 0.6 x 1.51 x 5.0 x 2100 = 9513 against the printed 9500. With kv = 5.34 the same expressions give 116.5, 145.1 and 10160, matching nothing in the print. The clause does not define h; the tree reads h/tw as the clear web depth |
| ECP205-S3 | 6.3.1 Without Tension Field Action: Vn = 0.6 Aw Fyw Cv (Eq 6.20) with phi_v = 0.85, Cv = 1.0 for h/tw <= 50 sqrt(kv/Fyw) (Eq 6.21), Cv = 50 sqrt(kv/Fyw)/(h/tw) up to 62 sqrt(kv/Fyw) (Eq 6.22), Cv = 3100 kv/((h/tw)^2 Fyw) beyond it (Eq 6.23), and kv = 5 + 5/(a/h)^2 (Eq 6.24), "except that kv shall be taken as 5.0 if a/h exceeds 3.0 or [260/(h/tw)]^2" | 6-4 | Verified (primary). This is where the print's kv lives, and its floor is 5.0 |
| ECP205-P1 | 6.2 Design Flexural Strength of plate girders: phi_b = 0.85, Mn the lower of Eq 6.5 (tension flange yield, Mn = Sxt Re Fyt) and Eq 6.6 (Mn = Sxc RPG Re Fcr), Re = (12 + ar(3m - m^3))/(12 + 2 ar) <= 1.0 (Eq 6.7), RPG = 1 - (ar/(1200 + 300 ar))(hc/tw - 222/sqrt(Fcr)) <= 1.0 (Eq 6.8), ar = web area / compression flange area <= 10, Fcr = Fyt for lambda <= lambda_p (Eq 6.9) and the interpolation of Eq 6.10 between lambda_p and lambda_r | 6-2 | Verified (primary). 6.1, printed 6-1, caps unstiffened girders at h/tw <= 260, and 5.1.3.3 printed 5-6 sends web local buckling to chapter 6 |
| ECP205-F1 | 5.1.3.2 non-compact sections: Mn = [Mp - (Mp - Mr)(lambda - lambda_p)/(lambda_r - lambda_p)] <= Mp (Eq 5.16), with L'p of Eq 5.17 and Mr the limiting moment of Eq 5.7 and Eq 5.10; 5.1.3.3 slender sections: flange local buckling for lambda <= 30, Mn = C' Sx/lambda^2 (Eq 5.18) with C' = 817 rolled and 470 welded, t/cm2, or Mn = FL Seff (Eq 5.19), and for lambda > 30 chapter 13 | 5-5, 5-6 | Verified (primary). The print's slender flange reduction is C'/lambda^2 with a tabulated C'; there is no kc term anywhere in it |
| ECP205-PHI | phi_v = 0.85 printed at 5.2.2 (member shear), 6.3 (plate girder shear), 6.4 (transverse stiffeners) and 6.5 (flexure-shear interaction); phi_b = 0.85 at 5.1.2 and 6.2; phi_t = 0.85 for yielding and 0.70 for fracture at 3.1.1 | 5-7, 6-4, 6-5, 6-6, 3-1 | Verified (primary). The tree's PHI_SHEAR now carries 0.85. phi_c = 0.80 has NOT been read from the print and its comment says so |

The tree refuses a slender section instead of computing it. With 2.3.1's limits in place, a section
whose flange is above lambda_r needs 5.1.3.3 (Eq 5.18 and Eq 5.19) and one whose web is above
lambda_r needs 6.2, and neither clause is implemented. checkBeamMoment, designBeam and
checkColumnCombined therefore return a refusal that names the missing clause in Arabic and English,
the classification still reports the class beside it, and localBucklingMn throws if a caller reaches
it anyway. The codes lane's Rpg row (6.2) and flange local-buckling row (5.1.3.3) lift the two
refusals.

## ECP 205 LRFD: slender sections, §5.1.3.3 and §6.2 (read 2026-12-19)

Read off the page images of the ECP 205 LRFD 2008 first-edition scan (269 pp, image-only), rendered
at 220 dpi; the scan is sha256 3e7d61d2395db086223e80c1fe9aa7f6f128c4cae1002403259154af750b4247.

| ID | Clause / value | Source | Status |
|---|---|---|---|
| ECP205-5133 | 5.1.3.3 Slender Sections with (λ > λr): Mn governed by web or flange local buckling or lateral-torsional buckling, whichever is smaller. For flange local buckling where λ ≤ 30, Mn is the smaller of (a) Eq 5.18 Mn = C' Sx/λ² with C' = 817 rolled and 470 welded, and (b) Eq 5.11 on the gross section with Cb = 1; alternatively, for other sections with λ ≤ 30, the smaller of Eq 5.12 on the gross section with Cb = 1 and Eq 5.19 Mn = FL Seff. For web local buckling, Chapter 6; for flange local buckling with λ > 30, Chapter 13 | 5-6 | Verified (primary). The engine refuses these sections and now names the clause and the case; no strength is computed yet |
| ECP205-62 | 6.2 Design flexural strength of plate girders with slender webs: φb Mn with φb = 0.85, Mn the lower of tension-flange yield Eq 6.5 (Sxt Re Fyt) and compression-flange buckling Eq 6.6 (Sxc R_PG Re Fcr), Re from Eq 6.7, R_PG = 1 − ar/(1200 + 300 ar)(hc/tw − 222/sqrt(Fcr)) ≤ 1.0 (Eq 6.8); Fcr from λ, λp, λr per Eq 6.9/6.10 | 6-2 | Verified (primary). R_PG is Eq 6.8 with Fcr, not the AISC F5-6 form the engine's webRpg carries |

## ECP 205 LRFD: flexural strength, §5.1.3 (read 2026-12-19)

Read off the page images of the ECP 205 LRFD 2008 first-edition scan (269 pp, image-only, no text
layer), rendered at 220 to 500 dpi, not from an OCR layer. Page labels are the printed ones.

| ID | Clause / value | Source | Status |
|---|---|---|---|
| ECP205-513 | 5.1.3 Nominal Flexural Strength for Members, printed 5-2 to 5-6: 5.1.3.1 compact (λ ≤ λp) Mn = Mp (5.3) with Mp = Fy Z ≤ 1.5 My; 5.1.3.2 noncompact (λp < λ ≤ λr); 5.1.3.3 slender (λ > λr); 5.1.2 φb = 0.85 | 5-2, 5-5, 5-6 | Verified (primary) |
| ECP205-Eq516 | 5.1.3.2: Lb ≤ L'p gives Mn = Mp (5.15), Mn = [Mp − (Mp − Mr)(λ − λp)/(λr − λp)] ≤ Mp (5.16), L'p = Lp + (Lr − Lp)(Mp − Mn)/(Mp − Mr) (5.17); λ is the maximum of the flange and web ratios, λp and λr the matching limits, and "Mn shall be computed for both limiting width-thickness ratio for flange and for depth-thickness ratio for web whichever gives smaller value for Mn". L'p < Lb ≤ Lr: smaller of 5.6 and 5.15. Lb > Lr: 5.11 | 5-5 | Verified (primary). The engine takes Mn = min(5.16 flange, 5.16 web, 5.6/5.11 over Lb): at Lb ≤ L'p that is the 5.16 value, not Mp, because 5.16 is printed in the same block with its ≤ Mp cap and taking Mp there would step down to 5.6 at L'p; the min is continuous where the print's L'p is |
| ECP205-Eq57 | Mr = FL Sx for doubly symmetric I-shapes and channels about the major axis, FL = 0.75 Fyf for rolled sections, smaller of 0.60(Fyf or Fyw) for built-up; Lr = 1380 Af/(d FL) × sqrt((1/2)(1 + sqrt(1 + (2 X FL)^2))) (5.7); X = (0.104 rT d/Af)^2 (5.8); rT = radius of gyration about the minor axis of the compression flange plus one sixth of the web area; Af = compression flange area; d = total depth | 5-3 | Verified (primary). The halving is inside the outer root; with it Mcr(Lr) from Eq 5.12 reproduces Mr to the print's rounding on every section tested, without it Lr reads about a third long |
| ECP205-Eq510 | Mr = Fyf Sx (5.10) belongs to solid rectangular bars and box sections, with Lr = 4200 ry sqrt(JA)/Mr (5.9) | 5-4 | Verified (primary). Not the I-shape Mr |
| ECP205-Eq512 | Lb > Lr: Mn = Cb Mcr ≤ Mp (5.11); Mcr = Sx sqrt((1380 Af/(d Lb))^2 + (20700/((Lb/rT)^2))^2) ≤ Mp (5.12) for doubly symmetric I-shapes and channels; 4200 sqrt(JA)/(Lb/ry) (5.13) for boxes | 5-4 | Verified (primary) |
| ECP205-Eq56 | Lp = 80 ry/sqrt(Fyf) (5.4) for I-shapes and channels; 273 ry sqrt(JA)/Mp (5.5) for solid rectangles and boxes; Lp < Lb ≤ Lr: Mn = [Mp − (Mp − Mr)(Lb − Lp)/(Lr − Lp)] Cb ≤ Mp (5.6) | 5-3 | Verified (primary) |

## Bent-up (cranked) bars, ECP 203-2025 chapter 4

Read on the scan at native pixels on 2026-12-21: the content raster of each page is the 1-bit stencil, and the
folio at the bottom right is what fixes the page number (PDF page = printed page + 80 in this scan). The folios
live here and nowhere in the source.

| ID | Clause / value | Page | Status |
|---|---|---|---|
| ECP-BB1 | 4-2-5-3-1 item a: at least one third of the positive-moment reinforcement extends into the support in simply supported and in continuous elements, and the distance between the support axis and the end of the bar is not less than 150 mm | 4-56 | Verified (primary). The third is implemented in `BeamBentUpBars` (`straightMin = max(ceil(n/3), 2)`); the 150 mm is not checked. The head on this page carries the same title as 4-2-5-3 under the sub-number, so the same rule prints twice in the section: 4-2-5-3 item a on 4-54 and 4-2-5-3-1 item a here. Read digit by digit at native magnification (٤-٢-٥-٣-١); the block has five groups, and a four-group read of it is what produced the 4-2-5-4 that was reported elsewhere |
| ECP-BB2 | 4-2-5-3 item a: a bar stopped where it is no longer needed continues at least the larger of (0.3 d + 10 db) and d past that point, measured from the moment distribution before redistribution; figure (4-25); and the same item requires it to run at least (ld + 0.30 d) from the critical section at which its stress is greatest | 4-54 | Verified (primary), the two limbs read verbatim off the page image. Implemented as `ext = max(d, 0.3 d + 10 db)`; the (ld + 0.30 d) extension is not computed |
| ECP-BB3 | Figure (4-25): the crank detail. The bar shifts 0.3 d along the axis as it rises, the horizontal top leg is at least (0.7 d or 10 db) or L/20, the bar end lies at least (ld + 0.3 d) past the point where it was no longer needed, and the straight part left is marked As+ve/3 | 4-55 | Verified (primary). The shift and the third are implemented; the top leg is not computed |
| ECP-BB4 | 4-2-2-1-4 item a-2: a longitudinal bar bent up at an angle not less than 30 degrees to the axis (with inclined stirrups or with stirrups perpendicular to the axis plane). The clause prints a floor and no ceiling; Eq 4-35, 4-37 and 4-38 carry the angle as an input (sin a + cos a) | 4-21 | Verified (primary). The 30-degree floor is enforced as an input check |
| ECP-BB5 | 4-2-5-2 item a: a bent-up bar is anchored over the development length in tension or in compression according to where the straight part after the incline sits, computed from 4-2-5-1 item b. Development length from Table (4-5) and Table (4-6), Eq 4-66 above fy 500, x0.75 for a hooked bar | 4-53 | Verified (primary) |
| ECP-BB6 | No distance from the support and no fraction of the clear span is printed for a bent-up bar, in 4-2-2-1-4, 4-2-2-1-5, 4-2-2-1-6, 4-2-5-1, 4-2-5-2, 4-2-5-3 or 4-2-5-3-1 | 4-21, 4-52 to 4-57 | Verified (primary) by reading the section: what the print gives is the flexural cut-off of ECP-BB2 and the geometry of ECP-BB3. A bend point is a designer's choice |
| ECP-BB7 | 4-2-2-1-6: the horizontal distance between vertical stirrups is not more than 200 mm along the member axis (item و in this log's shear rows above; the comment on `ECPBeam.getMaxShearSpacing()` cites item أ for the same 200 mm, which is that comment's to settle) | 4-23 | Verified (primary) for the clause number: the head of 4-2-2-1-6 prints on printed 4-23, read digit by digit (٦-١-٢-٢-٤). This is the 200 mm that `ECPBeam.getMaxShearSpacing()` returns |

## Footing minimum steel, ECP 203-2025 6-7-1 (read 2026-12-26)

Folio 6-69, scan page 260, read at 150 dpi. 6-7-1 carries five items for footings: item 1 the plan area from the
loads, item 2 the minimum flexural steel, item 3 the shrinkage and temperature steel, item 4 punching in caps,
item 5 the thickness floors. Only item 2 is applied by the engines.

| ID | Clause / value | Page | Status |
|---|---|---|---|
| ECP-FM1 | 6-7-1 item 2: minimum steel in a footing is 0.25 % of the concrete section for mild steel, and for high-grade deformed bars 0.15 % of the section at fcu <= 30, 0.18 % at fcu >= 40, interpolated between, and not less than five 12 mm bars per metre; for strip footings eight 10 mm bars per metre may be used instead of the five | 6-69 | Verified (primary). Implemented in `ECP2025FootingRules.minSteelMm2` and named on the row the user reads: the flexure row says "minimum governs" and the clause when the minimum, and not bending, set the required area |
| ECP-FM2 | 6-7-1 item 3: shrinkage and temperature steel is 0.10 % of the concrete section and not less than 20 % of the main reinforcement, for steel perpendicular to the tension steel and at its level | 6-69 | **Not implemented, and not non-governing by construction.** The 0.10 % arm is below item 2's own floor wherever item 2 binds (0.15-0.25 % of the section), so that arm can never govern. The 20 % arm is not covered by item 2 at all: 20 % of the main steel equals item 2's floor exactly when the main steel ratio reaches five times that floor - 0.75 % for 400-grade (5 x 0.0015) and 1.25 % for mild (5 x 0.0025) - and above those ratios the 20 % arm takes over the perpendicular direction, which no floor in the engines sees. The app's footings sit at roughly 0.15-0.35 % main steel, well under 0.75 %, which is why the arm does not govern today. Enforcing it would raise a bar on a section above the crossover and so needs its own row and its own approval; this row exists so that "not implemented" is not read as "safe forever" |

Crossover arithmetic, this log's own and not the print's: item 2's ratio floor is rho_2 = 0.0015 for 400-grade, so
0.20 rho_main >= rho_2 when rho_main >= 0.0075. For mild steel rho_2 = 0.0025 and the crossover is 0.0125, which a
singly reinforced section cannot reach, so there the 20 % arm is unreachable. The governing quantity is the ratio in
the direction carrying the main steel, which the engines report as the flexure utilisation, not the total steel.

## ACI 318-14 9.4.3 - the beam shear permission, and why a footing strip cannot use it (read 2026-12-27)

Read by the main lane from the ACI 318-14 text; recorded here so the footing pages can be checked against it.

| ID | Clause / value | Page | Status |
|---|---|---|---|
| ACI-9431 | 9.4.3.1: for beams built integrally with supports, Vu at the support shall be permitted to be calculated at the face of support | - | Verified (primary). The permission is for a beam's support section |
| ACI-9432 | 9.4.3.2: sections between the face of support and a critical section at d from the face, for nonprestressed beams, shall be permitted to be designed for Vu at that critical section only if (a) the support reaction, in the direction of the applied shear, introduces compression into the end region of the beam, (b) loads are applied at or near the top surface of the beam, and (c) no concentrated load occurs between the face of support and the critical section | - | Verified (primary). It is a permission with three conditions, not a rule that the critical section is at d |
| ACI-1327 | 13.2.7.1 and Table 13.2.7.1: Mu in a footing is taken at the critical section at the face of the column, pedestal or wall (halfway between the face and the steel base plate edge for a base plate; halfway between centre and face for a masonry wall). 13.2.7.2: the location of the critical section for factored shear, in accordance with 7.4.3 and 8.4.3 for one-way shear or 8.4.4.1 for two-way shear, is measured from that location. R13.2.7.2 states the critical section for shear is measured from the face of the supported member | 13-2, 13-3 | Verified (primary). This is the footing's own route to the shear section: the face of the column, then the distance from Chapter 8 |
| ACI-843 | 8.4.3.1: for slabs built integrally with supports, Vu at the support may be calculated at the face of support. 8.4.3.2: sections between the face of support and a critical section at d from the face, for nonprestressed slabs, may be designed for Vu at that section if (a) the support reaction in the direction of the applied shear introduces compression into the end regions, (b) the loads are applied at or near the top surface, and (c) no concentrated load occurs between the face and the section | 8-9, 8-10 | Verified (primary). Same permission structure as 9.4.3.2, in the slab chapter that 13.2.7.2 defers to |
| ACI-9433 | A footing strip's one-way shear at d rests on 13.2.7.2 read with 8.4.3, not on 9.4.3.2, which is the beam chapter. Conditions 8.4.3.2(a) and (b) are written for a slab loaded on its top surface with its support beneath it; a footing is that member inverted, so read in its own frame the soil reaction is the load on the face it is applied to and the column is the support, and both conditions hold. That is a reading of the clause, not a sentence in it | 8-10, 13-2 | Verified (primary) as to the clause text; the orientation reading is this log's inference and is not printed. The ACI strip footing note cites 13.2.7.2 for where the section is measured from and states the distance as the app's, claiming no clause for the distance itself. If the reading is refused, the demand moves to the face and every strip footing shear number moves with it - a design change, its own row. The SBC branch of the same note still cites SBC 304 9.4.3.2 and is the SBC lane's row. **The two members keep different answers and must not be unified.** A footing reads 13.2.7.2 with 8.4.3 in its own frame and takes the section at d; a beam reads 9.4.3.2 directly, its three conditions are about the beam it sits in, and a page that collects nothing about the support takes the face under 9.4.3.1. A later reader who "makes them consistent" moves one of the two the wrong way |
