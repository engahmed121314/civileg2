package com.civileg.app.domain.calculations.base.posttensioned

import com.civileg.app.domain.entities.DesignCode

/**
 * واجهة تصميم العناصر مسبقة الإجهاد (Post-Tensioned) وفق ECP 203 / ACI 318 / SBC 304.
 *
 * الوحدات: الأبعاد بالمليمتر، الأحمال kN/m، العزوم kN.m، القوى kN، الإجهادات MPa
 * ما لم يُذكر غير ذلك.
 */
interface PostTensionedDesign {

    fun designPostTensioned(input: PostTensionedInput): PostTensionedResult

    fun calculateLosses(input: PostTensionedInput): PTLosses

    fun calculateRequiredPrestress(input: PostTensionedInput): PrestressDesign

    fun checkStresses(input: PostTensionedInput, losses: PTLosses): StressCheckResult

    fun checkUltimateStrength(input: PostTensionedInput, losses: PTLosses): UltimateStrengthResult

    fun designAnchorageZone(input: PostTensionedInput, jackingForce: Double): AnchorageZoneResult

    fun getMinimumPrestress(input: PostTensionedInput): Double

    fun calculateDeflection(input: PostTensionedInput, losses: PTLosses): PTDeflectionResult
}

/**
 * مدخلات تصميم عنصر مسبق الإجهاد.
 */
data class PostTensionedInput(
    val elementType: PostTensionedElementType = PostTensionedElementType.Beam,
    val span: Double,                    // m
    val width: Double,                   // mm
    val depth: Double,                   // mm
    val flangeWidth: Double = 0.0,       // mm (for T/L sections)
    val flangeThickness: Double = 0.0,   // mm
    val fcu: Double,                     // MPa (cube strength)
    val fy: Double,                      // MPa (mild rebar)
    val fpk: Double,                     // MPa (tendon ultimate)
    val fp01k: Double,                   // MPa (tendon 0.1% proof)
    val tendonType: PTTendonType = PTTendonType.Strand_7Wire_12_7mm,
    val numTendons: Int = 1,
    val tendonArea: Double = 98.7,       // mm² per tendon
    val deadLoad: Double,                // kN/m (superimposed dead, excluding self-weight)
    val liveLoad: Double,                // kN/m
    val supportType: PTSupportType = PTSupportType.SimplySupported,
    val cover: Double = 40.0,            // mm
    val designCode: DesignCode = DesignCode.ECP,
    val exposureClass: PTExposureClass = PTExposureClass.Moderate,
    val fireRating: Int = 0,             // minutes (0 = no requirement)
    val isContinuous: Boolean = false,
    val leftSpan: Double = 0.0,          // m (for continuous)
    val rightSpan: Double = 0.0,         // m
    val leftSupportWidth: Double = 300.0, // mm
    val rightSupportWidth: Double = 300.0, // mm
    val frictionCoefficient: Double = 0.2,
    val wobbleCoefficient: Double = 0.003, // 1/m
    val anchorageSlip: Double = 6.0,       // mm
    val relaxationClass: Int = 2           // 1 = normal, 2 = low relaxation
) {
    fun effectiveDepth(): Double = depth - cover - 20.0

    /**
     * الوزن الذاتي مع احتساب شفة T/L إن وجدت.
     * العرض الكلي للشفة لا يقل عن عرض الويب، والسماكة محدودة بالعمق.
     */
    fun selfWeight(): Double {
        val bf = if (flangeWidth > width) flangeWidth else width
        val hf = if (bf > width) flangeThickness.coerceIn(0.0, depth) else 0.0
        val area = width * depth + (bf - width) * hf
        return area * 25.0 / 1e6 // kN/m
    }

    fun totalDeadLoad(): Double = deadLoad + selfWeight()

    fun tendonTotalArea(): Double = numTendons * tendonArea

    fun validate() {
        require(span > 0) { "Span must be positive / يجب أن يكون البحر موجباً" }
        require(width > 0) { "Width must be positive / يجب أن يكون العرض موجباً" }
        require(depth > 0) { "Depth must be positive / يجب أن يكون العمق موجباً" }
        require(fcu > 0) { "fcu must be positive / يجب أن تكون مقاومة الخرسانة موجبة" }
        require(fy > 0) { "fy must be positive / يجب أن تكون مقاومة الحديد موجبة" }
        require(fpk > 0) { "fpk must be positive / يجب أن تكون مقاومة الكابل موجبة" }
        require(fp01k > 0) { "fp01k must be positive / يجب أن تكون مقاومة الكابل 0.1% موجبة" }
        require(fp01k <= fpk) { "fp01k must not exceed fpk / fp01k يجب ألا يتجاوز fpk" }
        require(tendonArea > 0) { "tendonArea must be positive / مساحة الكابل يجب أن تكون موجبة" }
        require(numTendons > 0) { "numTendons must be positive / عدد الكابلات يجب أن يكون موجباً" }
        require(deadLoad >= 0) { "deadLoad must be non-negative / الحمل الميت يجب أن يكون غير سالب" }
        require(liveLoad >= 0) { "liveLoad must be non-negative / الحمل الحي يجب أن يكون غير سالب" }
        require(cover >= 0) { "cover must be non-negative / الغطاء يجب أن يكون غير سالب" }
        require(cover < depth) { "cover must be less than depth / الغطاء يجب أن يقل عن العمق" }
        require(flangeWidth >= 0 && flangeThickness >= 0) {
            "flange dimensions must be non-negative / أبعاد الشفة يجب أن تكون غير سالبة"
        }
        require(frictionCoefficient >= 0 && wobbleCoefficient >= 0 && anchorageSlip >= 0) {
            "prestress loss parameters must be non-negative / معاملات الفقد يجب أن تكون غير سالبة"
        }
        require(leftSpan >= 0 && rightSpan >= 0) {
            "adjacent spans must be non-negative / البحور المجاورة يجب أن تكون غير سالبة"
        }
        require(leftSupportWidth >= 0 && rightSupportWidth >= 0) {
            "support widths must be non-negative / عروض الاستناد يجب أن تكون غير سالبة"
        }
        require(relaxationClass in 1..2) { "relaxationClass must be 1 or 2 / فئة الاسترخاء يجب أن تكون 1 أو 2" }
        listOf(
            span, width, depth, fcu, fy, fpk, fp01k, tendonArea, deadLoad, liveLoad,
            cover, flangeWidth, flangeThickness, frictionCoefficient, wobbleCoefficient,
            anchorageSlip, leftSpan, rightSpan, leftSupportWidth, rightSupportWidth
        ).forEach {
            require(it.isFinite()) { "Inputs must be finite / المدخلات يجب أن تكون أرقاماً منتهية" }
        }
    }
}

/**
 * أنواع الكابلات (Tendons) — الأسماء تبدأ بـ PT لتجنب التعارض مع TendonType في SlabEntities.
 */
enum class PTTendonType(
    val areaMm2: Double,
    val diameterMm: Double,
    val fpkMpa: Double,
    val fp01kMpa: Double,
    val description: String
) {
    Strand_7Wire_9_5mm(51.6, 9.53, 1860.0, 1610.0, "7-wire strand 9.5mm"),
    Strand_7Wire_11_1mm(74.2, 11.11, 1860.0, 1610.0, "7-wire strand 11.1mm"),
    Strand_7Wire_12_7mm(98.7, 12.7, 1860.0, 1610.0, "7-wire strand 12.7mm"),
    Strand_7Wire_15_2mm(139.4, 15.24, 1860.0, 1610.0, "7-wire strand 15.2mm"),
    Strand_7Wire_18_0mm(199.0, 18.0, 1860.0, 1610.0, "7-wire strand 18.0mm"),
    Wire_5mm(19.6, 5.0, 1770.0, 1540.0, "Single wire 5mm"),
    Wire_7mm(38.5, 7.0, 1770.0, 1540.0, "Single wire 7mm"),
    Bar_25mm(491.0, 25.0, 1030.0, 880.0, "High-strength bar 25mm"),
    Bar_32mm(804.0, 32.0, 1030.0, 880.0, "High-strength bar 32mm");

    companion object {
        fun fromDescription(desc: String): PTTendonType =
            entries.firstOrNull { it.description == desc } ?: Strand_7Wire_12_7mm
    }
}

/**
 * نوع العنصر المسبق الإجهاد.
 */
enum class PostTensionedElementType(val displayName: String) {
    Beam("Beam"),
    Slab("Slab - One Way"),
    SlabTwoWay("Slab - Two Way"),
    BandBeam("Band Beam"),
    TransferBeam("Transfer Beam"),
    Girder("Girder"),
    BridgeGirder("Bridge Girder"),
    TankWall("Tank Wall"),
    SiloWall("Silo Wall")
}

/**
 * نوع الاستناد ومعاملات العزم/القص التقريبية.
 */
enum class PTSupportType(val momentCoeff: Double, val shearCoeff: Double, val displayName: String) {
    SimplySupported(1.0 / 8.0, 1.0 / 2.0, "Simply Supported"),
    FixedFixed(1.0 / 12.0, 1.0 / 2.0, "Fixed-Fixed"),
    FixedHinged(1.0 / 8.0, 5.0 / 8.0, "Fixed-Hinged"),
    Cantilever(1.0 / 2.0, 1.0, "Cantilever"),
    Continuous(1.0 / 10.0, 1.0 / 2.0, "Continuous (interior span)");

    companion object {
        fun fromString(str: String): PTSupportType =
            entries.firstOrNull { it.name.equals(str, ignoreCase = true) } ?: SimplySupported
    }
}

/**
 * فئة التعرض البيئي — تحدد الغطاء الأدنى وعرض الشرخ المسموح.
 */
enum class PTExposureClass(
    val minCover: Double,
    val maxWc: Double,
    val minFcu: Double,
    val maxCrackWidth: Double,
    val displayName: String
) {
    Mild(25.0, 0.65, 20.0, 0.3, "Mild"),
    Moderate(30.0, 0.60, 25.0, 0.2, "Moderate"),
    Severe(40.0, 0.50, 30.0, 0.1, "Severe"),
    VerySevere(50.0, 0.45, 35.0, 0.1, "Very Severe"),
    Extreme(60.0, 0.40, 40.0, 0.1, "Extreme")
}

/**
 * تفصيل فقد الإجهاد (Prestress Losses) — القيم بـ MPa.
 */
data class PTLosses(
    val elasticShortening: Double = 0.0,
    val creep: Double = 0.0,
    val shrinkage: Double = 0.0,
    val steelRelaxation: Double = 0.0,
    val friction: Double = 0.0,
    val anchorageSlip: Double = 0.0,
    val temperature: Double = 0.0,
    val total: Double = 0.0,
    val totalPercent: Double = 0.0,
    val effectiveStress: Double = 0.0,
    val effectiveForce: Double = 0.0
) {
    fun isAcceptable(maxPercent: Double = 25.0): Boolean = totalPercent <= maxPercent
}

/**
 * تصميم الإجهاد المسبق المطلوب.
 */
data class PrestressDesign(
    val requiredForce: Double,           // kN (after losses)
    val jackingForce: Double,            // kN (at jacking)
    val initialStress: Double,           // MPa (at transfer)
    val effectiveStress: Double,         // MPa (after losses)
    val requiredEccentricity: Double,    // mm
    val providedEccentricity: Double,    // mm
    val numTendons: Int,
    val tendonProfile: TendonProfile,
    val isAdequate: Boolean,
    val notes: List<String> = emptyList()
)

/**
 * شكل مسار الكابل.
 */
enum class TendonProfile(val displayName: String) {
    Parabolic("Parabolic (Drape)"),
    Harped("Harped (Two straight segments)"),
    Straight("Straight (Constant eccentricity)"),
    Variable("Variable (Multiple points)")
}

/**
 * نتائج فحص الإجهادات عند النقل والخدمة.
 */
data class StressCheckResult(
    val transferTopCompression: Double = 0.0,
    val transferBottomCompression: Double = 0.0,
    val transferTopTension: Double = 0.0,
    val transferBottomTension: Double = 0.0,
    val serviceTopCompression: Double = 0.0,
    val serviceBottomCompression: Double = 0.0,
    val serviceTopTension: Double = 0.0,
    val serviceBottomTension: Double = 0.0,
    val allowableTransferComp: Double = 0.0,
    val allowableTransferTens: Double = 0.0,
    val allowableServiceComp: Double = 0.0,
    val allowableServiceTens: Double = 0.0,
    val isTransferSafe: Boolean = false,
    val isServiceSafe: Boolean = false,
    val criticalLocation: String = "Midspan",
    val notes: List<String> = emptyList(),
    /** The subset of notes that reports a failed or unmet condition. Filled by the engine that
     *  produced the result so no reader has to classify prose. */
    val warnings: List<PTWarning> = emptyList()
) {
    val overallSafe: Boolean get() = isTransferSafe && isServiceSafe
}

/**
 * Torsion on this page, in the two states the page can reach. The third state is null on
 * [UltimateStrengthResult.torsionVerdict]: this page takes no torsional moment and no closed-stirrup
 * geometry, so the torsion check has no input to run on and nothing was assessed.
 */
enum class TorsionVerdict { ASSESSED_SAFE, ASSESSED_FAILED }

/** The member verdict in the three states the rest of the app uses: a failed check outranks a
 *  missing input, and a missing input is never reported as a pass or as a failure. */
enum class PTAssessment { FAIL, INCOMPLETE, COMPLETE }

/**
 * A warning the design raises, as a value: which condition failed and the numbers it quotes. The
 * sentence is not written here; PTWarningText maps each kind to the resource every surface resolves,
 * so a sheet and a screen cannot word the same warning differently.
 */
enum class PTWarningKind {
    TRANSFER_STRESS,
    SERVICE_STRESS,
    NOT_TENSION_CONTROLLED,
    FLEXURE_INSUFFICIENT,
    SHEAR_INSUFFICIENT,
    ANCHORAGE_INSUFFICIENT,
    DEFLECTION_EXCEEDS,
    TENDON_NOT_CONVERGED,
    PRESTRESS_INSUFFICIENT,
    LOSSES_EXCEED,
    COVER_BELOW_MIN,
    FCU_BELOW_MIN,
    ECP_GATE,
    ECP_MOMENT_RATIO,
    ECP_WEB_REINFORCEMENT,
    ECP_SECTION_INADEQUATE
}

/** A raised warning: its kind, the numbers its sentence prints in placeholder order, and a label for
 *  the two sentences that name an exposure class. */
data class PTWarning(
    val kind: PTWarningKind,
    val numbers: List<Double> = emptyList(),
    val label: String = ""
)

/** Why the member verdict is INCOMPLETE: one value per check left unassessed. The sentence is not
 *  written here; PTAssessmentText maps each value to the resource every surface resolves, so a sheet
 *  and a screen cannot word the same fact differently. */
enum class PTAssessmentReason { TORSION_NOT_ASSESSED, SHEAR_NOT_ASSESSED }

/**
 * The shear row's value, decided here once so the screen and the exported sheet cannot disagree.
 *
 * An unassessed shear prints the reason that names the missing input, never a capacity and never a bare
 * "not assessed": the capacity is NaN on that path, and a NaN printed into a sheet is how an unknown
 * becomes a number. The number, when there is one, is formatted by the caller's own formatter so each
 * surface keeps its house style; what neither surface decides is which of the two it is.
 */
internal fun shearRowIsNumber(ultimate: UltimateStrengthResult): Boolean =
    ultimate.shearAssessed != false && !ultimate.shearCapacity.isNaN()

/**
 * Why the shear row prints a sentence instead of a capacity. The engine decides this once, and both
 * surfaces render that one value: the exported sheet in English, the screen in Arabic. Neither can
 * describe a case the other does not.
 */
enum class PTShearRowKind {
    /** qu exceeds q*u,max: the section is inadequate whatever the web reinforcement. */
    QU_EXCEEDS_QU_MAX,
    /** The Eq 5-21 gate is not met, so the clause requires the uncracked expressions. */
    GATE_NOT_MET,
    /** Qu dp/Mu exceeds 1.0, so the clause requires the uncracked expressions. */
    MOMENT_RATIO_EXCEEDS,
    /** The route ran and needs web reinforcement; qsu's own inputs are not on this page. */
    WEB_REINFORCEMENT_REQUIRED
}

/**
 * The shear row's case and the two numbers its sentence compares. The meaning of [first] and
 * [second] is fixed by [kind]: qu and q*u,max for [PTShearRowKind.QU_EXCEEDS_QU_MAX]; fpe Ap and
 * 0.40 (As fy + Ap fpu) for [PTShearRowKind.GATE_NOT_MET]; Qu dp/Mu for
 * [PTShearRowKind.MOMENT_RATIO_EXCEEDS]; qu/qcu for [PTShearRowKind.WEB_REINFORCEMENT_REQUIRED].
 */
data class PTShearRowReason(
    val kind: PTShearRowKind,
    val first: Double = 0.0,
    val second: Double = 0.0
)

/** The shear row's value: a formatted capacity when the check ran, [reason] when it did not.
 *
 *  [reason] is the sentence the surface has already resolved from
 *  [UltimateStrengthResult.shearRowReason]; the wording lives in the resources, so it is supplied
 *  here rather than written here. Which of the two the row is, number or reason, is decided in this
 *  one function and nowhere else. */
internal fun shearRowValue(
    ultimate: UltimateStrengthResult,
    reason: String,
    format: (Double) -> String
): String = if (shearRowIsNumber(ultimate)) format(ultimate.shearCapacity) else reason

/** The shear row's unit, empty when the row carries a reason instead of a number. */
internal fun shearRowUnit(ultimate: UltimateStrengthResult, unit: String): String =
    if (shearRowIsNumber(ultimate)) unit else ""

/**
 * نتائج فحص المقاومة القصوى.
 */
data class UltimateStrengthResult(
    val flexuralCapacity: Double = 0.0,   // kN.m
    val requiredMoment: Double = 0.0,     // kN.m
    val shearCapacity: Double = 0.0,      // kN
    val requiredShear: Double = 0.0,      // kN
    val torsionCapacity: Double = 0.0,    // kN.m
    val requiredTorsion: Double = 0.0,    // kN.m
    val flexuralUtilization: Double = 0.0,
    val shearUtilization: Double = 0.0,
    val torsionUtilization: Double = 0.0,
    val isFlexureSafe: Boolean = false,
    val isShearSafe: Boolean = false,
    /** Torsion, stated by the engine and never defaulted. Null means not assessed: no torsional
     *  moment and no closed-stirrup geometry are inputs of this page, so there is nothing to run. */
    val torsionVerdict: TorsionVerdict?,
    val requiredStirrups: StirrupDesign? = null,
    val requiredLongitudinal: Double = 0.0, // mm²
    val notes: List<String> = emptyList(),
    /** ECP shear verdict: SAFE, WEB_REINFORCEMENT_REQUIRED or SECTION_INADEQUATE. Null when the lane
     *  does not produce one (ACI and SBC keep their two-value isShearSafe, and the ECP lane returns null
     *  when the simplified route's own conditions were not met). isShearSafe is false for every value
     *  except SAFE. */
    val shearVerdict: EcpShearVerdict? = null,
    /** The shear row's case and numbers as values, so each surface can put the same fact into its
     *  own language. Null when the lane produced no ECP verdict, and on results built outside the
     *  engine; the row then prints the not-assessed sentence. */
    val shearRowReason: PTShearRowReason? = null,
    /** The subset of notes that reports a failed or unmet condition, including the ECP shear
     *  requirement. Filled by the engine so the design summary never classifies prose. */
    val warnings: List<PTWarning> = emptyList(),
    /** TRUE when the shear check actually ran on the lane that produced this result, FALSE when the
     *  lane could not run it, NULL on payloads that predate the field (a saved verdict keeps the
     *  meaning it had). Deliberately not defaulted: a result that does not state it has not
     *  established it, and an unassessed shear must never be read as a pass or as a failure. */
    val shearAssessed: Boolean? = null
) {
    /** Every check that was assessed passed. Torsion counts only when it was assessed, and an
     *  unassessed shear neither passes nor fails this: its utilization is NaN, and a NaN compared
     *  against a limit is false, which would otherwise turn an unknown into a failed check. */
    val assessedChecksPassed: Boolean
        get() = isFlexureSafe && (shearAssessed == false || isShearSafe) &&
            torsionVerdict != TorsionVerdict.ASSESSED_FAILED

    /** True when no part of this section's strength check was left unassessed. */
    val fullyAssessed: Boolean get() = torsionVerdict != null && shearAssessed != false

    /** Both facts at once, kept for a reader that wants one conservative answer: false for an
     *  unassessed check as well as for a failed one. Use [assessedChecksPassed] when the question is
     *  whether anything failed. */
    val overallSafe: Boolean get() = assessedChecksPassed && fullyAssessed
}

/**
 * تصميم الكانات.
 */
data class StirrupDesign(
    val diameter: Double,
    val spacing: Double,
    val legs: Int,
    val requiredArea: Double,
    val providedArea: Double,
    val isAdequate: Boolean
)

/**
 * تصميم منطقة التثبيت (Anchorage Zone).
 */
data class AnchorageZoneResult(
    val burstingForce: Double = 0.0,
    val spallingForce: Double = 0.0,
    val burstingReinforcement: Double = 0.0,
    val spallingReinforcement: Double = 0.0,
    val stirrupDiameter: Double = 0.0,
    val stirrupSpacing: Double = 0.0,
    val stirrupLegs: Int = 2,
    val zoneLength: Double = 0.0,
    val isAdequate: Boolean = false,
    val notes: List<String> = emptyList(),
    /** The subset of notes that reports a failed or unmet condition. Filled by the engine. */
    val warnings: List<PTWarning> = emptyList()
)

/**
 * نتائج فحص الترخيم مع الإجهاد المسبق.
 */
data class PTDeflectionResult(
    val deadLoadDeflection: Double = 0.0,
    val liveLoadDeflection: Double = 0.0,
    val prestressDeflection: Double = 0.0,
    val totalImmediateDeflection: Double = 0.0,
    val longTermDeflection: Double = 0.0,
    val totalDeflection: Double = 0.0,
    val allowableDeflection: Double = 0.0,
    val isSafe: Boolean = false,
    val preCamber: Double = 0.0,
    val notes: List<String> = emptyList(),
    /** The subset of notes that reports a failed or unmet condition. Filled by the engine. */
    val warnings: List<PTWarning> = emptyList()
)

/**
 * النتيجة الكاملة لتصميم عنصر مسبق الإجهاد.
 */
data class PostTensionedResult(
    val input: PostTensionedInput,
    val prestressDesign: PrestressDesign,
    val losses: PTLosses,
    val stressCheck: StressCheckResult,
    val ultimateStrength: UltimateStrengthResult,
    val anchorageZone: AnchorageZoneResult,
    val deflection: PTDeflectionResult,
    /** True when every check the engine actually assessed passed. An unassessed check does not make
     *  this false: [assessment] is the member verdict, and it reports INCOMPLETE for that case. */
    val isSafe: Boolean,
    val warnings: List<PTWarning> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    val quantity: PTQuantityEstimate = PTQuantityEstimate()
) {
    /** The member verdict, computed once here so the screen, the CSV and the PDF cannot disagree. */
    val assessment: PTAssessment
        get() = when {
            !prestressDesign.isAdequate || !stressCheck.overallSafe ||
                !ultimateStrength.assessedChecksPassed || !deflection.isSafe ||
                !anchorageZone.isAdequate -> PTAssessment.FAIL
            !ultimateStrength.fullyAssessed -> PTAssessment.INCOMPLETE
            else -> PTAssessment.COMPLETE
        }

    /** One value per check left unassessed, naming the check and the input it is missing. Empty
     *  unless [assessment] is INCOMPLETE. The wording lives in the resources: see PTAssessmentText. */
    val assessmentReasonKinds: List<PTAssessmentReason>
        get() = if (assessment == PTAssessment.INCOMPLETE) buildList {
            if (ultimateStrength.torsionVerdict == null) add(PTAssessmentReason.TORSION_NOT_ASSESSED)
            if (ultimateStrength.shearAssessed == false) add(PTAssessmentReason.SHEAR_NOT_ASSESSED)
        } else emptyList()
}

/**
 * تقدير الكميات للعناصر مسبقة الإجهاد.
 */
data class PTQuantityEstimate(
    val concreteVolume: Double = 0.0,
    val rebarWeight: Double = 0.0,
    val ptTendonWeight: Double = 0.0,
    val ductWeight: Double = 0.0,
    val anchorageWeight: Double = 0.0,
    val groutVolume: Double = 0.0,
    val formworkArea: Double = 0.0,
    val laborHours: Double = 0.0,
    val totalCost: Double = 0.0
)