package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.column.ColumnSectionArea
import com.civileg.app.domain.calculations.utils.ColumnSteelTakeoff
import com.civileg.app.utils.ElementDxfDrawings.Detailing
import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.PunchingPerimeter
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ColumnDesign
import com.civileg.app.domain.calculations.column.PunchingSlabBar
import com.civileg.app.domain.calculations.exposure.CoverOutcome
import com.civileg.app.domain.calculations.exposure.EcpColumnCover
import com.civileg.app.domain.calculations.exposure.EcpColumnInputs
import com.civileg.app.domain.calculations.exposure.EcpCoverGroup
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.usecases.AnalyzeRebarInventory
import kotlin.math.*

// ──────────────────────────────────────────────────────────────────────────────
// بيانات إضافية للدوال الجديدة (New Data Classes)
// ──────────────────────────────────────────────────────────────────────────────

/**
 * توزيع أسياخ التسليح في المقطع
 * Bar configuration for interaction diagram generation
 */
enum class BarConfiguration(val displayNameAr: String) {
    SYMMETRIC("تسليح متماثل / Symmetric"),
    ONE_FACE("تسليح وجه واحد / Single Face"),
    TWO_FACES("تسليح وجهين / Two Faces"),
    PERIMETER("تسليح محيطي / Perimeter")
}

/**
 * نقطة على منحنى التفاعل P-M
 * A single point on the interaction diagram (φPn vs φMn)
 */
data class InteractionDiagramPoint(
    val phiPn: Double,           // kN - factored axial capacity (φ × Pn)
    val phiMn: Double,           // kN.m - factored moment capacity (φ × Mn)
    val c: Double,               // mm - neutral axis depth
    val epsilonT: Double,        // tensile strain in extreme tension steel
    val phi: Double,             // strength reduction factor (α per ECP)
    val isTensionControlled: Boolean  // εt ≥ εy ?
)

class ECPAdvancedColumn(
    /**
     * The ECP cover inputs the page collected: the exposure class of the tension surface (Table 4-11), fcu, and the
     * durability row the engineer picked from Tables 2-21 to 2-23. The cover this design is sized on is read from them
     * once, in the initializer below, so the steel that is sized, the capacity that is checked and the sentence the
     * sheet prints all carry one number.
     *
     * Null keeps the engine constant and says so on the sheet: a caller that predates the page input still designs,
     * and the note below prints the constant, names the row it is, and states that Table 4-13 was not read. A page that
     * collects the class always passes it, so the constant cannot stand in silently for a class a reader chose.
     */
    ecpCover: EcpColumnInputs? = null
) : ColumnDesign {

    /**
     * The cover this design is sized on, mm: the number the tables gave, or the engine constant when no class was
     * chosen. It is the value [baseDesign] is constructed with, and it is readable so a test can hold the read to the
     * design instead of to the sentence that describes it.
     */
    val coverMm: Double

    /** The sentence that says which table and row gave [coverMm]. Every design this engine returns carries it. */
    private val coverNote: String

    /** Whether the cover was read from the code's tables, or is the engine constant standing in for them. */
    private val coverChosen: Boolean = ecpCover != null

    init {
        if (ecpCover == null) {
            coverMm = COVER
            coverNote =
                "COVER ${fmt(COVER)} mm: ECP 203 Table 4-13 was not read, because this design was given no " +
                    "exposure class and no durability row of Tables 2-21 to 2-23. ${fmt(COVER)} mm is the engine " +
                    "constant this path has always used, and it is Table 2-21's last row - cycles of wetting and " +
                    "drying - standing for every environment: above the print for a dry column, below it for a " +
                    "chloride or sea-water one, and below Table 4-13 itself in the one cell where the table asks " +
                    "for more than this constant - exposure class 4 at fcu 25 N/mm2 or below, where the column " +
                    "group prints 45. So the direction is not one way: on a dry column this note over-covers, and " +
                    "on a class 4 column at that strength it under-covers by 5 mm. / " +
                    "الغطاء ${fmt(COVER)} مم: لم يُقرأ جدول 4-13 من الكود المصري 203، لأن هذا التصميم لم يُعطَ قسم " +
                    "تعرض ولا صف متانة من الجداول 2-21 إلى 2-23. والقيمة ${fmt(COVER)} مم هي ثابت المحرك الذي " +
                    "استُخدم دائماً، وهي الصف الأخير من جدول 2-21 - دورات من البلل والجفاف - قائماً مقام كل بيئة: " +
                    "أعلى من المطبوع لعمود جاف، وأقل منه لعمود معرض للكلوريدات أو لماء البحر، " +
                    "وأقل من جدول 4-13 نفسه في الخلية الوحيدة التي يطلب فيها الجدول أكثر من هذا الثابت: " +
                    "قسم التعرض الرابع عند fcu تساوي 25 ن/مم2 أو أقل، حيث تطبع مجموعة الأعمدة 45. " +
                    "فالاتجاه ليس واحداً: على عمود جاف يزيد هذا الغطاء، وعلى عمود من القسم الرابع عند " +
                    "تلك المقاومة يقل بمقدار 5 مم."
        } else {
            val read = EcpColumnCover.cover(
                ecpCover.exposureClass,
                ecpCover.fcuNmm2,
                ECPColumn.NOMINAL_BAR_MM,
                ecpCover.durability,
                EcpCoverGroup.GENERAL
            )
            when (read) {
                is CoverOutcome.Cover -> {
                    coverMm = read.mm
                    coverNote =
                        "COVER ${fmt(read.mm)} mm: ${read.governingTable} - ${read.governingRow}. Both sources are " +
                            "minimums, so the larger governs: Table 4-13 in the group for all elements except walls " +
                            "and solid slabs, keyed on the exposure class of the tension surface and on fcu, and the " +
                            "floor of clause 2-4-3-2-7 against Tables 2-21 to 2-23. Table 4-13's footnote also makes " +
                            "the cover not less than the largest bar, applied here at the " +
                            "${fmt(ECPColumn.NOMINAL_BAR_MM)} mm bar this engine's diagram assumes before a bar is " +
                            "chosen: no value in the column group of Table 4-13 is below that diameter, so the " +
                            "footnote changes nothing on this path today, and it will bite once the design places a " +
                            "bar and names it. / " +
                            "الغطاء ${fmt(read.mm)} مم: ${read.governingTable} - ${read.governingRow}. والمصدران حدان " +
                            "أدنيان فالأكبر حاكم: جدول 4-13 في مجموعة كل العناصر عدا الحوائط والبلاطات المصمتة، " +
                            "مقروءاً من قسم تعرض سطح الشد ومن fcu، وحد البند 2-4-3-2-7 مقابل الجداول 2-21 إلى 2-23. " +
                            "وحاشية جدول 4-13 تجعل الغطاء لا يقل عن أكبر سيخ، وهي مطبقة هنا عند السيخ " +
                            "${fmt(ECPColumn.NOMINAL_BAR_MM)} مم الذي يفترضه منحنى هذا المحرك قبل اختيار السيخ: ولا " +
                            "قيمة في مجموعة الأعمدة بجدول 4-13 تقل عن ذلك القطر، فالحاشية لا تغير شيئاً على هذا " +
                            "المسار اليوم، وستؤثر عندما يضع التصميم سيخاً ويسميه."
                }
                is CoverOutcome.Refused -> throw IllegalArgumentException(read.reasonEn)
            }
        }
    }

    /** A whole number prints without a decimal tail, so the sheet reads 35 mm and not 35.0 mm. */
    private fun fmt(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

    private val baseDesign = ECPColumn(coverMm = coverMm)

    /**
     * تصميم متقدم للأعمدة بجميع أنواعها حسب الكود المصري ECP 203
     */
    fun designAdvancedColumn(
        columnType: ColumnType,
        fcu: Double,
        fy: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        unsupportedLength: Double,  // m
        endConditions: ColumnEndConditions,
        connectedSlab: ConnectedSlabType,
        hasCap: Boolean,
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        columnPlacement: ColumnPlacement,
        /**
         * Whether the column is part of a braced building (مقيد) or an unbraced one (غير مقيد). Required, with no
         * default: Tables 6-7 and 6-8 are indexed by it - 15/30 rectangular braced against 10/23 unbraced, 12/25
         * against 8/18 circular, 50/100 against 35/70 general - and the Table 6-9 extension rows are picked by it too.
         * A default here would be a design decision, and the favourable one: a braced column is allowed a slimmer
         * section than the same column unbraced, so assuming braced for an unbraced member understates the second-order
         * effect it is exposed to. The page refuses to design until it is chosen.
         */
        braced: Boolean,
        /**
         * The thickness of the slab this column punches through, mm. Null when the page did not collect one, and the
         * punching check then reports that it was not evaluated rather than computing on a default: a capacity formed
         * on a slab nobody entered looks exactly like the design's own number, and a reader has no way to see the
         * assumption inside it.
         */
        slabDepthMm: Double? = null,
        /** The slab's bar diameter, mm, when the page collected one: the half bar the effective depth is short by. */
        slabBarDiameterMm: Double? = null
    , barDiameterMm: Double = ECPColumn.NOMINAL_BAR_MM
    ): AdvancedColumnResult {
        val first = designAt(
            columnType = columnType,
            fcu = fcu,
            fy = fy,
            axialLoad = axialLoad,
            momentX = momentX,
            momentY = momentY,
            unsupportedLength = unsupportedLength,
            endConditions = endConditions,
            connectedSlab = connectedSlab,
            hasCap = hasCap,
            inventory = inventory,
            loadCombination = loadCombination,
            columnPlacement = columnPlacement,
            braced = braced,
            slabDepthMm = slabDepthMm,
            slabBarDiameterMm = slabBarDiameterMm, barDiameterMm = barDiameterMm
        )
        // 6-4-5-1 and the steel's centroid: the bar is an output of this design, so the first pass forms d' at the
        // bar the diagram assumes and, if the design prints a different bar, the pass is run once more at that bar.
        // Bounded at two passes, and the second one is skipped when the bar came back as the nominal one, which is
        // the majority of designs. Two passes rather than a loop: the bar set is five diameters and the change in d'
        // is at most 2.5 mm, so a third pass cannot move the bar again in practice, and the sheet prints the bar the
        // second pass is at.
        val printedBar = first.reinforcementResult.barDiameter
        if (barDiameterMm != ECPColumn.NOMINAL_BAR_MM || printedBar == ECPColumn.NOMINAL_BAR_MM) return first
        return designAt(
            columnType = columnType,
            fcu = fcu,
            fy = fy,
            axialLoad = axialLoad,
            momentX = momentX,
            momentY = momentY,
            unsupportedLength = unsupportedLength,
            endConditions = endConditions,
            connectedSlab = connectedSlab,
            hasCap = hasCap,
            inventory = inventory,
            loadCombination = loadCombination,
            columnPlacement = columnPlacement,
            braced = braced,
            slabDepthMm = slabDepthMm,
            slabBarDiameterMm = slabBarDiameterMm, barDiameterMm = printedBar
        )
    }

    private fun designAt(
        columnType: ColumnType,
        fcu: Double,
        fy: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        unsupportedLength: Double,  // m
        endConditions: ColumnEndConditions,
        connectedSlab: ConnectedSlabType,
        hasCap: Boolean,
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        columnPlacement: ColumnPlacement,
        /**
         * Whether the column is part of a braced building (مقيد) or an unbraced one (غير مقيد). Required, with no
         * default: Tables 6-7 and 6-8 are indexed by it - 15/30 rectangular braced against 10/23 unbraced, 12/25
         * against 8/18 circular, 50/100 against 35/70 general - and the Table 6-9 extension rows are picked by it too.
         * A default here would be a design decision, and the favourable one: a braced column is allowed a slimmer
         * section than the same column unbraced, so assuming braced for an unbraced member understates the second-order
         * effect it is exposed to. The page refuses to design until it is chosen.
         */
        braced: Boolean,
        /**
         * The thickness of the slab this column punches through, mm. Null when the page did not collect one, and the
         * punching check then reports that it was not evaluated rather than computing on a default: a capacity formed
         * on a slab nobody entered looks exactly like the design's own number, and a reader has no way to see the
         * assumption inside it.
         */
        slabDepthMm: Double? = null,
        /** The slab's bar diameter, mm, when the page collected one: the half bar the effective depth is short by. */
        slabBarDiameterMm: Double? = null
    , barDiameterMm: Double
    ): AdvancedColumnResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        if (fy > EcpColumnRules.COLUMN_FY_LIMIT_MPA + 1e-9) throw IllegalArgumentException(EcpColumnRules.columnFyAboveLimit(fy))
        InputGuard.positive("unsupportedLength", unsupportedLength)
        InputGuard.nonNegative("axialLoad", axialLoad)
        InputGuard.notNull("columnType", columnType)
        when (columnType) {
            is ColumnType.Rectangular -> { InputGuard.positive("width", columnType.width); InputGuard.positive("depth", columnType.depth) }
            is ColumnType.Circular -> InputGuard.positive("diameter", columnType.diameter)
            else -> {}
        }
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        // Where the cover came from, on every design this engine returns: a reader who sees 40 mm and no row cannot
        // tell whether the app chose it or the code did.
        codeNotes.add(coverNote)
        // A design whose cover nobody chose goes on the warnings list as well as the notes: the constant is a number
        // that looks plausible, so the one surface it must not be quiet on is the one a reader skims for what is wrong.
        if (!coverChosen) warnings.add(
            "Cover not read from ECP 203: no exposure class and no durability row were supplied, so this design " +
                "is sized on the ${fmt(COVER)} mm engine constant, which is Table 2-21's last row standing for every " +
                "environment. Do not read this design as verified for cover. / " +
                "الغطاء لم يُقرأ من الكود المصري 203: لم يُعطَ قسم تعرض ولا صف متانة، فالتصميم مبني على ثابت " +
                "المحرك ${fmt(COVER)} مم، وهو الصف الأخير من جدول 2-21 قائماً مقام كل بيئة. لا تقرأ هذا التصميم " +
                "متحققاً من الغطاء."
        )
        codeNotes.add(CodeReference.ECP.COLUMN_AXIAL)
        codeNotes.add(CodeReference.ECP.COLUMN_REINFORCEMENT_MIN)
        
        // المساحة الكلية
        val Ag = columnType.getGrossArea()
        
        // طول العمود الفعال
        //
        // ECP 203-2025 6-4-5-1: He comes from Eq 6-33a/b (braced) or 6-34a/b (unbraced) with the two
        // end-stiffness ratios alpha of Eq 6-35, and the clause fixes the range - alpha is 10 at a hinged end and 1 at a
        // fully fixed one. That is the mechanism the columns page runs, through the same EcpColumnRules selection, so
        // the two pages form one effective length for one column.
        //
        // What this replaced, and why it was wrong: the length used to be max(top, bottom) of
        // EndCondition.effectiveLengthFactor, i.e. 0.65 for a fixed end. Item 3 of the same clause permits Tables 6-10a
        // and 6-10b as an ALTERNATIVE to the alpha equations, and their braced ratio for a fixed-fixed column is 0.75,
        // not 0.65; the alpha equation gives 0.80. So 0.65 was in neither permitted route - it is the ACI alignment
        // chart value - and it understated He, and therefore Madd, on every fixed-ended ECP column. The table route is
        // still open and needs an input this page does not collect: whether the beams at the joint are at least as deep
        // as the column dimension, which is what separates the table's case 1 from case 2.
        val hoMm = unsupportedLength * 1000.0
        val alphaTop = EcpColumnRules.alphaForEndCondition(endConditions.topCondition)
        val alphaBottom = EcpColumnRules.alphaForEndCondition(endConditions.bottomCondition)
        val effectiveLength = if (alphaTop != null && alphaBottom != null) {
            if (braced) EcpColumnRules.effectiveLengthBraced(hoMm, alphaTop, alphaBottom)
            else EcpColumnRules.effectiveLengthUnbraced(hoMm, alphaTop, alphaBottom)
        } else {
            // A partially fixed or a free end has no alpha on the clause's range, so this column keeps the end factor
            // and the note says which number came from where. Stated rather than defaulted: a silent fallback here
            // would be a second mechanism running inside a page that says it runs one.
            codeNotes.add(
                "He is formed from the end factor, not from Eq 6-33: this app's alpha convention (1 fully fixed to 10 " +
                    "hinged, 6-4-5-1) has no value for a partially fixed or a free end."
            )
            max(endConditions.topCondition.effectiveLengthFactor,
                endConditions.bottomCondition.effectiveLengthFactor) * hoMm
        }
        
        // نصف القطر الدوراني (Radius of Gyration)
        val radiusOfGyration = when (columnType) {
            is ColumnType.Rectangular -> EcpColumnRules.radiusRect(min(columnType.width, columnType.depth))
            is ColumnType.Circular -> columnType.diameter / 4
            is ColumnType.LShaped -> columnType.thickness / sqrt(12.0)
            else -> sqrt(Ag / 12.0)
        }
        
        val slendernessRatio = when (columnType) {
            is ColumnType.Rectangular -> effectiveLength / min(columnType.width, columnType.depth)
            is ColumnType.Circular -> effectiveLength / columnType.diameter
            else -> effectiveLength / radiusOfGyration
        }
        // Table 6-7 (short-column limit) and Table 6-8 (upper limit for a slender column), each section type on its own
        // definition (6-4-4) and each bracing condition on its own row: braced gives lambda_t / lambda_b 15 and 30,
        // lambda_D 12 and 25, lambda_i 50 and lambda_u 100; unbraced gives 10 and 23, 8 and 18, 35 and 70.
        // One selection for both tables, so the short limit and the ceiling below cannot be read off different shapes.
        val slendernessShape = EcpColumnRules.slendernessShape(columnType)
        val limits = EcpColumnRules.slendernessLimits(braced = braced, shape = slendernessShape)
        val limit = limits.shortLimit
        
        val isSlender = slendernessRatio > limit
        if (isSlender) {
            warnings.add("⚠️ Slender column! Second-order effects (P-Delta) must be considered")
            codeNotes.add("ECP 203 6-4 / Table 6-7: Slenderness ratio λ=$slendernessRatio > $limit")
        }
        
        // The column's position is already an input of this page (it drives the punching perimeter), so the steel
        // ceiling the capacities are formed at reads it rather than assuming the interior column.
        val steelPosition = EcpColumnRules.steelPosition(columnPlacement.position)

        // ── ECP 203-2025 6-4-5-2: العزمة الإضافية من الانبعاج للأعمدة النحيفة ──
        // The additional-moment method of 6-4-5-2, one bending direction at a time. The page takes one moment per
        // axis and no end moments, so M1(end) = M2 (single curvature) in Eq 6-39: the app's own assumption, printed
        // as one below and not as a clause.
        // The side in the plane of bending is t of 6-37a: the depth for a moment about X, the width for Y. Both the
        // additional moment and the Table 6-8 ceiling below take it from here, so the two cannot disagree.
        val sectionDepth = when (columnType) {
            is ColumnType.Rectangular -> columnType.depth
            is ColumnType.Circular -> columnType.diameter
            else -> sqrt(Ag)
        }
        val sectionWidth = when (columnType) {
            is ColumnType.Rectangular -> columnType.width
            is ColumnType.Circular -> columnType.diameter
            else -> sqrt(Ag)
        }
        val (designMomentX, designMomentY) = if (isSlender) {
            val axisX = additionalMomentMethod(axialLoad, momentX, momentX, sectionDepth, effectiveLength, limit)
            val axisY = additionalMomentMethod(axialLoad, momentY, momentY, sectionWidth, effectiveLength, limit)
            codeNotes.add(String.format(
                "ECP 203 6-4-5-2: lambda = H0/t about X = %.0f/%.0f = %.2f and about Y = %.0f/%.0f = %.2f; " +
                    "delta = lambda^2 t/2000 = %.1f mm and %.1f mm (6-37a, 6-37b); Madd = P delta = %.1f and %.1f kN.m (6-36)",
                effectiveLength, sectionDepth, axisX.slenderness, effectiveLength, sectionWidth, axisY.slenderness,
                axisX.deflectionMm, axisY.deflectionMm, axisX.additionalMoment, axisY.additionalMoment
            ))
            codeNotes.add(String.format(
                "ECP 203 6-38, the largest of four: M2 = %.1f and %.1f, M1 + Madd = %.1f and %.1f, " +
                    "M1 + Madd/2 = %.1f and %.1f, P e_min = %.1f and %.1f kN.m; design moment = %.1f and %.1f kN.m, " +
                    "governed by %s about X and %s about Y",
                axisX.firstOrderMoment, axisY.firstOrderMoment,
                axisX.m1Critical + axisX.additionalMoment, axisY.m1Critical + axisY.additionalMoment,
                axisX.m1Critical + axisX.additionalMoment / 2.0, axisY.m1Critical + axisY.additionalMoment / 2.0,
                axisX.minEccentricityMoment, axisY.minEccentricityMoment,
                axisX.designMoment, axisY.designMoment, axisX.governing, axisY.governing
            ))
            codeNotes.add(
                "App assumption, not a clause: this page takes one moment per axis and no end moments, so " +
                    "M1(end) = M2 (single curvature) in Eq 6-39, and e_min is the minimum eccentricity of 6-4-3. " +
                    "افتراض من التطبيق وليس من البند: الصفحة تأخذ عزماً واحداً لكل اتجاه ولا تأخذ عزوم الأطراف، " +
                    "لذلك M1(الطرف) = M2 (انحناء بسيط) في المعادلة 6-39، وe_min هي اللامركزية الدنيا من البند 6-4-3"
            )
            codeNotes.add(
                "ECP 203 6-4-5-2-b: a column carrying a moment about one axis is designed as a biaxial column " +
                    "under 6-4-6 with the minor-axis first-order moment taken as zero. This page designs the entered " +
                    "moment about one axis; the biaxial check of 6-4-6 is a separate row and does not ride on this one. " +
                    "البند 6-4-5-2-ب: العمود المعرض لعزم حول محور واحد يُصمم كعمود بعزم مزدوج طبقاً للبند 6-4-6 " +
                    "مع اعتبار العزم الابتدائي حول المحور الثانوي مساوياً للصفر. هذه الصفحة تصمم العزم المُدخل حول " +
                    "محور واحد، وفحص العزم المزدوج طبقاً للبند 6-4-6 بند منفصل ولا يُحمَّل على هذا البند"
            )
            axisX.designMoment to axisY.designMoment
        } else {
            momentX to momentY
        }
        
        // حساب التسليح
        val reinforcementResult = when(columnType) {
            is ColumnType.Rectangular -> baseDesign.calculateReinforcement(
                fcu, fy, columnType.width, columnType.depth, axialLoad, designMomentX, designMomentY, loadCombination,
                circular = false, position = steelPosition, barDiameterMm = barDiameterMm
            )
            is ColumnType.Circular -> {
                // تقريب دائري لمربع مكافئ
                val side = sqrt(Ag)
                baseDesign.calculateReinforcement(fcu, fy, side, side, axialLoad, designMomentX, designMomentY, loadCombination,
                    circular = false, position = steelPosition,
                    slenderLambdaB = if (isSlender) slendernessRatio else null, barDiameterMm = barDiameterMm)
            }
            else -> {
                val side = sqrt(Ag)
                baseDesign.calculateReinforcement(fcu, fy, side, side, axialLoad, designMomentX, designMomentY, loadCombination,
                    circular = false, position = steelPosition,
                    slenderLambdaB = if (isSlender) slendernessRatio else null, barDiameterMm = barDiameterMm)
            }
        }

        // The axial capacity this page reports, and the number the 6-4-5-b load ratio is formed on: ECP 203 Eq 4-12-a at
        // the steel designed above, through the one function the columns page reads as well. It is formed here, after the
        // design, and on the provided steel - it used to be formed before the design on the default 0.8 per cent of Ag, so
        // the Capacity card printed a capacity for steel this column does not have (2.5 per cent of Ag on the worked case
        // in EcpColumnAxialCapacityOnePathTest, against the 0.8 the card was computed on), and it disagreed with the ratio
        // beside it that was already formed on the designed steel.
        val axialCapacity = baseDesign.nominalAxialCapacity(fcu, fy, columnType, Ag, reinforcementResult.astProvided, steelPosition)
        // The eccentricity the entered moments give, and the side the column bends about: the same pair the columns page
        // reads (e = sqrt(Mx^2 + My^2) / Pu, t the depth for a moment about X and the width for Y), so the domain the
        // clause below states is the one the columns page withholds this number in.
        val enteredEMm = if (axialLoad > 0.0) sqrt(momentX * momentX + momentY * momentY) * 1000.0 / axialLoad else 0.0
        val enteredTMm = if (abs(momentX) >= abs(momentY)) sectionDepth else sectionWidth
        
        // ── ECP 203-2025 6-4-5-أ: the Table 6-8 ceiling, and the 6-4-5-ب relaxation named and not applied ──
        // The ceiling is the number a design is read against, so it prints first, per shape and per axis. 6-4-5-ب
        // would relax that ceiling to Table 6-9 for a column meeting THREE conditions, as the clause prints them: axial
        // load and primary moments, e/t not above 0.05, and an ultimate load within the tabulated Pu,applied/Pu. This
        // page can establish the second and the third and not the first, so the relaxation is not applied and the limit
        // stays Table 6-8's. The columns page prints the same three conditions (CalculatorEngine.designColumn), so one
        // rule has one wording. Nothing here changes a capacity, and no screen file is touched.
        // A general section (L, T, composite, tubular) takes the table's third column, lambda_u = He/i, and has one
        // lambda rather than one per axis. Table 6-9 prints a rectangular set and a circular one and no row for
        // lambda_u, so that shape's sentences name no relaxation at all rather than naming one it cannot use.
        if (isSlender) {
            val circular = columnType is ColumnType.Circular
            val general = slendernessShape == EcpColumnRules.SlendernessShape.GENERAL
            val astProvided = reinforcementResult.astProvided
            val loadRatio = if (axialCapacity > 0.0) axialLoad / axialCapacity else Double.POSITIVE_INFINITY
            // e of 6-4-5-ب is the eccentricity of the first-order moment on that axis: e = M/Pu, t the depth there.
            val eX = if (axialLoad > 0.0) momentX * 1000.0 / axialLoad else Double.POSITIVE_INFINITY
            val eY = if (axialLoad > 0.0) momentY * 1000.0 / axialLoad else Double.POSITIVE_INFINITY
            val eOverTX = eX / sectionDepth
            val eOverTY = eY / sectionWidth
            val limit = limits.maxLimit
            val lambdaX = if (general) slendernessRatio else effectiveLength / sectionDepth
            val lambdaY = if (general) slendernessRatio else effectiveLength / sectionWidth
            val tableName = if (circular) "6-9-b" else "6-9-a"
            val shapeEn = if (circular) "circular section, lambda_D" else "rectangular section, lambda_t / lambda_b"
            val shapeAr = if (circular) "مقطع دائري، λD" else "مقطع مستطيل، λt / λb"
            // A general section has one lambda, lambda_u = He/i, not one per axis, so its ceiling sentence is its own
            // note below and the two-axis wording here stays the rectangular and circular one.
            val aboveX = lambdaX > limit + 1e-12
            val aboveY = lambdaY > limit + 1e-12
            val inside = !aboveX && !aboveY
            val ratioRow = EcpColumnRules.lambdaExtension(circular, braced = braced, loadRatio = loadRatio)
            val eOverTOk = eOverTX <= EcpColumnRules.extensionEccentricityLimit &&
                eOverTY <= EcpColumnRules.extensionEccentricityLimit
            val eTextEn = "%.3f about X (e = %.1f mm on t = %.0f mm) and %.3f about Y (e = %.1f mm on b = %.0f mm)"
                .format(eOverTX, eX, sectionDepth, eOverTY, eY, sectionWidth)
            val eTextAr = "%.3f حول X (e = %.1f مم على t = %.0f مم) و%.3f حول Y (e = %.1f مم على b = %.0f مم)"
                .format(eOverTX, eX, sectionDepth, eOverTY, eY, sectionWidth)
            val ratioTextEn = "%.2f on %.0f mm2 of steel (Pu = %.0f kN against %.0f kN applied)"
                .format(loadRatio, astProvided, axialCapacity, axialLoad)
            val ratioTextAr = "%.2f على %.0f مم2 من الحديد (Pu = %.0f كN مقابل %.0f كN مطبقة)"
                .format(loadRatio, astProvided, axialCapacity, axialLoad)
            val ratioVerdictEn = if (ratioRow == null) "the table has no row at that ratio"
                else "the table allows lambda up to %.0f there".format(ratioRow.lambda)
            val ratioVerdictAr = if (ratioRow == null) "لا يوجد في الجدول صف عند هذه النسبة"
                else "الجدول يسمح هناك بنحافة حتى %.0f".format(ratioRow.lambda)
            // The limits this page used, named for the shape it is on. A general section takes the third column of
            // Table 6-8 and has no Table 6-9 row to be relaxed to, so its sentence differs from the other two shapes.
            // The numbers printed here are the ones this column was actually read against, taken from the same two
            // sources the verdict used: [limit] is Table 6-8's ceiling for this shape and condition, and [ratioRow] is
            // the Table 6-9 row that condition selects, read at this column's own load ratio, so a column past the
            // table's only ratio gets no row instead of the row at ratio zero. They used to be a literal "30
            // rectangular, 25 circular; Table 6-9: 35 and 28", which is the BRACED set: an unbraced column was told
            // it had been read against 30 and 35 while the engine held it to 23 and 25, so the sheet contradicted the
            // number it applied.
            val shapeWordEn = if (circular) "circular" else "rectangular"
            val shapeWordAr = if (circular) "دائري" else "مستطيل"
            // The ratio is Double.POSITIVE_INFINITY when the section carries no capacity (see loadRatio above), and a
            // sheet that printed "no row at this column's load ratio of Infinity" would be stating a word where a
            // number belongs, in a sentence that claims to give the ratio. Where there is no number the clause names
            // the reason instead, which is what the relaxation sentence below already does when it prints no ratio.
            val noRowReasonEn = if (loadRatio.isFinite()) "at this column's load ratio of %.2f".format(loadRatio)
                else "at this column's load ratio, which is not formed because the section carries no axial capacity"
            val noRowReasonAr = if (loadRatio.isFinite()) "عند نسبة حمل %.2f".format(loadRatio)
                else "عند نسبة الحمل المحوري، وهي غير مكونة لأن المقطع لا يحمل مقاومة محورية"
            val limitsPhraseEn = if (general)
                "Table 6-8: %.0f for a general section, lambda_u = He/i, and Table 6-9 prints no general-section row, ".format(limit) +
                    "so 6-4-5-b has nothing to relax the ceiling to"
            else ratioRow?.let {
                "Table 6-8: %.0f for a %s section; Table 6-9: %.0f at a ratio of %.2f".format(
                    limit, shapeWordEn, it.lambda, it.maxLoadRatio)
            } ?: "Table 6-8: %.0f for a %s section; Table 6-9 has no row %s, ".format(
                limit, shapeWordEn, noRowReasonEn) + "so it prints no limit there"
            val limitsPhraseAr = if (general)
                "الجدول 6-8: %.0f لمقطع عام، λu = He/i، والجدول 6-9 لا يطبع صفاً لمقطع عام، ".format(limit) +
                    "فليس للبند 6-4-5-ب ما يخفف به الحد"
            else ratioRow?.let {
                "الجدول 6-8: %.0f لمقطع %s؛ والجدول 6-9: %.0f عند نسبة %.2f".format(
                    limit, shapeWordAr, it.lambda, it.maxLoadRatio)
            } ?: "الجدول 6-8: %.0f لمقطع %s؛ والجدول 6-9 لا يطبع صفاً %s، ".format(
                limit, shapeWordAr, noRowReasonAr) + "فليس فيه حد يطبع هناك"

            if (general) {
                val lambdaText = "%.0f/%.0f = %.2f".format(effectiveLength, radiusOfGyration, slendernessRatio)
                codeNotes.add(
                    "ECP 203 6-4-5-a / Table 6-8: the slenderness limit is %.0f for a general section (lambda_u = He/i, %s building); ".format(limit, if (braced) "braced" else "unbraced") +
                        "lambda_u = H0/i = $lambdaText, so the column is " +
                        (if (inside) "inside the limit" else "above the limit") + ". " +
                        " البند 6-4-5-أ / الجدول 6-8: حد النحافة %.0f لمقطع عام (λu = He/i، %s)؛ ".format(limit, if (braced) "مبنى مقيد" else "مبنى غير مقيد") +
                        "λu = H0/i = $lambdaText، والعمود " +
                        (if (inside) "داخل الحد" else "أعلى من الحد") + ". " +
                        "App assumption: a general section has no single t, so the 6-4-5-2 note below takes t = sqrt(Ag) for it and the lambda printed there is not this lambda_u. " +
                        "افتراض من التطبيق: المقطع العام ليس له t واحدة، فملاحظة البند 6-4-5-2 أدناه تأخذ t = sqrt(Ag) له، والنحافة المطبوعة هناك ليست λu هذه."
                )
            } else codeNotes.add(
                "ECP 203 6-4-5-a / Table 6-8: the slenderness limit is %.0f about X and %.0f about Y (%s, %s); "
                    .format(limit, limit, shapeEn, if (braced) "braced building" else "unbraced building") +
                    "lambda = H0/t = %.0f/%.0f = %.2f about X and H0/b = %.0f/%.0f = %.2f about Y, so the column is %s."
                        .format(effectiveLength, sectionDepth, lambdaX, effectiveLength, sectionWidth, lambdaY,
                            if (inside) "inside the limit about both axes" else "above the limit on at least one axis") +
                    " البند 6-4-5-أ / الجدول 6-8: حد النحافة %.0f حول X و%.0f حول Y (%s، %s)؛ "
                        .format(limit, limit, shapeAr, if (braced) "مبنى مقيد" else "مبنى غير مقيد") +
                    "λ = H0/t = %.0f/%.0f = %.2f حول X وH0/b = %.0f/%.0f = %.2f حول Y، والعمود %s."
                        .format(effectiveLength, sectionDepth, lambdaX, effectiveLength, sectionWidth, lambdaY,
                            if (inside) "داخل الحد حول المحورين" else "أعلى من الحد في أحد المحورين على الأقل")
            )

            // The opening sentence names the limit that is not applied. With no row there is no such limit, and the
            // fallback used to print Table 6-8's ceiling as if it were the table's.
            val relaxOpenEn = ratioRow?.let {
                "ECP 203 6-4-5-b / Table %s: the relaxation to a limit of %.0f is not applied, so the limit stays the %.0f of Table 6-8. "
                    .format(tableName, it.lambda, limit)
            } ?: "ECP 203 6-4-5-b / Table %s: the table has no row at this column's load ratio, so there is no relaxed limit to apply and the limit stays the %.0f of Table 6-8. "
                .format(tableName, limit)
            val relaxOpenAr = ratioRow?.let {
                "البند 6-4-5-ب / الجدول %s: الامتداد إلى حد %.0f غير مطبق، فيبقى الحد %.0f من الجدول 6-8. "
                    .format(tableName, it.lambda, limit)
            } ?: "البند 6-4-5-ب / الجدول %s: لا يوجد في الجدول صف عند نسبة حمل هذا العمود، فليس هناك حد مخفف يطبق ويبقى الحد %.0f من الجدول 6-8. "
                .format(tableName, limit)
            if (!general) codeNotes.add(
                relaxOpenEn +
                    "It needs three conditions, as the clause prints them: (1) primary moments - the moments from the external loads alone, not increased for the slenderness effect; this page cannot establish where the entered moments came from, so that one is not met here; " +
                    "(2) an e/t not above %.2f - here ".format(EcpColumnRules.extensionEccentricityLimit) + eTextEn +
                    ", so it is " + (if (eOverTOk) "within the gate" else "above the gate") + "; " +
                    "(3) an axial-load ratio within Table %s - here ".format(tableName) + ratioTextEn + ", and " + ratioVerdictEn + "." +
                    " So the page establishes two of the three, and the one it cannot is the first." +
                    relaxOpenAr +
                    "ويحتاج ثلاثة شروط كما يطبعها البند: (1) عزوم أولية - أي العزوم الناتجة عن الأحمال الخارجية وحدها، غير مكبَّرة لتأثير النحافة؛ ولا يمكن لهذه الصفحة معرفة مصدر العزوم المُدخلة، فهذا الشرط غير مستوفى هنا؛ " +
                    "(2) e/t ألا تزيد على %.2f - وهنا ".format(EcpColumnRules.extensionEccentricityLimit) + eTextAr +
                    "، فهي " + (if (eOverTOk) "داخل الحد" else "أعلى من الحد") + "؛ " +
                    "(3) نسبة الحمل المحوري داخل الجدول %s - وهنا ".format(tableName) + ratioTextAr + "، و" + ratioVerdictAr + "." +
                    " فالصفحة تتحقق من شرطين من الثلاثة، والذي لا تستطيعه هو الأول."
            )

            // A general section has no row in Table 6-9 to be relaxed to, so the three conditions of 6-4-5-b are not
            // asked and answered here: the print does not offer this shape a relaxation at all.
            if (general) {
                val ceilingText = "%.0f".format(limit)
                codeNotes.add(
                    "ECP 203 6-4-5-b / Table 6-9: no relaxation is printed for a general section, so the ceiling " +
                        "stays the $ceilingText of Table 6-8 (lambda_u = He/i). Table 6-9 prints a rectangular set " +
                        "(6-9-a, lambda_t / lambda_b) and a circular one (6-9-b, lambda_D), and neither carries a lambda_u row. " +
                        " البند 6-4-5-ب / الجدول 6-9: لا يُطبع امتداد لمقطع عام، فيبقى الحد $ceilingText من الجدول 6-8 (λu = He/i). " +
                        "الجدول 6-9 يطبع مجموعة مستطيلة (6-9-أ، λt / λb) وأخرى دائرية (6-9-ب، λD)، ولا تحمل أي منهما صفاً لـ λu."
                )
            }

            codeNotes.add(
                "App assumptions, not clauses: (1) the bracing condition is an input to this page and the limits used " +
                    "follow it (" + limitsPhraseEn + "); " +
                    "(2) Pu is ECP 203 Eq 4-12-a at the steel designed on this page, and the Capacity card prints the same " +
                    "equation on the same steel - one function, one number, the one the columns page reports for this section. " +
                    "افتراضات من التطبيق وليست بنوداً: (1) حالة المبنى المقيد أو غير المقيد مُدخلة في هذه الصفحة " +
                    "وتتبعها الحدود المستخدمة (" + limitsPhraseAr + ")؛ " +
                    "(2) Pu هي المعادلة 4-12-أ على الحديد المصمم على هذه الصفحة، وكارت القدرة يطبع المعادلة نفسها على " +
                    "الحديد نفسه - دالة واحدة ورقم واحد، وهو الرقم الذي تُبلّغ به صفحة الأعمدة عن هذا المقطع."
            )

            if (!inside) {
                val aboveEn = listOfNotNull(
                    if (aboveX) "about X (%.2f against %.0f)".format(lambdaX, limit) else null,
                    if (aboveY) "about Y (%.2f against %.0f)".format(lambdaY, limit) else null
                ).joinToString(" and ")
                val aboveAr = listOfNotNull(
                    if (aboveX) "حول X (%.2f مقابل %.0f)".format(lambdaX, limit) else null,
                    if (aboveY) "حول Y (%.2f مقابل %.0f)".format(lambdaY, limit) else null
                ).joinToString(" و")
                val generalAboveEn = "lambda_u = %.2f against %.0f".format(slendernessRatio, limit)
                val generalAboveAr = "λu = %.2f مقابل %.0f".format(slendernessRatio, limit)
                if (general) warnings.add(
                    "⚠️ ECP 203 6-4-5-a: lambda is above the %.0f limit of Table 6-8 for a general section - $generalAboveEn - ".format(limit) +
                        "and Table 6-9 prints no general-section row, so 6-4-5-b has nothing to relax the ceiling to: the " +
                        "additional-moment method of 6-4-5-2 is not permitted for the column as entered. The capacities on " +
                        "this page are what that method computed, not a design for this slenderness. " +
                        "⚠️ البند 6-4-5-أ: نسبة النحافة أعلى من الحد %.0f للجدول 6-8 لمقطع عام - $generalAboveAr - ".format(limit) +
                        "والجدول 6-9 لا يطبع صفاً لمقطع عام، فليس للبند 6-4-5-ب ما يخفف به الحد: طريقة العزمة الإضافية في " +
                        "البند 6-4-5-2 غير مسموح بها للعمود كما هو مُدخل. والقدرات المعروضة على هذه الصفحة هي ما حسبته " +
                        "هذه الطريقة، وليست تصميماً لهذه النحافة."
                ) else warnings.add(
                    "⚠️ ECP 203 6-4-5-a: lambda is above the %.0f limit for this column - $aboveEn - and the 6-4-5-b ".format(limit) +
                        "relaxation is not applied - it needs first-order moments from external loads only, a moment not increased " +
                        "for the slenderness effect, " +
                        "an e/t not above %.2f and an axial-load ratio limit, ".format(EcpColumnRules.extensionEccentricityLimit) +
                        "and this page cannot " +
                        "establish the first - so the additional-moment method of 6-4-5-2 is not permitted for the column as " +
                        "entered. The capacities on this page are what that method computed, not a design for this slenderness. " +
                        "⚠️ البند 6-4-5-أ: نسبة النحافة أعلى من الحد %.0f لهذا العمود - $aboveAr - وامتداد البند 6-4-5-ب ".format(limit) +
                        "غير مطبق، فهو يحتاج عزوم أولية من الأحمال الخارجية فقط، و عزماً غير مكبَّر لتأثير النحافة، و e/t ألا " +
                        "تزيد على %.2f، ونسبة حمل محوري داخل حد الجدول، ".format(EcpColumnRules.extensionEccentricityLimit) +
                        "ولا يمكن لهذه الصفحة إثبات الأول، لذلك طريقة العزمة " +
                        "الإضافية في البند 6-4-5-2 غير مسموح بها للعمود كما هو مُدخل. والقدرات المعروضة على هذه الصفحة هي ما " +
                        "حسبته هذه الطريقة، وليست تصميماً لهذه النحافة."
                )
            }
        }

        // فحص القص الاختراقي (Punching Shear Check) - للبلاطات المسطحة فقط
        val punchingResult = if (connectedSlab == ConnectedSlabType.FLAT) {
            // The cover is the design's own (COVER, the same 40 mm its column bars are placed at), which is the
            // default on checkPunching - there is no separate cover variable in this function to pass.
            checkPunching(columnType, axialLoad, fcu, hasCap, columnPlacement, footingDepth = slabDepthMm,
                slabBarDiameterMm = slabBarDiameterMm)
        } else null

        if (punchingResult != null && punchingResult.assessed && !punchingResult.isSafe) {
            warnings.add("❌ Punching shear failure! Increase section or add column head/cap.")
        }

        // تحليل المخزون وحساب الهالك
        val inventoryAnalysis = inventory?.let { inv ->
            analyzeInventory(reinforcementResult, unsupportedLength, inv)
        }
        
        val biaxialCheck = if (abs(momentX) > 0.1 && abs(momentY) > 0.1) {
            checkBiaxialAtActualSteel(columnType, axialLoad, momentX, momentY, fcu, fy, reinforcementResult.astProvided, steelPosition)
        } else null
        
        codeNotes.add("ECP 203 6-4: Design of Compression Members")
        codeNotes.add(
            "Maximum longitudinal steel taken at " + EcpColumnRules.positionLabel(steelPosition) + ": " +
                "%.0f".format(EcpColumnRules.maxSteelRatio(steelPosition) * 100.0) +
                "% of Ag, the ceiling every capacity above is formed at. The position is the one the punching check uses."
        )
        codeNotes.add("Slab Connection: ${connectedSlab.displayName}")
        if (hasCap) codeNotes.add("Column Cap provided - improved punching resistance")
        
        // The member's steel and concrete, from the one takeoff: the bars this design places, the ties at the spacing it
        // set, and the section's own volume. What stood here was (Ag x 0.01 x 7850 / 1e6) x L - one per cent of Ag
        // whatever the bars were, and no ties at all - which priced a column at the steel ceiling 4.75 times short.
        val takeoff = ColumnSteelTakeoff.takeoff(
            grossAreaMm2 = Ag,
            memberLengthMm = unsupportedLength * 1000.0,
            mainBars = reinforcementResult.numberOfBars,
            mainBarDiameterMm = reinforcementResult.barDiameter,
            // One spacing over the height on this code: the advanced ECP column forms no seismic confinement zone, so
            // there is no second spacing to count.
            tieCount = ColumnSteelTakeoff.tieCount(unsupportedLength * 1000.0, reinforcementResult.tiesSpacing),
            tiePerimeterMm = ColumnSteelTakeoff.tiePerimeterMm(
                sectionWidth, sectionDepth, coverMm, columnType is ColumnType.Circular
            ),
            tieDiameterMm = reinforcementResult.tiesDiameter,
            inventorySteelKg = inventoryAnalysis?.totalWeight
        )

        // حساب قدرة العزم الحقيقية حسب ECP 203-2025 البند 4-2-1-2-أ (مطبوع ص.4-4 إلى 4-6)
        // The depth the moment capacity is formed on: the section less the cover this design is read at and the ties
        // inside it. The cover is the one Table 4-13 gave this column (coverMm), floored by its footnote at the largest
        // bar in the reinforcement - not the engine constant of 40 the literal 50 stood for. The ties are the ones the
        // design places. With the default cover of 40 and 10 mm ties this is the same 50 mm for every ordinary bar, so
        // a design that entered no exposure reads exactly as it did; a design that read a 20 or a 60 mm cover no longer
        // returns the same capacity as one at the other.
        // The bar is an output of this design, so this pass forms d' at the bar the diagram assumes before one is
        // chosen - ECPColumn.NOMINAL_BAR_MM - and not at the bar the reinforcement above happens to be. Forming the
        // capacity at one bar while the steel was sized at another is the false-red shape: a design that satisfies the
        // clause would print below its own demand. The pass that re-forms d' at the bar this design prints, and sizes
        // again at it, is the two-pass loop in designAdvancedColumn above.
        val dPrimeCentroid = centroidDepthMm(coverMm, reinforcementResult.tiesDiameter, barDiameterMm)
        // The section's two sides, one name each: the depth resists a moment about X and the width a moment about Y. A
        // circular section is one dimension and a general one has neither, so both take sqrt(Ag) - the same stand-in
        // the slenderness above takes, named here rather than repeated inline.
        val hSection = when(columnType) {
            is ColumnType.Rectangular -> columnType.depth
            is ColumnType.Circular -> columnType.diameter
            else -> sqrt(Ag)
        }
        val bSection = when(columnType) {

            is ColumnType.Rectangular -> columnType.width
            is ColumnType.Circular -> columnType.diameter
            else -> sqrt(Ag)
        }
        val h_eff = hSection - dPrimeCentroid
        val b_eff = bSection - dPrimeCentroid
        // The column's fy comes from one definition (EcpColumnRules.columnFy): the code's 420 N/mm2 ceiling on a
        // column's longitudinal steel, the same value the axial capacity and the interaction diagram are formed at.
        val fs = EcpColumnRules.columnFy(fy) / 1.15 // fy / γs
        val As = reinforcementResult.astProvided
        // ECP 203 4-2-1-2 / Eq 4-1 and 4-2, one axis at a time: the tension steel's capacity at its own lever arm,
        // z = d - a/2 with a = (As fy/γs) / ((0.67 fcu/γc) b) and z not over 0.95 d. This is the arithmetic the beam
        // page prints, so the two pages answer the same section with the same number. What stood here was two
        // approximations: a flat 0.8 d lever arm for every section inside the 0.186 line, and - beyond it - the lever
        // arm solved AT the constant, z = d(0.5 + root(0.25 - 0.186/0.893)), which is one particular section's arm and
        // the largest that branch can produce. Every over-limit column was therefore given the most favourable capacity
        // the formula can give.
        val kLimit = ECP2025Flexure.kLimit(fy)

        fun capacityAt(width: Double, effectiveDepth: Double): Pair<Double, Double> {
            val aBlock = As * fs / (0.67 * fcu / ECP2025Flexure.GAMMA_C * width)
            val zLever = min(0.95 * effectiveDepth, effectiveDepth - aBlock / 2.0)
            val capacityKnm = As * fs * zLever / 1e6
            return capacityKnm to capacityKnm * 1e6 / (fcu * width * effectiveDepth * effectiveDepth)
        }
        val (momentCapX, kX) = capacityAt(bSection, h_eff)
        // The Y axis formed, not copied. momentCapacityY used to be momentCapX carried across, which is the other
        // axis's number for every section that is not square - a wrong number on the page rather than a missing one.
        // The same arithmetic with the axes swapped is the capacity of the section it is, and this engine already
        // answered the question that way in checkBiaxialAtActualSteel (my0 = uniaxialMomentCapacity at swapped dims).
        val (momentCapY, kY) = capacityAt(hSection, b_eff)
        // The code's ceiling on the section: Table 4-1's Rmax over gamma_c (Eq 4-4), from the one owner the beam and
        // slab pages read. It was the literal 0.186, and 0.186 is Rmax itself - the coefficient BEFORE gamma_c - so a
        // section at K = 0.174 read as singly reinforced here and as over-reinforced on the beam page, which refuses
        // the same K against 0.124.
        // ECP 203 4-2-1-2's K_max is a BEAM flexure limit: it asks whether a singly reinforced section can develop a
        // moment, on a member whose steel is in tension at yield. A column carrying axial load is not that member. Its
        // compression block is deep because the section is in compression, not because the steel is under-reinforced,
        // and the same section is designed on the P-M interaction diagram by the columns page, which issues steel for
        // it. So this page does not refuse the column and does not withdraw its steel: it withholds the two numbers the
        // model cannot form, and says why on the row. It used to print them, and at heavy steel the model's lever arm
        // z = d - a/2 goes negative before anything notices, so the page printed a NEGATIVE moment capacity - which is
        // what this row exists to stop.
        //
        // The test is on the axis the capacity statement has always been about: the depth direction, width bSection
        // against effective depth h_eff. Not on the weak axis: both capacities are formed on the TOTAL steel, which is
        // the convention the ACI page in this repo uses too, and total steel is not what resists a moment about the
        // weak axis of a rectangular column - only the bars near the two narrow faces do. Applied to the weak axis the
        // same test withholds the rows on every 300 x 600 at any load, 0.7 per cent steel included, which is the test
        // being wrong rather than the section. The weak-axis capacity is still formed (momentCapacityY).
        // A pair: the card prints the reader's language, the report reads the English half.
        val withheld: Pair<String, String>? = if (momentCapX <= 0.0 || kX > kLimit) {
            val kMaxText = "%.4f".format(kLimit)
            val kText = "%.4f".format(kX)
            val leverArmCollapsed = momentCapX <= 0.0
            val reasonEn = "No flexural capacity is reported for this column. The number would come from a beam " +
                "flexure model - ECP 203 4-2-1-2 with Table 4-1's K_max = Rmax/γc = $kMaxText at fy = %.0f N/mm2, ".format(EcpColumnRules.columnFy(fy)) +
                "read here at K = $kText - and that model does not hold for a column carrying this axial load: the " +
                "compression block is deep because the section is in compression, not because the steel is " +
                "under-reinforced. " + (if (leverArmCollapsed)
                    "At this steel the model's lever arm z = d - a/2 is not even positive, which is the same statement " +
                        "in its worst form. " else "") +
                "The steel, the axial capacity and the checks on this page are the design and are reported above; these " +
                "two rows are withheld rather than printed."
            val reasonAr = "لا تُعرض قدرة عزم لهذا العمود. الرقم يأتي من نموذج عزم لاعتبي - البند 4-2-1-2 مع " +
                "K_max = Rmax/γc = $kMaxText عند fy = %.0f ن/مم2، ".format(EcpColumnRules.columnFy(fy)) +
                "مقروءاً هنا عند K = $kText - وهذا النموذج لا ينطبق على عمود يحمل هذا الحمل المحوري: كتلة الضغط عميقة " +
                "لأن المقطع تحت ضغط، لا لأن الحديد ناقص. " + (if (leverArmCollapsed)
                    "وعند هذا الحديد فإن ذراع العزم z = d - a/2 غير موجب أصلاً، وهي العبارة نفسها في أسوأ صورها. " else "") +
                "الحديد والقدرة المحورية والفحوص على هذه الصفحة هي التصميم وهي معروضة أعلاه؛ وهذان الصفان محجوبان " +
                "لا مطبوعان."
            reasonEn to reasonAr
        } else null


        return AdvancedColumnResult(
            columnType = columnType,
            axialCapacity = axialCapacity,
            axialCapacityClause = EcpColumnRules.eq412aAxialCapacityLabel(enteredEMm, enteredTMm),
            momentCapacityX = if (withheld != null) 0.0 else momentCapX,
            momentCapacityY = if (withheld != null) 0.0 else momentCapY,
            slendernessRatio = slendernessRatio,
            isSlender = isSlender,
            effectiveLength = effectiveLength,
            reinforcementResult = reinforcementResult,
            inventoryAnalysis = inventoryAnalysis,
            biaxialCheck = biaxialCheck,
            punchingCheck = punchingResult,
            warnings = warnings,
            codeNotes = codeNotes,
            steelWeightPerMeter = takeoff.steelKgPerM,
            steelKg = takeoff.steelKg,
            concreteM3 = takeoff.concreteVolumeM3,
            concreteVolumePerMeter = takeoff.concreteM3PerM,
            momentCapacityWithheldEn = withheld?.first,
            momentCapacityWithheldAr = withheld?.second,
            // 6-4-7 (ب): the longitudinal steel is not more than 4 per cent of Ag at an interior column, 5 at an edge and
            // 6 at a corner, and the engine has always checked it - as a warning. The card prints this row from the
            // result, so leaving the field null meant the ceiling was stated in the warnings list while the
            // Reinforcement card above it showed a bar set and a passing utilization: on the 300 x 300 of 6-4-7's own
            // example, 8 D25 is 4.36 per cent of Ag, over the interior limit, and nothing on that card said so.
            longitudinalSteelCheck = SteelRatioCheck(
                ratioPercent = 100.0 * reinforcementResult.astProvided / Ag,
                limitPercent = 100.0 * EcpColumnRules.maxSteelRatio(steelPosition),
                clause = "ECP 203 6-4-7 (ب): not more than 4 per cent of Ag at an interior column, 5 at an edge, 6 at a corner",
                isSafe = reinforcementResult.astProvided <= EcpColumnRules.maxSteelRatio(steelPosition) * Ag + 1e-9
            ),
            // 6-38's design moment, the largest of its four candidates, carried on the result so the card can print it.
            // It exists only where a second-order moment does: a short column never enters 6-38, and a null says that
            // instead of a number that would read as the first-order moment. SBCAdvancedColumn and ACIAdvancedColumn
            // carry the same pair, and this engine was leaving it null on every column - so the card's
            // "Design moment X = delta x M2" row could never appear on ECP while it did on the other two codes.
            designMomentX = if (isSlender) designMomentX else null,
            designMomentY = if (isSlender) designMomentY else null
        )
    }
    
    internal fun checkPunching(
        type: ColumnType, pu: Double, fcu: Double, hasCap: Boolean,
        columnPlacement: ColumnPlacement,
        footingDepth: Double? = null,
        slabBarDiameterMm: Double? = null,
        /** The design's own cover, so the slab is not given a cover of its own invention. */
        coverMm: Double = COVER
    ): PunchingCheckResult {
        // No slab entered, no capacity: the check is reported as not evaluated, with the row that says which input is
        // missing. It used to run on a 200 mm slab with a 20 mm cover and a Dia 20 bar, none of which the page asked
        // for, and printed a capacity a reader had no way to tell from the design's own.
        if (footingDepth == null) {
            return PunchingCheckResult(
                appliedShear = pu, capacity = 0.0, isSafe = false, hasCap = hasCap, criticalPerimeter = 0.0,
                assessed = false,
                note = "Not evaluated: the slab depth was not entered. The punching check needs the thickness of the " +
                    "slab this column passes through, and this page asks for it; no capacity is computed on a default."
            )
        }
        // ECP 203-2025 4-2-2-3 (punching shear), Eq 4-45 and 4-46: concrete only.
        // Critical section at d/2 from the loaded area (Fig 4-13).
        // The slab's cover is taken as this design's cover - the same exposure, the same table - and the half bar is
        // the one thing this page cannot know, because the slab's bars are not this design's. It is named on the card.
        val d = footingDepth - coverMm - PunchingSlabBar.halfBarMm(slabBarDiameterMm)
        val (aDim, bDim) = when (type) {
            is ColumnType.Rectangular -> min(type.width, type.depth) to max(type.width, type.depth)
            is ColumnType.Circular -> type.diameter to type.diameter
            else -> sqrt(type.getGrossArea()).let { it to it }
        }
        // An edge or corner column whose distance to the free edge was not entered has no perimeter to build: the
        // check is reported as not evaluated with the reason, never run on an assumed geometry.
        if (columnPlacement.missingOffset) {
            return PunchingCheckResult(
                appliedShear = pu, capacity = 0.0, isSafe = false, hasCap = hasCap, criticalPerimeter = 0.0,
                assessed = false,
                note = "Not evaluated: this is an " + columnPlacement.position.name.lowercase() +
                    " column and the clear distance from its face to the free edge was not entered, so the critical perimeter at d/2 cannot be built."
            )
        }
        val fullPerimeter = when (type) {
            is ColumnType.Rectangular -> 2.0 * (type.width + type.depth) + 4.0 * d
            is ColumnType.Circular -> PI * (type.diameter + d)
            else -> 4.0 * (sqrt(type.getGrossArea()) + d)
        }
        val perimeter = PunchingPerimeter.truncated(fullPerimeter, aDim, bDim, d, columnPlacement)

        val gammaC = 1.5
        val root = sqrt(fcu / gammaC)                 // gamma_c stays inside the root (Eq 4-46)
        val lambdaS = min(1.0, (1000.0 / d).pow(0.25))
        // alpha from the position the engineer entered: 4 interior, 3 edge, 2 corner (Eq 4-46-a).
        val alpha = columnPlacement.position.ecpAlpha
        val qa = 0.8 * lambdaS * (alpha * d / perimeter + 0.2) * root          // Eq 4-46-a
        val qb = 0.316 * lambdaS * (0.5 + aDim / bDim) * root                    // Eq 4-46-b
        val qc = 0.316 * lambdaS * root                                          // Eq 4-46-c
        val capacity = min(min(qa, qb), min(qc, 1.70))                           // N/mm2, upper bound 1.70

        // Applied stress qup = Vu / (b0 d), Vu is the factored column load (no reduction factor)
        val punchingStress = (pu * 1000.0) / (perimeter * d)

        return PunchingCheckResult(
            appliedShear = pu,
            capacity = capacity * perimeter * d / 1000.0,  // kN
            isSafe = punchingStress <= capacity,
            hasCap = hasCap,
            criticalPerimeter = perimeter,
            // The card prints this beside the capacity, so the two things a reader cannot otherwise see are in it: the
            // slab thickness the check was formed on and the cover and half bar the effective depth came from.
            note = PunchingPerimeter.note(columnPlacement, d) +
                " Slab depth entered: ${"%.0f".format(footingDepth)} mm; d = slab depth - ${"%.0f".format(coverMm)} mm " +
                PunchingSlabBar.sentence(slabBarDiameterMm) + "."
        )
    }


    /** The shared 6-4-6 check, which the standalone column page runs too; it lives on the ECP engine now. */
    internal fun checkBiaxialAtActualSteel(type: ColumnType, Pu: Double, Mx: Double, My: Double, fcu: Double, fy: Double, astProvided: Double,
                                           position: EcpColumnRules.Position = EcpColumnRules.Position.MIDDLE): BiaxialCheckResult =
        baseDesign.checkBiaxialAtActualSteel(type, Pu, Mx, My, fcu, fy, astProvided, position)

    private fun analyzeInventory(result: ReinforcementResult, height: Double, inventory: RebarInventory): InventoryAnalysisResult {
        val analyzer = AnalyzeRebarInventory()
        return analyzer.analyze(result.astRequired, result.numberOfBars * height, inventory, DesignCode.ECP, height)
    }
    

    override fun calculateAxialCapacity(fcu: Double, fy: Double, width: Double, depth: Double, 
                                       reinforcementArea: Double, loadCombination: LoadCombination,
                                       position: com.civileg.app.domain.calculations.ColumnPosition): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        // The position goes through to the base engine rather than being dropped here: this delegate used to forward
        // without one, so any caller holding the interface type got the interior column's cap without saying so.
        return baseDesign.calculateAxialCapacity(fcu, fy, width, depth, reinforcementArea, loadCombination, position)
    }
    
    override fun calculateReinforcement(fcu: Double, fy: Double, width: Double, depth: Double,
                                       axialLoad: Double, momentX: Double, momentY: Double,
                                       loadCombination: LoadCombination): ReinforcementResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.notNull("loadCombination", loadCombination)
        return baseDesign.calculateReinforcement(fcu, fy, width, depth, axialLoad, momentX, momentY, loadCombination)
    }
    
    override fun getMinReinforcementRatio(): Double = 0.008
    override fun getMaxReinforcementRatio(): Double = EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE) //
    override fun getMinSpacing(): Double = 100.0
    // ECP 203-2025 6-4-7 (ز): tie spacing s <= min(15 x smallest longitudinal bar, 200 mm).
    // No bar diameter reaches this override, so it returns the 200 mm ceiling of that rule; the column's own
    // tie-spacing routine applies min(15 x bar, 200) where the bar is known. The former 300 mm had no source.
    override fun getMaxSpacing(): Double = 200.0
    /**
     * The cover this design is sized on, which is [coverMm]: the number Table 4-13 gave with the class the page passed,
     * or the engine constant when it passed none. It answered a bare 40.0 before this, so a caller reading the interface
     * would have got 40 mm from a column designed at 45 - the same split SBCColumn records having had between the cover
     * it was built with and the cover it reported. No caller reads it today; it answers the design's number now so the
     * first one that does cannot be wrong.
     */
    override fun getMinCover(): Double = coverMm

    // ──────────────────────────────────────────────────────────────────────────────
    // ثوابت الكود المصري ECP 203 (ECP Constants)
    // ──────────────────────────────────────────────────────────────────────────────

    companion object {
        const val GAMMA_C = 1.5         // معامل أمان الخرسانة
        const val GAMMA_S = 1.15        // معامل أمان الحديد
        const val ALPHA   = 0.8         // عامل اختزال مقاومة الخرسانة (ثابت حسب ECP)
        const val EPS_CU  = 0.003       // إنفعال الخرسانة الأقصى عند الضغط
        const val ES      = 200_000.0   // معامل مرونة الحديد (MPa)
        const val COVER   = 40.0        // الغطاء الخرساني (mm)
        const val STIRRUP_DIA = 10.0    // قطر الكانة الافتراضي (mm)

        /**
         * Depth from the compression face to the centroid of the steel, mm: the cover this design places the bars at,
         * the tie, and half a bar.
         *
         * The steel's contribution to a P-M ordinate acts at the centroid of the bar, so this is where the lever arm is
         * measured from. It stood as COVER + STIRRUP_DIA, which is the OUTSIDE of the bar: on a 400 mm column at 40 mm
         * cover that gave d = 350 where the ordinary door forms d = 340 for the same steel, and every ordinate on this
         * page's diagram sat 10 mm long. [coverMm] is floored at the bar because Table 4-13's footnote puts the cover
         * not below the largest bar.
         */
        fun centroidDepthMm(coverMm: Double, tieMm: Double, barDiameterMm: Double): Double =
            max(coverMm, barDiameterMm) + tieMm + barDiameterMm / 2.0
    }

    // ──────────────────────────────────────────────────────────────────────────────
    // 1) منحنى التفاعل P-M — app method (strain compatibility); the stress block and steel stresses are
    //    ECP 203-2025 4-2-1-2-أ with fy/γs per Eq 4-1; the stress
    //    block itself is 4-2-1-1 item ٩
    //    Interaction Diagram Generation
    // ──────────────────────────────────────────────────────────────────────────────

    /**
     * توليد منحنى التفاعل (P-M Interaction Diagram) حسب الكود المصري ECP 203 البند 4-2-1-3
     *
     * يقوم بإنشاء 26 نقطة من الضغط البحت حتى الشد البحت
     * لكل نقطة يُحسب: φPn, φMn, c, εt, isTensionControlled
     *
     * @param fcu مقاومة الخرسانة المميزة (MPa)
     * @param fy  إجهاد خضوع الحديد (MPa)
     * @param width  عرض المقطع (mm)
     * @param depth  عمق المقطع (mm)
     * @param totalAs مساحة الحديد الكلية المقدمة (mm²)
     * @param barConfiguration توزيع الأسياخ (افتراضي: متماثل)
     * @return قائمة بنقاط منحنى التفاعل
     */
    fun generateInteractionDiagram(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        totalAs: Double,
        barConfiguration: BarConfiguration = BarConfiguration.SYMMETRIC,
        /**
         * Depth from the compression face to the steel, mm. The steel acts at the centroid of the bar, not at the face
         * the tie holds it against, so the default here is the centroid at [ECPColumn.NOMINAL_BAR_MM] - the bar the
         * ordinary door's diagram assumes before one is chosen. A caller that knows the bar passes the centroid at it.
         */
        dPrime: Double = centroidDepthMm(COVER, STIRRUP_DIA, ECPColumn.NOMINAL_BAR_MM)
    ): List<InteractionDiagramPoint> {
        val h = depth
        val b = width
        val d = h - dPrime                                         // mm to extreme tension steel
        val fsYield = EcpColumnRules.columnFy(fy) / GAMMA_S          // MPa

        // ── تعريف طبقات التسليح (Bar Layer Model) ──
        // كل طبقة: Pair<distance from extreme compression fiber (mm), area (mm²)>
        val layers: List<Pair<Double, Double>> = when (barConfiguration) {
            BarConfiguration.SYMMETRIC -> {
                // متماثل: ركن - وسط - ركن (مجموع الطبقات = totalAs بالكامل)
                val asFace = totalAs / 2.0
                listOf(
                    dPrime          to asFace / 2.0,   // ركن مضغوط (قريب من وجه الضغط)
                    h / 2.0         to asFace,         // وسط المقطع (مجموع حديد الواجهتين)
                    d               to asFace / 2.0    // ركن مشدود (الوجه البعيد)
                ).filter { it.second > 0.0 }
            }
            BarConfiguration.ONE_FACE -> {
                listOf(d to totalAs)
            }
            BarConfiguration.TWO_FACES -> {
                val half = totalAs / 2.0
                listOf(dPrime to half, d to half)
            }
            BarConfiguration.PERIMETER -> {
                // تقريب: 4 طبقات متساوية على المحيط
                val perLayer = totalAs / 4.0
                listOf(
                    dPrime          to perLayer,
                    h * 0.25 + dPrime * 0.75  to perLayer,
                    h * 0.75 + dPrime * 0.25  to perLayer,
                    d               to perLayer
                )
            }
        }

        // ── نقطة الضغط البحت (c → كبير جداً) ──
        val pureCompressionPn = ALPHA * (
            0.67 * fcu / GAMMA_C * (b * h - totalAs) + fsYield * totalAs
        )

        val points = mutableListOf<InteractionDiagramPoint>()
        val numPoints = 26

        // c varies from h (pure compression) down to 5 mm (near pure tension)
        // Use a mix of linear and fine spacing near balance
        for (i in 0 until numPoints) {
            val c = when (i) {
                0 -> h + 50.0     // beyond section depth → pure compression
                numPoints - 1 -> 5.0   // near pure tension
                else -> {
                    // Non-linear distribution: more points near balance region
                    val t = i.toDouble() / (numPoints - 1)  // 0→1
                    val cMax = h + 50.0
                    val cMin = 5.0
                    // Use power-law spacing for better resolution near balance
                    cMax - (cMax - cMin) * t.pow(0.7)
                }
            }

            // a = β1 × c, β1 per ECP ≈ 0.85 for fcu ≤ 40, linearly decreasing
            val beta1 = if (fcu <= 30.0) 0.85
                        else if (fcu <= 55.0) 0.85 - 0.05 * (fcu - 30.0) / 5.0
                        else 0.80
            val a = (beta1 * c).coerceAtMost(h)

            // Strain in each layer: εsi = εcu × (c - di) / c
            var sumFsiAsi = 0.0        // Σ(fsi × Asi)  in N
            var sumMoment = 0.0         // Σ(fsi × Asi × (di - h/2))  in N.mm
            var epsilonTensionExtreme = 0.0

            for ((di, Asi) in layers) {
                val epsilonSi = EPS_CU * (c - di) / c
                // Stress: fsi = Es × εsi, capped at ±fy/γs
                var fsi = ES * epsilonSi
                fsi = fsi.coerceIn(-fsYield, fsYield)

                sumFsiAsi += fsi * Asi
                sumMoment += fsi * Asi * (di - h / 2.0)

                // Track extreme tension strain (largest di)
                if (di >= d - 1.0) {
                    epsilonTensionExtreme = epsilonSi
                }
            }

            // Concrete compression block
            val concreteForce = 0.67 * fcu / GAMMA_C * a * b

            // Nominal axial force (positive = compression)
            val Pn = concreteForce + sumFsiAsi
            // Nominal moment about section centroid — MUST include the concrete compression block
            // contribution Cc·(h/2 − a/2) in addition to the steel couple Σ(fsi·Asi·(di−h/2))
            val Mn = sumMoment + concreteForce * (h / 2.0 - a / 2.0)

            // α is already applied inside Pn (via 0.67*fcu/γc and fy/γs material factors)
            // No additional α multiplier needed here
            val phiPn = Pn / 1000.0     // kN
            val phiMn = Mn / 1e6          // kN.m

            // Tension controlled: εt ≥ εy
            val epsilonYield = EcpColumnRules.columnFy(fy) / ES
            val isTensionControlled = epsilonTensionExtreme >= epsilonYield

            // Pure compression point override
            val finalPhiPn = if (i == 0) pureCompressionPn / 1000.0 else phiPn
            val finalPhiMn = if (i == 0) 0.0 else phiMn

            points.add(InteractionDiagramPoint(
                phiPn = finalPhiPn,
                phiMn = finalPhiMn,
                c = c,
                epsilonT = epsilonTensionExtreme,
                phi = ALPHA,
                isTensionControlled = isTensionControlled
            ))
        }

        // ── إضافة نقطة الشد البحت (Pure Tension) ──
        val pureTensionPn = -fsYield * totalAs / 1000.0  // kN (negative = tension)
        points.add(InteractionDiagramPoint(
            phiPn = pureTensionPn,
            phiMn = 0.0,
            c = 0.0,
            epsilonT = EPS_CU * 10.0,  // very large
            phi = ALPHA,
            isTensionControlled = true
        ))

        return points
    }

    // ──────────────────────────────────────────────────────────────────────────────
    // 2) العزمة الإضافية من الانبعاج — ECP 203-2025 6-4-5-2
    //    Additional moment of a slender column in a side-restrained building
    // ──────────────────────────────────────────────────────────────────────────────

    /**
     * نتيجة محور واحد من طريقة العزمة الإضافية — ECP 203-2025 6-4-5-2
     *
     * One bending direction of the 6-4-5-2 additional-moment method. [slenderness] is lambda of that direction,
     * [deflectionMm] is delta of 6-37a/b, [additionalMoment] is Madd of 6-36, and [designMoment] is the largest of
     * the four quantities of 6-38. [governing] names the one that governed, so the sheet can print it.
     */
    data class AdditionalMomentAxis(
        val slenderness: Double,
        val deflectionMm: Double,
        val additionalMoment: Double,
        val firstOrderMoment: Double,
        val m1Critical: Double,
        val minEccentricityMoment: Double,
        val designMoment: Double,
        val governing: String
    )

    /**
     * العزمة الإضافية لعمود نحيف في مبنى مقيد جانبياً — ECP 203-2025 6-4-5-2
     *
     * The clause, equation by equation:
     *  - lambda = H0/t in the direction being designed (6-4-4-a).
     *  - delta = lambda^2 x t / 2000 for the t direction (6-37a), the same in b (6-37b), and lambda_D^2 x D / 2000
     *    for a circular section (6-37c). The general case of 6-37d divides by 30000.
     *  - Madd = P x delta (6-36).
     *  - the design moment is the largest of M2, M1 + Madd, M1 + Madd/2 and P x e_min (6-38).
     *  - M1 is the first-order moment at the critical section near mid-height, from
     *    M1 = 0.4 M1(end) + 0.6 M2 >= 0.4 M2 (6-39), with M1(end) negative for double curvature.
     *  - e_min is the minimum eccentricity of 6-4-3, max(0.05 t, 20 mm) (EcpColumnRules.minEccentricity).
     *
     * The clause prints no cap on Madd, on delta or on Madd/M2, and none is applied here.
     *
     * What IS applied is the clause's own condition: the additional moment exists only in a direction the column is
     * slender in. Table 6-7's short-column limit is the code's statement that below it there is no second-order effect,
     * so the test is made here, against THIS axis's own lambda, rather than once for the member. A 400 x 300 column at
     * H0 = 5000 mm braced has lambda 16.7 about the 300 side and 12.5 about the 400 side; the member is slender, and the
     * 400 direction still gets no Madd. Without this test both directions were given one, and 6-38 could then be governed
     * about an axis the code says has no second-order effect at all.
     *
     * @param m1EndKnM the end moment that goes into 6-39; this page passes M2 (single curvature, app assumption)
     * @param sideMm the section side in the plane of bending, which is t of 6-37a
     * @param effectiveLengthMm H0 for the direction being designed
     * @param shortLimitLambda the Table 6-7 short-column limit for this section shape and bracing state, a slenderness
     *        RATIO (15 for a braced rectangular section), not a length - the name said "Mm" and the value never was one;
     *        above it this axis
     *        is slender and carries Madd, at or below it the axis carries none
     */
    fun additionalMomentMethod(
        axialLoadKn: Double,
        firstOrderMomentKnM: Double,
        m1EndKnM: Double,
        sideMm: Double,
        effectiveLengthMm: Double,
        shortLimitLambda: Double
    ): AdditionalMomentAxis {
        InputGuard.positive("sideMm", sideMm)
        InputGuard.positive("effectiveLengthMm", effectiveLengthMm)
        InputGuard.positive("shortLimitLambda", shortLimitLambda)
        val lambda = effectiveLengthMm / sideMm
        // 6-4-5-2's condition, tested per axis: no slenderness, no delta, no Madd, and 6-38 keeps M2 and P e_min.
        val slender = lambda > shortLimitLambda
        val delta = if (slender) lambda * lambda * sideMm / 2000.0 else 0.0   // Eq 6-37a / 6-37b
        val madd = if (slender) axialLoadKn * delta / 1000.0 else 0.0         // Eq 6-36, kN.m
        val m2 = firstOrderMomentKnM
        val m1 = (0.4 * m1EndKnM + 0.6 * m2).coerceAtLeast(0.4 * m2)   // Eq 6-39
        val eMin = EcpColumnRules.minEccentricity(sideMm)              // 6-4-3
        val pEMin = axialLoadKn * eMin / 1000.0
        val candidates = buildList {
            add("M2" to m2)
            if (slender) {
                add("M1 + Madd" to m1 + madd)
                add("M1 + Madd/2" to m1 + madd / 2.0)
            }
            add("P e_min" to pEMin)
        }
        val governing = candidates.maxByOrNull { it.second } ?: ("M2" to m2)
        return AdditionalMomentAxis(
            slenderness = lambda,
            deflectionMm = delta,
            additionalMoment = madd,
            firstOrderMoment = m2,
            m1Critical = m1,
            minEccentricityMoment = pEMin,
            designMoment = governing.second,
            governing = governing.first
        )
    }

    // ──────────────────────────────────────────────────────────────────────────────
    // 3) تصميم عمود حلزوني (Spiral Column)  —  ECP 203 4-1-2-4 (columns), Eqs 4-12-b and 4-12-c
    //    Spiral Reinforcement Design for Circular Columns
    // ──────────────────────────────────────────────────────────────────────────────

    /**
     * تصميم عمود دائري حلزوني حسب الكود المصري ECP 203 4-1-2-4، بالمعادلتين 4-12-ب و4-12-ج
     *
     * لا تحمل المعادلة أي معامل تخفيض للمقاومة: Pu هي الأصغر من 4-12-ب و4-12-ج،
     * والتخفيضات الوحيدة هي معاملات المواد داخل 0.35/0.40 fcu و0.67/0.76 fy.
     *
     * @param fcu مقاومة الخرسانة (MPa)
     * @param fy  إجهاد خضوع الحديد (MPa)
     * @param diameter قطر العمود (mm)
     * @param axialLoad الحمل المحوري (kN)
     * @param moment العزم (kN.m)
     * @param unsupportedLength الطول غير المدعوم (m)
     * @param endConditions ظروف التثبيت
     * @param inventory مخزون الحديد (اختياري)
     * @param loadCombination مجموعة التحميل
     * @param spiralBarDiameterMm قطر سيخ الحلزون Asp (mm)
     * @param spiralPitchMm تباعد الحلزون p (mm) — 0 يعني التباعد الناتج من نسبة التسليح
     * @return AdvancedColumnResult مع ملاحظات الحلزون
     */
    fun designSpiralColumn(
        fcu: Double,
        fy: Double,
        diameter: Double,               // mm
        axialLoad: Double,              // kN
        moment: Double,                 // kN.m
        unsupportedLength: Double,      // m
        endConditions: ColumnEndConditions,
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        spiralBarDiameterMm: Double = 8.0,   // Asp, the spiral bar
        spiralPitchMm: Double = 0.0          // p; 4-7-4 holds it to 30..80 mm. 0 = the pitch the steel requirement gives
    ): AdvancedColumnResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("diameter", diameter)
        InputGuard.nonNegative("axialLoad", axialLoad)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // ECP 203 4-1-2-4 with Eqs 4-12-b and 4-12-c: the axial strength of a spiral column is
        // the LESSER of the two, and neither equation carries a strength-reduction factor. The only reductions are the
        // material ones already inside the coefficients: 0.35 / 0.40 fcu and 0.67 / 0.76 fy.
        codeNotes.add("ECP 203 4-1-2-4 with Eq 4-12-b and Eq 4-12-c: spiral column")

        val Ag = ColumnSectionArea.grossAreaMm2(diameter, diameter, circular = true)
        val cover = COVER
        val dSpiral = spiralBarDiameterMm  // Asp: the spiral bar, an input rather than a constant
        val coreDiameter = diameter - 2.0 * cover
        val Ac = PI * coreDiameter * coreDiameter / 4.0  // مساحة اللب

        // ── حساب التسليح الطولي المطلوب ──
        val b = diameter
        val h = diameter
        val columnType = ColumnType.Circular(diameter)

        // delegate to base for reinforcement sizing
        val reinforcementResult = baseDesign.calculateReinforcement(
            fcu, fy, b, h, axialLoad, moment, 0.0, loadCombination
        )

        // ── نسبة التسليح الحلزوني المطلوبة ──
        // ρs ≥ 0.45 × (Ag/Ac - 1) × (0.67×fcu/(γc × fy/γs))
        val concreteDesignStress = 0.67 * fcu / GAMMA_C
        val steelDesignStress = EcpColumnRules.columnFy(fy) / GAMMA_S
        val rhoSRequired = 0.45 * (Ag / Ac - 1.0) * (concreteDesignStress / steelDesignStress)

        // ── حساب مساحة الحلزون لكل لفة ──
        val asSpiral = PI * dSpiral * dSpiral / 4.0  // mm²

        // ── حساب أقصى تباعد للالحلزون ──
        // s ≤ min(75mm, (D_core - 2×db_spiral) / 6)
        val sMax1 = 75.0
        val sMax2 = (coreDiameter - 2.0 * dSpiral) / 6.0
        val sMax = min(sMax1, sMax2)

        // ── حساب التباعد المطلوب ──
        // ρs = 4 × as × π × (D_core - db) / (s × π × D_core²)
        // Simplified: s = 4 × as × (D_core - db) / (ρs × D_core²)
        // More directly: s = volume_of_spiral_per_turn / (ρs × Ac)
        val sRequired = if (rhoSRequired > 0) {
            4.0 * asSpiral * (coreDiameter - dSpiral) / (rhoSRequired * coreDiameter * coreDiameter)
        } else 75.0

        val sProvided = sRequired.coerceIn(25.0, sMax)

        // 4-12-d: v_sp = pi Asp Dk / p, the spiral's steel volume per unit length of column. 4-7-4 holds the pitch
        // between 30 and 80 mm, so a pitch given or derived outside that range is brought into it and the note says so.
        val pitchRaw = if (spiralPitchMm > 0.0) spiralPitchMm else sProvided
        val pitchProvided = pitchRaw.coerceIn(30.0, 80.0)
        if (abs(pitchRaw - pitchProvided) > 1e-9) {
            codeNotes.add(String.format("Pitch %.0f mm is outside the 30 to 80 mm of 4-7-4: taken as %.0f mm", pitchRaw, pitchProvided))
        }
        if (pitchProvided > sRequired) {
            warnings.add(String.format("Spiral pitch %.0f mm is coarser than the %.0f mm the required spiral ratio gives; Eq 4-12-b is evaluated at %.0f mm",
                pitchProvided, sRequired, pitchProvided))
        }
        val vSp = PI * asSpiral * coreDiameter / pitchProvided   // mm3 of spiral steel per mm of column

        codeNotes.add(String.format("المساحة الكلية Ag = %.0f mm², مساحة اللب Ac = %.0f mm²", Ag, Ac))
        codeNotes.add(String.format("نسبة التسليح الحلزوني المطلوبة ρs = %.4f", rhoSRequired))
        codeNotes.add(String.format("قطر الحلزون = %.0f mm, التباعد = %.0f mm (أقصى = %.0f mm)", dSpiral, sProvided, sMax))

        if (sRequired > sMax) {
            warnings.add(String.format("⚠️ التباعد المطلوب للحلزون (%.0f mm) يزيد عن الحد الأقصى (%.0f mm)", sRequired, sMax))
            warnings.add("   يُنصح بزيادة قطر الحلزون أو قطر العمود")
        }

        // ── فحص الحد الأدنى للمسافة الخالية بين الحلزونات ──
        val clearSpacing = sProvided - dSpiral
        if (clearSpacing < 25.0) {
            codeNotes.add(String.format("⚠️ المسافة الخالية بين الحلزونات = %.0f mm < 25 mm — تقليل تباعد الحلزون", clearSpacing))
        }

        // ── Slenderness check ──
        val k = max(endConditions.topCondition.effectiveLengthFactor,
                   endConditions.bottomCondition.effectiveLengthFactor)
        val effectiveLength = k * unsupportedLength * 1000.0
        val slendernessRatio = effectiveLength / diameter  // lambda_D = He/D (6-4-4)
        val isSlender = slendernessRatio > EcpColumnRules.shortLimitLambdaD(true)  // Table 6-7 lambda_D braced 12
        if (isSlender) {
            warnings.add(String.format("⚠️ عمود حلزوني نحيف! λ = %.1f > %.0f — يجب مراعاة تأثيرات الدرجة الثانية", slendernessRatio, EcpColumnRules.shortLimitLambdaD(true)))
        }

        // ── Axial strength: the lesser of Eqs 4-12-b and 4-12-c, at the printed coefficients ──
        // 4-12-b: Pu = 0.35 fcu (Ak - Asc) + 0.67 fy Asc + 1.38 fyp v_sp
        // 4-12-c: Pu = 0.40 fcu (Ac - Asc) + 0.76 fy Asc
        // fy and fyp are both capped at 420 N/mm2 in the clause. Neither equation carries a strength-reduction factor.
        val asc = reinforcementResult.astProvided
        val fyCap = EcpColumnRules.columnFy(fy)
        val puEqB = 0.35 * fcu * (Ac - asc) + 0.67 * fyCap * asc + 1.38 * fyCap * vSp   // N
        val puEqC = 0.40 * fcu * (Ac - asc) + 0.76 * fyCap * asc                        // N
        val governsB = puEqB <= puEqC
        val axialCapacity = min(puEqB, puEqC) / 1000.0                                   // kN

        // ── Moment capacity (approximate for circular) ──
        val dEff = diameter - cover - STIRRUP_DIA
        val muCap = reinforcementResult.astProvided * (EcpColumnRules.columnFy(fy) / GAMMA_S) * 0.8 * dEff / 1e6

        codeNotes.add(String.format("Eq 4-12-b = %.1f kN, Eq 4-12-c = %.1f kN: %s governs",
            puEqB / 1000.0, puEqC / 1000.0, if (governsB) "Eq 4-12-b" else "Eq 4-12-c"))
        codeNotes.add(String.format("v_sp = pi Asp Dk / p = %.1f mm2 at Asp %.1f mm2, Dk %.0f mm, p %.0f mm",
            vSp, asSpiral, coreDiameter, pitchProvided))
        codeNotes.add(String.format("Pu applied = %.1f kN against an axial strength of %.1f kN", axialLoad, axialCapacity))
        codeNotes.add("No biaxial check was performed for this circular section: this path checks one axis at a time " +
            "and performs no load-contour, Bresler or interaction check for two moments acting together.")
        if (axialCapacity < axialLoad) {
            warnings.add(String.format("Axial strength %.1f kN is below the applied %.1f kN", axialCapacity, axialLoad))
        }

        val inventoryAnalysis = inventory?.let { inv ->
            analyzeInventory(reinforcementResult, unsupportedLength, inv)
        }

        // The same takeoff the tied path uses, with the spiral's own weight as the tie term: the spiral is the column's
        // transverse steel here, so it is counted where a tied column's ties are counted.
        val spiralKgPerM = (4.0 * asSpiral * PI * coreDiameter / max(pitchProvided, 1.0)) * Detailing.kgPerM(1.0)
        val spiralTakeoff = ColumnSteelTakeoff.takeoff(
            grossAreaMm2 = Ag,
            memberLengthMm = unsupportedLength * 1000.0,
            mainBars = reinforcementResult.numberOfBars,
            mainBarDiameterMm = reinforcementResult.barDiameter,
            tieCount = 0,
            tiePerimeterMm = 0.0,
            tieDiameterMm = 0.0,
            spiralKg = spiralKgPerM * unsupportedLength
        )

        return AdvancedColumnResult(
            columnType = columnType,
            axialCapacity = axialCapacity,
            axialCapacityClause = "ECP 203 Eq 4-12-b / 4-12-c: the smaller of the two for a spiral column",
            momentCapacityX = muCap,
            momentCapacityY = muCap,
            slendernessRatio = slendernessRatio,
            isSlender = isSlender,
            effectiveLength = effectiveLength,
            reinforcementResult = reinforcementResult,
            inventoryAnalysis = inventoryAnalysis,
            biaxialCheck = null,
            punchingCheck = null,
            warnings = warnings,
            codeNotes = codeNotes,
            steelWeightPerMeter = spiralTakeoff.steelKgPerM,
            steelKg = spiralTakeoff.steelKg,
            concreteM3 = spiralTakeoff.concreteVolumeM3,
            concreteVolumePerMeter = spiralTakeoff.concreteM3PerM
        )
    }

    // ──────────────────────────────────────────────────────────────────────────────
    // 5) فحص الانحناء الثنائي المحسّن (Enhanced Biaxial Bending Check)
    //    Uses Bresler reciprocal load method + Load Contour method
    // ──────────────────────────────────────────────────────────────────────────────

    /**
     * فحص الانحناء الثنائي المحسّن بطريقة Bresler وطريقة Load Contour
     * Enhanced biaxial bending check per ECP 203 6-4-6 (biaxially loaded columns)
     *
     * @param type نوع العمود
     * @param Pu الحمل المحوري (kN)
     * @param Mx العزم حول المحور X (kN.m)
     * @param My العزم حول المحور Y (kN.m)
     * @param Pn القدرة المحورية الكلية (kN)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @return BiaxialCheckResult
     */
    private fun checkBiaxialLoading(
        type: ColumnType,
        Pu: Double,
        Mx: Double,
        My: Double,
        Pn: Double,
        fcu: Double,
        // 400, not 360: see ECPCombinedFooting.design's fy default. 360 is not a printed Table 4-1 grade and 400 is the row
        // it was already stepped to, so no coefficient moves. This function has no caller in the tree today, which is
        // exactly why the default is worth correcting before one arrives.
        fy: Double = 400.0
    ): BiaxialCheckResult {
        // ── Section dimensions ──
        val (b, h) = when (type) {
            is ColumnType.Rectangular -> type.width to type.depth
            is ColumnType.Circular -> type.diameter to type.diameter
            else -> {
                // Approximate L/T shaped as equivalent square
                val side = sqrt(type.getGrossArea())
                side to side
            }
        }
        val Ag = ColumnSectionArea.grossAreaMm2(b, h, circular = false)
        val ast = 0.01 * Ag

        // ── Generate interaction diagrams for both axes ──
        // BUG FIX: pass actual fcu instead of hardcoded 25.0
        val diagramX = generateInteractionDiagram(
            fcu = fcu,
            fy = fy,
            width = b,
            depth = h,
            totalAs = ast,
            barConfiguration = BarConfiguration.SYMMETRIC
        )

        val diagramY = if (type is ColumnType.Rectangular && abs(b - h) > 10.0) {
            generateInteractionDiagram(
                fcu = fcu,
                fy = fy,
                width = h,   // swapped
                depth = b,
                totalAs = ast,
                barConfiguration = BarConfiguration.SYMMETRIC
            )
        } else {
            diagramX  // symmetric section
        }

        // ── Interpolate to find Mnx and Mny at current Pu ──
        val Mnx = interpolateMomentAtLoad(diagramX, Pu)
        val Mny = interpolateMomentAtLoad(diagramY, Pu)

        // ── Method 1: Bresler Reciprocal Load (ECP 203 Sec 4.2.6) ──
        // 1/Pn(Biaxial) = 1/Pnx + 1/Pny - 1/Po
        val Pnx = interpolateAxialAtMoment(diagramX, abs(Mx))
        val Pny = interpolateAxialAtMoment(diagramY, abs(My))
        val Po = diagramX.maxOfOrNull { it.phiPn } ?: 0.0

        val breslerSafe = if (Pnx > 0 && Pny > 0 && Po > 0) {
            val PnBiaxial = 1.0 / (1.0 / Pnx + 1.0 / Pny - 1.0 / Po)
            PnBiaxial >= Pu
        } else true

        // ── Method 2: Load Contour (Hsu) ──
        // (Mux/Mnx)^α + (Muy/Mny)^α ≤ 1
        // α = 1.0 for Pu ≈ 0, α → 2.0 for Pu → P平衡
        // Accurate α based on Pu/Po ratio
        // ECP 203-2025 Table 6-12-ج: alpha_n from the table, replaces the Hsu fit
        val alphaEffective = EcpColumnRules.alphaN(if (Po > 0) Pu / Po else 0.0)

        val contourFactor = if (Mnx > 0 && Mny > 0) {
            (abs(Mx) / Mnx).pow(alphaEffective) + (abs(My) / Mny).pow(alphaEffective)
        } else 0.0

        val contourSafe = contourFactor <= 1.0

        // ── Use the more critical (higher) factor ──
        // Combine: use load contour factor as primary, Bresler as backup
        val interactionFactor = max(contourFactor,
            if (Pnx > 0 && Pny > 0 && Po > 0) {
                val PnBiaxial = 1.0 / (1.0 / Pnx + 1.0 / Pny - 1.0 / Po)
                if (PnBiaxial > 0) Pu / PnBiaxial else 99.0
            } else 0.0
        )

        val isSafe = interactionFactor <= 1.0

        val formula = buildString {
            append("Bresler + Load Contour (ECP 203 Sec 4.2.6)\n")
            append(String.format("α(Hsu) = %.2f, Contour factor = %.3f\n", alphaEffective, contourFactor))
            if (breslerSafe != contourSafe) {
                append(String.format("Bresler: %s, Contour: %s", 
                    if (breslerSafe) "✅" else "❌",
                    if (contourSafe) "✅" else "❌"
                ))
            }
        }

        return BiaxialCheckResult(
            interactionFactor = interactionFactor,
            isSafe = isSafe,
            formula = formula
        )
    }

    /**
     * Interpolate moment capacity at a given axial load from interaction diagram
     * يُعطي φMn عند φPn المطلوب بالاستكمال الخطي
     */
    private fun interpolateMomentAtLoad(diagram: List<InteractionDiagramPoint>, targetPn: Double): Double {
        if (diagram.isEmpty()) return 0.0
        if (diagram.size == 1) return diagram[0].phiMn

        // Find two bracketing points
        for (i in 0 until diagram.size - 1) {
            val p1 = diagram[i]
            val p2 = diagram[i + 1]

            // Pn decreases as we move along the diagram (compression → tension)
            if ((p1.phiPn >= targetPn && p2.phiPn <= targetPn) ||
                (p1.phiPn <= targetPn && p2.phiPn >= targetPn)) {
                val dp = p2.phiPn - p1.phiPn
                if (abs(dp) < 0.001) return max(p1.phiMn, p2.phiMn)
                val t = (targetPn - p1.phiPn) / dp
                return p1.phiMn + t * (p2.phiMn - p1.phiMn)
            }
        }

        // Extrapolate from nearest endpoint
        return if (targetPn > diagram.first().phiPn) {
            diagram.first().phiMn
        } else {
            diagram.last().phiMn
        }
    }

    /**
     * Interpolate axial capacity at a given moment from interaction diagram
     * يُعطي φPn عند φMn المطلوب بالاستكمال الخطي
     */
    private fun interpolateAxialAtMoment(diagram: List<InteractionDiagramPoint>, targetMn: Double): Double {
        if (diagram.isEmpty()) return 0.0
        if (diagram.size == 1) return diagram[0].phiPn

        for (i in 0 until diagram.size - 1) {
            val p1 = diagram[i]
            val p2 = diagram[i + 1]

            if ((p1.phiMn <= targetMn && p2.phiMn >= targetMn) ||
                (p1.phiMn >= targetMn && p2.phiMn <= targetMn)) {
                val dm = p2.phiMn - p1.phiMn
                if (abs(dm) < 0.001) return max(p1.phiPn, p2.phiPn)
                val t = (targetMn - p1.phiMn) / dm
                return p1.phiPn + t * (p2.phiPn - p1.phiPn)
            }
        }

        return if (targetMn > (diagram.maxOfOrNull { it.phiMn } ?: 0.0)) {
            diagram.minOfOrNull { it.phiPn } ?: 0.0
        } else {
            diagram.maxOfOrNull { it.phiPn } ?: 0.0
        }
    }

    // ──────────────────────────────────────────────────────────────────────────────
    // 6) الجساءة الجانبية للعمود (Lateral Stiffness)
    //    For frame analysis and drift calculations
    // ──────────────────────────────────────────────────────────────────────────────

    /**
     * حساب الجساءة الجانبية للعمود (k = F/δ) لتحليل الإطارات
     * Calculates the lateral stiffness of the column for frame analysis
     *
     * المعادلات حسب ظروف التثبيت:
     *   - Fixed-Fixed:     k = 12 × EI / L³
     *   - Fixed-Pinned:    k = 3 × EI / L³
     *   - Pinned-Pinned:   k = 0 (unstable laterally, returns minimum)
     *   - Cantilever:      k = 3 × EI / L³
     *
     * @param width  عرض المقطع (mm)
     * @param depth  عمق المقطع (mm)
     * @param unsupportedLength  الطول غير المدعوم (m)
     * @param fcu  مقاومة الخرسانة (MPa)
     * @param fy  إجهاد خضوع الحديد (MPa)
     * @param totalAs  مساحة الحديد الكلية (mm²)
     * @param endConditions  ظروف التثبيت
     * @return الجساءة الجانبية (kN/mm)
     */
    fun calculateLateralStiffness(
        width: Double,
        depth: Double,
        unsupportedLength: Double,
        fcu: Double,
        fy: Double,
        totalAs: Double,
        endConditions: ColumnEndConditions
    ): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("unsupportedLength", unsupportedLength)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        val L = unsupportedLength * 1000.0  // m → mm

        // ── Flexural rigidity ──
        val b = width
        val h = depth
        val Ig = b * h * h * h / 12.0
        val Ec = 4400.0 * sqrt(fcu)
        // The steel's own inertia is taken about the centroid of the bars, the same depth the diagram uses.
        val dPrime = centroidDepthMm(COVER, STIRRUP_DIA, ECPColumn.NOMINAL_BAR_MM)
        val leverArm = (h / 2.0 - dPrime).coerceAtLeast(0.0)
        val Is = totalAs * leverArm * leverArm

        // EI = 0.2 × Ec × Ig + Es × Is (same formula as moment magnification)
        val EI = 0.2 * Ec * Ig + ES * Is  // N.mm²

        // ── Determine end condition factor for stiffness ──
        // Use a simplified approach based on K-factor combinations
        val kTop = endConditions.topCondition.effectiveLengthFactor
        val kBottom = endConditions.bottomCondition.effectiveLengthFactor
        val avgK = (kTop + kBottom) / 2.0

        // Stiffness coefficient based on end conditions
        // Fixed-Fixed → 12, Fixed-Pinned → 3, Pinned-Pinned → 0 (unstable)
        val stiffnessCoeff = when {
            kTop <= 0.7 && kBottom <= 0.7 -> 12.0        // approximately Fixed-Fixed
            kTop <= 0.7 || kBottom <= 0.7 -> 3.0         // Fixed-Pinned or Pinned-Fixed
            avgK <= 0.85 -> 6.0                           // Partially fixed both ends
            else -> 1.5                                    // Pinned-Pinned (very low stiffness)
        }

        // k = coeff × EI / L³  (N/mm)
        val stiffness = stiffnessCoeff * EI / (L * L * L)

        // Convert to kN/mm
        return stiffness / 1000.0
    }
}
