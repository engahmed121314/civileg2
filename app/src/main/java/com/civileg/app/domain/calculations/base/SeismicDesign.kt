package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode

/**
 * واجهة موحدة للتصميم الزلزالي حسب أي كود إنشائي
 * تغطي: حساب قوة القص الأساسية، طيف الاستجابة، وتوزيع القوى على الأدوار
 */
interface SeismicDesign {
    
    /**
     * حساب قوة القص الأساسية للمبنى
     * @param buildingHeight m - ارتفاع المنشأ من منسوب الأساس (يُستخدم لحساب الدور الذاتي T1).
     *        إلزامي وموجب؛ لا يُقدَّر من الوزن.
     */
    fun calculateBaseShear(
        totalWeight: Double,              // kN - الوزن الكلي للمبنى
        seismicZone: SeismicZone,
        soilType: SoilType,
        importanceFactor: Double,         // I
        responseModificationFactor: Double, // R
        buildingHeight: Double            // m - ارتفاع المنشأ (موجب إلزاماً)
    ): SeismicBaseShearResult

    /**
     * حساب طيف الاستجابة للعناصر
     * @param period ثانية - الدور الذاتي
     * @param dampingRatio نسبة التخميد (0.05 = 5%)
     * @param soilType نوع التربة (افتراضي C)
     * @param peakGroundAcceleration ag (g) - تسارع الذروة الأرضي (0 = افتراضي حسب الكود)
     * @param importanceFactor I - معامل الأهمية (افتراضي 1.0)
     */
    fun getResponseSpectrum(
        period: Double,
        dampingRatio: Double,
        soilType: SoilType = SoilType.C,
        peakGroundAcceleration: Double = 0.0,
        importanceFactor: Double = 1.0
    ): SpectrumValue

    /**
     * توزيع قوى الزلزال على الأدوار
     */
    fun distributeSeismicForces(
        baseShear: Double,
        floorWeights: List<Double>,       // kN - وزن كل دور
        floorHeights: List<Double>,       // m - ارتفاع كل دور من الأساس
        /**
         * Fundamental period T1 (s) when the caller has it. The vertical-distribution exponent k is a function of T,
         * so a distribution computed without it states the period range it assumed instead of asserting k = 1.0.
         */
        fundamentalPeriod: Double? = null
    ): List<SeismicForceDistribution>

    // معلومات الكود
    fun getCodeName(): DesignCode
    fun getSeismicZones(): List<SeismicZone>
    fun getZoneFactors(): Map<SeismicZone, Double>
    fun getSoilFactors(): Map<SoilType, Double>
}

data class SeismicBaseShearResult(
    val baseShear: Double,                // kN
    val zoneFactor: Double,               // Z
    val soilFactor: Double,               // S
    val importanceFactor: Double,         // I
    val responseModification: Double,     // R
    val calculationFormula: String,
    val codeReference: String,
    val warnings: List<String> = emptyList(),
    // ── Story-drift estimate (equivalent SDOF spectral-displacement method) ──
    val fundamentalPeriod: Double = 0.0,  // s
    val roofDisplacement: Double = 0.0,   // mm (design/inelastic)
    /**
     * The roof displacement from the ELASTIC horizontal spectrum of 8-4-2-2, mm. ECP 201 clause 8-7-4 says ds may
     * not exceed the displacement computed with that spectrum, so this is the upper bound the chain is capped at.
     */
    val roofElasticDisplacementMm: Double = 0.0,
    /** ds at the roof from Eq. 8-25, 0.7 R dc, mm: before the elastic-spectrum upper bound is applied. */
    val designRoofDisplacementMm: Double = 0.0,
    /** The storey drifts of 8-7-4, one row per storey; empty where the storey levels were not supplied. */
    val storeyDrifts: List<StoreyDriftRow> = emptyList(),
    /**
     * mm: the drift at the governing storey, the one with the largest drift/limit ratio. Not the largest drift
     * in the building - it is reported with [allowableDrift] from the same storey, so the two can be compared.
     */
    val maxStoryDrift: Double = 0.0,
    /** mm: the limit at that same governing storey. */
    val allowableDrift: Double = 0.0,
    /** The drift at the governing storey as a fraction of its height, drv/h. */
    val driftRatio: Double = 0.0,
    /**
     * Never true until a drift was actually computed and compared with a limit: false is the "no verdict" value,
     * because a pass flag nothing earned reads as a pass to every consumer. See [driftAssessed].
     */
    val driftIsSafe: Boolean = false,
    /**
     * English twin of [warnings], index-parallel: the app's warning text is Arabic, and by the time a warning is a
     * String the English original is gone, so an export cannot force it at the boundary. Empty when the page has no
     * warnings, null on a row saved before the field existed (see exportWarnings).
     */
    val warningsEn: List<String>? = emptyList(),
    /**
     * Warnings that change the base shear or forbid the system: printed next to the base shear, not in the notes card
     * at the foot of the page. [governingWarningsEn] is its English twin, index-parallel.
     */
    val governingWarnings: List<String> = emptyList(),
    val governingWarningsEn: List<String>? = emptyList(),
    /** Warnings that change the drift verdict: printed with the drift card. [driftWarningsEn] is its twin. */
    val driftWarnings: List<String> = emptyList(),
    val driftWarningsEn: List<String>? = emptyList()
) {
    /**
     * True only when the engine computed a drift and had a limit to compare it with. [driftIsSafe] defaults to
     * false, the "no verdict" value, so on its own it cannot tell "drift passed" from "drift was never computed".
     * The screen uses the same signal.
     */
    val driftAssessed: Boolean get() = maxStoryDrift > 0.0 && allowableDrift > 0.0
}

data class SpectrumValue(
    val spectralAcceleration: Double,     // g أو m/s²
    val period: Double,
    val dampingRatio: Double,
    val description: String
)

/**
 * One storey of the ECP 201-2012 8-7-4 displacement chain: the design displacement dc at its top, the design
 * displacement ds = 0.7 R dc there, and the drift dr between that level and the one under it.
 */
data class StoreyDriftRow(
    /** 1-based storey number, counted from the foundation. */
    val storey: Int,
    /** Height of this storey's floor level above the base, m. */
    val levelHeightM: Double,
    /** Height of this storey itself, m: the level minus the level under it. */
    val storeyHeightM: Double,
    /** dc at this level: the design-spectrum displacement, mm. */
    val dcMm: Double,
    /** ds at this level: 0.7 R dc, capped at the elastic-spectrum displacement, mm. */
    val dsMm: Double,
    /** dr for this storey: ds at this level minus ds at the level under it, mm. */
    val drMm: Double,
    /** Vtot: the shear in this storey from the force distribution the page used, kN. */
    val shearKn: Double = 0.0,
    /** Ptot: the total weight at and above this storey's level, kN (8-8-2-2). */
    val weightAboveKn: Double = 0.0,
    /**
     * theta of Eq. 8-29: Ptot dr / (Vtot h). Null when the stability pass could not run, so no reader can print
     * 0.000 and read it as "no P-Delta effect" on a storey nothing checked.
     */
    val theta: Double? = null,
    /** nu of Table 8-10, the displacement reduction factor applied to dr for the 8-8-3-2 limits. Null: no limit. */
    val nu: Double? = null,
    /** drv = dr nu: the quantity 8-30 to 8-32 limit against the storey height, mm. Null: no limit was applied. */
    val drvMm: Double? = null,
    /** The limit of the applicable 8-30 / 8-31 / 8-32 case at this storey, mm. Null: no limit was applied. */
    val limitMm: Double? = null,
    /**
     * drv / limit at this storey: above 1.0 the storey is outside the code's limit. Null, never 0.0, when no limit
     * was applied - a zero here would print as a perfect pass on a storey nothing limited.
     */
    val ratio: Double? = null
)

data class SeismicForceDistribution(
    val floorIndex: Int,
    val floorWeight: Double,
    val floorHeight: Double,
    val lateralForce: Double,             // kN
    val storyShear: Double,               // kN - القص التراكمي
    val overturningMoment: Double,        // kN.m
    /** The vertical-distribution exponent used, h^k (12.8.3). 1.0 where the code's own form has no exponent. */
    val exponentK: Double = 1.0,
    /** What the exponent rests on: the period it was taken from, or the period range assumed when none was supplied. */
    val exponentBasis: String = ""
)

enum class SeismicZone(val displayName: String) {
    ZONE_1("Zone 1 - Low"),
    ZONE_2("Zone 2 - Moderate"),
    ZONE_3("Zone 3 - High"),
    ZONE_4("Zone 4 - Very High"),
    ZONE_5("Zone 5A - Very High"),
    ZONE_5B("Zone 5B - Extreme")
}

enum class SoilType(val displayName: String, val description: String) {
    A("Type A", "Hard Rock"),
    B("Type B", "Rock"),
    C("Type C", "Dense Soil"),
    D("Type D", "Medium Soil"),
    E("Type E", "Soft Soil")
}
