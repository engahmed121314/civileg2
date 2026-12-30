package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.warnEn
import com.civileg.app.domain.calculations.warnFmt
import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.fsT
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.flatSlabCalculationSteps
import com.civileg.app.domain.calculations.base.FlatSlabDesign
import com.civileg.app.domain.calculations.base.FlatSlabDesign.MomentCoefficients
import com.civileg.app.domain.calculations.base.FlatSlabDesign.PunchingShearResult
import com.civileg.app.domain.calculations.base.FlatSlabDesign.ReinforcementDesign
import com.civileg.app.domain.calculations.base.FlatSlabDesign.DeflectionResult
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * ECP 203-2025 Flat Slab Design (empirical method, 6-2-5-5)
 *
 * Sources (ECP 203-2025, Arabic edition, printed page numbers):
 *  - Min. thickness: Table 6-3 (p.6-18); min. column size 6-2-5-2-b (p.6-18)
 *  - Strips: Fig 6-7, column strip = Lmin/4 each side of the column axis (p.6-24)
 *  - Total moment: Eq 6-18, M0 = (W L2 / 8)(L1 - 2D/3)^2 (p.6-24)
 *  - Distribution: Table 6-5 and Fig 6-9 (p.6-25)
 *  - Punching, concrete only: Eq 4-44, 4-46-a/b/c, cap 1.70 N/mm2, which binds only where 0.316 sqrt(fcu/gc) exceeds it, i.e. above fcu = 43.4 MPa (p.4-25 to 4-29)
 *  - Punching reinforcement: Eq 4-47-a/b/c, fy <= 350, h >= 250 mm (p.4-27 to 4-29)
 *  - Moment-transfer shear (simplified): Eq 6-25, beta = 1.15 / 1.30 / 1.50 (6-2-5-7-3); the 6-2-5-7-2 waiver is
 *    evaluated in EcpMomentTransferWaiver and stated on the page
 *  - Min. steel: 6-2-1-2-3 item 1: 0.6/fy and 0.25 % (mild) or 0.15-0.18 % (high grade) of Ac,
 *    through EcpMinSteel.ratioSlab
 *  - Max. bar spacing 200 mm: 6-2-1-3-4-a (p.6-9)
 *  - Flexure: K-method with Kmax from Table 4-1 (via ECPBeam.kMax), z <= 0.95 d (4-2-1-2-أ)
 *  - Deflection: section 4-3-1 (printed pp.4-60..4-66): always computed as a labelled estimate (effective inertia Eq 4-70,
 *    Mcr Eq 4-71, long-term Eq 4-73, limit L/250 Eq 4-74 with L the long span for flat slabs, p.4-64; live L/360 Eq 4-76),
 *    see estimateDeflection. Table 6-3 is a separate minimum thickness: 6-2-5-2-أ (p.6-18) requires the slab to meet
 *    4-3-1-1 AND the Table 6-3 value, so meeting Table 6-3 does not waive the calculation.
 * Not covered by this calculation (clause not read or not implemented): second
 * punching section outside a drop panel, column-head reinforcement (6-2-5-9),
 * equivalent-frame analysis, edge-beam panels, openings (6-2-5-10).
 */
class ECPFlatSlab : FlatSlabDesign {

    companion object {
        private const val GAMMA_C = 1.5      // ECP 203 §2-3-1
        private const val GAMMA_S = 1.15     // ECP 203 §2-3-1
        private const val EPSILON_CU = 0.003
        private const val ES = 200000.0      // MPa (steel modulus)
        private const val CONCRETE_UNIT_WEIGHT = 25.0  // kN/m3
        private const val STEEL_UNIT_WEIGHT = 7850.0  // kg/m3
        private const val ASSUMED_BAR_DIA = 12.0       // d = h - cover - 6 assumes phi12
        private const val STUD_FY_CAP = 350.0          // ECP 203: fy of shear steel <= 350
        private const val MAX_STUD_ROWS = 60           // stud-zone row cap; reaching it is reported, never silent

        /** ECP 203-2025 Table 6-3: rows fy 350/420/500/600/700; Ln/value.
         *  Columns: no drop (ext no edge beam, ext edge beam, interior), with drop (same). */
        private val TABLE_6_3 = listOf(
            350.0 to doubleArrayOf(32.0, 35.0, 35.0, 35.0, 38.0, 38.0),
            420.0 to doubleArrayOf(30.0, 33.0, 33.0, 33.0, 36.0, 36.0),
            500.0 to doubleArrayOf(28.0, 31.0, 31.0, 31.0, 34.0, 34.0),
            600.0 to doubleArrayOf(24.0, 26.0, 26.0, 26.0, 29.0, 29.0),
            700.0 to doubleArrayOf(20.0, 22.0, 22.0, 22.0, 24.0, 24.0)
        )

        /**
         * The Table 6-3 row this fy is read against: the highest tabulated fy not above the actual fy (conservative,
         * no interpolation), and the table's first row when the entered fy is below the table. One expression, so the
         * row the arithmetic applies and the row the note prints cannot part company.
         */
        private fun table63Selected(fy: Double) = TABLE_6_3.lastOrNull { it.first <= fy } ?: TABLE_6_3.first()

        /** Table 6-3 divisor for that row. */
        fun table63Divisor(fy: Double, exterior: Boolean, hasDrop: Boolean): Double {
            val col = (if (hasDrop) 3 else 0) + (if (exterior) 0 else 2)
            return table63Selected(fy).second[col]
        }

        /** The fy of the row [table63Divisor] reads, for the note that prints it. */
        fun table63RowFy(fy: Double): Double = table63Selected(fy).first

        /** The table's first row, the lowest fy it is printed for. */
        fun table63FirstRowFy(): Double = TABLE_6_3.first().first

        /** True when the entered fy is below the table's first row, so the row applied is not for this steel. */
        fun table63FyOutsideTable(fy: Double): Boolean = fy < table63FirstRowFy()

        /** Table 6-5 fractions of the total panel moment M0. */
        data class Table65(
            val colNegExt: Double, val colPos: Double, val colNegInt: Double,
            val midNegExt: Double, val midPos: Double, val midNegInt: Double
        )
        /** Interior bay (both supports interior). */
        val BAY_INTERIOR = Table65(0.45, 0.25, 0.45, 0.15, 0.15, 0.15)
        /** Exterior bay, type أ (no edge beam): ext-neg 0.25, pos 0.30, int-neg 0.50 of M0, per Table 6-5. */
        val BAY_EXTERIOR = Table65(0.25, 0.30, 0.50, 0.05, 0.20, 0.20)

        private fun env(a: Table65, b: Table65) = Table65(
            max(a.colNegExt, b.colNegExt), max(a.colPos, b.colPos), max(a.colNegInt, b.colNegInt),
            max(a.midNegExt, b.midNegExt), max(a.midPos, b.midPos), max(a.midNegInt, b.midNegInt)
        )

        /** Edge panel orientation is not an input: envelope of exterior and interior bay. Corner: exterior both ways. */
        fun table65For(panelType: PanelType): Table65 = when (panelType) {
            PanelType.INTERIOR -> BAY_INTERIOR
            PanelType.EDGE -> env(BAY_INTERIOR, BAY_EXTERIOR)
            PanelType.CORNER -> BAY_EXTERIOR
        }

        /** Eq 6-18: M0 = (W L2/8)(L1 - 2D/3)^2, W in kN/m2, lengths in m, result kN.m. */
        fun totalMomentEq618(w: Double, l1: Double, l2: Double, d: Double): Double {
            val e = l1 - 2.0 * d / 3.0
            return w * l2 / 8.0 * e * e
        }

        /** Eq 6-25 beta: 1.15 interior, 1.30 edge, 1.50 corner. */
        fun betaEq625(panelType: PanelType) = when (panelType) {
            PanelType.INTERIOR -> 1.15; PanelType.EDGE -> 1.30; PanelType.CORNER -> 1.50
        }
        /** Share of the panel load carried by the column: 1, 1/2, 1/4. */
        fun tributaryShare(panelType: PanelType) = when (panelType) {
            PanelType.INTERIOR -> 1.0; PanelType.EDGE -> 0.5; PanelType.CORNER -> 0.25
        }
    }

    // ══════════════════════════════════════════════════════════════
    // MAIN ENTRY POINT
    // ══════════════════════════════════════════════════════════════

    override fun design(input: FlatSlabInput): FlatSlabResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("lx", input.lx)
        InputGuard.positive("ly", input.ly)
        InputGuard.positive("slabThickness", input.slabThickness)
        // deadLoad is computed from self-weight, not an input field
        InputGuard.nonNegative("floorFinish", input.floorFinish)
        val deadLoad = CONCRETE_UNIT_WEIGHT * input.slabThickness / 1000.0 + input.floorFinish
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", input.liveLoad)
        InputGuard.notNull("designMethod", input.designMethod)

        val warnList = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()
        val safetyChecks = mutableListOf<SafetyCheckItem>()

        // 6-2-5 is flat slab design in the print; §6-5 is a different section. A reader who follows a wrong section number
        // finds another subject and stops trusting the citations that are right. Both languages sit in this one call.
        codeNotes.add(fsT("ECP 203 6-2-5: تصميم البلاطة المسطحة", "ECP 203 6-2-5: Flat Slab Design"))
        codeNotes.add(fsT("الطريقة: ${input.designMethod.displayNameArFor(DesignCode.ECP)}", "Method: ${input.designMethod.displayNameFor(DesignCode.ECP)}"))
        // What the method is, and the frame detailing it does not carry. Both languages in one constant so the report
        // and the sheet cannot drift, and so a reader learns the scope before reading a number.
        codeNotes.add(com.civileg.app.domain.calculations.FlatSlabMethodScope.text())
        codeNotes.add("γc = $GAMMA_C, γs = $GAMMA_S")

        // ── 1. Material checks ─────────────────────────────────────
        if (input.fcu < 20) warn(warnList, "ECP 203: يُوصى بأن تكون fcu ≥ 20 MPa للبلاطات المسطحة", "ECP 203: fcu ≥ 20 MPa recommended for flat slabs")
        if (input.fy < 240 || input.fy > 500) warn(warnList, "ECP 203: يجب أن تكون fy بين 240 و500 MPa", "ECP 203: fy should be 240–500 MPa")
        if (input.lx <= input.columnWidth || input.ly <= input.columnDepth) {
            return FlatSlabResult(
                isSafe = false, utilizationRatio = 2.0,
                // The geometry gate: nothing was compared to a limit, so the 2.0 is not a calculation. The check name
                // repeats the words the warning below already prints on this page.
                utilizationIsFailureMarker = true,
                utilizationMarkerCheck = fsT("بحور غير صالحة: عرض العمود أكبر من البحر", "Invalid spans — column wider than span"),
                utilizationBasis = fsT(
                    "لم يُجرَ أي حساب: بوابة هندسية (عرض العمود ≥ البحر) رفضت المدخلات",
                    "nothing was computed: the panel geometry gate (column as wide as the span) rejected the input"),
                totalDeadLoad = 0.0, totalFactoredLoad = 0.0,
                panelMomentX = 0.0, panelMomentY = 0.0,
                columnStripMomentPos = 0.0, columnStripMomentNeg = 0.0,
                middleStripMomentPos = 0.0, middleStripMomentNeg = 0.0,
                columnStripWidthX = 0.0, columnStripWidthY = 0.0,
                columnStripTopRebar = RebarResult(0, 0, 0, 0.0, 0.0, 0.0),
                columnStripBotRebar = RebarResult(0, 0, 0, 0.0, 0.0, 0.0),
                middleStripTopRebar = RebarResult(0, 0, 0, 0.0, 0.0, 0.0),
                middleStripBotRebar = RebarResult(0, 0, 0, 0.0, 0.0, 0.0),
                punchingShearOk = false, punchingShearVu = 0.0,
                punchingShearVc = 0.0, punchingPerimeter = 0.0,
                punchingReinforcement = null,
                dropRequired = false, dropThickness = 0.0, dropTaken = false,
                deflectionOk = false, deflection = 0.0, allowableDeflection = 0.0,
                concreteVolumePerPanel = 0.0, steelWeightPerPanel = 0.0,
                warnings = listOf(fsT("بحور غير صالحة: عرض العمود أكبر من البحر", "Invalid spans — column wider than span")),
                warningsEn = listOf("Invalid spans — column wider than span"),
                notAssessedReason = fsT(
                    String.format("الشكل الهندسي خارج ما تحسبه هذه الطريقة: عرض العمود X = %.0f مم مقابل بحر %.0f مم، وعمق العمود Y = %.0f مم مقابل بحر %.0f مم. لا يُنتج هذا المدخل تصميمًا ولا ترتيب حديد", input.columnWidth, input.lx, input.columnDepth, input.ly),
                    String.format("Panel geometry is outside what this method can design: column width X = %.0f mm against a span of %.0f mm, and column depth Y = %.0f mm against a span of %.0f mm. No design and no bar arrangement are produced for this input", input.columnWidth, input.lx, input.columnDepth, input.ly)),
                notAssessedReasonEn = String.format("Panel geometry is outside what this method can design: column width X = %.0f mm against a span of %.0f mm, and column depth Y = %.0f mm against a span of %.0f mm. No design and no bar arrangement are produced for this input", input.columnWidth, input.lx, input.columnDepth, input.ly),
                codeNotes = emptyList(), safetyChecks = emptyList()
            )
        }

        // ── 2. Dead load (self-weight + finishes) ───────────────────
        val selfWeight = input.slabThickness / 1000.0 * CONCRETE_UNIT_WEIGHT  // kN/m2
        val totalDeadLoad = selfWeight + input.floorFinish
        codeNotes.add(String.format(
            "Self-weight = %.0f/1000 × %.0f = %.2f kN/m²",
            input.slabThickness, CONCRETE_UNIT_WEIGHT, selfWeight
        ))
        // The 25 kN/m3 is the app's, not a value read out of this code: a bounded walk of the materials and general
        // chapters of the print did not locate a unit-weight table, and this print numbers pages by section rather
        // than by chapter, so no offset can be derived and the walk cannot be bounded. The ACI and SBC pages already
        // say the same in words; saying it on one code and not the other is the defect.
        codeNotes.add(fsT(
            "الوزن النوعي للخرسانة المسلحة 25 kN/m3 قيمة التطبيق: لم يوجد جدول أوزان نوعية في نسختنا من الكود في مسح محدود لفصلي المواد والاعتبارات العامة، ولا يمكن استنتاج إزاحة صفحات لأن الترقيم بالفصول الفرعية لا بالفصول. لم تُنسب القيمة إلى الكود",
            "The reinforced concrete unit weight of 25 kN/m3 is the app's value: a bounded walk of the materials and general chapters of the print we hold did not locate a unit-weight table, and this print numbers pages by section rather than by chapter, so no offset can be derived and the walk cannot be bounded. The value is not attributed to the code"
        ))
        codeNotes.add(String.format(
            "Total DL = %.2f + %.2f = %.2f kN/m²",
            selfWeight, input.floorFinish, totalDeadLoad
        ))

        // ── 3. Factored load: Wu = 1.4×DL + 1.6×LL ─────────────────
        val wu = getFactoredLoad(totalDeadLoad, input.liveLoad)
        codeNotes.add(String.format(
            "Wu = 1.4×%.2f + 1.6×%.2f = %.2f kN/m²",
            totalDeadLoad, input.liveLoad, wu
        ))

        // ── 4. Spans, strips, applicability (ECP 203-2025 6-2-5-5-a, Fig 6-7) ─────
        val lxM = input.lx / 1000.0
        val lyM = input.ly / 1000.0
        val lnX = input.lx - input.columnWidth   // mm, clear span (reporting / min. thickness)
        val lnY = input.ly - input.columnDepth   // mm
        val lMin = min(input.lx, input.ly)
        val lMax = max(input.lx, input.ly)
        codeNotes.add(String.format(fsT("البحور الصافية: lnX = %.0f mm, lnY = %.0f mm", "Clear spans: lnX = %.0f mm, lnY = %.0f mm"), lnX, lnY))

        var applicable = true
        val notApplicableReasons = mutableListOf<String>()
        val notApplicableReasonsEn = mutableListOf<String>()
        if (lMax / lMin > 1.3) {
            applicable = false
            notApplicableReasons.add(fsT("نسبة الأبعاد > 1.3", "aspect ratio > 1.3"))
            notApplicableReasonsEn.add("aspect ratio > 1.3")
            warnFmt(warnList, "الطريقة التجريبية غير قابلة للتطبيق: نسبة الأبعاد %.2f > 1.3 (ECP 203 6-2-5-5-a). لا تُحسب العزوم بهذه الطريقة.", "Empirical method not applicable: aspect ratio %.2f > 1.3 (ECP 203 6-2-5-5-a). Moments are not computed by this method.", lMax / lMin)
        }
        if (input.liveLoad > 2.0 * totalDeadLoad) {
            applicable = false
            notApplicableReasons.add(fsT("الحمل الحي > 2 × الحمل الميت", "live load > 2 x dead load"))
            notApplicableReasonsEn.add("live load > 2 x dead load")
            warn(warnList, "الطريقة التجريبية غير قابلة للتطبيق: الحمل الحي > 2 × الحمل الميت (\u200e6-2-5-5-a\u200e).", "Empirical method not applicable: live load > 2 x dead load (6-2-5-5-a).")
        }
        codeNotes.add(fsT("تتطلب قابلية التطبيق أيضًا ٣ صفوف من الألواح على الأقل وبحورًا متجاورة لا تختلف عن 10 % (\u200e6-2-5-5-a\u200e)؛ ليست مدخلًا، وتُفترض محققة من المستخدم", "Applicability also needs >= 3 rows of panels and adjacent spans within 10 % (6-2-5-5-a); not an input, assumed by the user"))
        if (input.designMethod == DesignMethod.EFM) {
            warn(warnList, "طريقة الإطار المكافئ (Table 6-4) غير مُنفَّذة: النتائج بالطريقة التجريبية (\u200e6-2-5-5\u200e).", "Equivalent-frame method (Table 6-4) is not implemented: results use the empirical method (6-2-5-5).")
        }
        if (input.panelType == PanelType.EDGE) {
            codeNotes.add(fsT("لوح طرفي: اتجاه اللوح ليس مدخلًا، لذلك تؤخذ الحصة الأكبر من Table 6-5 بين البحر الخارجي والبحر الداخلي عند كل موضع (غلاف)؛ بلا كمرة حافة (النوع a)", "Edge panel: orientation is not an input, so the larger of exterior-bay and interior-bay Table 6-5 shares is used per location (envelope); no edge beam assumed (type a)"))
        }
        // Minimum column dimension, 6-2-5-2-b
        val hStoryMm = input.storyHeight * 1000.0
        val minColX = max(max(input.lx / 20.0, hStoryMm / 15.0), 300.0)
        val minColY = max(max(input.ly / 20.0, hStoryMm / 15.0), 300.0)
        if (input.columnWidth < minColX || input.columnDepth < minColY) {
            warnFmt(warnList, "العمود أصغر من الحد الأدنى في ECP 203 6-2-5-2-b (الأكبر من L/20 وH/15 و300 mm): المطلوب %.0f x %.0f mm، والموجود %.0f x %.0f mm", "Column below ECP 203 6-2-5-2-b minimum (max of L/20, H/15, 300 mm): need %.0f x %.0f mm, have %.0f x %.0f mm", minColX, minColY, input.columnWidth, input.columnDepth)
        }

        // ── 5. Effective depths (phi12 assumed, as before) ────────────
        val dSlab = input.slabThickness - input.clearCover - ASSUMED_BAR_DIA / 2.0
        // 6-2-5-2-d, : the drop extends from the column centre lines not less than one-sixth of the LARGER
        // of the two bays in that direction, capped at one quarter of the smaller span. The minimum is measured against
        // the larger adjacent bay and the cap against the smaller span, so the two are deliberately different spans
        // here and must not be collapsed into one. This page holds one span per direction and has no input for the
        // adjacent bay, so it cannot evaluate the print's "larger of the two" for an unequal pair: it keeps the entered
        // span for the arithmetic and does not claim the drop meets the clause, saying why.
        val dropProjectionOk = input.dropThickness >= input.slabThickness / 4.0
        val dropExtentOk = input.dropSizeX >= input.lx / 3.0 && input.dropSizeY >= input.ly / 3.0 &&
            input.dropSizeX <= lMin / 2.0 + 1e-6 && input.dropSizeY <= lMin / 2.0 + 1e-6
        val dropOk = input.dropThickness > 0 && dropProjectionOk && dropExtentOk
        if (input.dropThickness > 0 && !dropProjectionOk) {
            warnFmt(warnList, "بروز السقوط أسفل البلاطة %.0f مم أقل من t/4 = %.0f مم المطلوبة في \u200e6-2-5-2-d\u200e، فلا يمكن احتساب السقوط في تخفيض السماكة أو تخفيض تسليح العزوم السالبة، وتُفحص البلاطة بدونه. يُهمَل السقوط في الانحناء.", "The drop projects %.0f mm below the slab, less than the t/4 = %.0f mm of \u200e6-2-5-2-d\u200e, so it cannot be counted towards the thickness or negative-steel reduction and the slab is checked without it. Drop is ignored for flexure.", input.dropThickness, input.slabThickness / 4.0)
        }
        if (input.dropThickness > 0 && !dropExtentOk) {
            warn(warnList, "امتداد السقوط لا يحقق \u200e6-2-5-2-d\u200e: الامتداد >= L/6 من محور العمود في كل اتجاه و<= L/4 من البحر الأصغر، فلا يمكن احتساب السقوط في تخفيض السماكة أو تخفيض تسليح العزوم السالبة، وتُفحص البلاطة بدونه. يُهمَل السقوط في الانحناء.", "The drop's extent does not meet \u200e6-2-5-2-d\u200e: extent >= L/6 from the column centre line each way and <= L/4 of the smaller span, so it cannot be counted towards the thickness or negative-steel reduction and the slab is checked without it. Drop is ignored for flexure.")
        }
        if (dropOk) {
            codeNotes.add(fsT("\u200e6-2-5-2-d\u200e يقيس الامتداد من محور العمود بسدس البحر الأكبر من الباكيتين في نفس الاتجاه، والصفحة تحمل بحراً واحداً لكل اتجاه ولا تُدخل البحر المجاور، فالسقوط محسوب على البحر المُدخل ولا يُدَّعى أنه يحقق البند على باكيتين غير متساويتين", "6-2-5-2-d measures the extent from the column centre line at one-sixth of the LARGER of the two bays in that direction; this page holds one span per direction and no adjacent bay, so the drop is sized on the entered span and is not claimed to meet the clause where the two bays are unequal"))
        }
        val dNeg = if (dropOk) dSlab + input.dropThickness else dSlab
        val dPos = dSlab
        codeNotes.add(String.format(fsT("d (الموجب) = %.0f mm، d (السالب لشريط العمود) = %.0f mm", "d (positive) = %.0f mm, d (negative column strip) = %.0f mm"), dPos, dNeg))

        // ── 6. Total moments, Eq 6-18 ─────────────────────────────
        val m0X = totalMomentEq618(wu, lxM, lyM, input.columnWidth / 1000.0)
        val m0Y = totalMomentEq618(wu, lyM, lxM, input.columnDepth / 1000.0)
        codeNotes.add(String.format("M0X = (%.2f x %.2f / 8)(%.2f - 2x%.2f/3)^2 = %.1f kN.m (Eq 6-18)", wu, lyM, lxM, input.columnWidth / 1000.0, m0X))
        codeNotes.add(String.format("M0Y = (%.2f x %.2f / 8)(%.2f - 2x%.2f/3)^2 = %.1f kN.m (Eq 6-18)", wu, lxM, lyM, input.columnDepth / 1000.0, m0Y))
        val t65 = table65For(input.panelType)
        codeNotes.add(String.format(
            fsT("حصص M0 من Table 6-5: شريط العمود سالب خارجي %.2f، موجب %.2f، سالب داخلي %.2f؛ الشريط الأوسط سالب خارجي %.2f، موجب %.2f، سالب داخلي %.2f", "Table 6-5 shares of M0: col strip -ext %.2f, +%.2f, -int %.2f; mid strip -ext %.2f, +%.2f, -int %.2f"),
            t65.colNegExt, t65.colPos, t65.colNegInt, t65.midNegExt, t65.midPos, t65.midNegInt))

        // ── 7. Strip widths: column strip = Lmin/4 each side (Fig 6-7) ───
        // Fig 6-7-a (no drop): Lmin/4 each side, width Lmin/2. Fig 6-7-b (valid drop panel): the column strip is the drop width,
        // so the strip of X bars (spread across Y) is dropSizeY wide and the strip of Y bars is dropSizeX wide.
        val colStripWidthX = if (dropOk) input.dropSizeY else lMin / 2.0
        val colStripWidthY = if (dropOk) input.dropSizeX else lMin / 2.0
        val midStripWidthX = input.ly - colStripWidthX   // strips for the X-direction span, width measured along Y
        val midStripWidthY = input.lx - colStripWidthY
        codeNotes.add(String.format(fsT("شريط العمود X = %.0f mm وY = %.0f mm؛ الشريط الأوسط في اتجاه X = %.0f mm، في اتجاه Y = %.0f mm (%s)", "Column strip X = %.0f mm, Y = %.0f mm; middle strip X-dir = %.0f mm, Y-dir = %.0f mm (%s)"), colStripWidthX, colStripWidthY, midStripWidthX, midStripWidthY, if (dropOk) "Fig 6-7-b, drop width" else "Fig 6-7-a"))

        // ── 7b. Eq 6-19a/b: floor on the interior-bay midspan negative moment when p > 1.5g ───
        // [6-19a] column strip in the direction of L1: M = [g - 2p/3] (L2/40) [L1 - 2D/3]^2
        // [6-19b] middle strip in the direction of L1: M = [g - 2p/3] (L2/100) [L1 - 2D/3]^2
        // g and p are the unfactored dead and live load per unit area, so the bracket goes negative once
        // p > 1.5g: that is the condition, and what 6-2-5-5-د states is a hogging moment at the middle of the
        // interior bays. Its magnitude is a floor on the negative moment there, not a term added to the
        // positive moment. Both expressions are totals for the strip: L2 carries the metres, and L2/40 against
        // L2/100 is the only thing separating the column strip from the middle strip.
        val heavyLive = input.liveLoad > 1.5 * totalDeadLoad
        val floorApplies = heavyLive && input.panelType == PanelType.INTERIOR
        val bracket619 = abs(totalDeadLoad - 2.0 * input.liveLoad / 3.0)
        val dColXm = input.columnWidth / 1000.0
        val dColYm = input.columnDepth / 1000.0
        val floorColX = if (floorApplies) bracket619 * lyM / 40.0 * (lxM - 2.0 * dColXm / 3.0).pow(2) else 0.0
        val floorMidX = if (floorApplies) bracket619 * lyM / 100.0 * (lxM - 2.0 * dColXm / 3.0).pow(2) else 0.0
        val floorColY = if (floorApplies) bracket619 * lxM / 40.0 * (lyM - 2.0 * dColYm / 3.0).pow(2) else 0.0
        val floorMidY = if (floorApplies) bracket619 * lxM / 100.0 * (lyM - 2.0 * dColYm / 3.0).pow(2) else 0.0
        val anColX = m0X * t65.colNegInt; val anMidX = m0X * t65.midNegInt
        val anColY = m0Y * t65.colNegInt; val anMidY = m0Y * t65.midNegInt
        val floorGoverning = listOf(
            "col-X" to (floorColX > anColX + 1e-9), "mid-X" to (floorMidX > anMidX + 1e-9),
            "col-Y" to (floorColY > anColY + 1e-9), "mid-Y" to (floorMidY > anMidY + 1e-9)
        ).filter { it.second }.map { it.first }
        // One line, three states, so a reader can tell whether the negative moment they see came from the floor
        // or from the analysis: not applicable, applied with the strip top steel already larger, applied and
        // governing. The empirical method puts the midspan moment down as positive and computes no negative
        // moment there, so at the section 6-19 addresses the floor is the negative moment, and what it can or
        // cannot govern is the strip top steel that has to carry it.
        codeNotes.add(when {
            !heavyLive -> String.format(
                fsT("6-2-5-5-د (Eq 6-19a/b): لا يُطبَّق — الحمل الحي p = %.2f kN/m² ليس أكبر من 1.5g = %.2f kN/m²",
                    "6-2-5-5-d (Eq 6-19a/b): not applied - live load p = %.2f kN/m² is not greater than 1.5g = %.2f kN/m²"),
                input.liveLoad, 1.5 * totalDeadLoad)
            !floorApplies -> fsT(
                "6-2-5-5-د (Eq 6-19a/b): لا يُطبَّق — البند مكتوب لعزوم منتصف البحور الداخلية، ولوح التصميم ${input.panelType.displayName}",
                "6-2-5-5-d (Eq 6-19a/b): not applied - the clause is written for the middle of interior bays, and this panel is ${input.panelType.displayName}")
            floorGoverning.isEmpty() -> String.format(
                fsT("6-2-5-5-د (Eq 6-19a/b): طُبِّق (p = %.2f > 1.5g = %.2f) — الحد هو عزم منتصف البحر الداخلي: شريط العمود %.1f / %.1f والشريط الأوسط %.1f / %.1f kN.m (X / Y)؛ عزم السند المحسوب أكبر (%.1f / %.1f و%.1f / %.1f)، فتسليح السطح العلوي المطلوب للسند يغطيه ولا يتغير",
                    "6-2-5-5-d (Eq 6-19a/b): applied (p = %.2f > 1.5g = %.2f) - the floor is the interior-bay midspan negative moment: column strip %.1f / %.1f, middle strip %.1f / %.1f kN.m (X / Y); the computed support moment is larger (%.1f / %.1f and %.1f / %.1f), so the top steel required at the support covers it and does not change"),
                input.liveLoad, 1.5 * totalDeadLoad, floorColX, floorColY, floorMidX, floorMidY,
                anColX, anColY, anMidX, anMidY)
            else -> String.format(
                fsT("6-2-5-5-د (Eq 6-19a/b): طُبِّق ويتحكم في التسليح العلوي عند %s — الحد %.1f / %.1f (شريط العمود) و%.1f / %.1f (الشريط الأوسط) مقابل عزم السند المحسوب %.1f / %.1f و%.1f / %.1f kN.m (X / Y)",
                    "6-2-5-5-d (Eq 6-19a/b): applied and governing the top steel in %s - floor %.1f / %.1f (column strip) and %.1f / %.1f (middle strip) against the computed support moment %.1f / %.1f and %.1f / %.1f kN.m (X / Y)"),
                floorGoverning.joinToString(", "), floorColX, floorColY, floorMidX, floorMidY,
                anColX, anColY, anMidX, anMidY)
        })

        val overReinf = mutableListOf<String>()
        // ECP 203 6-2-5-5-ج: taking the column strip as the drop width widens the middle strip, and the moments Table
        // 6-4 gives the middle strip must then be increased in proportion to the increase in its width. Otherwise the
        // same share of M0 is spread over a wider band and the moment per metre the middle strip is designed for drops
        // exactly when a drop is present. The reference is the width the middle strip would have without the drop,
        // L2 - Lmin/2, so the factor is the ratio of the widened width to that one and is 1.0 with no valid drop. The
        // column strip's own share is left where Table 6-4 puts it: the clause permits a reduction, it does not
        // require one, and reducing it on a reading of "may" would take steel off the strip that carries the column.
        val midWidthFactorX = if (dropOk) midStripWidthX / (input.ly - lMin / 2.0) else 1.0
        val midWidthFactorY = if (dropOk) midStripWidthY / (input.lx - lMin / 2.0) else 1.0
        if (dropOk) {
            codeNotes.add(String.format(
                fsT("ECP 203 6-2-5-5-ج: شريحة العمود = عرض السقوط، فيزداد عرض الشريط الأوسط، وتُزاد عزومه من جدول \u200e6-4\u200e بالتناسب مع الزيادة في عرضه: X = %.3f، Y = %.3f (المرجع عرضه لولا لوحة السقوط). ولا تُخفَّض عزوم شريحة العمود: البند يجيز التخفيض ولا يشترطه",
                    "ECP 203 6-2-5-5-c: the column strip is the drop width, so the middle strip widens, and its moments from Table 6-4 are increased in proportion to the increase in its width: X = %.3f, Y = %.3f (the reference is the width it would have without the drop). The column strip's moments are not reduced: the clause permits a reduction, it does not require one"),
                midWidthFactorX, midWidthFactorY))
        }
        fun strips(m0: Double, dp: Double, dn: Double, colW: Double, midW: Double,
                   floorCol: Double, floorMid: Double, tag: String, midFactor: Double): DirResult {
            val cNE = m0 * t65.colNegExt; val cP = m0 * t65.colPos
            val cNI = max(m0 * t65.colNegInt, floorCol)
            val mNE = m0 * t65.midNegExt * midFactor; val mP = m0 * t65.midPos * midFactor
            val mNI = max(m0 * t65.midNegInt * midFactor, floorMid)
            codeNotes.add(String.format(fsT("%s شريط العمود: سالب خارجي=%.1f، موجب=%.1f، سالب داخلي=%.1f؛ الشريط الأوسط: سالب خارجي=%.1f، موجب=%.1f، سالب داخلي=%.1f kN.m", "%s Col strip: -ext=%.1f, +=%.1f, -int=%.1f; Mid strip: -ext=%.1f, +=%.1f, -int=%.1f kN.m"), tag, cNE, cP, cNI, mNE, mP, mNI))
            val h = input.slabThickness
            return DirResult(
                cNE, cP, cNI, mNE, mP, mNI,
                designRebarForResult(max(cNE, cNI), input.fcu, input.fy, dn, colW, h, input.clearCover, warnList, codeNotes, overReinf, "Col-Top-$tag"),
                designRebarForResult(cP, input.fcu, input.fy, dp, colW, h, input.clearCover, warnList, codeNotes, overReinf, "Col-Bot-$tag"),
                designRebarForResult(max(mNE, mNI), input.fcu, input.fy, dp, midW, h, input.clearCover, warnList, codeNotes, overReinf, "Mid-Top-$tag"),
                designRebarForResult(mP, input.fcu, input.fy, dp, midW, h, input.clearCover, warnList, codeNotes, overReinf, "Mid-Bot-$tag")
            )
        }
        // X bars lie in the outer layer; Y bars sit one bar diameter deeper.
        val dirX = strips(m0X, dPos, dNeg, colStripWidthX, midStripWidthX, floorColX, floorMidX, "X", midWidthFactorX)
        val dirY = strips(m0Y, dPos - ASSUMED_BAR_DIA, dNeg - ASSUMED_BAR_DIA, colStripWidthY, midStripWidthY, floorColY, floorMidY, "Y", midWidthFactorY)
        // Y mid-strip top uses slab depth minus one bar layer (no drop in the middle strip)
        val colPosX = dirX.cP; val colNegExtX = dirX.cNE; val colNegIntX = dirX.cNI

        // ── 6-2-5-5 item هـ: the column moments, as a share of the column-strip negative moment ──
        // The interior column is designed for 90 per cent and the exterior column for 50 per cent of the column-strip
        // negative moment from Table 6-5. The clause divides that moment between the upper and lower columns "in
        // proportion to their stiffness" and states no rule for the division, so no split is formed here: these are
        // the totals the columns at those supports take, not their shares above and below the slab.
        val interiorColumnMoment = 0.90 * colNegIntX
        val exteriorColumnMoment = 0.50 * colNegExtX
        codeNotes.add(String.format(
            fsT("عزوم الأعمدة (\u200e6-2-5-5\u200e البند هـ، جدول \u200e6-5\u200e): العمود الداخلي 90%% = %.1f kN.m والعمود الخارجي 50%% = %.1f kN.m من العزم السالب في شريحة العمود. وتوزيع هذا العزم بين العمودين العلوي والسفلي بنسب حسب كزازتهما غير محسوب هنا لأن البند لا يذكر قاعدة لهذا التوزيع",
                "Column moments (6-2-5-5 item هـ, Table 6-5): the interior column takes 90%% = %.1f kN.m and the exterior column 50%% = %.1f kN.m of the column-strip negative moment. The division of that moment between the upper and lower columns in proportion to their stiffness is not computed here, because the clause gives no rule for it"),
            interiorColumnMoment, exteriorColumnMoment))
        val midPosX = dirX.mP; val midNegExtX = dirX.mNE; val midNegIntX = dirX.mNI
        val colTopRebarX = dirX.colTop; val colBotRebarX = dirX.colBot
        val midTopRebarX = dirX.midTop; val midBotRebarX = dirX.midBot

        // ── 8. Punching shear (Eq 4-44/4-46, Eq 6-25 for moment transfer) ──
        val share = tributaryShare(input.panelType)
        val q = wu * lxM * lyM * share            // kN, design shear at the column (6-2-5-7-3)
        val betaM = betaEq625(input.panelType)
        // 6-2-5-7-2: the waiver is evaluated on the answers the page now collects. A condition the engineer left blank
        // arrives here as null and cannot be met, so the waiver stays untaken and the note says which condition is
        // missing - a blank is never read as a zero that would satisfy it.
        val waiver = EcpMomentTransferWaiver.evaluate(
            panel = input.panelType, liveLoadKnM2 = input.liveLoad,
            adjacentSpanMm = input.adjacentSpanMm,
            edgeBeamDepthMm = input.edgeBeamDepthMm,
            cantileverBeyondColumnMm = input.cantileverBeyondColumnMm,
            slabThicknessMm = input.slabThickness, spanMm = max(input.lx, input.ly)
        )
        // Taken, the print settles what the waiver reaches. Clause 6-2-5-7-2 names
        // 6-2-5-7-1 only - the transfer of negative moments from the slab to the columns. beta is not in 7-1: it is
        // Eq 6-25 in 6-2-5-7-3, the simplified method for the total shear stresses "including the
        // stresses resulting from the moment transfer between the slab and the columns", and 7-2 does not dispense
        // with 7-3. So the amplification stays and only the 7-1 requirements are dropped.
        if (waiver.applies) {
            codeNotes.add(String.format(
                fsT("ECP 203 6-2-5-7-2: استُوفي شرط الاستغناء عن اشتراطات البند \u200e6-2-5-7-1\u200e الخاصة بنقل العزوم السالبة من البلاطة إلى الأعمدة (%s)؛ ويبقى معامل لامركزية القوى β = %.2f من Eq 6-25 في البند \u200e6-2-5-7-3\u200e لأن البند \u200e7-2\u200e لا يستغني عن \u200e7-3\u200e",
                    "ECP 203 6-2-5-7-2: the requirements of 6-2-5-7-1 on transferring negative moments from the slab to the columns are waived (%s); the eccentricity factor beta = %.2f from Eq 6-25 in 6-2-5-7-3 still applies, because 7-2 does not dispense with 7-3"),
                fsT(waiver.basisAr, waiver.basis), betaM))
        } else {
            codeNotes.add(String.format(
                fsT("ECP 203 6-2-5-7-2: لا يُطبَّق الاستغناء عن اشتراطات البند \u200e6-2-5-7-1\u200e الخاصة بنقل العزوم السالبة (%s)؛ يُستخدم معامل لامركزية قوى القص β = %.2f من Eq 6-25",
                    "ECP 203 6-2-5-7-2: moment-transfer waiver not taken (%s); beta = %.2f from Eq 6-25 is used"),
                fsT(waiver.basisAr, waiver.basis), betaM))
        }
        val Vu = q * betaM
        codeNotes.add(String.format(
            fsT("حمل العمود Q = %.2f x %.2f x %.2f x %.2f = %.1f kN؛ beta = %.2f (Eq 6-25)؛ Vu = Q x beta = %.1f kN", "Column load Q = %.2f x %.2f x %.2f x %.2f = %.1f kN; beta = %.2f (Eq 6-25); Vu = Q x beta = %.1f kN"),
            wu, lxM, lyM, share, q, betaM, Vu))
        // The depth Eq 4-44 divides by is the depth of the top steel the design above chose, not the depth of a bar
        // nobody designed. The engine forms one d for both directions, and the two directions do not sit at the same
        // depth: the X bars lie in the outer layer and the Y bars sit a bar diameter below them, so the depth to the
        // Y centroid is diaX + diaY/2 under the cover datum. ECP 203-2025 4-2-4-3 gives one symbol only - "d is the
        // effective depth of the slab as shown in figure (4-15)" - and says nothing about the two directions carrying
        // different bars, so the app takes the mean of the two depths and prints it on the page below. The mean is the
        // app's reading of an undefined case, not a requirement of the code.
        val diaXTop = dirX.colTop.diameter.toDouble()
        val diaYTop = dirY.colTop.diameter.toDouble()
        val barDepthX = diaXTop / 2.0                  // X bars in the outer layer
        val barDepthY = diaXTop + diaYTop / 2.0        // Y bars one bar diameter below them
        val topBarDepthMm = (barDepthX + barDepthY) / 2.0
        val hPunch = input.slabThickness + if (dropOk) input.dropThickness else 0.0
        codeNotes.add(String.format(
            fsT("عمق القص الثاقب d = %.1f مم: متوسط عمقي الاتجاهين (X = %.1f مم لتسليح علوي \u03c6%.0f في الطبقة الخارجية، Y = %.1f مم لتسليح \u03c6%.0f تحته بقطر سيخ). بند \u200e4-2-4-3\u200e يعطي عمقًا واحدًا فقط: \"d هو عمق البلاطة الفعال كما هو مبين في شكل (\u200e4-15\u200e)\"، ولا يعالج اختلاف أقطار التسليح بين الاتجاهين، فالمتوسط اختيار التطبيق وليس نصًّا في الكود",
                "Punching depth d = %.1f mm: the mean of the two directions' effective depths (X = %.1f mm to the outer-layer top bar phi%.0f, Y = %.1f mm to the phi%.0f bar one diameter below it). 4-2-4-3 gives one depth only, \"d is the effective depth of the slab as shown in figure (4-15)\", and does not address the two directions carrying different bars, so the mean is the app's reading, not a requirement of the code"),
            hPunch - input.clearCover - topBarDepthMm,
            hPunch - input.clearCover - barDepthX, diaXTop,
            hPunch - input.clearCover - barDepthY, diaYTop))
        val punchingResult = punchingCheck(
            vu = Vu, fcu = input.fcu, fy = input.fy,
            slabThickness = input.slabThickness, dropThickness = if (dropOk) input.dropThickness else 0.0,
            columnWidth = input.columnWidth, columnDepth = input.columnDepth,
            cover = input.clearCover, panelType = input.panelType, edgeOffsetMm = input.edgeOffsetMm,
            longSpanMm = max(input.lx, input.ly), shortSpanMm = min(input.lx, input.ly),
            topBarDepthMm = topBarDepthMm
        )
        // A reader with a drop panel has to see why the stirrup case did not open: the gate compares the slab
        // thickness, not the slab plus the drop.
        punchingResult.studsNotOpened?.let { codeNotes.add(it) }
        val studsDesigned = punchingResult.needsReinforcement && punchingResult.vsProvided > 0.0
        // With studs the governing capacity is the reinforced one (Eq 4-47-a: 0.12 ls sqrt(fcu/gc) + qsup, capped at qsup-max Eq 4-47-c); the concrete-only Vc (Eq 4-46) is information.
        val punchUtil = if (studsDesigned) punchingResult.vu / punchingResult.vsProvided else punchingResult.utilizationRatio
        // Item 3-b: the section d/2 beyond the end of the reinforced zone. It is a real check now for every panel
        // position, so a studded panel no longer has to stay INCOMPLETE.
        val outerBo = punchingResult.outerBo
        val outerVc = punchingResult.outerVc
        val outerSectionPassed = outerBo != null && outerVc != null && punchingResult.vu <= outerVc
        // The stud zone is sized by capacity alone, so it can run into the row cap. When it does, "increase the stud
        // rows" is advice the engine has already refused to take, so the row says the cap was reached instead.
        val studRowsCapped = studsDesigned && punchingResult.studRows >= MAX_STUD_ROWS && !outerSectionPassed
        // 4-2-2-3 item 6 puts both bounds on the column axes: at least L_larger/6 and at most L_shorter/4. The floor
        // is applied in outerSectionRows; the cap is enforced here, on the extent the rows actually reach. The arm
        // moves in steps of s, so a design that would need a row past the cap is refused at the row below it - it is
        // never trimmed down to the cap, because a trimmed zone is an extent the punching check never examined.
        val studZoneCeiling = studZoneQuarterSpan(
            punchingResult.studRows, punchingResult.studSpacing,
            input.columnWidth, input.columnDepth, input.lx, input.ly
        )
        val boundsUnsatisfiable = studZoneBoundsUnsatisfiable(input.lx, input.ly)
        // The refusal is only for a zone that breaks a bound the clause could have met. Where the printed pair is
        // unsatisfiable the minimum governs and the extent is disclosed, not refused (see the note below).
        val studZonePastCeiling = studsDesigned && studZoneCeiling.pastCap && !boundsUnsatisfiable
        // Printed here and not only on the outer-section row, because the cap can stop the rows on a panel whose
        // outer section is never formed, and there the reader would otherwise be told the 60-row cap did it.
        if (studsDesigned && studZoneCeiling.pastCap && boundsUnsatisfiable) {
            codeNotes.add(String.format(
                fsT("امتداد منطقة المسامير (ECP 203 البند \u200e4-2-2-3\u200e/6): الحد الأدنى المطبوع L_larger/6 = %.0f mm من محاور الأعمدة هو الحاكم، والمنطقة تمتد %.0f mm منه؛ الحد الأقصى المطبوع L_shorter/4 = %.0f mm لا يمكن تحقيقه عند نسبة الأبعاد L_larger/L_shorter = %.2f، فيُطبَّق الحد الأدنى كما هو مطبوع ويُبيَّن عدم تحقيق الحد الأقصى، ولا تُرفض اللوحة بسبب الامتداد",
                    "Stud-zone extent (ECP 203 4-2-2-3 item 6): the printed minimum L_larger/6 = %.0f mm from the column axes governs and the zone reaches %.0f mm from them; the printed maximum L_shorter/4 = %.0f mm cannot be met at the aspect ratio L_larger/L_shorter = %.2f, so the minimum is applied as printed, the maximum is reported as unmet, and the panel is not refused on the extent"),
                max(input.lx, input.ly) / 6.0, studZoneCeiling.neededMm,
                studZoneCeiling.capMm, max(input.lx, input.ly) / min(input.lx, input.ly)))
        }
        if (studZonePastCeiling) {
            codeNotes.add(String.format(
                fsT("حد امتداد منطقة المسامير (ECP 203 البند \u200e4-2-2-3\u200e/6): الامتداد المطلوب %.0f mm من محور العمود يتجاوز ربع البحر الأقصر، %.0f mm من %.0f mm، والعدد لا يُقصّ إلى الحد: زِد سماكة البلاطة أو أبعاد العمود أو أضف لوحة سقوط",
                    "Stud-zone extent cap (ECP 203 4-2-2-3 item 6): the zone needs %.0f mm from the column axis, past the quarter of the shorter span, %.0f mm of %.0f mm; the rows are not trimmed to the cap, so increase the slab thickness, enlarge the column, or add a drop panel"),
                studZoneCeiling.neededMm, studZoneCeiling.capMm, studZoneCeiling.shortSpanMm))
        }
        if (studsDesigned) {
            // Concrete alone fails (Vu > Vc, Eq 4-46) and the studs below are designed to rescue it, so the comparison is an informational row, never a verdict: the with-studs row is the verdict.
            safetyChecks.add(SafetyCheckItem("Punching, concrete only (Eq 4-46): studs required", punchingResult.vu, punchingResult.vc, "kN", passed = false, informational = true))
            safetyChecks.add(SafetyCheckItem("Punching shear with studs (Eq 4-47)", punchingResult.vu, punchingResult.vsProvided, "kN", punchingResult.isSafe))
            if (outerBo != null && outerVc != null) {
                // The same column load at the outer section, which is how the interior hand calculation has always
                // taken it; no part of the load inside that outline is deducted.
                // A row whose text says REFUSED may not carry passed = true: the cap refuses the arrangement even
                // when the outer section itself would resist on the zone that was formed.
                // A row that fails has to say why on its own line: this one can fail while its own two numbers show
                // the demand under the capacity, because what refused the arrangement is the extent cap and not the
                // outer section. The cap and the extent it was measured against go into the row's name, so a reader
                // scanning the check list is never left with a FAIL its numbers contradict.
                val outerRowName = if (studZonePastCeiling) String.format(
                    "Punching d/2 beyond the studs (Eq 4-46): refused by the quarter-span cap of 4-2-2-3 item 6, " +
                        "the zone needs %.0f mm from the column axis against a cap of %.0f mm",
                    studZoneCeiling.neededMm, studZoneCeiling.capMm)
                else "Punching d/2 beyond the studs (Eq 4-46)"
                safetyChecks.add(SafetyCheckItem(outerRowName, punchingResult.vu, outerVc, "kN", outerSectionPassed && !studZonePastCeiling))
                val outerStatus = when {
                    studZonePastCeiling -> fsT(
                        "مرفوض (حد الربع في البند \u200e4-2-2-3\u200e/6، والأرقام في الملاحظة أعلاه)",
                        "REFUSED (quarter-span cap, 4-2-2-3 item 6; the numbers are in the note above)")
                    outerSectionPassed -> "OK"
                    studRowsCapped -> String.format(
                        fsT("FAIL (توقف عدد الصفوف عند الحد الأقصى %d صفًا، وزيادة الصفوف ليست الحل: زِد سماكة البلاطة أو أبعاد العمود أو أضف لوحة سقوط)",
                            "FAIL (the stud rows stopped at the %d-row limit, and more rows are not the answer: increase the slab thickness, enlarge the column, or add a drop panel)"),
                        MAX_STUD_ROWS)
                    else -> fsT("FAIL (زِد عدد صفوف المسامير أو سماكة البلاطة)", "FAIL (increase the stud rows or the slab thickness)")
                }
                codeNotes.add(String.format(
                    fsT("المقطع الخارجي على d/2 بعد منطقة التسليح (\u200e4-2-2-3\u200e البند 3-b، Fig 4-14): bo = %.0f mm، السعة = %.1f kN مقابل Vu = %.1f kN -> %s",
                        "Outer section d/2 beyond the reinforced zone (4-2-2-3 item 3-b, Fig 4-14): bo = %.0f mm, capacity = %.1f kN against Vu = %.1f kN -> %s"),
                    outerBo, outerVc, punchingResult.vu, outerStatus))
            }
            val positionNote = when (input.panelType) {
                PanelType.INTERIOR -> fsT("عمود داخلي: المقطع الخارجي مضلّع بأربعة رؤوس على d/2 بعد أطراف الأذرع", "Interior column: the outer outline is the four-vertex polygon d/2 beyond the arm ends")
                PanelType.EDGE -> fsT("عمود طرفي: الحد الحر عمودي على الضلع الأقصر، والرأس المجاور يقع على الحد الحر", "Edge column: the free edge is taken perpendicular to the shorter side and the near vertex sits on it")
                PanelType.CORNER -> fsT("عمود ركني: حدّان حرّان على ضلعين، والرأسان المجاوران يقعان عليهما", "Corner column: two free edges on two sides, with the two near vertices on them")
            }
            val offsetNote = if (input.panelType != PanelType.INTERIOR && input.edgeOffsetMm == null)
                fsT("؛ لم تُدخل المسافة إلى الحد الحر فبُني المقطع على وجه العمود (أصغر مقطع وأكثر الصفوف)", "; distance to the free edge not entered, so the outline is taken on the column face (smallest outline, most rows)")
            else ""
            // 4-2-2-3 item 6 on the datum the clause prints: the extension of the shear reinforcement
            // is measured from the COLUMN AXES, at least L_larger/6 and at most L_shorter/4. The extension is the
            // reinforcement's own extent, c/2 + n s; the d/2 beyond the last row belongs to the outer critical section
            // and is not part of it.
            val studReach = min(input.columnWidth, input.columnDepth) / 2.0 + punchingResult.studRows * punchingResult.studSpacing
            val minReach = max(input.lx, input.ly) / 6.0
            val maxReach = min(input.lx, input.ly) / 4.0
            if (minReach > maxReach) {
                // The two printed limits cannot both hold. Neither is preferred: the row names both and the extension.
                warnFmt(warnList,
                    "حدود امتداد مسامير القص في \u200e4-2-2-3\u200e البند 6 متعارضة: الحد الأدنى L/6 للباكية الأكبر من محور العمود = %.0f mm أكبر من الحد الأقصى L/4 للباكية الأقصر = %.0f mm؛ لا يُفضَّل أحدهما على الآخر، والامتداد المنفذ %.0f mm من المحور",
                    "The stud extension limits of 4-2-2-3 item 6 conflict: the minimum, L/6 of the larger bay from the column axis = %.0f mm, exceeds the maximum, L/4 of the shorter bay = %.0f mm; neither is preferred, and the extension provided is %.0f mm from the axis",
                    minReach, maxReach, studReach)
            } else if (studReach > maxReach) {
                warnFmt(warnList,
                    "امتداد مسامير القص %.0f mm من محور العمود يتجاوز الحد الأقصى L/4 للباكية الأقصر = %.0f mm (4-2-2-3 البند 6)؛ لا تُقلَّم المنطقة لأن الخرسانة تحتاج صفوفها",
                    "The stud zone reaches %.0f mm from the column axis, beyond the L/4 = %.0f mm maximum of 4-2-2-3 item 6; the zone is not trimmed because the concrete needs its rows",
                    studReach, maxReach)
            }
            val reachNote = String.format(
                fsT(" الامتداد %.0f mm من محور العمود؛ الحد الأدنى L/6 للباكية الأكبر = %.0f mm والحد الأقصى L/4 للباكية الأقصر = %.0f mm (4-2-2-3 البند 6).",
                    " The extension is %.0f mm from the column axis; the minimum is L/6 of the larger bay = %.0f mm and the maximum is L/4 of the shorter bay = %.0f mm (4-2-2-3 item 6)."),
                studReach, minReach, maxReach)
            val rowsNote = if (studRowsCapped)
                fsT("صفوف المسامير: %d بمسافة %.0f mm، عند الحد الأقصى لعدد الصفوف، والمقطع على d/2 بعدها لا تقاومه الخرسانة وحدها (\u200e4-2-2-3\u200e البند 3-b، Eq 4-46). %s%s%s",
                    "Stud rows: %d at %.0f mm, at the row limit; concrete alone does not resist at the section d/2 beyond it (4-2-2-3 item 3-b, Eq 4-46). %s%s%s")
            else
                fsT("صفوف المسامير: %d بمسافة %.0f mm، بحيث تقاوم الخرسانة وحدها عند المقطع على d/2 بعد منطقة التسليح (\u200e4-2-2-3\u200e البند 3-b، Eq 4-46). %s%s%s",
                    "Stud rows: %d at %.0f mm, so concrete alone resists at the section d/2 beyond the reinforced zone (4-2-2-3 item 3-b, Eq 4-46). %s%s%s")
            codeNotes.add(String.format(rowsNote, punchingResult.studRows, punchingResult.studSpacing, positionNote, offsetNote, reachNote))
        } else {
            safetyChecks.add(SafetyCheckItem("Punching Shear", punchingResult.vu, punchingResult.vc, "kN", punchingResult.isSafe))
        }
        // Second critical section at d/2 outside the drop panel (slab depth only), shear reduced by the load inside it.
        var outerOk = true
        if (dropOk) {
            val dOut = input.slabThickness - input.clearCover - topBarDepthMm
            val inside = (input.dropSizeX + dOut) / 1000.0 * (input.dropSizeY + dOut) / 1000.0
            val vuOut = max(0.0, (q - wu * inside * share)) * betaM
            val outer = punchingCheck(
                vu = vuOut, fcu = input.fcu, fy = input.fy,
                slabThickness = input.slabThickness, dropThickness = 0.0,
                columnWidth = input.dropSizeX, columnDepth = input.dropSizeY,
                cover = input.clearCover, panelType = input.panelType, edgeOffsetMm = input.edgeOffsetMm,
                topBarDepthMm = topBarDepthMm
            )
            outerOk = outer.isSafe && !outer.needsReinforcement
            safetyChecks.add(SafetyCheckItem("Punching outside drop panel", outer.vu, outer.vc, "kN", outerOk))
            codeNotes.add(String.format(
                fsT("الثقب خارج لوحة السقوط: Vu=%.1f kN (Q ناقص الحمل داخل محيط d/2، x beta)، Vc=%.1f kN، bo=%.0f mm، d=%.0f mm -> %s", "Punching outside drop: Vu=%.1f kN (Q less load inside the d/2 perimeter, x beta), Vc=%.1f kN, bo=%.0f mm, d=%.0f mm -> %s"),
                outer.vu, outer.vc, outer.bo, outer.d, if (outerOk) "OK" else fsT("FAIL (يجب زيادة سماكة البلاطة أو أبعاد لوحة السقوط؛ لا تُوفَّر مسامير القص خارج لوحة السقوط)", "FAIL (slab thickness or drop size must increase; studs not provided outside the drop)")))
            if (!outerOk) warn(warnList, "فشل القص الثاقب خارج لوحة السقوط (المقطع الحرج الثاني، ECP 203 4-2-2-3): كبّر لوحة السقوط أو زِد سماكة البلاطة", "Punching shear FAILED outside the drop panel (second critical section, ECP 203 4-2-2-3): enlarge the drop or thicken the slab")
        }
        if (!punchingResult.isSafe) {
            warn(warnList, "فشل القص الثاقب (ECP 203 4-2-2-3): زِد السماكة أو أبعاد العمود، أو أضف لوحة سقوط (وأعد فحص مقطعها الخارجي)، أو عدّل التسليح", "Punching shear FAILED (ECP 203 4-2-2-3): increase thickness or column size, add a drop panel (re-check its outer section), or revise reinforcement")
        }
        codeNotes.add(String.format(
            fsT("الثقب: Vu=%.1f kN، Vc (للخرسانة فقط)=%.1f kN، bo=%.0f mm، d=%.0f mm، U (الثقب)=%.0f%%", "Punching: Vu=%.1f kN, Vc(concrete only)=%.1f kN, bo=%.0f mm, d=%.0f mm, U(punching)=%.0f%%"),
            punchingResult.vu, punchingResult.vc, punchingResult.bo, punchingResult.d, punchUtil * 100))
        if (punchingResult.needsReinforcement && punchingResult.studDia > 0) {
            codeNotes.add(String.format(fsT("مسامير القص (Eq 4-47, fy<=350): phi%d @ %.0f mm، %d خطوط، السعة الكلية %.0f kN", "Shear studs (Eq 4-47, fy<=350): phi%d @ %.0f mm, %d lines, total capacity %.0f kN"),
                punchingResult.studDia.toInt(), punchingResult.studSpacing, punchingResult.studRows, punchingResult.vsProvided))
        }

        codeNotes.add(fsT("تسليح رأس العمود (\u200e6-2-5-9\u200e) والفتحات (\u200e6-2-5-10\u200e) غير مشمولة في هذا الحساب", "Column-head reinforcement (6-2-5-9) and openings (6-2-5-10) are not covered by this calculation"))

        // ── 9b. One-way shear (ECP 203-2025 4-2-2 item 1, Eq 4-29) ──────────
        // 4-2-2 item 1 designs a slab, and fixes its thickness, on the basis that the concrete alone carries the
        // shear, per Eq 4-29; item 2 hands the punching stress to 4-2-2-3. This page ran the punching check and nothing
        // else, so a 180 mm panel and a 300 mm one came out with one shear verdict between them.
        // The 250 mm line is the one 4-2-2-3 item 1-أ draws for the concrete-only basis: it holds for solid and flat
        // slabs whose thickness at the critical section is under 250 mm. At or above it this row does not report a
        // concrete-only pass - it says the concrete-only basis does not apply and links may not be avoided there.
        val qcuOneWay = ECP2025ConcreteShear.oneWayQcu(input.fcu)
        val vcOneWay = qcuOneWay * 1000.0 * dSlab / 1000.0            // kN per metre width
        val avShort = input.lx / 2.0 - input.columnWidth / 2.0 - dSlab
        val avLong = input.ly / 2.0 - input.columnDepth / 2.0 - dSlab
        if (avShort <= 0.0 || avLong <= 0.0) {
            // No section is formed, so no row is reported: a refusal is not a failed check, and a zero demand against a
            // real capacity would read as a pass on a panel where nothing was checked.
            warn(warnList,
                "القص في اتجاه واحد غير مُشكَّل: المقطع على بعد d من وجه العمود يقع داخل منطقة التحميل، فلا يوجد مقطع للفحص (\u200e4-2-2\u200e البند 1)",
                "One-way shear section not formed: the section d from the column face falls inside the loaded area, so there is no section to check (4-2-2 item 1)")
        } else {
            val vuShort = wu * avShort / 1000.0                       // kN/m, short direction
            val vuLong = wu * avLong / 1000.0                         // kN/m, long direction
            val vuOneWay = max(vuShort, vuLong)
            val oneWayOk = vuOneWay <= vcOneWay
            safetyChecks.add(SafetyCheckItem("One-way shear (Eq 4-29)", vuOneWay, vcOneWay, "kN/m", oneWayOk))
            if (!oneWayOk) warn(warnList,
                "قوة القص في اتجاه واحد تتجاوز مقاومة الخرسانة وحدها (\u200e4-2-2\u200e البند 1، المعادلة \u200e4-29\u200e): زِد السماكة",
                "One-way shear exceeds the concrete alone (4-2-2 item 1, Eq 4-29): increase the thickness")
            codeNotes.add(String.format(
                fsT("القص في اتجاه واحد (\u200e4-2-2\u200e البند 1، المعادلة \u200e4-29\u200e): qcu = 0.16 sqrt(fcu/gc) = %.2f N/mm2، Vc = %.1f kN/m مقابل Vu = %.1f kN/m (البحر القصير) و %.1f kN/m (الطويل) -> %s. البند 1-أ من \u200e4-2-2-3\u200e يجيز الاعتماد على الخرسانة وحدها للبلاطات المصمتة والمسطحة التي تقل سماكتها عن 250 مم عند المقطع الحرج؛ هذه اللوحة %.0f مم، %s",
                    "One-way shear (4-2-2 item 1, Eq 4-29): qcu = 0.16 sqrt(fcu/gc) = %.2f N/mm2, Vc = %.1f kN/m against Vu = %.1f kN/m (short direction) and %.1f kN/m (long direction) -> %s. 4-2-2-3 item 1-a allows the concrete-only basis for solid and flat slabs under 250 mm at the critical section; this panel is %.0f mm, %s"),
                qcuOneWay, vcOneWay, vuShort, vuLong, if (oneWayOk) "OK" else "FAIL", input.slabThickness,
                fsT(if (input.slabThickness < 250.0) "فالاعتماد على الخرسانة وحدها في محله" else "والاعتماد على الخرسانة وحدها لا ينطبق، ولا تُستبعد الأذرع",
                    if (input.slabThickness < 250.0) "so the concrete-only basis is the one that applies" else "so the concrete-only basis does not apply and links may not be avoided")))
        }

        // ── 10. Minimum thickness, Table 6-3 ──────────────────────
        val exteriorPanel = input.panelType != PanelType.INTERIOR
        val minThk = getMinimumThickness(lnX, lnY, dropOk, input.fcu, input.fy, exteriorPanel)
        val minThkOk = input.slabThickness >= minThk
        safetyChecks.add(SafetyCheckItem("Min. Thickness", input.slabThickness, minThk, "mm", minThkOk, direction = CheckDirection.MINIMUM))
        if (!minThkOk) warn(warnList, "سماكة البلاطة أقل من الحد الأدنى في ECP 203 Table 6-3", "Slab thickness below ECP 203 Table 6-3 minimum")
        val divisor = table63Divisor(input.fy, exteriorPanel, dropOk)
        // The row printed is the row the divisor read, from the one selection expression, and when the entered fy is
        // below the table the note says so instead of leaving a row number where a warning belongs.
        val rowFy = table63RowFy(input.fy)
        val fyOutside = table63FyOutsideTable(input.fy)
        // The sentence is chosen by language first, then formatted whole: a .format on the second literal of a
        // concatenation binds to that literal only, which would leave the placeholders in the English text.
        val outsideSentence = if (!fyOutside) "" else fsT(
            "، والـ fy المدخل %.0f أقل من أول صف في الجدول (%.0f)، فيُطبق صف %.0f على حديد لا يصفه",
            ", and the entered fy %.0f is below the table's first row (%.0f), so the %.0f row is applied to a " +
                "steel it does not describe"
        ).format(input.fy, table63FirstRowFy(), rowFy)
        codeNotes.add(String.format(
            fsT("أدنى سماكة (Table 6-3) = Ln/%.0f = %.0f/%.0f = %.0f mm، المستخدمة %.0f mm -> %s (صف fy %.0f المستخدم؛ بلا استيفاء)%s", "Min thickness (Table 6-3) = Ln/%.0f = %.0f/%.0f = %.0f mm, provided %.0f mm -> %s (fy row %.0f used; no interpolation)%s"),
            divisor, max(lnX, lnY), divisor, minThk, input.slabThickness, if (minThkOk) "OK" else "FAIL",
            rowFy, outsideSentence))

        // ── 11. Drop panel ──────────────────────────────────────
        val dropRequired = !punchingResult.isSafe && !punchingResult.needsReinforcement
        val recommendedDropThickness = if (dropRequired) max(input.slabThickness / 4.0, 50.0) else input.dropThickness
        if (input.dropThickness > 0) {
            codeNotes.add(String.format(fsT("لوحة السقوط: السماكة أسفل البلاطة %.0f mm (الحد الأدنى t/4 = %.0f mm، 6-2-5-2-d)", "Drop panel: thickness below slab %.0f mm (min t/4 = %.0f mm, 6-2-5-2-d)"), input.dropThickness, input.slabThickness / 4.0))
        }

        // ── 12. Quantities (upper-bound estimate: no curtailment, laps or hooks) ──
        val panelArea = lxM * lyM
        val slabVol = panelArea * input.slabThickness / 1000.0
        val dropVol = if (input.dropThickness > 0 && input.dropSizeX > 0) {
            (input.dropSizeX / 1000.0) * (input.dropSizeY / 1000.0) * input.dropThickness / 1000.0
        } else 0.0
        val concreteVolume = slabVol + dropVol
        val asX = colTopRebarX.providedArea + colBotRebarX.providedArea + midTopRebarX.providedArea + midBotRebarX.providedArea
        val asY = dirY.colTop.providedArea + dirY.colBot.providedArea + dirY.midTop.providedArea + dirY.midBot.providedArea
        // mm2 x mm = mm3; 1e9 mm3 per m3
        val steelWeight = (asX * input.lx + asY * input.ly) / 1e9 * STEEL_UNIT_WEIGHT
        codeNotes.add(String.format(fsT("حجم الخرسانة = %.3f m3/لوح؛ الحديد (قيمة عليا) = %.1f kg/لوح", "Concrete volume = %.3f m3/panel; steel (upper bound) = %.1f kg/panel"), concreteVolume, steelWeight))

        // ── 13. Flexure checks, both directions ───────────────────
        val flexGroups = listOf(
            "Col-strip top (X)" to colTopRebarX, "Col-strip bottom (X)" to colBotRebarX,
            "Mid-strip top (X)" to midTopRebarX, "Mid-strip bottom (X)" to midBotRebarX,
            "Col-strip top (Y)" to dirY.colTop, "Col-strip bottom (Y)" to dirY.colBot,
            "Mid-strip top (Y)" to dirY.midTop, "Mid-strip bottom (Y)" to dirY.midBot
        )
        var flexUtil = 0.0
        var flexGovernLabel = flexGroups.first().first
        var flexGovernReq = flexGroups.first().second.requiredArea
        var flexGovernProv = flexGroups.first().second.providedArea
        flexGroups.forEach { (label, r) ->
            val u = if (r.providedArea > 0) r.requiredArea / r.providedArea else 0.0
            if (u > flexUtil) {
                flexUtil = u; flexGovernLabel = label
                flexGovernReq = r.requiredArea; flexGovernProv = r.providedArea
            }
            safetyChecks.add(SafetyCheckItem(label, r.providedArea, r.requiredArea, "mm2", r.providedArea >= r.requiredArea, direction = CheckDirection.MINIMUM))
        }
        val flexureOk = flexGroups.all { it.second.providedArea >= it.second.requiredArea } && overReinf.isEmpty()
        if (!flexureOk) warn(warnList, "الانحناء غير محقق في شريط أو أكثر (التسليح غير كافٍ أو K > Kmax: زِد السماكة)", "Flexure not satisfied in one or more strips (reinforcement insufficient or K > Kmax: increase thickness)")

        // ── 13b. Deflection estimate (ECP 203-2025 4-3-1, labelled estimate) ──
        val defl = estimateDeflection(input, wu, totalDeadLoad, m0X, m0Y, t65, dirX, dirY, dPos, dPos - ASSUMED_BAR_DIA, dSlab, dSlab - ASSUMED_BAR_DIA)
        val deflOk = defl.total <= defl.limitTotal && defl.live <= defl.limitLive
        safetyChecks.add(SafetyCheckItem("Deflection (estimate)", defl.total, defl.limitTotal, "mm", defl.total <= defl.limitTotal))
        safetyChecks.add(SafetyCheckItem("Live deflection (estimate)", defl.live, defl.limitLive, "mm", defl.live <= defl.limitLive))
        codeNotes.add(String.format(
            fsT("تقدير الترخيم (يُفحص الحدان هنا: الكلي L/250 (Eq 4-74) والحي L/360 (Eq 4-76)، لأن البند يطبقهما دون شرط تعلق عناصر غير إنشائية؛ أما ACI 318 فحدوده الكلية مشروطة بذلك) (الاتجاه %s هو الحاكم، شريط بعرض %.0f mm؛ Ec=4400sqrt(fcu)، Ie Eq 4-70 / 4-72، Mcr Eq 4-71): d(D)=%.2f, d(D+L)=%.2f mm, alpha=%.2f (Eq 4-73, xi=2.0, mu'=0)، الكلي=d(D+L)+alpha*d(D)=%.2f mm مقابل L/250=%.2f mm (Eq 4-74)؛ الحي=%.2f mm مقابل L/360=%.2f mm (Eq 4-76)", "Deflection ESTIMATE (both limits are checked here, total L/250 (Eq 4-74) and live L/360 (Eq 4-76), because this clause applies them without conditioning on attached non-structural elements; the ACI 318 total limits are conditional on that) (%s-direction governs, strip of width %.0f mm; Ec=4400sqrt(fcu), Ie Eq 4-70 / 4-72, Mcr Eq 4-71): d(D)=%.2f, d(D+L)=%.2f mm, alpha=%.2f (Eq 4-73, xi=2.0, mu'=0), total=d(D+L)+alpha*d(D)=%.2f mm vs L/250=%.2f mm (Eq 4-74); live=%.2f mm vs L/360=%.2f mm (Eq 4-76)"),
            defl.dir, defl.width, defl.dD, defl.dDL, defl.alpha, defl.total, defl.limitTotal, defl.live, defl.limitLive))
        codeNotes.add(fsT("الترخيم تقدير: يقدم ECP 203 معادلات Ie والأحمال المستمرة والحدود لكنه لا يقدم طريقة تحليل للبلاطات المسطحة؛ لذلك يُعامل اللوح كشريط بعزوم الخدمة من Table 6-5 والحديد الموفَّر. الحدود التزايدية (Eq 4-78/4-79) تحتاج بيانات القواطع ولم تُفحص.", "Deflection is an estimate: ECP 203 gives Ie, long-term and limit equations but no flat-slab analysis method; the panel is treated as a strip with the Table 6-5 service moments and the provided steel. Incremental limits (Eq 4-78/4-79) need partition data and are not checked."))
        if (!deflOk) warn(warnList, "تقدير الترخيم يتجاوز حد ECP 203 (Eq 4-74 / 4-76): زِد السماكة", "Deflection estimate exceeds the ECP 203 limit (Eq 4-74 / 4-76): increase thickness")

        // ── 14. Governing utilisation: computed here, once ────────
        // The headline is a demand/capacity margin, and it is taken over the members that are one:
        //   punching: Vu / with-studs capacity (Eq 4-47) when studs are designed, else Vu / Vc (Eq 4-46); the
        //             material factors gamma_c = 1.5 and gamma_s = 1.15 sit inside those capacities, no separate phi.
        //   deflection: total estimate / L/250 limit (Eq 4-74).
        //   minimum thickness: required (Table 6-3) / provided slab thickness.
        // Flexure (As,req / As,prov of the most loaded strip, As,req from fyd = fy / gamma_s, ECP 203 §2-3-1) is a
        // bar-fit ratio, not a demand over a capacity: the spacing search picks the last spacing that satisfies the
        // moment, so it lands just under 1.0 on any panel that passes and would otherwise be the headline on every
        // passing slab while saying nothing about the punching margin. It joins the headline only when it fails
        // (As,req > As,prov), and it is named "flexure (bar fit)" there so it is not read as a capacity margin.
        // All four members are printed in the code notes below, so the headline is auditable from the page.
        val deflUtil = defl.total / defl.limitTotal
        val minThkUtil = if (minThk > 0) minThk / input.slabThickness else 0.0
        val capacityMembers = listOf(
            "punching shear" to punchUtil,
            "deflection (estimate)" to deflUtil,
            "minimum thickness (Table 6-3)" to minThkUtil
        )
        val governingUtil = (if (flexUtil > 1.0) capacityMembers + ("flexure (bar fit), $flexGovernLabel" to flexUtil)
                             else capacityMembers).maxByOrNull { it.second } ?: ("none" to 0.0)
        val maxUtil = governingUtil.second
        // A punching placeholder that governs the max must not travel up as a number: the result says n/a and names the
        // check, and the largest real ratio rides along so a genuine overload still reads as its percentage.
        val assessedMaxUtil = listOf(
            flexUtil,
            defl.total / defl.limitTotal,
            if (minThk > 0) minThk / input.slabThickness else 0.0
        ).maxOrNull() ?: 0.0
        val punchMarkerGoverns = punchingResult.utilizationIsFailureMarker && governingUtil.first == "punching shear"
        // Failures that do not depend on the empirical method (punching, minimum thickness, the stud-zone extent cap)
        // are always known failures. Strip moments, flexure and deflection are only meaningful when the empirical
        // method applies.
        // The cap is in this list and not only in the note beside it: the with-studs check above examined a zone the
        // clause does not allow, so its pass cannot carry the panel to SAFE. A zone past the cap is a refused
        // arrangement and reads as a failure, not as "not assessed", which would say the check could not be formed.
        // studZonePastCeiling already excludes the case where the clause's own two bounds are unsatisfiable, so this
        // refusal only covers a zone that breaks a bound the clause could have met.
        val knownFail = !punchingResult.isSafe || !outerOk || !minThkOk || studZonePastCeiling ||
            (applicable && (!flexureOk || !deflOk))
        // Item 3-b (the section d/2 beyond the reinforced zone, Fig 4-14) is the outer-section check above, and it is
        // built. This flag guards the case where that section cannot be formed at all - the constructors here cannot
        // produce it, because the outer perimeter resists before the stud rows reach their cap - and it is kept so
        // that if a future constructor can, the panel cannot read SAFE through it.
        val item3bOpen = studsDesigned && !outerSectionPassed
        val overallSafe = !knownFail && applicable && !item3bOpen
        val naParts = mutableListOf<String>()
        if (!applicable) naParts.add(fsT("الطريقة التجريبية (ECP 203 6-2-5-5-a) غير قابلة للتطبيق (", "the empirical method (ECP 203 6-2-5-5-a) does not apply (") + notApplicableReasons.joinToString(", ") + fsT("); لذلك لا تُحسب عزوم الشرائح والانحناء والترخيم", "); strip moments, flexure and deflection are not computed"))
        // No status word in front of the sentence: it names the check that did not run and why, and a reader who
        // only ever sees "not assessed" learns nothing about which check or what would change it.
        val notAssessedReason = if (!knownFail && naParts.isNotEmpty()) naParts.joinToString("; ") else null
        // English mirror for the English-only PDF report (the string above follows the device locale).
        val naPartsEn = mutableListOf<String>()
        if (!applicable) naPartsEn.add("The empirical method (ECP 203 6-2-5-5-a) does not apply (" + notApplicableReasonsEn.joinToString(", ") + "), so the strip moments, flexure and deflection were not computed")
        val notAssessedReasonEn = if (!knownFail && naPartsEn.isNotEmpty()) naPartsEn.joinToString("; ") else null
        // Wording: the basis names the member that governs, the same string on the screen and in the report.
        // It never labels the set of checks that ran: a check that cannot be formed is left out of the
        // comparison rather than named by a prefix on the basis.
        val utilizationBasis = "Governing: " + governingUtil.first

        // Every member of the comparison, each with its own basis, so the headline can be audited from the page
        // without opening the engine. The member that is kept out of the headline while it passes says so.
        val punchCapacity = if (studsDesigned) punchingResult.vsProvided else punchingResult.vc
        val flexureNote = if (flexUtil > 1.0)
            fsT("الانحناء داخل النسبة المعروضة لأن As,req > As,prov", "flexure is in the headline because As,req > As,prov")
        else
            fsT("الانحناء خارج النسبة المعروضة: نسبة تسليح لا نسبة سعة", "flexure is not in the headline: it is a bar-fit ratio, not a capacity margin")
        codeNotes.add(String.format(
            fsT("أعضاء نسبة الاستغلال: الثقب %.1f%% (Vu %.1f / السعة %.1f kN)؛ الترخيم %.1f%% (%.2f / %.2f mm)؛ أدنى سماكة %.1f%% (%.0f / %.0f mm)؛ الانحناء %.1f%% (نسبة تسليح، As,req %.0f / As,prov %.0f mm2، %s)؛ %s؛ النسبة المعروضة %.1f%% (%s)",
                "Utilisation members: punching %.1f%% (Vu %.1f / capacity %.1f kN); deflection %.1f%% (%.2f / %.2f mm); minimum thickness %.1f%% (%.0f / %.0f mm); flexure %.1f%% (bar fit, As,req %.0f / As,prov %.0f mm2, %s); %s; headline %.1f%% (%s)"),
            punchUtil * 100, punchingResult.vu, punchCapacity,
            deflUtil * 100, defl.total, defl.limitTotal,
            minThkUtil * 100, minThk, input.slabThickness,
            flexUtil * 100, flexGovernReq, flexGovernProv, flexGovernLabel, flexureNote,
            maxUtil * 100, utilizationBasis))

        val punchingReinforcement = if (punchingResult.needsReinforcement && punchingResult.studDia > 0) {
            val studArea = PI * punchingResult.studDia * punchingResult.studDia / 4
            val studsPerRow = max(4, ceil(punchingResult.bo / punchingResult.studSpacing).toInt())
            val totalStuds = studsPerRow * punchingResult.studRows
            val totalAsStuds = studArea * totalStuds
            RebarResult(
                bars = totalStuds, diameter = punchingResult.studDia.toInt(),
                spacing = punchingResult.studSpacing.toInt(),
                providedArea = totalAsStuds, requiredArea = totalAsStuds * 0.9,
                ratio = 1.0 / punchUtil
            )
        } else null

        return FlatSlabResult(
            isSafe = overallSafe,
            utilizationRatio = maxUtil,
            utilizationBasis = utilizationBasis,
            utilizationIsFailureMarker = punchMarkerGoverns,
            utilizationMeasuredRatio = if (punchMarkerGoverns) assessedMaxUtil.takeIf { it.isFinite() && it > 0.0 } else null,
            utilizationMarkerCheck = if (punchMarkerGoverns) punchingResult.utilizationMarkerCheck else null,
            totalDeadLoad = totalDeadLoad,
            totalFactoredLoad = wu,
            panelMomentX = m0X,
            panelMomentY = m0Y,
            columnStripMomentPos = colPosX,
            columnStripMomentNeg = maxOf(colNegExtX, colNegIntX),
            columnMomentInterior = interiorColumnMoment,
            columnMomentExterior = exteriorColumnMoment,
            middleStripMomentPos = midPosX,
            middleStripMomentNeg = maxOf(midNegExtX, midNegIntX),
            columnStripWidthX = colStripWidthX,
            columnStripWidthY = colStripWidthY,
            columnStripTopRebar = colTopRebarX,
            columnStripBotRebar = colBotRebarX,
            middleStripTopRebar = midTopRebarX,
            middleStripBotRebar = midBotRebarX,
            punchingShearOk = punchingResult.isSafe && outerOk,
            punchingShearVu = punchingResult.vu,
            punchingShearVc = punchingResult.vc,
            punchingPerimeter = punchingResult.bo,
            punchingReinforcement = punchingReinforcement,
            dropRequired = dropRequired,
            dropTaken = dropOk,
            dropThickness = recommendedDropThickness,
            deflectionOk = deflOk,
            deflection = defl.total,
            allowableDeflection = defl.limitTotal,
            concreteVolumePerPanel = concreteVolume,
            steelWeightPerPanel = steelWeight,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            codeNotes = codeNotes,
            safetyChecks = safetyChecks,
            calculationSteps = flatSlabCalculationSteps(
                code = DesignCode.ECP,
                wu = wu, moX = m0X, moY = m0Y,
                columnStripMomentNeg = maxOf(colNegExtX, colNegIntX),
                columnStripMomentPos = colPosX,
                columnStripTopRebar = colTopRebarX,
                columnStripBotRebar = colBotRebarX,
                punchingVu = punchingResult.vu, punchingVc = punchingResult.vc,
                punchingOk = punchingResult.isSafe && outerOk,
                deflection = defl.total,
                allowableDeflection = defl.limitTotal,
                deflectionOk = deflOk,
                punchingStuds = punchingResult.needsReinforcement && punchingResult.studDia > 0,
                deflectionAssessed = true
            ),
            columnStripTopRebarY = dirY.colTop,
            columnStripBotRebarY = dirY.colBot,
            middleStripTopRebarY = dirY.midTop,
            middleStripBotRebarY = dirY.midBot,
            deflectionAssessed = true,
            notAssessedReason = notAssessedReason,
            notAssessedReasonEn = notAssessedReasonEn
        )
    }

    private data class DirResult(
        val cNE: Double, val cP: Double, val cNI: Double,
        val mNE: Double, val mP: Double, val mNI: Double,
        val colTop: RebarResult, val colBot: RebarResult,
        val midTop: RebarResult, val midBot: RebarResult
    )


    // ══════════════════════════════════════════════════════════════
    // DEFLECTION ESTIMATE: ECP 203-2025 4-3-1 (Eq 4-70..4-74, 4-76)
    // ══════════════════════════════════════════════════════════════

    private data class DeflEst(
        val dir: String, val width: Double, val dD: Double, val dDL: Double, val alpha: Double,
        val total: Double, val live: Double, val limitTotal: Double, val limitLive: Double
    )

    /** Cracked inertia of a rectangular section b x d with tension steel As (compression steel neglected). */
    private fun icr(b: Double, d: Double, asT: Double, n: Double): Double {
        if (asT <= 0.0) return Double.MAX_VALUE
        val a = b / 2.0; val bb = n * asT; val c = -n * asT * d
        val x = (-bb + sqrt(bb * bb - 4.0 * a * c)) / (2.0 * a)
        return b * x * x * x / 3.0 + n * asT * (d - x) * (d - x)
    }

    /** Eq 4-70: Ie = (Mcr/Ma)^3 Ig + [1-(Mcr/Ma)^3] Icr, not above Ig. Ma and Mcr in kN.m. */
    private fun ie(mcr: Double, ma: Double, ig: Double, icrV: Double): Double {
        if (ma <= mcr || ma <= 0.0) return ig
        val r = (mcr / ma).pow(3)
        return min(r * ig + (1.0 - r) * icrV, ig)
    }

    private fun estimateDeflection(
        input: FlatSlabInput, wu: Double, wDead: Double, m0X: Double, m0Y: Double, t: Table65,
        dx: DirResult, dy: DirResult, dPosX: Double, dPosY: Double, dNegX: Double, dNegY: Double
    ): DeflEst {
        val ec = 4400.0 * sqrt(input.fcu)                 // ECP 203 4-1-1-1
        val n = ES / ec
        val h = input.slabThickness
        val wD = wDead
        val wDL = wDead + input.liveLoad
        val fctr = if (input.fy <= 500.0) 0.6 * sqrt(input.fcu) else 0.37 * sqrt(input.fcu)   // Eq 4-71-b/c
        val limitSpan = max(input.lx, input.ly)           // 4-3-1-2: long span for flat slabs
        val continuousBothEnds = input.panelType == PanelType.INTERIOR

        fun run(dir: String, m0: Double, span: Double, width: Double, r: DirResult, dPos: Double, dNeg: Double): DeflEst {
            val ig = width * h * h * h / 12.0
            val mcr = fctr * ig / (h / 2.0) / 1e6          // kN.m
            val asBot = r.colBot.providedArea + r.midBot.providedArea
            val asTopExt = r.colTop.providedArea + r.midTop.providedArea
            val icrPos = icr(width, dPos, asBot, n)
            val icrNeg = icr(width, dNeg, asTopExt, n)
            val posFrac = t.colPos + t.midPos
            val negExtFrac = t.colNegExt + t.midNegExt
            val negIntFrac = t.colNegInt + t.midNegInt
            fun delta(w: Double): Double {
                val k = w / wu
                val mPos = m0 * posFrac * k; val m1 = m0 * negExtFrac * k; val m2 = m0 * negIntFrac * k
                val ieMid = ie(mcr, mPos, ig, icrPos)
                val ie1 = ie(mcr, m1, ig, icrNeg); val ie2 = ie(mcr, m2, ig, icrNeg)
                val iEff = if (continuousBothEnds) 0.70 * ieMid + 0.15 * (ie1 + ie2) else 0.85 * ieMid + 0.15 * ie2   // Eq 4-72
                val mSimple = mPos + (m1 + m2) / 2.0           // kN.m, simple-span moment of the strip
                // elastic: 5 M0 L^2 / (48 E I) - (M1+M2) L^2 / (16 E I)
                return (5.0 * mSimple / 48.0 - (m1 + m2) / 16.0) * 1e6 * span * span / (ec * iEff)
            }
            val dD = delta(wD); val dDL = delta(wDL)
            val alpha = 2.0 / (1.0 + 50.0 * 0.0)          // Eq 4-73, xi = 2.0 (>= 5 years, Fig 4-31), mu' = 0 (conservative)
            val total = dDL + alpha * dD
            val live = dDL - dD                              // Eq 4-77
            return DeflEst(dir, width, dD, dDL, alpha, total, live, limitSpan / 250.0, limitSpan / 360.0)
        }
        val a = run("X", m0X, input.lx, input.ly, dx, dPosX, dNegX)
        val b = run("Y", m0Y, input.ly, input.lx, dy, dPosY, dNegY)
        return if (a.total >= b.total) a else b
    }

    // ══════════════════════════════════════════════════════════════
    // STATIC MOMENT — DDM  Mo = wu × l2 × ln² / 8
    // ══════════════════════════════════════════════════════════════

    override fun calculateStaticMoment(wu: Double, ln: Double, l2: Double): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("ln", ln)
        InputGuard.positive("l2", l2)
        return wu * l2 * ln * ln / 8.0  // kN.m
    }

    // ══════════════════════════════════════════════════════════════
    // MOMENT SHARES (interface view of Table 6-5)
    // ══════════════════════════════════════════════════════════════

    /** Column-strip share of each total negative/positive moment, from Table 6-5. */
    override fun getMomentCoefficients(
        panelType: PanelType,
        hasBeams: Boolean
    ): FlatSlabDesign.MomentCoefficients {
        val t = table65For(panelType)
        fun sh(c: Double, m: Double) = if (c + m > 0) c / (c + m) else 1.0
        return MomentCoefficients(
            colNegExterior = sh(t.colNegExt, t.midNegExt),
            colPositive = sh(t.colPos, t.midPos),
            colNegInterior = sh(t.colNegInt, t.midNegInt),
            midNegExterior = 1.0 - sh(t.colNegExt, t.midNegExt),
            midPositive = 1.0 - sh(t.colPos, t.midPos),
            midNegInterior = 1.0 - sh(t.colNegInt, t.midNegInt)
        )
    }

    /** Column strip = Lmin/4 each side of the column axis, width Lmin/2 (Fig 6-7). Pass the shorter span. */
    override fun getColumnStripWidth(
        l2: Double, columnSize: Double, panelType: PanelType
    ): Double = l2 / 2.0

    // ══════════════════════════════════════════════════════════════
    // PUNCHING SHEAR: ECP 203-2025 4-2-2-3
    // ══════════════════════════════════════════════════════════════

    /** The outer section d/2 beyond the reinforced zone at the chosen number of stud rows: perimeter in mm and the
     *  governing qcup on it in N/mm2 (Eq 4-46-a/b/c). */
    internal data class OuterSection(
        val rows: Int, val boMm: Double, val qcupOut: Double,
        val enclosesCorners: Boolean = true, val resists: Boolean = true,
        val reachMm: Double = 0.0,        // reinforcement extent from the column axis, c/2 + rows x s
        val minReachMm: Double? = null,   // 4-2-2-3 item 6: L_larger / 6 from the axis
        val maxReachMm: Double? = null    // 4-2-2-3 item 6: L_shorter / 4 from the axis
    )

    /** Interior column: [outerSectionRows] with [ColumnPosition.INTERIOR] and no free edge. */
    internal fun outerSectionLines(
        vu: Double, d: Double, s: Double, cx: Double, cy: Double,
        lambdaS: Double, rootF: Double, aSide: Double, bSide: Double
    ): Int = outerSectionRows(vu, d, s, cx, cy, lambdaS, rootF, aSide, bSide, ColumnPosition.INTERIOR, null).rows

    /**
     * Number of stud rows so that the critical section d/2 beyond the end of the reinforced zone resists on concrete
     * alone (ECP 203-2025 4-2-2-3 item 3-b, Fig 4-14, Eq 4-46-a/b/c), for the column position given.
     *
     * The outline is the Fig 4-14 reading the interior case already used - straight lines joining the points d/2
     * beyond the arm ends on the column axes - cut by the free edge. With arm length La = n s from the column face,
     * e the clear distance from the column face to the free edge, Vs = c1/2 + La + d/2, Vl = c2/2 + La + d/2 and
     * Ns, Nl the same with d/2 replaced by min(La + d/2, e), which puts a vertex that would stand past the free edge
     * on that edge:
     *   interior: four vertices,          bo_out = 4 sqrt(Vs^2 + Vl^2)
     *   edge    : one vertex on the edge, bo_out = 2 sqrt(Vs^2 + Vl^2) + 2 sqrt(Ns^2 + Vl^2)
     *   corner  : two vertices on the two free edges,
     *             bo_out = sqrt(Vs^2 + Vl^2) + sqrt(Ns^2 + Vl^2) + sqrt(Ns^2 + Nl^2) + sqrt(Vs^2 + Nl^2)
     * Eq 4-46-a uses alpha = 4 on that outline and qcup is capped at 1.70 N/mm2 (binds only above fcu = 43.4 MPa).
     * Rows are added until the outline encloses the column corners and Vu/(bo_out d) <= qcup(bo_out).
     *
     * ASSUMPTION, printed with the row rather than left in this comment: the free edge is taken perpendicular to the
     * shorter side, a corner column's two free edges meet it on its two sides, and an edge or corner panel whose
     * distance was not entered is built with the outline on the column face, which is the smallest outline and so
     * the most rows.
     */
    /** 4-2-2-3 item 6, the cap above the floor: the extent may not pass L_shorter/4 from the column axis.
     *  ECP 203-2025 print (see [outerSectionRows]). */
    internal data class StudZoneCeiling(
        val pastCap: Boolean,
        val neededMm: Double,   // c/2 + rows x s, measured from the column axis
        val capMm: Double,      // L_shorter / 4, on the same datum
        val shortSpanMm: Double
    )

    /**
     * 4-2-2-3 item 6 (ECP 203-2025 print) puts both bounds on the column axes: at least L_larger/6 in the
     * same direction and at most L_shorter/4. On one datum the pair cannot both be met once
     * L_larger / L_shorter > 1.5, because L_larger/6 > L_shorter/4 there. The clause prints no precedence, so the
     * engine does not invent one: it applies the printed minimum, which is the structural requirement, and reports
     * the maximum as unmet with the ratio printed. Refusing on the extent there would refuse every studded panel
     * above a ratio of 1.5, an ordinary plan, for a pair the clause itself cannot satisfy.
     */
    internal fun studZoneBoundsUnsatisfiable(lx: Double, ly: Double): Boolean =
        max(lx, ly) / 6.0 > min(lx, ly) / 4.0

    internal fun studZoneQuarterSpan(
        studRows: Int, studSpacing: Double,
        columnWidth: Double, columnDepth: Double, lx: Double, ly: Double
    ): StudZoneCeiling {
        val needed = min(columnWidth, columnDepth) / 2.0 + studRows * studSpacing
        val shortSpan = min(lx, ly)
        val cap = shortSpan / 4.0
        return StudZoneCeiling(needed > cap, needed, cap, shortSpan)
    }

    internal fun outerSectionRows(
        vu: Double, d: Double, s: Double, cx: Double, cy: Double,
        lambdaS: Double, rootF: Double, aSide: Double, bSide: Double,
        position: ColumnPosition, offsetMm: Double?,
        longSpanMm: Double? = null, shortSpanMm: Double? = null
    ): OuterSection {
        val shortSide = min(cx, cy)
        val longSide = max(cx, cy)
        val edge = max(offsetMm ?: 0.0, 0.0)
        // 4-2-2-3 item 6 on the datum the clause prints: the extension of the shear reinforcement is
        // measured from the COLUMN AXES, at least L_larger/6 and at most L_shorter/4.
        // Read from the ECP 203-2025 print: "على ألا تقل مسافة الامتداد عن سدس طول الباكية الأكبر في نفس
        // الاتجاه مقاساً من محاور الأعمدة، وبحيث لا يتعدى ربع طول الباكية ذات البعد الأصغر". The datum is the COLUMN
        // AXES, the minimum is L_larger/6 in the same direction and the maximum is L_shorter/4. The 2017 print
        // numbered this item 5 and the 2025 print numbers it 6, which is the number the app already prints.
        // Because both bounds sit on one datum they cannot both be met once L_larger / L_shorter > 1.5; design()
        // applies the printed minimum there and reports the maximum as unmet - see studZoneBoundsUnsatisfiable.
        val minReach = longSpanMm?.let { it / 6.0 }
        val maxReach = shortSpanMm?.let { it / 4.0 }

        fun at(n: Int): OuterSection {
            val la = n * s
            val ts = shortSide / 2.0 + la
            val tl = longSide / 2.0 + la
            val vs = ts + d / 2.0
            val vl = tl + d / 2.0
            // A vertex that would stand past the free edge is put on that edge instead.
            val near = min(la + d / 2.0, edge)
            val ns = shortSide / 2.0 + near
            val nl = longSide / 2.0 + near
            val boOut = when (position) {
                ColumnPosition.INTERIOR -> 4.0 * sqrt(vs * vs + vl * vl)
                ColumnPosition.EDGE -> 2.0 * sqrt(vs * vs + vl * vl) + 2.0 * sqrt(ns * ns + vl * vl)
                ColumnPosition.CORNER -> sqrt(vs * vs + vl * vl) + sqrt(ns * ns + vl * vl) +
                    sqrt(ns * ns + nl * nl) + sqrt(vs * vs + nl * nl)
            }
            // The outline must enclose the column corners. The binding one is the corner diagonally opposite the
            // free edge; the corners on the free-edge side are inside by construction, because the near vertex is
            // never closer to the column axis than the column half-width.
            val enclosesCorners = (shortSide / 2.0) / ts + (longSide / 2.0) / tl <= 1.0
            val qa = 0.8 * lambdaS * (4.0 * d / boOut + 0.2) * rootF
            val qb = 0.316 * lambdaS * (0.5 + aSide / bSide) * rootF
            val qc = 0.316 * lambdaS * rootF
            val qcupOut = min(min(qa, min(qb, qc)), 1.70)
            return OuterSection(
                n, boOut, qcupOut, enclosesCorners, vu * 1000.0 / (boOut * d) <= qcupOut,
                shortSide / 2.0 + la, minReach, maxReach
            )
        }

        // Rows the concrete needs at the section d/2 beyond the last one.
        var n = 2                       // item 6: "على الأقل الكانات عن صفين" - never fewer than two rows
        var rows = MAX_STUD_ROWS
        while (n <= MAX_STUD_ROWS) {
            val row = at(n)
            if (row.enclosesCorners && row.resists) { rows = n; break }
            n++
        }
        // The item 6 minimum raises the count; it never removes a row the concrete needs.
        if (minReach != null) {
            val needed = ceil((minReach - shortSide / 2.0) / s).toInt()
            if (needed > rows) rows = min(needed, MAX_STUD_ROWS)
        }
        if (rows < 2) rows = 2
        // One count, one outline: the schedule is drawn on the perimeter that was checked.
        return at(rows)
    }

    /** Interface entry: interior column, vu already includes any moment-transfer factor. */
    override fun checkPunchingShear(
        vu: Double, fcu: Double, fy: Double,
        slabThickness: Double, dropThickness: Double,
        columnWidth: Double, columnDepth: Double,
        cover: Double
    ): FlatSlabDesign.PunchingShearResult =
        punchingCheck(vu, fcu, fy, slabThickness, dropThickness, columnWidth, columnDepth, cover, PanelType.INTERIOR, null)

    fun punchingCheck(
        vu: Double, fcu: Double, fy: Double,
        slabThickness: Double, dropThickness: Double,
        columnWidth: Double, columnDepth: Double,
        cover: Double, panelType: PanelType, edgeOffsetMm: Double?,
        longSpanMm: Double? = null, shortSpanMm: Double? = null,
        /** Distance from the cover datum to the depth the punching section is measured to, mm. The flat-slab design
         *  passes the mean of its two directions' bar depths here (4-2-4-3 defines one d and does not say what to do
         *  when the two directions carry different bars). The default is the phi12 the engine used to assume, for a
         *  caller that has no design to read the bar from. */
        topBarDepthMm: Double = ASSUMED_BAR_DIA / 2.0
    ): FlatSlabDesign.PunchingShearResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("slabThickness", slabThickness)
        InputGuard.positive("columnWidth", columnWidth)
        InputGuard.positive("columnDepth", columnDepth)

        val h = slabThickness + max(dropThickness, 0.0)
        // d as the caller hands it in: the designed bar's depth, or the mean of the two directions in the flat-slab
        // design path, where the engine used to assume a phi12 whatever it had designed. Eq 4-44/4-46 put that depth
        // into both bo and vc.
        val d = h - cover - topBarDepthMm
        // Critical section at d/2 from the loaded area (Fig 4-13). A side that runs out to a free edge stops d/2
        // from the column face, so it enters as c + d/2; only a side that passes right round the column carries
        // the full c + d. Interior: bo = 2 (c1 + d) + 2 (c2 + d). Edge, with the free edge taken perpendicular to
        // the shorter side: bo = 2 c1 + c2 + 2 d. Corner: bo = c1 + c2 + d.
        val shortSide = min(columnWidth, columnDepth)
        val longSide = max(columnWidth, columnDepth)
        val bo = when (panelType) {
            PanelType.INTERIOR -> 2.0 * (columnWidth + d) + 2.0 * (columnDepth + d)
            PanelType.EDGE -> 2.0 * shortSide + longSide + 2.0 * d
            PanelType.CORNER -> columnWidth + columnDepth + d
        }
        val alpha = when (panelType) { PanelType.INTERIOR -> 4.0; PanelType.EDGE -> 3.0; PanelType.CORNER -> 2.0 }
        val lambdaS = min(1.0, (1000.0 / d).pow(0.25))
        val rootF = sqrt(fcu / GAMMA_C)
        val aSide = min(columnWidth, columnDepth)
        val bSide = max(columnWidth, columnDepth)
        val qa = 0.8 * lambdaS * (alpha * d / bo + 0.2) * rootF          // Eq 4-46-a
        val qb = 0.316 * lambdaS * (0.5 + aSide / bSide) * rootF         // Eq 4-46-b
        val qc = 0.316 * lambdaS * rootF                                  // Eq 4-46-c
        val qcup = min(min(qa, min(qb, qc)), 1.70)                        // cap 1.70 N/mm2, binds only above fcu = 43.4 MPa
        val vc = qcup * bo * d / 1000.0
        val qu = vu * 1000.0 / (bo * d)                                   // Eq 4-44 (vu includes beta)
        val util = if (vc > 0) vu / vc else 2.0
        // vc = 0 means no concrete capacity was formed for this section, so the 2.0 above is a placeholder, not a
        // ratio. The guard cannot fire with the inputs this engine accepts, and it is marked anyway.
        val vcNotFormed = vc <= 0.0
        val vcNotFormedCheck = if (vcNotFormed) fsT(
            "قص الثقب: تعذّر تكوين مقاومة الخرسانة vc لهذا المقطع، فلا توجد نسبة (ECP 203 Eq 4-46)",
            "punching shear: the concrete capacity vc could not be formed for this section, so there is no ratio (ECP 203 Eq 4-46)"
        ) else null
        if (qu <= qcup) {
            return PunchingShearResult(vu, vc, bo, d, true, util, false, 0.0, 0.0, 0, 0.0,
                utilizationIsFailureMarker = vcNotFormed, utilizationMarkerCheck = vcNotFormedCheck)
        }
        // Reinforced section, Eq 4-47. 4-26 item ب opens this case only where the slab reinforced with punching
        // stirrups is at least 250 mm thick, so the gate reads slabThickness: the quantity the item bounds is the slab
        // thickness, not a slab plus a drop. h above still sets d, bo and every capacity in this section, and the drop
        // still deepens them: this is the 250 mm gate and nothing else.
        val qMax = 0.45 * rootF                                           // Eq 4-47-c
        val qConc = 0.12 * lambdaS * rootF
        if (slabThickness < 250.0) {
            return PunchingShearResult(vu, vc, bo, d, false, util, true, 0.0, 0.0, 0, 0.0,
                utilizationIsFailureMarker = vcNotFormed, utilizationMarkerCheck = vcNotFormedCheck,
                studsNotOpened = String.format(
                    fsT("ECP 203 \u200e4-26\u200e البند ب: لا يُفتح حساب القص الناقب المسلح بكانات لأن سمك البلاطة %.0f مم أقل من 250 مم التي يشترطها البند. والبند يقيد سمك البلاطة وحدها، فلا تُضاف سماكة لوحة السقوط (%.0f مم) إلى السماكة المقارَنة",
                        "ECP 203 4-26 item b: the punching case reinforced with stirrups is not opened because the slab thickness is %.0f mm, below the 250 mm the item requires. The item bounds the slab thickness alone, so the drop thickness (%.0f mm) is not added to the thickness compared"),
                    slabThickness, max(dropThickness, 0.0)))
        }
        if (qu > qMax) {
            return PunchingShearResult(vu, vc, bo, d, false, util, true, 0.0, 0.0, 0, 0.0,
                utilizationIsFailureMarker = vcNotFormed, utilizationMarkerCheck = vcNotFormedCheck,
                studsNotOpened = String.format(
                    fsT("ECP 203 Eq \u200e4-47-c\u200e: لا يُفتح حساب القص الناقب المسلح بكانات لأن الإجهاد المطلوب qu = %.2f N/mm2 يتجاوز الحد الأعلى qMax = %.2f N/mm2",
                        "ECP 203 Eq 4-47-c: the punching case reinforced with stirrups is not opened because the demand qu = %.2f N/mm2 exceeds the cap qMax = %.2f N/mm2"),
                    qu, qMax))
        }
        val s = floor(d / 2.0 / 5.0) * 5.0                                // s <= d/2 (Fig 4-14)
        val fyS = min(fy, STUD_FY_CAP)
        val qsupReq = max(qu - qConc, 0.0)
        val nPerLine = ceil(bo / s).toInt()
        var dia = 0.0
        var qsupProv = 0.0
        for (cand in listOf(8.0, 10.0, 12.0, 14.0, 16.0)) {
            val ast = nPerLine * PI * cand * cand / 4.0
            val qs = ast * fyS / (s * bo * GAMMA_S)                        // Eq 4-47-b
            if (qs >= qsupReq) { dia = cand; qsupProv = qs; break }
        }
        if (dia == 0.0) return PunchingShearResult(vu, vc, bo, d, false, util, true, 0.0, 0.0, 0, 0.0,
            utilizationIsFailureMarker = vcNotFormed, utilizationMarkerCheck = vcNotFormedCheck)
        // Reinforced zone must reach the perimeter where concrete alone resists: bo_out = vu/(qcup d). The outline
        // is the Fig 4-14 polygon for this column position (see [outerSectionRows]).
        val position = when (panelType) {
            PanelType.INTERIOR -> ColumnPosition.INTERIOR
            PanelType.EDGE -> ColumnPosition.EDGE
            PanelType.CORNER -> ColumnPosition.CORNER
        }
        val outer = outerSectionRows(
            vu, d, s, columnWidth, columnDepth, lambdaS, rootF, aSide, bSide, position, edgeOffsetMm,
            longSpanMm, shortSpanMm
        )
        val lines = outer.rows
        val cap = min(qConc + qsupProv, qMax) * bo * d / 1000.0
        return PunchingShearResult(
            vu, vc, bo, d, true, util, true, dia, s, lines, cap,
            outerBo = outer.boMm, outerVc = outer.qcupOut * outer.boMm * d / 1000.0,
            utilizationIsFailureMarker = vcNotFormed, utilizationMarkerCheck = vcNotFormedCheck
        )
    }

    // ══════════════════════════════════════════════════════════════
    // FLEXURE: K-method, ECP 203-2025 Ch.4 (Table 4-1 via ECPBeam.kMax)
    // ══════════════════════════════════════════════════════════════

    override fun designReinforcement(
        moment: Double, fcu: Double, fy: Double,
        effectiveDepth: Double, stripWidth: Double,
        cover: Double
    ): FlatSlabDesign.ReinforcementDesign =
        designReinforcementH(moment, fcu, fy, effectiveDepth, stripWidth, effectiveDepth + cover + ASSUMED_BAR_DIA / 2.0)

    /** Min. steel ratio on the actual concrete area b x h: 6-2-1-2-3 item 1, taken from the shared
     *  [EcpMinSteel] rule: max(0.6/fy, 0.25 % mild | 0.15-0.18 % high grade). The clause is written for solid slabs
     *  and is applied to the flat slab exactly as before; the value is unchanged. */
    fun minSteelRatio(fcu: Double, fy: Double): Double = EcpMinSteel.ratioSlab(fcu, fy)

    fun designReinforcementH(
        moment: Double, fcu: Double, fy: Double,
        effectiveDepth: Double, stripWidth: Double, totalDepth: Double
    ): FlatSlabDesign.ReinforcementDesign {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("effectiveDepth", effectiveDepth)
        InputGuard.positive("stripWidth", stripWidth)
        val b = stripWidth
        val minAs = minSteelRatio(fcu, fy) * b * totalDepth
        val fs = fy / GAMMA_S
        val mu = max(moment, 0.0) * 1e6

        fun asFor(d: Double): Double {
            if (mu <= 0.0) return 0.0
            val k = mu / (fcu * b * d * d)
            val disc = 0.25 - k / 0.893
            val z = min(if (disc > 0) d * (0.5 + sqrt(disc)) else 0.7 * d, 0.95 * d)
            return mu / (fs * z)
        }
        // Pick the smallest bar with spacing >= 100 mm (selection practice, not a code value); d reduced for the bar actually chosen.
        var chosen = 8.0; var asReq = 0.0; var asDes = 0.0; var spacing = getMaxBarSpacing(); var isMin = false
        for (dia in listOf(8.0, 10.0, 12.0, 14.0, 16.0, 18.0, 20.0)) {
            val d = effectiveDepth + ASSUMED_BAR_DIA / 2.0 - dia / 2.0
            val req = asFor(d)
            val des = max(req, minAs)
            val area = PI * dia * dia / 4.0
            val s = min(area * b / des, getMaxBarSpacing())
            chosen = dia; asReq = req; asDes = des; spacing = floor(s / 5.0) * 5.0; isMin = req < minAs
            if (s >= 100.0) break
        }
        spacing = spacing.coerceAtLeast(50.0)
        val area = PI * chosen * chosen / 4.0
        val provided = area * b / spacing
        return ReinforcementDesign(
            asRequired = asReq.coerceAtLeast(if (isMin) minAs else asReq),
            asProvided = provided, barDia = chosen, barSpacing = spacing,
            barsCount = max(1, floor(b / spacing).toInt()), isMinSteel = isMin
        )
    }

    private fun designRebarForResult(
        moment: Double, fcu: Double, fy: Double,
        effectiveDepth: Double, stripWidth: Double, totalDepth: Double,
        cover: Double,
        warnList: MutableList<Warn>,
        codeNotes: MutableList<String>,
        overReinf: MutableList<String>,
        label: String
    ): RebarResult {
        val kMaxVal = ECPBeam.kMax(fy)
        val k = moment * 1e6 / (fcu * stripWidth * effectiveDepth * effectiveDepth)
        if (k > kMaxVal) {
            overReinf.add(label)
            warnFmt(warnList, "%s: K=%.3f > Kmax=%.3f (Table 4-1): يلزم حديد ضغط، زِد السماكة", "%s: K=%.3f > Kmax=%.3f (Table 4-1): compression steel needed, increase thickness", label, k, kMaxVal)
        }
        val design = designReinforcementH(moment, fcu, fy, effectiveDepth, stripWidth, totalDepth)
        if (design.isMinSteel) {
            codeNotes.add(String.format(fsT("%s: الحد الأدنى للتسليح هو الحاكم (As,min=%.0f mm2)، phi%d@%dmm", "%s: min. steel governs (As,min=%.0f mm2), phi%d@%dmm"), label, design.asProvided, design.barDia.toInt(), design.barSpacing.toInt()))
        } else {
            codeNotes.add(String.format("%s: As_req=%.0f, As_prov=%.0f mm2, phi%d@%dmm", label, design.asRequired, design.asProvided, design.barDia.toInt(), design.barSpacing.toInt()))
        }
        val req = max(design.asRequired, 0.0)
        return RebarResult(
            bars = design.barsCount, diameter = design.barDia.toInt(), spacing = design.barSpacing.toInt(),
            providedArea = design.asProvided, requiredArea = req,
            ratio = if (req > 0) design.asProvided / req else 1.0
        )
    }

    // ══════════════════════════════════════════════════════════════
    // DEFLECTION (ECP 203-2025 4-3-1, printed pp.4-60..4-66)
    // ══════════════════════════════════════════════════════════════

    /**
     * Effective-inertia deflection per 4-3-1-1: Ie Eq 4-70,
     * Mcr = fctr.Ig/yt with fctr = 0.6 sqrt(fcu) (Eqs 4-71-a/b, p.4-61, fy <= 500),
     * long-term alpha = xi/(1+50 mu') with xi = 2.0 (>= 5 years), mu' = 0 (Eq 4-73, p.4-62)
     * applied to the full load (conservative), total limit L/250 (Eq 4-74, p.4-63).
     * Ec = 4400 sqrt(fcu) (4-1-1-1). Values per 1-m strip; midspan Ie over the whole
     * span (conservative for continuous panels, cf. Eqs 4-72-a/b, p.4-61).
     */
    override fun checkDeflection(
        span: Double, slabThickness: Double,
        fcu: Double, fy: Double,
        serviceMoment: Double, effectiveDepth: Double,
        providedAs: Double
    ): FlatSlabDesign.DeflectionResult {
        val Ec = 4400.0 * sqrt(fcu)
        val Ig = 1000.0 * slabThickness.pow(3) / 12.0
        val n = ES / Ec
        val fctr = 0.6 * sqrt(fcu)                                 // Eq 4-71-b
        val Mcr = fctr * Ig / (slabThickness / 2.0) / 1e6          // kN.m/m, Eq 4-71-a
        // Icr: cracked transformed section of the 1-m strip (b = 1000), neutral axis x from b x^2/2 = n As (d - x);
        // not above Ig.
        val nAs = n * providedAs
        val xCr = if (nAs > 0.0) (-nAs + sqrt(nAs * nAs + 2.0 * 1000.0 * nAs * effectiveDepth)) / 1000.0 else 0.0
        val Icr = min(1000.0 * xCr.pow(3) / 3.0 + nAs * (effectiveDepth - xCr).pow(2), Ig)
        val Ma = serviceMoment
        val Ie = if (Ma > Mcr && Mcr > 0.0) {
            val r = min((Mcr / Ma).pow(3), 1.0)
            r * Ig + (1.0 - r) * Icr
        } else Ig
        val immediate = if (Ec > 0 && Ie > 0) 5.0 * Ma * 1e6 * span.pow(2) / (48.0 * Ec * Ie) else 0.0
        val alpha = 2.0                                            // Eq 4-73: xi = 2.0, mu' = 0
        val longTerm = immediate * (1.0 + alpha)
        val allowable = span / 250.0                               // Eq 4-74
        return DeflectionResult(
            immediate = immediate, longTerm = longTerm, allowable = allowable,
            isSafe = longTerm <= allowable,
            ratio = if (allowable > 0) longTerm / allowable else 0.0
        )
    }

    // ══════════════════════════════════════════════════════════════
    // MINIMUM THICKNESS: Table 6-3
    // ══════════════════════════════════════════════════════════════

    override fun getMinimumThickness(
        clearSpan: Double, transverseSpan: Double,
        hasDropPanel: Boolean, fcu: Double, fy: Double
    ): Double = getMinimumThickness(clearSpan, transverseSpan, hasDropPanel, fcu, fy, true)

    /** Longer clear span governs; exterior panel uses the "no edge beam" column (conservative). */
    fun getMinimumThickness(
        clearSpan: Double, transverseSpan: Double,
        hasDropPanel: Boolean, fcu: Double, fy: Double, exterior: Boolean
    ): Double = max(clearSpan, transverseSpan) / table63Divisor(fy, exterior, hasDropPanel)

    // ══════════════════════════════════════════════════════════════
    // CODE LIMITS
    // ══════════════════════════════════════════════════════════════

    override fun getMinCover(): Double = 25.0

    /** ECP 203-2025 6-2-1-3-4-a: main bar spacing <= 200 mm in moment zones. */
    override fun getMaxBarSpacing(): Double = 200.0

    override fun getMinReinforcementRatio(fy: Double): Double = max(0.6 / fy, 0.0015)

    override fun getCodeName(): String = "ECP 203"

    override fun getFactoredLoad(deadLoad: Double, liveLoad: Double): Double {
        // ECP 203 3-2-1-1 Eq [3-1]: Wu = 1.40 DL + 1.60 LL, read from CodeProvisions, the one object that holds it.
        val gravity = CodeProvisions.forCode(DesignCode.ECP)
        return gravity.loadFactorDead * deadLoad + gravity.loadFactorLive * liveLoad
    }
}
