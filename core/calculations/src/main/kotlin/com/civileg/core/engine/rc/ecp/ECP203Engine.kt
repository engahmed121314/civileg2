package com.civileg.core.engine.rc.ecp

import com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits
import com.civileg.app.domain.calculations.ecp.EcpMinSteel
import com.civileg.core.engine.exceptions.OverReinforcedException
import com.civileg.core.engine.exceptions.RebarCongestionException
import com.civileg.core.engine.exceptions.SectionUnsafeShearException
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * محرك الحسابات الخرسانية للكود المصري لتصميم وتنفيذ المنشآت الخرسانية ECP 203.
 * Pure Kotlin — Zero Android / Zero UI dependencies.
 *
 * المراجع المعتمدة:
 * - ECP 203-2020 الباب الرابع (تصميم القطاعات الخرسانية بطريقة حالات الحدود Ultimate Limit State)
 * - ECP 203-2020 الباب السادس (الأعمدة النحيفة Slender Columns والترخيم)
 */
object ECP203Engine {

    // ECP 203 Cl. 3-2-1: معاملات تخفيض المقاومة لحالات الحدود القصوى
    const val GAMMA_C = 1.50   // معامل أمان الخرسانة في الانحناء والضغط
    const val GAMMA_S = 1.15   // معامل أمان صلب التسليح

    /** ECP 203 4-1-2-1: the design concrete stress is 0.67 fcu / gamma_c, so the block factor is 0.67. */
    private const val CONCRETE_STRESS_FACTOR = 0.67

    // =========================================================================
    // 1. الكمرات والانحناء (Beams Flexure) — ECP 203 Cl. 4-2-1
    // =========================================================================

    data class BeamFlexureInput(
        val muKnM: Double,         // عزم الانحناء التصميمي (kN.m)
        val fcuMpa: Double,        // المقاومة المميزة للخرسانة مكعبات (MPa)
        val fyMpa: Double,         // إجهاد خضوع صلب التسليح (MPa)
        val widthMm: Double,       // عرض الكمرة b (mm)
        val depthMm: Double,       // العمق الفعال d (mm)
        val coverMm: Double = 50.0,// الغطاء الخرساني c (mm)
        val barDiameterMm: Double = 16.0, // قطر السيخ المقترح (mm)
        val stirrupDiameterMm: Double = 8.0 // قطر الكانة (mm)
    )

    data class BeamFlexureResult(
        val ru: Double,            // معامل العزم التصميمي Ru
        val muRatio: Double,       // نسبة التسليح المحسوبة μ
        val asRequiredMm2: Double, // مساحة حديد الشد المطلوبة (mm²)
        val asMinMm2: Double,      // الحد الأدنى لحديد التسليح (mm²)
        val asProvidedMm2: Double, // مساحة حديد التسليح الفعلي المنفذ (mm²)
        val numberOfBars: Int,     // عدد الأسياخ
        val barDiameterMm: Double, // قطر الأسياخ
        val clearSpacingMm: Double,// التباعد الصافي بين الأسياخ (mm)
        val leverArmMm: Double,    // ذراع العزم الداخلي z (mm)
        val isSafe: Boolean,
        val codeReference: String = "ECP 203 Cl. 4-2-1"
    )

    /**
     * حساب عزم الانحناء وتسليح الشد للكمرات المصمتة المفردة — طريقة K للكود المصري:
     * K  = Mu / (fcu * b * d²)                     (Eq 4-4)
     * kz = 1 - √(1 - 2*K*γc / 0.67)
     * As = kz * 0.67 * fcu * b * d / (γc * (fy / γs))
     *
     * The line this replaces was wrong twice over: gamma_s sat inside the discriminant where the concrete's gamma_c
     * belongs, and the 0.67 stress factor was missing altogether. Worked at fcu 25, fy 400, b 250, d 500, Mu 180 kN.m:
     * K = 0.1152, kz = 0.3041, As = 1220 mm2 - against 629 mm2 from the old line, a 48 per cent shortfall on a section
     * the code allows. At Mu 200 kN.m the corrected K = 0.1280 exceeds K,max = R,max/γc = 0.126 for fy 400, so the
     * section is refused rather than sized, which is the second correction below. That worked case is arithmetic
     * only: 1220 mm2 is seven 16 mm bars, which do not space in a 250 mm web, so the same moment on the same section
     * stops at the congestion check. The case the tests pin end to end is b 400, where the area fits in one layer -
     * K = 0.0720, kz = 0.17683, As = 1135 mm2 against 618 mm2 from the old line.
     *
     * As,min is ECP 203-2025 4-2-1-2-ح item 1 read through [EcpMinSteel]: Eq 4-9 is a threshold, the 1.3 relief on the
     * CALCULATED steel is capped by it, and the percentage floors are a separate floor under the answer.
     */
    fun designBeamFlexure(input: BeamFlexureInput): BeamFlexureResult {
        require(input.fcuMpa > 0) { "fcu must be > 0" }
        require(input.fyMpa > 0) { "fy must be > 0" }
        require(input.widthMm > 0) { "width must be > 0" }
        require(input.depthMm > 0) { "depth must be > 0" }
        require(input.muKnM >= 0) { "Mu cannot be negative" }

        val b = input.widthMm
        val d = input.depthMm
        val fcu = input.fcuMpa
        val fy = input.fyMpa
        val muNmm = input.muKnM * 1e6

        // 1. K = Mu / (fcu b d²), the K-method's own symbol (Eq 4-4).
        val ru = if (fcu * b * d * d > 0) muNmm / (fcu * b * d * d) else 0.0

        // 2. K,max = R,max / gamma_c from Table 4-1, the same limit ECPBeam reads (ECP 203-2025 Table 4-1 / Eq 4-4).
        // The three numbers that stood here - 0.194 / 0.214 / 0.240 - were R,max itself compared against K, which
        // is lenient by the whole of gamma_c: a section at K = 0.128 passed a 0.194 check and failed the 0.126 the
        // code actually sets for fy 400.
        val ruMax = ECP2025FlexureLimits.kMax(fy)

        val discriminant = 1.0 - (2.0 * ru * GAMMA_C / CONCRETE_STRESS_FACTOR)
        if (discriminant < 0.0 || ru > ruMax) {
            val muActual = if (b * d > 0) muNmm / (fy * 0.8 * d) / (b * d) else 0.0
            throw OverReinforcedException(
                muActual = muActual,
                muMax = ruMax,
                codeReference = "ECP 203 Cl. 4-2-1-2",
                message = String.format(
                    Locale.US,
                    "Beam section is over-reinforced (Ru=%.4f > Ru_max=%.4f). Enlarge cross-section (%dx%d mm) or design as doubly-reinforced section.",
                    ru, ruMax, b.toInt(), d.toInt()
                )
            )
        }

        // 3. kz = 1 - sqrt(1 - 2 K gamma_c / 0.67), then As = kz 0.67 fcu b d / (gamma_c (fy / gamma_s)).
        val kz = 1.0 - sqrt(discriminant)
        val asCalculated = kz * CONCRETE_STRESS_FACTOR * fcu * b * d / (GAMMA_C * (fy / GAMMA_S))
        // muRatio keeps its meaning: the steel ratio mu = As fy / (fcu b d), read back off the area this line just
        // computed rather than from a second formula that could disagree with it.
        val muRatio = asCalculated * fy / (fcu * b * d)

        // 4. As,min, ECP 203-2025 4-2-1-2-ح item 1, in the one place the app defines it.
        val asMin = EcpMinSteel.minimumArea(asCalculated, b, d, d, fcu, fy)

        val asRequired = max(asCalculated, asMin)

        // 5. تفريد الأسياخ والتحقق من التباعد الصافي (Rebar Congestion)
        val barArea = PI * input.barDiameterMm * input.barDiameterMm / 4.0
        val numberOfBars = max(2, ceil(asRequired / barArea).toInt())
        val asProvided = numberOfBars * barArea

        val totalCover = 2 * input.coverMm + 2 * input.stirrupDiameterMm
        val clearSpacing = if (numberOfBars > 1) {
            (b - totalCover - numberOfBars * input.barDiameterMm) / (numberOfBars - 1)
        } else {
            b - totalCover - input.barDiameterMm
        }

        val minAllowedSpacing = max(25.0, input.barDiameterMm)
        if (numberOfBars > 1 && clearSpacing < minAllowedSpacing) {
            throw RebarCongestionException(
                clearSpacingMm = clearSpacing,
                minAllowedSpacingMm = minAllowedSpacing,
                codeReference = "ECP 203 Cl. 4-2-5-1",
                message = String.format(
                    Locale.US,
                    "Rebar spacing too small (%.1f mm < %.1f mm required) for %dØ%.0f bars in width %.0f mm. Arrange in multiple layers.",
                    clearSpacing, minAllowedSpacing, numberOfBars, input.barDiameterMm, b
                )
            )
        }

        val leverArm = d * (0.5 + 0.5 * sqrt(discriminant))

        return BeamFlexureResult(
            ru = ru,
            muRatio = muRatio,
            asRequiredMm2 = asRequired,
            asMinMm2 = asMin,
            asProvidedMm2 = asProvided,
            numberOfBars = numberOfBars,
            barDiameterMm = input.barDiameterMm,
            clearSpacingMm = clearSpacing,
            leverArmMm = leverArm,
            isSafe = true
        )
    }

    // =========================================================================
    // 2. قص الكمرات (Beams Shear) — ECP 203 Cl. 4-2-2-1
    // =========================================================================

    data class BeamShearInput(
        val quKn: Double,           // قوى القص التصميمية القصوى (kN)
        val fcuMpa: Double,         // المقاومة المميزة للخرسانة (MPa)
        val widthMm: Double,        // عرض الجذع b (mm)
        val depthMm: Double         // العمق الفعال d (mm)
    )

    data class BeamShearResult(
        val quMpa: Double,          // إجهاد القص الأقصى المسلط (MPa)
        val qcuMpa: Double,         // مقاومة الخرسانة قبل التشـرح (MPa)، 4-2-2-1-3
        val qcuCrackedMpa: Double,  // مقاومة الخرسانة بعد التشـرح (MPa)، 4-2-2-1-3
        val qsuMpa: Double,         // إجهاد القص الذي يحمله التسليح الجذعي (MPa)، 4-2-2-1-4
        val quMaxMpa: Double,       // الحد الأقصى المسموح به لإجهاد القص (MPa)
        val isConcreteSafeAlone: Boolean, // هل الخرسانة تكفي بمفردها؟
        val isSafe: Boolean,
        val codeReference: String = "ECP 203 Cl. 4-2-2-1"
    )

    /**
     * فحص إجهاد القص الأقصى:
     * qu = Qu / (b * d)
     * q_cu غير مشروخة = 0.16 * √(fcu / γc) — 4-2-2-1-3، Eq [4-29]
     * q_cu مشروخة = 0.12 * √(fcu / γc) — 4-2-2-1-3، Eq [4-30]
     * q_su = qu - q_cu(مشروخة) — 4-2-2-1-4، Eq [4-33]
     * qu_max = 0.70 * √(fcu / γc) ≤ 4.4 MPa — 4-2-2-1-2، Eq [4-27]، Table 4-3
     * إذا qu > qu_max -> SectionUnsafeShearException
     */
    // NOT REACHABLE FROM ANY SCREEN (no caller in app or core main code).
    fun checkBeamShear(input: BeamShearInput): BeamShearResult {
        val b = input.widthMm
        val d = input.depthMm
        val fcu = input.fcuMpa
        val quN = input.quKn * 1000.0

        val quMpa = quN / (b * d)
        val qcuMpa = 0.16 * sqrt(fcu / GAMMA_C) // ECP 203 Cl. 4-2-2-1-3, Eq [4-29], قبل التشـرح
        val qcuCrackedMpa = 0.12 * sqrt(fcu / GAMMA_C) // ECP 203 Cl. 4-2-2-1-3, Eq [4-30], بعد التشـرح
        val qsuMpa = max(0.0, quMpa - qcuCrackedMpa) // ECP 203 Cl. 4-2-2-1-4, Eq [4-33]
        val quMaxMpa = min(4.4, 0.70 * sqrt(fcu / GAMMA_C)) // ECP 203 Cl. 4-2-2-1-2, Eq [4-27], Table 4-3

        if (quMpa > quMaxMpa) {
            throw SectionUnsafeShearException(
                quActualMpa = quMpa,
                quMaxMpa = quMaxMpa,
                codeReference = "ECP 203 Cl. 4-2-2-1-2",
                message = String.format(
                    Locale.US,
                    "Nominal shear stress qu = %.2f MPa exceeds maximum limit qu_max = %.2f MPa for section %dx%d mm (fcu=%.1f MPa). Web crushing hazard, increase cross-section.",
                    quMpa, quMaxMpa, b.toInt(), d.toInt(), fcu
                )
            )
        }

        return BeamShearResult(
            quMpa = quMpa,
            qcuMpa = qcuMpa,
            qcuCrackedMpa = qcuCrackedMpa,
            qsuMpa = qsuMpa,
            quMaxMpa = quMaxMpa,
            isConcreteSafeAlone = quMpa <= qcuMpa,
            isSafe = true
        )
    }

    // =========================================================================
    // 3. الأعمدة القصيرة (Short Columns)
    // =========================================================================

    data class ShortColumnInput(
        val acMm2: Double,          // المساحة الكلية لقطاع العمود Ac (mm²)
        val astMm2: Double,         // مساحة حديد التسليح الطولي Ast (mm²)
        val fcuMpa: Double,         // المقاومة المميزة للخرسانة (MPa)
        val fyMpa: Double           // إجهاد خضوع حديد التسليح (MPa)
    )

    /**
     * حساب الحمل المحوري الأقصى للأعمدة القصيرة المقيدة بالكانات (Tied Columns):
     * Pu,max = 0.35 * fcu * (Ac - Ast) + 0.67 * fy * Ast
     */
    fun calculateShortColumnCapacityKn(input: ShortColumnInput): Double {
        require(input.acMm2 > input.astMm2) { "Ac must be > Ast" }
        require(input.fcuMpa > 0) { "fcu must be > 0" }
        require(input.fyMpa > 0) { "fy must be > 0" }

        val puN = 0.35 * input.fcuMpa * (input.acMm2 - input.astMm2) + 0.67 * input.fyMpa * input.astMm2
        return puN / 1000.0 // تحويل إلى kN
    }

    // =========================================================================
    // 4. الأعمدة النحيفة (Slender Columns) — ECP 203 Cl. 6-4
    // =========================================================================

    data class SlenderColumnInput(
        val puKn: Double,           // الحمل المحوري المطبق Pu (kN)
        val muKnM: Double,          // العزم المطبق الأولي Mu (kN.m)
        val bMm: Double,            // بُعد العمود في اتجاه الانبعاج (mm)
        val clearHeightMm: Double,  // الارتفاع الصافي الحر للعمود Lin (mm)
        val effectiveLengthFactorK: Double = 1.0, // معامل الطول الفعال k
        val isBraced: Boolean = true // مقيد ضد الإزاحة الجانبية أم لا
    )

    data class SlenderColumnResult(
        val slendernessRatioLambda: Double, // معامل النحافة λ
        val isSlender: Boolean,             // هل العمود نحيف؟
        val additionalMomentKnM: Double,    // العزم الإضافي الناتج عن الانبعاج Madd (kN.m)
        val totalDesignMomentKnM: Double,   // العزم النهائي للتصميم Mtotal (kN.m)
        val deflectionMm: Double,           // قيمة الإزاحة الإضافية δ (mm)
        val codeReference: String = "ECP 203 Cl. 6-4"
    )

    /**
     * حساب العزوم الإضافية للأعمدة النحيفة:
     * λ = (k * Lin) / b
     * إذا λ > 15 في المقيد أو > 10 في غير المقيد:
     * δ = (λ² * b) / 2000 (mm)
     * Madd = Pu * δ (kN.m)
     */
    fun analyzeSlenderColumn(input: SlenderColumnInput): SlenderColumnResult {
        require(input.bMm > 0) { "Column dimension b must be > 0" }
        require(input.clearHeightMm > 0) { "Clear height must be > 0" }

        val lin = input.clearHeightMm
        val b = input.bMm
        val lambda = (input.effectiveLengthFactorK * lin) / b

        val lambdaLimit = if (input.isBraced) 15.0 else 10.0
        val isSlender = lambda > lambdaLimit

        val deltaMm = if (isSlender) (lambda * lambda * b) / 2000.0 else 0.0
        // Madd = Pu (kN) * delta (m) = Pu * deltaMm / 1000
        val maddKnM = if (isSlender) input.puKn * (deltaMm / 1000.0) else 0.0
        val totalMoment = input.muKnM + maddKnM

        return SlenderColumnResult(
            slendernessRatioLambda = lambda,
            isSlender = isSlender,
            additionalMomentKnM = maddKnM,
            totalDesignMomentKnM = totalMoment,
            deflectionMm = deltaMm
        )
    }
}
