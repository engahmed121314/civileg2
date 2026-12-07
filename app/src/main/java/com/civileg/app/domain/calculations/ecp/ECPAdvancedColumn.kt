package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.PunchingPerimeter
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ColumnDesign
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

/**
 * نتيجة تصنيف النحافة (Short vs Long Column)
 * Result of slenderness classification per ECP 203
 */
data class ColumnSlendernessResult(
    val slendernessRatio: Double,    // λ = K×L/r
    val kFactor: Double,             // effective length factor K
    val radiusOfGyration: Double,    // r in mm
    val shortColumnLimit: Double,    // 15 (rectangular) or 12 (circular)
    val isShortColumn: Boolean,      // true if λ ≤ limit
    val isLongColumn: Boolean,       // true if λ > limit
    val effectiveLength: Double,     // K×L in mm
    val notes: List<String>          // explanatory notes in Arabic/English
)

class ECPAdvancedColumn : ColumnDesign {
    
    private val baseDesign = ECPColumn()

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
        columnPlacement: ColumnPlacement
    ): AdvancedColumnResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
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
        codeNotes.add(CodeReference.ECP.COLUMN_AXIAL)
        codeNotes.add(CodeReference.ECP.COLUMN_REINFORCEMENT_MIN)
        
        // المساحة الكلية
        val Ag = columnType.getGrossArea()
        
        // طول العمود الفعال
        val k = max(endConditions.topCondition.effectiveLengthFactor,
                   endConditions.bottomCondition.effectiveLengthFactor)
        val effectiveLength = k * unsupportedLength * 1000  // mm
        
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
        // Table 6-7, braced, each section type on its own definition (6-4-4): lambda_t / lambda_b 15, lambda_D 12, general lambda_i 50.
        val limit = when (columnType) {
            is ColumnType.Rectangular -> EcpColumnRules.shortLimitLambdaT(true)
            is ColumnType.Circular -> EcpColumnRules.shortLimitLambdaD(true)
            else -> EcpColumnRules.shortLimitLambdaI(true)
        }
        
        val isSlender = slendernessRatio > limit
        if (isSlender) {
            warnings.add("⚠️ Slender column! Second-order effects (P-Delta) must be considered")
            codeNotes.add("ECP 203 6-4 / Table 6-7: Slenderness ratio λ=$slendernessRatio > $limit")
        }
        
        // حساب القدرة المحورية القصوى
        val axialCapacity = calculateAxialCapacity(fcu, fy, columnType, Ag)
        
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
        // Published, not thrown away: the design moments and the 6-4-5-2 pair are what the card and the sheet read.
        // Both stay null below when the path does not use the additional-moment method, which is the short column.
        var secondOrderDeflectionMm: Double? = null
        var additionalMoment: Double? = null
        val (designMomentX, designMomentY) = if (isSlender) {
            // Table 6-7's short limit for this shape, read about each axis: 15 rectangular, 12 circular.
            val shortLimitLambda = if (columnType is ColumnType.Circular) EcpColumnRules.shortLimitLambdaD(true)
            else EcpColumnRules.shortLimitLambdaT(true)
            val axisX = additionalMomentMethod(axialLoad, momentX, momentX, sectionDepth, effectiveLength, shortLimitLambda)
            val axisY = additionalMomentMethod(axialLoad, momentY, momentY, sectionWidth, effectiveLength, shortLimitLambda)
            codeNotes.add(String.format(
                "ECP 203-2025 6-4-5-2: lambda = H0/t about X = %.0f/%.0f = %.2f and about Y = %.0f/%.0f = %.2f; " +
                    "delta = lambda^2 t/2000 = %.1f mm and %.1f mm (6-37a, 6-37b); Madd = P delta = %.1f and %.1f kN.m (6-36)",
                effectiveLength, sectionDepth, axisX.slenderness, effectiveLength, sectionWidth, axisY.slenderness,
                axisX.deflectionMm, axisY.deflectionMm, axisX.additionalMoment, axisY.additionalMoment
            ))
            codeNotes.add(String.format(
                "ECP 203-2025 6-38, the largest of four: M2 = %.1f and %.1f, M1 + Madd = %.1f and %.1f, " +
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
                "ECP 203-2025 6-4-5-2-ب: a column carrying a moment about one axis is designed as a biaxial column " +
                    "under 6-4-6 with the minor-axis first-order moment taken as zero. This page designs the entered " +
                    "moment about one axis; the biaxial check of 6-4-6 is a separate row and does not ride on this one. " +
                    "البند 6-4-5-2-ب: العمود المعرض لعزم حول محور واحد يُصمم كعمود بعزم مزدوج طبقاً للبند 6-4-6 " +
                    "مع اعتبار العزم الابتدائي حول المحور الثانوي مساوياً للصفر. هذه الصفحة تصمم العزم المُدخل حول " +
                    "محور واحد، وفحص العزم المزدوج طبقاً للبند 6-4-6 بند منفصل ولا يُحمَّل على هذا البند"
            )
            // The governing axis, the way the SBC path publishes its factor: the larger of the two.
            secondOrderDeflectionMm = maxOf(axisX.deflectionMm, axisY.deflectionMm)
            additionalMoment = maxOf(axisX.additionalMoment, axisY.additionalMoment)
            axisX.designMoment to axisY.designMoment
        } else {
            // A short column is designed for the entered first-order moment: no added moment is made and none is
            // published as zero. The design moment is a real number here, not a default standing in for one.
            momentX to momentY
        }
        
        // حساب التسليح
        val reinforcementResult = when(columnType) {
            is ColumnType.Rectangular -> baseDesign.calculateReinforcement(
                fcu, fy, columnType.width, columnType.depth, axialLoad, designMomentX, designMomentY, loadCombination
            )
            is ColumnType.Circular -> {
                // تقريب دائري لمربع مكافئ
                val side = sqrt(Ag)
                baseDesign.calculateReinforcement(fcu, fy, side, side, axialLoad, designMomentX, designMomentY, loadCombination)
            }
            else -> {
                val side = sqrt(Ag)
                baseDesign.calculateReinforcement(fcu, fy, side, side, axialLoad, designMomentX, designMomentY, loadCombination)
            }
        }
        
        // ── ECP 203-2025 6-4-5-أ: the Table 6-8 ceiling, and the 6-4-5-ب relaxation named and not applied ──
        // The ceiling is the number a design is read against, so it prints first, per shape and per axis. 6-4-5-ب
        // would relax that ceiling to Table 6-9 for a column meeting four conditions; this page can establish three of
        // them and not the first, so the relaxation is not applied and the limit stays Table 6-8's. The four are the
        // same four the columns page prints (CalculatorEngine.designColumn), so one rule has one wording. Nothing here
        // changes a capacity, and no screen file is touched.
        //
        // Published as values too, not only as notes: the card and the sheet read the same numbers and the same
        // sentence the notes are built from, so neither can state the rule a second way.
        var slendernessCeiling: Double? = null
        var withinSlendernessCeiling: Boolean? = null
        val safetyChecks = mutableListOf<SafetyCheckItem>()
        var relaxationNote: String? = null
        if (isSlender) {
            val circular = columnType is ColumnType.Circular
            val astProvided = reinforcementResult.astProvided
            val capacityOnDesignSteel = calculateAxialCapacity(fcu, fy, columnType, Ag, astProvided)
            val loadRatio = if (capacityOnDesignSteel > 0.0) axialLoad / capacityOnDesignSteel else Double.POSITIVE_INFINITY
            // e of 6-4-5-ب is the eccentricity of the first-order moment on that axis: e = M/Pu, t the depth there.
            val eX = if (axialLoad > 0.0) momentX * 1000.0 / axialLoad else Double.POSITIVE_INFINITY
            val eY = if (axialLoad > 0.0) momentY * 1000.0 / axialLoad else Double.POSITIVE_INFINITY
            val eOverTX = eX / sectionDepth
            val eOverTY = eY / sectionWidth
            val limit = if (circular) EcpColumnRules.maxLambdaD(true) else EcpColumnRules.maxLambdaT(true)
            val lambdaX = effectiveLength / sectionDepth
            val lambdaY = effectiveLength / sectionWidth
            val tableName = if (circular) "6-9-ب" else "6-9-أ"
            val aboveX = lambdaX > limit + 1e-12
            val aboveY = lambdaY > limit + 1e-12
            val inside = !aboveX && !aboveY
            slendernessCeiling = limit
            withinSlendernessCeiling = inside
            // One row per definition the code gives the shape: a rectangular section is read on lambda_t and
            // lambda_b, a circular one on lambda_D = H0/D, which is one number. The rows carry the numbers above,
            // not a second computation.
            if (circular) {
                safetyChecks.add(SafetyCheckItem(
                    name = "6-4-5-أ ceiling, circular (lambda_D = H0/D)",
                    calculated = lambdaX, limit = limit, unit = "", isSafe = inside,
                    codeRef = "6-4-5-أ / Table 6-8"
                ))
            } else {
                safetyChecks.add(SafetyCheckItem(
                    name = "6-4-5-أ ceiling, about X (lambda_t)",
                    calculated = lambdaX, limit = limit, unit = "", isSafe = !aboveX,
                    codeRef = "6-4-5-أ / Table 6-8"
                ))
                safetyChecks.add(SafetyCheckItem(
                    name = "6-4-5-أ ceiling, about Y (lambda_b)",
                    calculated = lambdaY, limit = limit, unit = "", isSafe = !aboveY,
                    codeRef = "6-4-5-أ / Table 6-8"
                ))
            }
            val ratioRow = EcpColumnRules.lambdaExtension(circular, braced = true, loadRatio = loadRatio)
            val topRow = EcpColumnRules.lambdaExtension(circular, braced = true, loadRatio = 0.0)
            val topRatio = topRow?.maxLoadRatio ?: 0.50
            val eOverTOk = eOverTX <= EcpColumnRules.extensionEccentricityLimit &&
                eOverTY <= EcpColumnRules.extensionEccentricityLimit
            val eTextEn = "%.3f about X (e = %.1f mm on t = %.0f mm) and %.3f about Y (e = %.1f mm on b = %.0f mm)"
                .format(eOverTX, eX, sectionDepth, eOverTY, eY, sectionWidth)
            val eTextAr = "%.3f حول X (e = %.1f مم على t = %.0f مم) و%.3f حول Y (e = %.1f مم على b = %.0f مم)"
                .format(eOverTX, eX, sectionDepth, eOverTY, eY, sectionWidth)
            val ratioTextEn = "%.2f on %.0f mm2 of steel (Pu = %.0f kN against %.0f kN applied)"
                .format(loadRatio, astProvided, capacityOnDesignSteel, axialLoad)
            val ratioTextAr = "%.2f على %.0f مم2 من الحديد (Pu = %.0f كN مقابل %.0f كN مطبقة)"
                .format(loadRatio, astProvided, capacityOnDesignSteel, axialLoad)
            val ratioVerdictEn = if (ratioRow == null) "the table has no row at that ratio"
                else "the table allows lambda up to %.0f there".format(ratioRow.lambda)
            val ratioVerdictAr = if (ratioRow == null) "لا يوجد في الجدول صف عند هذه النسبة"
                else "الجدول يسمح هناك بنحافة حتى %.0f".format(ratioRow.lambda)

            // The ceiling row above states the limit and the ratios, so this note does not restate them as a
            // sentence. It carries only what a row cannot: the braced-building assumption the limit comes from, and
            // the arithmetic the ratios were read out of.
            codeNotes.add(
                "ECP 203 6-4-5-أ / Table 6-8, braced building: lambda = H0/t = %.0f/%.0f = %.2f about X and H0/b = %.0f/%.0f = %.2f about Y, read against the limit in the ceiling row, so the column is %s."
                    .format(effectiveLength, sectionDepth, lambdaX, effectiveLength, sectionWidth, lambdaY,
                        if (inside) "inside the limit about both axes" else "above the limit on at least one axis") +
                    " البند 6-4-5-أ / الجدول 6-8، مبنى مقيد: λ = H0/t = %.0f/%.0f = %.2f حول X وH0/b = %.0f/%.0f = %.2f حول Y، مقروءة على الحد في صف الفحص، والعمود %s."
                        .format(effectiveLength, sectionDepth, lambdaX, effectiveLength, sectionWidth, lambdaY,
                            if (inside) "داخل الحد حول المحورين" else "أعلى من الحد في أحد المحورين على الأقل")
            )

            // One sentence, printed in one place: the Status card's 6-4-5-ب row reads this. It used to sit in the
            // notes; a row that repeated it there would print the same rule twice on one page.
            relaxationNote = (
                "ECP 203-2025 6-4-5-ب / Table %s: the relaxation to a limit of %.0f is not applied, so the limit stays the %.0f of Table 6-8. "
                    .format(tableName, topRow?.lambda ?: limit, limit) +
                    "It needs four conditions: (1) first-order moments from external loads only - this page cannot establish where the entered moments came from, so that one is not met here; " +
                    "(2) a moment not increased for the slenderness effect - holds, e is taken from the entered first-order moment; " +
                    "(3) e/t not above %.2f - here ".format(EcpColumnRules.extensionEccentricityLimit) + eTextEn +
                    ", so it is " + (if (eOverTOk) "within the gate" else "above the gate") + "; " +
                    "(4) an axial-load ratio within Table %s - here ".format(tableName) + ratioTextEn + ", and " + ratioVerdictEn + "." +
                    " البند 6-4-5-ب / الجدول %s: الامتداد إلى حد %.0f غير مطبق، فيبقى الحد %.0f من الجدول 6-8. "
                        .format(tableName, topRow?.lambda ?: limit, limit) +
                    "ويحتاج أربعة شروط: (1) عزوم أولية ناتجة عن الأحمال الخارجية فقط - ولا يمكن لهذه الصفحة معرفة مصدر العزوم المُدخلة، فهذا الشرط غير مستوفى هنا؛ " +
                    "(2) عزم غير مكبَّر لتأثير النحافة - مستوفى، فـ e مأخوذة من العزم الأولي المُدخل؛ " +
                    "(3) e/t ألا تزيد على %.2f - وهنا ".format(EcpColumnRules.extensionEccentricityLimit) + eTextAr +
                    "، فهي " + (if (eOverTOk) "داخل الحد" else "أعلى من الحد") + "؛ " +
                    "(4) نسبة الحمل المحوري داخل الجدول %s - وهنا ".format(tableName) + ratioTextAr + "، و" + ratioVerdictAr + "."
            )

            codeNotes.add(
                "App assumptions, not clauses: (1) this page takes no braced/unbraced input, so the limits used are the " +
                    "braced-building ones (Table 6-8: 30 rectangular, 25 circular; Table 6-9: 35 and 28 at a ratio of 0.50); " +
                    "(2) Pu is the axial capacity this app computes for this section on the steel designed here, and it is " +
                    "printed with that steel; the Capacity card prints the same expression on the default 0.8% of Ag, so the " +
                    "two numbers differ - Eq 4-12-أ itself is not read here. " +
                    "افتراضات من التطبيق وليست بنوداً: (1) هذه الصفحة لا تأخذ مدخلاً للمبنى المقيد أو غير المقيد، لذلك " +
                    "تُستخدم حدود المبنى المقيد (الجدول 6-8: 30 مستطيل و25 دائري؛ والجدول 6-9: 35 و28 عند نسبة 0.50)؛ " +
                    "(2) Pu هي القدرة المحورية التي يحسبها التطبيق لهذا المقطع على الحديد المصمم هنا وتُطبع معه، وكارت " +
                    "القدرة يطبع نفس التعبير على النسبة الافتراضية 0.8% من Ag فيختلف الرقمان، والمعادلة 4-12-أ نفسها غير " +
                    "مقروءة هنا."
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
                warnings.add(
                    "⚠️ ECP 203-2025 6-4-5-أ: lambda is above the %.0f limit for this column - $aboveEn - and the 6-4-5-ب ".format(limit) +
                        "relaxation is not applied - it needs first-order moments from external loads only, a moment not increased " +
                        "for the slenderness effect, an e/t not above 0.05 and an axial-load ratio limit, and this page cannot " +
                        "establish the first - so the additional-moment method of 6-4-5-2 is not permitted for the column as " +
                        "entered. The capacities on this page are what that method computed, not a design for this slenderness. " +
                        "⚠️ البند 6-4-5-أ: نسبة النحافة أعلى من الحد %.0f لهذا العمود - $aboveAr - وامتداد البند 6-4-5-ب ".format(limit) +
                        "غير مطبق، فهو يحتاج عزوم أولية من الأحمال الخارجية فقط، و عزماً غير مكبَّر لتأثير النحافة، و e/t ألا " +
                        "تزيد على 0.05، ونسبة حمل محوري داخل حد الجدول، ولا يمكن لهذه الصفحة إثبات الأول، لذلك طريقة العزمة " +
                        "الإضافية في البند 6-4-5-2 غير مسموح بها للعمود كما هو مُدخل. والقدرات المعروضة على هذه الصفحة هي ما " +
                        "حسبته هذه الطريقة، وليست تصميماً لهذه النحافة."
                )
            }
        }

        if (!isSlender) {
            // Below the Table 6-7 short limit there is no 6-4-5 ceiling to read, so the relaxation has nothing to
            // apply to. Said here, once, so the card's row reads a value and does not invent a second wording.
            relaxationNote =
                "6-4-5-ب: below the Table 6-7 short limit no Table 6-8 ceiling is read, so the relaxation has nothing to apply to and its four conditions are not tested on this page. " +
                    "البند 6-4-5-ب: تحت حد العمود القصير في الجدول 6-7 لا يُقرأ حد من الجدول 6-8، فلا شيء يطبَّق عليه الامتداد، وشروطه الأربعة لا تُختبر في هذه الصفحة."
        }

        // فحص القص الاختراقي (Punching Shear Check) - للبلاطات المسطحة فقط
        val punchingResult = if (connectedSlab == ConnectedSlabType.FLAT) {
            checkPunching(columnType, axialLoad, fcu, hasCap, columnPlacement, footingDepth = 200.0)
        } else null

        if (punchingResult != null && punchingResult.assessed && !punchingResult.isSafe) {
            warnings.add("❌ Punching shear failure! Increase section or add column head/cap.")
        }

        // تحليل المخزون وحساب الهالك
        val inventoryAnalysis = inventory?.let { inv ->
            analyzeInventory(reinforcementResult, unsupportedLength, inv)
        }
        
        val biaxialCheck = if (abs(momentX) > 0.1 && abs(momentY) > 0.1) {
            checkBiaxialAtActualSteel(columnType, axialLoad, momentX, momentY, fcu, fy, reinforcementResult.astProvided)
        } else null
        
        codeNotes.add("ECP 203 6-4: Design of Compression Members")
        codeNotes.add("Slab Connection: ${connectedSlab.displayName}")
        if (hasCap) codeNotes.add("Column Cap provided - improved punching resistance")
        
        val steelWeight = (inventoryAnalysis?.totalWeight ?: (Ag * 0.01 * 7850 / 1e6)) * unsupportedLength
        
        // حساب قدرة العزم الحقيقية حسب ECP 203-2025 البند 4-2-1-2-4 (مطبوع ص.4-4 إلى 4-6)
        val h_eff = when(columnType) {
            is ColumnType.Rectangular -> columnType.depth
            is ColumnType.Circular -> columnType.diameter
            else -> sqrt(Ag)
        } - 50.0 // d = h - cover(40) - ties(~10)
        val fs = fy / 1.15 // fy / γs
        // K-method لحساب قدرة العزم
        val As = reinforcementResult.astProvided
        val b = when(columnType) {
            is ColumnType.Rectangular -> columnType.width
            is ColumnType.Circular -> columnType.diameter
            else -> sqrt(Ag)
        }
        val Mu_capacity = fs * As * 0.8 * h_eff / 1e6 // kN.m (تقريبي: R=0.8d)
        // فحص K_bal
        val K_check = Mu_capacity * 1e6 / (fcu * b * h_eff * h_eff)
        val momentCapX = if (K_check <= 0.186) Mu_capacity else {
            // ECP 203 K-method: z = d*(0.5+√(0.25-K/0.893))
            val z = h_eff * (0.5 + sqrt(max(0.001, 0.25 - 0.186 / 0.893)))
            As * fs * z / 1e6
        }

        return AdvancedColumnResult(
            columnType = columnType,
            slendernessCeiling = slendernessCeiling,
            withinSlendernessCeiling = withinSlendernessCeiling,
            safetyChecks = safetyChecks,
            relaxationNote = relaxationNote,
            secondOrderDeflectionMm = secondOrderDeflectionMm,
            additionalMoment = additionalMoment,
            designMomentX = designMomentX,
            designMomentY = designMomentY,
            axialCapacity = axialCapacity,
            momentCapacityX = momentCapX,
            momentCapacityY = momentCapX,
            slendernessRatio = slendernessRatio,
            isSlender = isSlender,
            effectiveLength = effectiveLength,
            reinforcementResult = reinforcementResult,
            inventoryAnalysis = inventoryAnalysis,
            biaxialCheck = biaxialCheck,
            punchingCheck = punchingResult,
            warnings = warnings,
            codeNotes = codeNotes,
            steelWeightPerMeter = steelWeight / unsupportedLength,
            concreteVolumePerMeter = Ag / 1e6
        )
    }
    
    internal fun checkPunching(
        type: ColumnType, pu: Double, fcu: Double, hasCap: Boolean,
        columnPlacement: ColumnPlacement, footingDepth: Double = 200.0
    ): PunchingCheckResult {
        // ECP 203-2025 4-2-2-3 (punching shear), Eq 4-45 and 4-46 (printed pp.4-27, 4-28; PDF 107, 108): concrete only.
        // Critical section at d/2 from the loaded area (Fig 4-13).
        val d = footingDepth - 20.0 - 10.0  // d = slab thickness - cover - bar/2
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
            note = PunchingPerimeter.note(columnPlacement, d)
        )
    }

    // حساب القدرة المحورية الإسمية حسب ECP 203
    // Pu = φ × α × [0.67×fcu/γc × (Ag-Ast) + fy/γs × Ast]
    private fun calculateAxialCapacity(fcu: Double, fy: Double, columnType: ColumnType, Ag: Double, Ast: Double = 0.0): Double {
        val GAMMA_C = 1.5
        val GAMMA_S = 1.15
        val ALPHA = 0.8
        // ECP 203 does NOT use a separate phi factor - gamma_c and gamma_s are sufficient
        // The steel the caller provides, not a clamped area - same rule as ECPColumn.calculateAxialCapacity. The 4%
        // maximum of 6-4-7 is a limit on the section and is checked where the steel is chosen; the guard here is physical.
        val ast = if (Ast > 0) Ast.coerceAtMost(Ag) else 0.008 * Ag
        val concreteStress = 0.67 * fcu / GAMMA_C
        val steelStress = fy / GAMMA_S
        val designCapacity = ALPHA * (concreteStress * (Ag - ast) + steelStress * ast)
        return designCapacity / 1000.0 // kN
    }
    
    private fun analyzeInventory(result: ReinforcementResult, height: Double, inventory: RebarInventory): InventoryAnalysisResult {
        val analyzer = AnalyzeRebarInventory()
        return analyzer.analyze(result.astRequired, result.numberOfBars * height, inventory, DesignCode.ECP, height)
    }
    
    // Biaxial bending, ECP 203-2025 Eq 6-47 (Table 6-12-c): (Mux/Mux0)^a + (Muy/Muy0)^a <= 1.
    // Mux0 and Muy0 are the uniaxial capacities of the section WITH THE STEEL PROVIDED at the actual Pu, taken from the
    // P-M interaction of ECPColumn; a = alpha_n(Pu/Po) with Po the axial capacity of the same section and steel.
    internal fun checkBiaxialAtActualSteel(type: ColumnType, Pu: Double, Mx: Double, My: Double, fcu: Double, fy: Double, astProvided: Double): BiaxialCheckResult {
        val (b, h) = when (type) {
            is ColumnType.Rectangular -> type.width to type.depth
            is ColumnType.Circular -> type.diameter to type.diameter
            else -> sqrt(type.getGrossArea()).let { it to it }
        }
        // Mx acts about the x axis (depth h resists), My about the y axis (depth b resists)
        // Each axis carries axial compression: material factors of ECP 203-2025 3-2-1-2, Eq 3-16-a/b at that axis's design e
        val fx = EcpColumnRules.bendingWithAxialFactors(Pu * 1000.0, abs(Mx) * 1e6, h)
        val fy2 = EcpColumnRules.bendingWithAxialFactors(Pu * 1000.0, abs(My) * 1e6, b)
        val mx0 = baseDesign.uniaxialMomentCapacity(fcu, fy, b, h, astProvided, Pu, fx.gammaC, fx.gammaS)
        val my0 = baseDesign.uniaxialMomentCapacity(fcu, fy, h, b, astProvided, Pu, fy2.gammaC, fy2.gammaS)
        val po = calculateAxialCapacity(fcu, fy, type, b * h, astProvided)
        val alpha = EcpColumnRules.alphaN(if (po > 0) Pu / po else 1.0)
        val factor = if (mx0 > 0 && my0 > 0) {
            (abs(Mx) / mx0).pow(alpha) + (abs(My) / my0).pow(alpha)
        } else 2.0   // Pu above the capacity of the section: the check fails
        return BiaxialCheckResult(
            abs(Mx), abs(My), factor,
            factor <= 1.0,
            String.format("ECP 203 Eq 6-47 with Table 6-12-c, alpha=%.2f, Mux0 %.1f, Muy0 %.1f kN.m at Pu %.0f kN, steel provided %.0f mm2; Eq 3-16-a/b gamma_c %.3f / %.3f, gamma_s %.3f / %.3f (x / y axis)", alpha, mx0, my0, Pu, astProvided, fx.gammaC, fy2.gammaC, fx.gammaS, fy2.gammaS)
        )
    }

    override fun calculateAxialCapacity(fcu: Double, fy: Double, width: Double, depth: Double, 
                                       reinforcementArea: Double, loadCombination: LoadCombination): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        return baseDesign.calculateAxialCapacity(fcu, fy, width, depth, reinforcementArea, loadCombination)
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
    override fun getMinCover(): Double = 40.0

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

        /**
         * Tie diameter for a column with a given largest longitudinal bar.
         *
         * ECP 203-2025 6-4-7 item (ح), printed page 6-50 (PDF page 246): the tie diameter is at least a quarter of
         * the largest longitudinal bar and not less than 8 mm, so max(8, d_b / 4). The app keeps a 10 mm floor,
         * stricter than the code's 8 mm - the same floor ECPColumn applies to the bars it designs - so nothing this
         * page already prints moves for a bar at or below 40 mm; above that the clause governs and the tie grows.
         *
         * @param largestBarDia the largest longitudinal bar in the set being detailed, mm; 0.0 when the caller has
         *   no bar set in hand, which leaves the 10 mm floor in force.
         */
        fun tieDia(largestBarDia: Double): Double = max(10.0, EcpColumnRules.tieMinDia(largestBarDia))
    }

    // ──────────────────────────────────────────────────────────────────────────────
    // 1) منحنى التفاعل P-M — app method (strain compatibility); the stress block and steel stresses are
    //    ECP 203-2025 4-2-1-2-4 (printed pp.4-4 to 4-6) with fy/γs per Eq 4-1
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
        largestBarDia: Double = 0.0
    ): List<InteractionDiagramPoint> {
        val h = depth
        val b = width
        val dPrime = COVER + tieDia(largestBarDia)                   // mm
        val d = h - dPrime                                         // mm to extreme tension steel
        val fsYield = fy / GAMMA_S                                  // MPa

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
            val epsilonYield = fy / ES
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
     *    for a circular section (6-37c). The general case of 6-37d divides by 30000, as printed on page 6-46.
     *  - Madd = P x delta (6-36).
     *  - the design moment is the largest of M2, M1 + Madd, M1 + Madd/2 and P x e_min (6-38).
     *  - M1 is the first-order moment at the critical section near mid-height, from
     *    M1 = 0.4 M1(end) + 0.6 M2 >= 0.4 M2 (6-39), with M1(end) negative for double curvature.
     *  - e_min is the minimum eccentricity of 6-4-3, max(0.05 t, 20 mm) (EcpColumnRules.minEccentricity).
     *
     * The clause prints no cap on Madd, on delta or on Madd/M2, and none is applied here.
     *
     * @param m1EndKnM the end moment that goes into 6-39; this page passes M2 (single curvature, app assumption)
     * @param sideMm the section side in the plane of bending, which is t of 6-37a
     * @param effectiveLengthMm H0 for the direction being designed
     * @param shortLimitLambda the Table 6-7 short limit for this section's shape, read about THIS axis. 6-4-5-2 is a
     *   second-order effect about a slender direction; an axis whose lambda is at or below that limit has none, so no
     *   added moment is formed about it. Without this gate the method adds Madd about the stiff axis of a column that
     *   is slender about the other one, which is 6-4-5-2 applied where the code does not apply it.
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
        val lambda = effectiveLengthMm / sideMm
        val delta = lambda * lambda * sideMm / 2000.0                  // Eq 6-37a / 6-37b
        val madd = if (lambda <= shortLimitLambda) 0.0                 // no second-order effect about a short direction
        else axialLoadKn * delta / 1000.0                              // Eq 6-36, kN.m
        val m2 = firstOrderMomentKnM
        val m1 = (0.4 * m1EndKnM + 0.6 * m2).coerceAtLeast(0.4 * m2)   // Eq 6-39
        val eMin = EcpColumnRules.minEccentricity(sideMm)              // 6-4-3
        val pEMin = axialLoadKn * eMin / 1000.0
        val candidates = listOf(
            "M2" to m2,
            "M1 + Madd" to m1 + madd,
            "M1 + Madd/2" to m1 + madd / 2.0,
            "P e_min" to pEMin
        )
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
    // 3) تصميم عمود حلزوني (Spiral Column)  —  ECP 203-2025 4-2-1-3 (Eq 4-12-b, 4-12-c)
    //    Spiral Reinforcement Design for Circular Columns
    // ──────────────────────────────────────────────────────────────────────────────

    /**
     * تصميم عمود دائري حلزوني حسب الكود المصري ECP 203-2025 4-2-1-3 (المعادلات 4-12-ب و4-12-ج)
     *
     * يستخدم معامل φ = 0.75 بدلاً من 0.65 للأعمدة العادية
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
        loadCombination: LoadCombination
    ): AdvancedColumnResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("diameter", diameter)
        InputGuard.nonNegative("axialLoad", axialLoad)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // معامل أمان للأعمدة الحلزونية: α_spiral = 0.85 (ECP 203 — sole reduction, no separate φ)
        val ALPHA_SPIRAL = 0.85
        codeNotes.add("ECP 203-2025 4-2-1-3: عمود حلزوني (Spiral Column)")
        codeNotes.add(String.format("معامل التخفيض α_spiral = %.2f (بدل 0.80 للأعمدة العادية)", ALPHA_SPIRAL))
        codeNotes.add("Biaxial bending: a circular section can be bent about both axes. The biaxial interaction of "
            + "Eq 6-47 with Table 6-12-ج is not checked on this spiral-column path; the axial load and one moment "
            + "are designed here, so no biaxial verdict is reported.")

        val Ag = PI * diameter * diameter / 4.0
        val cover = COVER
        val dSpiral = 8.0  // قطر الحلزون الافتراضي (mm)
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
        val steelDesignStress = fy / GAMMA_S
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

        // ── Axial capacity with spiral φ ──
        val axialCapacity = calculateAxialCapacityWithPhi(fcu, fy, Ag, reinforcementResult.astProvided, ALPHA_SPIRAL)

        // ── Moment capacity (approximate for circular) ──
        val dEff = diameter - cover - tieDia(reinforcementResult.barDiameter)
        val muCap = reinforcementResult.astProvided * (fy / GAMMA_S) * 0.8 * dEff / 1e6

        codeNotes.add(String.format("القدرة المحورية (مع α=%.2f) = %.1f kN", ALPHA_SPIRAL, axialCapacity))
        codeNotes.add(String.format("تباعد الكانات الحلزونية s = %.0f mm", sProvided))

        val inventoryAnalysis = inventory?.let { inv ->
            analyzeInventory(reinforcementResult, unsupportedLength, inv)
        }

        return AdvancedColumnResult(
            columnType = columnType,
            axialCapacity = axialCapacity,
            momentCapacityX = muCap,
            momentCapacityY = muCap,
            slendernessRatio = slendernessRatio,
            isSlender = isSlender,
            effectiveLength = effectiveLength,
            reinforcementResult = reinforcementResult,
            inventoryAnalysis = inventoryAnalysis,
            // A circular section can carry a moment about each axis; what it lacks is a distinction between the two
            // axes, not the second moment. The biaxial interaction check of Eq 6-47 with Table 6-12-ج runs only from
            // the general path, so it is not performed here, and the absence is reported in the notes below.
            biaxialCheck = null,
            punchingCheck = null,
            warnings = warnings,
            codeNotes = codeNotes,
            steelWeightPerMeter = reinforcementResult.astProvided * 7850.0 / 1e6 +
                                   (4.0 * asSpiral * PI * coreDiameter / max(sProvided, 1.0)) * 7850.0 / 1e6,
            concreteVolumePerMeter = Ag / 1e6
        )
    }

    /**
     * حساب القدرة المحورية مع معامل تخفيض مخصص
     * Axial capacity with a custom reduction factor (α=0.80 tied, α=0.85 spiral)
     * The factor is the SOLE reduction — material safety factors (γc, γs) are already inside.
     */
    private fun calculateAxialCapacityWithPhi(
        fcu: Double, fy: Double, Ag: Double, Ast: Double, phi: Double
    ): Double {
        val ast = Ast.coerceAtMost(Ag * 0.08)
        val concreteStress = 0.67 * fcu / GAMMA_C
        val steelStress = fy / GAMMA_S
        val nominalCapacity = concreteStress * (Ag - ast) + steelStress * ast
        return phi * nominalCapacity / 1000.0  // kN  (phi is the sole reduction: 0.80 or 0.85 spiral)
    }

    // ──────────────────────────────────────────────────────────────────────────────
    // 4) تصنيف العمود: قصير أم طويل  —  ECP 203-2025 6-4-4 / 6-4-5 (Tables 6-7 and 6-8)
    //    Short Column vs Long Column Classification
    // ──────────────────────────────────────────────────────────────────────────────

    /**
     * تصنيف العمود إلى قصير أو طويل حسب نسبة النحافة
     * Classifies the column as short or long based on slenderness ratio per ECP 203
     *
     * @param unsupportedLength الطول غير المدعوم (m)
     * @param width  عرض المقطع (mm)
     * @param depth  عمق المقطع (mm)
     * @param endConditions ظروف التثبيت
     * @param columnType نوع العمود
     * @return ColumnSlendernessResult
     */
    fun checkShortColumnVsLongColumn(
        unsupportedLength: Double,
        width: Double,
        depth: Double,
        endConditions: ColumnEndConditions,
        columnType: ColumnType
    ): ColumnSlendernessResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("unsupportedLength", unsupportedLength)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.notNull("columnType", columnType)

        val notes = mutableListOf<String>()

        // ── K factor: max of top and bottom conditions ──
        val kFactor = max(
            endConditions.topCondition.effectiveLengthFactor,
            endConditions.bottomCondition.effectiveLengthFactor
        )
        // No ECP 203 clause read here tabulates k by end condition. Taking the larger of the two end factors is this
        // app's own rule, not a code value, and the note says so rather than implying a clause behind it.
        notes.add(String.format(
            "معامل الطول الفعال K = %.2f (max of top=%.2f, bottom=%.2f) - قاعدة التطبيق: لا يوجد بند في ECP 203 يحدد K بحسب ظروف النهايات / the app's rule: no ECP 203 clause read here tabulates K by end condition",
            kFactor,
            endConditions.topCondition.effectiveLengthFactor,
            endConditions.bottomCondition.effectiveLengthFactor
        ))

        // ── Radius of Gyration r ──
        val radiusOfGyration = when (columnType) {
            is ColumnType.Circular -> columnType.diameter / 4.0
            is ColumnType.Rectangular -> EcpColumnRules.radiusRect(min(columnType.width, columnType.depth))
            is ColumnType.LShaped -> columnType.thickness / sqrt(12.0)
            is ColumnType.TShaped -> min(columnType.webWidth, columnType.flangeThickness) / sqrt(12.0)
            is ColumnType.Composite -> min(columnType.concreteWidth, columnType.concreteDepth) / sqrt(12.0)
            is ColumnType.Tubular -> (columnType.outerDiameter + columnType.innerDiameter) / 8.0
        }

        notes.add(String.format("نصف القطر الدوراني r = %.1f mm", radiusOfGyration))

        // ── Effective length and slenderness ratio ──
        val effectiveLength = kFactor * unsupportedLength * 1000.0  // mm
        // Table 6-7 (braced): lambda_t / lambda_b = He/t vs 15, lambda_D = He/D vs 12; other sections lambda_i = He/i vs 50. No conversion.
        val slendernessRatio = when (columnType) {
            is ColumnType.Rectangular -> effectiveLength / min(columnType.width, columnType.depth)
            is ColumnType.Circular -> effectiveLength / columnType.diameter
            else -> effectiveLength / radiusOfGyration
        }

        // ── Short column limits per ECP 203 ──
        val shortColumnLimit = when (columnType) {
            is ColumnType.Rectangular -> EcpColumnRules.shortLimitLambdaT(true)
            is ColumnType.Circular -> EcpColumnRules.shortLimitLambdaD(true)
            else -> EcpColumnRules.shortLimitLambdaI(true)
        }

        val isShortColumn = slendernessRatio <= shortColumnLimit
        val isLongColumn = !isShortColumn

        notes.add(String.format("الطول الفعال KL = %.0f mm (%.2f m)", effectiveLength, effectiveLength / 1000.0))
        notes.add(String.format("نسبة النحافة λ = %.1f", slendernessRatio))
        notes.add(String.format("حد العمود القصير λ_lim = %.0f (%s)", 
            shortColumnLimit,
            if (columnType is ColumnType.Circular) "دائري" else "مستطيل"
        ))
        // The limit above is the braced-building one of Table 6-7 (lambda_t / lambda_b 15, lambda_D 12, lambda_i 50). This
        // page takes no braced/unbraced input, so the braced limit is the app's assumption and not the clause's selection.
        notes.add(
            "حد العمود القصير المستخدم هو حد المبنى المقيد (الجدول 6-7): هذه الصفحة لا تأخذ مدخلاً للمبنى المقيد أو غير " +
                "المقيد، فاختيار الحد المقيد افتراض من التطبيق وليس اختياراً من البند. " +
                "The short-column limit used is the braced-building one of Table 6-7: this page takes no braced/unbraced " +
                "input, so choosing the braced limit is the app's assumption, not the clause's selection."
        )

        if (isShortColumn) {
            notes.add("✅ العمود قصير (Short Column) — لا حاجة للعزمة الإضافية / Short column: the additional moment of 6-4-5-2 does not apply")
        } else {
            notes.add(
                "⚠️ العمود طويل (Long Column): نسبة النحافة أعلى من حد الجدول 6-7، فتُطبق طريقة العزمة الإضافية في البند " +
                    "6-4-5-2 (الجدول 6-8 هو حدها الأعلى). " +
                    "⚠️ Long column: lambda is above the Table 6-7 short-column limit, so the additional-moment method of " +
                    "ECP 203-2025 6-4-5-2 applies, with Table 6-8 as its upper limit."
            )
        }

        // ── Additional checks ──
        if (slendernessRatio > 100.0) {
            notes.add(String.format("⚠️ نسبة النحافة عالية جداً (λ=%.1f > 100) — يُنصح بإعادة النظر في تصميم النظام الإنشائي", slendernessRatio))
        }

        // ── End condition recommendations ──
        if (isLongColumn && kFactor > 0.9) {
            notes.add("💡 لتحسين الأداء: يمكن تقليل K بتثبيت أفضل للأطراف (مثال: Fixed-Fixed → K=0.65)")
        }

        return ColumnSlendernessResult(
            slendernessRatio = slendernessRatio,
            kFactor = kFactor,
            radiusOfGyration = radiusOfGyration,
            shortColumnLimit = shortColumnLimit,
            isShortColumn = isShortColumn,
            isLongColumn = isLongColumn,
            effectiveLength = effectiveLength,
            notes = notes
        )
    }

    // ──────────────────────────────────────────────────────────────────────────────
    // 5) فحص الانحناء الثنائي المحسّن (Enhanced Biaxial Bending Check)
    //    Uses Bresler reciprocal load method + Load Contour method
    // ──────────────────────────────────────────────────────────────────────────────

    /**
     * فحص الانحناء الثنائي المحسّن بطريقة Bresler وطريقة Load Contour
     * Enhanced biaxial bending check. The Load Contour method is ECP 203-2025 6-4-6-2, Eq 6-47 with Table 6-12-ج.
     * The reciprocal-load method used alongside it has no clause in the held print that this code has read, and is
     * used here without one.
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
        fy: Double = 360.0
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
        val Ag = b * h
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
        // ECP 203-2025 Table 6-12-c: alpha_n from the table, replaces the Hsu fit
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
            mxRatio = if (Mnx > 0) abs(Mx) / Mnx else 0.0,
            myRatio = if (Mny > 0) abs(My) / Mny else 0.0,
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
        endConditions: ColumnEndConditions,
        largestBarDia: Double = 0.0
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
        val dPrime = COVER + tieDia(largestBarDia)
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
