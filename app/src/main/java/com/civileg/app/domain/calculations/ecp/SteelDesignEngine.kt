package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.entities.CodeReference
import kotlin.math.*

/**
 * محرك تصميم المنشآت المعدنية حسب ECP 205 (الكود المصري للمنشآت المعدنية)
 * يعتمد على طريقة LRFD (Load and Resistance Factor Design)
 * يغطي: الكمرات، الأعمدة، الالتواء البعرضي، الانبعاج المحلي
 */
class SteelDesignEngine {

    companion object {
        // معاملات المقاومة المستخدمة في هذا المحرك: انحناء 0.85، ضغط 0.80، شد خضوع 0.85 / تمزق 0.70
        // الانحناء والقص والشد مقروءة من طبعة الكود: قاعدة الانحناء 5.1.2، قاعدة القص 5.2.2، وقاعدة الشد 3.1.1.
        // معامل الضغط 0.80 مقروء من الطبعة في الموضعين: الفصل الرابع يطبعه بجوار المعادلة 4.1، والبند 7.1 يعيده
        // مع معادلة التفاعل. الرقمان واحد، والمرجعان مذكوران كليهما لأن كلاً منهما مقروء من الطبعة.
        private const val PHI_BENDING = 0.85      // معامل المقاومة للانحناء - ECP 205-LRFD 5.1.2
        private const val PHI_COMPRESSION = 0.80  // معامل المقاومة للضغط - ECP 205-LRFD الفصل 4 بجوار 4.1، والبند 7.1
        private const val PHI_SHEAR = 0.85        // معامل المقاومة للقص - ECP 205-LRFD 5.2.2
        /**
         * E and G as ECP 205 LRFD section 1.3.2 prints them: E = 2100 t/cm2 and G = 810 t/cm2, at 98.0665 MPa per t/cm2, which is
         * 205,939.65 and 79,433.87 MPa; taken as 205,939 and 79,434. This is the code's number. It is not 200000 or 77000, and nobody should
         * "correct" it back to the round figure: results here must match ECP 205, not the textbook value.
         */
        private const val E_STEEL = 205939.0       // معامل مرونة الصلب MPa (ECP 205 LRFD 1.3.2: 2100 t/cm2)
        private const val G_STEEL = 79434.0        // معامل القص MPa (ECP 205 LRFD 1.3.2: 810 t/cm2)

        /** One tonne-force in kN, the unit ECP 205 5.2.2 prints Vn in: 1 t = 9.80665 kN. */
        private const val KN_PER_TON = 9.80665

        /** One tonne-centimetre in kN.m, the unit ECP 205 5.1.3 prints the flexural moments in. */
        private const val TCM_TO_KNM = 0.0980665
    }

    /**
     * A steel grade as this engine carries it: the three grades ECP 205 LRFD Table 1.1 prints (strength read from the table
     * by thickness band, see [EcpSteelStrength]), or any other grade with its own yield. There is no table of Fy here: a value
     * nobody can trace to the print has no place in this class.
     */
    class SteelGrade private constructor(
        val name: String,
        private val printed: EcpSteelStrength.Printed?,
        private val ownFy: Double,
        private val ownFu: Double,
        private val ownSource: String
    ) {
        fun strength(thicknessMm: Double?): EcpSteelStrength.Strength =
            if (printed != null) EcpSteelStrength.printed(printed, thicknessMm)
            else EcpSteelStrength.own(name, ownFy, ownFu, ownSource)

        fun getGradeName() = when (printed) {
            // The grade is named as Table 1.1 names it. The S235/S275/S355 labels were another standard's grades with different yields.
            EcpSteelStrength.Printed.ST37 -> EcpSteelStrength.Printed.ST37.label
            EcpSteelStrength.Printed.ST44 -> EcpSteelStrength.Printed.ST44.label
            EcpSteelStrength.Printed.ST52 -> EcpSteelStrength.Printed.ST52.label
            null -> name
        }

        companion object {
            fun printed(p: EcpSteelStrength.Printed) = SteelGrade(p.label, p, 0.0, 0.0, "")
            fun own(name: String, fyMpa: Double, fuMpa: Double, source: String): SteelGrade {
                require(fyMpa > 0.0 && fuMpa > 0.0) { "Fy and Fu of a grade must be positive" }
                return SteelGrade(name, null, fyMpa, fuMpa, source)
            }
            val ST37 = printed(EcpSteelStrength.Printed.ST37)
            val ST44 = printed(EcpSteelStrength.Printed.ST44)
            val ST52 = printed(EcpSteelStrength.Printed.ST52)
        }
    }

    /** The thicker of flange and web: the one that reaches the lower Table 1.1 band first (safe direction). */
    private fun governingThickness(section: SectionProperties): Double = max(section.tf, section.tw)

    private fun fyOf(section: SectionProperties, grade: SteelGrade): Double =
        grade.strength(governingThickness(section)).fyMpa

    /**
     * Fy in t/cm2. ECP 205 writes its classification and shear limits as a tabulated coefficient
     * over sqrt(Fy) in these units, so those clauses are read in this unit and not in MPa.
     */
    private fun tFyOf(section: SectionProperties, grade: SteelGrade): Double =
        fyOf(section, grade) / EcpSteelStrength.T_PER_CM2_TO_MPA

    /**
     * Which of the print's exits owns a slender section. ECP 205 5.1.3.3, gives a real
     * strength for a flange at or below lambda 30 (Eq 5.18 against Eq 5.11, or Eq 5.12 against 5.19)
     * and sends a flange above 30 to Chapter 13, cold-formed sections, which is outside this engine.
     * A slender web is Chapter 6.2, which designs the compression flange inside itself,
     * so a section slender in both elements is one refusal, the web's.
     */
    enum class SlenderFlexure { FLANGE_5133, FLANGE_CHAPTER_13, WEB_62 }

    /** The print's exit for this section, or null when it is not slender. */
    fun slenderFlexureCase(section: SectionProperties, grade: SteelGrade): SlenderFlexure? {
        val limits = EcpSectionClassification.iSectionFlexure(
            EcpSectionClassification.Fabrication.ROLLED, tFyOf(section, grade)
        )
        val lambdaFlange = (section.b - section.tw) / (2.0 * section.tf)
        val lambdaWeb = (section.h - 2.0 * section.tf) / section.tw
        if (lambdaWeb > limits.web.nonCompact) return SlenderFlexure.WEB_62
        if (lambdaFlange <= limits.flange.nonCompact) return null
        return if (lambdaFlange > 30.0) SlenderFlexure.FLANGE_CHAPTER_13 else SlenderFlexure.FLANGE_5133
    }

    /**
     * The clause a slender section's flexural capacity would need, or null when the section is not
     * slender. Callers use it as the gate; the sentence the user reads comes from [slenderRefusalEn].
     */
    fun slenderFlexureClause(section: SectionProperties, grade: SteelGrade): String? =
        when (slenderFlexureCase(section, grade)) {
            SlenderFlexure.FLANGE_5133 -> "5.1.3.3"
            SlenderFlexure.FLANGE_CHAPTER_13 -> "5.1.3.3 Chapter 13"
            SlenderFlexure.WEB_62 -> "6.2"
            null -> null
        }

    /**
     * The refusal that stands where a slender section's capacity would be: the clause that owns the
     * section, what it requires, and the ratio that made the section slender. Empty when it is not
     * slender. The printed page of each clause is in docs/CLAUSE_LOG.md and the commit, not on the
     * card: the reader looks up a clause label, not a page number.
     */
    fun slenderRefusalEn(section: SectionProperties, grade: SteelGrade): String {
        val limits = EcpSectionClassification.iSectionFlexure(
            EcpSectionClassification.Fabrication.ROLLED, tFyOf(section, grade)
        )
        val lambdaFlange = (section.b - section.tw) / (2.0 * section.tf)
        val lambdaWeb = (section.h - 2.0 * section.tf) / section.tw
        return when (slenderFlexureCase(section, grade)) {
            SlenderFlexure.FLANGE_5133 ->
                ("Slender flange (λf=%.1f > λrf=%.1f): ECP 205 5.1.3.3 gives Mn as the smaller of " +
                    "Eq 5.18 (C' Sx/λ², C' = 817 for a rolled section) and Eq 5.11 on the gross " +
                    "properties with Cb = 1. This engine does not compute it yet, so no capacity is shown.")
                    .format(lambdaFlange, limits.flange.nonCompact)
            SlenderFlexure.FLANGE_CHAPTER_13 ->
                ("Slender flange (λf=%.1f > 30): ECP 205 5.1.3.3 sends a flange above λ = 30 to " +
                    "Chapter 13, cold-formed sections. That chapter is outside this engine's scope, " +
                    "so no capacity is shown.")
                    .format(lambdaFlange)
            SlenderFlexure.WEB_62 ->
                ("Slender web (λw=%.1f > λrw=%.1f): ECP 205 6.2 gives Mn from Eq 6.5 and 6.6 with " +
                    "R_PG from Eq 6.8. This engine does not compute it yet, so no capacity is shown.")
                    .format(lambdaWeb, limits.web.nonCompact) + flangeAlsoSlenderEn(lambdaFlange, limits.flange.nonCompact)
            null -> ""
        }
    }

    /** A section slender in both elements is one refusal, so the flange ratio rides in the web's line. */
    private fun flangeAlsoSlenderEn(lambdaFlange: Double, lambdaRf: Double): String =
        if (lambdaFlange > lambdaRf) " The flange is slender too (λf=%.1f > λrf=%.1f).".format(lambdaFlange, lambdaRf)
        else ""

    /** Arabic twin of [slenderRefusalEn]. Empty when the section is not slender. */
    fun slenderRefusalAr(section: SectionProperties, grade: SteelGrade): String {
        val limits = EcpSectionClassification.iSectionFlexure(
            EcpSectionClassification.Fabrication.ROLLED, tFyOf(section, grade)
        )
        val lambdaFlange = (section.b - section.tw) / (2.0 * section.tf)
        val lambdaWeb = (section.h - 2.0 * section.tf) / section.tw
        return when (slenderFlexureCase(section, grade)) {
            SlenderFlexure.FLANGE_5133 ->
                ("شفة نحيفة (λf=%.1f > λrf=%.1f): البند ECP 205 5.1.3.3 يعطي Mn كالأصغر من المعادلة 5.18 " +
                    "(C' Sx/λ²، وC' = 817 للمقطع المدرفل) والمعادلة 5.11 على خواص المقطع الكاملة مع Cb = 1. " +
                    "المحرك لا يحسبها بعد، فلا تُعرض قدرة.")
                    .format(lambdaFlange, limits.flange.nonCompact)
            SlenderFlexure.FLANGE_CHAPTER_13 ->
                ("شفة نحيفة (λf=%.1f > 30): البند ECP 205 5.1.3.3 يحيل الشفة فوق λ = 30 إلى الفصل 13 " +
                    "للمقاطع المشكّلة على البارد. هذا الفصل خارج نطاق هذا المحرك، فلا تُعرض قدرة.")
                    .format(lambdaFlange)
            SlenderFlexure.WEB_62 ->
                ("جذع نحيف (λw=%.1f > λrw=%.1f): البند ECP 205 6.2 يعطي Mn من المعادلتين 6.5 و6.6 " +
                    "مع R_PG من المعادلة 6.8. المحرك لا يحسبها بعد، فلا تُعرض قدرة.")
                    .format(lambdaWeb, limits.web.nonCompact) + flangeAlsoSlenderAr(lambdaFlange, limits.flange.nonCompact)
            null -> ""
        }
    }

    /** Arabic twin of [flangeAlsoSlenderEn]. */
    private fun flangeAlsoSlenderAr(lambdaFlange: Double, lambdaRf: Double): String =
        if (lambdaFlange > lambdaRf) " والشفة نحيفة أيضاً (λf=%.1f > λrf=%.1f).".format(lambdaFlange, lambdaRf)
        else ""

    // ===================== نتائج الفحص =====================
    data class SteelCheckResult(
        val utilizationRatio: Double,
        val isSafe: Boolean,
        val classification: String,
        val details: String = ""
    )

    data class BeamDesignResult(
        val momentCheck: SteelCheckResult,
        val shearCheck: SteelCheckResult,
        val deflectionCheck: SteelCheckResult,
        val localBucklingCheck: SteelCheckResult?,
        val isSafe: Boolean,
        val warnings: List<String> = emptyList(),
        /** English twin of [warnings], one string per warning at the same position; exports read this. */
        val warningsEn: List<String> = emptyList(),
        val codeNotes: List<String> = emptyList()
    )

    data class ColumnDesignResult(
        val axialCheck: SteelCheckResult,
        val flexuralCheck: SteelCheckResult?,
        val slendernessRatio: Double,
        val isSlender: Boolean,
        val isSafe: Boolean,
        val warnings: List<String> = emptyList(),
        /** English twin of [warnings], one string per warning at the same position; exports read this. */
        val warningsEn: List<String> = emptyList(),
        val codeNotes: List<String> = emptyList()
    )

    data class SectionProperties(
        val name: String,
        val h: Double,        // mm - الارتفاع الكلي
        val b: Double,        // mm - عرض الشفة
        val tw: Double,       // mm - سماكة الجذع
        val tf: Double,       // mm - سماكة الشفة
        val Ix: Double,       // mm⁴ - عزم القصور حول X
        val Iy: Double,       // mm⁴ - عزم القصور حول Y
        val Zx: Double,       // mm³ - معامل المقطع اللدن حول X
        val Zy: Double,       // mm³ - معامل المقطع اللدن حول Y
        val Sx: Double,       // mm³ - معامل المقطع المرن حول X
        val Sy: Double,       // mm³ - معامل المقطع المرن حول Y
        val rx: Double,       // mm - نصف القطر الدوراني حول X
        val ry: Double,       // mm - نصف القطر الدوراني حول Y
        val A: Double,        // mm² - مساحة المقطع
        val J: Double         // mm⁴ - ثابت الالتواء
    )

    // ===================== تصميم الكمرات =====================

    /**
     * فحص قدرة الكمرة على الانحناء
     * Mn = φ × Fy × Zx (للمقاطع المدمجة)
     * مع فحص الالتواء البعرضي (Lateral-Torsional Buckling)
     */
    fun checkBeamMoment(
        Mu: Double,           // kN.m - العزم التصميمي
        section: SectionProperties,
        grade: SteelGrade = SteelGrade.ST37,
        Lb: Double = 0.0,     // mm - طول الدعم البعرضي (0 = مدعوم بالكامل)
        Cb: Double = 1.0      // معامل التحميل (1.0 للتحميل المنتظم)
    ): SteelCheckResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("section", section)
        InputGuard.notNull("grade", grade)
        // A slender section's capacity needs a clause this engine does not implement. The class is
        // still reported, so the reader sees the class and the refusal side by side.
        val refusalEn = slenderRefusalEn(section, grade)
        if (refusalEn.isNotEmpty()) {
            return SteelCheckResult(
                utilizationRatio = 0.0,
                isSafe = false,
                classification = "Not assessed (لم يُفحص)",
                details = refusalEn
            )
        }
        // ECP 205 5.1.3: the nominal capacity over the unbraced length - the local-buckling value
        // (5.1.3.2 Eq 5.16, smaller of the flange and web) and the lateral-torsional line
        // (Eq 5.3/5.15, 5.6, 5.11) together.
        val Mn = flexuralMn(section, grade, Lb, Cb) // kN.m (القدرة الإسمية)
        val Mn_design = Mn

        val phiMn = PHI_BENDING * Mn_design
        val ratio = Mu / phiMn

        return SteelCheckResult(
            utilizationRatio = ratio,
            isSafe = ratio <= 1.0,
            // Band words only. "Economic"/"Adequate" were judgements with no source behind them.
            classification = when {
                ratio < 0.5 -> "Utilisation under 0.50"
                ratio < 0.85 -> "Utilisation 0.50 to 0.85"
                ratio <= 1.0 -> "Near Limit"
                else -> "Unsafe"
            },
            details = "φMn = ${"%.1f".format(phiMn)} kN.m, Mn = ${"%.1f".format(Mn_design)} kN.m"
        )
    }

    /**
     * فحص قدرة القص
     * Vn = 0.6 × Fy × Aw (Aw = d × tw)
     */
    fun checkBeamShear(
        Vu: Double,           // kN - القوة القصية التصميمية
        section: SectionProperties,
        grade: SteelGrade = SteelGrade.ST37
    ): SteelCheckResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("section", section)
        InputGuard.notNull("grade", grade)
        val hw = (section.h - 2 * section.tf).coerceAtLeast(0.001)
        val Aw = hw * section.tw // mm² - مساحة الجذع
        val hOverTw = hw / section.tw.coerceAtLeast(0.001)
        // ECP 205 5.2.2, unstiffened webs: phi_v = 0.85 and Vn in tons from one of three
        // expressions, keyed on h/tw against 112/sqrt(Fyw) and 139/sqrt(Fyw), with 9500 in the
        // third. Fyw is in t/cm2, so the bands and the 9500 are used as the print writes them and
        // the tons are converted to kN once at the end.
        val tFy = tFyOf(section, grade)
        val band1 = 112.0 / sqrt(tFy)
        val band2 = 139.0 / sqrt(tFy)
        val awCm2 = Aw / 100.0
        val vnTons = when {
            hOverTw <= band1 -> 0.6 * tFy * awCm2
            hOverTw <= band2 -> 0.6 * tFy * awCm2 * band1 / hOverTw
            else -> awCm2 * 9500.0 / (hOverTw * hOverTw)
        }
        val equation = when {
            hOverTw <= band1 -> "5.22"
            hOverTw <= band2 -> "5.23"
            else -> "5.24"
        }
        val Vn = vnTons * KN_PER_TON // kN
        val phiVn = PHI_SHEAR * Vn
        val ratio = Vu / phiVn

        return SteelCheckResult(
            utilizationRatio = ratio,
            isSafe = ratio <= 1.0,
            classification = if (ratio <= 1.0) "Within limit" else "Exceeds limit",
            details = "φVn = ${"%.1f".format(phiVn)} kN, Aw = ${"%.0f".format(Aw)} mm², h/tw = ${"%.1f".format(hOverTw)}, Vn = ${"%.2f".format(vnTons)} t (ECP 205 5.2.2 Eq $equation)"
        )
    }

    /**
     * فحص الانحراف (الحمولة الحية فقط)
     * δ = 5×w×L⁴ / (384×E×I)
     * الحد الافتراضي L/360 قيمة افتراضية للتطبيق وليست بنداً من كود: تُعرض بجوار الرقم في التفاصيل،
     * ويجب تمرير حد الكود عند توفره. لا نسخة كود متاحة لتثبيت حد الانحراف هنا.
     */
    fun checkBeamDeflection(
        w_LL: Double,         // kN/m - الحمل الحي
        span: Double,         // mm - البحر
        section: SectionProperties,
        maxDeflection: Double = span / 360.0 // mm - افتراضي التطبيق L/360، وليس من كود
    ): SteelCheckResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("span", span)
        InputGuard.notNull("section", section)
        val L_m = span / 1000.0
        val I_m4 = section.Ix / 1e12 // m⁴
        val E_kN_m2 = E_STEEL * 1000.0 // MPa (N/mm²) -> kN/m² : 1 MPa = 1000 kN/m²
        val delta = 5 * w_LL * L_m.pow(4) / (384 * E_kN_m2 * I_m4) * 1000 // mm
        val ratio = delta / maxDeflection

        return SteelCheckResult(
            utilizationRatio = ratio,
            isSafe = ratio <= 1.0,
            classification = if (ratio <= 1.0) "Within limit" else "Exceeds limit",
            details = "δ = ${"%.1f".format(delta)} mm, δ_allow = ${"%.1f".format(maxDeflection)} mm (L/360 app default, not a code value)"
        )
    }

    /**
     * تصميم كمرة شامل
     */
    fun designBeam(
        Mu: Double, Vu: Double, w_LL: Double, span: Double,
        section: SectionProperties,
        grade: SteelGrade = SteelGrade.ST37,
        Lb: Double = 0.0
    ): BeamDesignResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("span", span)
        InputGuard.notNull("section", section)
        InputGuard.notNull("grade", grade)
        val warn = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()

        // A slender section is refused before anything is computed. Its flexural capacity needs a
        // clause this engine does not implement, so the page lists it as not designed and says
        // which clause it would need; the classification still reports the class beside it.
        val refusalEn = slenderRefusalEn(section, grade)
        if (refusalEn.isNotEmpty()) {
            return BeamDesignResult(
                momentCheck = SteelCheckResult(
                    utilizationRatio = 0.0,
                    isSafe = false,
                    classification = "Not assessed (لم يُفحص)",
                    details = refusalEn
                ),
                shearCheck = checkBeamShear(Vu, section, grade),
                deflectionCheck = checkBeamDeflection(w_LL, span, section),
                localBucklingCheck = checkLocalBuckling(section, grade),
                isSafe = false,
                warnings = listOf(slenderRefusalAr(section, grade)),
                warningsEn = listOf(refusalEn),
                codeNotes = listOf(
                    CodeReference.ECP.STEEL_BEAM_FLEXURE,
                    "Section: ${section.name} (${grade.getGradeName()})",
                    refusalEn
                )
            )
        }

        val momentCheck = checkBeamMoment(Mu, section, grade, Lb)
        val shearCheck = checkBeamShear(Vu, section, grade)
        val deflectionCheck = checkBeamDeflection(w_LL, span, section)

        // فحص الالتواء البعرضي
        val ltbCheck = if (Lb > 0) {
            val ltbCapacity = flexuralMn(section, grade, Lb, Cb = 1.0)
            val phiMnlb = PHI_BENDING * ltbCapacity
            SteelCheckResult(
                utilizationRatio = Mu / phiMnlb,
                isSafe = Mu <= phiMnlb,
                classification = if (Mu / phiMnlb < 0.85) "OK" else "Near Limit",
                details = "φMnlb = ${"%.1f".format(phiMnlb)} kN.m"
            )
        } else null

        // فحص الانبعاج المحلي
        val localBucklingCheck = checkLocalBuckling(section, grade)

        codeNotes.add(CodeReference.ECP.STEEL_BEAM_FLEXURE)
        codeNotes.add("ECP 205 / AISC 360: LRFD Method")
        codeNotes.add("Section: ${section.name} (${grade.getGradeName()})")
        codeNotes.add("Steel strength, ${grade.strength(governingThickness(section)).basis}")
        codeNotes.add("Ag=%.0f mm², Zx=%.0f mm³, Sx=%.0f mm³".format(section.A, section.Zx, section.Sx))
        if (Lb > 0) {
            val ry = section.ry
            val Lp = 1.76 * ry * sqrt(E_STEEL / fyOf(section, grade))
            codeNotes.add("Lb=%.0fmm, Lp=%.0fmm, Lb%s Lp".format(Lb, Lp, if (Lb <= Lp) "≤" else ">"))
        }

        if (!momentCheck.isSafe) warn(warn, "العزم يتجاوز القدرة - اختر مقطع أكبر", "Moment exceeds the capacity - choose a larger section")
        if (!shearCheck.isSafe) warn(warn, "القص يتجاوز القدرة - زِد سماكة الجذع", "Shear exceeds the capacity - increase the web thickness")
        if (!deflectionCheck.isSafe) warn(warn, "الانحراف يتجاوز الحد المسموح", "Deflection exceeds the allowable limit")
        if (ltbCheck != null && !ltbCheck.isSafe) warn(warn, "الالتواء الجانبي يتجاوز القدرة - قلّل طول الدعم الجانبي أو اختر مقطعاً أكبر", "Lateral-torsional buckling exceeds the capacity - shorten the unbraced length or choose a larger section")

        // The slender branches are refused above, so this path carries the compact and noncompact
        // cases only. A noncompact section takes the smaller of the flange and web values of
        // 5.1.3.2 Eq 5.16, and the note names the element that gave it.
        if (localBucklingCheck.classification.startsWith("Noncompact")) {
            val f = ecpFlexure(section, grade)
            codeNotes.add(
                if (f.governing == "web") {
                    "ECP 205 5.1.3.2 Eq 5.16: the web governs (λw=%.1f > λpw=%.1f); Mn is the smaller of the flange and web values"
                        .format(f.lambdaWeb, f.lambdaPw)
                } else {
                    "ECP 205 5.1.3.2 Eq 5.16: the flange governs (λf=%.1f > λpf=%.1f); Mn is the smaller of the flange and web values"
                        .format(f.lambdaFlange, f.lambdaPf)
                }
            )
            // The print's own words, so the reading is on the page and not only in the clause log:
            // 5-5 sets Mn = Mp for Lb <= L'p and then prints 5.16 under it, and the two cannot both
            // hold for a noncompact section.
            codeNotes.add(
                "ECP 205 5.1.3.2 prints Mn = Mp for Lb ≤ L'p; read literally that gives a noncompact " +
                    "section the plastic moment and skips its local-buckling reduction, so below L'p this " +
                    "engine applies the Eq 5.16 value, which meets Eq 5.6 at L'p"
            )
        }

        return BeamDesignResult(
            momentCheck = momentCheck,
            shearCheck = shearCheck,
            deflectionCheck = deflectionCheck,
            localBucklingCheck = localBucklingCheck,
            isSafe = momentCheck.isSafe && shearCheck.isSafe && deflectionCheck.isSafe,
            warnings = warn.map { it.display },
            warningsEn = warn.map { it.en },
            codeNotes = codeNotes
        )
    }

    // ===================== تصميم الأعمدة =====================

    /**
     * فحص قدرة العمود على الضغط
     * ECP 205 / AISC: Pn = Fcr × Ag
     * Fcr يُحسب حسب منحنيات الانبعاج (a, b, c)
     */
    fun checkColumnCompression(
        Pu: Double,           // kN - الحمل المحوري التصميمي
        section: SectionProperties,
        grade: SteelGrade = SteelGrade.ST37,
        K: Double = 1.0,      // معامل الطول الفعال
        L: Double = 3000.0    // mm - طول العمود
    ): ColumnDesignResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("section", section)
        InputGuard.notNull("grade", grade)
        InputGuard.positive("L", L)
        val warn = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()

        // نسبة النحافة - نأخذ الأكبر بين المحورين rx,ry
        val lambdaX = (K * L) / section.rx.coerceAtLeast(1.0)
        val lambdaY = (K * L) / section.ry.coerceAtLeast(1.0)
        val lambda = max(lambdaX, lambdaY)
        val isSlender = lambda > 100.0 // ECP 205: حد النحافة ~100

        // إجهاد الانبعاج الحرج Fcr
        val Fcr = calculateFcr(lambda, fyOf(section, grade))

        // القدرة المحورية
        val Pn = Fcr * section.A / 1000.0 // kN
        val phiPn = PHI_COMPRESSION * Pn
        val axialRatio = Pu / phiPn

        val axialCheck = SteelCheckResult(
            utilizationRatio = axialRatio,
            isSafe = axialRatio <= 1.0,
            classification = when {
                axialRatio < 0.5 -> "Utilisation under 0.50"
                axialRatio < 0.85 -> "Utilisation 0.50 to 0.85"
                axialRatio <= 1.0 -> "Near Limit"
                else -> "Unsafe"
            },
            details = "λ=$lambda, Fcr=${"%.1f".format(Fcr)} MPa, φPn=${"%.1f".format(phiPn)} kN"
        )

        codeNotes.add(CodeReference.ECP.STEEL_COLUMN_COMPRESSION)
        codeNotes.add("ECP 205 / AISC 360: Compression Members")
        codeNotes.add("Slenderness ratio λ = ${"%.1f".format(lambda)}")
        codeNotes.add("Fcr = ${"%.1f".format(Fcr)} MPa")
        if (isSlender) warn(warn, "عمود نحيف (λ>100) - فحص P-Delta مطلوب", "Slender column (lambda > 100) - a P-Delta check is required")

        return ColumnDesignResult(
            axialCheck = axialCheck,
            flexuralCheck = null,
            slendernessRatio = lambda,
            isSlender = isSlender,
            isSafe = axialCheck.isSafe,
            warnings = warn.map { it.display },
            warningsEn = warn.map { it.en },
            codeNotes = codeNotes
        )
    }

    /**
     * فحص عمود تحت حمل محوري + عزم انحناء (معادلة التفاعل)
     * AISC H1: Pu/φPn + Mux/(φb×Mnx) + Muy/(φb×Mny) ≤ 1.0
     *
     * Mnx in the equation is the chapter-F capacity ([flexuralMn]: the local-buckling value of
     * 5.1.3.2 with the lateral-torsional line over the unbraced length), the same φMn the beam path
     * prints for the same section, so a column and a beam of one section cannot disagree. [L] is the length the slenderness is measured over and [Lb]
     * the unbraced length the buckling is measured over; they are separate inputs because a column can be
     * braced between its ends.
     *
     * The equation and its 0.2 axial threshold are row S-08 of docs/CLAUSE_LOG.md, and they are now the
     * code's own: ECP 205 chapter 7 (combined forces), 7.1 - the interaction of a doubly symmetric
     * member in bending and compression. Above
     * Pu/φcPn = 0.20 the equation is Eq 7.1a, Pu/φcPn + (8/9)(Mux/φbMnx + Muy/φbMny) <= 1.0; below it,
     * Eq 7.1b, Pu/2φcPn + (Mux/φbMnx + Muy/φbMny) <= 1.0. The resistance factors are printed in the same
     * block: φc = 0.80 and φb = 0.85, which is what [PHI_COMPRESSION] and [PHI_BENDING] carry here.
     *
     * This citation used to name chapter 8 and say the clause was not verified, while the notes beside it
     * named AISC 360 H1 - the chapter was wrong and the provenance was honest. Both are now the same
     * thing: the arithmetic above was already 7.1a and 7.1b, so the citation follows the arithmetic
     * rather than the arithmetic being bent to fit a citation.
     */
    fun checkColumnCombined(
        Pu: Double,           // kN
        Mux: Double,          // kN.m
        Muy: Double,          // kN.m
        section: SectionProperties,
        grade: SteelGrade = SteelGrade.ST37,
        K: Double = 1.0,
        L: Double = 3000.0,   // mm - the length the slenderness is measured over
        Lb: Double = L        // mm - the unbraced length the lateral-torsional buckling is measured over
    ): ColumnDesignResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("section", section)
        InputGuard.notNull("grade", grade)
        InputGuard.positive("L", L)
        val warn = mutableListOf<Warn>()
        val codeNotes = mutableListOf<String>()

        // 1. فحص الضغط المحوري
        val compressionResult = checkColumnCompression(Pu, section, grade, K, L)
        val phiPn = PHI_COMPRESSION * calculateFcr(compressionResult.slendernessRatio, fyOf(section, grade)) * section.A / 1000.0

        // 2. فحص الانحناء حول X مع LTB (إن وجد Lb)
        // استخدم LTB capacity إذا كان متاحاً وإلا البلاستيكي
        // The beam path's refusal, for the same reason: the interaction equation cannot run without
        // a flexural capacity, and a slender section's needs a clause this engine does not implement.
        val refusalEn = slenderRefusalEn(section, grade)
        if (refusalEn.isNotEmpty()) {
            val axialOnly = checkColumnCompression(Pu, section, grade, K, L)
            return ColumnDesignResult(
                axialCheck = axialOnly.axialCheck,
                flexuralCheck = SteelCheckResult(
                    utilizationRatio = 0.0,
                    isSafe = false,
                    classification = "Not assessed (لم يُفحص)",
                    details = refusalEn
                ),
                slendernessRatio = axialOnly.slendernessRatio,
                isSlender = axialOnly.isSlender,
                isSafe = false,
                warnings = listOf(slenderRefusalAr(section, grade)),
                warningsEn = listOf(refusalEn),
                codeNotes = listOf(CodeReference.ECP.STEEL_COMBINED_STRESS, refusalEn)
            )
        }

        // Mnx is chapter F, the same nominal moment designBeam prints: Mp for a compact section or
        // the noncompact reduction, then LTB over the unbraced length.
        val MnyFull = fyOf(section, grade) * section.Zy / 1e6
        // The same chapter-F capacity the beam path prints for the same section and unbraced
        // length: ECP 205 5.1.3.2 with Eq 5.6/5.11 over Lb.
        val Mnx = PHI_BENDING * flexuralMn(section, grade, Lb)  // kN.m
        val Mny = PHI_BENDING * MnyFull  // kN.m

        // 3. معادلة التفاعل — ECP 205 البند 7.1، معادلة 7.1a عندما Pu/φPn ≥ 0.2:
        // Pu/(φPn) + 8/9 × (Mux/φMnx + Muy/φMny) ≤ 1.0
        val pr = Pu / phiPn
        val interaction = if (pr >= 0.2) {
            // ECP 205 Eq 7.1a
            pr + (8.0 / 9.0) * (Mux / Mnx + Muy / Mny)
        } else {
            // ECP 205 Eq 7.1b: Pu/(2φPn) + (Mux/φMnx + Muy/φMny) ≤ 1.0
            pr / 2.0 + (Mux / Mnx + Muy / Mny)
        }

        val flexuralCheck = SteelCheckResult(
            utilizationRatio = interaction,
            isSafe = interaction <= 1.0,
            classification = when {
                interaction < 0.5 -> "Utilisation under 0.50"
                interaction < 0.85 -> "Utilisation 0.50 to 0.85"
                interaction <= 1.0 -> "Near Limit"
                else -> "Unsafe"
            },
            details = "P/(φPn)=%.2f, ΣM/(φMn)=%.2f, Interaction=%.2f".format(pr, Mux/Mnx + Muy/Mny, interaction)
        )

        val isSafe = interaction <= 1.0
        if (!isSafe) warn(warn, "معادلة التفاعل = %.2f > 1.0 - زِد المقطع".format(interaction), "Interaction equation = %.2f > 1.0 - choose a larger section".format(interaction))

        codeNotes.add(CodeReference.ECP.STEEL_COMBINED_STRESS)
        codeNotes.add("AISC H1: Combined Axial + Flexure")
        codeNotes.add("Eq: %s (Pu/φPn=%.2f)".format(if (pr >= 0.2) "7.1a" else "7.1b", pr))

        return ColumnDesignResult(
            axialCheck = compressionResult.axialCheck,
            flexuralCheck = flexuralCheck,
            slendernessRatio = compressionResult.slendernessRatio,
            isSlender = compressionResult.isSlender,
            isSafe = isSafe,
            warnings = warn.map { it.display },
            warningsEn = warn.map { it.en },
            codeNotes = codeNotes
        )
    }

    // ===================== حسابات مساعدة =====================

    /**
     * The moments and lengths ECP 205 5.1.3 needs for a rolled I bent about its major axis, read in
     * the units the clause prints: Fy and FL in t/cm2, Sx, Af and rT in cm, d in cm, and the two
     * moments converted to kN.m once, at the end.
     */
    private data class EcpFlexure(
        val Mp: Double,          // kN.m - Eq 5.3
        val Mr: Double,          // kN.m - Mr = FL Sx, Eq 5.7 for a doubly symmetric I
        val Lp: Double,          // mm - Eq 5.4
        val Lr: Double,          // mm - Eq 5.7
        val lambdaFlange: Double,
        val lambdaPf: Double,
        val lambdaRf: Double,
        val lambdaWeb: Double,
        val lambdaPw: Double,
        val lambdaRw: Double,
        val mnFlange: Double,    // kN.m - Eq 5.16 read with the flange ratio
        val mnWeb: Double,       // kN.m - Eq 5.16 read with the web ratio
        val sx: Double,          // cm3 - Eq 5.12
        val af: Double,          // cm2 - compression flange area, Eq 5.7 and 5.12
        val rT: Double,          // cm - Eq 5.7
        val d: Double            // cm - Eq 5.7 and 5.12
    ) {
        /**
         * 5.1.3.2, last line: "Mn shall be computed for both limiting width-thickness
         * ratio for flange and for depth-thickness ratio for web whichever gives smaller value".
         */
        val local: Double get() = minOf(mnFlange, mnWeb)

        /** Which element gives the smaller value; "flange" when the two are equal. */
        val governing: String get() = if (mnWeb < mnFlange) "web" else "flange"
    }

    /**
     * The clause's own quantities for one section, computed once: Mp (5.3), Mr = FL Sx and Lr
     * (5.7, 5.8), Lp (5.4), the four printed limits of Tables 2.12a and 2.12c, and Eq 5.16 read
     * for the flange and for the web.
     */
    private fun ecpFlexure(section: SectionProperties, grade: SteelGrade): EcpFlexure {
        val fy = fyOf(section, grade)
        val tFy = tFyOf(section, grade)
        val limits = EcpSectionClassification.iSectionFlexure(
            EcpSectionClassification.Fabrication.ROLLED, tFy
        )
        // Eq 5.3: Mp = Fy Z <= 1.5 My, with My = Fy S. The cap is the print's; it does not bind on
        // a rolled I, where Z/S is about 1.1, but it is applied rather than assumed away.
        val Mp = minOf(fy * section.Zx, 1.5 * fy * section.Sx) / 1e6
        // Eq 5.7: Mr = FL Sx for a doubly symmetric I-shape about its major axis, with FL = 0.75 Fyf
        // for a rolled section. Mr = Fyf Sx is Eq 5.10 and belongs to solid
        // rectangular bars and box sections, not to this shape.
        val Mr = 0.75 * fy * section.Sx / 1e6
        val lambdaFlange = (section.b - section.tw) / (2.0 * section.tf)
        val lambdaWeb = (section.h - 2.0 * section.tf) / section.tw
        // Eq 5.4: Lp = 80 ry / sqrt(Fyf), with ry in cm and Fyf in t/cm2. ry in mm over the same
        // root is the same length in mm, the unit Lb is carried in.
        val Lp = 80.0 * section.ry / sqrt(tFy)
        // Eq 5.7 and 5.8, in cm and t/cm2 as printed.
        val d = section.h / 10.0
        val bCm = section.b / 10.0
        val tfCm = section.tf / 10.0
        val twCm = section.tw / 10.0
        val af = bCm * tfCm
        val webDepthCm = d - 2.0 * tfCm
        // rT: "radius of gyration about the minor axis of a section comprising the compression
        // flange plus one sixth of the web area".
        val webSixth = webDepthCm / 6.0
        val iT = tfCm * bCm.pow(3) / 12.0 + webSixth * twCm.pow(3) / 12.0
        val aT = af + webSixth * twCm
        val rT = sqrt(iT / aT.coerceAtLeast(1e-9))
        val fL = 0.75 * tFy
        val x = (0.104 * rT * d / af).pow(2)
        // Eq 5.7 prints the radical as sqrt( (1/2)(1 + sqrt(1 + (2 X FL)^2)) ). The halving is
        // inside the outer root: without it Lr reads about a third long and the 5.6 line does not
        // meet Mr at Lr. That the printed form with the halving gives Mcr(Lr) = Mr to the print's
        // rounding is the check that it belongs there.
        val Lr = 1380.0 * af / (d * fL) *
            sqrt(0.5 * (1.0 + sqrt(1.0 + (2.0 * x * fL).pow(2)))) * 10.0
        return EcpFlexure(
            Mp = Mp,
            Mr = Mr,
            Lp = Lp,
            Lr = Lr,
            lambdaFlange = lambdaFlange,
            lambdaPf = limits.flange.compact,
            lambdaRf = limits.flange.nonCompact,
            lambdaWeb = lambdaWeb,
            lambdaPw = limits.web.compact,
            lambdaRw = limits.web.nonCompact,
            mnFlange = ecpLocalReduction(lambdaFlange, limits.flange.compact, limits.flange.nonCompact, Mp, Mr),
            mnWeb = ecpLocalReduction(lambdaWeb, limits.web.compact, limits.web.nonCompact, Mp, Mr),
            sx = section.Sx / 1000.0,
            af = af,
            rT = rT,
            d = d
        )
    }

    /**
     * Eq 5.16 read with one element's ratio: Mp at or below the compact limit, the straight line
     * down to Mr at the noncompact limit, and nothing below it because a ratio past lambda_r is a
     * slender element, refused before this point.
     */
    private fun ecpLocalReduction(
        lambda: Double,
        lambdaP: Double,
        lambdaR: Double,
        Mp: Double,
        Mr: Double
    ): Double =
        if (lambda <= lambdaP) Mp
        else Mp - (Mp - Mr) * (lambda - lambdaP) / (lambdaR - lambdaP).coerceAtLeast(1e-9)

    /**
     * Nominal flexural strength of a rolled I bent about its major axis, ECP 205 5.1.3, over an
     * unbraced length [Lb]: the smaller of the section's local-buckling value (5.1.3.2, see
     * [localBucklingMn]) and the lateral-torsional value at [Lb]. The two meet where the print's
     * L'p puts them - below it the local value governs, above it Eq 5.6 does - and Eq 5.17 is that
     * crossing written out, so taking the smaller is the clause, not a shortcut around it.
     */
    fun flexuralMn(
        section: SectionProperties,
        grade: SteelGrade,
        Lb: Double = 0.0,
        Cb: Double = 1.0
    ): Double {
        require(slenderFlexureClause(section, grade) == null) { slenderRefusalEn(section, grade) }
        val f = ecpFlexure(section, grade)
        // Eq 5.17, written as a minimum. For a noncompact section the local value is below Mp, so the plateau ends
        // where the 5.6 line crosses it, not at Lp: that crossing is L'_p = Lp + (Lr - Lp)(Mp - Mn)/(Mp - Mr) with
        // Mn the local-buckling value, which is 5.17 solved for the length. For a compact section that value is Mp and
        // the crossing falls at Lp, which is what 5.17 gives when Mn = Mp. So the branch uses Lp in the lateral line
        // and L'_p in the answer, by construction rather than by a second formula.
        return minOf(f.local, ecpLateralTorsionalMn(f, Lb, Cb))
    }

    /**
     * The lateral-torsional line the clause shares between compact and noncompact sections:
     * Mp to Lp (Eq 5.3 and 5.15), Eq 5.6 down to Mr at Lr, Eq 5.11 beyond it, with Eq 5.12 giving
     * the elastic moment in the print's units.
     */
    private fun ecpLateralTorsionalMn(f: EcpFlexure, Lb: Double, Cb: Double): Double = when {
        Lb <= f.Lp -> f.Mp
        Lb <= f.Lr ->
            minOf(
                Cb * (f.Mp - (f.Mp - f.Mr) * (Lb - f.Lp) / (f.Lr - f.Lp).coerceAtLeast(1e-9)),
                f.Mp
            )
        else -> {
            val lbCm = Lb / 10.0
            // Eq 5.12: Mcr = Sx sqrt( (1380 Af/(d Lb))^2 + (20700/((Lb/rT)^2))^2 ) <= Mp.
            val mcr = f.sx * sqrt(
                (1380.0 * f.af / (f.d * lbCm.coerceAtLeast(1e-9))).pow(2) +
                    (20700.0 / (lbCm / f.rT.coerceAtLeast(1e-9)).pow(2)).pow(2)
            ) * TCM_TO_KNM
            minOf(Cb * mcr, f.Mp)
        }
    }

    /**
     * Bending strength reduction factor Rpg for slender webs (C-71).
     * AISC 360-16 F5-6 form. Nothing reads this value today: a rolled section with a slender web is
     * refused before any capacity is computed, and ECP 205 6.2 writes its own R_PG,
     * Eq 6.8, with Fcr in place of Fy. It is not a stand-in for Eq 6.8, and the plate-girder path
     * that would need it is not implemented.
     */
    fun webRpg(section: SectionProperties, grade: SteelGrade): Double {
        val hc = (section.h - 2.0 * section.tf).coerceAtLeast(0.001)
        val lambdaW = hc / section.tw
        val lambdaRw = 5.70 * sqrt(E_STEEL / fyOf(section, grade))
        if (lambdaW <= lambdaRw) return 1.0
        val aw = (hc * section.tw / (section.b * section.tf).coerceAtLeast(0.001)).coerceAtMost(10.0)
        return (1.0 - (aw / (1200.0 + 300.0 * aw)) * (lambdaW - lambdaRw)).coerceAtMost(1.0)
    }

    /**
     * The section's nominal flexural capacity with no unbraced length: ECP 205 5.1.3.2 Eq 5.16 read
     * for the flange and for the web, the smaller taken and capped at Mp. A compact section gives
     * Mp. This is the value [flexuralMn] caps its lateral-torsional line with.
     */
    fun localBucklingMn(section: SectionProperties, grade: SteelGrade): Double {
        // A slender section's capacity would come from 5.1.3.3 or 6.2, which this engine does not
        // implement, so it is refused rather than computed. Callers reachable from a form check
        // [slenderFlexureClause] first and return a refusal; this throw is the belt for a call that
        // reaches this function anyway.
        require(slenderFlexureClause(section, grade) == null) { slenderRefusalEn(section, grade) }
        return ecpFlexure(section, grade).local
    }

    /**
     * حساب إجهاد الانبعاج الحرج
     * AISC Table 4-14 / ECP 205
     */
    private fun calculateFcr(lambda: Double, fy: Double): Double {
        val Fe = PI * PI * E_STEEL / (lambda * lambda) // Euler buckling stress
        val Fy = fy

        return when {
            lambda <= 4.71 * sqrt(E_STEEL / Fy) -> {
                // Inelastic buckling
                0.658.pow(Fy / Fe) * Fy
            }
            else -> {
                // Elastic buckling
                0.877 * Fe
            }
        }
    }

    /**
     * فحص الانبعاج المحلي للقطاعات المدرفلة (تصنيف المقطع)
     * ECP 205 2.3.1, Classification of Steel Sections, through [EcpSectionClassification]: the
     * limits are the coefficients of Table 2.12a (stiffened web) and Table 2.12c (outstand flange)
     * over sqrt(Fy in t/cm2), for a rolled I section in major-axis flexure. The print's web cell is
     * the bending column at alpha 0.5 and psi -1; the flange cell is the compression and bending
     * column with the tip in compression, uniformly stressed.
     * The limits this replaces were AISC Table B4.1b case 10 and case 15 (0.38, 1.0, 3.76 and 5.70
     * over sqrt(E/Fy)); before those the web used 1.49 sqrt(E/Fy), the AISC compression limit, and
     * the noncompact limits were λp x 1.5 (flange) and 3.0 sqrt (web), both unsourced.
     */
    private fun checkLocalBuckling(section: SectionProperties, grade: SteelGrade): SteelCheckResult {
        val limits = EcpSectionClassification.iSectionFlexure(
            EcpSectionClassification.Fabrication.ROLLED, tFyOf(section, grade)
        )
        val lambdaFlange = (section.b - section.tw) / (2 * section.tf)
        val lambdaPf = limits.flange.compact
        val lambdaRf = limits.flange.nonCompact

        val lambdaWeb = (section.h - 2 * section.tf) / section.tw
        val lambdaPw = limits.web.compact
        val lambdaRw = limits.web.nonCompact

        val flangeClass = when {
            lambdaFlange <= lambdaPf -> 0
            lambdaFlange <= lambdaRf -> 1
            else -> 2
        }
        val webClass = when {
            lambdaWeb <= lambdaPw -> 0
            lambdaWeb <= lambdaRw -> 1
            else -> 2
        }
        val worst = max(flangeClass, webClass)
        val classification = when (worst) {
            0 -> "Compact (مدمج)"
            1 -> "Noncompact (غير مدمج)"
            else -> "Slender (نحيف)"
        }

        return SteelCheckResult(
            utilizationRatio = max(lambdaFlange / lambdaPf, lambdaWeb / lambdaPw),
            isSafe = true, // هذا فحص تصنيف وليس فحص أمان — القدرة تُخفَّض في localBucklingMn
            classification = classification,
            details = "Flange λf=${"%.1f".format(lambdaFlange)} (λp=${"%.1f".format(lambdaPf)}, λr=${"%.1f".format(lambdaRf)}), Web λw=${"%.1f".format(lambdaWeb)} (λp=${"%.1f".format(lambdaPw)}, λr=${"%.1f".format(lambdaRw)}) [ECP 205 Table 2.12a and Table 2.12c]"
        )
    }

    // حساب النحافة (طريقة قديمة للمتوافقية)
    fun calculateSlenderness(k: Double, L: Double, r: Double): Double {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("L", L)
        InputGuard.positive("r", r)
        return (k * L) / r
    }

    // فحص سريع (طريقة قديمة للمتوافقية)
    fun checkBeamCapacity(
        mu: Double,
        phi: Double = PHI_BENDING,
        fy: Double,
        zx: Double  // cm³
    ): SteelCheckResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.positive("fy", fy)
        InputGuard.positive("zx", zx)
        // تحويل Zx من cm³ إلى mm³
        val Zx_mm3 = zx * 1000.0
        val nominalCapacity = fy * Zx_mm3 / 1e6 // kN.m
        val designCapacity = phi * nominalCapacity
        val ratio = mu / designCapacity

        return SteelCheckResult(
            utilizationRatio = ratio,
            isSafe = ratio <= 1.0,
            classification = if (ratio <= 1.0) "Within limit" else "Exceeds limit",
            details = "φMn = ${"%.1f".format(designCapacity)} kN.m"
        )
    }
}