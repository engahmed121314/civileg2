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
        // معاملات المقاومة مقروءة من نص ECP 205 LRFD (الطبعة الأولى 2008، قرار 359/2007)، لا من مرجع ثانوي:
        //   انحناء 0.85 — §5.1.2، الصفحة المطبوعة 5-2 ("shall be taken for all limit states as phi_b = 0.85")
        //   ضغط 0.80  — §4.2.1، الصفحة المطبوعة 4-1 ("Where phi_c = 0.80")
        //   قص 0.85    — §5.2.2، الصفحة المطبوعة 5-7 ("phi_v = 0.85" للجذوع غير المقواة)
        //   شد 0.85 خضوع / 0.70 تمزق — §3.1.1، الصفحة المطبوعة 3-1
        private const val PHI_BENDING = 0.85      // معامل المقاومة للانحناء - ECP 205 §5.1.2، ص 5-2
        // معامل الضغط ومنحنى الانبعاج كلاهما من §4.2.1: المعامل 0.80، والمنحنى معادلتا 4.2 و4.3 — لا 0.658^λc² ولا 0.877Fe
        private const val PHI_COMPRESSION = 0.80  // معامل المقاومة للضغط - ECP 205 §4.2.1، ص 4-1
        private const val PHI_SHEAR = 0.85        // معامل المقاومة للقص - ECP 205 §5.2.2، ص 5-7
        /**
         * E and G as ECP 205 LRFD section 1.3.2 prints them: E = 2100 t/cm2 and G = 810 t/cm2, at 98.0665 MPa per t/cm2, which is
         * 205,939.65 and 79,433.87 MPa; taken as 205,939 and 79,434. This is the code's number. It is not 200000 or 77000, and nobody should
         * "correct" it back to the round figure: results here must match ECP 205, not the textbook value.
         */
        private const val E_STEEL = 205939.0
        // ECP 205 LRFD §2.2.1.2, Table 2.3 (printed 2-8): compression members 180,
        // bracing systems and secondary compression members 200, tension members 300.
        private const val LAMBDA_MAX_COMPRESSION = 180.0       // معامل مرونة الصلب MPa (ECP 205 LRFD 1.3.2: 2100 t/cm2)
        private const val G_STEEL = 79434.0        // معامل القص MPa (ECP 205 LRFD 1.3.2: 810 t/cm2)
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
        val Zx_mm3 = section.Zx // mm³
        // C-65: nominal capacity with local-buckling reduction (before C-65 it was always Fy·Zx
        // and the page flagged noncompact/slender sections as not assessed).
        val Mn = localBucklingMn(section, grade) // kN.m (القدرة الإسمية)

        // فحص الالتواء البعرضي (LTB)
        val Mn_design = if (Lb > 0) {
            calculateLtbCapacity(Mn, Lb, section, grade, Cb, webRpg(section, grade))
        } else {
            Mn // لا حاجة لفحص LTB إذا كان مدعوماً بالكامل
        }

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
     * Vn = 0.6 × Fy × Aw (Aw = d × tw) — ECP 205 §5.2.1 و §5.2.2، الصفحة المطبوعة 5-7
     */
    fun checkBeamShear(
        Vu: Double,           // kN - القوة القصية التصميمية
        section: SectionProperties,
        grade: SteelGrade = SteelGrade.ST37
    ): SteelCheckResult {
        // ── InputGuard (ADR-010) — ECP 205 ──
        InputGuard.notNull("section", section)
        InputGuard.notNull("grade", grade)
        // ECP 205 §5.2.1 (printed 5-7): "The web area Aw shall be taken as the overall depth d times the
        // web thickness tw". The clear depth between flanges is a different quantity, used for the web
        // slenderness h/tw that selects the Cv band, and it must not be used for the area.
        val hw = (section.h - 2 * section.tf).coerceAtLeast(0.001) // clear web depth, for h/tw only
        val Aw = section.h * section.tw // mm² - مساحة الجذع = العمق الكلي × سماكة الجذع (ECP 205 §5.2.1)
        // [FIX] Web shear-buckling reduction Cv (ECP 205 / AISC G2). Cv = 1 for stocky webs,
        // reduces Vn for slender unstiffened webs (h/tw above the inelastic-buckling limit).
        val hOverTw = hw / section.tw.coerceAtLeast(0.001)
        val kShear = 5.34 // kv unstiffened web (AISC 360-16 G2.1(b)(2)(i); adopted basis, ECP 205 text not available)
        val cvLimit1 = 1.10 * sqrt(kShear * E_STEEL / fyOf(section, grade))
        val cvLimit2 = 1.37 * sqrt(kShear * E_STEEL / fyOf(section, grade))
        val Cv = when {
            hOverTw <= cvLimit1 -> 1.0
            hOverTw <= cvLimit2 -> cvLimit1 / hOverTw
            else -> 1.51 * kShear * E_STEEL / (hOverTw * hOverTw * fyOf(section, grade))
        }
        val Vn = 0.6 * fyOf(section, grade) * Aw * Cv / 1000.0 // kN
        // ECP 205 §5.2.2 (printed 5-7): design shear strength of unstiffened webs is phi_v Vn, phi_v = 0.85.
        val phiVn = PHI_SHEAR * Vn
        val ratio = Vu / phiVn

        return SteelCheckResult(
            utilizationRatio = ratio,
            isSafe = ratio <= 1.0,
            classification = if (ratio <= 1.0) "Within limit" else "Exceeds limit",
            details = "φVn = ${"%.1f".format(phiVn)} kN, Aw = ${"%.0f".format(Aw)} mm², h/tw = ${"%.1f".format(hOverTw)}, Cv = ${"%.3f".format(Cv)}"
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

        val momentCheck = checkBeamMoment(Mu, section, grade, Lb)
        val shearCheck = checkBeamShear(Vu, section, grade)
        val deflectionCheck = checkBeamDeflection(w_LL, span, section)

        // فحص الالتواء البعرضي
        val ltbCheck = if (Lb > 0) {
            val ltbCapacity = calculateLtbCapacity(
                localBucklingMn(section, grade), Lb, section, grade, Cb = 1.0,
                rpg = webRpg(section, grade)
            )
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
        codeNotes.add("ECP 205 / AISC 360-22: LRFD Method")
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

        // C-65/C-71: flexural capacity carries the full local-buckling treatment:
        // F3 flange reduction (non-slender web) or F5 with Rpg (slender web).
        // Nothing in this path is left unassessed.
        val lambdaRw = 5.70 * sqrt(E_STEEL / fyOf(section, grade))
        val lambdaWeb = (section.h - 2 * section.tf) / section.tw
        if (lambdaWeb > lambdaRw) {
            codeNotes.add("Slender web: AISC 360-16 F5 adopted basis (ECP 205 text not available) — Mn = Rpg×Fcr×Sx, Rpg=${"%.3f".format(webRpg(section, grade))} (F5-6)")
        } else if (localBucklingCheck.classification.startsWith("Noncompact") || localBucklingCheck.classification.startsWith("Slender")) {
            codeNotes.add("Flexural capacity includes flange local-buckling reduction — AISC 360-16, adopted basis (ECP 205 text not available), F3-1/F3-2")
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
        // ECP 205 LRFD 4.1 and 4.2.1 (printed 4-1): the chapter sets no limit on KL/r. Its slenderness measure is the
        // parameter lambda_c = sqrt(Fy/Fe) of Eq. 4.4, and 1.1 is the boundary between Eqs. 4.2 and 4.3, not a limit
        // on KL/r. The old test compared KL/r against 100, a number the chapter does not print.
        val lambdaC = sqrt(fyOf(section, grade) / (PI * PI * E_STEEL / (lambda * lambda)))
        val isSlender = lambdaC > 1.1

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
        codeNotes.add(
            "λc = ${"%.3f".format(lambdaC)} = sqrt(Fy/Fe) (ECP 205 Eq. 4.4), compared against the boundary " +
                "λc = 1.1 of Eqs. 4.2 / 4.3"
        )
        // §4.1 sets no limit on KL/r, but §2.2.1.2 does: Table 2.3 caps the slenderness ratio of a
        // compression member at 180 (printed 2-8). The utilisation can pass while the member breaks
        // this rule, which is why it is printed and warned about separately.
        codeNotes.add("λmax = ${"%.0f".format(LAMBDA_MAX_COMPRESSION)} (ECP 205 §2.2.1.2, Table 2.3); λ = ${"%.1f".format(lambda)}")
        if (lambda > LAMBDA_MAX_COMPRESSION) warn(
            warn,
            "λ = ${"%.1f".format(lambda)} يتجاوز λmax = ${"%.0f".format(LAMBDA_MAX_COMPRESSION)} (ECP 205 §2.2.1.2، جدول 2.3)",
            "lambda = ${"%.1f".format(lambda)} exceeds lambda_max = ${"%.0f".format(LAMBDA_MAX_COMPRESSION)} (ECP 205 §2.2.1.2, Table 2.3)"
        )
        if (isSlender) warn(
            warn,
            "λ = ${"%.1f".format(lambda)}، λc = ${"%.2f".format(lambdaC)} > 1.1: الانبعاج المرن حسب ECP 205 معادلات 4.2 و4.3 — §4.1 لا يضع حداً لـ KL/r",
            "lambda = ${"%.1f".format(lambda)}, lambda_c = ${"%.2f".format(lambdaC)} > 1.1: elastic buckling per ECP 205 Eqs. 4.2 and 4.3"
        )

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
     */
    fun checkColumnCombined(
        Pu: Double,           // kN
        Mux: Double,          // kN.m
        Muy: Double,          // kN.m
        section: SectionProperties,
        grade: SteelGrade = SteelGrade.ST37,
        K: Double = 1.0,
        L: Double = 3000.0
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
        val MnxFull = fyOf(section, grade) * section.Zx / 1e6
        val MnyFull = fyOf(section, grade) * section.Zy / 1e6
        // للتبسيط: إذا كان العمود طويل غير مدعوم جانبياً، خفّض Mnx بـ LTB
        val MnxLTB = if (L > 0) calculateLtbCapacity(MnxFull, L, section, grade) else MnxFull
        val Mnx = PHI_BENDING * min(MnxFull, MnxLTB)  // kN.m
        val Mny = PHI_BENDING * MnyFull  // kN.m

        // 3. معادلة التفاعل (AISC H1-1a) عندما Pu/φPn ≥ 0.2:
        // Pu/(φPn) + 8/9 × (Mux/φMnx + Muy/φMny) ≤ 1.0
        val pr = Pu / phiPn
        val interaction = if (pr >= 0.2) {
            // AISC H1-1a
            pr + (8.0 / 9.0) * (Mux / Mnx + Muy / Mny)
        } else {
            // AISC H1-1b: Pu/(2φPn) + (Mux/φMnx + Muy/φMny) ≤ 1.0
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
        codeNotes.add("Eq: %s (Pu/φPn=%.2f)".format(if (pr >= 0.2) "H1-1a" else "H1-1b", pr))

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
     * حساب قدرة الالتواء البعرضي (Lateral-Torsional Buckling)
     * ECP 205 / AISC Chapter F2
     */
    private fun calculateLtbCapacity(
        Mn_full: Double,      // kN.m - قدرة الانحناء الكاملة
        Lb: Double,           // mm - طول الدعم البعرضي
        section: SectionProperties,
        grade: SteelGrade,
        Cb: Double = 1.0,
        rpg: Double = 1.0     // C-71: F5 bending reduction for slender webs (F5-2/F5-3)
    ): Double {
        val ry = section.ry
        // Lp = 1.76 × ry × √(E/Fy) (AISC 360-16 F2-5)
        val Lp = 1.76 * ry * sqrt(E_STEEL / fyOf(section, grade)) // mm

        // C-66: full Lr per AISC 360-16 F2-6:
        // Lr = 1.95·rts·(E/0.7Fy)·√( Jc/(Sx·h0) + √( (Jc/(Sx·h0))² + 6.76·(0.7Fy/E)² ) )
        // with rts² = √(Iy·Cw)/Sx (F2-7), c = 1 (F2-8a, doubly symmetric I),
        // Cw = Iy·h0²/4. Previously the radical was dropped (Lr = 1.95·rt·√(E/0.7Fy)).
        val h0 = (section.h - section.tf).coerceAtLeast(1.0)
        val Cw = if (section.tw > 0 && section.tf > 0) {
            section.Iy * h0 * h0 / 4.0
        } else {
            section.Iy * 1000.0
        }
        // F2-7: rts² = √(Iy×Cw)/Sx — one square root on (Iy×Cw), then rts = √(rts²).
        // CI fix: the previous line had a DOUBLE square root (rts came out 6.3 mm
        // instead of 39.6 mm for IPE300 → Lr collapsed → spurious elastic LTB).
        val rts2 = sqrt(section.Iy * Cw) / section.Sx.coerceAtLeast(1.0)
        val rts = sqrt(rts2)
        val jOverSxh0 = (section.J * 1.0) / (section.Sx * h0).coerceAtLeast(1.0)
        val fOverE = 0.7 * fyOf(section, grade) / E_STEEL
        val Lr = 1.95 * rts * (E_STEEL / (0.7 * fyOf(section, grade))) *
            sqrt(jOverSxh0 + sqrt(jOverSxh0 * jOverSxh0 + 6.76 * fOverE * fOverE))

        return when {
            Lb <= Lp -> Mn_full // المنطقة البلاستيكية - قدرة كاملة
            Lb <= Lr -> {
                // المنطقة اللدنة (Inelastic LTB) - AISC 360-16 F2-2:
                // Mn = Cb·[Mp − (Mp − 0.7Fy·Sx)·(Lb−Lp)/(Lr−Lp)] ≤ Mp
                // With rpg < 1 (slender web, F5) this equals F5-3 exactly when
                // Mn_full = Rpg·Fy·Sx.
                val Mn_Lr = rpg * 0.7 * fyOf(section, grade) * section.Sx / 1e6
                val t = ((Lb - Lp) / (Lr - Lp).coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
                (Cb * (Mn_full - (Mn_full - Mn_Lr) * t)).coerceAtMost(Mn_full)
            }
            else -> {
                // المنطقة المرنة (Elastic LTB) - AISC F2-3/F2-4 with rts
                // (F5-4 is the simplified conservative form; the F2 form is exact for
                // doubly symmetric I-shapes — scaled by rpg per F5-2.)
                val Jc = section.J * 1.0  // c=1.0 for doubly-symmetric I-shape
                val Sxh0 = (section.Sx * h0).coerceAtLeast(1.0)
                val LbOverRts = Lb / rts.coerceAtLeast(1.0)
                val Fcr_ltb = Cb * PI * PI * E_STEEL / LbOverRts.pow(2) *
                    sqrt(1.0 + 0.078 * Jc / Sxh0 * LbOverRts.pow(2))
                rpg * Fcr_ltb * section.Sx / 1e6
            }
        }
    }

    /**
     * Bending strength reduction factor Rpg for slender webs (C-71).
     * AISC 360-16 F5-6, adopted basis (ECP 205 text not available):
     * Rpg = 1 − (aw/(1200 + 300·aw))×(hc/tw − 5.7√(E/Fy)) ≤ 1.0,
     * aw = hc·tw/(bf·tf) ≤ 10 (F4-12). Returns 1.0 when the web is not slender.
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
     * Nominal flexural capacity with local buckling (C-65) and slender-web F5 (C-71).
     * AISC 360-16, adopted basis (ECP 205 text not available; ECP 205 is AISC-based):
     *  Web not slender (λw ≤ 5.70√(E/Fy)):
     *   compact (Table B4.1b, flange case 10 λp = 0.38√(E/Fy), web case 15
     *    λp = 3.76√(E/Fy)): Mn = Mp = Fy·Zx (F2-1).
     *   noncompact flange (λp < λf ≤ λr = 1.0√(E/Fy)): Mn = Mp − (Mp − 0.7Fy·Sx)·
     *    (λf − λpf)/(λrf − λpf) — F3-1
     *   slender flange: Mn = 0.9·E·kc·Sx/λf², kc = 4/sqrt(h/tw) limited 0.35..0.76 —
     *    F3-2.
     *  Slender web (λw > 5.70√(E/Fy)): Chapter F5 with Rpg (F5-6):
     *   compact flange: Mn = Rpg·Fy·Sx (F5-1);
     *   noncompact flange: Mn = Rpg·[Fy − 0.3Fy·(λf−λpf)/(λrf−λpf)]·Sx (F5-7/F5-8);
     *   slender flange: Mn = Rpg·[0.9·E·kc/λf²]·Sx (F5-7/F5-9).
     */
    fun localBucklingMn(section: SectionProperties, grade: SteelGrade): Double {
        val E = E_STEEL
        val fy = fyOf(section, grade)
        val Mp = fy * section.Zx / 1e6            // kN.m
        val Sx = section.Sx
        val lambdaF = (section.b - section.tw) / (2.0 * section.tf)
        val lambdaPf = 0.38 * sqrt(E / fy)
        val lambdaRf = 1.0 * sqrt(E / fy)
        val lambdaW = (section.h - 2.0 * section.tf) / section.tw
        val lambdaRw = 5.70 * sqrt(E / fy)
        val hOverTw = (section.h - 2.0 * section.tf) / section.tw
        val kc = (4.0 / sqrt(hOverTw)).coerceIn(0.35, 0.76)
        if (lambdaW > lambdaRw) {
            val rpg = webRpg(section, grade)
            val fcr = when {
                lambdaF <= lambdaPf -> fy
                lambdaF <= lambdaRf -> fy - 0.3 * fy * (lambdaF - lambdaPf) / (lambdaRf - lambdaPf)
                else -> 0.9 * E * kc / (lambdaF * lambdaF)
            }
            return rpg * fcr * Sx / 1e6
        }
        return when {
            lambdaF <= lambdaPf -> Mp
            lambdaF <= lambdaRf -> {
                val m07 = 0.7 * fy * Sx / 1e6
                Mp - (Mp - m07) * (lambdaF - lambdaPf) / (lambdaRf - lambdaPf)
            }
            else -> 0.9 * E * kc * Sx / (lambdaF * lambdaF) / 1e6
        }
    }

    /**
     * حساب إجهاد الانبعاج الحرج — ECP 205 LRFD §4.2.1، الصفحة المطبوعة 4-1
     *
     * Eqs. 4.2 and 4.3 as printed:
     *   lambda_c <= 1.1  ->  Fcr = Fy (1 - 0.384 lambda_c^2)      (4.2)
     *   lambda_c >  1.1  ->  Fcr = 0.648 Fy / lambda_c^2          (4.3)
     * with lambda_c = sqrt(Fy / Fe) (Eq. 4.4) and Fe = pi^2 E / (KL/r)^2 (Eq. 4.5).
     *
     * These are the code's own forms. This function used AISC's 0.658^(Fy/Fe) and 0.877 Fe
     * until now, and the elastic branch of AISC sits far above ECP's 0.648/lambda_c^2, so the
     * substitution overstated every ECP column: about 5 per cent at lambda_c = 0.96 and about
     * 26 per cent at lambda_c = 1.5 before the resistance factor is applied.
     */
    private fun calculateFcr(lambda: Double, fy: Double): Double {
        val Fe = PI * PI * E_STEEL / (lambda * lambda) // إجهاد أويلر — معادلة 4.5
        val lambdaC = sqrt(fy / Fe)                    // معامل النحافة — معادلة 4.4
        return if (lambdaC <= 1.1) {
            fy * (1.0 - 0.384 * lambdaC * lambdaC)     // معادلة 4.2
        } else {
            0.648 * fy / (lambdaC * lambdaC)           // معادلة 4.3
        }
    }

    /**
     * فحص الانبعاج المحلي للقطاعات المدرفلة (تصنيف المقطع)
     * AISC 360-16 Table B4.1b (members in flexure), adopted basis (ECP 205 text not
     * available): flange case 10 λp = 0.38√(E/Fy), λr = 1.0√(E/Fy);
     * web case 15 λp = 3.76√(E/Fy), λr = 5.70√(E/Fy).
     * Previously the web used 1.49√(E/Fy) — the COMPRESSION limit of Table B4.1a —
     * and the noncompact limits were λp×1.5 (flange) / 3.0√ (web), both unsourced.
     */
    private fun checkLocalBuckling(section: SectionProperties, grade: SteelGrade): SteelCheckResult {
        val lambdaFlange = (section.b - section.tw) / (2 * section.tf)
        val lambdaPf = 0.38 * sqrt(E_STEEL / fyOf(section, grade))
        val lambdaRf = 1.0 * sqrt(E_STEEL / fyOf(section, grade))

        val lambdaWeb = (section.h - 2 * section.tf) / section.tw
        val lambdaPw = 3.76 * sqrt(E_STEEL / fyOf(section, grade))
        val lambdaRw = 5.70 * sqrt(E_STEEL / fyOf(section, grade))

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
            details = "Flange λf=${"%.1f".format(lambdaFlange)} (λp=${"%.1f".format(lambdaPf)}, λr=${"%.1f".format(lambdaRf)}), Web λw=${"%.1f".format(lambdaWeb)} (λp=${"%.1f".format(lambdaPw)}, λr=${"%.1f".format(lambdaRw)}) [AISC 360-16 Table B4.1b, adopted basis]"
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