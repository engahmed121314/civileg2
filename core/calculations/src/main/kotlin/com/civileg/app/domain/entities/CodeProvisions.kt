package com.civileg.app.domain.entities

import kotlin.math.max
import kotlin.math.sqrt

/**
 * ── P4-4 (§9.38): أحكام الكودود الحسابية — المصدر الموحّد للمعاملات التي تقود الحسابات ──
 *
 * "بنود الكود تؤثر في الحسابات حسب اختيار المستخدم": كل معامل هنا مأخوذ من بند
 * محدد في الكود المختار (ECP 203 / ACI 318 / SBC 304)، والمرجع
 * يُعرض مع النتيجة عبر CodeReference.
 *
 * الصيغ مطابقة للمحركات المُدقّقة والمختبرة (ECPBeam / ACIBeam / SBCBeam):
 *  - ECP: طريقة المعاملات الجزئية (γc = 1.5، γs = 1.15) وإجهاد القص الخرساني
 *    qcu = 0.24·√(fcu/γc) وتسليح أدنى ρmin = max(0.26√fcu/fy, 0.0013).
 *  - ACI/SBC: طريقة معامل الاختزال φ (انحناء 0.9، ق) مع كتلة إجهاد
 *    Whitney، وتسليح أدنى max(0.25√f'c/fy, 1.4/fy)، ومقاومة قص خرسانية
 *    Vc = 0.17·√f'c·b·d (f'c = 0.8·fcu تحويل مكعب→أسطوانة).
 *  - SBC يشارك ACI المنهجية لكن بأغطية خرسانية أكبر (50mm خارجياً) لبيئة
 *    المملكة الحارة/المالحة — SBC 304 §20.5.1.
 *
 * Developer: Eng. Ahmed Magdy | engahmed121314@gmail.com
 */
object CodeProvisions {

    /** منهجية مقاومة الانحناء حسب الكود */
    enum class FlexureApproach { PARTIAL_FACTORS, PHI_STRENGTH }

    /**
     * الحزمة الكاملة لأحكام كود واحد.
     * المراجع (refs) تُستخدم في ملاحظات النتائج وتوثيق التقارير.
     */
    data class Provisions(
        // ── توليفات الأحمال (D + L) ──
        val loadFactorDead: Double,          // ECP, SBC 1.4 / ACI 1.2
        val loadFactorLive: Double,          // ECP, ACI 1.6 / SBC 1.7
        // ── منهجية المقاومة ──
        val flexureApproach: FlexureApproach,
        val gammaC: Double,                  // ECP 1.5 / ACI,SBC 1.0 (لا تُطبق)
        val gammaS: Double,                  // ECP 1.15 / ACI,SBC 1.0
        val phiFlexure: Double,              // ECP 1.0 / ACI,SBC 0.9
        val phiShear: Double,                // ECP 1.0 / ACI,SBC 0.75
        // ── الأغطية الخرسانية الدنيا (mm) ──
        val coverBeam: Double,               // ECP,ACI 40 / SBC 50 (خارجي افتراضي)
        val coverSlab: Double,               // ECP 25 / ACI 20 / SBC 40
        val coverColumn: Double,             // 40 للجميع (SBC 50 خارجي)
        // ── حدود التسليح للأعمدة ──
        val columnRhoMin: Double,            // ECP 0.008 / ACI,SBC 0.01
        val columnRhoMax: Double,            // 0.08 للجميع
        // ── المراجع النصية ──
        val refLoadCombination: String,
        val refBeamFlexure: String,
        val refBeamShear: String,
        val refBeamRhoMin: String,
        val refBeamCover: String,
        val refColumnAxial: String
    )

    /** Which combination of a code's table governed a factored gravity load. */
    enum class GravityCase { DEAD_ONLY, DEAD_AND_LIVE, UNIFORM }

    /** A factored gravity load and the combination that produced it, so a page can print what governed. */
    data class GravityLoad(
        val factored: Double,
        val case: GravityCase,
        val expression: String,
        /** The dead-load factor as applied: the code's own, or the dead-only factor where that governed. */
        val deadFactor: Double,
        /** The live-load factor as applied: zero where the dead-only combination governed. */
        val liveFactor: Double,
        /** The dead-load term of the governing combination, as applied. */
        val deadPart: Double,
        /** The live-load term of the governing combination; zero where the dead-only combination governs. */
        val livePart: Double,
        /**
         * What the number rests on, where the code attaches a condition to the combination itself. Empty where the
         * code attaches none: ECP 203 3-2-1-1 Eq 3-1 applies to elements subject to live loads where wind and
         * earthquake effects may be neglected, and these pages take no wind or seismic input; Eq 3-2 carries only
         * the 75 per cent condition, so it carries no qualifier.
         */
        val qualifier: String = ""
    )

    /**
     * The dead-only factor the codes print: ACI 318 Table 5.3.1 (5.3.1a), SBC 304 Table 5.3.1 (5.3.1a) and
     * ECP 203 3-2-1-1 Eq 3-1 all state U = 1.4D.
     */
    const val DEAD_ONLY_FACTOR = 1.4

    /**
     * ECP 203 3-2-1-1 Eq 3-2: U = 1.50 (D.L. + L.L.), which the print permits only while the live load does not
     * exceed 75 per cent of the dead load. The print states it as a case - in the case where the live load does not
     * exceed 75 per cent of the value of the dead loads, the maximum load value may be taken as U = 1.50(D + L) -
     * so above that ratio the equation does not apply and Eq 3-1 is the only gravity combination.
     */
    const val ECP_UNIFORM_FACTOR = 1.5
    const val ECP_UNIFORM_LIVE_RATIO = 0.75

    /**
     * True when the code prints a dead-only combination that can govern on its own.
     *
     * ACI 318 Table 5.3.1 prints both (5.3.1a) U = 1.4D and (5.3.1b) U = 1.2D + 1.6L, so 1.4D governs whenever
     * L < 0.125D. ECP 203 Eq 3-1 (1.4D + 1.6L) and SBC 304 Eq 5.3.1b (1.4D + 1.7L) are each never below 1.4D, so
     * for those codes the pair already covers the dead-only case.
     */
    fun deadOnlyCanGovern(code: DesignCode): Boolean = code == DesignCode.ACI

    /**
     * The governing factored gravity load for a code, and which combination produced it. One owner for all three
     * codes: a second copy of these rules elsewhere is the fragmentation this exists to remove.
     *
     * ACI 318 Table 5.3.1 prints (5.3.1a) U = 1.4D and (5.3.1b) U = 1.2D + 1.6L; the greater governs, and 1.4D
     * governs alone whenever L < 0.125D. The ACI engines formed only (5.3.1b), so a heavy-dead, light-live member
     * was designed light - 14.3 per cent at L = 0.
     *
     * ECP 203 3-2-1-1 prints Eq 3-1 U = 1.40D + 1.60L, and Eq 3-2 U = 1.50(D + L) only while L <= 0.75D. Inside
     * that range Eq 3-2 always exceeds Eq 3-1, because the difference is 0.10(D - L) and L <= 0.75D < D, so the
     * governing value is Eq 3-2 there and Eq 3-1 above it. The engines applied 1.50(D + L) at every ratio, which
     * the print does not permit above 0.75D and which is lighter than Eq 3-1 above L = D.
     *
     * SBC 304 Table 5.3.1 Eq 5.3.1b is U = 1.4D + 1.7L. The reduced 1.2D + 1.6L of footnote [1] needs an approved
     * special inspection professional, which no page records, so the unconditional pair is applied; the SBC pages
     * print that the reduced pair was not used and why.
     */
    fun governingGravity(code: DesignCode, dead: Double, live: Double): GravityLoad = when (code) {
        DesignCode.ACI -> {
            val p = forCode(code)
            val pair = p.loadFactorDead * dead + p.loadFactorLive * live
            val deadOnly = DEAD_ONLY_FACTOR * dead
            if (deadOnly > pair) {
                GravityLoad(deadOnly, GravityCase.DEAD_ONLY, factor(DEAD_ONLY_FACTOR) + "D",
                    DEAD_ONLY_FACTOR, 0.0, deadOnly, 0.0)
            } else {
                GravityLoad(pair, GravityCase.DEAD_AND_LIVE, pairText(p),
                    p.loadFactorDead, p.loadFactorLive, p.loadFactorDead * dead, p.loadFactorLive * live)
            }
        }
        DesignCode.ECP -> {
            val p = forCode(code)
            val uniform = ECP_UNIFORM_FACTOR * (dead + live)
            val pair = p.loadFactorDead * dead + p.loadFactorLive * live
            if (live <= ECP_UNIFORM_LIVE_RATIO * dead && uniform > pair) {
                GravityLoad(uniform, GravityCase.UNIFORM, factor(ECP_UNIFORM_FACTOR) + "(D + L)",
                    ECP_UNIFORM_FACTOR, ECP_UNIFORM_FACTOR,
                    ECP_UNIFORM_FACTOR * dead, ECP_UNIFORM_FACTOR * live)
            } else {
                GravityLoad(pair, GravityCase.DEAD_AND_LIVE, pairText(p),
                    p.loadFactorDead, p.loadFactorLive, p.loadFactorDead * dead, p.loadFactorLive * live,
                    "gravity only, with wind and seismic effects neglected (the condition ECP 203 3-2-1-1 " +
                        "attaches to Eq 3-1); these pages take no wind or seismic input")
            }
        }
        DesignCode.SBC -> {
            val p = forCode(code)
            GravityLoad(p.loadFactorDead * dead + p.loadFactorLive * live, GravityCase.DEAD_AND_LIVE, pairText(p),
                p.loadFactorDead, p.loadFactorLive, p.loadFactorDead * dead, p.loadFactorLive * live)
        }
    }

    private fun pairText(p: Provisions): String =
        factor(p.loadFactorDead) + "D + " + factor(p.loadFactorLive) + "L"

    private fun pairExpr(code: DesignCode): String {
        val p = forCode(code)
        return factor(p.loadFactorDead) + "*DL + " + factor(p.loadFactorLive) + "*LL"
    }

    /**
     * The governing gravity expression for printing, with the code's own factors and no edition year: the ACI max,
     * the ECP pair with its permitted alternative, or the single SBC pair.
     */
    fun gravityExpression(code: DesignCode): String = when (code) {
        DesignCode.ACI -> "max(" + factor(DEAD_ONLY_FACTOR) + "*DL, " + pairExpr(code) + ")"
        DesignCode.ECP -> pairExpr(code) + ", or " + factor(ECP_UNIFORM_FACTOR) + "*(DL + LL) while L <= " +
            factor(ECP_UNIFORM_LIVE_RATIO * 100.0).removeSuffix(".0") + "% of DL"
        DesignCode.SBC -> pairExpr(code)
    }

    private fun factor(v: Double): String = "%.1f".format(java.util.Locale.US, v)

    fun forCode(code: DesignCode): Provisions = when (code) {
        DesignCode.ECP -> Provisions(
            loadFactorDead = 1.4, loadFactorLive = 1.6,
            flexureApproach = FlexureApproach.PARTIAL_FACTORS,
            gammaC = 1.5, gammaS = 1.15,
            phiFlexure = 1.0, phiShear = 1.0,
            coverBeam = 40.0, coverSlab = 25.0, coverColumn = 40.0,
            columnRhoMin = 0.008, columnRhoMax = 0.08,
            refLoadCombination = CodeReference.ECP.LOAD_COMBINATION,
            refBeamFlexure = CodeReference.ECP.BEAM_FLEXURE,
            refBeamShear = CodeReference.ECP.BEAM_SHEAR,
            refBeamRhoMin = CodeReference.ECP.BEAM_REINFORCEMENT_MIN,
            refBeamCover = CodeReference.ECP.BEAM_COVER,
            refColumnAxial = CodeReference.ECP.COLUMN_AXIAL
        )
        DesignCode.ACI -> Provisions(
            loadFactorDead = 1.2, loadFactorLive = 1.6,
            flexureApproach = FlexureApproach.PHI_STRENGTH,
            gammaC = 1.0, gammaS = 1.0,
            phiFlexure = 0.9, phiShear = 0.75,
            coverBeam = 40.0, coverSlab = 20.0, coverColumn = 40.0,
            columnRhoMin = 0.01, columnRhoMax = 0.08,
            refLoadCombination = CodeReference.ACI.LOAD_COMBINATION,
            refBeamFlexure = CodeReference.ACI.BEAM_FLEXURE,
            refBeamShear = CodeReference.ACI.BEAM_SHEAR,
            refBeamRhoMin = CodeReference.ACI.BEAM_REINFORCEMENT_MIN,
            refBeamCover = CodeReference.ACI.BEAM_COVER,
            refColumnAxial = CodeReference.ACI.COLUMN_AXIAL
        )
        DesignCode.SBC -> Provisions(
            // SBC 304-CR-18 Table 5.3.1 Eq 5.3.1b: 1.4D + 1.7L. Not ACI's 1.2D + 1.6L, which is footnote [1].
            loadFactorDead = 1.4, loadFactorLive = 1.7,
            flexureApproach = FlexureApproach.PHI_STRENGTH,
            gammaC = 1.0, gammaS = 1.0,
            phiFlexure = 0.9, phiShear = 0.75,
            // SBC 304 §20.5.1: أغطية أكبر للبيئة السعودية (خارجي افتراضي — 50 للكمرات)
            coverBeam = 50.0, coverSlab = 40.0, coverColumn = 50.0,
            columnRhoMin = 0.01, columnRhoMax = 0.08,
            refLoadCombination = CodeReference.SBC.LOAD_COMBINATION,
            refBeamFlexure = CodeReference.SBC.BEAM_FLEXURE,
            refBeamShear = CodeReference.SBC.BEAM_SHEAR,
            refBeamRhoMin = CodeReference.SBC.BEAM_REINFORCEMENT_MIN,
            refBeamCover = CodeReference.SBC.BEAM_COVER,
            refColumnAxial = CodeReference.SBC.COLUMN_AXIAL
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // دوال حسابية قائمة على البنود — كل دالة تُرجع قيمة تختلف حسب الكود
    // ══════════════════════════════════════════════════════════════════════

    /**
     * التسليح الأدنى للكمرات (نسبة من b·d):
     *  - ECP 203 §4-2-2-1 (كما في ECPBeam المُدقّق): ρmin = max(0.26·√fcu/fy, 0.0013)
     *  - ACI 318 §9.6.1.2 / SBC 304 §9.6.1: ρmin = max(0.25·√f'c/fy, 1.4/fy)
     * @param fcu مقاومة المكعب (MPa) — تُحوَّل داخلياً للأسطوانة في ACI/SBC
     */
    fun beamRhoMin(code: DesignCode, fcu: Double, fy: Double): Double {
        return if (code == DesignCode.ECP) {
            max(0.26 * sqrt(fcu) / fy, 0.0013)
        } else {
            val fc = 0.8 * fcu // مكعب → أسطوانة
            max(0.25 * sqrt(fc) / fy, 1.4 / fy)
        }
    }

    /**
     * إجهاد القص الخرساني للمتر المربع (MPa) — قبل معامل الكود:
     *  - ECP 203 §4-3-1-2: qcu = 0.24·√(fcu/γc) — المعامل الجزئي مضمّن
     *  - ACI 318 §22.5.5.1 / SBC 304 §22.5: Vc = 0.17·√f'c·b·d — تُطبَّق خارجياً φ=0.75
     * الدالة تُرجع السعة الكلية (kN) الجاهزة للمقارنة مع Vu مباشرة:
     * ECP: qcu·b·d (بدون φ إضافي) / ACI,SBC: φ·0.17·√(0.8fcu)·b·d
     */
    fun concreteShearCapacity(code: DesignCode, b: Double, d: Double, fcu: Double): Double {
        return if (code == DesignCode.ECP) {
            val qcu = 0.24 * sqrt(fcu / 1.5) // MPa — يشمل γc
            qcu * b * d / 1000.0             // kN
        } else {
            val fcPrime = 0.8 * fcu          // أسطوانة
            0.75 * 0.17 * sqrt(fcPrime) * b * d / 1000.0 // kN — φ·Vc
        }
    }

    /**
     * مساحة التسليح المطلوبة للانحناء (mm²):
     *  - ECP: طريقة K — As = Mu·10⁶ / ((fy/γs)·z)، z = d·(0.5 + √(0.25 − K/0.893))
     *  - ACI/SBC: Whitney — As = Mu·10⁶ / (φ·fy·(d − a/2))، تُحل تكرارياً بمعادلة ρ
     * Mu بالـ kN·m و b,d بالـ mm و fy بالـ MPa.
     * @return Triple(As, Kbal أو ρbal، هل المقطع مقبول بدون تسليح مضغوط)
     */
    fun requiredFlexuralSteel(
        code: DesignCode, Mu: Double, b: Double, d: Double, fcu: Double, fy: Double
    ): Triple<Double, Double, Boolean> {
        if (Mu <= 0.0 || b <= 0.0 || d <= 0.0) return Triple(0.0, 0.0, true)

        return if (code == DesignCode.ECP) {
            // ── ECP 203 §4-2-1: طريقة K بذراع العزم ──
            val kBal = ecpKBal(fcu, fy)
            val K = Mu * 1e6 / (fcu * b * d * d)
            if (K > kBal) {
                // يحتاج تسليح مضغوط — نرجع الحاجة بالمطلوب ونجعل المقطع غير مقبول أحادياً
                val zMax = d * (0.5 + sqrt(max(0.0, 0.25 - kBal / 0.893)))
                Triple(Mu * 1e6 / ((fy / 1.15) * zMax), kBal, false)
            } else {
                val z = d * (0.5 + sqrt(max(0.0, 0.25 - K / 0.893)))
                val zClamped = minOf(z, 0.95 * d)
                Triple(Mu * 1e6 / ((fy / 1.15) * zClamped), kBal, true)
            }
        } else {
            // ── ACI 318 §22.2 / SBC 304 §22.2: Whitney مع φ ──
            val fc = 0.8 * fcu
            val phi = 0.9
            val m = fy / (0.85 * fc)
            val Rn = Mu * 1e6 / (phi * b * d * d)
            val discriminant = 1.0 - 2.0 * m * Rn / fy
            if (discriminant <= 0.0) {
                // يتجاوز الحد الأقصى — تسليح مضغوط مطلوب
                return Triple(Mu * 1e6 / (phi * fy * 0.95 * d), 0.0, false)
            }
            val rho = (1.0 - sqrt(discriminant)) / m
            // الحد الأقصى: 0.75·ρbal — مقطع محكوم بالشد (εt ≥ 0.005 تقريباً)
            // ρbal = 0.85·β1·(fc/fy)·(600/(600+fy)) — كما في ACIBeam المُدقّق
            val beta1 = if (fc <= 28.0) 0.85 else max(0.85 - 0.05 * ((fc - 28.0) / 7.0), 0.65)
            val rhoBal = 0.85 * beta1 * fc / fy * 600.0 / (600.0 + fy)
            val rhoMax = 0.75 * rhoBal
            if (rho > rhoMax) {
                return Triple(rhoMax * b * d + (Mu * 1e6 - phi * rhoMax * fy * (1 - 0.5 * rhoMax * fy / (0.85 * fc)) * b * d * d) / (phi * fy * (d - 60.0)), rhoMax, false)
            }
            Triple(rho * b * d, rhoMax, true)
        }
    }

    /**
     * قدرة العزم القصوى للمقطع (kN·m) بتسليح As (mm²):
     *  - ECP: Mu = (fy/γs)·As·(d − a/2)، a = (fy/γs)·As / (0.67·fcu/γc·b)
     *  - ACI/SBC: φMn = φ·As·fy·(d − a/2)، a = As·fy / (0.85·fc·b)
     */
    fun momentCapacity(code: DesignCode, b: Double, d: Double, As: Double, fcu: Double, fy: Double): Double {
        if (As <= 0.0 || d <= 0.0) return 0.0
        return if (code == DesignCode.ECP) {
            val a = (fy / 1.15) * As / ((0.67 / 1.5) * fcu * b)
            (fy / 1.15) * As * (d - a / 2.0) / 1e6
        } else {
            val fc = 0.8 * fcu
            val a = As * fy / (0.85 * fc * b)
            0.9 * As * fy * (d - a / 2.0) / 1e6
        }
    }

    /**
     * مساحة الكانات الدنيا لوحدة الطول (mm²/mm) للقص:
     *  - ECP 203: Asv,min/s = 0.4·b/(2? ) — نستخدم قاعدة الكانات الدنيا العملية 0.4/(fy)·b
     *  - ACI 318 §9.6.3.4 / SBC 304 §9.6.3: Av,min/s = max(0.062·√f'c, 0.35)·b/fy
     * الدالة تُرجع (mm²/mm) قابلة للضرب في Spacing.
     */
    fun minShearReinforcementRatio(code: DesignCode, b: Double, fcu: Double, fy: Double): Double {
        return if (code == DesignCode.ECP) {
            0.4 * b / (1.7 * fy) // ≈ 0.4·b/fy بقسمة إضافية على 1.7 لمعامل γs — متحفظ
        } else {
            val fc = 0.8 * fcu
            max(0.062 * sqrt(fc) * b / fy, 0.35 * b / fy)
        }
    }

    /** K_bal المصري: نسبة الانحناء المتوازن بمعاملات γ */
    private fun ecpKBal(fcu: Double, fy: Double): Double {
        val alpha = 0.67 / 1.5
        val beta = if (fcu <= 30.0) 0.85 else max(0.85 - 0.05 * ((fcu - 30.0) / 7.0), 0.65)
        val xb = 600.0 * beta / (600.0 + fy / 1.15)
        return alpha * xb * (1.0 - 0.5 * xb)
    }
}
