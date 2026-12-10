package com.civileg.app.domain.calculations.base

import android.os.Parcelable
import com.civileg.app.domain.entities.ReinforcementResult
import kotlinx.parcelize.Parcelize
import com.civileg.app.domain.entities.CheckDirection

interface TankDesign {
    fun calculateTank(
        length: Double,     // mm
        width: Double,      // mm
        height: Double,     // mm
        waterDepth: Double, // mm
        fcu: Double,
        fy: Double,
        type: TankType = TankType.RECTANGULAR,
        /**
         * The two site conditions the cover depends on. Null means the caller did not supply them: an engine that needs
         * them to design refuses rather than picking one, and an engine whose code does not derive its cover from an
         * exposure class ignores them.
         */
        coverInputs: TankCoverInputs? = null
    ): TankResult
}

/**
 * The exposure of the tension surface, in the four classes of ECP 203-2025 Table 4-11, which is the table that defines
 * them for Tables 4-12 to 4-15. The print defines each class by what protects the tension surface, not by a severity
 * rank: class one is protected, two is unprotected, three is exposed to harmful agents and names water tanks, four is
 * exposed to agents with certain harmful effect on the steel (chemical vapours, sewers, sea water).
 */
enum class TankExposureClass(val label: String, val labelAr: String) {
    ONE("1 - tension surfaces protected", "١ - أسطح الشد محمية"),
    TWO("2 - tension surfaces unprotected", "٢ - أسطح الشد غير محمية"),
    THREE("3 - tension surfaces exposed to harmful agents", "٣ - أسطح الشد معرضة لعوامل ضارة"),
    FOUR("4 - tension surfaces exposed to agents that certainly harm the steel", "٤ - أسطح الشد معرضة لعوامل مؤكدة الضرر")
}

/**
 * The environmental condition of ECP 203-2025 Table 2-21, in the print's own row order. These five conditions are a
 * different key from the four exposure classes: Table 2-21 asks about the environment, Table 4-11 about the surface.
 */
enum class TankEnvironment(val label: String, val labelAr: String) {
    SEVERE_DRY("severe dryness, RH below 30 %", "بيئة شديدة الجفاف، رطوبة نسبية أقل من ٣٠٪"),
    DRY_OR_PERMANENTLY_WET("dryness RH 30-50 %, or permanently wet", "جفاف، رطوبة نسبية من ٣٠٪ إلى ٥٠٪، أو بلل دائم"),
    NEAR_CONTINUOUS_WETTING("near-continuous wetting, rarely dry", "بلل شبه مستمر ونادر الجفاف"),
    MODERATE_HUMIDITY("moderate humidity, RH 50-70 %", "رطوبة معتدلة، رطوبة نسبية من ٥٠٪ إلى ٧٠٪"),
    WETTING_DRYING_CYCLES("wetting and drying cycles", "دورات من البلل والجفاف")
}

/**
 * The two site conditions that set a tank's concrete cover, both user inputs with no default: a blank one stops the
 * design. The exposure class is a row of Table 4-11, which classifies an element by the exposure of its tension
 * surface and puts a water tank in class three by name; Table 4-13 then gives the minimum cover for that class. The
 * environmental condition selects a row of Table 2-21 (durability cover). The print requires both to be observed and
 * does not rank them; taking the greater is the app's rule, and the row says which table it came from.
 */
data class TankCoverInputs(
    val exposureClass: TankExposureClass,
    val environment: TankEnvironment
)

enum class TankType {
    RECTANGULAR_GROUND, CIRCULAR_GROUND,
    RECTANGULAR_ELEVATED, CIRCULAR_ELEVATED,
    RECTANGULAR_UNDERGROUND, CIRCULAR_UNDERGROUND,
    RECTANGULAR, CIRCULAR
}

@Parcelize
data class TankResult(
    val wallThickness: Double,
    val baseThickness: Double,
    val wallReinforcement: ReinforcementResult,
    val baseReinforcement: ReinforcementResult,
    /**
     * Base steel on the top face, scheduled at its own minimum (clause 4-3-2-7 item 1 at the thickness, with the moment
     * when the top face carries it). Null when the engine predates the two-face base; the sheet then draws one face.
     */
    val baseTopFace: ReinforcementResult? = null,
    /** Base steel on the bottom face (clause 4-3-2-7 item 2, 0.15 % of b.t at every thickness). Null as above. */
    val baseBottomFace: ReinforcementResult? = null,
    val capacityM3: Double,
    val concreteVolume: Double,
    val steelWeight: Double,
    val cost: Double,
    val isSafe: Boolean,
    val pressure: Double, // kN/m²
    val maxMomentWall: Double = 0.0,
    val maxMomentBase: Double = 0.0,
    val maxShearWall: Double = 0.0,
    val factorOfSafetyUplift: Double = 0.0,
    val structuralSystem: String = "",
    val recommendations: List<String> = emptyList(),
    val safetyChecks: List<TankSafetyCheck> = emptyList(),
    val warnings: List<String> = emptyList(),
    /** English twin of [warnings], index-parallel; empty when not migrated. */
    val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
    /** Cover the engine used (mm); 0 = not recorded. */
    val coverMm: Double = 0.0,
    /**
     * The clause and table lines this run applied, in the engine's own words. The sheet and the report print this list,
     * so neither can name a clause the calculation did not use.
     */
    val codeRefs: List<String> = emptyList(),
    /**
     * Cover to the base face cast against ground (mm) when it differs from [coverMm]; 0 = the base takes
     * [coverMm]. SBC 304 Table 20.6.1.3.1 gives that face 75 and the exposed faces 50 or 40, and one field
     * cannot carry both: the sheet draws the base bars from this one.
     */
    val baseCoverMm: Double = 0.0
) : Parcelable {
    /** A supported check actually failed (outranks any incomplete assessment). */
    val hasFailedCheck: Boolean get() = safetyChecks.any { !it.isSafe && !it.notAssessed }
    /** False when any part of the tank is outside the sourced scope. [isSafe] alone does not say the tank is fully assessed. */
    val assessmentComplete: Boolean get() = safetyChecks.none { it.notAssessed }
}

@Parcelize
data class TankSafetyCheck(
    val name: String,
    val value: Double,
    val limit: Double,
    val unit: String,
    val isSafe: Boolean,
    val description: String = "",
    /** True when the check could not be assessed from a sourced method (outside scope). It is neither a pass nor a strength failure. */
    val notAssessed: Boolean = false,
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (provided >= required). */
    val direction: CheckDirection = CheckDirection.CAPACITY
) : Parcelable

/**
 * The tank steel quantity this app issues: a ratio, not a take-off. Every tank code path weighs the concrete volume at
 * this one ratio, and the BOQ row, the page and the report print the sentence built from it, so the number and the
 * words beside it cannot drift apart. Before this the 120 was three separate copies (ECP literal, SBC and ACI private
 * constants) and the row said "indicative ratio" without naming the ratio.
 */
object TankSteelBasis {
    /** The single home of the tank steel ratio, kg of steel per m3 of concrete. An app estimate, not a code value. */
    const val KG_PER_M3 = 120.0
    /** The sentence printed beside the figure. */
    val NOTE: String = "indicative ratio of ${KG_PER_M3.toInt()} kg/m3 of concrete volume, not designed bars and not a " +
        "take-off from a bar schedule"
}
