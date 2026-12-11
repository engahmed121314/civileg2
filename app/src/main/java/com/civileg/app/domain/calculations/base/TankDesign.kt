package com.civileg.app.domain.calculations.base

import android.os.Parcelable
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.ReinforcementResult
import kotlinx.parcelize.Parcelize
import com.civileg.app.domain.entities.CheckDirection
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

interface TankDesign {
    fun calculateTank(
        length: Double,     // mm
        width: Double,      // mm
        height: Double,     // mm
        waterDepth: Double, // mm
        fcu: Double,
        fy: Double,
        type: TankType = TankType.RECTANGULAR
    ): TankResult

    /**
     * The same design with the site values a base on soil needs.
     *
     * The default implementation ignores them and runs the seven-argument design: an engine whose base is a member strip
     * rather than a base bearing on soil has nothing to do with an allowable bearing. The ECP engine, whose page designs
     * a base on soil, overrides this and writes the checks the site values decide.
     */
    fun calculateTank(
        length: Double,
        width: Double,
        height: Double,
        waterDepth: Double,
        fcu: Double,
        fy: Double,
        type: TankType,
        site: TankSiteInputs?
    ): TankResult = calculateTank(length, width, height, waterDepth, fcu, fy, type)
}

/**
 * The site values a base on soil needs, both the user's numbers: ECP 203 has no tank chapter and prints neither an
 * allowable bearing nor a freeboard, so neither has a code value to default to.
 */
data class TankSiteInputs(
    /** Allowable soil bearing, kN/m2. */
    val allowableBearingKpa: Double? = null,
    /** Groundwater level, metres below the top of the tank. */
    val groundwaterLevelM: Double? = null,
    /**
     * Base slab thickness the engineer entered, mm. Null means the app uses its own proportion, and the sheet then says
     * the app chose it: no printed rule gives a tank base thickness, so a derived value is the app's, not a code value,
     * and a sheet may not show a thickness without saying which of the two it is.
     */
    val baseThicknessMm: Double? = null
)

/**
 * The tank base thickness, and the one sentence that says who chose it.
 *
 * No printed rule gives a tank base thickness: ECP 203 has no tank chapter, SBC 304-CR-18 1.4.8 excludes tanks and
 * reservoirs, and no ACI 350 reference is verified. The app therefore derives one from a proportion of the plan, which
 * makes the number the app's and not a code value; an engineer who enters a thickness overrides it. Either way the sheet
 * must say which of the two reached the checks. This object is the only place that sentence is written, so no code path
 * can print a base thickness without it and no two codes can word it differently.
 */
object TankBaseThickness {
    /** The floor the app applies to its own proportion, mm. The app's value: no code rule sets a tank base minimum. */
    const val MIN_MM = 250.0

    /** A proportion of the plan the app uses when the engineer enters no thickness. */
    enum class Proportion(val label: String) {
        /** B/10, the circular page's own rule and the one the SBC and ACI pages use. */
        B_OVER_10("B/10"),

        /** min(L, B)/16, the tank design notes' floor-slab rule, used on the rectangular ECP page. */
        SHORT_SIDE_OVER_16("min(L, B)/16")
    }

    /**
     * Which proportion a code's tank page uses. ECP's rectangular page takes the floor slab's Ls/16; every other page
     * takes B/10. The page reads this too, so the value it shows beside the field is the value the engine would use.
     */
    fun proportionFor(code: DesignCode, isCircular: Boolean): Proportion =
        if (code == DesignCode.ECP && !isCircular) Proportion.SHORT_SIDE_OVER_16 else Proportion.B_OVER_10

    /**
     * The app's own thickness, mm, rounded up to 25: what the engine uses when the engineer enters none. [sideMm] is the
     * plan side the proportion is taken of, B for B/10 and the short side for min(L, B)/16.
     */
    fun appProportionMm(proportion: Proportion, sideMm: Double): Double {
        val raw = when (proportion) {
            Proportion.B_OVER_10 -> sideMm / 10.0
            Proportion.SHORT_SIDE_OVER_16 -> sideMm / 16.0
        }
        return max(raw, MIN_MM).let { ceil(it / 25.0) * 25.0 }
    }

    /**
     * The line the sheet prints. [enteredMm] is what the engineer entered, null when he entered nothing; [usedMm] is
     * what reached the checks; [appMm] is what the app's proportion would have given. An entered thickness that differs
     * from the app's proportion states both numbers, because a sheet showing a base thinner than the app's own rule
     * without saying so hides the decision that produced it. [codeScope] is why the number is the app's at all.
     */
    fun note(enteredMm: Double?, usedMm: Double, proportion: Proportion, appMm: Double, codeScope: String): String {
        val used = "%.0f".format(usedMm)
        if (enteredMm != null) {
            val deviation = if (abs(usedMm - appMm) > 1e-6)
                " (THE APP'S PROPORTION ${proportion.label} WOULD GIVE ${"%.0f".format(appMm)} mm)" else ""
            return "BASE THICKNESS: $used mm, ENTERED BY THE ENGINEER$deviation."
        }
        return "BASE THICKNESS: $used mm, CHOSEN BY THE APP (${proportion.label}, THE APP'S PROPORTION; $codeScope)."
    }
}

/**
 * A grade and bar the service-stress tables print no row for, carried as data rather than as a finished sentence: the
 * grade, the bar, the tables, the grades and the diameter they cover, the stress the engine computed, and the two areas
 * the hoop verdict then rests on. Each surface renders it in its own language from this one item, so the sheet's English
 * and the Arabic page cannot say different things, and no surface owns the words.
 */
@Parcelize
data class ServiceStressGap(
    val gradeFy: Double,
    val barDiameterMm: Double,
    val tables: String,
    val gradesCovered: List<Double>,
    val maxBarMm: Double,
    val computedStressMpa: Double,
    val areaProvidedMm2PerM: Double,
    val areaRequiredMm2PerM: Double
) : Parcelable {
    private val covered: String get() = gradesCovered.joinToString(", ") { "%.0f".format(it) }

    /** English, for the sheet and the report: what the print covers, what was computed, and what decided. */
    fun english(): String =
        "HOOP STEEL STRESS AT fy = ${"%.0f".format(gradeFy)}, BAR ${"%.0f".format(barDiameterMm)} mm: ECP 203 TABLES " +
            "$tables PRINT SERVICE-STRESS ROWS FOR fy $covered UP TO A ${"%.0f".format(maxBarMm)} mm BAR, SO NO PRINTED " +
            "LIMIT EXISTS AT THIS GRADE AND DIAMETER. THE STRESS COMPUTED IS ${"%.1f".format(computedStressMpa)} MPa " +
            "(SERVICE, UNFACTORED), AND THE HOOP VERDICT RESTS ON THE AREA PROVIDED AGAINST THE AREA REQUIRED " +
            "(${"%.1f".format(areaProvidedMm2PerM)} AGAINST ${"%.1f".format(areaRequiredMm2PerM)} mm2/m)."

    /** Arabic, for the Arabic page: the same facts, in the language the page is read in. */
    fun arabic(): String =
        "إجهاد تشغيل حديد الحلقات عند fy = ${"%.0f".format(gradeFy)} وقطر ${"%.0f".format(barDiameterMm)} مم: " +
            "جداول ECP 203 $tables تعطي إجهاد التشغيل للدرجات $covered حتى قطر ${"%.0f".format(maxBarMm)} مم، فلا يوجد " +
            "حد مطبوع عند هذه الدرجة وهذا القطر. الإجهاد المحسوب ${"%.1f".format(computedStressMpa)} نيوتن/مم² " +
            "(تشغيل، غير مضروب)، وحكم الحلقات يقوم على المساحة المتاحة مقابل المطلوبة " +
            "(${"%.1f".format(areaProvidedMm2PerM)} مقابل ${"%.1f".format(areaRequiredMm2PerM)} مم²/م)."
}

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
    /**
     * The grade-and-bar case where the service-stress tables print no row, as data. Null when a printed row exists and
     * the crack-control comparison decided. The sheet prints [ServiceStressGap.english], the Arabic page
     * [ServiceStressGap.arabic], both from this one item.
     */
    val serviceStressGap: ServiceStressGap? = null,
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
    val codeRefs: List<String> = emptyList()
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
