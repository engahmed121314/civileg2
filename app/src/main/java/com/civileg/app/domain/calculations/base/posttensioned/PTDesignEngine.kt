package com.civileg.app.domain.calculations.base.posttensioned

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

/**
 * معاملات الكود لتصميم الخرسانة مسبقة الإجهاد.
 * تجمع الفروق بين ECP 203 و ACI 318 و SBC 304 في مكان واحد.
 */
data class PTCodeParams(
    val code: DesignCode,
    val gammaC: Double,
    val transferCompRatio: Double,
    val transferTensionFactor: Double,
    val serviceCompRatio: Double,
    val serviceTensionFactor: Double,
    /**
     * حد شد الخرسانة في حالة الخدمة للبلاطات المسطحة: k = 0.75 بدلاً من 1.00 (جدول 5-1 بند 5).
     */
    val serviceTensionFactorSlab: Double = serviceTensionFactor,
    val jackingFpkRatio: Double,
    val jackingFp01kRatio: Double,
    val relaxationPercent: Double,
    val shrinkageStrain: Double,
    val creepCoefficient: Double,
    val flexurePhi: Double,
    val shearPhi: Double,
    val deadFactor: Double,
    val liveFactor: Double,
    val cylinderFactor: Double,
    val ecFactor: Double,
    val shearStrengthDivisor: Double,
    val shearConcreteCoeff: Double,
    val minStirrupRatio: Double,
    /**
     * أقل متوسط إجهاد ضغط بعد الفقد الكلي على قطاع البلاطة (ن/مم²) — بند 5-3-3-3-2.
     */
    val minAveragePrestress: Double = 0.86,
    val strengthAtTransferRatio: Double,
    val flexureBlockCoeff: Double = 0.85
) {
    fun cylinderStrength(fcu: Double): Double = cylinderFactor * fcu
    fun strengthAtTransfer(fcu: Double): Double = strengthAtTransferRatio * fcu

    /**
     * مرجع مقاومة الخرسانة المستخدم في فحوص الخدمة.
     * ECP يستخدم fcu مباشرة، أما ACI/SBC فيستخدمان f'c الأسطواني.
     */
    fun serviceStrength(fcu: Double): Double =
        if (code == DesignCode.ECP) fcu else cylinderStrength(fcu)

    /**
     * معامل المرونة: ECP 203 يعتمد fcu، وACI 318 يعتمد f'c الأسطواني.
     */
    fun ec(fcu: Double): Double =
        ecFactor * sqrt(if (code == DesignCode.ECP) fcu else cylinderStrength(fcu))

    /** إجهاد كتلة الضغط المستخدم في مقاومة العزم القصوى. */
    fun flexureBlockStress(fcu: Double): Double =
        flexureBlockCoeff * (if (code == DesignCode.ECP) fcu else cylinderStrength(fcu))
}

/**
 * محرك تصميم مشترك للعناصر مسبقة الإجهاد.
 * يُستخدم من ECPPostTensioned / ACIPostTensioned / SBCPostTensioned عبر تمرير المعاملات.
 */
class PTDesignEngine(private val params: PTCodeParams) {

    companion object {
        private const val E_P = 195000.0     // MPa — modulus of prestressing steel
        private const val DENSITY_STEEL = 7850.0 // kg/m³
        private const val DUCT_DIAMETER = 70.0   // mm (assumed for a 12.7mm strand group)
    }

    // ---------------------------------------------------------------------
    // Section properties
    // ---------------------------------------------------------------------

    data class SectionProps(
        val area: Double,       // mm²
        val ixx: Double,        // mm⁴
        val yTop: Double,       // mm from centroid to top fibre
        val yBottom: Double,    // mm from centroid to bottom fibre
        val zTop: Double,       // mm³
        val zBottom: Double,    // mm³
        val centroidFromBottom: Double
    )

    fun sectionProperties(input: PostTensionedInput): SectionProps {
        val b = input.width
        val h = input.depth
        val bw = b
        val bf = if (input.flangeWidth > 0.0) max(input.flangeWidth, b) else 0.0
        val hf = if (bf > 0.0) input.flangeThickness.coerceIn(0.0, h) else 0.0

        val webArea = bw * h
        val webCentroid = h / 2.0
        val flangeExtraArea = if (bf > 0.0) (bf - bw) * hf else 0.0
        val flangeCentroid = if (bf > 0.0) h - hf / 2.0 else 0.0

        val area = webArea + flangeExtraArea
        val centroid = if (area > 0.0) (webArea * webCentroid + flangeExtraArea * flangeCentroid) / area else h / 2.0

        val iWeb = bw * h * h * h / 12.0 + webArea * (webCentroid - centroid).pow(2)
        val iFlange = if (flangeExtraArea > 0.0) {
            (bf - bw) * hf * hf * hf / 12.0 + flangeExtraArea * (flangeCentroid - centroid).pow(2)
        } else 0.0

        val ixx = iWeb + iFlange
        val yTop = h - centroid
        val yBottom = centroid

        return SectionProps(
            area = area,
            ixx = ixx,
            yTop = yTop,
            yBottom = yBottom,
            zTop = if (yTop > 0) ixx / yTop else 0.0,
            zBottom = if (yBottom > 0) ixx / yBottom else 0.0,
            centroidFromBottom = centroid
        )
    }

    // ---------------------------------------------------------------------
    // Loads and moments
    // ---------------------------------------------------------------------

    /**
     * جدول (5-1) بند 5 وملاحظته يعطي k = 0.75 للبلاطات المسطحة فقط، وk = 1.00
     * لجميع القطاعات الأخرى مثل الكباري سابقة الإجهاد. PostTensionedElementType لا يحتوي على
     * نوع بلاطة مسطحة: الأنواع التسعة كلها كمرات أو بلاطات مرتكزة على كمرات، فكلها تأخذ
     * k = 1.00. الفروع أدناه صريحة بلا else، فإضافة نوع جديد لا تُترجم حتى يُقرَّر معامله،
     * ونوع البلاطة المسطحة يأخذ k = 0.75 بإضافته إلى قائمة true.
     */
    private fun isFlatSlab(type: PostTensionedElementType): Boolean = when (type) {
        PostTensionedElementType.Beam,
        PostTensionedElementType.Slab,
        PostTensionedElementType.SlabTwoWay,
        PostTensionedElementType.BandBeam,
        PostTensionedElementType.TransferBeam,
        PostTensionedElementType.Girder,
        PostTensionedElementType.BridgeGirder,
        PostTensionedElementType.TankWall,
        PostTensionedElementType.SiloWall -> false
    }

    /**
     * معامل حد شد الخرسانة في حالة الخدمة: ft ≤ k·fctr حيث fctr = 0.6√fcu.
     * جدول (5-1) بند 5 وملاحظته: k = 0.75 للبلاطات المسطحة، k = 1.00 لغيرها.
     * البند المرجع للجدول هو 5-2-3-1-2.
     */
    private fun serviceTensionFactor(input: PostTensionedInput): Double =
        if (isFlatSlab(input.elementType)) params.serviceTensionFactorSlab else params.serviceTensionFactor

    fun serviceMoments(input: PostTensionedInput): Triple<Double, Double, Double> {
        val l = input.span
        val coeff = input.supportType.momentCoeff
        val mDead = input.totalDeadLoad() * l * l * coeff
        val mLive = input.liveLoad * l * l * coeff
        return Triple(mDead, mLive, mDead + mLive)
    }

    fun serviceShear(input: PostTensionedInput): Double {
        return (input.totalDeadLoad() + input.liveLoad) * input.span * input.supportType.shearCoeff
    }

    // ---------------------------------------------------------------------
    // Jacking stress and losses
    // ---------------------------------------------------------------------

    fun jackingStress(input: PostTensionedInput): Double {
        val fromFpk = params.jackingFpkRatio * input.fpk
        val fromFp01k = params.jackingFp01kRatio * input.fp01k
        return min(fromFpk, fromFp01k)
    }

    private fun relaxationPercent(input: PostTensionedInput): Double {
        return if (input.relaxationClass == 2) params.relaxationPercent else params.relaxationPercent * 3.2
    }

    fun calculateLosses(input: PostTensionedInput): PTLosses {
        input.validate()
        val props = sectionProperties(input)
        // Evaluate losses at the eccentricity actually adopted by the design so
        // that losses, stresses and deflection all refer to the same tendon profile.
        val e = providedEccentricity(input, props)
        return lossesForEccentricity(input, props, e)
    }

    // ---------------------------------------------------------------------
    // Eccentricity solving
    // ---------------------------------------------------------------------

    private fun maxEccentricity(input: PostTensionedInput, props: SectionProps): Double {
        return max(0.0, props.yBottom - input.cover - DUCT_DIAMETER / 2.0)
    }

    /**
     * يبحث عن أكبر انحراف (eccentricity) يُحقّق كل حدود إجهادات النقل والخدمة
     * مع أقل قوة إجهاد مسبق مطلوبة. البحث شبكي (200 خطوة) لتفادي أخطاء إشارات
     * الحل الجبري المباشر.
     */
    fun providedEccentricity(input: PostTensionedInput, props: SectionProps = sectionProperties(input)): Double {
        val eMax = maxEccentricity(input, props)
        if (eMax <= 0.0 || props.zTop <= 0.0 || props.zBottom <= 0.0) return 0.0

        val fpj = jackingStress(input)

        val steps = 200
        var bestE = 0.0
        var bestMargin = -Double.MAX_VALUE
        for (i in steps downTo 0) {
            val e = eMax * i / steps
            // Losses depend on the drape (through fcgp), so re-evaluate them per trial.
            val fpe = lossesForEccentricity(input, props, e).effectiveStress
            if (fpe <= 0.0) continue
            val feasibility = evaluateEccentricity(input, props, e, fpe, fpj)
            if (feasibility.feasible) return e
            if (feasibility.margin > bestMargin) {
                bestMargin = feasibility.margin
                bestE = e
            }
        }
        return bestE
    }

    private data class EccentricityFeasibility(
        val feasible: Boolean,
        val requiredPe: Double,
        val margin: Double
    )

    private fun evaluateEccentricity(
        input: PostTensionedInput,
        props: SectionProps,
        e: Double,
        fpe: Double,
        fpj: Double
    ): EccentricityFeasibility {
        val (_, _, mService) = serviceMoments(input)
        // At transfer only the member self-weight acts (superimposed dead load
        // and live load are applied later).
        val mSelf = input.selfWeight() * input.span * input.span * input.supportType.momentCoeff
        val fci = params.strengthAtTransfer(input.fcu)
        val ftTransfer = params.transferTensionFactor * sqrt(fci)
        val fService = params.serviceStrength(input.fcu)
        val ftService = serviceTensionFactor(input) * sqrt(fService)
        val fcTransfer = params.transferCompRatio * fci
        val fcService = params.serviceCompRatio * fService

        val aTop = 1.0 / props.area - e / props.zTop
        val aBot = 1.0 / props.area + e / props.zBottom
        if (aBot <= 0.0) return EccentricityFeasibility(false, 0.0, -Double.MAX_VALUE)

        val mS = mService * 1e6
        val mSelfN = mSelf * 1e6

        var lower = 0.0
        var upper = Double.MAX_VALUE

        // Service bottom tension
        lower = max(lower, (mS / props.zBottom - ftService) / aBot)
        // Service bottom compression
        upper = min(upper, (fcService + mS / props.zBottom) / aBot)

        // Service top compression
        val topCompRhs = fcService - mS / props.zTop
        if (aTop > 0.0) {
            upper = min(upper, topCompRhs / aTop)
        } else if (topCompRhs < 0.0) {
            lower = max(lower, topCompRhs / aTop)
        }

        // Service top tension
        val topTensRhs = -ftService - mS / props.zTop
        if (aTop > 0.0) {
            lower = max(lower, topTensRhs / aTop)
        } else {
            upper = min(upper, topTensRhs / aTop)
        }

        val serviceFeasible = upper >= lower
        val pe = max(lower, 1.0).coerceAtMost(if (upper.isFinite()) upper else max(lower, 1.0))
        val pi = if (fpe > 0.0) pe * fpj / fpe else pe

        val tTop = pi * aTop + mSelfN / props.zTop
        val tBot = pi * aBot - mSelfN / props.zBottom
        val transferOk = tTop <= fcTransfer && tTop >= -ftTransfer &&
            tBot <= fcTransfer && tBot >= -ftTransfer

        val transferMargin = minOf(
            fcTransfer - tTop,
            tTop + ftTransfer,
            fcTransfer - tBot,
            tBot + ftTransfer
        )
        val margin = if (serviceFeasible) transferMargin else min(upper - lower, transferMargin)
        return EccentricityFeasibility(serviceFeasible && transferOk, pe, margin)
    }

    private fun requiredEffectiveForceAtEccentricity(
        input: PostTensionedInput,
        props: SectionProps,
        e: Double
    ): Double {
        val (_, _, mService) = serviceMoments(input)
        val ftService = serviceTensionFactor(input) * sqrt(params.serviceStrength(input.fcu))
        val aTop = 1.0 / props.area - e / props.zTop
        val aBot = 1.0 / props.area + e / props.zBottom
        if (aBot <= 0.0) return 0.0
        val mS = mService * 1e6
        var lower = max(0.0, (mS / props.zBottom - ftService) / aBot)
        if (aTop > 0.0) {
            lower = max(lower, (-ftService - mS / props.zTop) / aTop)
        }
        return lower
    }

    private fun lossesForEccentricity(
        input: PostTensionedInput,
        props: SectionProps,
        e: Double
    ): PTLosses {
        val aps = input.tendonTotalArea()
        val fpj = jackingStress(input)
        val lMm = input.span * 1000.0
        // Elastic shortening is evaluated at transfer, where only the member
        // self-weight acts; superimposed dead and live loads are applied later.
        val mSelf = input.selfWeight() * input.span * input.span * input.supportType.momentCoeff

        val alpha = if (lMm > 0) 4.0 * e / lMm else 0.0
        val x = lMm / 2.0 / 1000.0
        val frictionRatio = 1.0 - exp(-(input.frictionCoefficient * alpha + input.wobbleCoefficient * x))
        val frictionLoss = fpj * frictionRatio.coerceIn(0.0, 1.0)
        val anchorageLoss = if (lMm > 0) E_P * input.anchorageSlip / lMm else 0.0
        val immediateLoss = frictionLoss + anchorageLoss
        val fpi = max(0.0, fpj - immediateLoss)
        val pi = fpi * aps

        val fcgp = if (props.area > 0 && props.ixx > 0) {
            pi / props.area + pi * e * e / props.ixx - mSelf * 1e6 * e / props.ixx
        } else 0.0
        val n = E_P / params.ec(input.fcu)
        val elastic = n * fcgp
        val creep = params.creepCoefficient * elastic
        val shrinkage = params.shrinkageStrain * E_P
        val relaxation = (relaxationPercent(input) / 100.0) * max(0.0, fpi - elastic)
        val total = immediateLoss + elastic + creep + shrinkage + relaxation
        val fpe = max(0.0, fpj - total)
        val totalPercent = if (fpj > 0) total / fpj * 100.0 else 0.0

        return PTLosses(
            elasticShortening = elastic,
            creep = creep,
            shrinkage = shrinkage,
            steelRelaxation = relaxation,
            friction = frictionLoss,
            anchorageSlip = anchorageLoss,
            total = total,
            totalPercent = totalPercent,
            effectiveStress = fpe,
            effectiveForce = fpe * aps / 1000.0
        )
    }

    // ---------------------------------------------------------------------
    // Required prestress
    // ---------------------------------------------------------------------

    fun calculateRequiredPrestress(input: PostTensionedInput): PrestressDesign {
        input.validate()
        val props = sectionProperties(input)
        val losses = calculateLosses(input)
        val e = providedEccentricity(input, props)

        val fpe = losses.effectiveStress
        val fpj = jackingStress(input)

        val requiredPe = requiredEffectiveForceAtEccentricity(input, props, e)

        val requiredAps = if (fpe > 0) requiredPe / fpe else 0.0
        val numTendons = max(input.numTendons, ceil(requiredAps / input.tendonArea).toInt().coerceAtLeast(1))
        val providedAps = numTendons * input.tendonArea
        val providedPe = fpe * providedAps / 1000.0
        val jackingForce = fpj * providedAps / 1000.0
        val notes = mutableListOf<String>()

        notes.add("Required Aps = ${"%.1f".format(requiredAps)} mm²")
        notes.add("Provided ${numTendons} × ${input.tendonType.description} = ${"%.1f".format(providedAps)} mm²")
        notes.add("Effective prestress = ${"%.1f".format(fpe)} MPa")
        notes.add("Eccentricity = ${"%.1f".format(e)} mm")

        return PrestressDesign(
            requiredForce = requiredPe / 1000.0,
            jackingForce = jackingForce,
            initialStress = fpj,
            effectiveStress = fpe,
            requiredEccentricity = e,
            providedEccentricity = e,
            numTendons = numTendons,
            tendonProfile = TendonProfile.Parabolic,
            isAdequate = providedPe >= requiredPe / 1000.0 && requiredAps <= providedAps,
            notes = notes
        )
    }

    // ---------------------------------------------------------------------
    // Stress checks
    // ---------------------------------------------------------------------

    fun checkStresses(input: PostTensionedInput, losses: PTLosses): StressCheckResult {
        input.validate()
        val props = sectionProperties(input)
        val e = providedEccentricity(input, props)
        val (_, _, mService) = serviceMoments(input)
        val mSelf = input.selfWeight() * input.span * input.span * input.supportType.momentCoeff
        val aps = input.tendonTotalArea()

        val fpj = jackingStress(input)
        val pi = max(0.0, fpj - losses.friction - losses.anchorageSlip) * aps
        val pe = losses.effectiveStress * aps

        fun topStress(p: Double, m: Double): Double = p / props.area - p * e / props.zTop + m * 1e6 / props.zTop
        fun bottomStress(p: Double, m: Double): Double = p / props.area + p * e / props.zBottom - m * 1e6 / props.zBottom

        val tTopT = topStress(pi, mSelf)
        val tBotT = bottomStress(pi, mSelf)
        val tTopS = topStress(pe, mService)
        val tBotS = bottomStress(pe, mService)

        val fci = params.strengthAtTransfer(input.fcu)
        val fService = params.serviceStrength(input.fcu)
        val allowTransferComp = params.transferCompRatio * fci
        val allowTransferTens = params.transferTensionFactor * sqrt(fci)
        val allowServiceComp = params.serviceCompRatio * fService
        val allowServiceTens = serviceTensionFactor(input) * sqrt(fService)

        val transferSafe = tTopT <= allowTransferComp && tBotT <= allowTransferComp &&
            tTopT >= -allowTransferTens && tBotT >= -allowTransferTens
        val serviceSafe = tTopS <= allowServiceComp && tBotS <= allowServiceComp &&
            tTopS >= -allowServiceTens && tBotS >= -allowServiceTens

        val notes = mutableListOf<String>()
        notes.add("Allowable transfer compression = ${"%.2f".format(allowTransferComp)} MPa")
        notes.add("Allowable transfer tension = ${"%.2f".format(allowTransferTens)} MPa")
        notes.add("Allowable service compression = ${"%.2f".format(allowServiceComp)} MPa")
        notes.add("Allowable service tension = ${"%.2f".format(allowServiceTens)} MPa")
        val warnings = mutableListOf<String>()
        if (!transferSafe) {
            val w = "Transfer stresses exceed limits — increase fci or reduce eccentricity"
            notes.add(w)
            warnings.add(w)
        }
        if (!serviceSafe) {
            val w = "Service stresses exceed limits — increase prestress or section"
            notes.add(w)
            warnings.add(w)
        }

        return StressCheckResult(
            transferTopCompression = max(0.0, tTopT),
            transferBottomCompression = max(0.0, tBotT),
            transferTopTension = max(0.0, -tTopT),
            transferBottomTension = max(0.0, -tBotT),
            serviceTopCompression = max(0.0, tTopS),
            serviceBottomCompression = max(0.0, tBotS),
            serviceTopTension = max(0.0, -tTopS),
            serviceBottomTension = max(0.0, -tBotS),
            allowableTransferComp = allowTransferComp,
            allowableTransferTens = allowTransferTens,
            allowableServiceComp = allowServiceComp,
            allowableServiceTens = allowServiceTens,
            isTransferSafe = transferSafe,
            isServiceSafe = serviceSafe,
            criticalLocation = if (!serviceSafe) "Midspan" else "Midspan",
            notes = notes,
            warnings = warnings
        )
    }

    // ---------------------------------------------------------------------
    // Ultimate strength
    // ---------------------------------------------------------------------

    fun checkUltimateStrength(input: PostTensionedInput, losses: PTLosses): UltimateStrengthResult {
        input.validate()
        val props = sectionProperties(input)
        val e = providedEccentricity(input, props)
        val b = input.width
        // Actual tendon depth: distance from the compression face to the tendon.
        val dp = (props.yTop + e).coerceIn(0.0, input.depth)
        val aps = input.tendonTotalArea()
        val fcPrime = params.cylinderStrength(input.fcu)
        val blockStress = params.flexureBlockStress(input.fcu)
        val bf = if (input.flangeWidth > 0.0) max(input.flangeWidth, b) else 0.0
        val hf = if (bf > 0.0) input.flangeThickness.coerceIn(0.0, input.depth) else 0.0
        val bComp = if (bf > 0.0) bf else b

        val (mDead, mLive, _) = serviceMoments(input)
        val muReq = params.deadFactor * mDead + params.liveFactor * mLive
        val vuReq = (params.deadFactor * input.totalDeadLoad() + params.liveFactor * input.liveLoad) *
            input.span * input.supportType.shearCoeff
        // Ultimate flexure per ACI 318 / ECP 203 (bonded tendon)
        val rhoP = if (bComp * dp > 0) aps / (bComp * dp) else 0.0
        val gammaP = if (input.relaxationClass == 2) 0.28 else 0.40
        // β1 is based on fcu for ECP and on the cylinder strength for ACI/SBC.
        val fcRef = if (params.code == DesignCode.ECP) input.fcu else fcPrime
        val beta1Base = if (params.code == DesignCode.ECP) 30.0 else 28.0
        val beta1 = if (fcRef <= beta1Base) {
            0.85
        } else {
            (0.85 - 0.05 * (fcRef - beta1Base) / 7.0).coerceIn(0.65, 0.85)
        }
        val fpsRaw = input.fpk * (1.0 - (gammaP / beta1) * (rhoP * input.fpk / max(fcRef, 1.0)))
        val fps = fpsRaw.coerceIn(0.5 * input.fpk, input.fp01k)
        var a = if (blockStress * bComp > 0) aps * fps / (blockStress * bComp) else 0.0
        val mn = if (bf > 0.0 && a > hf) {
            // T-section: compression in the flange overhang plus the web.
            val cFlange = blockStress * (bf - b) * hf
            val cWeb = aps * fps - cFlange
            a = if (blockStress * b > 0) cWeb / (blockStress * b) else 0.0
            (cFlange * (dp - hf / 2.0) + blockStress * b * a * (dp - a / 2.0)) / 1e6
        } else {
            aps * fps * (dp - a / 2.0) / 1e6
        }
        // ACI/SBC use the tension-controlled transition; ECP keeps its code φ.
        val neutralAxis = if (beta1 > 0.0) a / beta1 else 0.0
        val epsT = if (neutralAxis > 0.0) 0.003 * (dp - neutralAxis) / neutralAxis else 0.0
        val phiFlexure = if (params.code == DesignCode.ECP) {
            params.flexurePhi
        } else {
            when {
                epsT >= 0.005 -> params.flexurePhi
                epsT <= 0.002 -> 0.65
                else -> 0.65 + 0.25 * (epsT - 0.002) / 0.003
            }
        }
        val muCap = phiFlexure * mn

        // Shear. The ECP lane follows the simplified route of Eq 5-19 and Eq 5-21:
        // q_u = Q_u/(b d_p) and q_cu = 0.045 sqrt(fcu/gamma_c) + 3.6 Q_u d_p/M_u, with the two bounds the
        // clause puts on q_cu and the Q_u d_p/M_u not-greater-than-1 condition that belongs to the same item.
        // d_p for this check is the greater of the distance from the compression face to the tendon centroid
        // and 0.8 t, which is how the clause defines it for shear. The flexural d_p stays on the real tendon
        // depth: that floor is a rule of the shear clause, and letting it reach the flexural lever arm would
        // hand a shallow member capacity it does not have.
        // No strength-reduction factor is applied here. gamma_c is already inside every sqrt(fcu/gamma_c) term
        // and the demand is already factored at 1.4 and 1.6, so a phi on top would count the safety twice.
        // The uncracked expressions need f_pcc, q_d, q_i, Mcr, the tendon slope beta and gamma_ps, which this
        // page does not take as inputs, so they are named where the simplified route's own conditions fail.
        val ecpShear = if (params.code == DesignCode.ECP) {
            ecpShearCheck(
                fcu = input.fcu,
                gammaC = params.gammaC,
                width = b,
                depth = input.depth,
                dpTendon = dp,
                shearDemand = vuReq,
                momentDemand = muReq,
                fpe = losses.effectiveStress,
                tendonArea = aps,
                fpu = input.fpk,
                flexuralSteelArea = 0.0,
                fy = input.fy
            )
        } else {
            null
        }
        var vcForNote = Double.NaN
        val shearResult: Pair<StirrupDesign?, Double> = if (ecpShear != null) {
            Pair(null, ecpShear.vcu)
        } else {
            val shearStrength = input.fcu / params.shearStrengthDivisor
            val vcN = params.shearConcreteCoeff * sqrt(max(shearStrength, 1.0)) * b * dp
            val vpN = if (input.span > 0) peForce(input, losses) * (4.0 * e / (input.span * 1000.0)) else 0.0
            val vc = (vcN + vpN) / 1000.0
            val vsReq = max(0.0, vuReq / params.shearPhi - vc)

            val stirrupDia = if (b < 250.0) 8.0 else 10.0
            val legs = 2
            val av = legs * PI * stirrupDia * stirrupDia / 4.0
            val minAvPerS = maxOf(
                params.minStirrupRatio * b,
                0.062 * sqrt(fcPrime) * b / input.fy,
                0.35 * b / input.fy
            )
            val avPerS = if (input.fy * dp > 0) vsReq * 1000.0 / (input.fy * dp) else minAvPerS
            val avPerSFinal = max(avPerS, minAvPerS)
            var spacing = if (avPerSFinal > 0) av / avPerSFinal else dp / 2.0
            val maxSpacing = min(dp / 2.0, 300.0)
            spacing = spacing.coerceIn(min(50.0, maxSpacing), maxSpacing)
            val providedAvPerS = av / spacing
            val stirrup = StirrupDesign(
                diameter = stirrupDia,
                spacing = spacing,
                legs = legs,
                requiredArea = avPerSFinal * 1000.0,
                providedArea = providedAvPerS * 1000.0,
                isAdequate = providedAvPerS >= avPerSFinal
            )
            val vsCap = params.shearPhi * (vc + input.fy * av / spacing * dp / 1000.0)

            vcForNote = vc
            Pair(stirrup, vsCap)
        }
        val stirrup = shearResult.first
        val shearCap = shearResult.second
        val flexUtil = if (muCap > 0) muReq / muCap else 2.0
        val shearUtil = if (shearCap.isNaN()) Double.NaN else if (shearCap > 0) vuReq / shearCap else 2.0

        val notes = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        notes.add("fps = ${"%.1f".format(fps)} MPa")
        notes.add("a = ${"%.1f".format(a)} mm, dp = ${"%.1f".format(dp)} mm")
        notes.add("εt = ${"%.4f".format(epsT)}, φ = ${"%.2f".format(phiFlexure)}")
        notes.add("φMn = ${"%.1f".format(muCap)} kN.m vs Mu = ${"%.1f".format(muReq)} kN.m")
        if (ecpShear != null) {
            val shearNotes = ecpShearNotes(ecpShear)
            notes.addAll(shearNotes.notes)
            warnings.addAll(shearNotes.warnings)
        } else {
            notes.add("Vc = ${"%.1f".format(vcForNote)} kN, Vs req = ${"%.1f".format(max(0.0, vuReq / params.shearPhi - vcForNote))} kN")
        }
        if (params.code != DesignCode.ECP && epsT < 0.005) {
            val w = "Section is not tension-controlled — increase depth or reduce reinforcement"
            notes.add(w)
            warnings.add(w)
        }
        if (flexUtil > 1.0) {
            val w = "Flexural capacity insufficient — increase Aps or depth"
            notes.add(w)
            warnings.add(w)
        }
        if (ecpShear == null && shearUtil > 1.0) {
            val w = "Shear capacity insufficient — increase section or stirrups"
            notes.add(w)
            warnings.add(w)
        }

        return UltimateStrengthResult(
            flexuralCapacity = muCap,
            requiredMoment = muReq,
            shearCapacity = shearCap,
            requiredShear = vuReq,
            flexuralUtilization = flexUtil,
            shearUtilization = shearUtil,
            isFlexureSafe = flexUtil <= 1.0,
            isShearSafe = shearUtil <= 1.0,
            shearVerdict = if (ecpShear != null) ecpShearVerdict(ecpShear) else null,
            shearVerdictReason = if (ecpShear != null) ecpShearVerdictReason(ecpShear) else "",
            // This page takes no torsional moment and no closed-stirrup geometry, so torsion has no
            // input to run on. Null records that; it is not a pass.
            torsionVerdict = null,
            requiredStirrups = stirrup,
            requiredLongitudinal = aps,
            notes = notes,
            warnings = warnings
        )
    }

    private fun peForce(input: PostTensionedInput, losses: PTLosses): Double =
        losses.effectiveStress * input.tendonTotalArea() // N

    // ---------------------------------------------------------------------
    // Anchorage zone
    // ---------------------------------------------------------------------

    fun designAnchorageZone(input: PostTensionedInput, jackingForce: Double): AnchorageZoneResult {
        val pjN = max(0.0, jackingForce) * 1000.0
        val h = input.depth
        val plateWidth = min(200.0, 0.5 * h)
        val burstFactor = 0.25 * (1.0 - plateWidth / max(h, 1.0))
        val bursting = burstFactor * pjN / 1000.0 // kN
        val spalling = 0.02 * pjN / 1000.0        // kN

        val fs = 0.87 * input.fy
        val asBurst = if (fs > 0) bursting * 1000.0 / fs else 0.0
        val asSpall = if (fs > 0) spalling * 1000.0 / fs else 0.0

        val dia = if (input.width < 300.0) 8.0 else 10.0
        val legs = 2
        val av = legs * PI * dia * dia / 4.0
        val zoneLength = h
        val spacing = if (asBurst > 0) (av * zoneLength / asBurst).coerceIn(50.0, 150.0) else 100.0
        val providedBurst = if (spacing > 0) av * zoneLength / spacing else 0.0
        val adequate = asBurst <= 0.0 || providedBurst >= asBurst

        val notes = mutableListOf<String>()
        notes.add("Bursting force = ${"%.1f".format(bursting)} kN")
        notes.add("Spalling force = ${"%.1f".format(spalling)} kN")
        notes.add("As,burst = ${"%.0f".format(asBurst)} mm² over ${"%.0f".format(zoneLength)} mm")
        notes.add("Provide ${legs}Ø${dia.toInt()} @ ${"%.0f".format(spacing)} mm")
        val warnings = mutableListOf<String>()
        if (!adequate) {
            val w = "Anchorage reinforcement insufficient — reduce spacing"
            notes.add(w)
            warnings.add(w)
        }

        return AnchorageZoneResult(
            burstingForce = bursting,
            spallingForce = spalling,
            burstingReinforcement = asBurst,
            spallingReinforcement = asSpall,
            stirrupDiameter = dia,
            stirrupSpacing = spacing,
            stirrupLegs = legs,
            zoneLength = zoneLength,
            isAdequate = adequate,
            notes = notes,
            warnings = warnings
        )
    }

    // ---------------------------------------------------------------------
    // Deflection
    // ---------------------------------------------------------------------

    fun calculateDeflection(input: PostTensionedInput, losses: PTLosses): PTDeflectionResult {
        input.validate()
        val props = sectionProperties(input)
        val ec = params.ec(input.fcu)
        val lMm = input.span * 1000.0
        val i = props.ixx

        val wDead = input.totalDeadLoad()   // kN/m = N/mm
        val wLive = input.liveLoad
        val e = providedEccentricity(input, props)
        val peN = peForce(input, losses)

        val deltaDead = if (ec * i > 0) 5.0 * wDead * lMm.pow(4) / (384.0 * ec * i) else 0.0
        val deltaLive = if (ec * i > 0) 5.0 * wLive * lMm.pow(4) / (384.0 * ec * i) else 0.0
        val deltaPrestress = if (ec * i > 0) 5.0 / 48.0 * peN * e * lMm * lMm / (ec * i) else 0.0 // upward

        val immediate = deltaDead + deltaLive - deltaPrestress
        val longTerm = (deltaDead - deltaPrestress) * (1.0 + params.creepCoefficient) + deltaLive
        val total = max(immediate, longTerm)
        // ECP 203-2025 4-1-3-4-2: total deflection limits for normal structures,
        // measured from the support level, with temperature and the time-dependent deflection
        // from shrinkage and creep taken in:
        //   Eq [4-74]  beams, one-way slabs and two-way slabs   L/250
        //   Eq [4-75]  cantilevers                              L/450
        // Chapter 5 prints no L/250: its deflection clause 5-2-3-3 refers the
        // limits to the clause it prints as (4-1-3-2), and that number does not resolve on its own
        // in chapter 4 - clause 4-1-3-2 carries it on sections under combined flexure and axial
        // compression, and the same number carries it on the increase of deflection with time. Cite
        // the page with the number.
        val isCantilever = input.supportType == PTSupportType.Cantilever
        val allowable = if (isCantilever) lMm / 450.0 else lMm / 250.0

        val notes = mutableListOf<String>()
        notes.add("δ_dead = ${"%.2f".format(deltaDead)} mm")
        notes.add("δ_live = ${"%.2f".format(deltaLive)} mm")
        notes.add("δ_prestress (upward) = ${"%.2f".format(-deltaPrestress)} mm")
        notes.add("δ_long-term = ${"%.2f".format(longTerm)} mm")
        val limitLabel = if (isCantilever) "L/450 (Eq. 4-75)" else "L/250 (Eq. 4-74)"
        notes.add("Allowable = $limitLabel = ${"%.2f".format(allowable)} mm — ECP 203 4-1-3-4-2")
        val warnings = mutableListOf<String>()
        if (total > allowable) {
            val w = "Deflection exceeds $limitLabel — increase depth or prestress"
            notes.add(w)
            warnings.add(w)
        }

        return PTDeflectionResult(
            deadLoadDeflection = deltaDead,
            liveLoadDeflection = deltaLive,
            prestressDeflection = -deltaPrestress,
            totalImmediateDeflection = immediate,
            longTermDeflection = longTerm,
            totalDeflection = total,
            allowableDeflection = allowable,
            isSafe = total <= allowable,
            preCamber = deltaPrestress,
            notes = notes,
            warnings = warnings
        )
    }

    // ---------------------------------------------------------------------
    // Quantities
    // ---------------------------------------------------------------------

    fun quantities(input: PostTensionedInput, losses: PTLosses): PTQuantityEstimate {
        val props = sectionProperties(input)
        val lMm = input.span * 1000.0
        val lM = input.span
        val aps = input.tendonTotalArea()

        val concreteVolume = props.area * lMm / 1e9 // m³

        // Mild steel: 0.4% of concrete area + stirrups ~ 15 kg/m
        val longitudinalSteel = 0.004 * props.area * lMm / 1e9 * DENSITY_STEEL
        val stirrupSteel = 15.0 * lM
        val rebarWeight = longitudinalSteel + stirrupSteel

        val tendonWeight = aps * lMm / 1e9 * DENSITY_STEEL
        // One corrugated duct per tendon.
        val ductWeight = 1.2 * lM * input.numTendons
        val anchorageWeight = 2.0 * input.numTendons
        val ductArea = PI * DUCT_DIAMETER * DUCT_DIAMETER / 4.0
        val groutVolume = ductArea * lMm / 1e9 * input.numTendons
        val perimeter = 2.0 * (input.width + input.depth) / 1000.0
        val formworkArea = perimeter * lM

        val laborHours = 0.5 * concreteVolume * 8.0 + 0.1 * lM

        val costConcrete = concreteVolume * 1200.0
        val costSteel = rebarWeight * 18.0
        val costTendon = tendonWeight * 60.0
        val costDuct = ductWeight * 25.0
        val costAnchorage = anchorageWeight * 350.0
        val costGrout = groutVolume * 800.0
        val costFormwork = formworkArea * 150.0
        val totalCost = costConcrete + costSteel + costTendon + costDuct + costAnchorage + costGrout + costFormwork

        return PTQuantityEstimate(
            concreteVolume = concreteVolume,
            rebarWeight = rebarWeight,
            ptTendonWeight = tendonWeight,
            ductWeight = ductWeight,
            anchorageWeight = anchorageWeight,
            groutVolume = groutVolume,
            formworkArea = formworkArea,
            laborHours = laborHours,
            totalCost = totalCost
        )
    }

    // ---------------------------------------------------------------------
    // Full design
    // ---------------------------------------------------------------------

    fun design(input: PostTensionedInput): PostTensionedResult {
        input.validate()
        // Adopt the tendon count required by the design (the input value is a starting guess).
        // Iterate because losses (elastic shortening) depend on the provided tendon area.
        var designInput = input
        var prestress = calculateRequiredPrestress(designInput)
        var converged = false
        for (iteration in 0 until 6) {
            if (prestress.numTendons == designInput.numTendons) {
                converged = true
                break
            }
            designInput = designInput.copy(numTendons = prestress.numTendons)
            prestress = calculateRequiredPrestress(designInput)
        }
        // Ultimate flexure is a sizing condition the required-force route does not
        // consult: requiredEffectiveForceAtEccentricity sizes the force off the
        // service tension allowable, and a section sized that way can still come out
        // with phi Mn below Mu. Raise the count until the ultimate check passes.
        // The only stopping condition is the section itself: once one more tendon
        // fails the transfer check, no higher count can help, because transfer
        // tension rises with the tendon count. That is a physical limit, not a cap.
        var losses = calculateLosses(designInput)
        var ultimate = checkUltimateStrength(designInput, losses)
        var flexureRaised = false
        var flexureRefusal: String? = null
        while (!ultimate.isFlexureSafe) {
            val nextInput = designInput.copy(numTendons = designInput.numTendons + 1)
            val nextLosses = calculateLosses(nextInput)
            val nextStress = checkStresses(nextInput, nextLosses)
            if (!nextStress.isTransferSafe) {
                flexureRefusal = "Flexure is not satisfied: phi Mn " +
                    "${"%.1f".format(ultimate.flexuralCapacity)} kN.m is below Mu " +
                    "${"%.1f".format(ultimate.requiredMoment)} kN.m at ${designInput.numTendons} tendons, and the " +
                    "section cannot take another - ${nextInput.numTendons} tendons put the transfer top tension at " +
                    "${"%.2f".format(nextStress.transferTopTension)} MPa against the " +
                    "${"%.2f".format(nextStress.allowableTransferTens)} MPa transfer limit"
                break
            }
            designInput = nextInput
            losses = nextLosses
            ultimate = checkUltimateStrength(designInput, losses)
            prestress = calculateRequiredPrestress(designInput)
            flexureRaised = true
        }
        val stressCheck = checkStresses(designInput, losses)
        val anchorage = designAnchorageZone(designInput, prestress.jackingForce)
        val deflection = calculateDeflection(designInput, losses)
        val quantity = quantities(designInput, losses)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        if (!converged) warnings.add("Tendon count did not converge within 6 iterations")
        if (flexureRaised) {
            codeNotes.add(
                "Tendon count raised to ${designInput.numTendons} so phi Mn " +
                    "${"%.1f".format(ultimate.flexuralCapacity)} kN.m reaches Mu " +
                    "${"%.1f".format(ultimate.requiredMoment)} kN.m"
            )
        }
        if (flexureRefusal != null) warnings.add(flexureRefusal!!)
        if (!prestress.isAdequate) warnings.add("Provided prestress is less than required")
        if (losses.totalPercent > 25.0) warnings.add("Prestress losses (${"%.1f".format(losses.totalPercent)}%) exceed 25%")
        if (input.cover < input.exposureClass.minCover) {
            warnings.add(
                "Provided cover ${"%.0f".format(input.cover)} mm is below the ${input.exposureClass.displayName} exposure minimum of ${"%.0f".format(input.exposureClass.minCover)} mm"
            )
        }
        if (input.fcu < input.exposureClass.minFcu) {
            warnings.add(
                "Concrete strength ${"%.1f".format(input.fcu)} MPa is below the ${input.exposureClass.displayName} exposure minimum of ${"%.1f".format(input.exposureClass.minFcu)} MPa"
            )
        }
        // Each check reports its own warnings on its own result; nothing here reads note text.
        warnings.addAll(stressCheck.warnings)
        warnings.addAll(ultimate.warnings)
        warnings.addAll(deflection.warnings)
        warnings.addAll(anchorage.warnings)

        val strengthName = if (params.code == DesignCode.ECP) "fcu" else "f'c"
        val transferName = if (params.code == DesignCode.ECP) "fci" else "f'ci"
        codeNotes.add("${params.code.version}: Post-tensioned design")
        codeNotes.add("Jacking stress ≤ min(${params.jackingFpkRatio} fpk, ${params.jackingFp01kRatio} fp01k)")
        codeNotes.add("Transfer limits: fc ≤ ${params.transferCompRatio} $transferName, ft ≤ ${params.transferTensionFactor}√$transferName")
        val tensionMember =
            if (isFlatSlab(designInput.elementType)) "flat slab, k = 0.75"
            else "k = 1.00; the page has no flat-slab member type"
        codeNotes.add("Service limits: fc ≤ ${params.serviceCompRatio} $strengthName, ft ≤ ${serviceTensionFactor(designInput)}√$strengthName ($tensionMember)")

        InputGuard.finite("effectiveForce", losses.effectiveForce)
        InputGuard.finite("flexuralCapacity", ultimate.flexuralCapacity)
        InputGuard.finite("totalDeflection", deflection.totalDeflection)

        // assessedChecksPassed, not overallSafe: an unassessed torsion check is reported through
        // PostTensionedResult.assessment as INCOMPLETE and must not read as a failure here.
        val isSafe = prestress.isAdequate && stressCheck.overallSafe &&
            ultimate.assessedChecksPassed && deflection.isSafe && anchorage.isAdequate

        return PostTensionedResult(
            input = designInput,
            prestressDesign = prestress,
            losses = losses,
            stressCheck = stressCheck,
            ultimateStrength = ultimate,
            anchorageZone = anchorage,
            deflection = deflection,
            isSafe = isSafe,
            warnings = warnings.distinct(),
            codeNotes = codeNotes,
            quantity = quantity
        )
    }

    // ---------------------------------------------------------------------
    // Minimum prestress
    // ---------------------------------------------------------------------

    fun minimumPrestress(input: PostTensionedInput): Double {
        val props = sectionProperties(input)
        // ECP 203-2025 5-3-3-3-2: the average of the prestressing forces in each
        // direction of the slab, at any section normal to one tendon or tendon group and after the
        // total losses, is not less than 0.90 N/mm2 on the slab section. The clause is the slab
        // clause; the same floor is reported for every member, which is the conservative side for
        // the members it does not cover.
        return params.minAveragePrestress * props.area / 1000.0 // kN
    }
}

/** معاملات ECP 203-2025 — جدول (5-1) الإجهادات المسموح بها في الخرسانة (مطبوع 5-6)
 * وجدول (5-2) الإجهادات المسموح بها في صلب سبق الإجهاد (مطبوع 5-7).
 * transferCompRatio 0.48 fcui (جدول 5-1 بند 3-أ؛ 0.55 عند الأطراف بسيطة الارتكاز غير مميَّزة — تحفظاً).
 * transferTensionFactor 0.22 √fcui (بند 3-ج؛ 0.44 عند الأطراف بسيطة الارتكاز).
 * serviceCompRatio 0.40 fcu (بند 4-ب: سبق الإجهاد + جميع الأحمال المميزة؛ 0.35 للأحمال الدائمة فقط).
 * serviceTensionFactor 0.60 = k·fctr/√fcu مع k = 1.00، وserviceTensionFactorSlab 0.45 = نفس
 * المعادلة مع k = 0.75 للبلاطات المسطحة — جدول (5-1) بند 5 وملاحظته،
 * وfctr = 0.6√fcu (معادلة 4-71-b) — بند 5-ب حالة القطاع غير المشرخ.
 * القائمة الحالية لا تحتوي نوع بلاطة مسطحة، فكل الأنواع تأخذ k = 1.00 اليوم.
 * jackingFpkRatio 0.75 fpu (جدول 5-2 صف 1؛ قيمة 0.80 للكباري والمنشآت الخاصة فقط مع مراقبة جودة عالية).
 * jackingFp01kRatio 0.90 fpy (جدول 5-2 صف 1: الأقل من 0.9 fpy أو 0.75 fpu). */
val ECP_PT_PARAMS = PTCodeParams(
    code = DesignCode.ECP,
    gammaC = 1.5,
    transferCompRatio = 0.48,
    transferTensionFactor = 0.22,
    serviceCompRatio = 0.40,
    serviceTensionFactor = 0.60,
    serviceTensionFactorSlab = 0.45,
    jackingFpkRatio = 0.75,
    jackingFp01kRatio = 0.90,
    relaxationPercent = 2.5,
    shrinkageStrain = 0.0003,
    creepCoefficient = 2.0,
    flexurePhi = 0.90,
    // No strength-reduction factor for ECP shear: gamma_c sits inside every sqrt(fcu/gamma_c) term and the
    // demand is already factored, so a phi here would count the safety twice. Kept at 1.0 so it cannot be
    // read as a live 0.75 by the next caller.
    shearPhi = 1.0,
    deadFactor = 1.40,
    liveFactor = 1.60,
    cylinderFactor = 0.80,
    ecFactor = 4400.0,
    shearStrengthDivisor = 1.5,
    shearConcreteCoeff = 0.24,
    minStirrupRatio = 0.0015,
    minAveragePrestress = 0.90,
    strengthAtTransferRatio = 0.80,
    flexureBlockCoeff = 0.447 // 0.67 fcu / γc (γc = 1.5)
)

/** معاملات ACI 318-19 */
val ACI_PT_PARAMS = PTCodeParams(
    code = DesignCode.ACI,
    gammaC = 0.90,
    transferCompRatio = 0.60,
    transferTensionFactor = 0.25,
    serviceCompRatio = 0.45,
    serviceTensionFactor = 0.25,
    jackingFpkRatio = 0.80,
    jackingFp01kRatio = 0.94,
    relaxationPercent = 2.5,
    shrinkageStrain = 0.0003,
    creepCoefficient = 2.0,
    flexurePhi = 0.90,
    shearPhi = 0.75,
    deadFactor = 1.20,
    liveFactor = 1.60,
    cylinderFactor = 0.80,
    ecFactor = 4700.0,
    shearStrengthDivisor = 1.25, // fcu / 1.25 = 0.80 fcu = f'c
    shearConcreteCoeff = 0.17,
    minStirrupRatio = 0.00062,
    strengthAtTransferRatio = 0.60, // f'ci ≈ 0.75 f'c = 0.60 fcu
    flexureBlockCoeff = 0.85
)

/** معاملات SBC 304-2018 (يتبع ACI) */
val SBC_PT_PARAMS = ACI_PT_PARAMS.copy(code = DesignCode.SBC)


/**
 * ECP shear check for a prestressed section: Eq 5-19 for the shear stress demand, Eq 5-21 for the
 * concrete resistance with the two bounds the clause puts on it, and the Q_u d_p/M_u
 * not-greater-than-1 condition that belongs to the same item.
 *
 * Stresses are N/mm2, forces kN, lengths mm. When the gate or the moment condition is not met the
 * resistance fields are NaN, because the clause does not permit the simplified equation for that
 * member and no verdict may be produced from it.
 */
internal data class EcpShearCheck(
    val dpShear: Double,
    val dpTendon: Double,
    val depth: Double,
    val shearDemand: Double,
    val qu: Double,
    val quMax: Double,
    val quAtCap: Double,
    val quOverQuMax: Double,
    val quMaxCapped: Boolean,
    val momentRatio: Double,
    val momentConditionMet: Boolean,
    val qcuRaw: Double,
    val qcuLower: Double,
    val qcuUpper: Double,
    val qcu: Double,
    val vcu: Double,
    val utilization: Double,
    val fpe: Double,
    val fpeOverFpu: Double,
    val gatePrestressForce: Double,
    val gateResistance: Double,
    val gateRatio: Double,
    val gatePass: Boolean,
    val sectionAdequate: Boolean,
    val applicable: Boolean
) {
    val webReinforcementRequired: Boolean get() = applicable && utilization > 1.0
}

internal fun ecpShearCheck(
    fcu: Double,
    gammaC: Double,
    width: Double,
    depth: Double,
    dpTendon: Double,
    shearDemand: Double,
    momentDemand: Double,
    fpe: Double,
    tendonArea: Double,
    fpu: Double,
    flexuralSteelArea: Double,
    fy: Double
): EcpShearCheck {
    val s = sqrt(max(fcu / gammaC, 1e-9))
    // Eq 5-19 defines d_p for this check as the greater of the tendon centroid depth and 0.8 t.
    val dpShear = max(dpTendon, 0.8 * depth)
    val qu = if (width * dpShear > 0.0) shearDemand * 1000.0 / (width * dpShear) else Double.NaN
    val quAtCap = 0.75 * s
    val quMax = minOf(quAtCap, 4.50)
    val momentRatio =
        if (momentDemand > 0.0) shearDemand * 1000.0 * dpShear / (momentDemand * 1e6) else Double.NaN
    val momentConditionMet = !momentRatio.isNaN() && momentRatio <= 1.0
    val qcuLower = 0.16 * s
    val qcuUpper = 0.375 * s
    val qcuRaw = if (momentRatio.isNaN()) Double.NaN else 0.045 * s + 3.6 * momentRatio
    val gatePrestressForce = fpe * tendonArea / 1000.0
    val gateResistance = 0.40 * (flexuralSteelArea * fy + tendonArea * fpu) / 1000.0
    val gatePass = gatePrestressForce > gateResistance
    val applicable = gatePass && momentConditionMet
    val qcu = if (applicable) qcuRaw.coerceIn(qcuLower, qcuUpper) else Double.NaN
    val vcu = if (applicable) qcu * width * dpShear / 1000.0 else Double.NaN
    val utilization = if (applicable && qcu > 0.0) qu / qcu else Double.NaN
    return EcpShearCheck(
        dpShear = dpShear,
        dpTendon = dpTendon,
        depth = depth,
        shearDemand = shearDemand,
        qu = qu,
        quMax = quMax,
        quAtCap = quAtCap,
        quOverQuMax = if (quMax > 0.0) qu / quMax else Double.NaN,
        quMaxCapped = quAtCap > 4.50,
        momentRatio = momentRatio,
        momentConditionMet = momentConditionMet,
        qcuRaw = qcuRaw,
        qcuLower = qcuLower,
        qcuUpper = qcuUpper,
        qcu = qcu,
        vcu = vcu,
        utilization = utilization,
        fpe = fpe,
        fpeOverFpu = if (fpu > 0.0) fpe / fpu else Double.NaN,
        gatePrestressForce = gatePrestressForce,
        gateResistance = gateResistance,
        gateRatio = if (gateResistance > 0.0) gatePrestressForce / gateResistance else Double.NaN,
        gatePass = gatePass,
        sectionAdequate = !qu.isNaN() && qu <= quMax,
        applicable = applicable
    )
}

/**
 * The three outcomes the ECP shear route can produce. isShearSafe stays false for everything except
 * SAFE, so a reader that only knows the boolean can never mistake a requirement or a failed section
 * for a pass.
 */
enum class EcpShearVerdict {
    SAFE,
    WEB_REINFORCEMENT_REQUIRED,
    SECTION_INADEQUATE
}

/**
 * The verdict for the ECP shear route. A section over q*u,max is inadequate whatever the web
 * reinforcement, so that outcome is decided first. Null means the clause produced no verdict: either
 * this is not the ECP lane, or the gate and the moment condition did not both hold, and in that case
 * the note names the inputs the uncracked route needs instead of inventing a verdict.
 */
internal fun ecpShearVerdict(c: EcpShearCheck): EcpShearVerdict? = when {
    !c.sectionAdequate -> EcpShearVerdict.SECTION_INADEQUATE
    !c.applicable -> null
    c.utilization > 1.0 -> EcpShearVerdict.WEB_REINFORCEMENT_REQUIRED
    else -> EcpShearVerdict.SAFE
}

/**
 * One sentence for the shear row, built where the numbers already exist so that no reader has to
 * recompute anything. It says which case governed, and in the web-reinforcement case what is missing.
 */
internal fun ecpShearVerdictReason(c: EcpShearCheck): String = when {
    !c.sectionAdequate ->
        "qu = ${"%.3f".format(c.qu)} N/mm2 exceeds q*u,max = ${"%.3f".format(c.quMax)} N/mm2: the section is inadequate whatever the web reinforcement"
    !c.applicable && !c.gatePass ->
        "the Eq 5-21 gate is not met: fpe Ap = ${"%.1f".format(c.gatePrestressForce)} kN against 0.40 (As fy + Ap fpu) = ${"%.1f".format(c.gateResistance)} kN, so the clause requires the uncracked expressions"
    !c.applicable ->
        "Qu dp/Mu = ${"%.3f".format(c.momentRatio)} exceeds 1.0, so the clause requires the uncracked expressions"
    c.utilization > 1.0 ->
        "qu/qcu = ${"%.2f".format(c.utilization)}: web reinforcement required, and qsu needs f_pcc, qd, qi, Mcr, the tendon slope beta and gammaps, which this page does not take"
    else ->
        "qu/qcu = ${"%.2f".format(c.utilization)}: concrete alone carries the shear"
}

internal data class EcpShearNotes(val notes: List<String>, val warnings: List<String>)

internal fun ecpShearNotes(c: EcpShearCheck): EcpShearNotes {
    val out = mutableListOf<String>()
    val warn = mutableListOf<String>()
    fun info(s: String) { out.add(s) }
    fun warnIt(s: String) { info(s); warn.add(s) }
    val uncracked = "f_pcc, qd, qi, Mcr, the tendon slope beta and gammaps"
    if (c.gatePass) {
        info("Eq 5-21 gate: fpe = ${"%.1f".format(c.fpe)} MPa, fpe/fpu = ${"%.3f".format(c.fpeOverFpu)} > 0.40 - satisfied")
        info("Gate forces: fpe Ap = ${"%.1f".format(c.gatePrestressForce)} kN > 0.40 (As fy + Ap fpu) = ${"%.1f".format(c.gateResistance)} kN, ratio ${"%.2f".format(c.gateRatio)} (As = 0, tendon-only section)")
    } else {
        warnIt("Eq 5-21 gate: fpe Ap = ${"%.1f".format(c.gatePrestressForce)} kN <= 0.40 (As fy + Ap fpu) = ${"%.1f".format(c.gateResistance)} kN, fpe/fpu = ${"%.3f".format(c.fpeOverFpu)}. The clause does not permit this equation for this member; it requires the uncracked expressions, which need $uncracked. These are not inputs of this page.")
    }
    if (c.dpShear > c.dpTendon + 1e-9) {
        info("dp = ${"%.1f".format(c.dpShear)} mm for shear (0.8 t floor; tendon centroid at ${"%.1f".format(c.dpTendon)} mm)")
    } else {
        info("dp = ${"%.1f".format(c.dpShear)} mm for shear (tendon centroid ${"%.1f".format(c.dpTendon)} mm governs over 0.8 t = ${"%.1f".format(0.8 * c.depth)} mm)")
    }
    val capText = if (c.quMaxCapped) "4.50 cap governs" else "4.50 cap not reached"
    val quText = if (c.sectionAdequate) "OK" else "EXCEEDS"
    info("qu = ${"%.3f".format(c.qu)} N/mm2, q*u,max = ${"%.3f".format(c.quMax)} N/mm2 (0.75 sqrt(fcu/gammac) = ${"%.3f".format(c.quAtCap)}, $capText) - qu/q*u,max = ${"%.3f".format(c.quOverQuMax)} $quText")
    if (c.momentConditionMet) {
        info("Qu dp/Mu = ${"%.3f".format(c.momentRatio)} <= 1.0 - Eq 5-21 condition satisfied")
    } else {
        warnIt("Qu dp/Mu = ${"%.3f".format(c.momentRatio)} > 1.0: the equation's stated condition is not met. The clause requires the uncracked expressions, which need $uncracked. These are not inputs of this page.")
    }
    if (c.applicable) {
        val boundText = when {
            c.qcuRaw < c.qcuLower -> "; lower bound 0.16 sqrt(fcu/gammac) = ${"%.3f".format(c.qcuLower)} N/mm2 governs"
            c.qcuRaw > c.qcuUpper -> "; upper bound 0.375 sqrt(fcu/gammac) = ${"%.3f".format(c.qcuUpper)} N/mm2 governs"
            else -> "; neither bound reached"
        }
        info("qcu = 0.045 sqrt(fcu/gammac) + 3.6 Qu dp/Mu = ${"%.3f".format(c.qcuRaw)} N/mm2$boundText")
        info("qcu = ${"%.3f".format(c.qcu)} N/mm2, Vcu = qcu b dp = ${"%.1f".format(c.vcu)} kN vs Qu = ${"%.1f".format(c.shearDemand)} kN, qu/qcu = ${"%.2f".format(c.utilization)}")
        if (c.utilization > 1.0) {
            warnIt("qu/qcu = ${"%.2f".format(c.utilization)} - web reinforcement required; its contribution qsu = qu - qcu(cracked) needs $uncracked, which this page does not take as inputs")
        } else {
            info("qu/qcu = ${"%.2f".format(c.utilization)} - concrete alone carries the shear; no web reinforcement required by this clause")
        }
    }
    if (!c.sectionAdequate) {
        warnIt("qu = ${"%.3f".format(c.qu)} N/mm2 exceeds q*u,max = ${"%.3f".format(c.quMax)} N/mm2: the section is inadequate whatever the web reinforcement - increase the depth or the web width")
    }
    return EcpShearNotes(out, warn)
}
