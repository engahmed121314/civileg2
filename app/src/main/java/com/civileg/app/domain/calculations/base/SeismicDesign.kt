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
    val maxStoryDrift: Double = 0.0,      // mm (average per storey)
    val allowableDrift: Double = 0.0,     // mm
    val driftRatio: Double = 0.0,         // Δ/h
    val driftIsSafe: Boolean = true,
    /**
     * The ECP 201 spectrum type this result was computed on (the Table 8-3 column), null on the lanes that have no
     * such choice. It rides with the result, so a page or a drawing cannot print a spectrum type the numbers under
     * it were not computed on.
     */
    val spectrumType: SeismicSpectrumType? = null,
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
     * True only when the engine produced a drift estimate. [driftIsSafe] defaults to true, so on its own it
     * cannot tell "drift passed" from "drift was never computed". The screen uses the same signal.
     */
    val driftAssessed: Boolean get() = maxStoryDrift > 0.0 && allowableDrift > 0.0
}

data class SpectrumValue(
    val spectralAcceleration: Double,     // g أو m/s²
    val period: Double,
    val dampingRatio: Double,
    val description: String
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

enum class SeismicZone(val displayName: String, val displayNameAr: String) {
    ZONE_1("Zone 1 - Low", "المنطقة الأولى"),
    ZONE_2("Zone 2 - Moderate", "المنطقة الثانية"),
    ZONE_3("Zone 3 - High", "المنطقة الثالثة"),
    ZONE_4("Zone 4 - Very High", "المنطقة الرابعة"),
    ZONE_5("Zone 5A - Very High", "المنطقة الخامسة (أ)"),
    ZONE_5B("Zone 5B - Extreme", "المنطقة الخامسة (ب)")
}

enum class SoilType(val displayName: String, val description: String) {
    A("Type A", "Hard Rock"),
    B("Type B", "Rock"),
    C("Type C", "Dense Soil"),
    D("Type D", "Medium Soil"),
    E("Type E", "Soft Soil")
}

/**
 * The spectrum type of ECP 201-2012 Figure 8-2 and Table 8-3, which the engineer states for the site (8-4-2-1):
 * Type (1) is the spectrum for all zones of the Republic, Type (2) for the coastal strip within 40 km of the
 * Mediterranean. The two carry different S, TB, TC and TD for the same subsoil class, so a base shear computed on
 * one is not the base shear of the other, and the type is never inferred from a city or a zone.
 */
enum class SeismicSpectrumType(val displayName: String, val displayNameAr: String, val appliesTo: String) {
    TYPE_1("Type 1", "النوع الأول من منحنى طيف التجاوب", "All zones of the Republic"),
    TYPE_2("Type 2", "النوع الثانى من منحنى طيف التجاوب", "Coastal strip within 40 km of the Mediterranean (8-4-2-1)")
}

/**
 * The structural system, and with it the row of ECP 201-2012 Table 8-4 that supplies the correction damping
 * factors of the two ELASTIC spectra: eta corrects the horizontal elastic spectrum Se (Eqs. 8-2 to 8-5) and
 * eta_v the vertical elastic spectrum Sve (Eqs. 8-6 to 8-9). Neither factor belongs to the horizontal DESIGN
 * spectrum Sd (Eqs. 8-11 to 8-14), which carries no damping factor at all, so a base shear is the same whatever
 * this enum says. Reinforced concrete is the default because its eta is 1.00: every result that existed before
 * this parameter is the same result.
 *
 * Table 8-4, read 2026-12-10: welded steel 1.20 / 1.00, riveted or bolted steel 1.05 / 0.75, reinforced concrete
 * 1.00 / 0.70, prestressed concrete 1.05 / 0.75, reinforced masonry walls 0.95 / 0.65.
 */
enum class SeismicStructuralSystem(
    val displayName: String,
    val eta: Double,
    val etaV: Double
) {
    WELDED_STEEL("Steel, welded connections", 1.20, 1.00),
    RIVETED_BOLTED_STEEL("Steel, riveted or bolted connections", 1.05, 0.75),
    REINFORCED_CONCRETE("Reinforced concrete", 1.00, 0.70),
    PRESTRESSED_CONCRETE("Prestressed concrete", 1.05, 0.75),
    REINFORCED_MASONRY_WALLS("Reinforced masonry walls", 0.95, 0.65)
}
