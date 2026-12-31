package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.RebarSubsets

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطات حسب الكود السعودي SBC 304
 * يعتمد على ACI 318 مع تعديلات سعودية محددة
 *
 * المراجع:
 * - SBC 304 البند 8 (البلاطات)
 * - SBC 304 Table 7.6.1.1 (الحد الأدنى للتسليح)
 */
class SBCSlab : SlabDesign {

    companion object {
        private const val PHI_FLEXURE = 0.90
        private const val PHI_SHEAR = 0.75
        private const val MIN_REIN_RATIO = 0.0018  // SBC 304 Table 7.6.1.1 at fy=420
        private const val DEFAULT_FY = 420.0  // MPa — Grade 60 السعودي
    }

    override fun designOneWaySlab(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        clearSpan: Double,
        designMoment: Double,
        designShear: Double,
        loadCombination: LoadCombination
    ): SlabDesignResult {
        // ── InputGuard (ADR-010) — SBC 304 البند 8 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("clearSpan", clearSpan)
        InputGuard.nonNegative("designMoment", designMoment)
        InputGuard.nonNegative("designShear", designShear)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // SBC 304 / ACI 318: f'c = 0.8 × fcu (تحويل مكعب لأسطوانة)
        val fc_prime = 0.8 * fcu
        val effectiveDepth = slabThickness - getMinCover() - 6.0
        val b = 1000.0

        // 1. طريقة Rn-ρ
        val Mu = designMoment * 1e6
        val Rn = Mu / (PHI_FLEXURE * b * effectiveDepth * effectiveDepth)

        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fc_prime)
        val rho = if (discriminant > 0) {
            (0.85 * fc_prime / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnings.add("SBC: Compression failure - increase depth")
            0.025
        }

        // الحد الأدنى للتسليح — SBC 304 Table 7.6.1.1: نسبة من المساحة الكلية Ag = b×h
        // fy < 420: 0.0020Ag — fy >= 420: الأكبر من 0.0018×420/fy و 0.0014 من Ag
        val rhoMinTable = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val rhoFinal = rho.coerceIn(0.0, 0.025)
        val asFlexural = rhoFinal * b * effectiveDepth
        val asRequired = max(asFlexural, rhoMinTable * b * slabThickness)

        // 2. اختيار القضبان
        val availableBars = RebarSubsets.SBC_SLAB_BARS.diameters
        val barDiameter = availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            val spacing = area * 1000.0 / asRequired
            spacing in 100.0..450.0
        } ?: 12.0

        val barArea = PI * barDiameter * barDiameter / 4.0
        val nominalSpacing = barArea * 1000.0 / asRequired
        val maxSpacing = minOf(3.0 * slabThickness, 450.0, getMaxBarSpacing())
        val finalSpacing = nominalSpacing.coerceIn(100.0, maxSpacing)
        val asProvided = barArea * 1000.0 / finalSpacing

        // 3. فحص القص (SBC 304 = ACI 22.5.5.1)
        val Vc = 0.17 * sqrt(fc_prime) * b * effectiveDepth / 1000.0
        val isShearSafe = designShear <= PHI_SHEAR * Vc

        if (!isShearSafe) {
            warnings.add("SBC: Shear exceeds capacity - increase thickness")
        }

        val utilizationRatio = rhoFinal / rhoMinTable.coerceAtLeast(0.001)

        codeNotes.add(CodeReference.SBC.SLAB_ONE_WAY)
        codeNotes.add("SBC 304: One-Way Slab")
        codeNotes.add(String.format("fc'=%.0f MPa, d=%.0f mm", fc_prime, effectiveDepth))

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = asProvided,
            barDiameter = barDiameter,
            barSpacing = finalSpacing,
            minThickness = getMinSlabThickness(clearSpan, SupportCondition.SIMPLY_SUPPORTED),
            shearCapacity = Vc,
            isSafe = discriminant > 0 && isShearSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    override fun designTwoWaySlab(
        fcu: Double,
        fy: Double,
        slabThickness: Double,
        shortSpan: Double,
        longSpan: Double,
        supportConditions: SlabSupportConditions,
        totalLoad: Double,
        loadCombination: LoadCombination
    ): TwoWaySlabResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("shortSpan", shortSpan)
        InputGuard.positive("longSpan", longSpan)
        InputGuard.notNull("supportConditions", supportConditions)
        InputGuard.positive("totalLoad", totalLoad)
        InputGuard.notNull("loadCombination", loadCombination)

        val fc_prime = 0.8 * fcu
        val ly = longSpan / 1000.0
        val lx = shortSpan / 1000.0
        val m = lx / ly
        val q = totalLoad
        val edges = listOf(
            supportConditions.edgeA, supportConditions.edgeB,
            supportConditions.edgeC, supportConditions.edgeD
        )

        // B.2.2 in its own words: the method applies to slabs "supported on all four sides by walls or beams".
        // A FREE edge is not a supported side, so the method has nothing to say about that panel and the page
        // refuses rather than printing a coefficient that no printed table carries for it.
        require(edges.none { it == EdgeCondition.FREE }) {
            "SBC 304 Table B1 (Method 1) applies to slabs supported on all four sides by walls or beams " +
                "(B.2.2: \"supported on all four sides by walls or beams, in either case built monolithically with the slabs\"). " +
                "A panel with a free edge is outside that scope: design it as a Cantilever slab or as a One-Way slab / " +
                "جدول B1 (الطريقة 1) للبلاطات المستندة على أربعة أطراف: استخدم بلاطة كابولي أو بلاطة باتجاه واحد"
        }
        // Table B1's lowest printed short/long ratio column is 0.5. Below that the table prints no coefficients
        // (B.2.3.3 only re-divides the strips), so the page refuses instead of reading a column that is not there.
        require(m >= SbcTableB1.LOWEST_M - 1e-9) {
            "SBC 304 Table B1 prints short/long ratios from 1.0 down to 0.5; m = %.3f is below the lowest printed column, " +
                "so no coefficient is read. Design the panel as a One-Way slab across the short span / " +
                "نسبة البحر القصير إلى الطويل %.3f أقل من أدنى عمود في جدول B1 (0.5): استخدم بلاطة باتجاه واحد".format(m, m)
        }

        // B.2.2 also fixes the case: the table's cases are the number of discontinuous edges. On this page an edge
        // is either continuous (continuous/fixed) or discontinuous (simply supported); nothing else is entered.
        val discontinuous = edges.count { it == EdgeCondition.SIMPLY_SUPPORTED }
        val caseNumber = discontinuous + 1
        val column = SbcTableB1.columnFor(m)
        val co = SbcTableB1.coefficients(caseNumber, column)
        // B.2.1 defines S for the SHORT span, and B.2.5's formula uses S in both directions: the table's long-span
        // column is read at the same S, not at the long span.
        val s = lx
        val wS2 = q * s * s

        val midPosShort = co.posShort * wS2
        val midNegShort = co.negContShort?.times(wS2) ?: co.negDiscShort?.times(wS2)
        val midPosLong = co.posLong * wS2
        val midNegLong = co.negContLong?.times(wS2) ?: co.negDiscLong?.times(wS2)
        // B.2.5.1: "the average moments per meter of width in the column strip shall be two-thirds of the
        // corresponding moments in the middle strip".
        val colPosShort = 2.0 / 3.0 * midPosShort
        val colNegShort = midNegShort?.let { 2.0 / 3.0 * it }
        val colPosLong = 2.0 / 3.0 * midPosLong
        val colNegLong = midNegLong?.let { 2.0 / 3.0 * it }

        val shortRes = designOneWaySlab(fcu, fy, slabThickness, shortSpan, midPosShort, q * lx / 2.0, loadCombination)
        val longRes = designOneWaySlab(fcu, fy, slabThickness, longSpan, midPosLong, q * lx / 2.0, loadCombination)
        val shortTop = midNegShort?.let { designOneWaySlab(fcu, fy, slabThickness, shortSpan, it, 0.0, loadCombination) }
        val longTop = midNegLong?.let { designOneWaySlab(fcu, fy, slabThickness, longSpan, it, 0.0, loadCombination) }
        val colPosShortRes = designOneWaySlab(fcu, fy, slabThickness, shortSpan, colPosShort, 0.0, loadCombination)
        val colPosLongRes = designOneWaySlab(fcu, fy, slabThickness, longSpan, colPosLong, 0.0, loadCombination)

        val notes = mutableListOf<String>()
        notes.add(
            "SBC 304 Appendix B Method 1 (B.2), read from TABLE B1: M = C w S^2 for the middle strip " +
                "(B.2.5), column strip = two-thirds of the middle strip (B.2.5.1)."
        )
        notes.add(
            ("Case %d (%s): %d of the four edges is simply supported and therefore discontinuous, %d continuous. " +
                "m = lx/ly = %.0f/%.0f = %.3f, read at the printed column m = %.1f%s.").format(
                    caseNumber, SbcTableB1.caseName(caseNumber), discontinuous, 4 - discontinuous,
                    lx, ly, m, column,
                    if (column < m - 1e-9) " (the table prints no interpolation rule, so the next lower printed column is used)" else ""
                )
        )
        notes.add(
            ("S = %.3f m, the entered short span. B.2.1 defines S as the centre-to-centre distance between supports " +
                "or the clear span plus twice the slab thickness, whichever is the smaller; this page's span field is " +
                "not marked as either and carries no bearing width, so the entered value is used and which of the " +
                "two it is remains open. w = %.3f kN/m2.").format(s, q)
        )
        notes.add(
            ("Short span: C+ = %.3f, C- = %s (Table B1, case %d, m = %.1f); middle-strip M+ = %.3f x %.3f x %.3f^2 = %.3f kN.m/m, " +
                "M- = %s; column strip M+ = %.3f, M- = %s kN.m/m (two-thirds, B.2.5.1).").format(
                    co.posShort, co.negTextShort(), caseNumber, column, co.posShort, q, s, midPosShort,
                    fmtMoment(midNegShort), colPosShort, fmtMoment(colNegShort)
                )
        )
        val longSpanNote = ("Long span: C+ = %.3f, C- = %s (Table B1, case %d, the single long-span column); middle-strip M+ = %.3f kN.m/m, " +
                "M- = %s; column strip M+ = %.3f, M- = %s kN.m/m. The long-span coefficients are read at the same S " +
                "(B.2.5), not at the long span.").format(
                    co.posLong, co.negTextLong(), caseNumber, midPosLong, fmtMoment(midNegLong),
                    colPosLong, fmtMoment(colNegLong)
                )
        notes.add(longSpanNote)
        notes.add(
            ("As,req: middle strip short %.0f mm2/m, column strip short %.0f mm2/m; middle strip long %.0f mm2/m, " +
                "column strip long %.0f mm2/m. The middle strip carries the larger moment at the same width, so it " +
                "governs the panel's steel and the column strip's spacing may not be wider than the middle strip's.").format(
                    shortRes.requiredReinforcement, colPosShortRes.requiredReinforcement,
                    longRes.requiredReinforcement, colPosLongRes.requiredReinforcement
                )
        )
        notes.add(
            "B.2.5.2 is not applied: where the negative moment on one side of a support is less than 80 per cent of " +
                "that on the other, two-thirds of the difference is distributed in proportion to the relative " +
                "stiffnesses of the slabs. This page enters one panel, so it holds neither the adjacent panel's " +
                "moment nor a relative stiffness, and the redistribution is not formed rather than assumed."
        )
        notes.add(
            "Two-way page method: this page applies Appendix B Method 1. The advanced design page applies direct " +
                "design 8.10 to the same panel, which is a different printed method; the two pages are not expected " +
                "to agree and each says which method it used."
        )

        val warnings = mutableListOf<String>()
        if (m < 1.0 && discontinuous == 0) {
            warnings.add(
                "Rectangular interior panel, m = %.3f: Table B1's short-span coefficients are read at m and the " +
                    "long-span column is one column for every m, which is the table as printed.".format(m)
            )
        }

        val momentCoefficients = MomentCoefficients(
            negativeShort = co.negContShort ?: co.negDiscShort ?: 0.0,
            positiveShort = co.posShort,
            negativeLong = co.negContLong ?: co.negDiscLong ?: 0.0,
            positiveLong = co.posLong
        )

        fun withNotes(r: SlabDesignResult, extra: List<String>) = r.copy(
            codeNotes = r.codeNotes + extra + CodeReference.SBC.SLAB_TWO_WAY,
            warnings = r.warnings + warnings
        )

        return TwoWaySlabResult(
            shortDirection = withNotes(shortRes, notes),
            longDirection = withNotes(longRes, listOf(longSpanNote)),
            momentCoefficients = momentCoefficients,
            isSafe = shortRes.isSafe && longRes.isSafe &&
                (shortTop?.isSafe ?: true) && (longTop?.isSafe ?: true),
            shortDirectionTop = shortTop?.let { withNotes(it, emptyList()) },
            longDirectionTop = longTop?.let { withNotes(it, emptyList()) },
            designedMomentShort = midPosShort,
            designedMomentLong = midPosLong,
            middleStripMomentShort = midPosShort,
            columnStripMomentShort = colPosShort,
            middleStripMomentLong = midPosLong,
            columnStripMomentLong = colPosLong,
            momentBasis = notes
        )
    }

    private fun fmtMoment(v: Double?): String = if (v == null) "none in this case" else "%.3f".format(v)

    override fun checkSlabThickness(
        span: Double,
        supportCondition: SupportCondition,
        fy: Double,
        providedThickness: Double,
        isTwoWay: Boolean
    ): ThicknessCheckResult {
        // ── InputGuard ──
        InputGuard.positive("span", span)
        InputGuard.notNull("supportCondition", supportCondition)
        InputGuard.positive("fy", fy)

        val minT = getMinSlabThickness(span, supportCondition)
        // SBC 304-CR-18 7.3.1.1.1 multiplies the table's expressions by (0.4 + fy/700). ECP 203-2025 Table 4-10
        // note ب DIVIDES its Ln/t values by the same factor, so the operation does not carry across the two codes.
        // Both are identical at fy 420, where the factor is 1.00 - the grade a test writer reaches for - so a test
        // at 420 proves nothing about the direction.
        // SBC 304 §7.3.1.1.1: لقيم fy غير 420 تُضرب قيم Table 7.3.1.1 في (0.4 + fy/700)
        val fyFactor = 0.4 + fy.coerceAtLeast(200.0) / 700.0
        val adjustedMin = minT * fyFactor

        InputGuard.positive("providedThickness", providedThickness)
        val met = providedThickness >= adjustedMin - 1e-9
        return ThicknessCheckResult(
            requiredThickness = adjustedMin,
            providedThickness = providedThickness,
            isSafe = met,
            // No deflection is computed here, so the field carries no value rather than a plausible one.
            deflectionRatio = Double.NaN,
            recommendation = if (met)
                String.format("SBC 304 minimum thickness (adjusted for fy=%.0f): %.0f mm provided against %.0f mm required", fy, providedThickness, adjustedMin)
            else
                String.format("SBC 304 minimum thickness (adjusted for fy=%.0f) is not met: %.0f mm provided against %.0f mm required. Deflection control is not satisfied; compute the deflection or thicken the slab", fy, providedThickness, adjustedMin)
        )
    }

    override fun getMinSlabThickness(span: Double, supportCondition: SupportCondition): Double {
        return when (supportCondition) {
            SupportCondition.SIMPLY_SUPPORTED -> span / 20.0
            // SBC 304-CR-2018 Table 7.3.1.1, one-way solid nonprestressed slabs as printed: one end continuous is l/24.
            // The row was missing and threw; a slab page can carry this value here (a code switch keeps the declared
            // condition), so the row exists rather than the exception.
            SupportCondition.ONE_END_CONTINUOUS -> span / 24.0
            SupportCondition.CONTINUOUS -> span / 28.0
            SupportCondition.CANTILEVER -> span / 10.0
        }
    }

    override fun getMinReinforcementRatio(): Double = MIN_REIN_RATIO
    override fun getMaxBarSpacing(): Double = 450.0
    override fun getMinCover(): Double = 20.0
}