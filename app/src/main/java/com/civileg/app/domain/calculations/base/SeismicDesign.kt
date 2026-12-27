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
     * The ECP 201 spectrum type this result was computed on (the Table 8-3 column), null on the lanes that have no
     * such choice. It rides with the result, so a page or a drawing cannot print a spectrum type the numbers under
     * it were not computed on.
     */
    val spectrumType: SeismicSpectrumType? = null,
    /**
     * True only when 8-4-2-1 item 4's floor raised ag above the chosen zone's own value, so [zoneFactor] is the
     * floor's 0.15 g and not the Table 8-2(a) value of the zone. False is "the zone's value stands", the answer for
     * every site that did not state it is on the Red Sea coast.
     */
    val redSeaCoastFloorApplied: Boolean = false,
    /**
     * The zone this result was computed for, null on the lanes that take a mapped hazard value instead of a zone. It
     * rides with the result so [zoneAndAgLabel] can be built from the numbers the base shear used.
     */
    val seismicZone: SeismicZone? = null,
    /** Tc of the spectrum the base shear used, s: the scope test of 8-7-3-2-1 item b needs it. Null where not known. */
    val controlPeriodTcS: Double? = null,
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
     * The screen uses the same signal. What marks an assessment is the limit that was applied, not the size of
     * the drift: a computed drift of exactly zero against a positive limit is a real pass, and 0.0 in
     * [maxStoryDrift] with no limit is "never computed". Read [driftIsSafe] only when this is true.
     */
    val driftAssessed: Boolean get() = allowableDrift > 0.0 && maxStoryDrift >= 0.0 && maxStoryDrift.isFinite()

    /**
     * What the drift card may say. [DriftCheckState.ROOF_ONLY]: no limit was applied, so only the roof estimate is
     * shown, with no limit, ratio or verdict. [DriftCheckState.WITHIN] and [DriftCheckState.EXCEEDS]: a drift was
     * computed and compared with the 8-8-3-2 limit for the stated elements; that is one check, never an approval.
     */
    val driftCheckState: DriftCheckState get() = when {
        !driftAssessed -> DriftCheckState.ROOF_ONLY
        driftIsSafe -> DriftCheckState.WITHIN
        else -> DriftCheckState.EXCEEDS
    }

    /**
     * The zone with the ag this result was computed at, e.g. "Zone 1 - Low  (ag = 0.150g, floor of 8-4-2-1 item 4)".
     * Null where no zone was recorded. The page, the DXF subtitle and the PDF read this one string, so no two
     * surfaces can print different accelerations for one result, and a floored ag cannot print as the zone's own.
     */
    val zoneAndAgLabel: String?
        get() = zoneAgLabel(seismicZone, zoneFactor, redSeaCoastFloorApplied)
}

/**
 * The one zone-and-ag label of a seismic result. [redSeaFloorApplied] adds the item that floored ag, so the label
 * cannot show a raised acceleration as if the zone's table row had given it.
 */
fun zoneAgLabel(zone: SeismicZone?, ag: Double, redSeaFloorApplied: Boolean): String? {
    zone ?: return null
    val agText = String.format(java.util.Locale.US, "%.3f", ag)
    val floor = if (redSeaFloorApplied) ", floor of 8-4-2-1 item 4" else ""
    return "${zone.displayName}  (ag = ${agText}g$floor)"
}

enum class DriftCheckState { ROOF_ONLY, WITHIN, EXCEEDS }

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

/**
 * The spectrum type of ECP 201-2012 Figure 8-2 and Table 8-3, which the engineer states for the site (8-4-2-1):
 * Type (1) is the spectrum for all zones of the Republic, Type (2) for the coastal strip within 40 km of the
 * Mediterranean. The two carry different S, TB, TC and TD for the same subsoil class, so a base shear computed on
 * one is not the base shear of the other, and the type is never inferred from a city or a zone.
 */
enum class SeismicSpectrumType(val displayName: String, val appliesTo: String) {
    TYPE_1("Type 1", "All zones of the Republic"),
    TYPE_2("Type 2", "Coastal strip within 40 km of the Mediterranean (8-4-2-1)")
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
