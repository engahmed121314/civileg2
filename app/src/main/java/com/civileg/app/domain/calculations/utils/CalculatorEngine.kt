package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.base.FootingDevelopmentNote
import com.civileg.app.domain.calculations.base.TankBondLengths

import com.civileg.app.domain.calculations.sbc.SBCColumn
import com.civileg.app.utils.LocaleHelper
import com.civileg.app.utils.SettingsManager
import com.civileg.app.utils.SteelTables
import android.os.Parcelable
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.fsT
import com.civileg.app.domain.calculations.SlendernessClassifier
import com.civileg.app.domain.calculations.column.ColumnPmCurve
import com.civileg.app.domain.calculations.column.ColumnPmCurves
import com.civileg.app.domain.calculations.column.ColumnSlendernessInputs
import com.civileg.app.domain.calculations.column.SecondOrderLimit
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.beam.ConcreteBlockFactor
import com.civileg.app.domain.calculations.aci.AISCSteelDesignEngine
import com.civileg.app.domain.calculations.aci.PhiFlexure
import com.civileg.app.domain.calculations.aci.SteelWindEngine
import com.civileg.app.domain.calculations.base.RetainingWallDerivedGeometry
import com.civileg.app.domain.calculations.base.RetainingWallInput
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairAnalysisStatus
import com.civileg.app.domain.calculations.base.mainSteelStepPass
import com.civileg.app.domain.calculations.base.flexureRatioOf
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.base.LandingSpanDirection
import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import com.civileg.app.domain.calculations.base.SeismicDesign
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileDesignResult
import com.civileg.app.domain.calculations.ecp.ECPSlab
import com.civileg.app.domain.calculations.ecp.EcpWeldJoint
import com.civileg.app.domain.calculations.ecp.SteelConnectionDesign
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine
import com.civileg.app.domain.calculations.sbc.SBCSteelDesignEngine
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.calculations.base.FootingDesignResult
import com.civileg.app.domain.calculations.base.FootingBarSpacingCeiling
import com.civileg.app.domain.calculations.base.SlabBarSpacingCeiling
import com.civileg.app.domain.calculations.base.MinimumSteel
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.core.engineering.StrapFootingDesignEngine
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.RawValue
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * The Professional Bridge Engine.
 * Acts as the primary interface between the UI layer and the deep structural calculation logic.
 */
@Singleton
class CalculatorEngine @Inject constructor(
    private val settingsManager: SettingsManager
) {

    /**
     * The beam's end conditions. Two of these are one model: a hinged end and a roller end both carry no moment and
     * only a vertical reaction, so HINGED_HINGED and ROLLER_HINGED give the same statics, the same diagram and the same
     * design. Both values stay because a saved beam may name either, and a page that quietly renamed a stored choice
     * would be a worse fault than a duplicate label; what must not happen is the page offering the pair as if the
     * choice between them changed the answer, so the roller's own label says it is the same model.
     */
    enum class SupportType(val displayNameAr: String, val displayNameEn: String) {
        HINGED_HINGED("مفصلي - مفصلي", "Hinged-Hinged"),
        ROLLER_HINGED("متدحرج - مفصلي (نفس نموذج مفصلي - مفصلي)", "Roller-Hinged (same model as Hinged-Hinged)"),
        FIXED_HINGED("تثبيت - مفصلي", "Fixed-Hinged"),
        FIXED_FIXED("تثبيت - تثبيت", "Fixed-Fixed"),
        CANTILEVER("كابولي", "Cantilever");

        companion object {
            /**
             * The models the page offers. ROLLER_HINGED is one model with HINGED_HINGED - a hinged end and a roller end
             * both carry no moment and only a vertical reaction, so the statics, the diagrams, the design and every
             * check are identical, and [toDomain] maps both to SIMPLY_SUPPORTED. Offering the pair as two choices reads
             * as a decision that changes the answer when it changes nothing, so the page offers one name for the model.
             *
             * The value itself stays in the enum: a saved beam may carry it, and an enum that loses a value its stored
             * data names is a worse fault than a duplicate. [canonical] is what a stored value passes through before it
             * is shown, so a saved roller beam reads as the model it is.
             */
            val offered: List<SupportType> = entries.filter { it != ROLLER_HINGED }

            /** The model a stored value belongs to: a roller end is the simply supported model. */
            fun canonical(type: SupportType): SupportType = if (type == ROLLER_HINGED) HINGED_HINGED else type
        }

        val displayName: String
            get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn
            
        fun toDomain(): SupportCondition = when(this) {
            CANTILEVER -> SupportCondition.CANTILEVER
            // One end fixed and one end hinged is continuous at one end only, which Table 9.3.1.1
            // gives its own row for. It used to fall into the simply supported row below.
            FIXED_HINGED -> SupportCondition.ONE_END_CONTINUOUS
            // Fixed at both ends is continuous at both ends, and every deflection table gives that its own
            // row: ECP 203-2025 Table 4-10 prints 16 for a stiff beam where it prints 12
            // for a simply supported one, and SBC 304 and ACI 318 Table 9.3.1.1 print the same shape of row.
            // It used to fall through to the simply supported row below, so a beam the user declared fixed
            // at both ends was checked as a beam simply supported at both ends.
            FIXED_FIXED -> SupportCondition.CONTINUOUS
            HINGED_HINGED, ROLLER_HINGED -> SupportCondition.SIMPLY_SUPPORTED
        }
    }

    enum class SlabType(val displayNameAr: String, val displayNameEn: String) {
        SOLID("بلاطة صلبة", "Solid Slab"),
        FLAT("بلاطة مسطحة", "Flat Slab"),
        HOLLOW_BLOCK("بلاطة هردي", "Hollow Block"),
        POST_TENSION("بلاطة بست تنشن", "Post-Tensioned"),
        WAFFLE("بلاطة وافل", "Waffle Slab");

        val displayName: String
            get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn

        /**
         * Types [designSlab] actually implements on the slabs page. Flat slab and post-tensioned
         * slab are not among them: each has its own page and engine, and the solid path here never
         * read the column size, the drop panel thickness or the prestress force entered for them.
         */
        val designedBySlabEngine: Boolean
            get() = when (this) {
                SOLID, HOLLOW_BLOCK, WAFFLE -> true
                FLAT, POST_TENSION -> false
            }
    }

    enum class StairType(val displayNameAr: String, val displayNameEn: String) {
        SINGLE_FLIGHT("قلبة واحدة", "Single Flight"),
        DOUBLE_FLIGHT("قلبتين", "Double Flight"),
        TRIPLE_FLIGHT("3 قلبات", "Triple Flight"),
        CANTILEVER("درج كابولي", "Cantilever Stairs"),
        SPIRAL("درج حلزوني", "Spiral Stairs");

        val displayName: String
            get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn

        fun toDomain(): com.civileg.app.domain.calculations.base.StairType = when(this) {
            SINGLE_FLIGHT -> com.civileg.app.domain.calculations.base.StairType.STRAIGHT
            DOUBLE_FLIGHT -> com.civileg.app.domain.calculations.base.StairType.DOG_LEG
            TRIPLE_FLIGHT -> com.civileg.app.domain.calculations.base.StairType.THREE_FLIGHT
            CANTILEVER -> com.civileg.app.domain.calculations.base.StairType.CANTILEVER
            SPIRAL -> com.civileg.app.domain.calculations.base.StairType.SPIRAL
        }
    }

    enum class TankType(val displayNameAr: String, val displayNameEn: String) {
        RECTANGULAR_GROUND("مستطيل - سطحي", "Rectangular Ground"),
        CIRCULAR_GROUND("دائري - سطحي", "Circular Ground"),
        RECTANGULAR_ELEVATED("مستطيل - علوي", "Rectangular Elevated"),
        CIRCULAR_ELEVATED("دائري - علوي", "Circular Elevated"),
        UNDERGROUND("مستطيل - تحت الأرض", "Underground"),
        CIRCULAR_UNDERGROUND("دائري - تحت الأرض", "Circular Underground");

        val displayName: String
            get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn
    }

    @Parcelize
    data class ReinforcementBar(
        val numBars: Int = 0,
        val diameter: Int = 12,
        val spacing: Double = 0.0,
        val type: String = "Main",
        val description: String = "",
        val weightKg: Double = 0.0,
        val barLength: Double = 0.0,
        val shapeCode: Int = 0,
        /** FALSE when the engine refused this row: the bars do not fit the section, so there is no layout to print. */
        val placeable: Boolean = true,
        /** Why the row was refused, with the section width it would need. Printed in place of a bar count, so no sheet,
         *  schedule or screen prints a bar schedule for a mat that cannot be built. */
        val placementProblem: String? = null
    ) : Parcelable {
        val barString: String get() = when {
            !placeable -> placementProblem ?: ReinforcementResult.NOT_DESIGNED
            numBars > 0 -> "${numBars}Ø${diameter}"
            spacing > 0 -> "${(1000/spacing).toInt()}Ø${diameter}/m'"
            else -> placementProblem ?: ReinforcementResult.NOT_DESIGNED
        }
        val area: Double get() = if (numBars > 0) numBars * PI * (diameter.toDouble() / 2.0).pow(2.0) else if (spacing > 0) (1000.0/spacing) * PI * (diameter.toDouble() / 2.0).pow(2.0) else 0.0

        /**
         * The row as a bar callout: count, diameter and spacing, e.g. "5Ø12 @ 200 mm", and nothing else in the string.
         *
         * The count is passed in and never worked out here. It is the number the design's own schedule states for
         * that mark (BbsGenerator), so a mark carries one number wherever it is printed; a count this row derived
         * from its own spacing would be a second answer to a question the schedule already answered.
         *
         * Null when there is no count to state or the row carries no spacing: a callout without either is not a
         * callout, and the caller prints [barString] instead.
         */
        fun barCallout(count: Int): String? = when {
            !placeable || count <= 0 || spacing <= 0.0 -> null
            else -> "${count}Ø${diameter} @ ${spacing.toInt()} mm"
        }
    }

    @Parcelize
    data class StirrupReinforcement(
        val diameter: Int = 8,
        val spacing: Double = 200.0,
        /**
         * The row a card, a report and a saved record print. It is DERIVED from [diameter] and [spacing] by default and
         * may be overridden only where a caller has words the two fields cannot carry (a beam's "2-leg 10 mm @ 200 mm",
         * or the sentence that says a spacing is nominal).
         *
         * It was the literal "5Φ8/m'" and the column path never passed one, so every column in the app printed "5Φ8/m'"
         * whatever its ties were - a Dia 10 tie at 200 mm, a Dia 12 at 150, a seismic column with two spacings, all the
         * same string - while the drawing beside it printed the real fields and read 15Φ10 @ 200. A row that is a
         * function of the two fields above it is a function of them here, so no caller can print a rate the design did
         * not produce by forgetting an argument.
         */
        val description: String = if (spacing > 0.0) "${(1000.0 / spacing).toInt()}Φ$diameter/m'" else "Φ$diameter",
        val weightKg: Double = 0.0,
        val numLegs: Int = 2,
        val zones: List<StirrupZone> = emptyList(),
        val condensationZoneLength: Double = 0.0,
        val spacingAtSupport: Double = 0.0,
        val spacingAtMidspan: Double = 0.0,
        /**
         * True when the shear design did not set [spacing]: the demand did not exceed the concrete capacity the code
         * allows without stirrups, so the spacing shown is the code maximum (or the minimum-detailing spacing) and
         * not a spacing a stirrup was sized for. False on every stored result written before this field existed, so
         * an older record prints exactly as it did.
         */
        val spacingIsNominal: Boolean = false
    ) : Parcelable {
        val area: Double get() = numLegs * PI * (diameter.toDouble() / 2.0).pow(2.0)
    }

    companion object {
        /**
         * Identity of the slenderness rows. [DesignSafetyCheck.name] is what the reader sees and the screen localizes
         * it, so selecting these rows by name breaks as soon as the page renders in the other language.
         */
        const val KEY_SLENDERNESS = "SLENDERNESS"
    }

    @Parcelize
    data class DesignSafetyCheck(
        val name: String, val value: Double, val limit: Double, val unit: String, val isSafe: Boolean,
        val notAssessed: Boolean = false,
        /**
         * [reason] is what the page prints when the check did not run: what is missing or which clause could not be read.
         * Null on a check that ran, on an engine that has no reason to give (the card then says so), and on a result saved
         * before this field existed (results are stored as JSON, so a record written by an older build has no value here).
         */
        val reason: String? = null,
        /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (provided >= required). */
        val direction: CheckDirection = CheckDirection.CAPACITY,
        /**
         * A stable identity for the row, independent of [name]. [name] is what the reader sees and it is localized on
         * the screen, so anything that selects rows by their name - a filter, a grouping, a sheet line - breaks the
         * moment the page renders in the other language.
         *
         * Null when a row has no identity of its own yet, and null on a result saved before this field existed: results
         * are stored as JSON (DesignRepository.saveGeneralDesign), so a record written by an older build has no value
         * here and Gson leaves it null. Same shape and same reason as [reason].
         */
        val key: String? = null,
        /**
         * A row that states a fact about the section and carries no verdict. It prints as INFO in the report, it never
         * decides the banner, and it is not part of any "all checks passed" reading.
         */
        val informational: Boolean = false
    ) : Parcelable

    @Parcelize
    data class BOQSummary(val concreteM3: Double, val steelKg: Double, val totalCost: Double, val currency: String = "USD") : Parcelable

    @Parcelize
    data class ReinforcementDetail(val type: String, val description: String, val weightKg: Double) : Parcelable

    @Parcelize
    data class DesignReport(
        val elementTitle: String,
        val dimensions: String,
        val boq: BOQSummary,
        val reinforcement: List<ReinforcementDetail>,
        val safetyChecks: List<DesignSafetyCheck>
    ) : Parcelable

    /**
     * The three states a design verdict can be in. Two were not enough: [BeamResult.isSafe] answers "may this leave the
     * app as an issued design", and it is false both for a design a check failed and for a design whose review never
     * finished. Every surface that read it as a verdict then printed a failure for a design that had none - the report
     * said "DESIGN FAILS: one or more checks" above a table of five PASS rows, and the card said the section was unsafe.
     * A failed check is NOT_SAFE; an unfinished review with nothing failed is NOT_ESTABLISHED, and no surface may print
     * a verdict word for it.
     */
    enum class BeamVerdict { SAFE, NOT_SAFE, NOT_ESTABLISHED }

    @Parcelize
    data class BeamResult(
        val width: Double = 0.0, val depth: Double = 0.0, val mu: Double = 0.0, val vu: Double = 0.0,
        val reinforcementBottom: ReinforcementBar = ReinforcementBar(), val reinforcementTop: ReinforcementBar = ReinforcementBar(),
        val stirrups: StirrupReinforcement = StirrupReinforcement(), val safetyChecks: List<DesignSafetyCheck> = emptyList(),
        val isSafe: Boolean = false, val concreteVolume: Double = 0.0, val steelWeight: Double = 0.0,
        val cost: Double = 0.0, val code: DesignCode = DesignCode.ECP, 
        val appliedMoment: Double = 0.0, val appliedShear: Double = 0.0,
        val supportType: SupportType = SupportType.HINGED_HINGED,
        val span: Double = 0.0,
        val momentCapacity: Double = 0.0, val shearCapacity: Double = 0.0, val steelRatio: Double = 0.0,
        val deflection: Double = 0.0, val allowableDeflection: Double = 0.0,
        val utilizationRatio: Double = 0.0,
        val calculationSteps: @RawValue List<CalculationStep> = emptyList(),
        val steelWasteTons: Double = 0.0,
        val neutralAxisDepth: Double = 0.0,
        val warnings: List<String> = emptyList(),
        val codeNotes: List<String> = emptyList(),
        val shearCodeReview: @RawValue BeamShearCodeReview.Review? = null,
        val codeAcceptanceComplete: Boolean = false,
        /** Bent-up bars of a simply supported beam, placed by code rules; stirrups above are NOT reduced for them. */
        val bentUp: com.civileg.app.domain.calculations.beam.BeamBentUpBars.Result? = null,
        /**
         * The cover the design actually used, so a drawing reads it instead of a constant of its own. 40 mm on
         * ECP and ACI, 50 mm on SBC. Null only on a record saved before this field existed.
         */
        val coverMm: Double? = null,
        /**
         * The crack-width check of the live beam page. Never null on a result this engine builds: when the check
         * could not run, [com.civileg.app.domain.entities.CrackWidthCheckResult.notComputed] carries the reason and
         * the page prints that reason instead of a width. A check that did not run is not a pass, and the verdict
         * below reads this field, so a beam with no exposure class entered cannot come back safe.
         */
        val crackWidthCheck: com.civileg.app.domain.entities.CrackWidthCheckResult? = null,
        /**
         * The deflection verdict the engine returned, with the ratio the code's table method compared. The card reads
         * this instead of [deflection] and [allowableDeflection], which are 0.0 on the table path: no millimetre
         * deflection is computed there, and two rows printing "0.00 mm" read as a comparison that was never made.
         * Null only on a record saved before this field existed.
         */
        val deflectionCheck: com.civileg.app.domain.entities.DeflectionCheckResult? = null,
        /**
         * TRUE when [utilizationRatio] is not a measurement: at least one of its terms is a stand-in rather than a
         * number the code checked. The store reads this marker through DesignRepository.measuredFrom and saves the
         * row as not measured, which is the honest state - a truthful not-measured beats a fabricated measured.
         *
         * The engine sets it where the ratio is computed, from the terms it used. The default covers every other way a
         * result can exist: a record saved before this field did, or one built without a deflection check at all. An
         * absent deflection check is an absent deflection term, so that result is not measured either - the marker
         * defaults to not-measured rather than to the flattering answer.
         */
        val utilizationIsFailureMarker: Boolean = deflectionCheck?.tableApplies != true
    ) : Parcelable {

        /**
         * The verdict in three states, derived from the two facts already on the result: a check that ran and did not
         * pass, and whether the review finished. [isSafe] stays what it was - the gate an export reads - so this adds
         * a state rather than changing one: SAFE and NOT_SAFE mean exactly what they meant before.
         *
         * A check that did not run ([DesignSafetyCheck.notAssessed]) is not a failure and is never named as one.
         */
        val verdict: BeamVerdict
            get() = when {
                safetyChecks.any { !it.isSafe && !it.notAssessed } -> BeamVerdict.NOT_SAFE
                !isSafe -> BeamVerdict.NOT_ESTABLISHED
                else -> BeamVerdict.SAFE
            }
    }

    /**
     * The two numbers of the ECP 203-2025 6-4-1 (ج) exemption: the factored axial load on the column and the 0.04 fcu Ac
     * it does not exceed. Carried as numbers, not as a sentence, so each surface prints the clause in its own language.
     */
    @Parcelize
    data class SlendernessExemption(val puKn: Double, val limitKn: Double) : Parcelable

    @Parcelize
    data class ColumnResult(
        /**
         * Set when a check refused to run and the design was therefore not formed: the engine zeroes the capacities, the
         * required steel and every quantity on that path, so [concreteVolume] and [steelWeight] are 0 because nothing was
         * designed, not because the member is empty. The takeoff reads this: a zero beside a real formwork figure is a
         * number that looks measured, and a consumer that prices a quantity must be able to tell "nothing was designed"
         * from "this is the design". Null on every result that was formed, and on a record saved before this field
         * existed.
         */
        val refusalReason: String? = null,
        val width: Double = 0.0, val depth: Double = 0.0, val pu: Double = 0.0,
        val mx: Double = 0.0, val my: Double = 0.0,
        val reinforcement: ReinforcementBar = ReinforcementBar(), val stirrups: StirrupReinforcement = StirrupReinforcement(),
        val safetyChecks: List<DesignSafetyCheck> = emptyList(), val isSafe: Boolean = false,
        val concreteVolume: Double = 0.0, val steelWeight: Double = 0.0, val cost: Double = 0.0, val code: DesignCode = DesignCode.ECP,
        val axialCapacity: Double = 0.0, val appliedAxial: Double = 0.0,
        val mxCapacity: Double = 0.0, val myCapacity: Double = 0.0,
        /**
         * The P-M curves the biaxial card draws, one per axis, built by the code's own diagram generator when the result
         * is produced. Empty with a [ColumnPmCurves.basis] reason when no curve could be built - never empty and silent,
         * which is what the card was while it was handed an emptyList at the call site.
         */
        val pmCurves: ColumnPmCurves = ColumnPmCurves(),
        /**
         * lambda, or null when no ratio was formed: the bracing condition or the end condition was not entered, or the
         * classifier refused the geometry. Null is not zero. A 0.0 in this field reads as a computed ratio on every
         * surface that prints it, and a ratio that was never formed must not print as a number.
         */
        val slenderness: Double? = null, val isSlender: Boolean = false,
        /**
         * ECP slenderness assessment state, shaped like the app's other verdict surfaces (SBCFooting's assessed /
         * notAssessedReason). False means the row was NOT assessed, and [slendernessNotAssessedInputs] carries the KEYS
         * of the missing inputs (ColumnSlendernessInputs.KEY_*) so the screen can name them in the user's language. A row
         * that was never assessed must never be printed as short or slender: [slenderness] and [isSlender] are only
         * meaningful when this is true.
         */
        val slendernessAssessed: Boolean = true, val slendernessNotAssessedInputs: String = "",
        /**
         * The band the column is in, from SlendernessClassifier: Short (at or below Table 6-7), Slender (above Table 6-7
         * and within Table 6-8, where 6-4-5-2 applies), NotPermitted (above Table 6-8, where the code has no method). Only
         * meaningful when [slendernessAssessed]. The page prints the band, not a two-way label.
         *
         * Null on a result saved before this field existed: it was not recorded, and the page must not read a default as
         * the band. A stored column result is not recomputed, so its band cannot be recovered either.
         */
        val slendernessClass: SlendernessClass? = null,
        /**
         * The ratio about each axis, and which one governs. X divides He by the section DEPTH (the direction in the plane
         * of the frame), Y by the WIDTH (out of plane), the same convention the advanced column page uses. A column has
         * one ratio per direction and they differ unless the section is square, so a single number with no axis cannot
         * tell a reader whether the column is slender in the direction it was drawn in or in the one it was not.
         * [slenderness] and [slendernessClass] are the governing axis's, so nothing downstream moves; these carry the
         * pair the page and the sheet print.
         */
        val slendernessAboutX: Double? = null, val slendernessAboutY: Double? = null,
        val slendernessGoverningAxis: String = "",
        /**
         * The out-of-plane effective length this design used, and whether it was DECLARED or is the member's own length
         * because nothing was. Undeclared is not a guess at a bracing condition: with nothing bracing the member in that
         * direction, the length it physically has is its full length. The row says which of the two is in force.
         */
        val slendernessOutOfPlaneHeMm: Double? = null, val slendernessOutOfPlaneHeDeclared: Boolean = false,
        /**
         * ECP 203-2025 6-4-1 (ج): the member is outside Tables 6-7 and 6-8 because its factored axial load does not exceed
         * 0.04 fcu Ac, so it carries no band. The two numbers that prove it travel with the result, so the page prints the
         * clause and the margin rather than a band word for tables that were never applied. Null when it does not apply.
         */
        val slendernessExempt: SlendernessExemption? = null,
        /** He actually used, mm: Eq 6-33 / 6-34 from the entered inputs, or Ho when the row was not assessed. */
        val slendernessEffectiveLengthMm: Double = 0.0,
        /** Inclination from vertical, degrees. 0 is a vertical column and every inclined field below is unused. */
        val inclinationDeg: Double = 0.0,
        /** Member length along its own axis, mm: the vertical clear height divided by cos(theta). 0 when vertical. */
        val axisLengthMm: Double = 0.0,
        /** Shear on the section from the entered vertical load alone, kN: Nv sin(theta). 0 when vertical. */
        val shearOnAxisKn: Double = 0.0,
        /** Horizontal force entered at the top, kN. 0 when none was entered. */
        val horizontalKn: Double = 0.0,
        /**
         * ECP 203/2025 4-2-2-1 shear design of the section for the shear the inclination puts on it, or null when it was
         * not run: a vertical column, a code other than ECP, or a circular section (4-2-2-1 forms q = Q/(b·d) from a
         * rectangular b and d and no circular equivalent is derived here). Null means the page prints the shear as
         * reported and not designed; it never means the shear was checked.
         */
        val shearDesign: com.civileg.app.domain.calculations.column.EcpColumnShear.Result? = null,
        /**
         * ECP 203/2025 6-8-1-3 (و) and 6-8-2-2-3 (أ) detailing of the member's ends, or null when it was not computed: a
         * vertical column, a code other than ECP, or a circular section (the tie rules are written from the smaller side of
         * a rectangular section). Null means the page prints no detailing numbers; it never means they were checked.
         */
        val detailing: com.civileg.app.domain.calculations.column.InclinedColumnDetailing.Result? = null,
        /**
         * The lap splice of the longitudinal bar, from ColumnLap: the length the code gives, the clause that gives it,
         * or the reason no length is reported (a bar above Dia 36, SBC 304-CR-18 25.5.1.1). Null on a result saved
         * before this field existed: it was not recorded, and the page must not print a number for it.
         */
        val columnLap: com.civileg.app.domain.calculations.column.ColumnLap.Result? = null,
        val punchingSafe: Boolean = true,
        val columnType: String = "RECTANGULAR",
        val reinforcementArea: Double = 0.0,
        val minReinforcementArea: Double = 0.0,
        val maxReinforcementArea: Double = 0.0,
        val reinforcementRatio: Double = 0.0,
        val steelWasteKg: Double = 0.0,
        val rebarAlternatives: List<ReinforcementBar> = emptyList(),
        val momentCapacity: Double = 0.0,
        override val utilizationRatio: Double = 0.0,
        val isDuctile: Boolean = true,
        val confinementLength: Double = 0.0,
        val calculationSteps: @RawValue List<CalculationStep> = emptyList(),
        val warnings: List<String> = emptyList(),
        /** English twin of [warnings], one string per warning at the same position; every export reads this. */
        val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
        val codeNotes: List<String> = emptyList(),
        /** False until the moment-capacity model is checked against hand cases for the selected code edition
         *  and the actual bar positions. While false, no consumer may present isSafe as a confirmed safe result. */
        val assessmentComplete: Boolean = false,
        /** False when the axial formula's own domain does not cover the case (ECP 203-2025 Eq 4-12-a needs
         *  e <= max(0.05t, 20 mm)). Then axialCapacity is 0 only as a placeholder and must be shown as "not assessed". */
        val axialAssessed: Boolean = true,
        /** The eccentricity the axial check was run at (mm): sqrt(Mx^2 + My^2) / Pu, 0 when Pu = 0. */
        val axialEccentricityMm: Double = 0.0,
        /** The limit that eccentricity was tested against (mm): the ECP 203-2025 Eq 4-11 max(0.05 t, 20 mm) on the
         *  bending-side dimension. Meaningful only where [axialAssessed] can be false, i.e. for ECP. */
        val axialEccentricityLimitMm: Double = 0.0,
        /** As required by the engine for the applied loads (mm2), before bar selection. */
        val astRequiredMm2: Double = 0.0,
        /** How the column moment capacity was computed: real bar positions, or the simplified half-steel-per-face model and why. */
        val momentBasisNote: String? = null,
        /**
         * The cover the design used, mm, when a code rule read one: the ECP cover from Table 4-13 and the clause
         * 2-4-3-2-7 floor. Null on a result saved before this field existed, and on every code that still reads the
         * engine constant. A drawing reads this first and ColumnCover.mm(code) only when it is null.
         */
        val coverMm: Double? = null,
        /**
         * The strengths this design was formed at, MPa. They are on the result because the sheet a reader takes away has
         * to say what the section is made of: a drawing that prints a cover and a verdict but not fcu and fy leaves the
         * reader unable to check either. Null on a record saved before these fields existed.
         */
        val fcuMpa: Double? = null,
        val fyMpa: Double? = null,
        /** The table the cover came from, as the print names it: Table 4-13, or Table 2-21, 2-22 or 2-23. */
        val coverTable: String? = null,
        /** The row of that table: the printed condition, and the cover it gave. */
        val coverRow: String? = null,
        /**
         * TRUE when [utilizationRatio] is not a ratio any capacity produced.
         *
         * The ratio above is computed from whichever check ran. When the moment review and the axial capacity both
         * refuse there is nothing to divide, and the engine puts 0.0 there - a number nobody measured, which reached
         * the page as "0%" and a green ring. The marker is what stops that: UtilizationDisplay reads it and the page
         * prints n/a with the check named. The engine value is left alone for the consumers that read it.
         */
        override val utilizationIsFailureMarker: Boolean = false,
        /** With the marker: the failed or not-formed check, so an n/a is never anonymous. */
        override val utilizationMarkerCheck: String? = null,
        /** With the marker: a measured ratio when one still exists. A column's stand-in has none. */
        override val utilizationMeasuredRatio: Double? = null
    ) : Parcelable, UtilizationBearing {
        /** Text for any consumer that prints the axial capacity. */
        // The doc above says a placeholder 0.0 "must be shown as not assessed"; this is that rule. The row keeps reading
        // the label, so no page has to remember the flag. Same words the other not-assessed rows use, so a reader meets one
        // vocabulary across the app.
        val axialCapacityLabel: String get() =
            if (!axialAssessed) "Not assessed"
            else "%.1f kN".format(java.util.Locale.US, axialCapacity)
        /** The only value screens, exports, drawings and saved records may call "safe". */
        val confirmedSafe: Boolean get() = isSafe && assessmentComplete
        /** Informational: 2 bars per face, where the half-steel-per-face model has the same geometry. Not a validation. */
        val layoutModelApplicable: Boolean get() = columnType == "RECTANGULAR" && reinforcement.numBars <= 4
    }

    /**
     * A refusal as a result: the sentence the design gives, in both languages, and nothing that can be drawn, scheduled,
     * priced or saved - every quantity is zero and [FootingResult.isSafe] is false. [FootingResult.refusalEn] is the
     * channel every reader checks first, so a refusal returned this way is not a design with a warning beside it.
     */
    private fun refusedResult(type: FootingType, code: DesignCode, en: String, ar: String): FootingResult =
        FootingResult(
            type = type, width = 0.0, length = 0.0, thickness = 0.0,
            soilPressure = 0.0, allowablePressure = 0.0,
            reinforcementBottom = ReinforcementBar(numBars = 0, diameter = 0, spacing = 0.0, weightKg = 0.0),
            isSafe = false, code = code,
            concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0,
            // The bar counts and the diameter are stated as zero rather than left to the type's defaults (10, 10 and
            // 16 mm): a refusal that answers ten bars of 16 mm is a row a schedule can price, and the defaults were
            // the only thing a reader could have drawn from it.
            barsX = 0, barsY = 0, barDiameter = 0,
            // Nor does it score: 100 per cent efficient is a claim about a design, and there is no design here.
            isOptimal = false, efficiencyScore = 0.0,
            isCombined = type == FootingType.COMBINED,
            refusalEn = en, refusalAr = ar
        )

    enum class FootingType(val displayNameAr: String, val displayNameEn: String) {
        ISOLATED("منفصلة", "Isolated"),
        COMBINED("مشتركة", "Combined"),
        STRAP("شداد", "Strap"),
        STRIP("شريطية", "Strip"),
        RAFT("لبشة خرسانية", "Raft"),
        PILE_CAP("هامة خوازيق", "Pile Cap");

        val displayName: String
            get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn
    }

    @Parcelize
    data class FootingResult(
        val type: FootingType,
        val width: Double, val length: Double, val thickness: Double,
        val soilPressure: Double, val allowablePressure: Double,
        val reinforcementBottom: ReinforcementBar, val isSafe: Boolean, val code: DesignCode,
        val concreteVolume: Double, val steelWeight: Double, val cost: Double,
        val isOptimal: Boolean = true,
        val efficiencyScore: Double = 100.0,
        val barsX: Int = 10, val barsY: Int = 10, val barDiameter: Int = 16,
        val utilizationRatio: Double = 0.0,
        val safetyChecks: List<DesignSafetyCheck> = emptyList(),
        /**
         * The clause and figure notes the engine wrote for this design, in its own words.
         *
         * The isolated engines build them beside the result and nothing carried them across, so the page could only show
         * the validator's findings: a notes card with no clause in it. Filled by the path that has them - ECP, ACI and SBC
         * isolated designs all write notes unconditionally. The combined engine writes warnings and no code notes, so the
         * combined path leaves this empty rather than borrowing another engine's sentences.
         */
        val codeNotes: List<String> = emptyList(),
        val column1Size: Pair<Double, Double> = Pair(300.0, 600.0),
        /**
         * The second column's width and depth, mm, as the combined design was given them; null when the record does not
         * state a second column (an isolated footing, or a record saved before the page collected one).
         *
         * Null is deliberately not "the same as column 1". This field used to default to Pair(300.0, 600.0) and the
         * combined design wrote column 1's size into it, so every reader drew two identical columns whatever the user
         * entered - and a combined footing with two different columns could not be expressed at all. A surface that
         * needs a second column and finds none here must say it is not recorded, never borrow the first one's size.
         */
        val column2Size: Pair<Double, Double>? = null,
        val isCombined: Boolean = false,
        val distanceBetweenColumns: Double = 0.0,
        val reinforcementTopX: Int = 0,
        /**
         * The transverse bottom row of the footing, or null when the design holds none. It used to be an Int,
         * `transverseBarDiameter`, whose 0 was documented as "same as barDiameter": one value for two different
         * states, so every reader had to guess whether the design had a transverse row at the main diameter or no
         * transverse row at all - and the sheet and the schedule guessed "same as main". Stating the row makes both
         * cases expressible, and it is the shape the combined engines already carry (count, diameter, spacing).
         * Spacing 0 = the design does not carry a spacing for this row.
         */
        val transverseBottom: ReinforcementBar? = null,
        /**
         * The refusal, copied from the design result the engine produced: null unless the engine declined to design
         * this footing at all.
         *
         * A refused result is not a failed design and not a warning: nothing downstream may draw it, schedule it,
         * price it or save it. [isSafe] is false, and every reader that would show a design reads these first - a
         * warning beside a full sheet is the defect this field exists to end.
         */
        val refusalEn: String? = null,
        val refusalAr: String? = null,
        /** Top bar straight length (mm, cover to cover) and hook tail (mm, 0 = none); source text in [topLengthSource]. */
        val topBarLength: Double = 0.0,
        val topBarHookLength: Double = 0.0,
        val topLengthSource: String = "",
        /** The top mat's anchorage at the column, as one sentence: available against required, the basis, the verdict. */
        val topMatAnchorage: String? = null,
        /**
         * The bottom bars' tension development, as one sentence: each direction's available length against the length
         * it needs, which of the formula and the code minimum governed, and the clause.
         *
         * The bars that carry the footing's bending were the only ones no sheet asked about: the isolated sheet
         * printed a dowel's compression bond length, the combined sheet the top mat's anchorage, and the strap sheet
         * neither. Null means the check could not be formed - an undefined strength, diameter or code - and a sheet
         * that prints nothing for it is saying exactly that.
         */
        val bottomDevelopment: String? = null,
        /**
         * The top bar diameter the design states, mm, or 0 when it states none.
         *
         * It defaulted to 16, so a result with no top mat - or with a top count and no diameter - answered 16 mm to every
         * reader, and the schedule priced a bar nobody designed. A diameter is a fact about the design, so it is 0 unless
         * the design states one; [topRowStated] is the row itself, and it is what readers use.
         */
        val topBarDiameter: Int = 0,
        /**
         * The longitudinal top (hogging) row the design states, or null when it holds none.
         *
         * Same rule as [transverseBottom]: the row is stated or absent, never inferred. A count with no diameter is not a
         * row, and this shape says so without a reader having to combine three fields and guess.
         */
        val topRow: ReinforcementBar? = null,
        /**
         * The length per bar the design priced for each bottom group, mm: the number this result's steelWeight was computed from.
         * The schedule prices these lengths instead of assuming a cover-and-bend-up shape of its own.
         *
         * 0 means the length was not recorded, and the schedule then falls back to its own cover-and-bend-up length. Only two kinds of
         * result carry 0: one built by hand (a test, a migration default), and one saved before this field existed and read back
         * through its Parcelable default. All three engine paths that build a FootingResult - isolated, combined and strap - record it,
         * so a result that came out of a design never falls back.
         */
        val bottomBarDesignLengthXMm: Double = 0.0,
        val bottomBarDesignLengthYMm: Double = 0.0,
        val reinforcementTopY: Int = 0,
        val calculationSteps: @RawValue List<CalculationStep> = emptyList(),
        /** Minimum cover (mm) the engine used for the effective depth; drawings must show the same value. */
        val coverMm: Double = 70.0,
        /** Cube strength the design was run at, MPa. 0 = not recorded, and the sheet then prints no anchorage note rather than a
         *  sentence built from a missing strength. Carried on the result so a sheet reads the design's own strength instead of
         *  whatever the screen holds now. */
        val fcuMpa: Double = 0.0,
        /** Steel yield the design was run at, MPa. 0 = not recorded, as [fcuMpa]. */
        val fyMpa: Double = 0.0,
        /** Entered unfactored column load (kN) the bearing check used. Null on a record saved before this input existed: the basis is unknown, not reinterpreted. */
        val serviceLoadKn: Double? = null,
        /** Checks the engine could not compute (unsupported geometry). Not a failure and not a pass: the verdict stays pending, a computed failure still wins. */
        val assessmentIncomplete: List<String> = emptyList(),
        /**
         * The table the cover was read from, or null when no table gave it. A cover the user typed is his own input
         * and names itself in [coverRow] instead; a table the code prints is named, so a reader can check the number.
         */
        val coverTable: String? = null,
        /** The row of that table, or the basis when the cover was the user's own input. */
        val coverRow: String? = null
    ) : Parcelable {
        /**
         * The top row a reader may draw or price: [topRow] when the engine set it, otherwise the loose [reinforcementTopX]
         * and [topBarDiameter] when both are stated. Null when no diameter is stated.
         *
         * It exists so the readers - the schedule, the exported sheet, the screen drawing and the row sentences - share
         * one rule instead of each writing its own fallback, which is how the main diameter and the 16 mm default got
         * into a sheet. It substitutes nothing: no main diameter, no 16.
         */
        val topRowStated: ReinforcementBar?
            get() = topRow ?: if (reinforcementTopX > 0 && topBarDiameter > 0)
                ReinforcementBar(numBars = reinforcementTopX, diameter = topBarDiameter) else null
        /**
         * The transverse bottom row a reader may draw or price: [transverseBottom] when the engine set it, otherwise - for a
         * result that is not combined - the one mesh both ways an isolated pad is, read from the record's own [barsY] and
         * [barDiameter]. Null for a combined result that states no row, and for any record that states no count or diameter.
         *
         * This is not the substitution the row model removed. An isolated footing's transverse row IS the same mesh both
         * ways - that is how this class builds it - so those two stated fields already say what the row is, and a record
         * written before the row existed (a saved design, a hand-built one) still reads correctly. A combined result that
         * states no row prints none: its barsY and barDiameter describe the longitudinal mesh, and reusing them for the
         * transverse row is the fabrication this batch exists to stop.
         */
        val transverseRowStated: ReinforcementBar?
            get() = transverseBottom ?: if (!isCombined && barsY > 0 && barDiameter > 0)
                ReinforcementBar(numBars = barsY, diameter = barDiameter) else null
    }

    @Parcelize
    data class StrapFootingResult(
        /** The code the whole strap footing was designed under: both footings and the strap beam are one pass under one
         *  code, so the sheet reads this field rather than either footing's. Required, never defaulted. */
        val code: DesignCode,
        val footing1: FootingResult,
        val footing2: FootingResult,
        val strapBeamWidth: Double,
        val strapBeamDepth: Double,
        val strapTopReinforcement: ReinforcementBar,
        val strapBottomReinforcement: ReinforcementBar,
        val reactions: Pair<Double, Double>,
        val isSafe: Boolean,
        val concreteVolume: Double,
        val steelWeight: Double,
        val utilizationRatio: Double,
        val safetyChecks: List<DesignSafetyCheck> = emptyList(),
        /** The engine's own notes for this design: a substituted reaction, a thickness search that ran out, a flexure
         *  depth too small. Printed beside the checks so a row that did not run has a reason on the sheet. */
        val warnings: List<String> = emptyList(),
        /** English twin of [warnings], one string per warning at the same position. Null when the row predates the field. */
        val warningsEn: List<String>? = emptyList(),
        val calculationSteps: @RawValue List<CalculationStep> = emptyList(),
        /**
         * The one code note this result carries: where its cover came from. The engine writes a longer list and it is
         * deliberately not passed here - it holds the engine banner, the self-weight note and the reactions, which are
         * not this record's to print. A note no surface reads is worse than no note, so this field and the
         * calculationSteps entry above carry the same sentence to the two places a strap sheet reads.
         */
        val codeNotes: List<String> = emptyList(),
        /** Echoed from the engine so the drawing shows what was computed; 0 = not recorded (no sheet drawn). */
        val coverMm: Double = 0.0,
        val stirrupDiaMm: Double = 0.0,
        val stirrupSpacingMm: Double = 0.0,
        val col1WidthMm: Double = 0.0, val col1DepthMm: Double = 0.0,
        val col2WidthMm: Double = 0.0, val col2DepthMm: Double = 0.0,
        val distanceMm: Double = 0.0,
        /** The table the cover was read from, or null when no table gave it (a cover the user typed). */
        val coverTable: String? = null,
        /** The row of that table, or the basis when the cover was the user's own input. */
        val coverRow: String? = null,
        /** Cube strength the design was run at, MPa; 0 = not recorded and the sheet prints no anchorage note. */
        val fcuMpa: Double = 0.0,
        /** Steel yield the design was run at, MPa; 0 = not recorded, as [fcuMpa]. */
        val fyMpa: Double = 0.0
    ) : Parcelable

    @Parcelize
    data class SlabResult(
        val type: SlabType = SlabType.SOLID, val thickness: Double = 0.0,
        val reinforcementMain: ReinforcementBar = ReinforcementBar(), val reinforcementSecondary: ReinforcementBar = ReinforcementBar(),
        val isSafe: Boolean = false, val concreteVolume: Double = 0.0, val steelWeight: Double = 0.0,
        val cost: Double = 0.0, val code: DesignCode = DesignCode.ECP,
        /** Unit prices typed by the user (price per m3 of concrete, per kg of steel). Null = unpriced; cost is then 0.0. */
        val unitPriceConcrete: Double? = null, val unitPriceSteel: Double? = null,
        /**
         * The solid head and column width the waffle design ran with, mm, carried from the waffle engine's own result
         * so a drawing shows the member that was designed instead of a literal. 0.0 on every other slab type and on a
         * refusal, where the drawing's own fallback is the honest answer.
         */
        val solidHeadSizeMm: Double = 0.0, val columnWidthMm: Double = 0.0,
        val momentX: Double = 0.0, val momentY: Double = 0.0, val totalLoad: Double = 0.0,
        val punchingSafe: Boolean = true, val safetyChecks: List<DesignSafetyCheck> = emptyList(),
        val minThickness: Double = 0.0,
        override val utilizationRatio: Double = 0.0,
        /**
         * TRUE when [utilizationRatio] is a stand-in the engine could not measure (a failed or not-formed check),
         * not a demand over a capacity. The marker and the check's name are carried from the engine's own result so
         * a surface can print "n/a" and the named check instead of the stand-in as a percentage. Default FALSE so a
         * design restored from storage, which never stored the marker, reads exactly as it did when it was saved.
         */
        override val utilizationIsFailureMarker: Boolean = false,
        /** With the marker: the real ratio when the engine could still form one (a genuine overload keeps its
         *  percentage), else null. */
        override val utilizationMeasuredRatio: Double? = null,
        /** With the marker: the failed or not-formed check by name with its clause, so an n/a is never anonymous. */
        override val utilizationMarkerCheck: String? = null,
        val efficiencyScore: Double = 0.0,
        val suggestions: List<String> = emptyList(),
        val trimmerReinforcement: String = "",
        val steelWasteTons: Double = 0.0,
        val columnStripSteelX: String = "",
        val middleStripSteelX: String = "",
        val columnStripSteelY: String = "",
        val middleStripSteelY: String = "",
        val dropPanelWidth: Double = 0.0,
        val dropPanelThick: Double = 0.0,
        val punchingStressAtDrop: Double = 0.0,
        val calculationSteps: @RawValue List<CalculationStep> = emptyList(),
        val warnings: List<String> = emptyList(),
        /** English twin of [warnings], index-parallel; empty when the branch is not migrated (the sheet then prints
         *  [warnings]). The DXF sheet is English-only and reads this, never the Arabic display side. */
        val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
        val codeNotes: List<String> = emptyList(),
        /** Machine-readable material qualification carried through the generic
         * result and its persistence. Default FALSE (fail-closed): old saved
         * results and non-assessing branches read as unassessed, never as
         * qualified. Separate from the numeric flexure/shear checks. */
        val bondClassAssessed: Boolean = false,
        /** The caller's selected bar surface/bond class, carried for
         * traceability. NULL = predates this contract (legacy payload).
         * A non-null value is the SELECTION, not an assessment. */
        val barBondClass: com.civileg.app.domain.entities.BarBondClass? = null,
        /** Deflection/serviceability qualification; FALSE = not assessed
         * (explicit absence, not a pass), even with a declared bond class. */
        val serviceabilityAssessed: Boolean = false,
        /** Clear cover used by the engine for d; 0 = not recorded (legacy). The drawing must use this value. */
        val coverMm: Double = 0.0,
        /** Exposure class (ECP 203-2025 Table 4-13) the cover was taken for; 0 = not applicable/not recorded. */
        val exposureClass: Int = 0,
        /** Top mesh required for t > 160 mm (ECP 203-2025 6-2-1-2-3 item 9): provided bar, spacing 0 = none. */
        val topMeshBar: ReinforcementBar = ReinforcementBar(),
        val topMeshRequired: Double = 0.0,
        /** SBC/ACI two-way: the long direction carries no designed moment and As,min governs (Table 8.6.1.1). False for every one-way slab and for ECP, so the page never says "As,min governs" where it is not true. */
        val longAsMinGoverns: Boolean = false,
        /** The user answer used for the ECP deflection-exemption conditions (4-3-1-3-1); false = not confirmed. Kept so a saved result shows what it was computed with. */
        val deflectionConditionsConfirmed: Boolean = false,
        /** Structured assessed-failure flag from the hordi engine (see SlabDesignResult.assessedFailure). NULL = not reported. */
        val assessedFailure: Boolean? = null
    ) : Parcelable, UtilizationBearing {
        /** Engineering acceptance: numeric aggregate AND every qualification
         * dimension. Derived, never persisted — it cannot drift from its
         * components and legacy payloads can never carry it. FALSE for all
         * current results because serviceability is unassessed. */
        /** One verdict for the solid-slab page: every computed check passes AND serviceability is assessed. A failing check is a FAIL regardless of this. */
        val verdictComplete: Boolean
            get() = isSafe && serviceabilityAssessed

        /** Explicit three-state status for storage and lists: a false "safe" flag alone cannot tell a known failure from an incomplete assessment. */
        val assessment: SlabAssessment
            get() = when {
                // An assessed check that failed is a failure, and only that is. A result whose engine produced no
                // design at all (the ACI and SBC waffle paths) reports assessedFailure = false with isSafe = false,
                // and it must not read as a failed design: nothing was attempted, so nothing failed.
                assessedFailure == true -> SlabAssessment.FAIL
                // Legacy payloads did not carry assessedFailure. A stored false isSafe keeps the meaning it had when
                // it was written, so it still reads as FAIL rather than being downgraded on reopen.
                !isSafe && assessedFailure == null -> SlabAssessment.FAIL
                !isSafe -> SlabAssessment.NOT_ATTEMPTED
                !serviceabilityAssessed -> SlabAssessment.INCOMPLETE
                else -> SlabAssessment.COMPLETE
            }

        val engineeringAcceptance: Boolean
            get() = isSafe && bondClassAssessed && serviceabilityAssessed && barBondClass != null && barBondClass != com.civileg.app.domain.entities.BarBondClass.UNKNOWN
    }

    /** FAIL = a computed check fails (outranks everything); INCOMPLETE = every computed check passes but a required check is not assessed; COMPLETE = all required checks done and passing. */
    /** COMPLETE = every computed check passed and serviceability was assessed; INCOMPLETE = work was attempted and
     *  some checks did not run; FAIL = an assessed check failed; NOT_ATTEMPTED = the engine produced no design, so
     *  there is nothing to pass or fail. NOT_ATTEMPTED is a distinct state on purpose: a design nobody attempted is
     *  not the same fact as one where some checks ran, and a list must be able to tell them apart without prose. */
    enum class SlabAssessment { COMPLETE, INCOMPLETE, FAIL, NOT_ATTEMPTED }

    @Parcelize
    data class StairResult(
        val type: StairType, val thickness: Double,
        val reinforcement: ReinforcementBar, val distributionReinforcement: ReinforcementBar,
        val isSafe: Boolean, val concreteVolume: Double, val steelWeight: Double,
        val cost: Double, val code: DesignCode,
        val safetyChecks: List<DesignSafetyCheck> = emptyList(),
        val utilizationRatio: Double = 0.0,
        val mu: Double = 0.0,
        val wu: Double = 0.0,
        val span: Double = 0.0,
        val riser: Double = 0.0,
        val tread: Double = 0.0,
        val fcu: Double = 25.0,
        val fy: Double = 400.0,
        val suggestions: List<String> = emptyList(),
        val calculationSteps: @RawValue List<CalculationStep> = emptyList(),
        val stairWidthMm: Double = 1200.0,
        val supportCondition: StairSupportCondition = StairSupportCondition.UNSPECIFIED,
        val landingLengthMm: Double? = null,
        val landingWidthMm: Double? = null,
        val landingThicknessMm: Double? = null,
        val landingSpanDirection: LandingSpanDirection? = null,
        val analysisStatus: StairAnalysisStatus = StairAnalysisStatus.UNSUPPORTED_CASE,
        val analysisSpanM: Double = 0.0,
        val adoptedRunMm: Double = 0.0,
        val flightTopRebar: String = "",
        val landingRebar: String = "",
        val codeAcceptanceComplete: Boolean = false,
        val qualificationNotes: List<String> = emptyList(),
        val quantityReview: StairQuantityReview? = null,
        val barMaterialClassification: String = "UNDECLARED: fy alone does not identify bar surface/grade",
        val documentaryBasisLabel: String = "Edition verification incomplete",
        /** Measured flexure-row ratio (unclamped) or null; utilizationRatio below is a clamped legacy scalar and is not engineering data. */
        val flexureRatio: Double? = null,
        val flexureRatioBasis: String = "",
        /**
         * True when this result is not a design: it holds no engineering numbers, so nothing may be drawn,
         * saved, exported or billed. Two producers may set it and no others: the catch-all in
         * designStaircase, when the design body throws, and the input refusal that returns before the
         * design body runs (bars entered by hand on a lane that does not apply them). A third producer
         * needs a gate on every export path, so add one only together with that gate.
         */
        val calculationFailed: Boolean = false
    ) : Parcelable

    @Parcelize
    data class TankResult(
        val type: TankType, val length: Double, val width: Double, val height: Double,
        val wallThickness: Double, val baseThickness: Double,
        val wallReinforcement: ReinforcementBar, val baseReinforcement: ReinforcementBar = ReinforcementBar(spacing = 200.0, diameter = 12),
        val isSafe: Boolean, val concreteVolume: Double, val steelWeight: Double, val cost: Double, val code: DesignCode,
        val waterPressure: Double = 0.0, val soilPressure: Double = 0.0, val mu: Double = 0.0, val capacity: Double = 0.0,
        val safetyChecks: List<DesignSafetyCheck> = emptyList(),
        val alternatives: List<TankResult> = emptyList(),
        val isOptimal: Boolean = true,
        val utilizationRatio: Double = 0.0,
        val fcu: Double = 25.0,
        val fy: Double = 400.0,
        val suggestions: List<String> = emptyList(),
        val calculationSteps: @RawValue List<CalculationStep> = emptyList(),
        /** Cover used by the tank engines (mm); 0 = not recorded. */
        val coverMm: Double = 0.0,
        /**
         * The water depth the design used (mm); 0 = not recorded (a saved row). The sheet, the PDF drawing and the screen
         * draw the water level from this one number, so none of them re-derives it: the page floors the depth at 100 mm,
         * and "height - 300" is not that number for a tank between 300 and 400 mm tall.
         */
        val waterDepthMm: Double = 0.0,
        /** Wall bars by direction (rectangular: vertical = main, horizontal = distribution; circular: horizontal = hoop). */
        val wallVerticalBar: ReinforcementBar = ReinforcementBar(),
        val wallHorizontalBar: ReinforcementBar = ReinforcementBar(),
        /** False when part of the tank is outside the sourced scope (NOT ASSESSED). [isSafe] = no supported check failed. */
        val codeAcceptanceComplete: Boolean = true,
        /** Engine warnings (display) and their English twin for the sheet; index-parallel, English twin empty when not migrated. */
        val warnings: List<String> = emptyList(),
        val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
        /**
         * The clause and table lines the tank engine applied, in the engine's own wording; the sheet prints these through
         * [com.civileg.app.domain.calculations.base.TankSheetClauses]. Empty = the row predates the field (a restored design),
         * and the sheet then says so instead of printing a list kept beside the page.
         */
        val codeRefs: List<String> = emptyList(),
        /**
         * The anchorage and lap lengths the tank engine computed (mm); all zero = not recorded.
         *
         * Carried here because this class is its own copy of the tank result and the sheet reads this one: the DXF
         * section takes the lengths from it, and a view model that reached past this class to the engine result would
         * be reading a second source for the same design. Last in the list, so no existing positional construction of
         * this class shifts.
         */
        val bondLengths: TankBondLengths = TankBondLengths()
    ) : Parcelable {
        val wallThick: Double get() = wallThickness
        val baseThick: Double get() = baseThickness
        val capacityM3: Double get() = capacity
        val pressure: Double get() = waterPressure
        /** A real failed check outranks an incomplete assessment: UNSAFE, else ASSESSMENT INCOMPLETE, else SAFE. */
        val safetyCheck: String get() = TankVerdict.token(isSafe, codeAcceptanceComplete)

        /**
         * What a report or a sheet prints as the verdict: the token, with the app's review sentence when the assessment
         * is incomplete. It carries no engine reason - the reason is on the screen, in the row of the check that did
         * not run, and in the report's own check table - because the Status row of a document an engineer may hand
         * over is not the place for the app's internal limits.
         */
        val reportStatus: String get() = TankVerdict.report(isSafe, codeAcceptanceComplete)
        }

    @Parcelize
    data class RetainingWallResult(
        val height: Double, val stemThickness: Double, val baseWidth: Double,
        val stemTopThicknessMm: Double = 0.0, val baseThicknessMm: Double = 0.0,
        val toeLengthMm: Double = 0.0, val heelLengthMm: Double = 0.0,
        val stemReinforcement: ReinforcementBar, val baseReinforcement: ReinforcementBar,
        /** The bar diameter the stem steel was re-selected at. The page passes it and has no input for it. */
        val stemPreferredDiameterMm: Int = 0,
        val safetyChecks: List<DesignSafetyCheck> = emptyList(), val isSafe: Boolean,
        val concreteVolume: Double, val steelWeight: Double, val cost: Double, val code: DesignCode,
        val factorOfSafetyOverturning: Double = 2.0, val factorOfSafetySliding: Double = 1.5,
        val utilizationRatio: Double = 0.0,
        val muStem: Double = 0.0,
        /** The active thrust the factors were computed on, kN per m run, and the parts it is made of. */
        val pa: Double = 0.0,
        val paSoilKnPerM: Double = 0.0,
        val paSurchargeKnPerM: Double = 0.0,
        val paWaterKnPerM: Double = 0.0,
        /** The uniform surcharge the design ran with, kPa, as the engine received it. */
        val surchargeKpa: Double = 0.0,
        /**
         * The water table depth the design ran with, metres from the top of the wall. 0.0 on a record saved before
         * this field existed, which is honest: the page had no water-table input then, so those designs were dry.
         */
        val waterTableDepthM: Double = 0.0,
        /** Never assigned: the surcharge is a part of [pa] now, so a Ps line beside it would double-count. */
        val ps: Double = 0.0,
        val ka: Double = 0.0,
        /** The friction angle the design ran with, in degrees. Carried so a reader does not recover it from ka. */
        val frictionAngleDeg: Double = 0.0,
        val soilDensity: Double = 18.0,
        val fcu: Double = 25.0,
        val fy: Double = 400.0,
        val backfillAngle: Double = 30.0,
        /**
         * The base friction coefficient the design ran with. The page never asks for it, so it is the input's
         * default; the report prints it with the marker that says so rather than as a number that looks chosen.
         * It decides the sliding factor the report prints.
         */
        val baseFrictionCoeff: Double = 0.5,
        /** The allowable bearing pressure the design ran with, kPa. Same standing as [baseFrictionCoeff]. */
        val soilBearingCapacityKpa: Double = 200.0,
        val maxBearingPressure: Double = 0.0,
        val minBearingPressure: Double = 0.0,
        val bearingFS: Double = 0.0,
        val suggestions: List<String> = emptyList(),
        /**
         * The dimensions the app chose for itself, each with the sentence that says so. The page reads its geometry from
         * here, so the number and its disclosure are one field: a refactor cannot keep the number and drop the sentence.
         */
        val derivedGeometry: com.civileg.app.domain.calculations.base.RetainingWallDerivedGeometry.Geometry? = null,
        val calculationSteps: @RawValue List<CalculationStep> = emptyList(),
        // Geometry and bars the drawing needs, taken from the same values the engine designed with (mm). 0 / null = not recorded.
        val coverMm: Double = 0.0,
        val heelReinforcement: ReinforcementBar? = null,
        val stemDistribution: ReinforcementBar? = null,
        /**
         * The second vertical mesh, on the face opposite the design steel (ECP 203 6-5-2-6). Null on a code whose own
         * clause exempts a cantilever retaining wall, and on any result that carries no second mesh.
         */
        val stemInnerMesh: ReinforcementBar? = null,
        /** True when [steelWeight] sums designed bars (stem main, both faces, per m run); the bar schedule totals the whole wall. */
        val steelIsDesigned: Boolean = false
    ) : Parcelable {
        /**
         * The verdict a failing design carries, in the app's own words - the beam card's phrasing, reused word for word
         * so the same state reads the same way on every page: the failing checks named (at most three, each cut to 28
         * characters, then "and N more"), and the sheet called what it is.
         *
         * One source. The screen card, the sheet's title and notes, and the report all print this string rather than
         * each writing its own, so a design cannot be "NOT FOR CONSTRUCTION" on the sheet and safe on the card.
         *
         * Null on a design that passes: a passing sheet gains no line, and nothing here restates a pass.
         */
        val failVerdict: String?
            get() {
                val failing = safetyChecks.filter { !it.isSafe && !it.notAssessed }.map { it.name.take(28) }
                if (failing.isEmpty()) return null
                val shown = failing.take(3).joinToString("; ")
                val more = if (failing.size > 3) " and ${failing.size - 3} more" else ""
                return "PRELIMINARY - DESIGN FAILS: $shown$more. NOT FOR CONSTRUCTION"
            }

        /**
         * The basis this design rests on, in the words the sheet prints: which cover rule was used and whether it is the
         * app's value or a table's, and that the factor-of-safety limits and the passive reduction are the app's own.
         *
         * The fail verdict rides on the second line - the same verdict this class computes, not one re-derived by a
         * caller - so a failing design gains no extra sentence and a passing one is untouched.
         *
         * One list, read by the sheet, the page and the report. It lives here rather than in a caller because a second
         * composition is how the page and the sheet come to say different things about one design, and because the
         * report had no source for either sentence while they were composed inside the drawing summary.
         */
        /** The cover rule on its own, for the caller that prints the cover beside it rather than in a sentence. */
        val coverBasis: String
            get() = when (code) {
                DesignCode.ECP -> "EARTH CONTACT: APP VALUE, ECP 203 CLAUSE NOT VERIFIED"
                DesignCode.SBC -> "EARTH CONTACT: SBC 304 TABLE 20.6.1.3.1 (ACI 318 NUMBERING)"
                else -> "CAST AGAINST GROUND: ACI 318 TABLE 20.6.1.3.1"
            }

        val basisNotes: List<String>
            get() = listOf(
                "COVER ${"%.0f".format(coverMm)} mm $coverBasis.",
                "FS LIMITS AND PASSIVE REDUCTION ARE APP VALUES, NOT CODE CLAUSES." +
                    (failVerdict?.let { " $it" } ?: "")
            )
    }

    // SteelMemberResult moved to SteelEntities.kt

    @Parcelize
    data class SteelWarehouseResult(
        val span: Double, 
        val length: Double,
        val eaveHeight: Double, 
        val spacing: Double,
        val totalHeight: Double,
        val maxMoment: Double = 0.0,
        val maxShear: Double = 0.0,
        val columnSection: String, 
        val rafterSection: String,
        val purlinSection: String = "C100x50x2.5",
        val boltType: String = "A325 M20",
        val isSafe: Boolean = true, 
        val concreteVolume: Double = 0.0, 
        val steelWeight: Double = 0.0, 
        val cost: Double = 0.0,
        val code: DesignCode = DesignCode.ECP
    ) : Parcelable

    @Parcelize
    data class SeismicInput(
        val zone: Double, val importance: Double, val soilType: String,
        val height: Double, val totalWeight: Double, val systemType: String = "Frames", val reductionFactor: Double = 5.0
    ) : Parcelable

    @Parcelize
    data class SeismicResult(
        val baseShear: Double, val storyDrift: Double,
        val timePeriod: Double = 0.0,
        /**
         * Sa at T1, g. Null, never 0.0, when it was not computed: the page computes it from the design spectrum, and a
         * save path that cannot reach it stores null rather than a zero a reader would read as a value.
         */
        val spectralAcceleration: Double? = null,
        val forcesPerFloor: Map<Int, Double> = emptyMap(),
        val isSafe: Boolean, val code: DesignCode,
        /** "FAIL" = a source-supported check failed; "INCOMPLETE" = required checks not assessed. isSafe is false for both: do not display INCOMPLETE as a known failure. */
        val status: String = "INCOMPLETE",
        val zone: Double = 0.0,
        val importance: Double = 1.0,
        val reductionFactor: Double = 5.0,
        val totalWeight: Double = 0.0,
        val height: Double = 0.0,
        /**
         * The notes the design raised, as the page showed them, and their English twins - named as SeismicDesign.Result
         * names them. A row saved before these fields existed reads back with all four empty, which is not the same
         * thing as a design that raised no warning; the stored-design page tells the two apart (SavedNotes).
         */
        val governingWarnings: List<String> = emptyList(),
        val governingWarningsEn: List<String> = emptyList(),
        val warnings: List<String> = emptyList(),
        val warningsEn: List<String> = emptyList()
    ) : Parcelable

    // --- Steel Dictionary & Design ---

    fun getSteelSectionLibrary(): Map<String, List<SteelSectionType>> {
        fun iSections(rows: List<SteelTables.SectionProperties>) = rows.map { s ->
            SteelSectionType.ISection(h = s.depth, bf = s.width, tf = s.tf, tw = s.tw, grade = SteelGrade.ST37, customName = s.name)
        }

        val ipe = iSections(SteelTables.ipeSections)
        val hea = iSections(SteelTables.heaSections)
        val heb = iSections(SteelTables.hebSections)
        val wShapes = iSections(SteelTables.wShapeSections)

        val upn = SteelTables.upnSections.map { s ->
            SteelSectionType.CSection(h = s.depth, bf = s.width, tf = s.tf, tw = s.tw, grade = SteelGrade.ST37, customName = s.name)
        }

        val angles = SteelTables.angleSections.map { s ->
            SteelSectionType.LSection(legA = s.depth, legB = s.width, thickness = s.tf, grade = SteelGrade.ST37, customName = s.name)
        }

        val rhs = SteelTables.rhsSections.map { s ->
            SteelSectionType.RHS(width = s.width, height = s.depth, thickness = s.tf, grade = SteelGrade.ST37, customName = s.name)
        }

        val chs = listOf(
            SteelSectionType.CHS(outerDiameter = 114.3, thickness = 5.0, grade = SteelGrade.ST37, customName = "CHS 114.3x5.0"),
            SteelSectionType.CHS(outerDiameter = 139.7, thickness = 5.0, grade = SteelGrade.ST37, customName = "CHS 139.7x5.0"),
            SteelSectionType.CHS(outerDiameter = 168.3, thickness = 6.3, grade = SteelGrade.ST37, customName = "CHS 168.3x6.3"),
            SteelSectionType.CHS(outerDiameter = 193.7, thickness = 6.3, grade = SteelGrade.ST37, customName = "CHS 193.7x6.3"),
            SteelSectionType.CHS(outerDiameter = 219.1, thickness = 8.0, grade = SteelGrade.ST37, customName = "CHS 219.1x8.0"),
            SteelSectionType.CHS(outerDiameter = 273.0, thickness = 8.0, grade = SteelGrade.ST37, customName = "CHS 273.0x8.0"),
            SteelSectionType.CHS(outerDiameter = 323.9, thickness = 10.0, grade = SteelGrade.ST37, customName = "CHS 323.9x10.0")
        )

        val pipes = listOf(
            SteelSectionType.Pipe(outerDiameter = 88.9, wallThickness = 5.49, pipeSchedule = "Std", grade = SteelGrade.ST37, customName = "Pipe 3\" Std"),
            SteelSectionType.Pipe(outerDiameter = 114.3, wallThickness = 6.02, pipeSchedule = "Std", grade = SteelGrade.ST37, customName = "Pipe 4\" Std"),
            SteelSectionType.Pipe(outerDiameter = 168.3, wallThickness = 7.11, pipeSchedule = "Std", grade = SteelGrade.ST37, customName = "Pipe 6\" Std"),
            SteelSectionType.Pipe(outerDiameter = 219.1, wallThickness = 8.18, pipeSchedule = "Std", grade = SteelGrade.ST37, customName = "Pipe 8\" Std"),
            SteelSectionType.Pipe(outerDiameter = 273.0, wallThickness = 9.27, pipeSchedule = "Std", grade = SteelGrade.ST37, customName = "Pipe 10\" Std")
        )

        val tSections = listOf(
            SteelSectionType.TSection(flangeWidth = 100.0, flangeThickness = 8.0, webDepth = 100.0, webThickness = 6.0, grade = SteelGrade.ST37, customName = "T 100x100x8x6"),
            SteelSectionType.TSection(flangeWidth = 150.0, flangeThickness = 10.0, webDepth = 150.0, webThickness = 8.0, grade = SteelGrade.ST37, customName = "T 150x150x10x8"),
            SteelSectionType.TSection(flangeWidth = 200.0, flangeThickness = 12.0, webDepth = 200.0, webThickness = 10.0, grade = SteelGrade.ST37, customName = "T 200x200x12x10"),
            SteelSectionType.TSection(flangeWidth = 250.0, flangeThickness = 14.0, webDepth = 250.0, webThickness = 12.0, grade = SteelGrade.ST37, customName = "T 250x250x14x12")
        )

        val plateGirders = listOf(
            SteelSectionType.PlateGirder(h = 600.0, bfTop = 250.0, bfBot = 250.0, tfTop = 12.0, tfBot = 12.0, tw = 8.0, grade = SteelGrade.ST37, customName = "PG 600x250x12x8"),
            SteelSectionType.PlateGirder(h = 800.0, bfTop = 300.0, bfBot = 300.0, tfTop = 14.0, tfBot = 14.0, tw = 10.0, grade = SteelGrade.ST37, customName = "PG 800x300x14x10"),
            SteelSectionType.PlateGirder(h = 1000.0, bfTop = 350.0, bfBot = 350.0, tfTop = 16.0, tfBot = 16.0, tw = 12.0, grade = SteelGrade.ST37, customName = "PG 1000x350x16x12"),
            SteelSectionType.PlateGirder(h = 1200.0, bfTop = 400.0, bfBot = 400.0, tfTop = 20.0, tfBot = 20.0, tw = 14.0, grade = SteelGrade.ST37, customName = "PG 1200x400x20x14")
        )

        return linkedMapOf(
            "IPE (European I-Beams)" to ipe,
            "HEA (European Wide Flange)" to hea,
            "HEB (European Wide Flange)" to heb,
            "UPN (European Channels)" to upn,
            "Angles (L-Sections)" to angles,
            "RHS/SHS (Rectangular Hollow)" to rhs,
            "W (AISC Wide Flange)" to wShapes,
            "CHS (Circular Hollow)" to chs,
            "Pipes (ASTM A53)" to pipes,
            "T Sections" to tSections,
            "Plate Girders" to plateGirders
        )
    }

    fun calculateSteelMember(
        section: SteelSectionType,
        memberType: SteelMemberType,
        inputs: SteelInputs,
        code: DesignCode,
        /**
         * The connection at the end whose tension design is being asked for. Null means NOT KNOWN, and a tensile member
         * is then refused rather than designed on an assumed connection - the default is safe for that reason and only
         * that reason: an omitted argument can only ever produce a refusal, never a design. Compression ignores it.
         */
        connection: SteelMemberConnection? = null
    ): SteelMemberResult {
        // ── InputGuard (ADR-010) ──
        InputGuard.notNull("section", section)
        InputGuard.notNull("memberType", memberType)
        InputGuard.notNull("inputs", inputs)
        InputGuard.notNull("code", code)

        // P0-2: delegate to the code-specific domain engine so ECP / ACI / SBC produce
        // distinct, code-correct results (previously identical inline math for all codes,
        // with a KL/r unit bug injecting a spurious ×1000 factor).
        val domain = code
        val grade = inputs.grade
        // A member in tension is not a member with no axial force. This clamp used to run first, so a tensile force
        // became zero two lines before the dispatch could see it, and every steel member type was then designed as if
        // the force were not there. The tension branch returns above it; the clamp stays as a guard for the compression
        // paths, which are now only reached with a compressive or zero force.
        if (inputs.axialLoad < 0.0) {
            val demandKn = abs(inputs.axialLoad)
            val en = when {
                code == com.civileg.app.domain.entities.DesignCode.ECP ->
                    "In tension: this repository holds no ECP steel code text, so no ECP tension factors exist here. The tension design in this engine is the AISC 360 basis, which is not ECP's, so no verdict is given."
                connection == null ->
                    "In tension: the connection at the member end is not known, so the net area, the shear-lag factor and the block-shear plane cannot be formed. Rupture or block shear usually governs a tension member, so a verdict on the gross area alone would be a green light on the limit that does not govern: the member is not pronounced safe."
                abs(inputs.moment) > 1e-9 ->
                    "In tension with a moment: the tension design forms the axial force only, and combined tension and bending has no path in this engine. Designing the axial force alone would be a verdict on half the demand, so no verdict is given."
                else -> null
            }
            if (en != null) {
                val ar = "عضو في الشد: " + if (code == com.civileg.app.domain.entities.DesignCode.ECP)
                    "لا يوجد نص كود مصري للصلب في هذا المستودع، فلا تُصدر نتيجة أمان."
                else
                    "اتصال طرف العضو غير معروف، فلا يمكن تكوين المساحة الصافية ومعامل تأخر القص ومستوى انفصال الكتلة، ولا تُصدر نتيجة أمان."
                return steelMemberRefusal(section, memberType, ar, en)
            }
            // The design already exists: AISCSteelDesignEngine.designTensionMember forms the gross yielding, the net
            // rupture with the shear-lag factor by the table's cases, and the block shear, from the connection type
            // alone. SBC 306 adopts the same basis - the SBC engine says so in its own notes - so the SBC member is
            // designed on it too, and the code note names that.
            val tension = com.civileg.app.domain.calculations.aci.AISCSteelDesignEngine()
                .designTensionMember(section, grade, demandKn, connection!!.type)
            return SteelMemberResult(
                sectionType = section, memberType = memberType,
                axialCapacity = tension.designCapacity, flexuralCapacity = 0.0, shearCapacity = 0.0,
                utilizationRatio = tension.utilizationRatio,
                isSafe = tension.isSafe,
                connectionDesign = null, bucklingCheck = null,
                weight = section.weight, cost = 0.0,
                warnings = tension.warnings,
                warningsEn = tension.warningsEn,
                codeNotes = tension.codeNotes + listOf(
                    if (code == com.civileg.app.domain.entities.DesignCode.SBC)
                        "SBC member in tension: designed on the AISC 360 D2/D3/J4.3 basis the SBC engine adopts (the SBC 306 text is not held in this repository)"
                    else
                        "Tension member: AISC 360 D2/D3/J4.3, governing case: ${tension.governingCase}"
                )
            )
        }
        val Pu = inputs.axialLoad.coerceAtLeast(0.0)
        val Mu = inputs.moment.coerceAtLeast(0.0)
        val Vu = inputs.shear.coerceAtLeast(0.0)
        val Lmm = inputs.length.coerceAtLeast(1.0)
        val Lbmm = inputs.unbracedLength.coerceAtLeast(1.0)

        // Dispatch on the member type before the code branch. This engine has two member paths, a column
        // (compression, then the H1 interaction when a moment arrives with the axial force) and a beam
        // (flexure, shear, deflection), and not every member type the page offers is one of them.
        //
        // BRACING: the codes design a bracing member as a bracing member (Chapter C with the lambda limit, and
        // the bracing checks), and both steel engines already carry that design as designBracing, which nothing
        // in the app calls. Left on the beam path a bracing member came back with a beam verdict, no slenderness
        // limit and nothing on the screen saying the choice was ignored.
        //
        // A member in tension is not this dispatch's business at all: it returns above the clamp, because a tensile
        // force is a tension member rather than a member with no axial force.
        //
        // Both are refused with the reason rather than computed as something they are not: nothing is designed,
        // the result card says the member was not designed and why, and no sheet or report is produced for it.
        // GIRDERS keep the beam path on purpose: a girder is designed by the beam checks, so that is the design
        // rather than a missing one.
        when (memberType) {
            SteelMemberType.COLUMN, SteelMemberType.BEAM, SteelMemberType.GIRDERS -> Unit
            SteelMemberType.BRACING -> return steelMemberRefusal(
                section, memberType,
                "نوع العضو BRACING ليس له مسار تصميم بعد: رُفض العضو بدل إرجاع تصميم كمرة لا ينطبق عليه.",
                "Member type BRACING has no design path yet: the member is refused rather than returned with beam checks that do not apply to it."
            )
            // TRUSS_MEMBER: a two-force member, and both of its forces have a path. A tensile force never reaches
            // here - it returns on the tension path above - and a compressive one is a compression member, so it keeps
            // the column path with the H1 interaction, which is the check that governs it. BracingMemberRefusalTest
            // pins that a compressive truss member is designed rather than refused. Nothing here invents a truss
            // check; the member is designed by the path that fits the force it carries.
            SteelMemberType.TRUSS_MEMBER -> Unit
        }

        val designed = when (domain) {
            com.civileg.app.domain.entities.DesignCode.ECP ->
                designSteelMemberEcp(section, memberType, grade, Pu, Mu, Vu, Lmm, Lbmm)
            com.civileg.app.domain.entities.DesignCode.ACI ->
                designSteelMemberAisc(section, memberType, grade, Pu, Mu, Vu, Lmm, Lbmm)
            com.civileg.app.domain.entities.DesignCode.SBC ->
                designSteelMemberSbc(section, memberType, grade, Pu, Mu, Vu, Lmm, Lbmm)
        }
        // A girder keeps the beam path because a girder IS designed by the beam checks - that is the design, not a
        // missing one - but the page must not leave a reader to work out why a member labelled GIRDERS came back with a
        // beam verdict. The two labels produce the same numbers on the same inputs: the only read of memberType inside
        // the three design functions is `memberType == COLUMN || Pu > 0` for the buckling check, which is the same for
        // both, and the rest of it is the label the result carries. So the basis is stated rather than the label
        // silently ignored.
        return if (memberType == SteelMemberType.GIRDERS) designed.copy(
            codeNotes = designed.codeNotes + GIRDER_BEAM_BASIS_NOTE,
            warningsEn = designed.warningsEn + GIRDER_BEAM_BASIS_NOTE
        ) else designed
    }

    /**
     * The basis a GIRDERS member is designed on, printed wherever the notes are.
     *
     * Written as a fact about the design rather than an apology for a missing one: the beam checks are the girder's
     * checks, and the note exists because the page offers a chip that would otherwise look like it selected a different
     * calculation.
     */
    private val GIRDER_BEAM_BASIS_NOTE: String =
        "Member type GIRDERS: designed by the beam checks, which are the checks a girder is designed by in this " +
            "engine. There is no separate girder calculation, and none is missing."


    /**
     * A member this engine has no design path for: nothing is computed, and the reason travels to the card, which
     * prints [SteelMemberResult.refusal] verbatim in either locale, and to the English warnings the exports read.
     * The refusal text carries both languages because the card prints it as it is, not through the locale.
     */
    private fun steelMemberRefusal(
        section: SteelSectionType,
        memberType: SteelMemberType,
        ar: String,
        en: String
    ): SteelMemberResult = SteelMemberResult(
        sectionType = section, memberType = memberType,
        axialCapacity = 0.0, flexuralCapacity = 0.0, shearCapacity = 0.0, utilizationRatio = 0.0,
        isSafe = false, connectionDesign = null, bucklingCheck = null,
        weight = section.weight, cost = 0.0,
        warnings = listOf(ar), warningsEn = listOf(en), codeNotes = listOf(en),
        refusal = "$ar\n$en"
    )

    /** Capacity = reference demand ÷ utilization ratio measured at that reference demand. */
    private fun steelCapacityFromRatio(refDemand: Double, refRatio: Double): Double =
        if (refRatio > 1e-12) refDemand / refRatio else 0.0

    /** Map the entity section onto the ECP engine's SectionProperties (single source of truth). */
    private fun ecpSectionProperties(section: SteelSectionType): SteelDesignEngine.SectionProperties =
        SteelDesignEngine.SectionProperties(
            name = section.sectionName,
            h = section.depth, b = section.width,
            tw = section.webThickness, tf = section.flangeThickness,
            Ix = section.ix, Iy = section.iy,
            Zx = section.zx, Zy = section.zy,
            Sx = section.sx, Sy = section.sy,
            rx = section.rx, ry = section.ry,
            A = section.area, J = section.j
        )

    // ---- P1-6 / AUDIT 9.20 (b): engine-derived member end connection ----

    /** All three code engines expose the same designConnection entry point. */
    private fun designMemberConnection(
        code: DesignCode,
        connectionType: ConnectionType,
        appliedForce: Double,
        plateThickness: Double,
        grade: SteelGrade
    ): ConnectionDesignResult = when (code) {
        DesignCode.ECP ->
            SteelConnectionDesign().designConnection(connectionType, appliedForce, plateThickness, grade)
        DesignCode.ACI ->
            AISCSteelDesignEngine().designConnection(connectionType, appliedForce, plateThickness, grade)
        DesignCode.SBC ->
            SBCSteelDesignEngine().designConnection(connectionType, appliedForce, plateThickness, grade)
    }

    /**
     * Auto-size the member end connection from the actual end-force demand (AUDIT 9.20):
     * M20/Gr8.8 double-row bearing-type candidates with an increasing bolt count — the
     * first safe candidate wins; if none passes, the largest one is returned so the
     * drawing/PDF reports an honestly-unsafe connection with the engine's warnings.
     */
    private fun autoDesignMemberConnection(
        code: DesignCode,
        appliedForce: Double,
        plateThickness: Double,
        grade: SteelGrade
    ): ConnectionDesignResult {
        var last: ConnectionDesignResult? = null
        for (count in intArrayOf(4, 6, 8, 10)) {
            val candidate = ConnectionType.Bolted(
                boltDiameter = 20.0,
                boltGrade = BoltGrade.GRADE_8_8,
                numberOfBolts = count,
                boltPattern = BoltPattern.DOUBLE_ROW,
                connectionType = BoltConnectionType.BEARING
            )
            val r = designMemberConnection(code, candidate, appliedForce, plateThickness, grade)
            if (r.isSafe) return r
            last = r
        }
        // The loop always iterates at least once, so `last` is non-null here.
        return last!!
    }

    /**
     * End force (kN) the connection must transfer: axial, shear, or the equivalent
     * flange pair from the end moment (M / depth) — the worst case among them.
     */
    private fun memberEndForce(pu: Double, mu: Double, vu: Double, depthMm: Double): Double =
        maxOf(abs(pu), abs(vu), if (depthMm > 0.0) abs(mu) * 1000.0 / depthMm else 0.0)

    /** ECP 205 steel member — via ecp.SteelDesignEngine. */
    private fun designSteelMemberEcp(
        section: SteelSectionType, memberType: SteelMemberType, grade: SteelGrade,
        Pu: Double, Mu: Double, Vu: Double, Lmm: Double, Lbmm: Double
    ): SteelMemberResult {
        // A plate above the last band of Table 1.1 is a case the code does not answer: refuse with the reason, compute nothing.
        com.civileg.app.domain.calculations.ecp.EcpGradeBridge
            .refusal(grade, maxOf(section.webThickness, section.flangeThickness))?.let { (ar, en) ->
                return SteelMemberResult(
                    sectionType = section, memberType = memberType,
                    axialCapacity = 0.0, flexuralCapacity = 0.0, shearCapacity = 0.0, utilizationRatio = 0.0,
                    isSafe = false, connectionDesign = null, bucklingCheck = null,
                    weight = section.weight, cost = 0.0,
                    warnings = listOf(ar), warningsEn = listOf(en), codeNotes = listOf(ar),
                    refusal = ar
                )
            }
        val engine = SteelDesignEngine()
        val props = ecpSectionProperties(section)
        val ecpGrade = com.civileg.app.domain.calculations.ecp.EcpGradeBridge.engineGrade(grade)
        val warnings = mutableListOf<String>()
        // The English twin of every warning, from the engine's pair list; the export reads this one.
        val warningsEn = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // A slender section's flexural capacity needs an ECP 205 clause the engine does not implement
        // yet, so the member is refused with the reason rather than reported with zero capacities. The
        // result card prints the refusal where the ratio would be and omits the numbers, the same path
        // the thickness refusal above takes. codeNotes carries the English side, the list the exports
        // read; whether the steel sheet's note path renders it is not traced, so nothing here claims it.
        if (engine.slenderFlexureClause(props, ecpGrade) != null) {
            val ar = engine.slenderRefusalAr(props, ecpGrade)
            val en = engine.slenderRefusalEn(props, ecpGrade)
            return SteelMemberResult(
                sectionType = section, memberType = memberType,
                axialCapacity = 0.0, flexuralCapacity = 0.0, shearCapacity = 0.0, utilizationRatio = 0.0,
                isSafe = false, connectionDesign = null, bucklingCheck = null,
                weight = section.weight, cost = 0.0,
                warnings = listOf(ar), warningsEn = listOf(en), codeNotes = listOf(en),
                refusal = ar
            )
        }

        val mRef = max(Mu, 1.0)
        val vRef = max(Vu, 1.0)
        val beam = engine.designBeam(mRef, vRef, 0.0, Lmm, props, ecpGrade, Lbmm)
        val flexuralCapacity = steelCapacityFromRatio(mRef, beam.momentCheck.utilizationRatio)
        val shearCapacity = steelCapacityFromRatio(vRef, beam.shearCheck.utilizationRatio)

        val pRef = max(Pu, 1.0)
        val compression = engine.checkColumnCompression(pRef, props, ecpGrade, 1.0, Lmm)
        val axialCapacity = steelCapacityFromRatio(pRef, compression.axialCheck.utilizationRatio)

        val axialRatio = if (axialCapacity > 0) Pu / axialCapacity else 0.0
        val flexRatio = if (flexuralCapacity > 0) Mu / flexuralCapacity else 0.0
        val shearRatio = if (shearCapacity > 0) Vu / shearCapacity else 0.0
        // Axial force and moment together are judged by the interaction equation, not by the larger of
        // the two independent ratios: 0.60 axial + 0.60 flexure passes on max() and fails AISC H1-1a.
        // The ACI and SBC paths already reach their engines' checkCombinedLoading for this case.
        val combined = if (Pu > 0.0 && Mu > 0.0) {
            engine.checkColumnCombined(Pu, Mu, 0.0, props, ecpGrade, 1.0, Lmm, Lbmm)
        } else {
            null
        }
        val utilization = combined?.flexuralCheck?.utilizationRatio
            ?: max(axialRatio, max(flexRatio, shearRatio))

        warnings.addAll(beam.warnings)
        warnings.addAll(compression.warnings)
        warningsEn.addAll(beam.warningsEn.orEmpty())
        warningsEn.addAll(compression.warningsEn.orEmpty())
        codeNotes.addAll(beam.codeNotes)
        codeNotes.addAll(compression.codeNotes)
        if (combined != null) {
            warnings.addAll(combined.warnings)
            warningsEn.addAll(combined.warningsEn.orEmpty())
            codeNotes.addAll(combined.codeNotes)
            codeNotes.add("ECP 205 — utilization = the AISC H1 interaction = ${"%.3f".format(utilization)}")
        } else {
            codeNotes.add("ECP 205 — utilization = max(axial, flexure, shear) = ${"%.3f".format(utilization)}")
        }

        val bucklingCheck = if (memberType == SteelMemberType.COLUMN || Pu > 0) BucklingCheckResult(
            slendernessRatio = compression.slendernessRatio,
            criticalStress = 0.0,
            bucklingMode = BucklingMode.FLEXURAL,
            isSafe = compression.axialCheck.isSafe,
            codeReference = CodeReference.ECP.STEEL_COLUMN_COMPRESSION
        ) else null

        return SteelMemberResult(
            sectionType = section,
            memberType = memberType,
            axialCapacity = axialCapacity,
            flexuralCapacity = flexuralCapacity,
            shearCapacity = shearCapacity,
            utilizationRatio = utilization,
            isSafe = (combined?.isSafe ?: (utilization <= 1.0)) && beam.isSafe && compression.isSafe,
            connectionDesign = autoDesignMemberConnection(
                code = DesignCode.ECP,
                appliedForce = memberEndForce(Pu, Mu, Vu, section.depth),
                plateThickness = maxOf(section.webThickness, section.flangeThickness, 8.0),
                grade = grade
            ),
            bucklingCheck = bucklingCheck,
            deflectionCheck = null,
            weight = section.weight,
            cost = 0.0,
            warnings = warnings,
            warningsEn = warningsEn,
            codeNotes = codeNotes
        )
    }

    /** AISC 360 steel member — via aci.AISCSteelDesignEngine. */
    private fun designSteelMemberAisc(
        section: SteelSectionType, memberType: SteelMemberType, grade: SteelGrade,
        Pu: Double, Mu: Double, Vu: Double, Lmm: Double, Lbmm: Double
    ): SteelMemberResult {
        val engine = AISCSteelDesignEngine()
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val mRef = max(Mu, 1.0)
        val vRef = max(Vu, 1.0)
        val flex = engine.designFlexuralMember(section, grade, mRef, 0.0, vRef, 0.0, Lbmm, 1.0, false)
        val flexuralCapacity = flex.momentCapacityX
        val shearCapacity = flex.shearCapacityX

        val pRef = max(Pu, 1.0)
        val comp = engine.designCompressionMember(section, grade, pRef, 1.0, 1.0, Lmm, Lmm)
        val axialCapacity = comp.phiPn

        val axialRatio = if (axialCapacity > 0) Pu / axialCapacity else 0.0
        val flexRatio = if (flexuralCapacity > 0) Mu / flexuralCapacity else 0.0
        val shearRatio = if (shearCapacity > 0) Vu / shearCapacity else 0.0
        val utilization = if (Pu > 0 && Mu > 0)
            engine.checkCombinedLoading(Pu, Mu, 0.0, section, grade, 1.0, 1.0, Lmm, Lmm).interactionRatio
        else max(axialRatio, max(flexRatio, shearRatio))

        warnings.addAll(flex.warnings)
        warnings.addAll(comp.warnings)
        codeNotes.addAll(flex.codeNotes)
        codeNotes.addAll(comp.codeNotes)
        codeNotes.add("AISC 360 — utilization = ${"%.3f".format(utilization)}")

        val bucklingCheck = if (memberType == SteelMemberType.COLUMN || Pu > 0) BucklingCheckResult(
            slendernessRatio = comp.slendernessRatio,
            criticalStress = comp.Fcr,
            bucklingMode = BucklingMode.FLEXURAL,
            isSafe = comp.isSafe,
            codeReference = CodeReference.ACI.STEEL_COLUMN_COMPRESSION
        ) else null

        return SteelMemberResult(
            sectionType = section,
            memberType = memberType,
            axialCapacity = axialCapacity,
            flexuralCapacity = flexuralCapacity,
            shearCapacity = shearCapacity,
            utilizationRatio = utilization,
            isSafe = utilization <= 1.0 && flex.isSafe && comp.isSafe,
            connectionDesign = autoDesignMemberConnection(
                code = DesignCode.ACI,
                appliedForce = memberEndForce(Pu, Mu, Vu, section.depth),
                plateThickness = maxOf(section.webThickness, section.flangeThickness, 8.0),
                grade = grade
            ),
            bucklingCheck = bucklingCheck,
            deflectionCheck = null,
            weight = section.weight,
            cost = 0.0,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /** SBC 306 steel member — via sbc.SBCSteelDesignEngine. */
    private fun designSteelMemberSbc(
        section: SteelSectionType, memberType: SteelMemberType, grade: SteelGrade,
        Pu: Double, Mu: Double, Vu: Double, Lmm: Double, Lbmm: Double
    ): SteelMemberResult {
        // SBC 306 names no grades of its own, so an ECP 205 grade has no strength under it: refuse with the
        // reason instead of reading an ECP yield into an AISC-form check. The card and the report print it.
        SBCSteelDesignEngine.ecpGradeRefusal(grade)?.let { (ar, en) ->
            return SteelMemberResult(
                sectionType = section, memberType = memberType,
                axialCapacity = 0.0, flexuralCapacity = 0.0, shearCapacity = 0.0, utilizationRatio = 0.0,
                isSafe = false, connectionDesign = null, bucklingCheck = null,
                weight = section.weight, cost = 0.0,
                warnings = listOf(ar), warningsEn = listOf(en), codeNotes = listOf(ar),
                refusal = ar
            )
        }
        val engine = SBCSteelDesignEngine()
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val mRef = max(Mu, 1.0)
        val vRef = max(Vu, 1.0)
        val beam = engine.designBeam(section, grade, mRef, vRef, 0.0, Lmm, Lbmm, 1.0)
        val flexuralCapacity = beam.phiMn
        val shearCapacity = beam.phiVn

        val pRef = max(Pu, 1.0)
        val col = engine.designColumn(section, grade, pRef, 0.0, 0.0, 1.0, 1.0, Lmm, Lmm)
        val axialCapacity = col.phiPn

        val axialRatio = if (axialCapacity > 0) Pu / axialCapacity else 0.0
        val flexRatio = if (flexuralCapacity > 0) Mu / flexuralCapacity else 0.0
        val shearRatio = if (shearCapacity > 0) Vu / shearCapacity else 0.0
        val utilization = if (Pu > 0 && Mu > 0)
            engine.checkCombinedLoading(Pu, Mu, 0.0, section, grade, 1.0, 1.0, Lmm, Lmm).interactionRatio
        else max(axialRatio, max(flexRatio, shearRatio))

        warnings.addAll(beam.warnings)
        warnings.addAll(col.warnings)
        codeNotes.addAll(beam.codeNotes)
        codeNotes.addAll(col.codeNotes)
        codeNotes.add("SBC 306 — utilization = ${"%.3f".format(utilization)}")

        // No service live load is an input on the member page, so the deflection this run could compute is
        // measured against a load of zero: 0.0 mm against the allowable, printed as a pass over nothing.
        // No check is reported; the card and the report state that it was not run and why
        // (SteelDeflectionNotes), which is a different statement from a check that ran and passed.
        val deflectionCheck: DeflectionCheckResult? = null

        val bucklingCheck = if (memberType == SteelMemberType.COLUMN || Pu > 0) BucklingCheckResult(
            slendernessRatio = col.slendernessRatio,
            criticalStress = col.Fcr,
            bucklingMode = BucklingMode.FLEXURAL,
            isSafe = col.isSafe,
            codeReference = CodeReference.SBC.STEEL_COLUMN_COMPRESSION
        ) else null

        return SteelMemberResult(
            sectionType = section,
            memberType = memberType,
            axialCapacity = axialCapacity,
            flexuralCapacity = flexuralCapacity,
            shearCapacity = shearCapacity,
            utilizationRatio = utilization,
            isSafe = utilization <= 1.0 && beam.isSafe && col.isSafe,
            connectionDesign = autoDesignMemberConnection(
                code = DesignCode.ACI,
                appliedForce = memberEndForce(Pu, Mu, Vu, section.depth),
                plateThickness = maxOf(section.webThickness, section.flangeThickness, 8.0),
                grade = grade
            ),
            bucklingCheck = bucklingCheck,
            deflectionCheck = deflectionCheck,
            weight = section.weight,
            cost = 0.0,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /** (axialUtil, flexUtil, shearUtil) for a section under (Pu, Mu, Vu), by code. */
    private fun steelMemberUtilizations(
        section: SteelSectionType, grade: SteelGrade,
        Pu: Double, Mu: Double, Vu: Double, Lmm: Double, Lbmm: Double,
        domain: com.civileg.app.domain.entities.DesignCode
    ): Triple<Double, Double, Double> {
        val r = when (domain) {
            com.civileg.app.domain.entities.DesignCode.ECP ->
                designSteelMemberEcp(section, SteelMemberType.BEAM, grade, Pu, Mu, Vu, Lmm, Lbmm)
            com.civileg.app.domain.entities.DesignCode.ACI ->
                designSteelMemberAisc(section, SteelMemberType.BEAM, grade, Pu, Mu, Vu, Lmm, Lbmm)
            com.civileg.app.domain.entities.DesignCode.SBC ->
                designSteelMemberSbc(section, SteelMemberType.BEAM, grade, Pu, Mu, Vu, Lmm, Lbmm)
        }
        return Triple(
            if (r.axialCapacity > 0) Pu / r.axialCapacity else 0.0,
            if (r.flexuralCapacity > 0) Mu / r.flexuralCapacity else 0.0,
            if (r.shearCapacity > 0) Vu / r.shearCapacity else 0.0
        )
    }

    fun designSteelWarehouse(inputs: SteelWarehouseInputs): SteelWarehouseAnalysisResult {
        InputGuard.positive("span", inputs.span)
        InputGuard.positive("eaveHeight", inputs.eaveHeight)
        InputGuard.positive("baySpacing", inputs.baySpacing)
        InputGuard.positive("length", inputs.length)
        InputGuard.nonNegative("ridgeHeight", inputs.ridgeHeight)
        InputGuard.nonNegative("slope", inputs.slope)
        InputGuard.nonNegative("deadLoad", inputs.deadLoad)
        InputGuard.nonNegative("claddingWeight", inputs.claddingWeight)
        InputGuard.nonNegative("liveLoad", inputs.liveLoad)
        InputGuard.nonNegative("purlinSpacing", inputs.purlinSpacing)

        val span = inputs.span
        val eave = inputs.eaveHeight
        val ridge = inputs.ridgeHeight.takeIf { it > eave } ?: (eave + span * inputs.slope)
        val bay = inputs.baySpacing
        val length = inputs.length
        val rafterLen = sqrt((span / 2.0).pow(2) + (ridge - eave).pow(2))
        val numBays = max(1, (length / bay).roundToInt())
        val numFrames = numBays + 1

        // Roof dead load carried by the frame, kN/m2 of roof plan: the entered dead load, plus the cladding layer
        // the entity declares, plus the rafter's own weight. The rafter weight is the takeoff's own number
        // (rafWeightTons = 2 x rafterLen x A x 7850 kg/m3 for one frame, x numFrames), divided by the roof area it
        // covers, so it follows the section instead of being a constant and cannot drift from the weight printed.
        // It depends on the section, so the default-selection predicate below carries each candidate's own weight
        // and the design checks carry the chosen section's. Purlin self-weight, wind and snow are still excluded
        // (see notDesigned).
        val cladding = inputs.claddingWeight
        fun rafterSelfWeightKnM2(sec: SteelSectionType): Double =
            2.0 * rafterLen * sec.area * 7850.0 / 1e9 * numFrames * 9.80665 / (span * length)

        // The portal frame's gravity pair, from CodeProvisions: SBC 304-CR-2018 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L
        // (the reduced 1.2D + 1.6L of footnote [1] needs a special inspection professional the app cannot record),
        // ECP 1.4D + 1.6L, ACI 1.2D + 1.6L. This path had no code branch at all, so every portal frame, an SBC one
        // included, was sized on 1.2D + 1.6L whichever code the user had selected.
        val gravity = CodeProvisions.forCode(inputs.code)
        // No default column: none entered means the column is not designed (the former HEA 300 was an unchecked assumption).
        val colSection: SteelSectionType? = inputs.overrideColumnSection
        // Default rafter: the lightest IPE that passes deflection (L/250, service live load) and the flexure and
        // shear checks of the same member model used below, so the default case is not a built-in FAIL. When none of
        // the listed IPE passes, the largest is used and the result fails honestly. A user override is never replaced.
        val rafSection = inputs.overrideRafterSection ?: run {
            fun ipe(sp: com.civileg.app.utils.SteelTables.SectionProperties) = SteelSectionType.ISection(
                h = sp.depth, bf = sp.width, tf = sp.tf, tw = sp.tw, grade = SteelGrade.ST37, customName = sp.name)
            val allowSel = inputs.span * 1000.0 / 250.0
            val all = com.civileg.app.utils.SteelTables.ipeSections.map { ipe(it) }
            all.firstOrNull { sec ->
                // Each candidate is checked under its own self-weight, so the default pick is not chosen on a
                // lighter load than the one it is then verified against.
                val wuSel = (gravity.loadFactorDead * (inputs.deadLoad + cladding + rafterSelfWeightKnM2(sec)) +
                    gravity.loadFactorLive * inputs.liveLoad) * inputs.baySpacing
                val mSel = wuSel * inputs.span.pow(2) / 8.0
                val vSel = wuSel * inputs.span / 2.0
                val defl = 5.0 * (inputs.liveLoad * inputs.baySpacing) * inputs.span.pow(4) * 1e12 / (384.0 * 200000.0 * sec.ix)
                val (_, flex, shear) = steelMemberUtilizations(
                    sec, sec.grade, 0.0, mSel, vSel, inputs.span * 1000.0, inputs.baySpacing * 1000.0, inputs.code)
                defl <= allowSel && flex <= 1.0 && shear <= 1.0
            } ?: all.last()
        }
        // No default purlin: none entered means purlins are not designed.
        val purlinSection: SteelSectionType? = inputs.overridePurlinSection

        val rafterSelf = rafterSelfWeightKnM2(rafSection)
        val deadOnFrame = inputs.deadLoad + cladding + rafterSelf
        val wu = (gravity.loadFactorDead * deadOnFrame + gravity.loadFactorLive * inputs.liveLoad) * bay
        val maxMoment = wu * span.pow(2) / 8.0
        val maxShear = wu * span / 2.0
        val maxAxial = wu * span / 2.0
        val maxDeflection = 5.0 * (inputs.liveLoad * bay) * span.pow(4) * 1e12 / (384.0 * 200000.0 * rafSection.ix)
        val allowableDef = span * 1000.0 / 250.0

        val purlinSpacing = inputs.purlinSpacing.takeIf { it > 0 } ?: 1.5
        val purlinsPerRafter = ceil(rafterLen / purlinSpacing).toInt() * 2
        val totalPurlinLen = purlinsPerRafter * length

        val frameWeightTons = ((colSection?.let { 2 * eave * it.area * 7850.0 } ?: 0.0) + 2 * rafterLen * rafSection.area * 7850.0) / 1e9 * numFrames
        // Real per-member weights from section area (mm2) x length (mm) x 7850 kg/m3 -> tons
        val columnWeightTons = (colSection?.let { 2 * eave * it.area * 7850.0 } ?: 0.0) / 1e9 * numFrames
        val rafterWeightTons = 2 * rafterLen * rafSection.area * 7850.0 / 1e9 * numFrames
        val purlinWeightTons = if (purlinSection == null || !inputs.usePurlins) 0.0 else totalPurlinLen * (purlinSection.area * 7850.0 / 1e6) / 1000.0
        val totalWeightTons = frameWeightTons + purlinWeightTons

        val claddingArea = 2.0 * span * eave + 2.0 * length * eave + 2.0 * rafterLen * length
        val weightPerM2 = (totalWeightTons * 1000.0) / (span * length)
        // Cost is NOT ISSUED (null): no verified unit rate. The former 2.5/kg was an unsourced constant.

        // Code-specific, real-grade member checks (previously hardcoded fy=240 for every code/section).
        // Column: axial and shear only, and only for an ENTERED section. Frame moments are not analysed.
        val (colAxialUtil, _, colShearUtil) = if (colSection == null) Triple(0.0, 0.0, 0.0) else steelMemberUtilizations(
            colSection, colSection.grade, maxAxial, 0.0, maxShear, eave * 1000.0, eave * 1000.0, inputs.code
        )
        val (_, rafFlexUtil, rafShearUtil) = steelMemberUtilizations(
            rafSection, rafSection.grade, 0.0, maxMoment, maxShear, span * 1000.0, bay * 1000.0, inputs.code
        )

        // One verdict: deflection, rafter flexure and shear, and column axial/shear must all pass (utilisation <= 1.0).
        // The utilisations come from the existing code-specific member functions above; no new number is introduced.
        val frameChecksPass = maxDeflection <= allowableDef && rafFlexUtil <= 1.0 && rafShearUtil <= 1.0 &&
            colAxialUtil <= 1.0 && colShearUtil <= 1.0

        val mainFrame = MainFrameResult(
            columnSection = colSection, rafterSection = rafSection,
            maxMoment = maxMoment, maxShear = maxShear, maxAxial = maxAxial,
            maxDeflection = maxDeflection, allowableDeflection = allowableDef,
            isSafe = frameChecksPass,
            utilizationMoment = rafFlexUtil, // measured ratio, not clamped
            utilizationShear = max(rafShearUtil, colShearUtil),
            utilizationAxial = colAxialUtil
        )

        val secondary = SecondaryMembersResult(
            purlinSection = purlinSection, bracingSection = inputs.overrideBraceSection,
            purlinCount = purlinsPerRafter * numBays
        )

        val weldedConn = ConnectionType.Welded(weldType = WeldType.FILLET, weldSize = 8.0, weldLength = 200.0, electrodeType = ElectrodeType.E70XX)
        val boltedConn = ConnectionType.Bolted(boltDiameter = 20.0, boltGrade = BoltGrade.GRADE_8_8, numberOfBolts = 6, boltPattern = BoltPattern.DOUBLE_ROW, connectionType = BoltConnectionType.BEARING)

        // Connections are not designed by this analysis; the former list used a hardcoded
        // 400 kN / 1.2*M capacity with isSafe=true. Report none rather than invented values.
        val connections = emptyList<SteelConnectionDetail>()

        // Preliminary footing plan size: service vertical load per column / user bearing capacity.
        // P = (dead + live) kN/m2 x bay x span/2 + (steel weight per frame)/2, g = 9.80665 m/s2.
        // Steel weight per frame = total tons / frames; footing self-weight and cladding are not included.
        val soilQ = inputs.allowableSoilBearingKnM2
        val footing = if (soilQ == null || soilQ <= 0.0) {
            FootingPlanPreliminary(issued = false, reason = "NOT ISSUED: allowable soil bearing (kN/m2) is required")
        } else {
            // Service load per column: the same dead layers the frame is designed on (dead + cladding) and the live
            // load over the tributary roof, plus this column's share of the steel from the takeoff. The rafter weight
            // is already inside totalWeightTons, so rafterSelf is not added a second time here.
            val pService = (inputs.deadLoad + cladding + inputs.liveLoad) * bay * span / 2.0 + (totalWeightTons * 9.80665 / numFrames) / 2.0
            val area = pService / soilQ
            FootingPlanPreliminary(true, null, pService, soilQ, area, ceil(sqrt(area) * 1000.0 / 50.0) * 50.0)
        }

        val notDesigned = buildList {
            add("Dead load on the frame is D.L %.3f kN/m2 = entered %.3f + cladding %.3f + rafter self-weight %.3f; purlin self-weight, wind and snow are NOT in it".format(deadOnFrame, inputs.deadLoad, cladding, rafterSelf))
            add("Wind: NOT DESIGNED (SBC 301-CR-2018 Ch.26-28 not implemented; the entered wind speed is not used)")
            if (inputs.snowLoad > 0.0) {
                if (inputs.code == DesignCode.SBC) add("Snow input not used: SBC 301-CR-2018 Ch.7 states snow loads are not applicable to KSA")
                else add("Snow: NOT DESIGNED (the entered snow load is not used for ${inputs.code.displayName})")
            }
            add("Cost: NOT ISSUED (no verified unit rates)")
            if (colSection == null) add("Column: NOT DESIGNED (no section entered)")
            else add("Column: entered section, axial and shear checks only; bending and frame action are not analysed")
            if (purlinSection == null && inputs.usePurlins) add("Purlins: NOT DESIGNED (no section entered); purlin weight excluded")
            else if (purlinSection != null && inputs.usePurlins) add("Purlins: entered section, no purlin check is run")
            if (inputs.useBracing && inputs.overrideBraceSection == null) add("Bracing: NOT ISSUED (no brace section entered)")
            add("Connections, base plates and anchor bolts: NOT DESIGNED")
            add("Section properties come from a plate-model approximation of the shape (e.g. HEA 100 area 2000 vs catalog 2120 mm2), so weights and capacities are approximate, not a verified takeoff; local and lateral-torsional buckling are not checked")
            if (colSection == null || (purlinSection == null && inputs.usePurlins)) add("Steel weight and the footing self-weight share exclude the undesigned members")
        }

        return SteelWarehouseAnalysisResult(
            footingPreliminary = footing,
            bracing = com.civileg.app.domain.calculations.steel.WarehouseBracing.compute(
                bay, eave, numBays, inputs.overrideBraceSection, inputs.bracedBays, inputs.bracingLateralLoadKn,
                inputs.code, inputs.braceFyMpa, inputs.braceFuMpa, inputs.braceNetAreaMm2),
            mainFrame = mainFrame, secondaryMembers = secondary, connections = connections,
            totalWeight = totalWeightTons, totalCladdingArea = claddingArea, weightPerM2 = weightPerM2,
            resultsByCode = inputs.code.displayName, safetyStatus = frameChecksPass,
            recommendations = buildList {
                if (maxDeflection > allowableDef) add("Increase rafter section height to control deflection")
                if (rafFlexUtil > 1.0) add("Rafter flexure utilisation ${"%.2f".format(rafFlexUtil)} exceeds 1.0: increase the rafter section")
                if (rafShearUtil > 1.0) add("Rafter shear utilisation ${"%.2f".format(rafShearUtil)} exceeds 1.0: increase the rafter section")
                if (colAxialUtil > 1.0) add("Column axial utilisation ${"%.2f".format(colAxialUtil)} exceeds 1.0: increase the column section")
                if (colShearUtil > 1.0) add("Column shear utilisation ${"%.2f".format(colShearUtil)} exceeds 1.0: increase the column section")
            },
            materialTakeoff = buildMap {
                if (colSection != null) put("Columns (${colSection.sectionName})", columnWeightTons)
                put("Rafters (${rafSection.sectionName})", rafterWeightTons)
                if (purlinSection != null && inputs.usePurlins) put("Purlins (${purlinSection.sectionName})", purlinWeightTons)
            },
            notDesigned = notDesigned,
            weightBasis = listOfNotNull(if (colSection != null) "columns" else null, "rafters", if (purlinSection != null && inputs.usePurlins) "purlins" else null).joinToString(", ") + " only",
            estimatedTotalCost = null, costPerM2 = null
        )
    }

    /**
     * Pro wrapper (BoM + costing + ROI) over [designSteelWarehouse].
     *
     * InputGuard (ADR-010): every field this function touches (`span`, `length`, `deadLoad`,
     * `liveLoad`, `code`) is validated by [designSteelWarehouse] on line 1 of this body, before
     * any of them are read below — so there is deliberately no duplicate guard block here.
     */
    fun calculateSteelWarehousePro(inputs: SteelWarehouseInputs): SteelWarehouseProResult {
        val basicRes = designSteelWarehouse(inputs)
        // Weights come from the per-member takeoff of the design (tons). No unit rate is verified, so every BOM cost is 0.0 and
        // the cost is reported as NOT ISSUED in the notes; the former fixed 40/40/20 weight split and cost shares are removed.
        val takeoff = basicRes.materialTakeoff.entries.toList()
        val bom = takeoff.map { e ->
            val cat = when {
                e.key.startsWith("Columns") -> "Structural Columns"
                e.key.startsWith("Rafters") -> "Structural Beams"
                else -> "Secondary Members"
            }
            BOMItem(e.key, cat, e.value, "Tons", e.value * 1000.0, null)
        }
        return SteelWarehouseProResult(
            codeName = inputs.code.displayName,
            tributaryAreaM2 = inputs.span * inputs.length,
            serviceLoadKnM2 = inputs.deadLoad + inputs.claddingWeight + inputs.liveLoad,
            frameReactionKn = basicRes.mainFrame.maxAxial,
            baseShearKn = basicRes.mainFrame.maxShear,
            maxMomentKnM = basicRes.mainFrame.maxMoment,
            maxAxialKn = basicRes.mainFrame.maxAxial,
            maxShearKn = basicRes.mainFrame.maxShear,
            driftMm = basicRes.mainFrame.maxDeflection,
            utilization = basicRes.mainFrame.utilizationMoment,
            compressionZone = "Top Flange in Midspan",
            tensionZone = "Bottom Flange in Midspan",
            notes = listOf("Design performed according to ${inputs.code.displayName}", "Cost: NOT ISSUED (no verified unit rates)", "Weights are PARTIAL (${basicRes.weightBasis}) and approximate (plate-model section areas, not catalog weights)") + basicRes.notDesigned,
            billOfMaterials = bom,
            totalCost = null // NOT ISSUED: no verified unit rates
        )
    }

    fun designColumn(
        width: Double, depth: Double, pu: Double, mx: Double = 0.0, my: Double = 0.0,
        fcu: Double, fy: Double, code: DesignCode, isCircular: Boolean = false, connectedSlab: String = "SOLID",
        hasCap: Boolean = false, clearHeight: Double = 3000.0, preferredDiameter: Int = 16,
        autoOptimize: Boolean = true, manualNumBars: Int? = null, autoIncludeSelfWeight: Boolean = true, isSeismic: Boolean = false,
        /**
         * ECP slenderness inputs (6-4-2, 6-4-5). A null bracing condition or a null end ratio refuses the column: the
         * rows and the steel are still computed, but no slenderness, no second-order moment and no verdict are reported,
         * because He decides whether a second-order moment exists at all. Nothing here is defaulted to a design
         * decision: a default bracing condition is the most dangerous shape a default can take on this page.
         * alpha1 / alpha2 are the two end ratios of Eq 6-35, 1 fully fixed to 10 hinged (clamped in EcpColumnRules).
         */
        bracing: ColumnBracing? = null, alpha1: Double? = null, alpha2: Double? = null,
        /**
         * Out-of-plane effective length, mm, when the user declares one. Null means nothing is declared for that
         * direction: the member's own length is used, which is what the member physically has with nothing bracing it
         * there, and the row says so in words. This is a computed value the user may override, not a field the page
         * demands: the two-direction case that used to read short (braced in plane, nothing out of plane) now forms its
         * own ratio without the engineer entering anything.
         */
        heOutOfPlaneMm: Double? = null,
        /**
         * Inclination of the member from vertical, in degrees, and whether it leans against the horizontal direction of
         * the frame. 0 is a vertical column and nothing below changes. For an inclined member the entered Pu is the
         * VERTICAL load and the entered clearHeight is the VERTICAL clear height: the design force is resolved onto the
         * axis (N = Nv cos(theta)) and the member length along the axis is the clear height divided by cos(theta), so the
         * self-weight, Ho, the tie count and the quantities are all measured along the member.
         */
        inclinationDeg: Double = 0.0, leanAgainstH: Boolean = false,
        /**
         * Horizontal force at the top of the member, kN, positive towards the frame's horizontal direction. It acts in
         * the plane of lean with the vertical load, so statics puts its component H·cos(theta) on the section shear and
         * takes s·H·sin(theta) off the axial force. 0 leaves a vertical column exactly as it was, where the entered
         * horizontal force is simply the shear on the section.
         */
        horizontalKn: Double = 0.0,
        /**
         * ECP cover inputs: the exposure class of the tension surface and the durability row from Tables 2-21 to
         * 2-23, both chosen by the engineer. Null leaves the engine constant (ColumnCover.mm) in place, which is what
         * every other code and every older caller reads. The ECP page supplies it, so the flat 40 mm stops being the
         * answer there and the card can print the table and the row it read.
         */
        ecpCover: com.civileg.app.domain.calculations.exposure.EcpColumnInputs? = null,
        /**
         * Where the column sits in the plan, which sets the maximum longitudinal steel of ECP 203-2025 6-4-7 (ب): 4 per
         * cent of Ag at an interior column, 5 at an edge and 6 at a corner. Null means the page has not asked. The
         * interior limit then applies - the strictest of the three - and a note on the result says no position was
         * entered, so the engineer is never shown a limit whose position he did not choose. ACI 318 and SBC 304 carry
         * no such table, and this parameter changes nothing for them.
         */
        columnPosition: com.civileg.app.domain.calculations.ecp.EcpColumnRules.Position? = null,
        /**
         * beta_dns, ACI 318 / SBC 304 6.6.4.4.4: the ratio of the maximum factored sustained axial load to the maximum
         * factored axial load for the same combination, for the second-order magnifier on this path. An input with the
         * same 1.0 default the advanced column pages carry - the conservative end, a larger beta_dns giving a smaller
         * (EI)eff and a larger delta - instead of the constant this path used to bake in.
         */
        betaDns: Double = 1.0
    ): ColumnResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        // ECP 203-2025 4-2-1-5 item 4 caps a column's longitudinal steel at 420 N/mm2, and the same cap is in
        // the fy and fyp definitions of the symbol list of 4-2-1-3. Refuse rather than cap: a capped 500 grade
        // reports a design for a bar the engineer did not enter, and the cap would have to be carried by every
        // equation that reads fy, not by the axial check alone.
        if (EcpColumnRules.columnFyRefused(code, fy)) {
            throw IllegalArgumentException(EcpColumnRules.columnFyAboveLimit(fy))
        }
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.nonNegative("pu", pu)
        InputGuard.nonNegative("horizontalKn", horizontalKn)
        InputGuard.nonNegative("mx", mx)
        InputGuard.nonNegative("my", my)
        InputGuard.positive("clearHeight", clearHeight)
        // The page requires a positive integer diameter in both modes (FormValidator POSITIVE_INT, default 16) and
        // passes it on the automatic call as well, so a zero here is a caller that invented one, not an automatic
        // design. Refuse it: in automatic mode the value is otherwise unused, and a zero would be ignored silently.
        InputGuard.positive("preferredDiameter", preferredDiameter)

        // Custom bars: the count and diameter are applied to the engine's own required steel below, so every capacity
        // check uses the chosen steel. The fit rules (ColumnBarFit) are checked by the caller before this point.
        val manualBars: Int? = if (!autoOptimize) manualNumBars else null
        require(autoOptimize || manualBars != null) { "Custom reinforcement needs a bar count." }
        val domainCode = code
        // One cover for the whole design: the number the steel is sized on is the number the moment capacity is checked
        // on and the number the sheet prints. ECP with the page's exposure class and durability row reads it from
        // Table 4-13 and the clause 2-4-3-2-7 floor; every other code, and an ECP call that supplied nothing, keeps the
        // engine constant.
        fun resolvedCoverMm(largestBarMm: Double): Double =
            if (domainCode == DesignCode.ECP && ecpCover != null) {
                (com.civileg.app.domain.calculations.exposure.EcpColumnCover.cover(
                    ecpCover.exposureClass,
                    ecpCover.fcuNmm2,
                    largestBarMm,
                    ecpCover.durability,
                    com.civileg.app.domain.calculations.exposure.EcpCoverGroup.GENERAL
                ) as? com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover)?.mm
                    ?: com.civileg.app.domain.calculations.column.ColumnCover.mm(domainCode)
            } else com.civileg.app.domain.calculations.column.ColumnCover.mm(domainCode)
        var designCoverMm = resolvedCoverMm(preferredDiameter.toDouble())
        var engine = CalculationFactory.getColumnDesign(domainCode, coverMm = designCoverMm)

        val grossArea = if (isCircular) PI * width * width / 4.0 else width * depth

        // ── Inclination: the member axis against the vertical ──
        // theta is measured from vertical. N = Nv cos(theta) - s H sin(theta) and V = H cos(theta) + s Nv sin(theta) for a
        // global vertical load Nv and a horizontal H at the top; the page enters Nv only, so H = 0 here and the axial force
        // is Nv cos(theta) while the vertical load alone puts V = s Nv sin(theta) of shear on the section. M is the entered
        // moment about the axis and is not resolved: it is already a moment about the section.
        require(inclinationDeg >= 0.0 && inclinationDeg < 90.0) { "Inclination from vertical must be at least 0 and below 90 degrees." }
        val inclinationRad = if (inclinationDeg > 0.0) Math.toRadians(inclinationDeg) else 0.0
        val cosTheta = cos(inclinationRad)
        val sinTheta = sin(inclinationRad)
        val leanSign = if (leanAgainstH) -1.0 else 1.0
        val inclined = inclinationDeg > 0.0
        // The member is longer than the storey it spans: the vertical clear height divided by cos(theta).
        val memberLengthMm = clearHeight / cosTheta
        // A horizontal force at the top acts in the same plane as the vertical load: it adds H cos(theta) to the section
        // shear and takes s H sin(theta) off the axial force. With H = 0 both reduce to the vertical-only expressions,
        // so a page that enters no horizontal force produces exactly the numbers it produced before the input existed.
        val axialOnAxisKn = pu * cosTheta - leanSign * horizontalKn * sinTheta
        val shearOnAxisKn = horizontalKn * cosTheta + leanSign * pu * sinTheta

        // ── Design axial load: include the column's own factored self-weight ──
        // The screen input is the load delivered by the superstructure; the column's own
        // weight is a dead action and must be factored by the code's dead-load factor.
        val selfWeightKn = 25.0 * grossArea * memberLengthMm / 1e9
        // SBC 304-CR-18 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L, so a dead action takes 1.4 for SBC as for ECP.
        // The factor comes from DesignCode, so this site cannot drift from the code provisions again.
        val deadFactor = domainCode.getDeadLoadFactor()
        val puDesign = axialOnAxisKn + if (autoIncludeSelfWeight) deadFactor * selfWeightKn else 0.0

        // ── Slenderness (ECP 203-2025 6-4-4 / 6-4-5) ──
        // ACI 318 §6.2.5 / SBC 304 keep their own limit, 22, and their own k = 1.0 assumption (see the magnifier below).
        val minDimension = if (isCircular) width else min(width, depth)
        // ECP is compared on the code's own definitions (6-4-4): lambda_t = He/t with t the SMALLER side of
        // a rectangular section (the weaker axis governs), lambda_D = He/D for a circular one. lambda_i (He/i, general
        // sections) is not used and nothing is converted between definitions.
        // ACI and SBC compare lambda = K Lu / r, and r is the section's own: D/4 for a solid circle, side/sqrt(12) for a
        // rectangle. The rectangle's form on a circle overstates r by 15.5 per cent and understates lambda by 13.4, which
        // drops the second-order moment on a column the code calls slender.
        val radiusOfGyration = when {
            domainCode == DesignCode.ECP -> minDimension
            isCircular -> width / 4.0
            else -> minDimension / sqrt(12.0)
        }
        // ECP 6-4-1 (ج): a member whose factored axial load does not exceed 0.04 fcu Ac is not subject to the Table 6-7 / 6-8 limits.
        // 6-4-1 (ج): the slenderness exemption. Tables 6-7 and 6-8 do not apply to a member whose maximum compression is
        // not more than 0.04 fcu Ac.
        //
        // The same number sits in another clause with another purpose: 4-2-1-3 (ج) uses Pu(applied) not
        // above 0.04 fcu Ac (Eq [4-10]) to allow the moment to be ignored and the section designed on e_min of Eq [4-11].
        // Both are right; they are not interchangeable. Reading the 0.04 fcu Ac test in this engine as the 4-2-1-3 one, or
        // the other way round, changes which check it exempts. The clause is named here and at the other site so neither
        // reader has to work it out from the number.
        val ecpLowAxial = domainCode == DesignCode.ECP && puDesign * 1000.0 <= 0.04 * fcu * grossArea
        // The two ECP inputs, and what is missing when the row cannot be assessed. Decided from what the ENGINE was given,
        // never from the page state: one source, so the row and the numbers cannot disagree.
        // ACI 318 and SBC 304 do not form He another way: their path takes k = 1.0 for a nonsway frame and Cm = 1.0,
        // and both of those ARE the answer to the bracing question. So the question is an input for them too: ECP needs
        // it with the end conditions to form He by 6-4-5, they need it to know whether k = 1.0 applies at all.
        val slendernessMissingKeys = when (domainCode) {
            DesignCode.ECP -> ColumnSlendernessInputs.missingKeys(bracing, alpha1, alpha2)
            else -> if (bracing == null) listOf(ColumnSlendernessInputs.KEY_BRACING) else emptyList()
        }
        val slendernessAssessed = slendernessMissingKeys.isEmpty()
        // A column is not designed without the bracing condition and the end condition. They decide He, He decides the
        // slenderness, and the slenderness decides whether a second-order moment exists, so a design that completes without
        // them is a design on inputs the engineer did not give. The default that sat underneath them was braced with alpha
        // not applied: alpha defaults to 10, which is the conservative end for He, but the same default also selects the
        // braced limit of Table 6-7 (15) over the unbraced one (10) and the shorter Eq 6-33 over Eq 6-34. Conservative on one
        // term, unconservative on the outcome, which is the most dangerous shape a default can take. It cannot stand in.
        // The sway magnifier (the sway provisions of ACI 318 6.6.4 and the same provisions of SBC 304) is not formed on
        // that path, so an unbraced column is refused rather than checked against the nonsway k = 1.0 and Cm = 1.0: k = 1.0
        // is the smallest k, so it gives the largest Pcr and the smallest delta, and a sway column checked with it is
        // under-designed by an amount the reader cannot see. This is a limit of this engine, not a prohibition in the code.
        val swayMagnifierNotImplemented = domainCode != DesignCode.ECP && bracing == ColumnBracing.Unbraced
        val slendernessRefused = !slendernessAssessed || swayMagnifierNotImplemented
        // The words the rows and the calculation sheet use when the slenderness was not checked: which input is missing
        // and what it is for. One string, so the page cannot say it three ways. The row's state chip already reads
        // "DID NOT RUN", so the reason does not repeat that; it says what is missing and why it matters.
        // Bilingual, like the biaxial refusal: the reader reads Arabic first, and a sentence explaining why his
        // column was not checked is no use to him in English alone.
        val slendernessRefusalReason: String? = when {
            !slendernessRefused -> null
            swayMagnifierNotImplemented ->
                "The bracing condition is unbraced, and this engine forms the second-order moment of a nonsway frame only " +
                    "(k = 1.0, Cm = 1.0). It cannot form the sway magnifier, so the slenderness and the second-order moment " +
                    "of this column were not checked. This is a limit of the engine, not a prohibition in the code: a sway " +
                    "column is designed by the code's own sway provisions, which this engine does not form yet." +
                    " / حالة التدعيم غير مدعومة، وهذا المحرك يكوّن عزم الرتبة الثانية للإطار غير المتأرجح فقط (k = 1.0 و Cm = 1.0)، " +
                    "فلا يكوّن معامل التضخيم للإطار المتأرجح، ولذلك لم يتم فحص نحافة هذا العمود ولا عزمه من الرتبة الثانية. " +
                    "هذا حد في المحرك لا حظر في الكود: العمود المتأرجح يصممه الكود ببنوده الخاصة للإطارات المتأرجحة، وهي ما لا يكوّنه المحرك بعد."
            domainCode != DesignCode.ECP ->
                "The bracing condition (braced / unbraced) was not entered. ACI 318 and SBC 304 take k = 1.0 for a " +
                    "nonsway frame and Cm = 1.0, and both of those are answers to this question, so the slenderness and " +
                    "the second-order moment of this column were not checked. Nothing is assumed in their place." +
                    " / لم تُدخل حالة التدعيم (مدعوم / غير مدعوم). يأخذ ACI 318 و SBC 304 قيمة k = 1.0 للإطار غير المتأرجح " +
                    "و Cm = 1.0، وكلتاهما إجابة عن هذا السؤال، لذلك لم يتم فحص نحافة هذا العمود ولا عزمه من الرتبة الثانية. " +
                    "ولا يُفترض شيء بدلاً منهما."
            else -> {
            val missingEn = slendernessMissingKeys.joinToString(" and ") {
                if (it == ColumnSlendernessInputs.KEY_BRACING) "The bracing condition (braced / unbraced)"
                else "The end condition (fixed / pinned at each end)"
            }
            val missingAr = slendernessMissingKeys.joinToString(" و") {
                if (it == ColumnSlendernessInputs.KEY_BRACING) "حالة التدعيم (مدعوم / غير مدعوم)"
                else "حالة الطرفين (مثبت / مفصلي عند كل طرف)"
            }
            val many = slendernessMissingKeys.size > 1
            missingEn + (if (many) " were not entered." else " was not entered.") +
                " ECP 203 6-4-5 needs both to form the effective length He, and He decides whether a second-order moment exists, so the slenderness of this column was not checked." +
                " / " + missingAr + (if (many) " لم تُدخل." else " لم يُدخل.") +
                " يحتاج البند 6-4-5 من الكود المصري 203 إلى الاثنين لتكوين الطول الفعّال He، وHe يحدد وجود عزم من الرتبة الثانية، لذلك لم يتم فحص نحافة هذا العمود."
            }
        }
        val bracedAssumed = bracing != ColumnBracing.Unbraced
        // He from Eq 6-33 (braced) / 6-34 (unbraced), Ho the CLEAR height (6-4-5-1), alpha clamped to 1..10. A refused
        // slenderness does not form He at all: the length below is then only what the row would have used, the rows that
        // carry it are printed as checks that did not run, and the warning says which input is missing.
        val effectiveLengthMm = if (domainCode == DesignCode.ECP && slendernessAssessed) {
            if (bracedAssumed) EcpColumnRules.effectiveLengthBraced(memberLengthMm, alpha1 ?: 10.0, alpha2 ?: 10.0)
            else EcpColumnRules.effectiveLengthUnbraced(memberLengthMm, alpha1 ?: 10.0, alpha2 ?: 10.0)
        } else memberLengthMm
        // The limits, the lambda comparison and the band come from the classifier's standalone entry, which asks
        // EcpColumnRules for the pair: the columns page and the frame page cannot drift apart on Table 6-7 or Table 6-8,
        // and no limit number is written in this engine.
        // Two directions, two ratios. The in-plane He is the one Eq 6-33 / 6-34 gave; the out-of-plane He is what the
        // user declared, or the member's own length when nothing was, and the row says which. One ratio on the smaller
        // side would give the governing NUMBER but never the governing DIRECTION, and it cannot express a column braced
        // in plane with nothing bracing it out of plane: there the two effective lengths are different quantities.
        val heOutOfPlaneUsedMm = heOutOfPlaneMm?.takeIf { it > 0.0 } ?: memberLengthMm
        val heOutOfPlaneDeclared = heOutOfPlaneMm != null && heOutOfPlaneMm > 0.0
        val ecpAxes = if (domainCode == DesignCode.ECP)
            SlendernessClassifier.classifyBothAxes(
                hoMm = memberLengthMm,
                heInPlaneMm = effectiveLengthMm,
                heOutOfPlaneMm = heOutOfPlaneUsedMm,
                depthMm = if (isCircular) width else depth,
                widthMm = width,
                braced = bracedAssumed, exemptSmallAxial = ecpLowAxial, circular = isCircular
            ) else null
        // Everything below reads the governing axis, so the band, the verdict and the second-order pass are unchanged in
        // value from the one-ratio form: the governing ratio is the same number. What is new is that it is named.
        val ecpCheck = ecpAxes?.let { axes ->
            when (axes.governing) {
                SlendernessClassifier.SlendernessAxis.Y -> axes.aboutY
                SlendernessClassifier.SlendernessAxis.NONE -> null
                else -> axes.aboutX
            }
        }
        val slenderness = if (ecpCheck != null) ecpCheck.lambda else effectiveLengthMm / radiusOfGyration.coerceAtLeast(1.0)
        val slendernessLimit = if (ecpCheck != null) ecpCheck.shortLimit else 22.0
        // A ratio was formed only when the row ran and the classifier did not refuse the geometry (a zero side, a zero
        // effective length or a zero clear height). Both refusals leave the ratio and the band null: nothing in their
        // place, because a 0.0 prints as a computed ratio and a band prints as a verdict on a check that never ran.
        val slendernessFormed = !slendernessRefused && (ecpCheck == null || ecpCheck.assessed)
        // The band is the classifier's own word, except under 6-4-1 (ج) where the Tables do not apply and the band the
        // page has always shown for an exempt column is the classifier's Short. A `?: Short` stood here and filled in a
        // band for a check that never ran, which is the defect this line keeps out: no band is null, never Short.
        val slendernessClass: SlendernessClass? = when {
            !slendernessFormed -> null
            // 6-4-1 (ج) takes the member out of Tables 6-7 and 6-8, so there is no band to give it: Short would be a
            // position on a scale that was never applied, and the mildest-looking one. The page prints the clause and the
            // two numbers that prove the exemption instead. The frame pages already read an exempt member this way
            // (FrameAnalysisScreen suppresses the band for it); this line is the column page catching up.
            ecpLowAxial -> null
            ecpCheck != null -> ecpCheck.slendernessClass
            slenderness > slendernessLimit -> SlendernessClass.Slender
            else -> SlendernessClass.Short
        }
        // The second-order pass and the magnifier are driven by this, so it is read off the band and nothing else.
        // Slender or NotPermitted is slender; Short is not; and no band is not either, which is the answer the old
        // `!= Short` gave for both no-band states (a refused row, and 6-4-1 (ج)), so no input changes behaviour here.
        val isSlender = slendernessClass == SlendernessClass.Slender ||
            slendernessClass == SlendernessClass.NotPermitted
        // One statement of where He came from, used by the warnings and by the page's basis line.
        // The two branch strings are hoisted out of the literal on purpose: a quoted branch inside a literal makes
        // the shared note scanner read the rest of this file wrong, and that scanner is under other lanes' work.
        val heEqBasis = if (bracedAssumed) "6-33 (braced)" else "6-34 (unbraced)"
        val heOutOfPlaneSource = if (heOutOfPlaneDeclared) "as entered"
            else "because nothing braces the member in that direction, so the length it has there is its own length"
        val heBasis = when {
            domainCode != DesignCode.ECP -> ""
            slendernessAssessed -> "He = ${"%.0f".format(effectiveLengthMm)} mm from Eq $heEqBasis with Ho = ${"%.0f".format(memberLengthMm)} mm the clear length (6-4-5-1) and alpha1 = ${"%.2f".format(alpha1 ?: 0.0)}, alpha2 = ${"%.2f".format(alpha2 ?: 0.0)} (Eq 6-35, clamped 1 to 10); out of plane He = ${"%.0f".format(heOutOfPlaneUsedMm)} mm $heOutOfPlaneSource"
            else -> "He is taken as Ho = ${"%.0f".format(memberLengthMm)} mm, braced with alpha not applied: the length this engine used before the bracing condition and the end condition were inputs"
        }

        // Entered bars: their area is the steel used by every check below, including the second-order magnifier.
        val manualArea: Double? = manualBars?.let { it * PI * preferredDiameter.toDouble() * preferredDiameter.toDouble() / 4.0 }

        // The position the steel ceiling is taken from. ECP 203-2025 6-4-7 (ب) is a table by position - 4% of Ag at an
        // interior column, 5% at an edge, 6% at a corner - so a column designed at one position and held to another's
        // limit is held to a number that is not its own. With no position entered the interior column's limit stands,
        // which is the strictest of the three, and the notes say that is what happened.
        val ecpSteelPosition = columnPosition ?: com.civileg.app.domain.calculations.ecp.EcpColumnRules.Position.MIDDLE
        // First pass with the un-magnified moments.
        var designMx = mx
        var designMy = my
        // The ECP engine takes the section shape: a circular section needs at least six longitudinal
        // bars (ECP 203-2025 6-4-7 (و)), a rectangular one four (6-4-7 (ج)).
        fun designSteel(mxKnM: Double, myKnM: Double) =
            // `engine` is reassigned below when the cover changes, so it cannot be narrowed here; the safe call
            // reads it once for this pass.
            (engine as? com.civileg.app.domain.calculations.ecp.ECPColumn)?.calculateReinforcement(
                    fcu = fcu, fy = fy, width = width, depth = depth,
                    axialLoad = puDesign, momentX = mxKnM, momentY = myKnM,
                    loadCombination = LoadCombination.DEAD_LIVE, circular = isCircular,
                    position = ecpSteelPosition,
                    // The minimum steel is the code's own: 0.80 per cent within Table 6-7, and (0.25 + 0.052 lambda_b)
                    // per cent above it (Eq 6-49). The governing ratio goes in only when the slenderness was formed AND
                    // the column is above the short limit, so a short column keeps 0.80 per cent and an unformed
                    // slenderness does not invent a lambda.
                    slenderLambdaB = if (isSlender && slendernessFormed) slenderness else null
                )
            ?: engine.calculateReinforcement(
                fcu = fcu, fy = fy, width = width, depth = depth,
                axialLoad = puDesign, momentX = mxKnM, momentY = myKnM,
                loadCombination = LoadCombination.DEAD_LIVE
            )
        var res = designSteel(designMx, designMy)

        // The table's footnote makes the cover not less than the largest bar, and the bar is the design's choice, not the
        // page's. When the chosen bar needs more cover than the section was sized with, the engine is rebuilt on that
        // cover and the design runs once more, so one cover sizes the steel and checks it instead of two.
        val coverForChosenBar = resolvedCoverMm(maxOf(res.barDiameter, preferredDiameter.toDouble()))
        if (coverForChosenBar > designCoverMm + 1e-9) {
            designCoverMm = coverForChosenBar
            engine = CalculationFactory.getColumnDesign(domainCode, coverMm = designCoverMm)
            res = designSteel(designMx, designMy)
        }

        // ── Second-order moment magnification (δ = 1/(1 − Pu/Pcr), capped at 2.5) ──
        var momentMagnifier = 1.0
        // Largest delta among the axes whose delta is finite (an axis with Pu >= 0.75 Pc has none and is reported as UNSTABLE).
        var finiteDelta = 1.0
        var anyFiniteDelta = false
        if (isSlender && domainCode == DesignCode.ECP) {
            // ECP 203-2025 6-4-5-2: additional-moment method, not an EI / Pcr magnifier. Madd = Pu x delta (Eq 6-36),
            // delta = lambda^2 t / 2000 (Eq 6-37a/b rectangular, 6-37c circular), lambda = He/t taken about the bending
            // direction with He from Eq 6-33 / 6-34 (see heBasis above). The code design moment is the largest of M2,
            // M1 + Madd, M1 + Madd/2 and Pu e_min (Eq 6-38). One entered moment per axis means M1 is unknown: M1 = M2
            // (single curvature) is used, which is the conservative branch of that rule (M2 + Madd), not the rule itself.
            // M2 is never below Pu e_min, e_min = max(0.05 t, 20 mm) (Eq 4-11 / 6-4-3), taken about BOTH axes from each
            // axis's own dimension. 6-4-3 floors the eccentricity of the loads "in the direction of that dimension" in all
            // cases, so the floor does not depend on whether a moment was entered about that axis; 6-4-6-1 lets a moment
            // below the minimum be neglected precisely because the minimum then governs that direction, which leaves the
            // direction at its minimum and not at zero; and 6-4-5-2 item (b) designs a column bent about one axis as
            // biaxially loaded with the other axis's INITIAL moment zero. The additional moment is per direction too (Eq
            // 6-37 uses that direction's t and lambda), so an axis that is itself slender is magnified about it. Gating
            // either on the entered moment of the OTHER axis made the weak-axis moment depend on what was typed for the
            // strong axis: the no-moment case got Madd about the weaker axis only, and the one-moment case got none.
            val puN = puDesign * 1000.0
            val tx = if (isCircular) width else depth
            val ty = width
            val limitLambda = slendernessLimit   // Table 6-7, from the classifier: the same line for both axes
            fun additional(m: Double, t: Double): Pair<Double, Double> {
                val m2 = max(m, puN * com.civileg.app.domain.calculations.ecp.EcpColumnRules.minEccentricity(t) / 1e6)
                val lambda = effectiveLengthMm / t
                if (lambda <= limitLambda) return Pair(m2, m2)
                val deltaMm = lambda * lambda * t / 2000.0
                return Pair(m2, m2 + puN * deltaMm / 1e6)
            }
            val (m2x, mxDesign) = additional(designMx, tx)
            val (m2y, myDesign) = additional(designMy, ty)
            designMx = mxDesign
            designMy = myDesign
            // Growth of each axis on its own floor (design moment / M2), guarded at Pu = 0 where both are zero.
            fun growth(m2: Double, mt: Double): Double = if (m2 > 0.0) mt / m2 else 1.0
            // Equivalent factor for reporting only: the larger of the two axes.
            momentMagnifier = max(1.0, max(growth(m2x, mxDesign), growth(m2y, myDesign)))
            res = designSteel(designMx, designMy)
        } else if (isSlender) {
            // ACI 318M-14 / SBC 304-CR-18, nonsway (braced) frame, k = 1.0 (6.6.4.4.3). M1/M2 is not an input, so Cm = 1.0
            // (its upper bound, 6.6.4.5.3b). M2 is never below Pu(15 + 0.03h) (6.6.4.5.4, h in mm along the bending
            // direction), applied to both axes separately (app choice, see below). Each axis is magnified with its own EI.
            val puN = puDesign * 1000.0
            val hx = if (isCircular) width else depth
            val hy = width
            // The minimum moment is taken about EACH axis, whether or not a moment was entered about it. This is the app's choice,
            // following the "about each axis" wording of 6.6.4.5.4 (no printed ACI/SBC text is held here): adding the minimum moment
            // is the conservative reading, omitting it on the axis with no entered moment is not.
            designMx = max(designMx, puN * (15.0 + 0.03 * hx) / 1e6)
            designMy = max(designMy, puN * (15.0 + 0.03 * hy) / 1e6)
            res = designSteel(designMx, designMy)
            val steelArea = manualArea ?: res.astProvided
            val deltaX = columnMomentMagnifier(
                code = domainCode, puKn = puDesign, clearHeightMm = memberLengthMm,
                fcu = fcu, width = width, depth = depth, reinforcementArea = steelArea, isCircular = isCircular,
                betaDns = betaDns
            )
            val deltaY = columnMomentMagnifier(
                code = domainCode, puKn = puDesign, clearHeightMm = memberLengthMm,
                fcu = fcu, width = depth, depth = width, reinforcementArea = steelArea, isCircular = isCircular,
                betaDns = betaDns
            )
            // Each axis is magnified on its own. One unstable axis (infinite delta) must not switch off the magnification of
            // the other: the verdict is already a FAIL through UNSTABLE, but the reported moments, the steel and the 6.2.6 row
            // for the stable axis stay the second-order values.
            momentMagnifier = max(deltaX, deltaY)
            val finiteDeltas = listOf(deltaX, deltaY).filter { it.isFinite() }
            anyFiniteDelta = finiteDeltas.isNotEmpty()
            finiteDelta = finiteDeltas.maxOrNull() ?: 1.0
            if (deltaX.isFinite()) designMx *= deltaX
            if (deltaY.isFinite()) designMy *= deltaY
            if (finiteDelta > 1.0) res = designSteel(designMx, designMy)
        }

        if (manualBars != null) {
            // The tie rules come from the engine this result was built with. Read once into a local: the
            // reassignment above is what stops `engine` resolving through its interface in this block.
            val tieRules: com.civileg.app.domain.calculations.base.ColumnDesign = engine
            val chosenArea = manualArea ?: 0.0
            // Ties follow the ENTERED bar diameter with the same rules the automatic design uses per code
            // (ECP 203-2025 Sec 6-4-7 (g,h); SBC 304-CR-18 25.7.2.1-25.7.2.2, ACI rule as SBC).
            val barD = preferredDiameter.toDouble()
            val manualTieDia: Double
            val manualTieSpacing: Double
            if (domainCode == DesignCode.ECP) {
                manualTieDia = max(10.0, com.civileg.app.domain.calculations.ecp.EcpColumnRules.tieMinDia(barD))
                manualTieSpacing = min(com.civileg.app.domain.calculations.ecp.EcpColumnRules.tieMaxSpacing(barD), tieRules.getMaxSpacing())
            } else {
                manualTieDia = if (barD <= 32.0) 10.0 else 12.0
                manualTieSpacing = minOf(16.0 * barD, 48.0 * manualTieDia, minDimension, 300.0)
                    .coerceIn(tieRules.getMinSpacing(), tieRules.getMaxSpacing())
            }
            res = res.copy(
                tiesDiameter = manualTieDia, tiesSpacing = manualTieSpacing,
                numberOfBars = manualBars, barDiameter = preferredDiameter.toDouble(), astProvided = chosenArea,
                isSafe = res.isSafe && chosenArea >= res.astRequired - 1e-6
            )
        }

        // ── Axial capacity (kN). For circular columns the engine uses b×h, so pass an
        // equivalent depth that reproduces πD²/4 instead of D².
        val axialDepth = if (isCircular) width * PI / 4.0 else depth
        // ECP 203-2025 Eq 4-12-a only covers e <= max(0.05t, 20 mm): outside it no axial capacity is derived.
        // ECP 203-2025 Eq 4-11 / 6-4-3: max(0.05 t, 20 mm), t the dimension in the direction of that dimension, so each
        // axis has its own minimum. ASSUMPTION: mx across depth, my across width.
        val ecpMinEccentricityX = com.civileg.app.domain.calculations.ecp.EcpColumnRules.minEccentricity(if (isCircular) width else depth)
        val ecpMinEccentricityY = com.civileg.app.domain.calculations.ecp.EcpColumnRules.minEccentricity(width)
        // 4-2-1-3 (ج) tests the APPLIED moment on the axis it acts about against Pu e_min for that axis: a moment below the
        // minimum is designed for the minimum and its resistance taken from Eq 4-12-a. The second-order additional moment
        // is not part of that test - it is the moment check's demand, not the axial route's. Each axis is compared with
        // its OWN minimum: the resultant of the two axes against one axis's minimum refused the axial route to a column
        // sitting exactly on the minimum about both, and accepted a width-direction eccentricity above the width's
        // minimum because the depth's minimum is larger.
        val ecpEccentricityXMm = if (puDesign > 0) max(abs(mx), puDesign * ecpMinEccentricityX / 1e3) * 1e3 / puDesign else 0.0
        val ecpEccentricityYMm = if (puDesign > 0) max(abs(my), puDesign * ecpMinEccentricityY / 1e3) * 1e3 / puDesign else 0.0
        val ecpRatioX = if (ecpMinEccentricityX > 0) ecpEccentricityXMm / ecpMinEccentricityX else 0.0
        val ecpRatioY = if (ecpMinEccentricityY > 0) ecpEccentricityYMm / ecpMinEccentricityY else 0.0
        // The reported pair is the axis with the larger ratio, so the eccentricity and the limit printed beside it belong
        // to the same direction; the other axis's pair is named in the note added to the code notes below.
        val ecpEccentricityMm = if (ecpRatioX >= ecpRatioY) ecpEccentricityXMm else ecpEccentricityYMm
        val ecpEccentricityLimitMm = if (ecpRatioX >= ecpRatioY) ecpMinEccentricityX else ecpMinEccentricityY
        val axialAssessed = domainCode != DesignCode.ECP ||
            (ecpEccentricityXMm <= ecpMinEccentricityX + 1e-9 && ecpEccentricityYMm <= ecpMinEccentricityY + 1e-9)
        // The position the design was sized at, not the interior column's: the capacity counts the same steel the
        // design was allowed to use, so the two cannot be formed on two different positions.
        val axialCapacity = if (!axialAssessed) 0.0 else engine.calculateAxialCapacity(
            fcu = fcu, fy = fy, width = width, depth = axialDepth,
            reinforcementArea = res.astProvided, loadCombination = LoadCombination.DEAD_LIVE,
            position = EcpColumnRules.columnPosition(ecpSteelPosition)
        )
        // A capacity that is not above zero cannot give a Pu / phiPn ratio. With fcu, fy, width and depth guarded
        // positive and the steel area clamped below the gross area this is not reachable, so it refuses with the
        // cause instead of printing an invented ratio.
        if (axialAssessed && !(axialCapacity > 0.0)) {
            throw IllegalArgumentException(
                "The axial capacity could not be formed from the section and steel given " +
                    "(fcu, fy, width, depth, steel area), so no axial utilization is reported."
            )
        }

        // ── Uniaxial moment capacities at the applied axial load ──
        // Computed from a strain-compatibility interaction curve; independent of the
        // moments the user happened to enter (a zero applied moment must not report a
        // zero capacity).
        // The section's overall dimensions, not a square of equal area. A circular section's capacity is not formed on
        // a width and a depth at all - it comes from the section's own diagram below - and these two are what the ECP
        // bending-with-axial factors are formed on, where t is the dimension the moment bends about, which for a circle
        // is D on both axes.
        val momentWidth = width
        val momentDepth = depth
        // ECP 203-2025 3-2-1-2, Eq 3-16-a/b: bending with axial compression raises gamma_c and gamma_s at the DESIGN e
        // (e = max(Mu, Pu e_min)/Pu, larger and so more conservative than the e of a capacity point); t is the bending-side dimension.
        val ecpFactorsX = com.civileg.app.domain.calculations.ecp.EcpColumnRules.bendingWithAxialFactors(puDesign * 1000.0, abs(designMx) * 1e6, momentDepth)
        val ecpFactorsY = com.civileg.app.domain.calculations.ecp.EcpColumnRules.bendingWithAxialFactors(puDesign * 1000.0, abs(designMy) * 1e6, momentWidth)
        // Real bar positions: the perimeter rule of the column drawing. The capacity is computed from them, and the moment
        // check is complete only when EVERY bar was placed and the provided area equals count x bar area.
        val barAreaMm2 = PI * res.barDiameter * res.barDiameter / 4.0
        // ECP cover: Table 4-13 and the clause 2-4-3-2-7 floor when the page supplied the class and the row, with the
        // largest bar actually chosen, since the table's footnote makes cover not less than that diameter. Every other
        // code, and an ECP call that supplied nothing, keeps the engine constant.
        // The rule is called directly rather than through ColumnCoverRule: the dispatcher's Exposure parameter is the
        // SBC and ACI axis of where the surface is, and ECP has no row on that axis, so passing one here would be a
        // fabricated input for the branch that ignores it.
        val coverRead = if (domainCode == DesignCode.ECP && ecpCover != null)
            com.civileg.app.domain.calculations.exposure.EcpColumnCover.cover(
                ecpCover.exposureClass,
                ecpCover.fcuNmm2,
                maxOf(res.barDiameter, preferredDiameter.toDouble()),
                ecpCover.durability,
                com.civileg.app.domain.calculations.exposure.EcpCoverGroup.GENERAL
            )
        else null
        // ── A circle's steel is sized on its own ring, not on a square ──
        // The arrangement above was chosen on width x depth, which for a circle is the D x D square. The square carries
        // more moment than the ring at the same steel, so the arrangement can be short on the section the column has,
        // and the shortfall then reads as a failed design rather than as a design that needs more steel. This walks the
        // count up in steps of two - the diameter the design chose, more of them - until the ring's own capacity at this
        // axial load covers the demand. It stops at the steel ceiling and at the ring the bars have to fit on, and every
        // step is the model's own capacity function: nothing is scaled, averaged, or formed on a stand-in section.
        // The ring walk below reads the cover the design settled on and the frame question the steel ceiling takes.
        // Both were declared further down this method, after their first use here, so they are read once at this point
        // instead: the same values, earlier, and the declarations that followed them are removed.
        val cover = designCoverMm
        val specialMomentFrameColumn = isSeismic && domainCode == DesignCode.SBC
        var ringRefusalReason: String? = null
        if (isCircular && manualBars == null) {
            val ringDemandKnM = max(abs(designMx), abs(designMy))
            val ringCeiling = columnMaxSteelRatio(domainCode, ecpSteelPosition, specialMomentFrameColumn, engine.getMaxReinforcementRatio()) * grossArea
            val ringBarArea = PI * res.barDiameter * res.barDiameter / 4.0
            val ringCover = cover + (res.tiesDiameter.takeIf { it > 0.0 } ?: 10.0) + res.barDiameter / 2.0
            var count = res.numberOfBars
            var carriedKnM = 0.0
            // Whether any capacity was formed at all. The walk stops on the first arrangement the diagram cannot reach,
            // so a load above the ring's pure compression leaves carriedKnM at its initial 0.0 without measuring
            // anything: printing that as "the most they carried was 0.0 kN.m" states a result the walk never computed,
            // and it reads as a ring that carries nothing at any steel, which is not what happened. The sentence below
            // is built only when something was measured; when nothing was, the model's own reason for the failure is
            // the sentence, and it is printed further down by the branch that reports a capacity that could not form.
            var capacityMeasured = false
            var chosenCount = -1
            while (count > 0 && count * ringBarArea <= ringCeiling + 1e-6) {
                // The bars have to fit on the ring before its capacity means anything: the same placement the result
                // reports is the one asked here, so a count that cannot be placed stops the walk.
                val fits = runCatching {
                    com.civileg.app.domain.calculations.column.CircularSectionPm.ringPlacement(width, count, ringCover)
                }.isSuccess
                if (!fits) break
                val capacity = circularMomentCapacity(
                    code = domainCode, diameterMm = width, barCount = count, barDiameterMm = res.barDiameter,
                    coverToBarCentreMm = ringCover, fcu = fcu, fy = fy, axialKn = puDesign,
                    gammaC = ecpFactorsX.gammaC, gammaS = ecpFactorsX.gammaS
                )
                // A load the diagram cannot reach is not a shortage of steel: the refusal for that is the model's own,
                // formed below on the arrangement this walk settles on.
                if (!capacity.formed) break
                capacityMeasured = true
                carriedKnM = maxOf(carriedKnM, capacity.designMomentKnM)
                if (capacity.designMomentKnM >= ringDemandKnM - 1e-9) { chosenCount = count; break }
                count += 2
            }
            if (chosenCount < 0 && capacityMeasured) {
                ringRefusalReason = "the bars on the section's ring cannot carry " + "%.1f".format(ringDemandKnM) +
                    " kN.m at Pu " + "%.0f".format(puDesign) + " kN with the most steel the section may hold (" +
                    "%.0f".format(ringCeiling) + " mm2 = " +
                    "%.1f".format(columnMaxSteelRatio(domainCode, ecpSteelPosition, specialMomentFrameColumn, engine.getMaxReinforcementRatio()) * 100.0) +
                    "% of its area): the most they carried was " + "%.1f".format(carriedKnM) + " kN.m"
            } else if (chosenCount > 0 && chosenCount != res.numberOfBars) {
                // chosenCount > 0, not just "not the design's count": -1 is this walk's way of saying it found no
                // arrangement at all, and copying it onto the result set the bar count to -1 and the steel areas to
                // -1 x the bar area. A negative requirement then failed the steel-ceiling test below - the requirement
                // looked small because it was negative - so the refusal fell through to the bar-placement branch,
                // which printed "no bars were placed: -1 bars of Dia 25 mm do not fit this section" instead of the
                // sentence that explains the refusal, and left the refused section's concrete and steel weight on the
                // result. A walk that found nothing has nothing to copy; the case belongs to the branches below, which
                // report a capacity that could not be formed and zero the quantities.
                //
                // The requirement is the ring's own: whole bars of the diameter the design chose, not a square's area.
                val ringArea = chosenCount * ringBarArea
                res = res.copy(
                    numberOfBars = chosenCount,
                    astProvided = ringArea,
                    astRequired = ringArea
                )
            }
        }
        val ringRefusal = ringRefusalReason

        // One number. coverRead carries the table and the row the cover was read from, for the sheet; the number itself
        // is the one the steel was sized on, so the capacity cannot be checked on a cover the design did not use.
        val placement = when {
            // The ring: a circle's bars are placed on the circle, so its capacity is formed on the bars where they are
            // and not on half the steel on each of two faces. The rule is CircularSectionPm's, which the patch that adds
            // ColumnBarPlacement's circular entry will call rather than derive a second ring.
            isCircular -> runCatching {
                // The ring points ARE the placement: ringPlacement answers with the coordinates and nothing else, so
                // the Placement is built here. Without this wrapper the two branches of the when had no common type
                // and `placement` was inferred as Any, which is what made every member below unresolved.
                com.civileg.app.domain.calculations.column.ColumnBarPlacement.Placement(
                    points = com.civileg.app.domain.calculations.column.CircularSectionPm.ringPlacement(
                        diameterMm = width,
                        barCount = res.numberOfBars,
                        coverToBarCentreMm = cover + (res.tiesDiameter.takeIf { it > 0.0 } ?: 10.0) + res.barDiameter / 2.0
                    ),
                    reason = null
                )
            }.getOrElse { failure ->
                // A ring that does not fit is a refusal with the reason, not an exception out of the design.
                com.civileg.app.domain.calculations.column.ColumnBarPlacement.Placement(
                    null, "the bars do not fit the circular section: " + (failure.message ?: "no reason given")
                )
            }
            abs(res.numberOfBars * barAreaMm2 - res.astProvided) > 0.005 * res.astProvided + 1.0 ->
                com.civileg.app.domain.calculations.column.ColumnBarPlacement.Placement(null,
                    "provided steel ${"%.0f".format(res.astProvided)} mm2 is not ${res.numberOfBars} bars x ${"%.0f".format(barAreaMm2)} mm2")
            else -> com.civileg.app.domain.calculations.column.ColumnBarPlacement.rectangular(
                width, depth, cover,
                res.tiesDiameter.takeIf { it > 0.0 } ?: 10.0, res.barDiameter, res.numberOfBars)
        }
        val rowsForMx = placement.points?.let { pts -> com.civileg.app.domain.calculations.column.ColumnBarPlacement.rows(pts.map { it.second }, barAreaMm2) }
        val rowsForMy = placement.points?.let { pts -> com.civileg.app.domain.calculations.column.ColumnBarPlacement.rows(pts.map { it.first }, barAreaMm2) }
        // A circular section's capacity is its own diagram: the compression segment, the bars on the ring and strain
        // compatibility between them. It is the same about both axes, because every axis through a circle's centre is a
        // principal axis, so one number serves both. A rectangular section stays on the two-layer model below.
        val circularCapacity = if (isCircular) circularMomentCapacity(
            code = domainCode,
            diameterMm = width,
            barCount = res.numberOfBars,
            barDiameterMm = res.barDiameter,
            coverToBarCentreMm = cover + (res.tiesDiameter.takeIf { it > 0.0 } ?: 10.0) + res.barDiameter / 2.0,
            fcu = fcu, fy = fy, axialKn = puDesign,
            gammaC = ecpFactorsX.gammaC, gammaS = ecpFactorsX.gammaS
        ) else null
        val circularCapacityFormed = circularCapacity?.formed ?: true
        val circularCurves = if (isCircular) circularPmCurves(
            code = domainCode,
            diameterMm = width,
            barCount = res.numberOfBars,
            barDiameterMm = res.barDiameter,
            coverToBarCentreMm = cover + (res.tiesDiameter.takeIf { it > 0.0 } ?: 10.0) + res.barDiameter / 2.0,
            fcu = fcu, fy = fy,
            gammaC = ecpFactorsX.gammaC, gammaS = ecpFactorsX.gammaS
        ) else null
        val mxCapacity = circularCapacity?.designMomentKnM ?: columnMomentCapacity(
            code = domainCode, width = momentWidth, depth = momentDepth,
            reinforcementArea = res.astProvided, barDiameter = res.barDiameter,
            fcu = fcu, fy = fy, axialKn = puDesign,
            gammaC = ecpFactorsX.gammaC, gammaS = ecpFactorsX.gammaS, steelRows = rowsForMx,
            coverMm = designCoverMm
        )
        val myCapacity = circularCapacity?.designMomentKnM ?: columnMomentCapacity(
            code = domainCode, width = momentDepth, depth = momentWidth,
            reinforcementArea = res.astProvided, barDiameter = res.barDiameter,
            fcu = fcu, fy = fy, axialKn = puDesign,
            gammaC = ecpFactorsY.gammaC, gammaS = ecpFactorsY.gammaS, steelRows = rowsForMy,
            coverMm = designCoverMm
        )
        val positionsText = if (isCircular)
            "Moment capacity from ${res.numberOfBars} bars at their positions on the bar ring, with the section's own circular compression zone, compression steel displacing concrete"
        else
            "Moment capacity from ${res.numberOfBars} bars at their layout positions (${placement.perHorizontalFace} extra on each of the two faces across the width, ${placement.perVerticalFace} extra on each of the two faces across the depth, corners always), compression steel displacing concrete"
        val momentBasisNote = if (placement.placed) positionsText
        else
            "Half of the steel is placed on each of the two faces (d' = cover + tie + bar radius) because the bars could not be placed: ${placement.reason}. Bars between the faces are not at their layout positions, so capacity can be overestimated for layouts with intermediate bars."

        // The biaxial verdict comes from the method its code has, or from none: ColumnMomentReview owns that decision
        // and the reason when there is no method. A verdict that was not reported is not a failure, so it does not fail
        // the column; the row says the check did not run, and the status stays preliminary.
        // The ACI and SBC verdict comes from the contour the bars were chosen with, on the section this design produced.
        // A circular section is not covered: that contour lays bars on a rectangle's perimeter, so it would report a
        // verdict for a section this app has not formed, and a row that did not run is the honest answer there.
        // The contour lives in ACIColumn. SBCColumn is its own implementation of the same rules (its header says SBC
        // 304 follows ACI 318 on the clauses used here), so the SBC verdict is formed by that class in its SBC mode -
        // same stress block, same phi, same bar layout rule - rather than by a second copy of the contour.
        val contourEngine: com.civileg.app.domain.calculations.aci.ACIColumn? = when (domainCode) {
            DesignCode.ECP -> null
            DesignCode.ACI -> engine as? com.civileg.app.domain.calculations.aci.ACIColumn
            DesignCode.SBC -> com.civileg.app.domain.calculations.aci.ACIColumn(designCoverMm, sbc = true)
        }
        val statedContour: (() -> Double?)? =
            if (contourEngine != null && !isCircular && placement.placed) {
                {
                    contourEngine.biaxialUtilization(
                        fcu = fcu, fy = fy, width = width, depth = depth,
                        astProvided = res.astProvided, numberOfBars = res.numberOfBars,
                        barDiameter = res.barDiameter, Pu = puDesign, Mux = designMx, Muy = designMy
                    )
                }
            } else null
        val momentReview = ColumnMomentReview.assess(
            domainCode, designMx, designMy, mxCapacity, myCapacity, puDesign, axialCapacity,
            statedContourUtilization = statedContour
        )
        val biaxialUtilization = momentReview.utilization
        val momentSafe = !momentReview.assessed || momentReview.passed

        val reinforcementRatio = res.astProvided / grossArea            // fraction
        val reinforcementPercent = reinforcementRatio * 100.0            // %
        val minReinforcement = engine.getMinReinforcementRatio() * grossArea
        // SBC 304-CR-18 18.7.4.1: a column of a special moment frame carries at most 0.06 Ag; 10.6.1.1 gives 0.08 Ag
        // for every other column. The seismic switch on this page is what selects the special moment frame branch
        // (it already selects 18.7.4.3 for the lap), and only for SBC: the 0.06 Ag text was read in SBC 304-CR-18 alone.
        // The ceiling the page reports and the bar fit is checked against. For ECP it is the position's limit, not the
        // interior 4% for every column: a corner column at 5.5% of Ag is a legal section that the interior limit
        // reported as one to enlarge. The engine's own getMaxReinforcementRatio() answers the interior column's 4% and
        // is what every other code still uses.
        val maxReinforcementRatio = columnMaxSteelRatio(domainCode, ecpSteelPosition, specialMomentFrameColumn, engine.getMaxReinforcementRatio())
        val maxReinforcement = maxReinforcementRatio * grossArea
        val ratioSafe = res.astProvided >= minReinforcement - 1e-6 &&
            res.astProvided <= maxReinforcement + 1e-6
        val axialSafe = axialAssessed && puDesign <= axialCapacity + 1e-6

        val concreteVolume = grossArea * memberLengthMm / 1e9

        // ── Shear on the section: ECP 203/2025 4-2-2-1 ──
        // The inclination puts |Nv sin(theta)| of shear on the section. 4-2-2-1 is the code's shear clause - chapter 6 has
        // no column shear clause - and it is written for beams; Eq [4-31]'s axial factor is what reaches a column. The
        // section is taken in the direction that gives the higher stress (the weaker axis), so nothing is assumed about
        // which way the member leans: b is the perpendicular side, d the side along the shear less cover, tie and half a bar.
        val shearDesign = if (domainCode == DesignCode.ECP && !isCircular && abs(shearOnAxisKn) > 1e-9) {
            val tieDia = res.tiesDiameter.takeIf { it > 0.0 } ?: 10.0
            val dAlongWidth = (width - cover - tieDia - res.barDiameter / 2.0).coerceAtLeast(50.0)
            val dAlongDepth = (depth - cover - tieDia - res.barDiameter / 2.0).coerceAtLeast(50.0)
            val alongWidth = depth * dAlongWidth
            val alongDepth = width * dAlongDepth
            if (alongWidth <= alongDepth) {
                com.civileg.app.domain.calculations.column.EcpColumnShear.design(
                    shearKn = abs(shearOnAxisKn), axialKn = puDesign, widthMm = depth, effectiveDepthMm = dAlongWidth,
                    grossAreaMm2 = grossArea, fcuMpa = fcu, fyMpa = fy
                )
            } else {
                com.civileg.app.domain.calculations.column.EcpColumnShear.design(
                    shearKn = abs(shearOnAxisKn), axialKn = puDesign, widthMm = width, effectiveDepthMm = dAlongDepth,
                    grossAreaMm2 = grossArea, fcuMpa = fcu, fyMpa = fy
                )
            }
        } else null

        // ── Detailing of the ends: ECP 203/2025 6-8-1-3 (و) and 6-8-2-2-3 (أ) ──
        // Ho is taken along the member axis (memberLengthMm), the same assumption the slenderness row and the note print.
        // The smallest longitudinal bar is the engine's chosen bar diameter and the ties are the ties it sized. A circular
        // section is left out for the same reason its shear is: the tie rules are written from the smaller side of a
        // rectangular section.
        // A vertical column gets the same detailing object an inclined one does, because 6-8-1-3 (و)'s end region and
        // 6-8-2-2-3 (أ)'s tie spacing apply to any column with a seismic case - not only to a member that leans. A
        // column with no seismic case still gets nothing: the chapter is the seismic chapter and a non-seismic column
        // has no confined zone, so absent is the honest answer there and a zero-length zone would not be.
        // The confined zone is not ECP's alone: 6-8-1-3 (و) and SBC 18.7.5.1 both apply to any column with a seismic
        // case, so an SBC seismic column gets the same detailing object. Its two numbers are the SBC clause's own and
        // come from the SBC engine's functions - passing none of them would leave this object on ECP's 500 mm floor and
        // ECP's wider tie spacing, which draws an under-tied SBC column that nothing on the page would flag.
        val detailing = if ((domainCode == DesignCode.ECP || domainCode == DesignCode.SBC || domainCode == DesignCode.ACI) &&
            !isCircular && (inclined || isSeismic)
        ) {
            val sbcSeismic = domainCode == DesignCode.SBC && isSeismic
            val aciSeismic = domainCode == DesignCode.ACI && isSeismic
            com.civileg.app.domain.calculations.column.InclinedColumnDetailing.design(
                clearHeightAlongAxisMm = memberLengthMm,
                largerSectionMm = kotlin.math.max(width, depth),
                smallerSectionMm = min(width, depth),
                smallestBarMm = res.barDiameter.toDouble(),
                tieDiameterMm = (res.tiesDiameter.takeIf { it > 0.0 } ?: 10.0).toDouble(),
                fyMpa = fy,
                inclined = inclined,
                seismic = isSeismic,
                seismicLoMm = when {
                    sbcSeismic -> com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
                        .confinementLengthMm(kotlin.math.max(width, depth), memberLengthMm)
                    aciSeismic -> com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
                        .confinementLengthMm(kotlin.math.max(width, depth), memberLengthMm)
                    else -> null
                },
                zoneSpacingMm = when {
                    sbcSeismic -> com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
                        .confinementSpacingMm(min(width, depth), res.barDiameter.toDouble())
                    aciSeismic -> com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
                        .confinementSpacingMm(min(width, depth), res.barDiameter.toDouble())
                    else -> null
                },
                outsideZoneSpacingMm = when {
                    sbcSeismic -> com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
                        .beyondZoneSpacingMm(res.barDiameter.toDouble())
                    aciSeismic -> com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
                        .beyondZoneSpacingMm(res.barDiameter.toDouble())
                    else -> null
                }
            )
        } else null
        // ── Lap splice of the longitudinal bar ──
        // The development length is the input, and it comes from the app's one development-length helper, the same one
        // the beam and slab engines call, with the app's own cube-to-cylinder conversion f'c = 0.8 fcu (SBCBeam/ACIBeam).
        // The lap itself is ColumnLap's: SBC 304-CR-18 Table 25.5.2.1 Class B where the code makes the lap a tension
        // splice (18.7.4.3 for a column of a special moment frame), 25.5.5.1 for a column designed as a compression
        // member, and ECP 4-2-5-4-1 for both of its cases - 1.3 lb in tension, the bond length in compression.
        // The tie form and the tie effective area are not inputs on this page, so no 10.7.5.2.1 reduction is taken and
        // the note says so; that is the longer, safe side for a tied column and for a spiral one alike.
        val lapBranch = if (isSeismic)
            com.civileg.app.domain.calculations.column.ColumnLap.Branch.TENSION
        else com.civileg.app.domain.calculations.column.ColumnLap.Branch.COMPRESSION
        val lapBarMm = res.barDiameter.toDouble()
        // A design that carries no bar has no lap to report. The circular 6-4-6 refusal returns numberOfBars 0 and
        // barDiameter 0.0, and handing that zero to the development-length helper throws inside its own guard - before
        // any card is drawn, so the page shows nothing at all instead of the refusal the engine had already computed.
        // The lap is left null, which is what a column with no bar means; every quantity above and below it is built
        // from the same result and reports its own refusal.
        val lapDevelopment = if (lapBarMm <= 0.0) null else when (domainCode) {
            DesignCode.ECP -> if (lapBranch == com.civileg.app.domain.calculations.column.ColumnLap.Branch.COMPRESSION)
                com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpCompression(fcu, fy, lapBarMm)
            else com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(fcu, fy, lapBarMm)
            DesignCode.SBC -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength.aciSbcTension(
                fcPrimeMpa = 0.8 * fcu, fyMpa = fy, dbMm = lapBarMm, smallBarLimitMm = 20.0
            ).let { it.copy(basis = it.basis + "; f'c = 0.8 fcu, the app's cube-to-cylinder conversion") }
            DesignCode.ACI -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength.aciSbcTension(
                fcPrimeMpa = 0.8 * fcu, fyMpa = fy, dbMm = lapBarMm, smallBarLimitMm = 19.0
            ).let { it.copy(basis = it.basis + "; f'c = 0.8 fcu, the app's cube-to-cylinder conversion") }
        }
        // Above fy 420 the ECP compression lap is the greater of the tension lap and (0.13 fy - 24) db, so the
        // tension development length is read there too; the tension lap itself is 1.3 lb of it.
        val lapTensionDevelopmentMm =
            if (lapBarMm > 0.0 && domainCode == DesignCode.ECP &&
                lapBranch == com.civileg.app.domain.calculations.column.ColumnLap.Branch.COMPRESSION
            ) com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(fcu, fy, lapBarMm).length
            else 0.0
        val columnLap = lapDevelopment?.let { lap ->
            com.civileg.app.domain.calculations.column.ColumnLap.design(
                code = domainCode, branch = lapBranch, barDiameterMm = lapBarMm, fyMpa = fy, fcuMpa = fcu,
                ldMm = lap.length, tiedColumn = true, tieAreaMeetsReduction = false,
                specialMomentFrame = isSeismic && domainCode != DesignCode.ECP, ldBasis = lap.basis,
                tensionLdMm = lapTensionDevelopmentMm
            )
        }
        val tiePerimeterMm = if (isCircular) {
            PI * (width - 2.0 * cover).coerceAtLeast(50.0)
        } else {
            2.0 * ((width - 2.0 * cover).coerceAtLeast(50.0) +
                (depth - 2.0 * cover).coerceAtLeast(50.0))
        }
        // The tie spacing is not clamped to one range for every code. ECP 203-2025 6-4-7 (هـ) puts a ceiling of 200 mm
        // and of the smaller side of a rectangular section, or the diameter of a circular one, whichever is less, and
        // (و) adds 15 times the smallest longitudinal bar. A blanket 75 to 300 mm clamp printed spacings that clause does
        // not allow, on a rectangular column as much as on a circular one, because nothing between the engine's own
        // spacing and the page brought the clause back in. The 75 mm floor is this engine's placing limit, not a clause,
        // and it is kept on both paths.
        val ecpTieCeiling = minOf(200.0, if (isCircular) width else minOf(width, depth), 15.0 * res.barDiameter)
        val tieSpacing = when (domainCode) {
            DesignCode.ECP ->
                (res.tiesSpacing ?: ecpTieCeiling).toDouble().coerceIn(75.0, ecpTieCeiling.coerceAtLeast(75.0))
            else -> (res.tiesSpacing ?: 200.0).toDouble().coerceIn(75.0, 300.0)
        }
        // A seismic column is not tied at one spacing over its whole height: the confined zone at each end carries the
        // closer spacing and the middle carries the wider one. The zone comes from the detailing above, which is the
        // column's own code's numbers, so the count here follows the same two spacings the sheet and the BBS will show.
        val seismicZone = detailing?.seismicConfinement
        val tieCount = if (seismicZone == null) {
            (memberLengthMm / tieSpacing).toInt() + 1
        } else {
            val perEnd = ceil(seismicZone.confinementZoneLengthMm / seismicZone.tieSpacingInZoneMm).toInt() + 1
            val middleLen = (memberLengthMm - 2.0 * seismicZone.confinementZoneLengthMm).coerceAtLeast(0.0)
            val inMiddle = if (seismicZone.spacingOutsideZoneMm > 0.0)
                floor(middleLen / seismicZone.spacingOutsideZoneMm).toInt() else 0
            2 * perEnd + inMiddle
        }
        val tieWeight = tieCount * tiePerimeterMm *
            (PI / 4.0 * res.tiesDiameter * res.tiesDiameter) * 7850.0 / 1e9
        val mainSteelWeight = res.astProvided * memberLengthMm * 7850.0 / 1e9
        val steelWeight = mainSteelWeight + tieWeight
        val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

        // Second-order validity: an unstable column (Pu >= Pcr) has no valid design. ACI 318M-14 / SBC 304
        // 6.2.6 also limit Mu with second-order effects to 1.4 x the first-order Mu.
        val secondOrderStable = momentMagnifier.isFinite()
        // The 1.4 limit (ACI 318 / SBC 304 6.2.6) applies only when slenderness effects cannot be neglected under 6.2.5.
        // Bracing and M1/M2 are not inputs here, so applicability is unverified: warn, do not decide the verdict.
        val withinSecondOrderLimit = SecondOrderLimit.within(finiteDelta, domainCode)
        // ECP Table 6-8: the ceiling above which the code has no method for the column (NotPermitted). The number comes
        // from the classifier's standalone check, which takes it from EcpColumnRules.slendernessLimits, so it is the same
        // pair the classification used and it follows the bracing condition and the shape. 6-4-5-ب relaxes Table 6-8 to
        // Table 6-9-أ for a rectangular column and 6-9-ب for a circular one, for a column under axial load and primary
        // moments (moments resulting from external loads) whose e/t is not above 0.05, provided the ultimate load is not
        // above the tabulated Pu,applied/Pu ratio. None of that is computed here: the warning and the row below say so.
        val ecpMaxSlenderness = ecpCheck?.maxLimit ?: Double.MAX_VALUE
        val withinEcpMaxSlenderness = !(isSlender && domainCode == DesignCode.ECP) || slenderness <= ecpMaxSlenderness + 1e-9
        val secondOrderWithinLimit = secondOrderStable && withinSecondOrderLimit && withinEcpMaxSlenderness
        val extraWarnings = buildList {
            if (isSlender) {
                add("Slender column (λ=${"%.1f".format(slenderness)} > ${"%.1f".format(slendernessLimit)})" + if (domainCode == DesignCode.ECP) ": additional moment Madd = Pu x delta added to M2 (ECP 203 6-4-5-2); " + heBasis + "; M1 = M2 (single curvature) is the conservative case" else if (secondOrderStable) ": moments magnified by δ=${"%.2f".format(momentMagnifier)}" else "")
            }
            if (slendernessRefused) add(when {
                swayMagnifierNotImplemented -> "Not designed: the bracing condition is unbraced, and this engine forms the second-order moment of a nonsway frame only (k = 1.0, Cm = 1.0). It cannot form the sway magnifier, so no slenderness, no second-order moment and no verdict are reported for this column. A sway column is designed by the code's own sway provisions, which this engine does not form yet; nothing is assumed in their place."
                domainCode != DesignCode.ECP -> "Not designed: the bracing condition (braced / unbraced) was not entered. ACI 318 and SBC 304 take k = 1.0 for a nonsway frame and Cm = 1.0, and both of those are answers to the bracing question, so no slenderness, no second-order moment and no verdict are reported for this column. Nothing is assumed in its place."
                else -> "Not designed: the " + slendernessMissingKeys.joinToString(" and ") { if (it == ColumnSlendernessInputs.KEY_BRACING) "bracing condition (braced / unbraced)" else "end condition (fixed / pinned at each end)" } + " was not entered. ECP 203 6-4-5 needs both to form He, and He decides whether a second-order moment exists, so no slenderness, no second-order moment and no verdict are reported for this column. Nothing is assumed in their place."
            })
            if (inclined) add("Inclined column: theta = ${"%.2f".format(inclinationDeg)} deg from vertical, leaning ${if (leanAgainstH) "against" else "with"} the horizontal direction. ECP 203 6-4-5 defines Ho between the restraining members of a VERTICAL column and does not define it for an inclined axis, so the member length is taken along the axis: ${"%.1f".format(memberLengthMm)} mm against ${"%.1f".format(clearHeight)} mm for the same vertical clear height, ${"%.1f".format(memberLengthMm - clearHeight)} mm longer. The entered axial force is vertical, so the design force is N = Nv cos(theta) = ${"%.1f".format(axialOnAxisKn)} kN and the vertical load alone puts V = Nv sin(theta) = ${"%.1f".format(abs(shearOnAxisKn))} kN of shear on the section.")
            if (ecpLowAxial) add("ECP 203 6-4-1 (ج): Pu = ${"%.0f".format(puDesign)} kN does not exceed 0.04 fcu Ac = ${"%.0f".format(0.04 * fcu * grossArea / 1000.0)} kN, so Tables 6-7 and 6-8 do not apply to this column and no slenderness effect is added." + if (slendernessFormed) " λ = ${"%.1f".format(slenderness)} is shown for information only." else "")
            if (!withinEcpMaxSlenderness) add("FAIL: slenderness λ = ${"%.1f".format(slenderness)} exceeds the Table 6-8 upper limit of ${"%.0f".format(ecpMaxSlenderness)} for a ${if (bracedAssumed) "braced" else "unbraced"} ${if (isCircular) "circular" else "rectangular"} column (ECP 203 6-4-5). Above that limit the code gives no method for the column, so it is not permitted. Not applied here: the 6-4-5-b relaxation to Table 6-9-a, which needs primary moments from external loads, an e/t not above 0.05 and an ultimate load not above the tabulated Pu,applied/Pu ratio. Increase the section.")
            if (manualBars != null) add("Entered bars (${manualBars} \u00D8${preferredDiameter}) are used for every check; ties (\u00D8${"%.0f".format(res.tiesDiameter)} @ ${"%.0f".format(res.tiesSpacing ?: 0.0)} mm) are sized from the entered bar diameter.")
            // Plain statement of the sourced limit and of what the page did: no "NOT ASSESSED" wording, no instruction.
            if (!axialAssessed) add("ECP 203 4-2-1-3, Eq 4-12-a covers e <= max(0.05t, 20 mm) = ${"%.1f".format(ecpEccentricityLimitMm)} mm. The design e here is ${"%.1f".format(ecpEccentricityMm)} mm, so no axial capacity is derived and the axial capacity row is left out.")
            if (!secondOrderStable) add("UNSTABLE: Pu is not below the elastic buckling load Pcr, so no second-order moment exists. Increase the section; no passing result.")
            if (!withinSecondOrderLimit) add("FAIL: second-order delta=${"%.2f".format(finiteDelta)} exceeds 1.4. SBC 304 6.2.6 (ACI 318 6.2.6) limits Mu with second-order effects to 1.4 x the first-order Mu. Increase the section.")
            if (isSlender && domainCode != DesignCode.ECP) add("Slender column: the entered bracing condition is a braced (nonsway) frame, so k = 1.0 (6.6.4.4.3); M1/M2 and the sustained-load share are not inputs, so Cm = 1.0 and beta_dns = 1.0 are used (6.6.4.5.2, 6.6.4.4.4b); M2 is not taken below Pu(15 + 0.03h) (6.6.4.5.4).")
            if (!placement.placed) add("Moment capacity is not computed at the real bar positions: ${placement.reason}")
            if (!momentReview.assessed) add("No biaxial moment verdict is reported: the section has no computed moment capacity to compare the demand against.")
            if (!momentSafe) add("Biaxial moment demand exceeds the section capacity — increase the section or reinforcement")
            if (!ratioSafe) add(
                if (specialMomentFrameColumn)
                    "Reinforcement ratio ${"%.2f".format(reinforcementPercent)}% is outside the limits of SBC 304 18.7.4.1 for a special moment frame column (0.01 Ag to 0.06 Ag)"
                else "Reinforcement ratio ${"%.2f".format(reinforcementPercent)}% is outside the code limits"
            )
        }
        // The engine's own warnings keep their English twin when it has one; every line added above is
        // English already. One pair list, so warnings and warningsEn stay index-parallel by construction.
        val warn = mutableListOf<com.civileg.app.domain.calculations.Warn>()
        res.warnings.forEachIndexed { i, w ->
            warn += com.civileg.app.domain.calculations.Warn(w, columnEnglishTwin(w, res.warningsEn?.getOrNull(i)))
        }
        extraWarnings.forEach { warn += com.civileg.app.domain.calculations.Warn(it, it) }
        val warnDistinct = warn.distinctBy { it.display }
        val warnings = warnDistinct.map { it.display }
        val warningsEn = warnDistinct.map { it.en }

        val isSafe = res.isSafe && axialSafe && momentSafe && ratioSafe && secondOrderWithinLimit && !slendernessRefused

        val designed = ColumnResult(
            width = width, depth = depth, pu = puDesign, mx = designMx, my = designMy,
            reinforcement = ReinforcementBar(
                numBars = res.numberOfBars, diameter = res.barDiameter.toInt(),
                spacing = (res.spacing ?: 200.0).toDouble(), weightKg = mainSteelWeight
            ),
            stirrups = StirrupReinforcement(
                diameter = res.tiesDiameter.toInt(),
                spacing = tieSpacing,
                weightKg = tieWeight,
                // The confined zone, in the shape the sheet and the BBS already read: the zone length at each end, the two
                // spacings, and the three zones of the height as ranges. Empty on a column with no seismic case, which is
                // the state every stored result and every non-seismic column keeps.
                condensationZoneLength = seismicZone?.confinementZoneLengthMm ?: 0.0,
                spacingAtSupport = seismicZone?.tieSpacingInZoneMm ?: 0.0,
                spacingAtMidspan = seismicZone?.spacingOutsideZoneMm ?: 0.0,
                zones = if (seismicZone == null) emptyList() else {
                    val lo = seismicZone.confinementZoneLengthMm.coerceAtMost(memberLengthMm / 2.0)
                    val inZone = seismicZone.tieSpacingInZoneMm
                    val outside = seismicZone.spacingOutsideZoneMm
                    buildList {
                        add(StirrupZone("confined zone, bottom", 0.0, lo, inZone, description = "18.7.5.3 / 6-8-2-2-3 (أ)"))
                        if (memberLengthMm - 2.0 * lo > 0.0) add(
                            StirrupZone("between the zones", lo, memberLengthMm - lo, outside, description = "beyond lo")
                        )
                        add(StirrupZone("confined zone, top", memberLengthMm - lo, memberLengthMm, inZone, description = "18.7.5.3 / 6-8-2-2-3 (أ)"))
                    }
                }
            ),
            safetyChecks = listOfNotNull(
                // No row at all when not assessed: a fabricated pass/fail row would be a verdict.
                if (axialAssessed) DesignSafetyCheck("Axial Capacity", puDesign, axialCapacity, "kN", axialSafe) else null,
                DesignSafetyCheck(
                    "Biaxial Moment",
                    // A check that did not run carries no ratio: 0.0 per cent against a 100 per cent limit reads as a
                    // section with no biaxial demand, which is the opposite of "not assessed". NaN is what the row
                    // holds and what the card's formatter prints as n/a.
                    if (momentReview.assessed) biaxialUtilization * 100.0 else Double.NaN,
                    // The row carries the check's own verdict, not the column's. momentSafe is !assessed || passed,
                    // deliberately true for ACI and SBC so a check that never ran cannot fail the column; passing it
                    // here made the row read notAssessed AND isSafe, a check that did not run printed as a pass.
                    100.0, "%", momentReview.passed,
                    notAssessed = !momentReview.assessed,
                    reason = momentReview.reason
                ),
                DesignSafetyCheck("Reinforcement Ratio", reinforcementPercent,
                    maxReinforcementRatio * 100.0, "%", ratioSafe, direction = CheckDirection.MINIMUM),
                // Always present. Without the bracing condition and the end condition there is no He to divide by, so the
                // row is printed as not assessed and carries the reason: a row that vanished would hide the check, and a
                // row that read "safe" on He = the clear length would certify an assumption this engine no longer makes.
                DesignSafetyCheck(
                    "Slenderness", slenderness, slendernessLimit, "",
                    !isSlender && !slendernessRefused,
                    notAssessed = slendernessRefused,
                    reason = slendernessRefusalReason,
                    key = KEY_SLENDERNESS
                ),
                // Code limit 6.2.6 (ACI/SBC): a failing row, not a note. Unstable columns already fail the verdict.
                if (isSlender && domainCode != DesignCode.ECP && anyFiniteDelta && !slendernessRefused)
                    DesignSafetyCheck("Second-order moment (6.2.6)", finiteDelta, 1.4, "x", withinSecondOrderLimit) else null,
                // The ceiling row is printed for a refused slenderness too: the check that was not made is the one the
                // reader most needs to see, and dropping the row leaves him unable to tell it from a column that passed.
                if (domainCode == DesignCode.ECP && (isSlender || slendernessRefused))
                    DesignSafetyCheck(
                        "Slender upper limit (Table 6-8); 6-4-5-b relaxation to Table 6-9-a not applied (primary moments from external loads, e/t not above 0.05, ultimate load within the tabulated ratio)",
                        slenderness,
                        // No ECP check is not "the limit is infinite". The row used to print ecpMaxSlenderness, which
                        // fell back to Double.MAX_VALUE when the check was absent - a limit no engineer would write,
                        // guaranteeing a pass, and a check that cannot fail printed as one that passed. With no check
                        // the row carries no limit and says the limit was not formed.
                        ecpCheck?.maxLimit ?: 0.0, "",
                        withinEcpMaxSlenderness && !slendernessRefused && ecpCheck != null,
                        notAssessed = slendernessRefused || ecpCheck == null,
                        reason = if (ecpCheck == null)
                            "the Table 6-8 upper limit was not formed for this design, so this column is not checked against it"
                        else slendernessRefusalReason,
                        key = KEY_SLENDERNESS
                    ) else null,
                // A circular section under ECP has no member-shear row to compute: 4-2-2-1 states q_u = Q_u / (b d) on a
                // rectangular width (Eq 4-24) and prints no effective width for a circle, and 4-2-2-3 - the chapter's
                // only clause for a non-rectangular area - is the punching check. The row is printed as not assessed
                // with that sentence, so a reader sees the code's own limit and not a gap of ours.
                if (domainCode == DesignCode.ECP && isCircular)
                    DesignSafetyCheck(
                        "Shear (ECP 4-2-2-1, Eq 4-24)",
                        0.0, 0.0, "",
                        false,
                        notAssessed = true,
                        reason = "Not formed: ECP 203 4-2-2-1 states q_u = Q_u / (b d) on a rectangular width " +
                            "(Eq 4-24) and prints no effective width for a circular section. 4-2-2-3 is the chapter's " +
                            "only clause for a non-rectangular area and it is the punching check, so the code has no " +
                            "circular member-shear rule and this row is not ours to compute."
                    ) else null
            ),
            isSafe = isSafe,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            cost = cost,
            code = code,
            coverMm = cover,
            fcuMpa = fcu,
            fyMpa = fy,
            coverTable = (coverRead as? com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover)
                ?.governingTable,
            coverRow = (coverRead as? com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover)
                ?.governingRow,
            axialCapacity = axialCapacity,
            appliedAxial = puDesign,
            mxCapacity = mxCapacity,
            myCapacity = myCapacity,
            pmCurves = ColumnPmCurve.of(
                code = code, fcu = fcu, fy = fy,
                widthMm = width, depthMm = depth, coverMm = cover,
                tieDiaMm = res.tiesDiameter, barDiaMm = res.barDiameter, barCount = res.numberOfBars,
                circularCurves = circularCurves
            ),
            slenderness = if (slendernessFormed) slenderness else null,
            isSlender = isSlender,
            slendernessAssessed = slendernessAssessed,
            slendernessNotAssessedInputs = ColumnSlendernessInputs.encode(slendernessMissingKeys),
            slendernessClass = slendernessClass,
            slendernessExempt = if (ecpLowAxial) SlendernessExemption(puDesign, 0.04 * fcu * grossArea / 1000.0) else null,
            slendernessEffectiveLengthMm = effectiveLengthMm,
            slendernessAboutX = ecpAxes?.aboutX?.takeIf { it.assessed }?.lambda,
            slendernessAboutY = ecpAxes?.aboutY?.takeIf { it.assessed }?.lambda,
            slendernessGoverningAxis = when (ecpAxes?.governing) {
                SlendernessClassifier.SlendernessAxis.X -> "X"
                SlendernessClassifier.SlendernessAxis.Y -> "Y"
                SlendernessClassifier.SlendernessAxis.BOTH -> "BOTH"
                else -> ""
            },
            // ECP only: ACI and SBC form one ratio and have no out-of-plane effective length here, so a number in this
            // field on those codes would be a length nothing used.
            slendernessOutOfPlaneHeMm = if (domainCode == DesignCode.ECP) heOutOfPlaneUsedMm else null,
            slendernessOutOfPlaneHeDeclared = domainCode == DesignCode.ECP && heOutOfPlaneDeclared,
            inclinationDeg = inclinationDeg,
            axisLengthMm = if (inclined) memberLengthMm else 0.0,
            shearOnAxisKn = if (inclined || horizontalKn > 0.0) abs(shearOnAxisKn) else 0.0,
            horizontalKn = horizontalKn,
            shearDesign = shearDesign,
            detailing = detailing,
            columnLap = columnLap,
            columnType = when {
                isCircular -> "CIRCULAR"
                hasCap -> "RECTANGULAR_WITH_CAP"
                else -> "RECTANGULAR"
            },
            reinforcementArea = res.astProvided,
            minReinforcementArea = minReinforcement,
            maxReinforcementArea = maxReinforcement,
            reinforcementRatio = reinforcementPercent,
            momentCapacity = minOf(mxCapacity, myCapacity),
            // A refused biaxial verdict carries no utilization, so the column's ratio is the axial one alone: an
            // infinity here would print as a number nobody computed.
            utilizationRatio = when {
                !momentReview.assessed -> if (axialAssessed && axialCapacity > 0.0) puDesign / axialCapacity else 0.0
                !axialAssessed -> biaxialUtilization
                else -> maxOf(biaxialUtilization, puDesign / axialCapacity)
            },
            // Neither check ran: the 0.0 above is the absence of a ratio, not a ratio of zero. The page prints n/a and
            // names the two checks instead of a green ring at 0%.
            utilizationIsFailureMarker = !momentReview.assessed && !axialAssessed,
            utilizationMarkerCheck = if (!momentReview.assessed && !axialAssessed)
                "biaxial moment review and axial capacity (neither ran)" else null,
            isDuctile = isSafe && ratioSafe,
            // Seismic: SBC 304-CR-18 18.7.5.1, the greatest of the depth, one-sixth of the clear span and 450 mm.
            // No other code's value is held, so ACI and ECP leave it at 0.0 (not computed). Nothing reads this field.
            confinementLength = if (isSeismic) {
                if (domainCode == DesignCode.SBC) SBCColumn.confinedLengthLo(max(width, depth), memberLengthMm) else 0.0
            } else max(6.0 * res.barDiameter, 300.0),
            warnings = warnings,
            warningsEn = warningsEn,
            axialAssessed = axialAssessed,
            axialEccentricityMm = ecpEccentricityMm,
            axialEccentricityLimitMm = ecpEccentricityLimitMm,
            // Complete when the bars are at their real positions and the moment demand was reviewed. Every code's moment
            // capacity has a hand case - ECP's in ColumnRealBarPositionTest, ACI's and SBC's in
            // ColumnMomentCapacityHandCaseTest, which pins the stress block, phi = 0.65 for tied columns and the strain
            // limit against arithmetic done by hand - so a placed layout on any of the three is a confirmed capacity and
            // the status can reach SAFE instead of stopping at PRELIMINARY for two codes of three.
            assessmentComplete = placement.placed && momentReview.assessed,
            momentBasisNote = momentBasisNote,
            astRequiredMm2 = res.astRequired,
            codeNotes = res.codeNotes + listOfNotNull(
                // The limit that was applied, named with the position it came from. A limit is never applied without
                // being printed: at an interior column the engineer may accept 4%, but he has to be told that is the
                // number his section was held to and that the page did not ask him for a position.
                if (domainCode == DesignCode.ECP)
                    "ECP 203 6-4-7 (ب): maximum longitudinal steel taken at " +
                        EcpColumnRules.positionLabel(ecpSteelPosition) + ": " +
                        "%.1f".format(EcpColumnRules.maxSteelRatio(ecpSteelPosition) * 100.0) + "% of Ag = " +
                        "%.0f".format(maxReinforcement) + " mm2" +
                        (if (columnPosition == null)
                            ". No column position was entered on this page, so the interior column's limit applies; " +
                                "choose the position to use the edge or corner limit."
                        else "")
                else null,
                if (domainCode == DesignCode.ECP) "ECP 203 4-2-1-3 (ج) with Eq 4-11 / 6-4-3, each axis against its own minimum: about the depth, e = ${
                    "%.1f".format(ecpEccentricityXMm)} mm against e_min = ${"%.1f".format(ecpMinEccentricityX)} mm; about the width, e = ${
                    "%.1f".format(ecpEccentricityYMm)} mm against e_min = ${"%.1f".format(ecpMinEccentricityY)} mm. " +
                    "The Eq 4-12-a axial route is taken only when neither axis is above its own minimum." else null,
                momentReview.basis.takeIf { it.isNotBlank() },
                if (placement.placed)
                    "Limitation: the moment capacity is a strain-compatibility screening check on the bars at their layout positions, not a full interaction-diagram check. Treat the safe/unsafe label as a screening result."
                else
                    "Limitation: the moment capacity is a simplified strain-compatibility check that places half of the steel on each face because the bars could not be placed. It can overestimate capacity for layouts with many intermediate bars. Treat the safe/unsafe label as a screening result, not a final interaction check."
            ),
            calculationSteps = columnSteps(
                code, pu, puDesign, selfWeightKn, designMx, designMy, fcu, fy, res,
                width, depth, memberLengthMm, slenderness, slendernessLimit,
                momentMagnifier, axialCapacity, reinforcementPercent,
                slendernessAssessed, effectiveLengthMm, if (isCircular) width else min(width, depth),
                ecpMaxSlenderness, slendernessClass,
                slendernessRefused, slendernessRefusalReason,
                slendernessExempt = ecpLowAxial, slendernessFormed = slendernessFormed
            )
        )

        // A circular section now has its own P-M interaction, so the block below is no longer a refusal of the shape: it
        // is the refusal of a capacity that could not be formed at this axial load, which the model says in its own
        // words. It still happens HERE rather than at the entry on purpose: the slenderness rows, the calculation steps
        // and the geometry were genuinely assessed, and a check that ran is not thrown away because a later one could
        // not run. What is removed is the part that was not formed: the capacities, the required steel, the quantities
        // and the curve.
        // The gate used to be the shape alone, and before that `isCircular && code == DesignCode.ECP`, which let the
        // same column pass under SBC and ACI on an equal-area square. It is now the model's own answer.
        // ── The steel ceiling, on every shape ──
        // The design's requirement and the steel the section may hold are two numbers, and only the second is a design
        // input. Nothing enforced that between the steel design and the capacity: the ECP branch reports a requirement
        // above the maximum as itself on purpose, and the American branch clamped it, so on neither code did the page
        // ever print "required X exceeds the maximum Y" - and on ECP the capacity was then formed on the requirement.
        // A 250 mm column at 5000 kN asked for 19,439 mm2, 39.6 per cent of its gross area, was given 40 T25, and a
        // capacity was formed on those bars, so a crossing existed and it came back designed. The requirement is
        // refused here, before any capacity, schedule or quantity is formed on it.
        val steelOverMaximum = res.astRequired > maxReinforcement + 1e-6
        val steelCeilingReason = (
            // A circle whose capacity could not be formed at all says why before it says anything about steel. The
            // reason is the ring model's own, formed at the axial load asked for, so it names the number that stopped
            // it - the section's pure compression - rather than a capacity nobody computed.
            if (isCircular && !circularCapacityFormed)
                "the circular section's capacity could not be formed: " +
                    (circularCapacity?.reason ?: "no reason given") + ". "
            else ""
            ) + "the longitudinal steel this design requires (" +
            "%.0f".format(res.astRequired) + " mm2) exceeds the most the section may hold" +
            (if (domainCode == DesignCode.ECP)
                " at " + EcpColumnRules.positionLabel(ecpSteelPosition) else "") +
            " (" + "%.0f".format(maxReinforcement) + " mm2 = " + "%.1f".format(maxReinforcementRatio * 100.0) +
            "% of the section's area): increase the section"
        return when {
            // The steel ceiling keeps this branch on every section, circular or not. What it must not do is print only
            // half of what it knows: on a circle whose capacity could not be formed, the load is above the ring's pure
            // compression, and the sentence that says so is the one that explains the refusal. Both facts are true at
            // once here, so both are printed, in the order that answers the question the engineer asked first - why is
            // there no capacity at all - before the steel requirement that follows from it. steelCeilingReason carries
            // the model's own sentence ahead of its own.
            steelOverMaximum -> designed.copy(
                isSafe = false,
                // No bar schedule and no quantities behind a refusal: the bars on the result are the arrangement the
                // design chose for steel the section may not hold, so the drawing would schedule them.
                reinforcement = ReinforcementBar(),
                refusalReason = steelCeilingReason,
                safetyChecks = designed.safetyChecks.filter { it.key == KEY_SLENDERNESS } + listOf(
                    // Both numbers this row is about are in hand - the steel required and the most the section may
                    // hold - so the row carries them. It used to print Double.NaN as its value and mark itself not
                    // assessed, which read as a failed check to an engineer and as a bug to anyone who looked, and was
                    // neither: the check ran and it failed by the ratio of the two numbers below.
                    DesignSafetyCheck(
                        name = "Longitudinal steel",
                        value = res.astRequired, limit = maxReinforcement, unit = "mm2",
                        isSafe = false,
                        reason = steelCeilingReason
                    )
                ),
                pmCurves = ColumnPmCurves(basis = "No curve: " + steelCeilingReason),
                axialCapacity = 0.0, mxCapacity = 0.0, myCapacity = 0.0,
                astRequiredMm2 = res.astRequired,
                // The area the design provided is steel the section may not hold, so it is not reported as the
                // result's steel either: the requirement stays, the provided area does not.
                reinforcementArea = 0.0,
                concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0
            )
            ringRefusal != null -> designed.copy(
                isSafe = false,
                reinforcement = ReinforcementBar(),
                refusalReason = ringRefusal,
                safetyChecks = designed.safetyChecks.filter { it.key == KEY_SLENDERNESS } + listOf(
                    DesignSafetyCheck(
                        name = "Circular section",
                        value = Double.NaN, limit = 0.0, unit = "",
                        isSafe = false, notAssessed = true,
                        reason = ringRefusal
                    )
                ),
                pmCurves = ColumnPmCurves(basis = "No curve: " + ringRefusal),
                axialCapacity = 0.0, mxCapacity = 0.0, myCapacity = 0.0,
                astRequiredMm2 = res.astRequired,
                reinforcementArea = 0.0,
                concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0
            )
            // The third state must not exist: a design that placed no steel is a refusal, and it says so in its own
            // voice rather than arriving as NotSafe with an empty bar list and nothing to explain it. A section drawn
            // from that is an outline with nothing in it, which reads as a section with no steel - a stronger and
            // falser statement than one whose steel could not be placed.
            !designed.reinforcement.placeable || designed.reinforcement.numBars <= 0 -> designed.copy(
                isSafe = false,
                refusalReason = designed.refusalReason ?: run {
                    val bar = designed.reinforcement
                    "no bars were placed: ${bar.numBars} bars of Dia ${bar.diameter.toInt()} mm do not fit this " +
                        "section, so there is no reinforcement to draw or to take off"
                }
            )
            isCircular && !circularCapacityFormed -> designed.copy(
                isSafe = false,
                reinforcement = ReinforcementBar(),
            // The takeoff reads this, so the refusal travels with the result and not only in a safety row a card may
            // filter out.
            refusalReason = "the circular section's capacity could not be formed: " +
                (circularCapacity?.reason ?: "no reason given"),
            safetyChecks = designed.safetyChecks.filter { it.key == KEY_SLENDERNESS } + listOf(
                DesignSafetyCheck(
                    name = "Circular section",
                    value = 0.0, limit = 0.0, unit = "",
                    isSafe = false, notAssessed = true,
                    reason = "The circular section's capacity could not be formed: " +
                        (circularCapacity?.reason ?: "no reason given")
                )
            ),
            pmCurves = ColumnPmCurves(
                basis = "No curve: the circular section's capacity could not be formed: " +
                    (circularCapacity?.reason ?: "no reason given")
            ),
            axialCapacity = 0.0, mxCapacity = 0.0, myCapacity = 0.0,
            astRequiredMm2 = 0.0,
            reinforcementArea = 0.0,
            concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0
        )
            else -> designed
        }
    }

    /**
     * Critical buckling load / moment magnifier for a slender column.
     * EI is taken per code (ACI 318 §6.6.4.4.4) and includes the
     * provided reinforcement; K = 1.0 for a braced column.
     */
    /**
     * The maximum longitudinal steel ratio the page holds a column to, per code and position: the special moment frame
     * column of SBC 304-CR-18 18.7.4.1 at 0.06 Ag, ECP 203 6-4-7 (ب)'s per-position table, and 10.6.1.1's flat 0.08 Ag
     * for everything else. One definition, because the ceiling the result reports and the ceiling a circle's ring walk
     * stops at must be the same number.
     */
    private fun columnMaxSteelRatio(
        domainCode: DesignCode,
        position: EcpColumnRules.Position,
        specialMomentFrameColumn: Boolean,
        fallbackRatio: Double
    ): Double = when {
        specialMomentFrameColumn -> 0.06
        domainCode == DesignCode.ECP -> EcpColumnRules.maxSteelRatio(position)
        else -> fallbackRatio
    }

    internal fun columnMomentMagnifier(
        code: DesignCode,
        puKn: Double,
        clearHeightMm: Double,
        fcu: Double,
        width: Double,
        depth: Double,
        reinforcementArea: Double,
        isCircular: Boolean,
        /** beta_dns, 6.6.4.4.4, from the caller; 1.0 is the conservative default this path has always carried. */
        betaDns: Double = 1.0
    ): Double {
        // The section's own second moment about a centroid axis. A circle's is pi D^4 / 64; an equal-area square
        // (b = h = D sqrt(pi/4)) gives 0.0513 D^4 against 0.0491 D^4, so the square's is 4.6 per cent the larger, and
        // every term below that reads it moves with it.
        val ig = if (isCircular) PI * width.pow(4) / 64.0 else width * depth.pow(3) / 12.0
        val ec = when (code) {
            DesignCode.ECP -> 4400.0 * sqrt(fcu)
            DesignCode.ACI, DesignCode.SBC -> 4700.0 * sqrt(0.8 * fcu)
        }
        val cover = if (code == DesignCode.SBC) 50.0 else 40.0
        val dPrime = cover + 10.0
        // The steel's own second moment about the bending axis. Two faces at d' and d give As ((d - d')/2)^2; a ring of
        // bars on the bar centre line at radius rs gives As rs^2 / 2, the average of sin^2 around the ring. rs is the
        // same line the bars are placed on, D/2 - d', so the magnifier and the capacity read one radius.
        val steelInertia = if (isCircular) {
            val rs = (width / 2.0 - dPrime).coerceAtLeast(0.0)
            reinforcementArea * rs * rs / 2.0
        } else {
            val d = depth - dPrime
            reinforcementArea / 2.0 * ((d - dPrime) / 2.0).pow(2) * 2.0
        }
        val es = 200000.0
        // ECP has no EI / Pcr magnifier for RC columns (additional-moment method, 6-4-5): callers must not reach here with ECP.
        require(code != DesignCode.ECP) { "ECP slender columns use the additional-moment method" }
        // ACI 318M-14 / SBC 304-CR-18: (EI)eff = (0.2 Ec Ig + Es Ise)/(1 + beta_dns) (6.6.4.4.4b), beta_dns = 1.0 because
        // the sustained share of Pu is not an input (smaller EI, larger delta: the conservative value);
        // delta = Cm/(1 - Pu/(0.75 Pc)) >= 1 (6.6.4.5.2) with Cm = 1.0 (M1/M2 not an input).
        val ei = (0.2 * ec * ig + es * steelInertia) / (1.0 + betaDns)
        val pcKn = PI.pow(2) * ei / (clearHeightMm * clearHeightMm) / 1000.0
        if (pcKn <= 0.0 || puKn >= 0.75 * pcKn) return Double.POSITIVE_INFINITY
        return (1.0 / (1.0 - puKn / (0.75 * pcKn))).coerceAtLeast(1.0)
    }

    /**
     * Uniaxial moment capacity (kN.m) of a rectangular tied column section at the factored axial load [axialKn],
     * from a strain-compatibility interaction curve. The result depends on the section and axial load only, never on
     * the applied moment.
     * [steelRows] = (distance from the compression face, steel area) for each row of bars at its REAL position; when
     * given, compression steel inside the stress block displaces concrete of stress fc and the capacity is the lesser of
     * the two bending directions (the row set is not symmetric for an odd bar count). When null, half of the steel is
     * placed on each face at d' (the simplified model).
     */
    /** One code's four factors for a circular section, so the capacity and the chart cannot disagree about them. */
    private data class CircularFactors(
        val concreteStressMpa: Double,
        val steelStressMpa: Double,
        val phi: Double,
        val beta1: Double
    )

    /**
     * The factors the rectangular model below uses for each code, read off it rather than chosen again: ECP forms its
     * block on 0.67 fcu / gamma_c, lets the steel reach fy / gamma_s and applies no phi; the American codes form the
     * block on 0.85 f'c with f'c = 0.8 fcu, let the steel reach fy and apply the compression-controlled 0.65. beta1 is
     * 0.80 for ECP and the code's own table value otherwise.
     */
    private fun circularFactors(
        code: DesignCode, fcu: Double, fy: Double, gammaC: Double, gammaS: Double
    ): CircularFactors = CircularFactors(
        concreteStressMpa = when (code) {
            DesignCode.ECP -> 0.67 * fcu / gammaC
            DesignCode.ACI, DesignCode.SBC -> 0.85 * 0.8 * fcu
        },
        steelStressMpa = when (code) {
            DesignCode.ECP -> minOf(fy, 420.0) / gammaS
            DesignCode.ACI, DesignCode.SBC -> fy
        },
        phi = if (code == DesignCode.ECP) 1.0 else 0.65,
        beta1 = when {
            code == DesignCode.ECP -> 0.80
            0.8 * fcu <= 28.0 -> 0.85
            else -> (0.85 - 0.05 * (0.8 * fcu - 28.0) / 7.0).coerceAtLeast(0.65)
        }
    )

    /**
     * A circular section's design moment at an axial load, from the section's own diagram. Nothing here is a
     * substitution: the compression zone is the circle's segment, the bars are on the ring, and the factors are the ones
     * this engine already uses for the code.
     */
    private fun circularMomentCapacity(
        code: DesignCode,
        diameterMm: Double,
        barCount: Int,
        barDiameterMm: Double,
        coverToBarCentreMm: Double,
        fcu: Double,
        fy: Double,
        axialKn: Double,
        gammaC: Double = 1.5,
        gammaS: Double = 1.15
    ): com.civileg.app.domain.calculations.column.CircularSectionPm.AtAxial {
        val factors = circularFactors(code, fcu, fy, gammaC, gammaS)
        if (diameterMm <= 0.0 || barCount <= 0 || barDiameterMm <= 0.0 || coverToBarCentreMm >= diameterMm / 2.0) {
            return com.civileg.app.domain.calculations.column.CircularSectionPm.AtAxial(
                axialKn = axialKn, designMomentKnM = 0.0, nominalMomentKnM = null, resistanceFactor = 0.0,
                extremeTensionStrain = 0.0, neutralAxisMm = 0.0,
                reason = "no section or no bars, so there is no capacity to form"
            )
        }
        // The ring refuses a bar count it cannot place - bars that touch, a radius that is not there - and it refuses
        // by throwing, which is right for a model and wrong at this boundary. A throw that escapes here escapes
        // designColumn with it, the result never lands, and the page states nothing at all; the refusal has to become
        // the capacity's reason, once, at the place that turns a model outcome into a result. The message the model
        // already writes is the sentence the page should print: the bar count, the ring it needs and the ring it has.
        // One catch, here - a second one in the walk would swallow this reason with its own.
        val ringRefusal = com.civileg.app.domain.calculations.column.CircularSectionPm.ringRefusal(
            diameterMm = diameterMm, barCount = barCount,
            coverToBarCentreMm = coverToBarCentreMm, barDiameterMm = barDiameterMm
        )
        if (ringRefusal != null) {
            return com.civileg.app.domain.calculations.column.CircularSectionPm.AtAxial(
                axialKn = axialKn, designMomentKnM = 0.0, nominalMomentKnM = null, resistanceFactor = 0.0,
                extremeTensionStrain = 0.0, neutralAxisMm = 0.0, reason = ringRefusal
            )
        }
        val bars = com.civileg.app.domain.calculations.column.CircularSectionPm.ringBars(
            diameterMm = diameterMm, barCount = barCount,
            coverToBarCentreMm = coverToBarCentreMm, barDiameterMm = barDiameterMm
        )
        return com.civileg.app.domain.calculations.column.CircularSectionPm.momentAtAxial(
            diameterMm = diameterMm, bars = bars,
            concreteStressMpa = factors.concreteStressMpa,
            steelStressMpa = factors.steelStressMpa,
            steelModulusMpa = 200000.0,
            ultimateConcreteStrain = 0.003,
            beta1 = factors.beta1,
            // The American codes' diagram is a design diagram: its axial ordinates are phi Pn, so the design load is
            // compared against them after dividing by phi - which is what the rectangular model below does at its own
            // crossing, through its `target`. ECP applies no phi, so its load is compared as it was entered.
            axialKn = if (code == DesignCode.ECP) axialKn else axialKn / factors.phi,
            resistanceFactor = { factors.phi }
        )
    }

    /**
     * The circular section's interaction curves for the chart, from the same model and the same factors the capacity
     * came from: the page cannot draw one diagram and check the column against another.
     */
    private fun circularPmCurves(
        code: DesignCode,
        diameterMm: Double,
        barCount: Int,
        barDiameterMm: Double,
        coverToBarCentreMm: Double,
        fcu: Double,
        fy: Double,
        gammaC: Double = 1.5,
        gammaS: Double = 1.15
    ): com.civileg.app.domain.calculations.column.ColumnPmCurves {
        val factors = circularFactors(code, fcu, fy, gammaC, gammaS)
        if (diameterMm <= 0.0 || barCount <= 0 || barDiameterMm <= 0.0 || coverToBarCentreMm >= diameterMm / 2.0) {
            return com.civileg.app.domain.calculations.column.ColumnPmCurves(
                basis = "no section or no bars, so there is no curve to draw"
            )
        }
        // Same refusal, same sentence, and the curve says it rather than taking the design down with an exception.
        com.civileg.app.domain.calculations.column.CircularSectionPm.ringRefusal(
            diameterMm = diameterMm, barCount = barCount,
            coverToBarCentreMm = coverToBarCentreMm, barDiameterMm = barDiameterMm
        )?.let { return com.civileg.app.domain.calculations.column.ColumnPmCurves(basis = it) }
        val bars = com.civileg.app.domain.calculations.column.CircularSectionPm.ringBars(
            diameterMm = diameterMm, barCount = barCount,
            coverToBarCentreMm = coverToBarCentreMm, barDiameterMm = barDiameterMm
        )
        val points = com.civileg.app.domain.calculations.column.CircularSectionPm.curve(
            diameterMm = diameterMm, bars = bars,
            concreteStressMpa = factors.concreteStressMpa,
            steelStressMpa = factors.steelStressMpa,
            steelModulusMpa = 200000.0,
            ultimateConcreteStrain = 0.003,
            beta1 = factors.beta1,
            neutralAxisDepthsMm = com.civileg.app.domain.calculations.column.CircularSectionPm
                .depthLadder(diameterMm)
        ).map {
            com.civileg.app.domain.calculations.column.PmCurvePoint(
                momentKnM = factors.phi * kotlin.math.abs(it.momentKnM),
                axialKn = factors.phi * it.axialKn
            )
        }
        return com.civileg.app.domain.calculations.column.ColumnPmCurves(
            aboutX = points, aboutY = points,
            basis = "The section's own circular diagram: the compression segment, the bars on the ring and strain " +
                "compatibility, sampled at forty neutral-axis depths. One curve for both axes, because every axis " +
                "through a circle's centre is a principal axis."
        )
    }

    private fun columnMomentCapacity(
        code: DesignCode,
        width: Double,
        depth: Double,
        reinforcementArea: Double,
        barDiameter: Double,
        fcu: Double,
        fy: Double,
        axialKn: Double,
        gammaC: Double = 1.5,
        gammaS: Double = 1.15,
        steelRows: List<Pair<Double, Double>>? = null,
        /** The cover the design ran on, so the capacity's bar positions are the design's own and not a constant. */
        coverMm: Double = if (code == DesignCode.SBC) 50.0 else 40.0
    ): Double {
        if (width <= 0.0 || depth <= 0.0 || reinforcementArea <= 0.0) return 0.0
        val cover = coverMm
        val dPrime = (cover + 10.0 + barDiameter / 2.0).coerceAtMost(depth * 0.45)
        val d = depth - dPrime
        val halfSteel = reinforcementArea / 2.0

        val fcDesign = when (code) {
            DesignCode.ECP -> 0.67 * fcu / gammaC
            DesignCode.ACI, DesignCode.SBC -> 0.85 * 0.8 * fcu
        }
        val fsDesign = when (code) {
            DesignCode.ECP -> minOf(fy,420.0) / gammaS
            DesignCode.ACI, DesignCode.SBC -> fy
        }
        val phi = if (code == DesignCode.ECP) 1.0 else 0.65
        val beta1 = when {
            code == DesignCode.ECP -> 0.80
            0.8 * fcu <= 28.0 -> 0.85
            else -> (0.85 - 0.05 * (0.8 * fcu - 28.0) / 7.0).coerceAtLeast(0.65)
        }
        val es = 200000.0
        val epsilonCu = 0.003
        val placed = steelRows != null

        fun solve(rows: List<Pair<Double, Double>>): Double {
            fun stress(c: Double, y: Double) = (epsilonCu * (c - y) / c * es).coerceIn(-fsDesign, fsDesign)

            fun axialAt(c: Double): Double {
                val a = min(beta1 * c, depth)
                var f = fcDesign * width * a
                for ((y, area) in rows) f += area * (stress(c, y) - if (placed && y <= a) fcDesign else 0.0)
                return f
            }

            fun momentAt(c: Double): Double {
                val a = min(beta1 * c, depth)
                var m = fcDesign * width * a * (depth / 2.0 - a / 2.0)
                for ((y, area) in rows) m += area * (stress(c, y) - if (placed && y <= a) fcDesign else 0.0) * (depth / 2.0 - y)
                return phi * m / 1e6
            }

            // Convert the factored demand to the code's nominal/design axial scale.
            val target = if (code == DesignCode.ECP) axialKn * 1000.0 else axialKn / phi * 1000.0
            val pureCompression = axialAt(depth * 20.0)
            val cappedTarget = min(target, pureCompression * 0.98)
            var lo = 1.0
            var hi = depth * 20.0
            repeat(60) {
                val mid = (lo + hi) / 2.0
                if (axialAt(mid) < cappedTarget) lo = mid else hi = mid
            }
            val c = (lo + hi) / 2.0
            return momentAt(c).coerceAtLeast(0.0)
        }

        if (steelRows == null) return solve(listOf(dPrime to halfSteel, d to halfSteel))
        return min(solve(steelRows), solve(steelRows.map { (depth - it.first) to it.second }))
    }

    private fun columnSteps(
        code: DesignCode, pu: Double, puDesign: Double, selfWeightKn: Double,
        mx: Double, my: Double,
        fcu: Double, fy: Double,
        res: com.civileg.app.domain.entities.ReinforcementResult,
        width: Double, depth: Double, clearHeight: Double,
        slenderness: Double, slendernessLimit: Double, momentMagnifier: Double,
        axialCapacity: Double, reinforcementPercent: Double,
        // ECP basis of step 5: He, the side it was divided by, the Table 6-8 ceiling and the band. The ACI / SBC branch
        // keeps its own lambda = l0 / i and does not use them. The refusal is passed in rather than recomputed here: it
        // and the sentence it prints are formed once, in designColumn, and this function only reports them.
        slendernessAssessed: Boolean = true, heMm: Double = 0.0, tMm: Double = 0.0,
        maxLimit: Double = 0.0, band: SlendernessClass? = null,
        slendernessRefused: Boolean = false, slendernessRefusalReason: String? = null,
        // The two states that leave no band on an ECP member, passed in rather than recomputed here: 6-4-1 (ج) exempts
        // the member from Tables 6-7 and 6-8, and a zero side, effective length or clear height forms no ratio at all.
        // Both must print their own sentence: "Short column: at or below the Table 6-7 limit" is a claim about a limit
        // that was never applied, and it is the sentence the sheet used to print for both.
        slendernessExempt: Boolean = false, slendernessFormed: Boolean = true
    ): List<CalculationStep> {
        // One reference per step. A single canned "§4-2" sat under all five, and on the slenderness step it contradicted
        // the sentence printed two lines above it, which names 6-4-4, Eq 6-33 / 6-34 and 6-4-5-1. Each clause below is
        // the one this engine already cites where that step's number is computed: Eq 3-1 for the load combination (the
        // same Eq 3-1 the load-combination row prints), 4-2-1-3 Eq 4-12-a for the axial capacity and for the eccentricity
        // it is applied at, 6-4-7 for the longitudinal steel limits and the bar arrangement, and 6-4-4 / 6-4-5 for the
        // slenderness. None of them is a new reading of the print.
        //
        // The edition text follows the selected code (DesignCode.version), never a hardcoded year.
        //
        // ACI and SBC keep one reference for the block. Their column clauses have not been read here, and a per-step split
        // invented for them would put five unchecked numbers where one stood.
        val blockRef = when (code) {
            DesignCode.ECP -> ""
            DesignCode.ACI -> "§22.4"
            DesignCode.SBC -> "§6.6.4"
        }
        // The edition qualifier is not repeated on every row. It is a statement about the whole sheet, and it is
        // printed once above the step table (ProfessionalEnglishPdfReporter.calculationStepsSection). Forty identical
        // suffixes teach a reader to stop reading them, and then the one row with no basis is invisible.
        fun stepRef(ecpClause: String) = if (code == DesignCode.ECP) ecpClause else blockRef
        val mResultant = sqrt(mx * mx + my * my)
        val eMm = if (puDesign > 0) mResultant / puDesign * 1000.0 else 0.0
        // ECP reports the classifier's band; ACI / SBC compare lambda against their own 22.
        val slender = when {
            // Neither state has a band, so neither may be called slender or short: nothing was compared.
            slendernessExempt || !slendernessFormed -> false
            code == DesignCode.ECP && band != null -> band != SlendernessClass.Short
            else -> slenderness > slendernessLimit
        }
        // The expression the number came from, not a paraphrase of it. Eq [4-12-a] (4-2-1-3)
        // reads Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc, with fy not above 420 N/mm2. The line used to read
        // "0.8·(0.67fcu/γc·Ac + fy/γs·As)", which is a different set of constants (0.8 x 0.67 / 1.5 = 0.357, not 0.35,
        // and fy/1.15 rather than 0.67 fy), so an engineer checking the capacity by hand got a different answer from the
        // one printed beside it.
        val axialFormula = when (code) {
            DesignCode.ECP -> "Pu = 0.35·fcu·(Ac - Asc) + 0.67·fy·Asc, fy not above 420 N/mm² (Eq 4-12-a)"
            DesignCode.ACI -> "φPn = 0.65·0.80·(0.85f'c·Ac + fy·As)"
            DesignCode.SBC -> "φPn = 0.65·0.80·(0.85f'c·Ac + fy·As)"
        }
        val deadFactor = code.getDeadLoadFactor()
        return listOf(
            CalculationStep(
                stepNumber = 1, title = "Ultimate Loads", subtitle = "Factored actions",
                formula = "Pu = Pu,applied + γD·self-weight",
                formulaWithValues = "Pu = ${"%.0f".format(pu)} + ${"%.2f".format(deadFactor)}×${"%.2f".format(selfWeightKn)} = ${"%.0f".format(puDesign)} kN, Mux = ${"%.1f".format(mx)} kN·m, Muy = ${"%.1f".format(my)} kN·m",
                // The result already ends in its unit: a unit here printed "... kN·m kN·m".
                result = "Pu = ${"%.0f".format(puDesign)} kN, Mu = ${"%.1f".format(mResultant)} kN·m", unit = "",
                codeReference = stepRef("Eq 3-1"), status = StepStatus.CALCULATION
            ),
            CalculationStep(
                stepNumber = 2, title = "Eccentricity", subtitle = "e = Mu / Pu",
                formula = "e = Mu / Pu",
                formulaWithValues = "e = ${"%.1f".format(mResultant)} / ${"%.0f".format(puDesign)} = ${"%.0f".format(eMm)} mm",
                // The result already ends in mm: a unit here printed "0 mm mm" on the column sheet.
                result = "${"%.0f".format(eMm)} mm", unit = "",
                codeReference = stepRef("4-2-1-3, Eq 4-12-a (the axial capacity is applied while e <= max(0.05t, 20 mm))"), status = StepStatus.CALCULATION
            ),
            CalculationStep(
                stepNumber = 3, title = "Reinforcement", subtitle = "Required vs provided",
                formula = "As,req → As,prov (ρ = As/Ag)",
                formulaWithValues = "As,req = ${"%.0f".format(res.astRequired)} mm², As,prov = ${"%.0f".format(res.astProvided)} mm², ρ = ${"%.2f".format(reinforcementPercent)}%",
                // A bar mark is not an area: the unit read "mm²" and the row printed "8Ø16 mm²". The areas are in
                // the substitution line, each with its number.
                result = "${res.numberOfBars}Ø${res.barDiameter.toInt()}", unit = "",
                codeReference = stepRef("6-4-7 (longitudinal steel limits and bar arrangement)"), status = if (res.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                isPass = res.isSafe
            ),
            CalculationStep(
                stepNumber = 4, title = "Axial Capacity", subtitle = "φPn",
                formula = axialFormula,
                formulaWithValues = "Ag = ${"%.0f".format(if (code == DesignCode.ECP) width * depth else width * depth)} mm², As = ${"%.0f".format(res.astProvided)} mm²",
                // Both numbers already carry kN: a unit here printed "... Pu = 1059 kN kN" on the column sheet.
                result = "φPn = ${"%.0f".format(axialCapacity)} kN · Pu = ${"%.0f".format(puDesign)} kN", unit = "",
                codeReference = stepRef("4-2-1-3, Eq 4-12-a"),
                status = if (axialCapacity >= puDesign) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL,
                isPass = axialCapacity >= puDesign
            ),
            CalculationStep(
                stepNumber = 5, title = "Slenderness",
                subtitle = if (code == DesignCode.ECP) "λ = He / t" else "λ = l0 / i",
                formula = if (code == DesignCode.ECP)
                    "λ = He / t (6-4-4); He from Eq 6-33 braced / 6-34 unbraced, Ho the clear height (6-4-5-1)"
                else "λ = l0 / (h/√12)",
                formulaWithValues = when {
                    slendernessRefused -> slendernessRefusalReason!!
                    code != DesignCode.ECP ->
                        "λ = ${"%.1f".format(slenderness)} vs ${"%.0f".format(slendernessLimit)}; δ = ${if (momentMagnifier.isFinite()) "%.2f".format(momentMagnifier) else "none (Pu ≥ Pcr, unstable)"}"
                    !slendernessFormed ->
                        "no ratio was formed: the section side, the effective length or the clear height is zero, so there is nothing to divide"
                    else ->
                        "λ = He/t = ${"%.0f".format(heMm)}/${"%.0f".format(tMm)} = ${"%.1f".format(slenderness)} vs Table 6-7 ${"%.0f".format(slendernessLimit)}; Table 6-8 ceiling ${"%.0f".format(maxLimit)}; δ = ${if (momentMagnifier.isFinite()) "%.2f".format(momentMagnifier) else "none"}"
                },
                result = when {
                    slendernessRefused -> "Not designed: no slenderness, no second-order moment and no verdict for this column"
                    slendernessExempt -> "Not classified: 6-4-1 (ج) takes this column out of Tables 6-7 and 6-8 because its axial load does not exceed 0.04 fcu Ac, so no band applies and no slenderness effect is added"
                    !slendernessFormed -> "Not formed: the section and the clear height do not give a slenderness ratio, so there is no band to report"
                    code != DesignCode.ECP -> if (!slender) "Short column" else if (momentMagnifier.isFinite()) "Slender — second-order effects applied (δ=${"%.2f".format(momentMagnifier)})" else "Slender — UNSTABLE, no second-order result"
                    band == SlendernessClass.NotPermitted -> "Not permitted: above the Table 6-8 ceiling the code gives no method for the column"
                    band == SlendernessClass.Slender -> "Slender — additional moment Madd applied (6-4-5-2)"
                    else -> "Short column: at or below the Table 6-7 limit, slenderness effects are not computed"
                },
                unit = "", codeReference = stepRef("6-4-4 and 6-4-5 (He of Eq 6-33 / 6-34, 6-4-5-1; Madd of 6-4-5-2)"),
                status = when {
                    !slendernessAssessed -> StepStatus.WARNING
                    // Exempt and unformed are informational: neither compared anything, so neither may carry a pass.
                    slendernessExempt || !slendernessFormed -> StepStatus.CALCULATION
                    code == DesignCode.ECP && band == SlendernessClass.NotPermitted -> StepStatus.CHECK_FAIL
                    slender -> StepStatus.WARNING
                    else -> StepStatus.CHECK_PASS
                },
                isPass = slendernessAssessed && !slendernessExempt && slendernessFormed && !slender &&
                    band != SlendernessClass.NotPermitted
            )
        )
    }

    fun designBeam(
        width: Double, height: Double, span: Double, fcu: Double, fy: Double,
        deadLoad: Double, liveLoad: Double, preferredDiameter: Int, code: DesignCode,
        supportType: SupportType = SupportType.HINGED_HINGED, customMoment: Double? = null, customShear: Double? = null,
        exposureClass: com.civileg.app.domain.calculations.exposure.EcpExposureClass? = null,
        autoIncludeSelfWeight: Boolean = true,
        // The combination the beam is designed for. It defaults to gravity because every existing caller
        // designs gravity, and it is threaded to the engine instead of being assumed inside it: a seismic
        // combination reaches the 18.6.4.4 hoop requirements, and the result says which one was applied.
        loadCombination: LoadCombination = LoadCombination.DEAD_LIVE,
        // ECP 4-2-2-1-6 item a keys the web-steel percentage floor to the link steel type. The page supplies it;
        // NOT_ENTERED keeps the plain-steel floor and the sentence that says the type was not entered.
        linkSteelType: com.civileg.app.domain.calculations.beam.LinkSteelType =
            com.civileg.app.domain.calculations.beam.LinkSteelType.NOT_ENTERED
    ): BeamResult {
        InputGuard.positive("width", width)
        InputGuard.positive("height", height)
        InputGuard.positive("span", span)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)

        val domainCode = code
        val beamEngine = CalculationFactory.getBeamDesign(domainCode)

        val selfWeight = if (autoIncludeSelfWeight) 25.0 * (width / 1000.0) * (height / 1000.0) else 0.0
        val wDl = deadLoad + selfWeight
        val wLl = liveLoad
        // The gravity pair comes from CodeProvisions and nowhere else. SBC 304-CR-2018 Table 5.3.1 Eq 5.3.1b is
        // 1.4D + 1.7L; the reduced 1.2D + 1.6L of footnote [1] to (5.3.1b) is allowed only with a special inspection
        // professional approved by the authority having jurisdiction, which this app neither records nor asks, so SBC
        // does not share ACI's pair. This line held its own copy, and that copy is how an SBC beam page came to be
        // designed on the light pair while every SBC slab was already on the table's.
        val gravity = CodeProvisions.forCode(code)
        val wu = gravity.loadFactorDead * wDl + gravity.loadFactorLive * wLl

        val lM = span

        // ── Support-dependent actions ──
        // A fixed-ended beam carries a hogging moment wL²/12 at the supports and a
        // sagging wL²/24 at midspan. A propped cantilever (fixed-hinged) carries
        // wL²/8 at the fixed end, 9wL²/128 at midspan and 5wL/8 shear at the fixed end.
        val topMoment: Double
        val bottomMoment: Double
        val vu: Double
        if (customMoment != null || customShear != null) {
            topMoment = customMoment?.takeIf { it > 0.0 } ?: 0.0
            bottomMoment = if (topMoment > 0.0) 0.0 else customMoment ?: 0.0
            vu = customShear ?: when (supportType) {
                SupportType.CANTILEVER -> wu * lM
                SupportType.FIXED_HINGED -> 5.0 * wu * lM / 8.0
                SupportType.FIXED_FIXED -> wu * lM / 2.0
                SupportType.HINGED_HINGED -> wu * lM / 2.0
                SupportType.ROLLER_HINGED -> wu * lM / 2.0
            }
        } else {
            when (supportType) {
                SupportType.CANTILEVER -> {
                    topMoment = wu * lM.pow(2) / 2.0
                    bottomMoment = 0.0
                    vu = wu * lM
                }
                SupportType.FIXED_FIXED -> {
                    topMoment = wu * lM.pow(2) / 12.0
                    bottomMoment = wu * lM.pow(2) / 24.0
                    vu = wu * lM / 2.0
                }
                SupportType.FIXED_HINGED -> {
                    topMoment = wu * lM.pow(2) / 8.0
                    bottomMoment = 9.0 * wu * lM.pow(2) / 128.0
                    vu = 5.0 * wu * lM / 8.0
                }
                SupportType.HINGED_HINGED -> {
                    topMoment = 0.0
                    bottomMoment = wu * lM.pow(2) / 8.0
                    vu = wu * lM / 2.0
                }
                SupportType.ROLLER_HINGED -> {
                    topMoment = 0.0
                    bottomMoment = wu * lM.pow(2) / 8.0
                    vu = wu * lM / 2.0
                }
            }
        }
        val mu = maxOf(topMoment, bottomMoment)

        val cover = when (code) {
            DesignCode.ECP -> 40.0
            DesignCode.ACI -> 40.0
            DesignCode.SBC -> 50.0
            else -> 40.0
        }

        // ── Effective depth: cover + stirrup + half the main bar ──
        var stirrupDiameter = 8.0
        var effectiveDepth = height - cover - stirrupDiameter - preferredDiameter / 2.0
        fun designFlexure(moment: Double, d: Double) = beamEngine.calculateFlexureReinforcement(
            fcu = fcu, fy = fy, width = width, effectiveDepth = d.coerceAtLeast(50.0),
            totalDepth = height, designMoment = moment, loadCombination = loadCombination
        )

        var topRes = designFlexure(topMoment, effectiveDepth)
        var bottomRes = designFlexure(bottomMoment, effectiveDepth)
        // SBC 304-CR-18 22.5.6.1 needs Ag = width x overall depth for the axial boost on Vc.
        fun designShear(vuKn: Double, d: Double) =
            if (beamEngine is com.civileg.app.domain.calculations.sbc.SBCBeam)
                beamEngine.calculateShearReinforcement(
                    fcu, fy, width, d.coerceAtLeast(50.0), vuKn, 0.0, loadCombination,
                    grossAreaMm2 = width * height,
                    // 18.6.4.4 caps the hoop spacing at the least of d/4, 6db and 150 mm. Without the bar
                    // diameter the 6db term cannot be evaluated and the cap falls back to d/4 alone, which is
                    // wider wherever 6db governs. The two flexural results are already chosen at this point.
                    smallestFlexuralBarDiaMm = minOf(topRes.barDiameter, bottomRes.barDiameter)
                )
            else if (beamEngine is com.civileg.app.domain.calculations.aci.ACIBeam)
                // The shallow depth row of the minimum shear reinforcement exemption is stated on h, which the
                // interface does not carry, so the overall depth is passed here for that row alone.
                (beamEngine as com.civileg.app.domain.calculations.aci.ACIBeam).calculateShearReinforcement(
                    fcu, fy, width, d.coerceAtLeast(50.0), vuKn, 0.0, loadCombination, totalDepthMm = height
                )
            else if (beamEngine is com.civileg.app.domain.calculations.ecp.ECPBeam)
                // ECP 203 4-2-2-1-6(b) triggers four branches on the width against the DEPTH, and the
                // interface carries only the effective depth, so the overall depth is passed here.
                beamEngine.calculateShearReinforcement(
                    fcu, fy, width, d.coerceAtLeast(50.0), vuKn, 0.0, LoadCombination.DEAD_LIVE,
                    totalDepthMm = height
                )
            else beamEngine.calculateShearReinforcement(
                fcu, fy, width, d.coerceAtLeast(50.0), vuKn, 0.0, loadCombination
            )
        var shearRes = designShear(vu, effectiveDepth)

        // Re-run with the actual stirrup/bar diameters so d is not overstated.
        stirrupDiameter = shearRes.stirrupDiameter.takeIf { it > 0.0 } ?: 8.0
        val mainDiameter = maxOf(topRes.barDiameter, bottomRes.barDiameter, preferredDiameter.toDouble())
        effectiveDepth = (height - cover - stirrupDiameter - mainDiameter / 2.0).coerceAtLeast(50.0)
        topRes = designFlexure(topMoment, effectiveDepth)
        bottomRes = designFlexure(bottomMoment, effectiveDepth)
        shearRes = designShear(vu, effectiveDepth)

        val rho = maxOf(
            topRes.astProvided, bottomRes.astProvided
        ) / (width * effectiveDepth)
        val defCheck = beamEngine.checkDeflection(
            span = span, totalDepth = height, reinforcementRatio = rho,
            supportCondition = supportType.toDomain(), fy = fy
        )

        // ── Shear capacity: Vc + Vs, with the bent-up bars designed first and the stirrups for the balance ──
        val stirrupSpacingFullDemand = shearRes.stirrupSpacing.takeIf { it > 0.0 } ?: 200.0
        val stirrupDia = shearRes.stirrupDiameter.takeIf { it > 0.0 } ?: stirrupDiameter
        val steelShearStrength = when (code) {
            DesignCode.ECP -> minOf(fy,420.0) / 1.15
            DesignCode.ACI, DesignCode.SBC -> minOf(fy,420.0)
        }
        val shearPhi = if (code == DesignCode.ECP) 1.0 else 0.75
        // ECP cracked concrete contribution where links contribute, Eq4-30.
        val vcWithLinks = if(code==DesignCode.ECP) 0.12*sqrt(fcu/1.5)*width*effectiveDepth/1000.0 else shearRes.concreteShearCapacity
        // Factory field is mm2/m. Derive mm2/mm from the actual adopted links
        // instead of silently treating that field as1000x larger Av/s.
        fun stirrupShearKn(spacing: Double) =
            shearRes.numLegs * PI / 4.0 * stirrupDia * stirrupDia / spacing * steelShearStrength * effectiveDepth / 1000.0

        // Bent-up bars: placed against the selected support case's own moment diagram. The diagram is this engine's own
        // actions for the case, so the bends follow the same statics the reinforcement was designed from: the moment at
        // the support the bends are measured from (hogging entered negative) and the shear at that support.
        val bentUpRaw = if (customMoment == null && customShear == null) {
            val nBottom = bottomRes.numberOfBars
            val dBottom = bottomRes.barDiameter
            if (nBottom >= 1 && dBottom > 0.0) {
                // Which ends of the span take a bend, per case: both for a simply supported or a fixed-fixed span (the
                // end shear is the same at both), the fixed end only for a propped cantilever (5wL/8 against 3wL/8),
                // and none for a cantilever. Named rather than caught by an else, so a support type added to the enum
                // has to be given an answer.
                val ends = when (supportType) {
                    SupportType.HINGED_HINGED, SupportType.ROLLER_HINGED ->
                        com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.BOTH
                    SupportType.FIXED_FIXED ->
                        com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.BOTH
                    SupportType.FIXED_HINGED ->
                        com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.FIXED_ONLY
                    SupportType.CANTILEVER ->
                        com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.NONE
                }
                com.civileg.app.domain.calculations.beam.BeamBentUpBars.design(
                    com.civileg.app.domain.calculations.beam.BeamBentUpBars.Input(
                        code = code, fcu = fcu, fy = fy, b = width, h = height, d = effectiveDepth,
                        cover = cover, stirrupDia = stirrupDia, barDia = dBottom, bottomBars = nBottom,
                        wu = wu, spanM = span,
                        diagram = com.civileg.app.domain.calculations.beam.BeamBentUpBars.MomentDiagram(
                            momentAtSupportKnM = -topMoment, shearAtSupportKn = vu, ends = ends
                        ),
                        developmentLengthMm = beamEngine.calculateDevelopmentLength(dBottom, fy, fcu, BarLocation.TOP, CoatingType.UNCOATED),
                        // The demand this section has to answer and the shear the concrete carries, as this engine
                        // computed them: the bars are placed for the web shear Vu - Vc and nothing else.
                        vuKn = vu, vcKn = vcWithLinks
                    )
                )
            } else com.civileg.app.domain.calculations.beam.BeamBentUpBars.notApplicable(
                "The flexure row is refused: a section with no placed bars has no bottom bar to bend up."
            )
        } else com.civileg.app.domain.calculations.beam.BeamBentUpBars.notApplicable(
            "A moment or a shear entered by hand replaces the case's own moment diagram, so there is no diagram to place the bends against."
        )

        val bentShearRawKn = bentUpRaw?.takeIf {
            it.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED
        }?.shearKn ?: 0.0
        val vsFullDemandKn = stirrupShearKn(stirrupSpacingFullDemand)
        val fullCarriedKn = shearPhi * (vcWithLinks + vsFullDemandKn)
        // The stirrups answer what the bent bars leave. The reduced design is adopted only when it is the same bars at a
        // wider spacing: another diameter would move the effective depth this whole design was built on.
        val reducedDesign = if (bentShearRawKn > 0.0 && vu - bentShearRawKn > 0.0)
            designShear(vu - bentShearRawKn, effectiveDepth) else null
        val relaxAdopted = reducedDesign != null &&
            kotlin.math.abs(reducedDesign.stirrupDiameter - stirrupDia) < 1e-9 &&
            reducedDesign.numLegs == shearRes.numLegs &&
            reducedDesign.stirrupSpacing > stirrupSpacingFullDemand + 1e-9
        val stirrupSpacing = if (relaxAdopted) reducedDesign!!.stirrupSpacing else stirrupSpacingFullDemand
        val vsKn = stirrupShearKn(stirrupSpacing)
        val bentUp = when {
            bentUpRaw == null -> null
            bentShearRawKn <= 0.0 -> bentUpRaw
            relaxAdopted -> bentUpRaw.copy(
                stirrupsReduced = true,
                stirrupSpacingFullDemandMm = stirrupSpacingFullDemand,
                stirrupSpacingUsedMm = stirrupSpacing,
                stirrupShearKn = vsKn
            )
            // The bent bar is refused because it would not change the stirrup design. The reason the page prints names what
            // actually decided that - the stirrups cannot be spaced any wider - and the wording follows the numbers, because
            // "the stirrups alone carry the shear" is true only by construction: they were designed for the whole Vu above.
            fullCarriedKn + 1e-6 >= vu -> com.civileg.app.domain.calculations.beam.BeamBentUpBars.notApplicable(
                com.civileg.app.domain.calculations.beam.BeamBentUpBars.stirrupsBuyNothing(
                    stirrupDia, stirrupSpacing, beamEngine.getMaxShearSpacing(), fullCarriedKn, vu
                ),
                com.civileg.app.domain.calculations.beam.BeamBentUpBars.MomentDiagram(
                    momentAtSupportKnM = bentUpRaw.momentAtSupportKnM,
                    shearAtSupportKn = bentUpRaw.shearAtSupportKn,
                    ends = bentUpRaw.ends
                )
            )
            // The stirrups do not carry it alone: the bars are capacity added on top of them.
            else -> bentUpRaw
        }
        val bentCapacityKn = bentUp?.takeIf {
            it.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED
        }?.shearKn ?: 0.0

        val linkCapacity = shearPhi * (vcWithLinks + vsKn)
        val codeMaximum = if(shearRes.utilizationRatio>0 && vu>0) vu/shearRes.utilizationRatio else Double.POSITIVE_INFINITY
        // The cover is what the link closure is computed from: the review asks for the section's own number rather
        // than for case data.
        val shearReview=BeamShearCodeReview.review(code,fcu,fy,width,height,effectiveDepth,vu,stirrupDia,shearRes.numLegs,stirrupSpacing,bentCapacityKn,linkSteelType,coverMm=cover)
        // The bent bars are capacity on top of the links, and the section ceiling still governs the total.
        val totalShearCapacity = minOf(minOf(linkCapacity,codeMaximum,shearReview.capacityKn) + bentCapacityKn, codeMaximum)
        val shearSafe = shearRes.isSafe && shearReview.numericChecksPass && vu <= totalShearCapacity + 1e-6
        // A row the review computed from this section's own geometry is part of the shear verdict, not a
        // note beside it: a hook that does not fit inside the section is a design that cannot be built.
        val sectionRowsSafe = shearReview.checks
            .filter { it.name == "Link closure inside the section" }
            .all { it.passed }

        // ── Moment capacity from the provided steel (engine's own capacity) ──
        fun capacityOf(res: com.civileg.app.domain.entities.ReinforcementResult, moment: Double, d: Double): Double {
            if (res.utilizationRatio > 1e-9) return moment / res.utilizationRatio
            val a = if (code == DesignCode.ECP) {
                res.astProvided * fy / 1.15 / (0.67 * fcu / 1.5 * width)
            } else {
                res.astProvided * fy / (0.85 * 0.8 * fcu * width)
            }
            val lever = (d - a / 2.0).coerceAtLeast(0.1 * d)
            val nominal = res.astProvided * (if (code == DesignCode.ECP) fy / 1.15 else fy) * lever / 1e6
            return when (code) {
                // ECP prints its own capacity: the block and the steel strength carry the code's partial factors and
                // the result is the design resistance, so no phi is applied here.
                DesignCode.ECP -> nominal
                // ACI takes phi from the tension strain the provided steel actually reaches, not the fixed 0.9 that
                // stood here: the block depth a and its width give x = a / beta1, and eps_t = 0.003 (d - x) / x. A
                // section past the tension-controlled limit was printing its full 0.9 nominal capacity, which is the
                // one place a beam capacity was stated above what the code allows. beta1 is one rule for both codes
                // (ConcreteBlockFactor.beta1), and phi is the single rule in PhiFlexure. A section whose block
                // reaches the steel has eps_t <= 0, which is compression-controlled and takes phi's 0.65 floor.
                //
                // Two things to know before touching this, because the first draft of this change got both wrong.
                // The block depth above divides by 0.85 x 0.8 fcu: f'c is 0.8 fcu here, the same conversion
                // calculateBeta1 makes. Read fcu as f'c and the block comes out shallower, the strain higher and phi
                // more favourable, which is how a worked example came out optimistic. And past the tension-controlled
                // limit the capacity stops rising: more steel raises the nominal moment and lowers phi by as much, so
                // As 2900 and As 3200 on a 300 x 500 section both land near 347 kN.m. That flattening is the fact the
                // fixed 0.9 was hiding.
                DesignCode.ACI -> {
                    val x = a / ConcreteBlockFactor.beta1(fcu, code)
                    val epsT = if (x > 0.0) (0.003 * (d - x) / x).coerceAtLeast(0.0) else 0.0
                    PhiFlexure.phi(epsT, fy, PhiFlexure.Code.ACI_318_19) * nominal
                }
                // SBC 304-CR-2018 clause 21.2.2 with Table 21.2.2: the same 0.65 floor and 0.90 top, and the same
                // eps_ty = fy / Es, but tension-controlled at a fixed 0.005 for every grade rather than at
                // eps_ty + 0.003. PhiFlexure states both codes side by side; the app already applies the SBC form on
                // the SBC rib slab (SBCHordiSlabDesign), and the two agree. The fixed 0.9 that stood here was the
                // tension-controlled value, so an SBC section past its limit was overstated in the direction that
                // flatters a design.
                DesignCode.SBC -> {
                    val x = a / ConcreteBlockFactor.beta1(fcu, code)
                    val epsT = if (x > 0.0) (0.003 * (d - x) / x).coerceAtLeast(0.0) else 0.0
                    PhiFlexure.phi(epsT, fy, PhiFlexure.Code.SBC_304_CR_2018) * nominal
                }
            }
        }
        val topCapacity = capacityOf(topRes, topMoment, effectiveDepth)
        val bottomCapacity = capacityOf(bottomRes, bottomMoment, effectiveDepth)
        val flexureSafe = topRes.isSafe && bottomRes.isSafe && topMoment <= topCapacity + 1e-6 && bottomMoment <= bottomCapacity + 1e-6

        val concreteVolume = (width / 1000.0) * (height / 1000.0) * span
        // The stirrup inputs are resolved once, here, and the same three values go into the takeoff and onto the
        // result card. The sheet reads them from the result (BeamViewModel passes res.stirrups), so the schedule,
        // the card and the BOQ cannot count a different set of stirrups: one spacing and no zone today, because
        // this engine designs one spacing for the whole beam and computes no support zone.
        val supportSpacingMm = stirrupSpacing
        val supportZoneMm = 0.0
        // One steel takeoff for the beam: the same lines, cut lengths and counts the sheet schedules, so the
        // results card, the schedule total and the BOQ print one number (BeamSteelTakeoff). It weighs what is
        // drawn: the sheet's cover (50 mm) and its support-zone rule, not the design cover, because the cut
        // lengths on the drawing are span - 2 x 50 and the schedule must add up the bars that are drawn.
        // The bent-up bars leave the bottom layer, so mark 1 schedules only the bars that stay there and mark 5 the ones
        // that are cranked, the same split the DXF legend prints. The drawn extra of a cranked end is the incline less the
        // straight run it replaces: rise / sin(a) - rise / tan(a), one per end the drawing cranks.
        val bentUpScheduled = bentUp?.takeIf {
            it.status == com.civileg.app.domain.calculations.beam.BeamBentUpBars.Status.DESIGNED &&
                it.bentBars.isNotEmpty() && it.ends != com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.NONE
        }
        val bentUpCount = bentUpScheduled?.bentBars?.size ?: 0
        val bentUpInclines = when (bentUpScheduled?.ends) {
            com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.BOTH -> 2
            com.civileg.app.domain.calculations.beam.BeamBentUpBars.BentEnds.FIXED_ONLY -> 1
            else -> 0
        }
        val bentUpExtraMm = if (bentUpCount > 0 && bentUpInclines > 0) {
            val bentAngle = Math.toRadians(bentUpScheduled!!.angleDeg)
            bentUpInclines * bentUpScheduled.riseMm * (1.0 / kotlin.math.sin(bentAngle) - 1.0 / kotlin.math.tan(bentAngle))
        } else 0.0
        val steelTakeoff = BeamSteelTakeoff.of(
            spanMm = span * 1000.0,
            widthMm = width,
            depthMm = height,
            // The cover the beam was designed with, not the sheet's constant: the stored steelWeight is a number on
            // this design and has to be weighed at the cover this design used.
            coverMm = cover,
            bottomDiaMm = bottomRes.barDiameter,
            bottomCount = (bottomRes.numberOfBars - bentUpCount).coerceAtLeast(0),
            topDiaMm = topRes.barDiameter,
            topCount = topRes.numberOfBars,
            stirrupDiaMm = stirrupDia,
            stirrupLegs = shearRes.numLegs,
            supportSpacingMm = supportSpacingMm,
            midSpacingMm = stirrupSpacing,
            supportZoneMm = supportZoneMm,
            code = code.name,
            fyMpa = fy,
            fcuMpa = fcu,
            bentUpCount = bentUpCount,
            bentUpDiaMm = bentUpScheduled?.barDiaMm ?: 0.0,
            bentUpExtraMm = bentUpExtraMm
        )
        val bottomBarWeight = steelTakeoff.kg("1") + steelTakeoff.kg("5")
        val topBarWeight = steelTakeoff.kg("2")
        val stirrupWeight = steelTakeoff.kg("3") + steelTakeoff.kg("4")
        val totalSteelWeight = steelTakeoff.totalKg
        val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

        // The stirrup spacing had a verdict but no name of its own: a spacing that breaks its limit fails the row
        // labelled "Shear Capacity", which says the section is short of shear strength when what it is short of is
        // spacing. The review already computes the limit for the code - the lesser of d/2 and 600 mm or d/4 and 300 mm
        // on ACI and SBC, 200 mm on ECP - so the row carries that check's own value and limit rather than a second copy
        // of the rule. shearSafe still covers it, so nothing that failed before stops failing; the change is that the
        // user can see which limit it was.
        val spacingRow = shearReview.checks
            .firstOrNull { it.name == "Vertical-link longitudinal spacing" }
            ?.let { DesignSafetyCheck("Stirrup spacing", it.value, it.limit, it.unit, it.passed) }
        val safetyChecks = listOf(
            DesignSafetyCheck("Flexure - Top", topMoment, topCapacity, "kN·m", topMoment <= topCapacity + 1e-6),
            DesignSafetyCheck("Flexure - Bottom", bottomMoment, bottomCapacity, "kN·m", bottomMoment <= bottomCapacity + 1e-6),
            DesignSafetyCheck("Shear Capacity", vu, totalShearCapacity, "kN", shearSafe),
            // The deflection verdict on this page is the code's span/depth table, so the row carries the ratio that
            // method compared (Ln/t against the tabulated limit) and not two millimetre fields it never filled. Where
            // the table does not apply to the member the row is not assessed, never failed: there is no verdict at all.
            DesignSafetyCheck(
                "Deflection Check", defCheck.ratioActual, defCheck.ratioLimit,
                if (defCheck.tableApplies) "Ln/t" else "-", defCheck.isSafe,
                notAssessed = !defCheck.tableApplies,
                reason = defCheck.message.takeIf { !defCheck.tableApplies }
            )
        ) + listOfNotNull(spacingRow) + listOf(
            "Shear at the support face",
            "Link closure inside the section"
        ).mapNotNull { name -> shearReview.checks.firstOrNull { it.name == name } }
            .map { DesignSafetyCheck(it.name, it.value, it.limit, it.unit, it.passed, informational = it.informational) }

        val warnings = (topRes.warnings + bottomRes.warnings + shearRes.warnings + defCheck.warnings +
            listOfNotNull(defCheck.message.takeIf { it.isNotBlank() }) +
            shearReview.checks.filterNot { it.passed }.map { "${it.name}: ${it.value} ${it.unit}; limit ${it.limit}. ${it.redesign} [${it.clause}]" } +
            shearReview.unresolved.map { "PRELIMINARY: $it" }).distinct()
        // The moment coefficients are the elastic ones for the declared support, and the card says so. A reader who
        // takes the hogging number for a support that cannot restrain rotation is designing a different beam from the
        // one the page drew: the midspan moment he needs is the simply supported one, and it is larger.
        val supportNotes = buildList {
            add("Analysis: linear elastic, no moment redistribution. The support and midspan moments are the elastic coefficients for the declared support condition, and the design uses the larger of the two.")
            when (supportType) {
                SupportType.FIXED_FIXED -> add("A fixed end is a support that restrains rotation and can develop the hogging moment at the support. If it cannot, the beam is simply supported: the midspan moment is wu·L²/8, three times the wu·L²/24 designed here, and the hogging number this page prints, wu·L²/12, is two thirds of the wu·L²/8 the span would actually carry.")
                SupportType.FIXED_HINGED -> add("The fixed end is a support that restrains rotation and can develop the hogging moment there. If it cannot, the beam is simply supported: the midspan moment is wu·L²/8 against the 9·wu·L²/128 designed here, 1.78 times as much, and the hogging steel has nothing to resist.")
                else -> {}
            }
        }
        val codeNotes = (topRes.codeNotes + bottomRes.codeNotes + shearRes.codeNotes + supportNotes).distinct()
        // Section only. The edition qualifier is a statement about the whole sheet and is printed once above the step
        // table (StepsBasisNotice); repeated on every beam row it was the same suffix a reader skips.
        val ref = when (code) {
            DesignCode.ECP -> "§4"
            DesignCode.ACI -> "§9"
            DesignCode.SBC -> "§9"
        }

        val steps = listOf(
            CalculationStep(
                stepNumber = 1, title = "Ultimate Load",
                formula = "wu = γD·(DL+self) + γL·LL",
                formulaWithValues = "wu = ${"%.2f".format(wu)} kN/m (self-weight ${"%.2f".format(selfWeight)} kN/m)",
                result = "wu = ${"%.2f".format(wu)} kN/m", unit = "",
                codeReference = ref
            ),
            CalculationStep(
                stepNumber = 2, title = "Design Moment",
                // The shear step below already prints its formula per support case; the moment step printed the words
                // "support-dependent" and two numbers, so a reader could not see which coefficient produced them.
                formula = if (customMoment != null) "M = the moment entered on the page (no coefficient)"
                else when (supportType) {
                    SupportType.CANTILEVER -> "M = wu·L²/2 (hogging at the support)"
                    SupportType.FIXED_FIXED -> "Mtop = wu·L²/12, Mbottom = wu·L²/24 (elastic coefficients)"
                    SupportType.FIXED_HINGED -> "Mtop = wu·L²/8, Mbottom = 9·wu·L²/128 (elastic coefficients)"
                    SupportType.HINGED_HINGED, SupportType.ROLLER_HINGED -> "M = wu·L²/8 (elastic coefficient)"
                },
                formulaWithValues = "Mtop = ${"%.2f".format(topMoment)} kN·m, Mbottom = ${"%.2f".format(bottomMoment)} kN·m",
                result = "Mu = ${"%.1f".format(mu)} kN·m", unit = "",
                codeReference = ref
            ),
            CalculationStep(
                stepNumber = 3, title = "Design Shear",
                formula = when (supportType) {
                    SupportType.CANTILEVER -> "Vu = wu·L"
                    SupportType.FIXED_HINGED -> "Vu = 5·wu·L/8"
                    SupportType.FIXED_FIXED -> "Vu = wu·L/2"
                    SupportType.HINGED_HINGED -> "Vu = wu·L/2"
                    SupportType.ROLLER_HINGED -> "Vu = wu·L/2"
                },
                formulaWithValues = "Vu = ${"%.2f".format(wu)} × ${"%.2f".format(span)} × coeff = ${"%.1f".format(vu)} kN",
                result = "Vu = ${"%.1f".format(vu)} kN", unit = "",
                codeReference = ref
            ),
            CalculationStep(
                stepNumber = 4, title = "Flexural Steel",
                formula = "As = Mu / (fy·lever arm)",
                formulaWithValues = "Top: ${"%.0f".format(topRes.astRequired)} → ${"%.0f".format(topRes.astProvided)} mm²; Bottom: ${"%.0f".format(bottomRes.astRequired)} → ${"%.0f".format(bottomRes.astProvided)} mm²",
                // Two bar marks, neither of them an area: the row read "Top 4Ø16 · Bottom 6Ø20 mm²". The areas are in
                // the substitution line above, each with its number.
                result = "Top ${topRes.numberOfBars}Ø${topRes.barDiameter.toInt()} · Bottom ${bottomRes.numberOfBars}Ø${bottomRes.barDiameter.toInt()}", unit = "",
                codeReference = ref,
                isPass = flexureSafe,
                status = if (flexureSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            CalculationStep(
                stepNumber = 5, title = "Shear Reinforcement",
                formula = if (bentCapacityKn > 0.0) "V = φ(Vc + Vs) + Vb; Vs = Asv/s·fy·d" else "V = φ(Vc + Vs); Vs = Asv/s·fy·d",
                formulaWithValues = "Vc = ${"%.1f".format(vcWithLinks)} kN, Vs = ${"%.1f".format(vsKn)} kN" +
                    (if (bentCapacityKn > 0.0) ", Vb = ${"%.1f".format(bentCapacityKn)} kN (bent-up bars)" else "") +
                    ", ø${stirrupDia.toInt()}@${"%.0f".format(stirrupSpacing)} mm",
                result = "V = ${"%.1f".format(totalShearCapacity)} kN vs Vu = ${"%.1f".format(vu)} kN", unit = "",
                codeReference = ref,
                isPass = shearSafe,
                status = if (shearSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            // The code's span/depth table, not a computed deflection: the step states the ratio it compared, and where
            // the table does not apply it says the calculation was not run instead of printing a limit nothing met.
            CalculationStep(
                stepNumber = 6, title = "Deflection",
                formula = "Ln/t ≤ the tabulated limit of the code's table (deflection calculation omitted)",
                formulaWithValues = if (defCheck.tableApplies)
                    "Ln/t = ${"%.1f".format(defCheck.ratioActual)} vs limit ${"%.1f".format(defCheck.ratioLimit)}"
                else "not run: ${defCheck.message}",
                result = when {
                    !defCheck.tableApplies -> "NOT RUN"
                    defCheck.isSafe -> "OK"
                    else -> "Exceeds limit"
                },
                unit = if (defCheck.tableApplies) "Ln/t" else "-",
                codeReference = ref,
                isPass = defCheck.isSafe,
                status = when {
                    !defCheck.tableApplies -> StepStatus.NOT_RUN
                    defCheck.isSafe -> StepStatus.CHECK_PASS
                    else -> StepStatus.CHECK_FAIL
                }
            )
        )

        // The combination the design used is part of the result: a page that designs one combination and
        // prints a verdict has to say which combination the verdict belongs to.

        // ── Crack width on the live path ──
        // The service moment is the unfactored pair through the same support-dependent coefficients the design used,
        // on the face that carries the larger of the two: a cantilever's tension face is its top, everything else
        // sags. The steel is the provided steel on that face.
        // Which rule judges it is the selected code's own rule. ECP 203 limits a calculated crack width against the
        // exposure class's Wkmax, and a class that was not entered is a check that did not run, never a default
        // class. ACI 318-14 and SBC 304-CR-18 24.3.2 do not limit a width at all: they limit the spacing of the
        // bonded reinforcement closest to the tension face, by Table 24.3.2, from fs and cc. That rule lives in
        // CrackSpacing, the same object the advanced beam pages call, so the table has one copy in the tree.
        val wService = wDl + wLl
        val serviceMomentSagging = when (supportType) {
            SupportType.CANTILEVER -> 0.0
            SupportType.FIXED_FIXED -> wService * span.pow(2) / 24.0
            SupportType.FIXED_HINGED -> 9.0 * wService * span.pow(2) / 128.0
            else -> wService * span.pow(2) / 8.0
        }
        val serviceMomentHogging = when (supportType) {
            SupportType.CANTILEVER -> wService * span.pow(2) / 2.0
            SupportType.FIXED_FIXED -> wService * span.pow(2) / 12.0
            SupportType.FIXED_HINGED -> wService * span.pow(2) / 8.0
            else -> 0.0
        }
        val crackFaceIsBottom = serviceMomentSagging >= serviceMomentHogging
        val crackFaceSteel = if (crackFaceIsBottom) bottomRes else topRes
        val serviceMomentGoverning = maxOf(serviceMomentSagging, serviceMomentHogging)
        // A spacing check for the codes that limit spacing instead of a width. The exposure class plays no part:
        // it is an ECP durability input, and neither ACI 24.3.2 nor SBC 24.3.2 reads it.
        fun spacingCrackCheck(codeName: String, clause: String, sourceNote: String) =
            com.civileg.app.domain.calculations.CrackSpacingCheck.of(
                codeName = codeName,
                clause = clause,
                sourceNote = sourceNote,
                sectionWidthMm = width,
                coverMm = cover,
                numberOfBars = crackFaceSteel.numberOfBars,
                barDiameterMm = crackFaceSteel.barDiameter,
                steelAreaMm2 = crackFaceSteel.astProvided,
                effectiveDepthMm = effectiveDepth,
                serviceMomentKnm = serviceMomentGoverning,
                fyMpa = fy
            )
        val crackWidthCheck = when (code) {
            DesignCode.ECP ->     if (exposureClass == null) {
                com.civileg.app.domain.entities.CrackWidthCheckResult(
                    calculatedWidth = null,
                    allowableWidth = 0.0,
                    notComputed = com.civileg.app.domain.entities.CrackWidthNotComputedReason.EXPOSURE_CLASS_NOT_ENTERED,
                    codeReference = "ECP 203 Table 4-12 maximum crack width for the exposure class of the tension surface",
                    clause = "ECP 203 Table 4-12"
                )
            } else if (crackFaceSteel.astProvided <= 0.0 || crackFaceSteel.numberOfBars <= 0) {
                com.civileg.app.domain.entities.CrackWidthCheckResult(
                    calculatedWidth = null,
                    allowableWidth = exposureClass.crackWidthLimitMm,
                    notComputed = com.civileg.app.domain.entities.CrackWidthNotComputedReason.NO_PROVIDED_STEEL,
                    codeReference = "ECP 203 Table 4-12 maximum crack width for the exposure class of the tension surface",
                    clause = "ECP 203 Table 4-12"
                )
            } else if (serviceMomentGoverning <= 0.0) {
                com.civileg.app.domain.entities.CrackWidthCheckResult(
                    calculatedWidth = null,
                    allowableWidth = exposureClass.crackWidthLimitMm,
                    notComputed = com.civileg.app.domain.entities.CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT,
                    codeReference = "ECP 203 Table 4-12 maximum crack width for the exposure class of the tension surface",
                    clause = "ECP 203 Table 4-12"
                )
            } else {
                val terms = com.civileg.app.domain.calculations.beam.EcpCrackWidth.terms(
                    com.civileg.app.domain.calculations.beam.EcpCrackWidth.Inputs(
                        sectionWidthMm = width,
                        sectionDepthMm = height,
                        effectiveDepthMm = effectiveDepth,
                        steelAreaMm2 = crackFaceSteel.astProvided,
                        barDiameterMm = crackFaceSteel.barDiameter,
                        fcuMpa = fcu,
                        serviceMomentKnm = serviceMomentGoverning,
                        exposureClass = exposureClass
                    )
                )
                com.civileg.app.domain.entities.CrackWidthCheckResult(
                    calculatedWidth = terms.widthMm(),
                    allowableWidth = exposureClass.crackWidthLimitMm,
                    notComputed = null,
                    codeReference = "ECP 203 Table 4-12 maximum crack width for the exposure class of the tension surface",
                    clause = "ECP 203 Table 4-12"
                )
            }
            DesignCode.ACI -> spacingCrackCheck(
                codeName = "ACI 318",
                clause = com.civileg.app.domain.calculations.CrackSpacing.ACI_24_3_2,
                sourceNote = "The text of 24.3.2 is read through the SBC 304 reproduction, which " +
                    "carries the same table; no ACI print is held"
            )
            DesignCode.SBC -> spacingCrackCheck(
                codeName = "SBC 304",
                clause = com.civileg.app.domain.calculations.CrackSpacing.SBC_24_3_2,
                sourceNote = ""
            )
        }

        // The crack-width check decides isSafe, so the table that decides the record carries it. It was absent from
        // this list while its verdict could make the whole beam unsafe, which is how five PASS rows came to sit above a
        // failure sentence. A check that did not run says so in its own row, with the reason the entity already words.
        val crackWidthRow = DesignSafetyCheck(
            name = "Crack width",
            value = crackWidthCheck.calculatedWidth ?: crackWidthCheck.spacingProvidedMm ?: 0.0,
            limit = if (crackWidthCheck.hasSpacing) (crackWidthCheck.spacingMaxMm ?: 0.0) else crackWidthCheck.allowableWidth,
            unit = "mm",
            isSafe = crackWidthCheck.isSafe,
            notAssessed = crackWidthCheck.notComputed != null,
            reason = crackWidthCheck.notComputed?.labelEn,
            key = "crack_width"
        )

        // The saved ratio is a measurement only when every term in it was measured. The deflection term is a stand-in
        // where Table 4-10 does not apply (the ratio is withdrawn there and a computed deflection is required), and a
        // capacity of zero against a live demand makes its term an artefact of the guard. Where either holds, the row
        // saves as not measured instead of claiming a number.
        val utilizationMeasured = defCheck.tableApplies &&
            topCapacity > 0.0 && bottomCapacity > 0.0 && totalShearCapacity > 0.0

        return BeamResult(
            width = width, depth = height, mu = mu, vu = vu,
            crackWidthCheck = crackWidthCheck,
            shearCodeReview = shearReview,
            // Completeness derived from the inputs that can decide it, never a literal. This was `false` on every beam
            // the app ever built, so every report said the code acceptance review was incomplete whatever the design -
            // a printed status nobody computed. The exposure class is decided through the crack-width check, which is
            // the input that check needs; the link steel type through its own three states. The other two UNRESOLVED
            // lines are applicability statements the page takes no input for, so they stay sentences on the report.
            codeAcceptanceComplete = crackWidthCheck.isComputed &&
                linkSteelType != com.civileg.app.domain.calculations.beam.LinkSteelType.NOT_ENTERED,
            reinforcementBottom = ReinforcementBar(
                numBars = bottomRes.numberOfBars, diameter = bottomRes.barDiameter.toInt(),
                weightKg = bottomBarWeight
            ),
            reinforcementTop = ReinforcementBar(
                numBars = topRes.numberOfBars, diameter = topRes.barDiameter.toInt(),
                weightKg = topBarWeight
            ),
            stirrups = StirrupReinforcement(
                diameter = stirrupDia.toInt(), spacing = stirrupSpacing,
                // The row a reader sees carries the number and, where the shear design did not set that number, the
                // words that say so. A governed beam reads exactly as it did.
                description = "${shearRes.numLegs}-leg ${stirrupDia.toInt()} mm @ ${stirrupSpacing} mm" +
                    (if (shearRes.spacingIsNominal)
                        " (nominal minimum detailing: the shear design did not set this spacing)" else ""),
                numLegs = shearRes.numLegs, weightKg = stirrupWeight,
                spacingIsNominal = shearRes.spacingIsNominal,
                // The same three values the takeoff used: the sheet reads them here, so it schedules the count
                // the card and the BOQ were weighed with.
                spacingAtSupport = supportSpacingMm, spacingAtMidspan = stirrupSpacing,
                condensationZoneLength = supportZoneMm
            ),
            safetyChecks = safetyChecks + listOf(crackWidthRow),
            // A check that did not run cannot read as a pass: a beam with no exposure class entered comes back not
            // safe with the reason on the crack-width row, rather than safe with the check never made.
            isSafe = flexureSafe && shearSafe && sectionRowsSafe && defCheck.isSafe && crackWidthCheck.isSafe,
            concreteVolume = concreteVolume,
            steelWeight = totalSteelWeight,
            cost = cost,
            code = code,
            appliedMoment = mu,
            appliedShear = vu,
            supportType = supportType,
            span = span,
            momentCapacity = if (topMoment >= bottomMoment) topCapacity else bottomCapacity,
            shearCapacity = totalShearCapacity,
            steelRatio = rho,
            deflection = defCheck.calculatedDeflection,
            allowableDeflection = defCheck.allowableDeflection,
            utilizationRatio = maxOf(
                topMoment / max(topCapacity, 1e-9),
                bottomMoment / max(bottomCapacity, 1e-9),
                vu / max(totalShearCapacity, 1e-9),
                defCheck.ratio
            ),
            utilizationIsFailureMarker = !utilizationMeasured,
            neutralAxisDepth = if (topMoment >= bottomMoment) topRes.neutralAxisDepth else bottomRes.neutralAxisDepth,
            warnings = warnings + "\u062a\u0631\u0643\u064a\u0628 \u0627\u0644\u0623\u062d\u0645\u0627\u0644 \u0627\u0644\u0645\u0633\u062a\u062e\u062f\u0645 \u0641\u064a \u0627\u0644\u062a\u0635\u0645\u064a\u0645: " + loadCombination.description,
            codeNotes = codeNotes + "Design load combination applied: " + loadCombination.description + " (" + loadCombination.name + ")",
            calculationSteps = steps,
            bentUp = bentUp,
            coverMm = cover,
            deflectionCheck = defCheck
        )
    }

    fun designSlab(lxM: Double, lyM: Double, deadLoad: Double, liveLoad: Double, fcu: Double, fy: Double, ts: Double, preferredDiameter: Int, code: DesignCode, type: SlabType = SlabType.SOLID, prestressForce: Double = 0.0, dropPanelThickness: Double = 0.0, columnSize: Double = 400.0, openingWidth: Double = 0.0, openingLength: Double = 0.0, ribWidth: Double = 100.0, ribSpacing: Double = 500.0, exposureClass: Int = 1, deflectionConditionsConfirmed: Boolean = false, unitPriceConcrete: Double? = null, unitPriceSteel: Double? = null, supportCondition: com.civileg.app.domain.calculations.base.SlabSupportCondition = com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED): SlabResult {
        InputGuard.positive("lx", lxM)
        InputGuard.positive("ly", lyM)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("ts", ts)

        // The page used to offer these two types and collect a column size, a drop panel thickness
        // and a prestress force for them, none of which this engine read: they fell through to the
        // two-way solid path, punching was never checked, and the result went out labelled flat
        // slab or post-tensioned. Refuse loudly instead of issuing a solid-slab design under a name
        // it was never designed for.
        require(type.designedBySlabEngine) {
            "Slab type '${type.displayNameEn}' is not designed on this page" + when (type) {
                SlabType.FLAT -> ": use the Flat Slab page. The column size and the drop panel thickness entered here are not used by this engine."
                SlabType.POST_TENSION -> ": use the Post-Tensioned page. The prestress force entered here is not used by this engine."
                else -> ""
            }
        }

        return try {
            val domainCode = code
            
            if (type == SlabType.HOLLOW_BLOCK) {
                val hordiDesign = CalculationFactory.getHordiSlabDesign(domainCode)
                // P4-4 (§9.38): معاملات التحميل من CodeProvisions حسب الكود المختار
                // (كانت 1.4D+1.6L ثابتة لكل الأكواد — ECP فقط)
                val hordiProv = CodeProvisions.forCode(domainCode)
                val wu = (hordiProv.loadFactorDead * deadLoad + hordiProv.loadFactorLive * liveLoad)
                val s = ribSpacing / 1000.0
                val wuRib = wu * s
                val span = max(lxM, lyM)
                val muRib = wuRib * span.pow(2) / 8.0
                val vuRib = wuRib * span / 2.0
                
                val res = hordiDesign.designHordiSlab(
                    fcu = fcu, fy = fy, ribWidth = ribWidth, ribSpacing = ribSpacing,
                    totalThickness = ts, toppingThickness = 50.0, span = span * 1000.0,
                    designMoment = muRib, designShear = vuRib, loadCombination = LoadCombination.DEAD_LIVE
                )
                
                // Structured, topping-independent ECP geometry failures (clear width, rib width): real, not assumed.
                val hordiGeometryFailed = domainCode == DesignCode.ECP && ribWidth > 0 && ribSpacing > 0 && ts > 50.0 &&
                    com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.geometry(ribWidth, ribSpacing, ts, 50.0)
                        .take(2).any { !it.passed }
                // A hollow-block panel is topping plus ribs with voids between them. lx x ly x ts counted the
                // voids as concrete, overstating both the volume and the cost on a page whose quantities are
                // meant to be exact. The net section is the one HordiReviewTakeoff.concreteM3 uses for a
                // 1 m strip; 50.0 is the topping thickness this branch passes to the engine above.
                val concreteVol = HollowBlockSteel.concreteVolumeM3(lxM, lyM, ts, 50.0, ribWidth, ribSpacing)
                    ?: (lxM * lyM * ts / 1000.0) // the engine above refuses a degenerate rib geometry, so this
                    // is unreachable for a designed panel; it keeps the gross figure rather than a false zero.
                // res.providedReinforcement is the steel of ONE rib: muRib above is wu per rib, so the engine's
                // area is mm2 per rib. The weight needs mm2 per metre of width, which is that area times
                // 1000 / ribSpacing. The old line used the per-rib area as if it were per metre, so a 500 mm
                // rib spacing reported half the rib steel. The topping mesh is the one the engine designed
                // (SBC 9.8.1.7 -> Table 24.4.3.2), counted in both directions; where the engine designs none
                // (ECP, ACI) it is absent and nothing is added for it.
                val steelW = HollowBlockSteel.weightKg(
                    res.providedReinforcement, ribSpacing, res.toppingMeshAreaPerMetre, lxM, lyM
                )
                // Cost uses only the unit prices the user typed; with none, the design is unpriced (0.0), never a built-in rate.
                val costVal = if (unitPriceConcrete != null && unitPriceSteel != null) concreteVol * unitPriceConcrete + steelW * unitPriceSteel else 0.0

                return SlabResult(
                    unitPriceConcrete = unitPriceConcrete, unitPriceSteel = unitPriceSteel,
                    type = type, thickness = ts, isSafe = res.isSafe, code = code,
                    reinforcementMain = ReinforcementBar(spacing = res.barSpacing, diameter = res.barDiameter.toInt()),
                    momentX = muRib, utilizationRatio = res.utilizationRatio,
                    // The engine already knows the ratio it passed is a stand-in, and which check closed. Dropping
                    // the marker here is what let the page print that stand-in as a percentage with a colour.
                    utilizationIsFailureMarker = res.utilizationIsFailureMarker,
                    utilizationMeasuredRatio = res.utilizationMeasuredRatio,
                    utilizationMarkerCheck = res.utilizationMarkerCheck,
                    concreteVolume = concreteVol, steelWeight = steelW, cost = costVal,
                    safetyChecks = listOf(DesignSafetyCheck("Engine aggregate verdict (flexure + shear + adoption + material)", res.requiredReinforcement, res.providedReinforcement, "mm²", res.isSafe)),
                    warnings = res.warnings + buildList {
                        add("ASSUMED INPUT: topping thickness is fixed at 50 mm on this screen (not entered by the user). The result is not an engineering acceptance. Use the Hordi slab screen with the real topping.")
                        val clearRibSpacing = ribSpacing - ribWidth
                        if (domainCode == DesignCode.ECP) {
                            // ECP 203-2025 6-2-2-1: the same rules the dedicated Hordi screen enforces.
                            if (ribWidth > 0 && ribSpacing > 0 && ts > 50.0) {
                                com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.geometry(ribWidth, ribSpacing, ts, 50.0)
                                    .filterNot { it.passed }
                                    .forEach { add("${it.clause} NOT MET with the assumed 50 mm topping: ${it.requirement}") }
                            }
                        } else if (clearRibSpacing / 12.0 > 50.0) add("The assumed 50 mm topping is below clear rib spacing/12 = ${"%.1f".format(clearRibSpacing / 12.0)} mm (SBC 304 9.8.2.1.1, applies only if permanent fillers are used; filler type not declared).")
                    },
                    codeNotes = res.codeNotes,
                    bondClassAssessed = res.bondClassAssessed,
                    barBondClass = res.barBondClass,
                    // Topping is assumed, so no qualification can be complete on this path.
                    serviceabilityAssessed = false,
                    assessedFailure = if (hordiGeometryFailed) true else res.assessedFailure
                )
            }

            if (type == SlabType.WAFFLE) {
                val waffleDesign = CalculationFactory.getWaffleSlabDesign(domainCode)

                val waffleInput = WaffleSlabDesign.WaffleSlabInput(
                    lx = lxM * 1000.0,
                    ly = lyM * 1000.0,
                    ribSpacing = ribSpacing,
                    ribWidth = ribWidth,
                    ribHeight = ts - 50.0,
                    toppingThickness = 50.0,
                    solidHeadSize = columnSize.coerceAtLeast(400.0),
                    columnWidth = columnSize,
                    fcu = fcu,
                    fy = fy,
                    liveLoad = liveLoad,
                    deadLoad = deadLoad,
                    designCode = domainCode,
                    supportCase = WaffleSlabDesign.SupportCase.ON_COLUMNS
                )

                val waffleResult = waffleDesign.design(waffleInput)

                val concreteVol = waffleResult.concreteVolume
                val steelW = waffleResult.steelWeight
                val costVal = 0.0
                val barSpacing = 0.0
                val barDiameter = 0

                return SlabResult(
                    type = type,
                    thickness = ts,
                    isSafe = waffleResult.isSafe,
                    code = code,
                    reinforcementMain = ReinforcementBar(
                        spacing = barSpacing,
                        diameter = barDiameter,
                        weightKg = steelW
                    ),
                    momentX = 0.0,
                    utilizationRatio = waffleResult.utilizationRatio,
                    utilizationIsFailureMarker = waffleResult.utilizationIsFailureMarker,
                    utilizationMeasuredRatio = waffleResult.utilizationMeasuredRatio,
                    utilizationMarkerCheck = waffleResult.utilizationMarkerCheck,
                    concreteVolume = concreteVol,
                    steelWeight = steelW,
                    cost = costVal,
                    serviceabilityAssessed = false,
                    // A listed check that failed is a failure on every waffle engine, not only on the one that sets
                    // assessed = true. The ECP engine (WaffleBeamDesign) hardcodes assessed = false and carries its
                    // failures in safetyChecks, so keying on `assessed` alone stored a failed panel as NOT_ATTEMPTED:
                    // the slabs page then printed "no design produced" where the waffle page printed FAIL for the same
                    // panel. A scoped result with no failing check still reads NOT_ATTEMPTED, which `assessed` alone
                    // cannot say either.
                    assessedFailure = waffleResult.hasFailedChecks ||
                        (waffleResult.assessed && !waffleResult.isSafe),
                    solidHeadSizeMm = waffleResult.solidHeadSizeMm,
                    columnWidthMm = waffleResult.columnWidthMm,
                    warnings = waffleResult.warnings,
                    safetyChecks = waffleResult.safetyChecks.map {
                        DesignSafetyCheck(it.name, it.calculated, it.limit, it.unit, it.passed, direction = it.direction)
                    }
                )
            }

            // ── Solid slab → delegate to the code-specific SlabDesign engine (P0-2) ──
            // The previous inline path applied ECP's 1.4D+1.6L load factors and an ECP-style
            // 0.87·fy lever arm to every code, so ACI and SBC silently returned ECP numbers.
            // The engine now owns the code-dependent design; this block only maps its result
            // onto SlabResult. lxM/lyM are metres here, the engines work in mm.
            // ECP: cover from Table 4-13 for the chosen exposure class (never less than the bar diameter) and d from the real bar diameter.
            // SBC: SBC 304-CR-2018 Table 20.6.1.3.1, slab not exposed to weather or ground, 20 mm (exposure is not asked on this page; stated in the notes).
            val slabCover = if (domainCode == DesignCode.ECP) max(ECPSlab.slabCover(exposureClass, fcu), preferredDiameter.toDouble()) else com.civileg.app.domain.calculations.slab.SbcSolidSlab.COVER_NOT_EXPOSED
            val sbcAci = domainCode != DesignCode.ECP
            val fcCyl = fcu  // SBC: the input IS the cylinder strength f'c (the page labels it so); no cube conversion
            val slabEngine = if (domainCode == DesignCode.ECP) ECPSlab(slabCover, preferredDiameter.toDouble()) else CalculationFactory.getSlabDesign(domainCode)
            val shortM = min(lxM, lyM)
            val longM = max(lxM, lyM)
            val shortSpanMm = shortM * 1000.0
            val longSpanMm = longM * 1000.0
            // kN/m² — D+L factored per code — P4-4: driven by CodeProvisions (§9.38)
            val prov = CodeProvisions.forCode(domainCode)
            val wu = prov.loadFactorDead * deadLoad + prov.loadFactorLive * liveLoad    // من CodeProvisions — ECP 203 3-2-1-1 / ACI,SBC §5.3.1
            val isTwoWay = longM <= 2.0 * shortM

            val mainRes: SlabDesignResult
            val secondaryRes: SlabDesignResult?
            val muX: Double
            val muY: Double
            if (isTwoWay) {
                // ECP 203-2025 Table 6-1 / Eq 6-7, 6-8 apply only for live load <= 5 kN/m2.
                // Above 5 kN/m2 the print's own cross-reference in the two-way slab clause names a table
                // (جدول (٣-٦)) that carries no alpha and no beta: chapter 3 is six printed pages of load
                // combinations and gamma factors and holds no table at all, and read as Table 6-3 - the way
                // this print typesets a hyphen group, member part first and chapter part second - it is the
                // minimum slab thickness table. So the print's own route to a live load above 5 kN/m2 leads
                // nowhere, and stopping here is the correct direction rather than a missing table to implement.
                require(domainCode != DesignCode.ECP || liveLoad <= 5.0) {
                    "Two-way ECP coefficient method (Table 6-1) is valid for live load <= 5 kN/m2; live load is $liveLoad kN/m2"
                }
                val supports = SlabSupportConditions(
                    EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
                    EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
                )
                if (sbcAci) {
                    // SBC 304-CR-2018 gives no coefficient table for a simply supported two-way panel (8.10 direct design needs column-supported continuous panels).
                    // 8.2.1 permits any procedure satisfying equilibrium: the short-direction strips carry the full load (wu lx^2/8), the long direction gets As,min (Table 8.6.1.1).
                    val sb = com.civileg.app.domain.calculations.slab.SbcSolidSlab
                    mainRes = sb.strip(wu * shortM * shortM / 8.0, wu * shortM / 2.0, fcCyl, fy, ts, shortSpanMm, slabCover, preferredDiameter.toDouble(), "Short strip", "الشريط القصير")
                    secondaryRes = sb.strip(0.0, 0.0, fcCyl, fy, ts, longSpanMm, slabCover, preferredDiameter.toDouble(), "Long strip (minimum steel)", "الشريط الطويل (حد أدنى للحديد)")
                    muX = wu * shortM * shortM / 8.0
                    muY = 0.0
                } else {
                val tw = slabEngine.designTwoWaySlab(
                    fcu, fy, ts, shortSpanMm, longSpanMm, supports, wu, LoadCombination.DEAD_LIVE
                )
                mainRes = tw.shortDirection
                secondaryRes = tw.longDirection
                // Displayed moments are the ones each engine actually designed for. ECP scales
                // the positive (mid-span) coefficient with the span of that direction; ACI/SBC
                // design for the larger of mid-span/support and pre-scale their long-direction
                // coefficient by 1/ratio², i.e. they use lx² for both directions.
                val c = tw.momentCoefficients
                muX = c.positiveShort * wu * shortM * shortM
                muY = c.positiveLong * wu * longM * longM
                }
            } else {
                val mu = wu * shortM * shortM / 8.0
                mainRes = if (sbcAci) com.civileg.app.domain.calculations.slab.SbcSolidSlab.strip(mu, wu * shortM / 2.0, fcCyl, fy, ts, shortSpanMm, slabCover, preferredDiameter.toDouble(), "Slab strip", "شريط البلاطة")
                else slabEngine.designOneWaySlab(
                    fcu, fy, ts, shortSpanMm, mu, wu * shortM / 2.0, LoadCombination.DEAD_LIVE
                )
                secondaryRes = null
                muX = mu
                muY = 0.0
            }

            // Bar placement keeps the user's preferred diameter (the solid-slab bar selector
            // must keep working) and derives spacing from the engine's code-required steel,
            // clamped to the engine's own per-code limits: min 50 mm (ECPSlab) / 100 mm
            // (ACISlab·SBCSlab), max the code's own ceiling.
            InputGuard.positive("preferredDiameter", preferredDiameter)
            val minSpacing = if (domainCode == DesignCode.ECP) 50.0 else 100.0
            val sbcSb = com.civileg.app.domain.calculations.slab.SbcSolidSlab
            // SBC: one-way 7.7.2.3 (3h, 450) and Table 24.3.2 crack-control spacing; two-way 8.7.2.2 (2h, 450 at critical sections).
            val crackLimit = if (sbcAci && !isTwoWay) sbcSb.crackSpacingLimit(fy, slabCover) else Double.POSITIVE_INFINITY
            // ECP: the three ceilings 6-2-1-2-6 prints, each read from its own item rather than from one app number.
            // The main bars sit in a moment region, so item 4's flat 200 mm and item 5's 3t both apply and the tighter
            // governs; a two-way panel's long-direction bars are main bars too and take the same ceiling. A one-way
            // panel's distribution bars take item 7's own ceiling - five times the main pitch, and four bars per
            // metre - which is NOT item 4's 200 mm, the number this page used to apply to them as well.
            val ecpMainCeiling = if (domainCode == DesignCode.ECP) SlabBarSpacingCeiling.mainBarsMomentRegion(ts) else null
            val maxSpacing = if (sbcAci) (if (isTwoWay) sbcSb.maxSpacingTwoWay(ts) else minOf(sbcSb.maxSpacingOneWay(ts), crackLimit)) else ecpMainCeiling!!.limitMm
            val barArea = PI / 4.0 * preferredDiameter * preferredDiameter
            fun placeBar(required: Double, maxS: Double = maxSpacing): Pair<Double, Double> {
                val spacing = (barArea * 1000.0 / max(required, 1.0)).coerceIn(minSpacing, maxS)
                return spacing to barArea * 1000.0 / spacing
            }

            val mainRequired = mainRes.requiredReinforcement
            // What the area alone would have asked for: above the ceiling means the ceiling is what decided the pitch.
            val mainWanted = barArea * 1000.0 / max(mainRequired, 1.0)
            val (mainSpacing, mainProvided) = placeBar(mainRequired)

            // One-way secondary (shrinkage and temperature) steel: spacing lesser of 4h and 300 mm (SBC 24.4.3.3).
            // ECP distribution bars: item 7 against the main pitch this panel was just placed at.
            val ecpDistributionCeiling = if (domainCode == DesignCode.ECP && !isTwoWay) SlabBarSpacingCeiling.distribution(mainSpacing) else null
            val secondaryMaxSpacing = when {
                sbcAci && !isTwoWay -> minOf(4.0 * ts, 300.0)
                ecpDistributionCeiling != null -> ecpDistributionCeiling.limitMm
                else -> maxSpacing
            }

            val secondaryRequired = if (secondaryRes != null) secondaryRes.requiredReinforcement
                else if (domainCode == DesignCode.ECP) 0.2 * mainProvided  // ECP 203 6-2-1-2-3 item 7: distribution steel >= 1/5 of main steel area
                else if (sbcAci) sbcSb.asMin(fy, ts)  // SBC 24.4.3.2 / Table 7.6.1.1: shrinkage and temperature steel
                else slabEngine.getMinReinforcementRatio() * 1000.0 * ts  // one-way temp/shrinkage steel
            val (secondarySpacing, secondaryProvided) = placeBar(secondaryRequired, secondaryMaxSpacing)
            val secondarySafe = (secondaryRes == null || secondaryRes.isSafe) &&
                secondaryProvided >= secondaryRequired - 1e-6
            val secondaryBar = ReinforcementBar(spacing = secondarySpacing, diameter = preferredDiameter)
            val secondaryWanted = barArea * 1000.0 / max(secondaryRequired, 1.0)
            // The clause is cited where it decided the pitch, not on every row: a ceiling that did not bind is not a
            // reason the reader can see, and this page already carries a lot of text.
            val spacingNotes = buildList {
                if (ecpMainCeiling != null && mainWanted > ecpMainCeiling.limitMm + 1e-9) {
                    add(SlabBarSpacingCeiling.mainBarsNote(preferredDiameter, mainSpacing, ts, arabic = false))
                }
                if (ecpDistributionCeiling != null && secondaryWanted > ecpDistributionCeiling.limitMm + 1e-9) {
                    add(SlabBarSpacingCeiling.distributionNote(preferredDiameter, secondarySpacing, mainSpacing, arabic = false))
                }
            }

            val isEcp = domainCode == DesignCode.ECP
            // ECP 203-2025 6-2-1-2-3 item 9: slab thicker than 160 mm needs a top mesh of at least 20 % of the main steel and at least 5 bars of 8 mm per m.
            val topMeshReq = if (isEcp && ts > 160.0) max(0.2 * mainProvided, 5.0 * PI / 4.0 * 8.0 * 8.0) else 0.0
            val topDia = if (topMeshReq > 0.0 && PI / 4.0 * 64.0 * 1000.0 / 50.0 < topMeshReq) preferredDiameter else 8
            val topSpacing = if (topMeshReq > 0.0) (PI / 4.0 * topDia * topDia * 1000.0 / topMeshReq).coerceIn(50.0, 200.0) else 0.0
            val topMeshProv = if (topMeshReq > 0.0) PI / 4.0 * topDia * topDia * 1000.0 / topSpacing else 0.0
            val topMeshSafe = topMeshProv >= topMeshReq - 1e-6
            val topMeshBar = if (topMeshReq > 0.0) ReinforcementBar(spacing = topSpacing, diameter = topDia) else ReinforcementBar(spacing = 0.0)

            val concreteVol = lxM * lyM * ts / 1000.0
            val steelW = (mainProvided + secondaryProvided + topMeshProv * 2.0) * lxM * lyM * 7850.0 / 1e6
            // Cost uses only the unit prices the user typed; with none, the design is unpriced (0.0), never a built-in rate.
            val costVal = if (unitPriceConcrete != null && unitPriceSteel != null) concreteVol * unitPriceConcrete + steelW * unitPriceSteel else 0.0
            val vu = wu * shortM / 2.0
            val flexureSafe = mainProvided >= mainRequired - 1e-6
            val shearSafe = vu <= mainRes.shearCapacity
            // SBC/ACI: Table 7.3.1.1 is an exemption from the deflection calculation (7.3.1.1), not a pass/fail limit; ECP keeps its 6-2-1-2-6-2 minimum.
            // ECP 203-2025 6-2-1-2-6-2: a DECLARED support condition carries its own span/thickness ratio
            // (L/30 simply supported, L/35 continuous one end, L/40 continuous both ends, printed 6-4).
            // Undeclared keeps the engine's simply-supported value; nothing is presumed.
            val declaredMinT = if (isEcp && !isTwoWay && supportCondition != com.civileg.app.domain.calculations.base.SlabSupportCondition.UNSPECIFIED)
                ECPSlab.minSlabThickness(shortSpanMm, supportCondition) else mainRes.minThickness
            val thicknessSafe = sbcAci || ts >= declaredMinT
            // Serviceability: a check that is required but not implemented is NOT ASSESSED (incomplete), never a pass; a known numeric failure still outranks it.
            val defl = if (isEcp) ECPSlab.deflectionExemption(!isTwoWay, shortSpanMm, longSpanMm, ts, fy, liveLoad, deflectionConditionsConfirmed, supportCondition)
                else sbcSb.deflectionExemption(!isTwoWay, if (isTwoWay) shortSpanMm else shortSpanMm, ts, fy, deflectionConditionsConfirmed)
            // SBC/ACI crack control is the spacing limit (checked below), so no separate exemption row.
            val crack = if (isEcp) ECPSlab.crackExemption(exposureClass, fy, liveLoad, ts) else null
            val serviceabilityDone = if (isEcp) (defl != null && crack != null && defl.exempt && crack.exempt) else defl.exempt
            val serviceChecks = buildList {
                // The name names the check. Whether the exemption was met is carried by isSafe/notAssessed
                // and printed in the status column, never folded into the name. The reason is the exemption
                // test's own sentence: it names the clause (4-3-1-3-1, 4-3-2-6, Table 4-10) or the input the test was missing.
                // The row reads the note's own state, not the words in it: exempt and calculated-with-a-number are
                // assessed, a check the clause requires and this page did not settle is not.
                if (defl != null) add(DesignSafetyCheck("Deflection", defl.value, defl.limit, defl.unit, defl.exempt, notAssessed = !defl.note.assessed, reason = if (defl.note.assessed) "" else defl.text))
                if (crack != null) add(DesignSafetyCheck("Cracking", crack.value, crack.limit, crack.unit, crack.exempt, notAssessed = !crack.note.assessed, reason = if (crack.note.assessed) "" else crack.text))
            }
            val serviceNotes = buildList {
                // One sentence per support condition, from the family's table: the row the declared condition
                // selects, and the analysis the page actually runs. Undeclared keeps no row and says so.
                add("Support condition: " + com.civileg.app.domain.calculations.base.SupportConditionNote.note(
                    if (domainCode == DesignCode.ECP) DesignCode.ECP else DesignCode.SBC,
                    com.civileg.app.domain.calculations.base.SupportConditionNote.Member.SOLID_ONE_WAY,
                    supportCondition, shortSpanMm, ts, 1.0,
                    com.civileg.app.domain.calculations.base.SupportConditionNote.Analysis.SIMPLY_SUPPORTED_STRIP,
                    "CalculatorEngine.designSlab"
                ).text)
                // Two whole sentences: what happened to the check, then the engine's own line with its
                // clause and numbers. Both come from the note, so the state and the words cannot disagree.
                if (defl != null) add(defl.note.line())
                if (crack != null) add(crack.note.line("Cracking"))
                if (sbcAci) {
                    add("Code basis: SBC 304 clause numbers as printed" + (if (domainCode == DesignCode.ACI) ". ACI 318 evaluated from the SBC 304 text, which adopts ACI 318 clause for clause" else ""))
                    add("Materials: f'c is the cylinder strength entered on the page, phi per Table 21.2.2 from the net tensile strain, strain limit 0.004 (7.3.3.1), shear phi = 0.75 (Table 21.2.1 b), Vc = 0.17 sqrt(f'c) b d (22.5.6.1 with Nu = 0; the printed 22.5.5.1 in this SBC copy shows only the Vu limit)")
                    add("Cover ${"%.0f".format(slabCover)} mm: Table 20.6.1.3.1 slab not exposed to weather or ground; exposure to weather (40 or 50 mm) is not asked on this page. d = h - cover - db/2 with db = $preferredDiameter mm")
                    if (isTwoWay) add("Two-way panel: SBC 304 gives no coefficients for a simply supported panel (direct design 8.10 needs continuous column-supported panels). Per 8.2.1 the short-direction strip carries the full load (wu lx^2/8) and the long direction has As,min (Table 8.6.1.1); conservative, bar spacing at most min(2h, 450) (8.7.2.2)")
                    else add(com.civileg.app.domain.calculations.base.CrackingNote.spacing(
                        DesignCode.SBC, false, maxSpacing, minOf(3.0 * ts, 450.0), "CalculatorEngine.designSlab",
                        extraClauses = listOf("SBC 304 24.4.3.3")
                    ).text + "; secondary steel As,min with spacing at most min(4h, 300) (24.4.3.3)")
                }
                if (isEcp) add("Effective depth d = t - cover - db/2 with cover ${"%.0f".format(slabCover)} mm (Table 4-13, exposure class $exposureClass) and db = $preferredDiameter mm; long-span layer d lower by one db (the design reference)")
                if (topMeshReq > 0.0) add("Top mesh (t > 160 mm, ECP 203 6-2-1-2-3 item 9): required ${"%.0f".format(topMeshReq)} mm2/m each way, provided ${topDia}@${"%.0f".format(topSpacing)} mm")
                // The bar-spacing clause, in the words of the item that decided each pitch.
                addAll(spacingNotes)
            }

            val ref = if (domainCode == DesignCode.ECP) "(solid slab: Table 4-1 K limit, 6-2-1-2-3 minimum steel, Eq 6-6 minimum thickness; shear Eq 4-29 concrete only; secondary steel 6-2-1-2-3 item 7; bar spacing 6-2-1-2-6 items 4, 5 and 7)" else codeNoteRef(domainCode)
            val steps = listOf(
                CalculationStep(
                    stepNumber = 1, title = "Factored Load",
                    // The pair is named from the same factors the number beside it was computed with, so a code that
                    // takes 1.4 and 1.7 cannot print the 1.2 / 1.6 pair (see CodeProvisions.gravityFormula).
                    formula = com.civileg.app.domain.entities.CodeProvisions.gravityFormula(domainCode),
                    formulaWithValues = "wu = ${"%.2f".format(wu)} kN/m²",
                    result = "wu = ${"%.2f".format(wu)} kN/m²", unit = "",
                    codeReference = ref
                ),
                CalculationStep(
                    stepNumber = 2, title = "Design Moment",
                    formula = if (sbcAci && isTwoWay) "Mx = wu·lx²/8 (short strips carry the full load, SBC 8.2.1; long direction As,min)" else if (isTwoWay) "M = α·wu·L² (coefficient method)" else "M = wu·L²/8",
                    formulaWithValues = if (sbcAci && isTwoWay) "Mx = ${"%.2f".format(muX)} kN·m/m, long direction: As,min governs (no moment is designed)" else "Mx = ${"%.2f".format(muX)} kN·m/m, My = ${"%.2f".format(muY)} kN·m/m",
                    result = "Mx = ${"%.2f".format(muX)} kN·m/m", unit = "",
                    codeReference = ref
                ),
                CalculationStep(
                    stepNumber = 3, title = if (sbcAci) "Deflection exemption (Table 7.3.1.1)" else "Minimum Thickness",
                    formula = if (sbcAci) "h ≥ l/20·(0.4 + fy/700) exempts the deflection calculation (7.3.1.1, 7.3.1.1.1)" else "ts ≥ hmin (code deflection limit)",
                    formulaWithValues = "ts = ${"%.0f".format(ts)} mm vs hmin = ${"%.0f".format(declaredMinT)} mm",
                    // The step prints the state the note reached; it does not decide the word itself. A step
                    // that writes its own "exempt"/"not exempt" is a page stating a state the value does not
                    // carry, which is the defect this family exists to remove, one level down the trail.
                    result = if (sbcAci) (defl.note.stateWord + if (defl.note.state == com.civileg.app.domain.calculations.base.NoteState.EXEMPT) "" else ": the calculated deflection limits of 7.3.2 apply") else if (thicknessSafe) "OK" else "Thickness insufficient", unit = "mm",
                    codeReference = ref, isPass = thicknessSafe,
                    status = if (sbcAci && !defl.exempt) StepStatus.WARNING else if (thicknessSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
                ),
                CalculationStep(
                    stepNumber = 4, title = "Main Flexural Steel",
                    formula = if (sbcAci) "ρ = 0.85f'c/fy·[1 − √(1 − 2Rn/(0.85f'c))], Rn = Mu/(φ b d²), φ from Table 21.2.2, As ≥ As,min (Table 7.6.1.1)" else "As = M / (0.87fy·j·d)",
                    formulaWithValues = "As,req = ${"%.0f".format(mainRequired)} mm²/m → Ø$preferredDiameter c/c ${"%.0f".format(mainSpacing)} mm",
                    result = "As,prov = ${"%.0f".format(mainProvided)} mm²/m", unit = "",
                    codeReference = ref, isPass = flexureSafe,
                    status = if (flexureSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
                ),
                CalculationStep(
                    stepNumber = 5, title = "Secondary Steel",
                    formula = if (domainCode == DesignCode.ECP) "As,sec = max(0.2·As,main (6-2-1-2-3 item 7), long-direction design)" else "As,sec = As,min (Table 7.6.1.1 / 8.6.1.1) on b·h",
                    formulaWithValues = "As,req = ${"%.0f".format(secondaryRequired)} mm²/m → Ø$preferredDiameter c/c ${"%.0f".format(secondarySpacing)} mm",
                    result = "As,prov = ${"%.0f".format(secondaryProvided)} mm²/m", unit = "",
                    codeReference = ref, isPass = secondarySafe,
                    status = if (secondarySafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
                ),
                CalculationStep(
                    stepNumber = 6, title = "Shear Check",
                    formula = if (sbcAci) "vu = wu·L/2 ≤ φVc = 0.75·0.17√f'c·b·d (22.5.6.1 with Nu = 0, Table 21.2.1)" else "vu = wu·L/2 ≤ vc",
                    formulaWithValues = "vu = ${"%.2f".format(vu)} kN/m vs vc = ${"%.2f".format(mainRes.shearCapacity)} kN/m",
                    result = if (shearSafe) "OK" else "Shear reinforcement required", unit = "kN/m",
                    codeReference = ref, isPass = shearSafe,
                    status = if (shearSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
                )
            )

            return SlabResult(
                type = type,
                thickness = ts,
                // Strength (engine) + the code's own minimum-thickness/deflection limit, so a
                // too-thin slab can never be reported as SAFE with all three codes.
                isSafe = mainRes.isSafe && secondarySafe && flexureSafe && shearSafe && thicknessSafe && topMeshSafe,
                code = code,
                reinforcementMain = ReinforcementBar(spacing = mainSpacing, diameter = preferredDiameter, weightKg = steelW),
                reinforcementSecondary = secondaryBar,
                momentX = muX,
                momentY = muY,
                totalLoad = wu,
                // No band. The floor at 0.1 made a lightly loaded slab - where the minimum spacing gives far
                // more steel than the moment needs - print as if it were a tenth of the way to the limit, and
                // the 1.5 cap hid an overrun the same way. isSafe above is decided on the raw areas.
                utilizationRatio = mainRequired / max(mainProvided, 1.0),
                concreteVolume = concreteVol,
                steelWeight = steelW,
                cost = costVal,
                unitPriceConcrete = unitPriceConcrete, unitPriceSteel = unitPriceSteel,
                minThickness = declaredMinT,
                safetyChecks = listOf(
                    DesignSafetyCheck("Flexure (main)", mainProvided, mainRequired, "mm²/m", flexureSafe),
                    DesignSafetyCheck("Flexure (secondary)", secondaryProvided, secondaryRequired, "mm²/m", secondarySafe),
                    DesignSafetyCheck("Shear", vu, mainRes.shearCapacity, "kN/m", shearSafe),
                ) + (if (sbcAci) emptyList() else listOf(DesignSafetyCheck("Min Thickness", ts, declaredMinT, "mm", thicknessSafe, direction = CheckDirection.MINIMUM))) +
                (if (sbcAci && !isTwoWay) listOf(DesignSafetyCheck("Bar spacing (SBC 7.7.2.3, Table 24.3.2)", mainSpacing, maxSpacing, "mm", mainSpacing <= maxSpacing + 1e-9)) else emptyList()) + (if (topMeshReq > 0.0) listOf(DesignSafetyCheck("Top mesh (t > 160 mm)", topMeshProv, topMeshReq, "mm²/m", topMeshSafe, direction = CheckDirection.MINIMUM)) else emptyList()) + serviceChecks,
                suggestions = (if (domainCode == DesignCode.ACI) listOf("ACI 318 evaluated from SBC 304 text") else emptyList()) + mainRes.codeNotes + serviceNotes,
                // The engine's findings about the result it produced go in the warnings list, not in the suggestions:
                // the page and the sheet both read this field, and a failed check filed under "suggestions" is how a
                // slab that failed shear reached the DXF sheet with no warning on it at all.
                warnings = mainRes.warnings,
                warningsEn = mainRes.warningsEn,
                serviceabilityAssessed = serviceabilityDone,
                coverMm = slabCover,
                exposureClass = if (isEcp) exposureClass else 0,
                topMeshBar = topMeshBar,
                topMeshRequired = topMeshReq,
                longAsMinGoverns = sbcAci && isTwoWay,
                deflectionConditionsConfirmed = deflectionConditionsConfirmed,
                calculationSteps = steps
            )
        } catch (e: Exception) {
            // ADR-010: لا تُرجع isSafe=true عند الفشل — loud failure, no silent safe
            SlabResult(thickness = ts, isSafe = false, code = code, type = type,
                // A calculation that threw measured nothing, so its 0.0 must not be printed as 0% either.
                utilizationIsFailureMarker = true,
                utilizationMarkerCheck = "the calculation did not complete",
                suggestions = listOf("Calculation failed: ${e.message?.take(200) ?: "Unknown error"} / فشل الحساب"))
        }
    }

    fun calculateFooting(
        type: FootingType, p: Double, fcu: Double, fy: Double, soil: Double, colB: Double, colT: Double,
        code: DesignCode, p2: Double = 0.0, distance: Double = 0.0,
        /**
         * The second column's width and depth, mm, for a combined footing.
         *
         * Required for a combined design, and with no fallback: this call used to hand colB and colT to
         * designCombinedFooting as BOTH columns, so the second column was designed as the first one whatever the page
         * held, and a combined footing whose columns differ could not be expressed at all. Null is not "same as column
         * 1"; a combined design with either value missing returns a refusal naming the field, because a footing sized
         * on the wrong column's dimensions looks exactly like a design.
         */
        col2B: Double? = null, col2T: Double? = null,
        maxLeft: Double? = null, maxRight: Double? = null, maxTop: Double? = null, maxBottom: Double? = null,
        numPiles: Int = 4, pileDia: Double = 500.0, pileCapacity: Double = 500.0,
        /** Explicit unfactored (service) column load, kN. Required for the single-column plan/bearing design; never derived from [p]. */
        ps: Double? = null,
        /**
         * The service load under each column of a combined footing, kN, as the engineer entered them. They replace the
         * recovery this path used to make by dividing each factored load by the averaged factor, which assumes the live
         * load equals the dead one and comes out low on a dead-heavy footing.
         */
        serviceLoad1Kn: Double? = null,
        serviceLoad2Kn: Double? = null,
        /** Requested depth of the COMBINED footing, mm, from the screen's thickness field. The engine may raise it to its code minimum. */
        combinedThickness: Double = 600.0,
        /** Cover the user entered, mm. Null = the one per-code default (FootingCover). Set on the engine so the design and the
         *  bar schedule below report the same number. */
        coverMm: Double? = null,
        /**
         * The ECP inputs a footing's cover is read from: the exposure class of the tension surface, fcu, and the
         * environment row of Tables 2-21 to 2-23. An isolated ECP footing has no cover without them or a typed
         * [coverMm]: the code prints no cast-against-ground cover, so there is no constant to fall back on.
         */
        ecpCover: com.civileg.app.domain.calculations.exposure.EcpColumnInputs? = null
    ): FootingResult {
        InputGuard.positive("p", p)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("soil", soil)
        InputGuard.positive("colB", colB)
        InputGuard.positive("colT", colT)
        InputGuard.positive("combinedThickness", combinedThickness)
        // Only two footing types have a real design path here. Any other type must not be answered with an isolated-pad result under its name.
        require(type == FootingType.ISOLATED || type == FootingType.COMBINED) {
            when (type) {
                FootingType.STRAP -> "Strap footing is designed on its own Strap Footing page; this page does not design it."
                FootingType.STRIP -> "Strip footing is designed on its own Strip page; this page does not design it."
                FootingType.RAFT -> "Raft is designed on its own Raft page; this page does not design it."
                FootingType.PILE_CAP -> "Pile cap is designed on the Pile Foundation page; this page does not design it."
                else -> "${type.displayNameEn} footing is not supported yet: no design is issued for it."
            }
        }
        require(type != FootingType.COMBINED || (p2 > 0.0 && distance > 0.0)) {
            "Combined footing needs the second column load P2 and the distance between columns, both greater than zero."
        }
        // The second column's own size, stated by the caller. Definite assignment rather than a fallback: an isolated
        // footing has no second column and leaves both at 0.0, which nothing reads; a combined one cannot reach the
        // design below without a positive width and depth.
        val secondColumnWidthMm: Double
        val secondColumnDepthMm: Double
        if (type == FootingType.COMBINED) {
            if (col2B == null || col2T == null || col2B <= 0.0 || col2T <= 0.0) {
                return refusedResult(
                    type, code,
                    "Combined footing: the second column's width and depth were not entered, so no design is issued. " +
                        "A combined footing designed with one column's dimensions for both is a footing sized on the wrong " +
                        "loads and looks like a design, so it is refused instead.",
                    "قاعدة مشتركة: لم يُدخل عرض العمود الثاني وعمقه، فلا يصدر تصميم. القاعدة المصممة بأبعاد عمود واحد " +
                        "للعمودين مقاسة على أحمال غير أحمالها وتبدو تصميماً، فترفض بدلاً من ذلك."
                )
            }
            secondColumnWidthMm = col2B
            secondColumnDepthMm = col2T
        } else {
            secondColumnWidthMm = 0.0
            secondColumnDepthMm = 0.0
        }

        val domainCode = code
        maxLeft?.let { InputGuard.positive("maxLeft", it) }
        maxRight?.let { InputGuard.positive("maxRight", it) }
        require(maxLeft == null && maxRight == null) {
            "Property-line limits (Max Left / Max Right) are not supported: the footing/column offset and the axis of left/right are not modelled, so the limit cannot be checked. Clear the limit fields; no result is issued with an unchecked limit."
        }
        val footingEngine = CalculationFactory.getFootingDesign(domainCode)
        // ECP cover, resolved once and read by the design, the bar schedule and the card alike.
        // Table 4-13, in the group for all elements except walls and solid slabs, floored at the largest bar diameter,
        // against the clause 2-4-3-2-7 floor of Tables 2-21 to 2-23: both are minimums, so the larger governs, and the
        // result names the table and the row that won. A cover the user typed is his own input and is used as given,
        // unless it is below the minimum these rules give: then it is refused by name, because a cover under the table
        // is not his to lower and raising it silently would design on a number he did not enter.
        // With none of the three there is no cover the code prints, so an ECP footing refuses below instead of being
        // designed on a constant: the 50 mm that used to reach every isolated footing, and the 75 mm constant that
        // sized every combined one, came from nowhere in the code.
        // The largest-bar floor. A combined footing's bars come from its own selector, so its floor is that selector's
        // largest. An isolated pad has no selector to read before the cover: the design picks its bar from the cover, so
        // the floor here is the bar it assumes until it has picked - 16 mm, which is what the page's preferred diameter
        // used to default to before this commit removed it. Keeping that number keeps every cover this path resolves at
        // exactly where it was; the bar the design goes on to select is stated on the result and on the sheet.
        val largestBarForCoverMm =
            if (type == FootingType.COMBINED) {
                com.civileg.app.domain.calculations.ecp.ECPCombinedFooting.LARGEST_BAR_MM
            } else 16.0
        // The refusal sentence a cover this code cannot set produces, in both languages. Filled here and returned below
        // instead of thrown: a throw leaves the page saying the form is complete while nothing was designed, and the
        // sentence ends in a snackbar that is gone before anyone reads it.
        var coverRefusalEn: String? = null
        var coverRefusalAr: String? = null
        val ecpCoverRead: com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover? =
            if (domainCode == DesignCode.ECP) {
                when {
                    coverMm != null -> {
                        // A number he typed is his own input and is used as given, unless it is below what the code
                        // demands: the table, its row and the bar floor are minimums, and they are not his to lower.
                        // Below them the value is refused by name rather than raised into a number he did not enter.
                        val typed = coverMm!!
                        if (ecpCover != null) {
                            when (val minimum = com.civileg.app.domain.calculations.exposure.EcpColumnCover.cover(
                                ecpCover.exposureClass, ecpCover.fcuNmm2, largestBarForCoverMm,
                                ecpCover.durability,
                                com.civileg.app.domain.calculations.exposure.EcpCoverGroup.GENERAL
                            )) {
                                is com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover ->
                                    if (typed < minimum.mm) {
                                        coverRefusalEn =
                                            "The cover entered (${"%.0f".format(typed)} mm) is below the minimum this ECP " +
                                                "footing needs: ${minimum.governingTable}, ${minimum.governingRow}, gives " +
                                                "${"%.0f".format(minimum.mm)} mm. Enter that value or more, or clear the field " +
                                                "and let the exposure class and the environment row set it."
                                        coverRefusalAr =
                                            "الغطاء المدخل (${"%.0f".format(typed)} مم) أقل من الحد الأدنى الذي تحتاجه هذه " +
                                                "القاعدة وفق ECP: ${minimum.governingTable}، ${minimum.governingRow}، يعطي " +
                                                "${"%.0f".format(minimum.mm)} مم. أدخل هذه القيمة أو أكثر، أو امسح الحقل " +
                                                "ليدخله جدول الغطاء مع فئة التعرض وبند البيئة."
                                    }
                                is com.civileg.app.domain.calculations.exposure.CoverOutcome.Refused -> Unit
                            }
                        }
                        if (coverRefusalEn != null) null
                        else com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover(
                            typed, "", "the cover entered on the page, not read from a table"
                        )
                    }
                    ecpCover != null -> when (val read =
                        com.civileg.app.domain.calculations.exposure.EcpColumnCover.cover(
                            ecpCover.exposureClass, ecpCover.fcuNmm2, largestBarForCoverMm,
                            ecpCover.durability,
                            com.civileg.app.domain.calculations.exposure.EcpCoverGroup.GENERAL
                        )
                    ) {
                        is com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover -> read
                        is com.civileg.app.domain.calculations.exposure.CoverOutcome.Refused -> {
                            coverRefusalEn = read.reasonEn
                            coverRefusalAr = read.reasonAr
                            null
                        }
                    }
                    else -> null
                }
            } else null
        if (domainCode == DesignCode.ECP && coverRefusalEn == null && ecpCoverRead == null) {
            coverRefusalEn =
                "No cover to design this ECP footing on. ECP 203 reads it from Table 4-13 by the exposure class of the " +
                    "tension surface and fcu, and from the floor of clause 2-4-3-2-7 in Tables 2-21 to 2-23. Enter the " +
                    "exposure class and the environment row, or the cover itself; no constant stands in for them."
            coverRefusalAr =
                "لا يوجد غطاء لتصميم هذه القاعدة وفق ECP. يقرأه ECP 203 من جدول 4-13 حسب فئة تعرض سطح الشد وfcu، " +
                    "ومن حد البند 2-4-3-2-7 في الجداول 2-21 إلى 2-23. أدخل فئة التعرض وبند البيئة، أو الغطاء نفسه؛ " +
                    "ولا يقوم أي ثابت مقامهما."
        }
        // All three refusals leave by the same door: a result carrying the sentence, and no design behind it.
        if (coverRefusalEn != null) return refusedResult(type, code, coverRefusalEn!!, coverRefusalAr ?: coverRefusalEn!!)
        footingEngine.coverMm = ecpCoverRead?.mm ?: coverMm

        // The combined design's requested depth is the screen's thickness field (default 600 mm, the value it always used). The isolated design keeps
        // its own 600 mm request: the field belongs to the combined page and must not move the single footing.
        val initialDepth = if (type == FootingType.COMBINED) combinedThickness else 600.0

        if (type == FootingType.COMBINED && p2 > 0.0 && distance > 0.0) {
            val combinedRes = footingEngine.designCombinedFooting(
                fcu = fcu, fy = fy,
                axialLoad1 = p, axialLoad2 = p2,
                serviceLoad1Kn = serviceLoad1Kn, serviceLoad2Kn = serviceLoad2Kn,
                distanceBetweenColumns = distance,
                soilBearingCapacity = soil,
                footingDepth = initialDepth,
                loadCombination = LoadCombination.DEAD_LIVE,
                columnWidth = colB, columnDepth = colT,
                col2Width = secondColumnWidthMm, col2Depth = secondColumnDepthMm
            )
            val widthM = combinedRes.requiredWidth / 1000.0
            val lengthM = combinedRes.requiredLength / 1000.0
            val thickM = combinedRes.requiredThickness / 1000.0
            val concreteVolume = widthM * lengthM * thickM
            // The rows the design states, read rather than recovered: the counts, diameters and spacings come from the
            // result, and a row the design does not hold is zero - so the sheet and the schedule draw and price nothing
            // there, instead of a preferred diameter, a floor of 5 bars, a 150 mm spacing nobody chose or a 100 mm
            // deduction for a cover the page may not use. CombinedFootingSheetBars is the same rule the page's own
            // drawing path uses, so the screen, the PDF, the DXF and the schedule cannot disagree about one design.
            val rows = com.civileg.app.domain.calculations.utils.CombinedFootingSheetBars.forDesign(combinedRes)
            val barDia = rows.longitudinal.diaMm.toInt()
            val spacing = rows.longitudinal.spacingMm
            // The two counts the combined design states, by direction, and nothing else - the same rule the isolated
            // path below already follows. This used to read rows.longitudinal.count, which prefers a stated count over
            // the spacing and therefore read a per-metre design (numberOfBars = ceil(1000 / spacing)) as a count
            // across the width: on a 2100 mm footing at 125 mm the report printed 8 bars where 16 fit between the
            // covers, and the drawing drew 8. A design that states no count is a defect in the engine that made it,
            // and it surfaces as one here rather than as a plausible number on three surfaces.
            val numBarsX = requireNotNull(combinedRes.barsAcrossWidthCount) {
                "The combined design states no bar count for the row whose bars span the length. The report, the " +
                    "schedule and the drawing all print this count, and no adapter may invent it: the engine that " +
                    "designed this footing has to state it."
            }
            val numBarsY = requireNotNull(combinedRes.barsAcrossLengthCount) {
                "The combined design states no bar count for the row whose bars span the width. The report, the " +
                    "schedule and the drawing all print this count, and no adapter may invent it: the engine that " +
                    "designed this footing has to state it."
            }
            val transDia = rows.transverse.diaMm.toInt()
            val topMat = combinedRes.topReinforcement
            val topCount = rows.top.count
            val barAreaSingle = PI / 4.0 * barDia * barDia
            // Bottom and transverse bars as placed: L - 2 cover and B - 2 cover, straight (CombinedTopBar.straightMm, the same length the sheet and the BBS use).
            // The cover the combined engine itself used for d (ECP combined 75 mm, not the isolated-footing 50 mm), so weight, sheet, BBS and DXF share one value.
            // The cover the design itself ran on: the resolved one for ECP, the code's own for SBC and ACI. It used to be
            // ECPCombinedFooting.MIN_COVER here while the engine measured from that same constant - one number, no table.
            val coverPlaced = footingEngine.getMinCover()
            // The bottom bars' development on a combined footing. The length they have is the projection from the
            // column face to the bar end, and on this footing that is not a symmetric half-span: the columns sit where
            // the load resultant puts them, so the engine that placed the column has to state the face. A design that
            // states none gets the not-assessed sentence, which is the same rule the top mat's anchorage follows.
            val combinedDevelopment = combinedRes.column1FaceOffsetMm?.let { faceMm ->
                FootingDevelopmentNote.line(
                    listOfNotNull(
                        FootingDevelopmentNote.bottomRow(
                            code = code, strengthMpa = fcu, fyMpa = fy,
                            barDiaMm = rows.longitudinal.diaMm, spacingMm = rows.longitudinal.spacingMm,
                            coverMm = coverPlaced, availableMm = faceMm - coverPlaced,
                            label = "longitudinal at column 1"
                        )
                    )
                )
            } ?: if (rows.longitudinal.count > 0)
                "Bottom bar development not assessed: the design did not state where column 1 sits, so the length " +
                    "the bar has from the column face to its end is unknown." else null
            val totalLengthX = numBarsX * com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(lengthM * 1000.0, coverPlaced) / 1000.0
            val totalLengthY = numBarsY * com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(widthM * 1000.0, coverPlaced) / 1000.0
            // Top mat: cover to cover + one hook (CombinedTopBar: the design reference, ECP 203-2025 Table 4-7).
            val topDiaMm = topMat?.barDiameter ?: 0.0
            val coverTopMm = coverPlaced
            val topStraightMm = if (topCount > 0) com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(lengthM * 1000.0, coverTopMm) else 0.0
            // The top mat's anchorage, from the face the engine stated rather than a position recomputed here.
            // The top mat's anchorage as the design stated it. Nothing is recomputed here: the face, the bar and the
            // required length all come from the design that placed them, and a design that states none prints nothing.
            val topAnchorage = combinedRes.topAnchorage
            val topHookMm = if (topCount > 0) com.civileg.app.domain.calculations.utils.CombinedTopBar.hookMm(topDiaMm, combinedRes.requiredThickness, coverTopMm) else 0.0
            val totalLengthTop = topCount * (topStraightMm + topHookMm) / 1000.0
            val topAreaSingle = PI / 4.0 * topDiaMm * topDiaMm
            val transAreaSingle = PI / 4.0 * transDia * transDia
            val steelWeight = (totalLengthX * barAreaSingle + totalLengthY * transAreaSingle + totalLengthTop * topAreaSingle) * 7850.0 / 1e6
            val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices
            val safetyChecks = listOf(
                DesignSafetyCheck("Soil Bearing", combinedRes.soilPressure, soil, "kPa", combinedRes.soilPressure <= soil),
                // An unsupported punching geometry is listed as not assessed (isSafe false + notAssessed true, the convention
                // footingListedChecksFailed already understands), never as a failing check.
                DesignSafetyCheck("Punching Shear", combinedRes.punchingShearCheck.appliedShear, combinedRes.punchingShearCheck.shearCapacity, if (code == DesignCode.ACI) "kN" else "MPa",
                    isSafe = combinedRes.punchingShearCheck.isSafe && combinedRes.punchingShearCheck.assessed,
                    notAssessed = !combinedRes.punchingShearCheck.assessed,
                    reason = combinedRes.punchingShearCheck.notAssessedReason.orEmpty()),
                DesignSafetyCheck(flexureSteelName(combinedRes.reinforcement), combinedRes.reinforcement.astProvided, combinedRes.reinforcement.astRequired, "mm²", combinedRes.reinforcement.isSafe, direction = CheckDirection.MINIMUM)
            ) + listOfNotNull(
                // One-way shear is what makes an ECP combined footing unsafe at 600 mm, and it used to be missing from the listed checks, so the card read
                // UNSAFE with no failing row. When the engine exposes it, it is listed with its own numbers.
                combinedRes.oneWayShearCheck?.let {
                    DesignSafetyCheck("One-way Shear", it.appliedShear, it.shearCapacity, "kN", it.isSafe)
                }
            )
            return FootingResult(
                type = type, width = combinedRes.requiredWidth, length = combinedRes.requiredLength, thickness = combinedRes.requiredThickness,
                soilPressure = combinedRes.soilPressure, allowablePressure = soil,
                reinforcementBottom = ReinforcementBar(
                    // The combined footing's own count. The combined engine states no count of its own yet, so this
                    // path still counts on the width at the main spacing; its rows are the combined-design row.
                    numBars = numBarsX, diameter = barDia, spacing = spacing, weightKg = steelWeight
                ),
                isSafe = combinedRes.isSafe, code = combinedRes.code,
                refusalEn = combinedRes.refusalEn, refusalAr = combinedRes.refusalAr,
                concreteVolume = concreteVolume, steelWeight = steelWeight, cost = cost,
                barsX = numBarsX, barsY = numBarsY, barDiameter = barDia,
                // The transverse row the design selected: its own diameter when a column strip governs, the main mesh
                // otherwise (the engine's own transDia falls back to barDia where it is formed, not here).
                // The row's own spacing travels with it, as `rows.transverse` carries it: the same row the schedule,
                // the PDF and the DXF read. Left at the field's default 0.0 a reader can only treat it as "not given",
                // and two of them did - FootingScreen printed no spacing for the Y row and the DXF fell back to the
                // longitudinal pitch, so the transverse bars were drawn at a spacing the design never used.
                transverseBottom = ReinforcementBar(numBars = numBarsY, diameter = transDia, spacing = rows.transverse.spacingMm),
                utilizationRatio = combinedRes.soilPressure / soil,
                safetyChecks = safetyChecks,
                column1Size = Pair(colB, colT),
                // The second column as entered, not a copy of the first: this is the field the screen and the sheet
                // read, and until now both drew column 1 twice.
                column2Size = Pair(secondColumnWidthMm, secondColumnDepthMm),
                isCombined = true,
                distanceBetweenColumns = distance,
                // Top mat between the columns (hogging strip moment) from the engine: ECPCombinedFooting.longTopAs / SBC / ACI topReinf. Null = no hogging, no top mat.
                reinforcementTopX = topCount,
                topBarLength = topStraightMm,
                topBarHookLength = topHookMm,
                // The sheet prints this line as the top mat's source, so the anchorage sentence travels with it: a sheet
                // that states a hook and says nothing about its anchorage is the gap this row opened on.
                topLengthSource = (if (topCount > 0) com.civileg.app.domain.calculations.utils.CombinedTopBar.source(topDiaMm, combinedRes.requiredThickness, coverTopMm) else "") +
                    (topAnchorage?.let { ". " + it.line() } ?: ""),
                // The top mat's anchorage. ECP states its own (Eq 4-66 at the Table 4-7 hook coefficient); ACI and SBC
                // reach the same question through 25.4.3.1, whose hooked length is measured from the critical section to
                // the outside end of the hook - so the available length is the same projection from the column face, and
                // the requirement is the hooked-bar expression rather than the straight one. psi_c and psi_r are taken as
                // 1.0: the page holds no tie information and no separate cover on the extension beyond the hook, and
                // 25.4.3.2 permits both to be 1.0, which is the conservative side. No "not credited" line anywhere: the
                // print credits the hook, so the check credits it.
                topMatAnchorage = topAnchorage?.line() ?: combinedRes.column1FaceOffsetMm?.let { faceMm ->
                    if (topCount <= 0 || topDiaMm <= 0.0) null
                    else when (code) {
                        DesignCode.ECP -> null
                        DesignCode.ACI, DesignCode.SBC -> {
                            val hooked = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.aciHookedTension(
                                fcPrimeMpa = fcu, fyMpa = fy, dbMm = topDiaMm,
                                sideCoverMm = coverTopMm, coverBeyondHookMm = coverTopMm
                            )
                            val available = faceMm - coverTopMm
                            String.format(
                                "Top mat anchorage %s: %.0f mm available against %.0f mm required (%s, ACI 318 " +
                                    "25.4.3.1 hooked bar); psi_c and psi_r taken as 1.0 as 25.4.3.2 permits, because " +
                                    "the page holds no tie or extension-cover information. Measured from the column " +
                                    "face to the outside end of the hook.",
                                if (available + 1e-6 >= hooked.length) "OK" else "SHORT",
                                available, hooked.length,
                                if (hooked.minimum >= hooked.formulaLength) "the code minimum" else "the hook formula"
                            )
                        }
                    }
                },
                bottomDevelopment = combinedDevelopment
                    ?: if (topCount > 0) "Top mat anchorage not assessed: the design did not state where column 1 sits, " +
                        "so the length the bar has to anchor over is unknown." else null,
                // The row the design states, or none. A count with no diameter is not a row: this line used to answer 16 mm
                // for that state, and the schedule priced it as a bar nobody designed.
                topRow = if (topCount > 0 && topDiaMm > 0.0)
                    ReinforcementBar(numBars = topCount, diameter = topDiaMm.toInt(), spacing = topMat?.spacing ?: 0.0)
                else null,
                topBarDiameter = if (topCount > 0 && topDiaMm > 0.0) topDiaMm.toInt() else 0,
                // The combined design's steel is straight, cover to cover (totalLengthX/Y above); the schedule prices the same length.
                bottomBarDesignLengthXMm = com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(lengthM * 1000.0, coverPlaced),
                bottomBarDesignLengthYMm = com.civileg.app.domain.calculations.utils.CombinedTopBar.straightMm(widthM * 1000.0, coverPlaced),
                coverMm = coverPlaced,
                coverTable = ecpCoverRead?.governingTable?.takeIf { it.isNotBlank() },
                coverRow = ecpCoverRead?.governingRow,
                fcuMpa = fcu, fyMpa = fy,
                assessmentIncomplete = combinedRes.assessmentIncomplete
            )
        }

        // STRAP, STRIP, RAFT and PILE_CAP cannot be designed from this page's inputs: a strap
        // needs a strap beam and two columns, a strip a line load (kN/m), a raft the
        // full-building load and plan area, and a pile cap the pile data. Returning an
        // isolated-footing design for any of them is wrong, so no substitute result is
        // issued (ADR-010 loud failure); each type has its dedicated screen.
        require(type == FootingType.ISOLATED) {
            "This footing type ($type) is not designed from the single-column footing page: the inputs it needs are not collected here. Use its dedicated screen; no isolated-footing substitute is issued. / هذا النوع من القواعد لا يُصمَّم من شاشة القاعدة المنفصلة؛ استخدم الشاشة المخصصة له ولا تُصدر نتيجة بديلة."
        }

        // Plan size and bearing need the real unfactored load. No average factor or D/L split is assumed: without Ps no plan is designed.
        require(ps != null && ps > 0.0) {
            "Service load Ps (kN, unfactored) is required to design the plan and check bearing. Enter Ps; it is not derived from Pu."
        }
        val res = footingEngine.designIsolatedFooting(
            fcu = fcu, fy = fy, columnWidth = colB, columnDepth = colT,
            axialLoad = p, momentX = 0.0, momentY = 0.0,
            soilBearingCapacity = soil, footingDepth = initialDepth,
            loadCombination = LoadCombination.DEAD_LIVE,
            serviceAxialLoad = ps
        )

        val widthM = res.requiredWidth / 1000.0
        val lengthM = res.requiredLength / 1000.0
        val thickM = res.requiredThickness / 1000.0

        val concreteVolume = widthM * lengthM * thickM

        // The mesh the design states, read and not recovered.
        //
        // These two lines used to answer the page's preferred 16 mm and 150 mm when the engine stated neither
        // (`?: preferredDiameter`, `?: preferredSpacing`), so a design that stated no mesh was still drawn at
        // 16 mm @ 150 - 1340.4 mm2/m - beside the engine's own minimum of 1517 mm2/m on the case that found this:
        // the sheet reported the design below its own minimum because the drawing had supplied a mesh the design
        // never chose. A result that states no mesh now carries 0, and FootingViewModel.buildDxfDrawing already
        // draws no sheet for a spacing of 0 rather than a mesh nobody designed.
        //
        // The combined branch two hundred lines above was cured of the same substitution first
        // (CombinedFootingSheetBars.forDesign, "instead of a preferred diameter, a floor of 5 bars, a 150 mm spacing
        // nobody chose"); this is the isolated path taking the same rule.
        val barDia = res.reinforcement.barDiameter.toInt()
        val spacing = res.reinforcement.spacing

        // The two counts the design states, by direction, and nothing else. Each is named for the dimension it is
        // counted on: barsAcrossWidthCount counts the row spaced across the width, whose bars therefore run along the
        // length, and barsAcrossLengthCount counts the other one.
        //
        // This used to fall back to the adapter's own derivation when a result stated none: the main row's spacing
        // applied to both directions, at a flat 100 mm deduction that was a 50 mm cover on each side nobody entered.
        // A fallback here is a second source for a number the report, the schedule and the drawing all print, and a
        // second source is what this row removes. A result that states no count is a defect in the engine that made
        // it, and it surfaces as one here rather than as a plausible number in a report.
        //
        // Which is which: barsX is spaced across the width and its bars run along the length; barsY is spaced across
        // the length and its bars run along the width. The fields used to be named the other way round from that -
        // barsAlongLengthCount for the row counted across the width - so a reader had to take the count from the
        // dimension perpendicular to the run and not from the name. They are named for the dimension now.
        val numBarsX = requireNotNull(res.barsAcrossWidthCount) {
            "The design states no bar count for the row whose bars span the length. The report, the schedule and the " +
                "drawing all print this count, and no adapter may invent it: the engine that designed this footing " +
                "has to state it."
        }
        val numBarsY = requireNotNull(res.barsAcrossLengthCount) {
            "The design states no bar count for the row whose bars span the width. The report, the schedule and the " +
                "drawing all print this count, and no adapter may invent it: the engine that designed this footing " +
                "has to state it."
        }

        val barAreaSingle = PI / 4.0 * barDia * barDia
        val totalLengthX = numBarsX * lengthM
        val totalLengthY = numBarsY * widthM
        val steelWeight = (totalLengthX + totalLengthY) * barAreaSingle * 7850.0 / 1e6
        val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

        // The ceiling the mesh is held under, read once for the row below and for nothing else: the spacing is capped
        // inside the engine, and the page used to print only the outcome ("Ø16 @ 111 mm"), so a reader could not see
        // that the spacing was held under a ceiling, which term set it, or that the ceiling is the code's slab number
        // and not a footing clause. h is the designed thickness, which is what the 3h term needs.
        val spacingCeiling = FootingBarSpacingCeiling.of(res.code, res.requiredThickness)
        val safetyChecks = listOf(
            DesignSafetyCheck("Soil Bearing", res.soilPressure, soil, "kPa", res.soilPressure <= soil),
            // A punching geometry the engine could not assess is listed as a check that did not run, with the engine's
            // reason, so the card never shows a tick for a check nothing computed.
            DesignSafetyCheck("Punching Shear", res.punchingShearCheck.appliedShear, res.punchingShearCheck.shearCapacity, if (code == DesignCode.ACI) "kN" else "MPa",
                isSafe = res.punchingShearCheck.isSafe && res.punchingShearCheck.assessed,
                notAssessed = !res.punchingShearCheck.assessed,
                reason = res.punchingShearCheck.notAssessedReason.orEmpty()),
            // A clause floor that set the required area is named on the row, not left as one unexplained number: the
            // reader cannot tell 6-7-1 item 2 from a bending answer otherwise. The engine carries the minimum and its
            // basis; this only reads them. Where bending governs, the name is the plain one.
            DesignSafetyCheck(flexureSteelName(res.reinforcement), res.reinforcement.astProvided, res.reinforcement.astRequired, "mm²", res.reinforcement.isSafe, direction = CheckDirection.MINIMUM),
            // The ceiling itself, as its own row: the value is the spacing applied and the limit is the ceiling, so the
            // row states what the mesh was held under. It is a MAXIMUM row, not a capacity row: the two numbers are a
            // design value and its ceiling, not a demand and a capacity.
            DesignSafetyCheck(
                FootingBarSpacingCeiling.ROW_NAME,
                spacing,
                spacingCeiling.limitMm,
                "mm",
                // A design that states no spacing cannot claim to have been held under a ceiling: 0 <= 200 would read
                // as a pass for a mesh that does not exist.
                spacing > 0.0 && spacing <= spacingCeiling.limitMm + 1e-9,
                direction = CheckDirection.MAXIMUM
            )
        )

        // Each step states the clause that governs it, or says the rule is the app's own where no clause fixes the step. One
        // canned line used to sit under all five, so the bearing step cited the shear and punching equations and the plan-size
        // step cited nothing it performs. The flexural step names one requirement: whichever of flexure and the minimum
        // actually governs this design.
        // The minimum is the engine's own number, taken on the strip width it chose, so it is read from the result rather than
        // recomputed here. Where the engine exposes none, the flexural step says so instead of naming a clause that may not
        // have governed: the sheet states a fact about the design, not a null.
        val minSteel = res.minimumSteel
        val pService: Double = ps
        val steps = listOf(
            CalculationStep(
                stepNumber = 1, title = "Service Load and Plan Area",
                formula = "Plan area A = B x L sized from the entered service load Ps (net of overburden) and q_allow",
                formulaWithValues = "Ps = ${"%.0f".format(pService)} kN (entered); Pu = ${"%.0f".format(p)} kN (entered); plan area provided = ${"%.2f".format(res.requiredWidth * res.requiredLength / 1e6)} m²",
                result = "Ps = ${"%.0f".format(pService)} kN, Pu = ${"%.0f".format(p)} kN", unit = "",
                codeReference = footingStepRef(domainCode, 1, minSteel, res.reinforcement.astRequired)
            ),
            CalculationStep(
                stepNumber = 2, title = "Footing Dimensions",
                formula = "B × L ≥ A (proportioned to column)",
                formulaWithValues = "B × L = ${"%.2f".format(res.requiredWidth / 1000.0)} × ${"%.2f".format(res.requiredLength / 1000.0)} m",
                result = "${"%.0f".format(res.requiredWidth)} × ${"%.0f".format(res.requiredLength)} mm", unit = "",
                codeReference = footingStepRef(domainCode, 2, minSteel, res.reinforcement.astRequired)
            ),
            CalculationStep(
                stepNumber = 3, title = "Soil Bearing Check",
                formula = "q = P_service / A ≤ q_allow",
                formulaWithValues = "q = ${"%.0f".format(pService)} / ${"%.2f".format(res.requiredWidth * res.requiredLength / 1e6)} = ${"%.1f".format(res.soilPressure)} kPa vs ${"%.1f".format(soil)} kPa",
                result = if (res.soilPressure <= soil) "OK" else "Exceeds allowable", unit = "kPa",
                codeReference = footingStepRef(domainCode, 3, minSteel, res.reinforcement.astRequired), isPass = res.soilPressure <= soil,
                status = if (res.soilPressure <= soil) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            CalculationStep(
                stepNumber = 4, title = "Punching Shear",
                formula = "Vp ≤ Vc (u1 at d/2)",
                formulaWithValues = "Vp = ${"%.2f".format(res.punchingShearCheck.appliedShear)} ${if (code == DesignCode.ACI) "kN" else "MPa"} vs Vc = ${"%.2f".format(res.punchingShearCheck.shearCapacity)} ${if (code == DesignCode.ACI) "kN" else "MPa"}",
                result = if (res.punchingShearCheck.isSafe) "OK" else "Increase thickness", unit = if (code == DesignCode.ACI) "kN" else "MPa",
                codeReference = footingStepRef(domainCode, 4, minSteel, res.reinforcement.astRequired), isPass = res.punchingShearCheck.isSafe,
                status = if (res.punchingShearCheck.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            CalculationStep(
                stepNumber = 5, title = "Flexural Steel",
                formula = "As = M / (0.87fy·j·d)",
                formulaWithValues = "As,req = ${"%.0f".format(res.reinforcement.astRequired)} mm² → As,prov = ${"%.0f".format(res.reinforcement.astProvided)} mm²",
                // The result is the arrangement and it already ends in its own unit, the spacing in mm. A unit here
                // read "mm²", so the row printed "18Ø18 @ 111 mm mm²": a unit with no number in front of it, which a
                // reader takes as a filled-in area. The area is stated in the substitution line above, where it
                // belongs, and the row's unit is empty because the row's last number already carries one.
                result = "${numBarsX}Ø${barDia} @ ${"%.0f".format(spacing)} mm", unit = "",
                codeReference = footingStepRef(domainCode, 5, minSteel, res.reinforcement.astRequired), isPass = res.reinforcement.isSafe,
                status = if (res.reinforcement.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            )
        )

        // The bottom bars' development, from the geometry the sheet draws: the bar ends at the cover line beyond the
        // column, so the length it anchors over is the projection from the column face to that end. Both directions are
        // checked, because a pad's two rows are different bars at different spacings over different projections.
        val coverForDevelopment = coverMm ?: when (code) {
            DesignCode.ECP -> FootingCover.ECP_DEFAULT_MM
            DesignCode.SBC -> FootingCover.SBC_DEFAULT_MM
            DesignCode.ACI -> FootingCover.ACI_DEFAULT_MM
        }
        val development = FootingDevelopmentNote.line(
            listOfNotNull(
                FootingDevelopmentNote.bottomRow(
                    code = code, strengthMpa = fcu, fyMpa = fy,
                    barDiaMm = res.reinforcement.barDiameter, spacingMm = res.reinforcement.spacing,
                    coverMm = coverForDevelopment,
                    availableMm = (res.requiredWidth - colB) / 2.0 - coverForDevelopment,
                    label = "short direction"
                ),
                res.secondaryReinforcement?.let { sec ->
                    FootingDevelopmentNote.bottomRow(
                        code = code, strengthMpa = fcu, fyMpa = fy,
                        barDiaMm = sec.barDiameter, spacingMm = sec.spacing,
                        coverMm = coverForDevelopment,
                        availableMm = (res.requiredLength - colT) / 2.0 - coverForDevelopment,
                        label = "long direction"
                    )
                }
            )
        )

        return FootingResult(
            type = type, width = res.requiredWidth, length = res.requiredLength, thickness = res.requiredThickness,
            soilPressure = res.soilPressure, allowablePressure = soil,
            // The engine's own notes travel with its own numbers: the page and the report read the same list.
            codeNotes = res.codeNotes,
            reinforcementBottom = ReinforcementBar(
                // The engine's own count for the governing row. The fallback covers a result that states none,
                // which the isolated engines no longer do; it is the old derivation, kept only so such a result
                // still draws rather than drawing nothing.
                numBars = res.mainBarCount ?: numBarsX, diameter = barDia, spacing = spacing, weightKg = steelWeight
            ),
            isSafe = res.isSafe, code = res.code,
            refusalEn = res.refusalEn, refusalAr = res.refusalAr,
            bottomDevelopment = development,
            concreteVolume = concreteVolume, steelWeight = steelWeight, cost = cost,
            barsX = numBarsX, barsY = numBarsY, barDiameter = barDia,
            // The transverse direction's own row, when the engine designed that direction. This used to be the main
            // row copied - numBarsY at barDia and spacing - which drew one mesh twice and priced it twice as if the
            // design had said the second direction carried the same bars. The count is the bars that fit across the
            // width at the transverse spacing, the same rule the main row uses for its own direction; an engine that
            // states no second direction states no transverse row, and then nothing is drawn or priced for it.
            // The row whose bars run across the width, with the count the design states for that direction - not
            // "whichever row did not govern", which printed the other direction's count on a pad where the long
            // direction governed. A result that states no direction falls back to its secondary row, which is the
            // combined footing: it designs a second direction without naming which way it runs.
            transverseBottom = (res.reinforcementAlongWidth ?: res.secondaryReinforcement)
                ?.takeIf { it.barDiameter > 0 && it.spacing > 0.0 }
                ?.let { row ->
                    (res.barsAcrossLengthCount ?: res.secondaryBarCount)?.takeIf { it > 0 }?.let { count ->
                        ReinforcementBar(
                            numBars = count,
                            diameter = row.barDiameter.toInt(),
                            spacing = row.spacing
                        )
                    }
                },
            // The isolated design's steel is numBars x the full plan dimension, so the schedule prices that length.
            bottomBarDesignLengthXMm = lengthM * 1000.0, bottomBarDesignLengthYMm = widthM * 1000.0,
            utilizationRatio = res.soilPressure / soil,
            safetyChecks = safetyChecks,
            column1Size = Pair(colB, colT),
            // The sheet renders the steps and nothing else, so a sentence that is not a step is a sentence nobody
            // sees. The first step says where the cover came from, and the numbering below shifts by one with it.
            calculationSteps = listOf(
                CalculationStep(
                    stepNumber = 1, title = "Cover", formula = "", formulaWithValues = "",
                    result = footingCoverLine(domainCode, footingEngine.getMinCover(), ecpCoverRead),
                    unit = "", codeReference = footingCoverRef(domainCode, footingEngine.getMinCover(), ecpCoverRead)
                )
            ) + steps.map { it.copy(stepNumber = it.stepNumber + 1) },
            coverMm = footingEngine.getMinCover(),
            coverTable = ecpCoverRead?.governingTable?.takeIf { it.isNotBlank() },
            coverRow = ecpCoverRead?.governingRow,
            fcuMpa = fcu, fyMpa = fy,
            serviceLoadKn = ps,
            // The engine states the scope of what it could not complete - for an isolated footing, that the punching
            // check covers an interior column only (ECPFooting.PUNCHING_INTERIOR_ONLY). It was dropped here: the field
            // had exactly one assignment in this file, on the combined path below, so an isolated result kept its empty
            // default and neither the page's card nor the report's "Assessment notes" row could print it. The DXF
            // already tells the reader that bearing and punching are assessed on the result page, so that pointer was
            // to a page that did not say this.
            assessmentIncomplete = res.assessmentIncomplete
        )
    }

    fun calculateStrapFooting(
        col1Load: Double, col2Load: Double, distance: Double,
        col1W: Double, col1D: Double, col2W: Double, col2D: Double,
        soil: Double, fcu: Double, fy: Double,
        code: DesignCode, preferredDiameter: Int, strapWidth: Double = 400.0,
        /** Cover the user entered, mm. Null = the one per-code default (FootingCover); this is the value the strap was
         *  hard-wired to 75 for on every code, which left it designing at 75 while the schedule reported 50 under ECP. */
        coverMm: Double? = null,
        /**
         * The ECP inputs the strap's cover is read from, on the same terms as the single footing: the exposure class of
         * the tension surface, fcu, and the environment row of Tables 2-21 to 2-23. ECP prints no cast-against-ground
         * cover, so an ECP strap has none without them or a typed [coverMm].
         */
        ecpCover: com.civileg.app.domain.calculations.exposure.EcpColumnInputs? = null
    ): StrapFootingResult {
        InputGuard.positive("col1Load", col1Load)
        InputGuard.positive("col2Load", col2Load)
        InputGuard.positive("distance", distance)
        InputGuard.positive("col1W", col1W)
        InputGuard.positive("col1D", col1D)
        InputGuard.positive("col2W", col2W)
        InputGuard.positive("col2D", col2D)
        InputGuard.positive("soil", soil)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("strapWidth", strapWidth)
        // `preferredDiameter` is deliberately not guarded: this function never reads it.

        val design = CalculationFactory.getStrapFootingDesign(code)
        // The same resolution as the single footing, through the same function: Table 4-13 in the group for all elements
        // except walls and solid slabs, floored at the largest bar diameter, against the clause 2-4-3-2-7 floor of
        // Tables 2-21 to 2-23. Both are minimums, so the larger governs and the result names the table that won. A cover
        // the user typed is his own input. With none of the three an ECP strap refuses: the 50 mm it used to design on
        // was FootingCover's app rule, read from no table.
        val strapCoverRead: com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover? =
            if (code == DesignCode.ECP) {
                when {
                    coverMm != null -> {
                        // The same rule as the single and combined footings: a typed cover stands as given unless it
                        // is below the minimum the table, its row and the bar floor give, and then it is refused by
                        // name rather than raised into a number he did not enter.
                        val typed = coverMm!!
                        if (ecpCover != null) {
                            when (val minimum = com.civileg.app.domain.calculations.exposure.EcpColumnCover.cover(
                                ecpCover.exposureClass, ecpCover.fcuNmm2, preferredDiameter.toDouble(),
                                ecpCover.durability,
                                com.civileg.app.domain.calculations.exposure.EcpCoverGroup.GENERAL
                            )) {
                                is com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover ->
                                    if (typed < minimum.mm) throw IllegalArgumentException(
                                        "The cover entered (${"%.0f".format(typed)} mm) is below the minimum this ECP " +
                                            "strap footing needs: ${minimum.governingTable}, ${minimum.governingRow}, " +
                                            "gives ${"%.0f".format(minimum.mm)} mm. Enter that value or more, or clear " +
                                            "the field and let the exposure class and the environment row set it."
                                    )
                                is com.civileg.app.domain.calculations.exposure.CoverOutcome.Refused -> Unit
                            }
                        }
                        com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover(
                            typed, "", "the cover entered on the page, not read from a table"
                        )
                    }
                    ecpCover != null -> when (val read =
                        com.civileg.app.domain.calculations.exposure.EcpColumnCover.cover(
                            ecpCover.exposureClass, ecpCover.fcuNmm2, preferredDiameter.toDouble(),
                            ecpCover.durability,
                            com.civileg.app.domain.calculations.exposure.EcpCoverGroup.GENERAL
                        )
                    ) {
                        is com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover -> read
                        is com.civileg.app.domain.calculations.exposure.CoverOutcome.Refused ->
                            throw IllegalArgumentException(read.reasonEn)
                    }
                    else -> null
                }
            } else null
        require(code != DesignCode.ECP || strapCoverRead != null) {
            "No cover to design this ECP strap footing on. ECP 203 reads it from Table 4-13 by the exposure class of " +
                "the tension surface and fcu, and from the floor of clause 2-4-3-2-7 in Tables 2-21 to 2-23. Enter the " +
                "exposure class and the environment row, or the cover itself; no constant stands in for them."
        }
        val strapCoverMm = strapCoverRead?.mm ?: coverMm ?: FootingCover.defaultMm(code)
        val inputs = StrapFootingDesignEngine.Inputs(
            column1Load = col1Load, column2Load = col2Load,
            distanceBetweenColumns = distance,
            column1Width = col1W, column1Depth = col1D,
            column2Width = col2W, column2Depth = col2D,
            soilBearingCapacity = soil, fcu = fcu, fy = fy,
            strapBeamWidth = strapWidth,
            cover = strapCoverMm
        )
        // Route through the selected code engine so code notes/load factors apply (§P1-1).
        val res = design.design(inputs)
        // The strap sheet says where its cover came from, in one sentence built here and printed on both of the
        // fields a surface reads. On this page that source is often a typed number: the page collects a cover field
        // and does not yet collect the exposure class or the environment row, so the cover read comes back with no
        // table behind it. A table is named only when one governed, and the bar-diameter and 2-4-3-2-7 floors only
        // when one of them is what won - the read reports whichever it was.
        val strapCoverLine: String = if (code == DesignCode.ECP && strapCoverRead != null) {
            if (strapCoverRead.governingTable.isNotEmpty())
                "Cover %.0f mm: %s, %s".format(strapCoverRead.mm, strapCoverRead.governingTable, strapCoverRead.governingRow)
            else
                "Cover %.0f mm: %s, so it is not a table value and no table is named for it".format(strapCoverRead.mm, strapCoverRead.governingRow)
        } else FootingCover.note(code, inputs.cover, coverMm != null)

        val vol1 = (res.footing1.width * res.footing1.length * res.footing1.thickness) / 1e9
        val vol2 = (res.footing2.width * res.footing2.length * res.footing2.thickness) / 1e9
        // width/depth are mm and distance is mm → mm³/1e9 = m³.
        val volStrap = (res.strapBeam.width * res.strapBeam.depth * distance) / 1e9
        val totalConcreteVol = vol1 + vol2 + volStrap

        // The same quantities the strap footing bar schedule issues (BbsGenerator): both pad directions cover to cover,
        // straight, and the strap bars straight between the pads. The bend-up and the 40d end anchorage that used to be
        // here are gone with the schedule's: neither had a clause behind it, and the priced figure and the cutting list
        // have to measure the same bars, or the basis sentence printed beside this number is false. These two expressions
        // are the schedule's own; when either side moves, both move.
        fun padSteelKg(n: Int, d: Double, length: Double, width: Double): Double {
            // The cover the design ran on, the same one the schedule reads from the record; a literal here only agreed by luck.
            val lenX = (length - 2 * inputs.cover).coerceAtLeast(0.0)
            val lenY = (width - 2 * inputs.cover).coerceAtLeast(0.0)
            return n * (lenX + lenY) / 1000.0 * (d * d / 162.0)
        }
        fun strapBarsKg(n: Int, d: Double): Double = n * distance / 1000.0 * (d * d / 162.0)
        val r1 = res.footing1.reinforcement
        val r2 = res.footing2.reinforcement
        val steel1 = padSteelKg(r1.numberOfBars, r1.barDiameter.toInt().toDouble(), res.footing1.length, res.footing1.width)
        val steel2 = padSteelKg(r2.numberOfBars, r2.barDiameter.toInt().toDouble(), res.footing2.length, res.footing2.width)
        val steelStrap = (if (res.strapBeam.topReinforcement.placeable)
            strapBarsKg(res.strapBeam.topReinforcement.numberOfBars, res.strapBeam.topReinforcement.barDiameter.toInt().toDouble())
        else 0.0) + // a refused mat is not issued, so it is not priced: the engine's own rule, stated in the refusal
            strapBarsKg(res.strapBeam.bottomReinforcement.numberOfBars, res.strapBeam.bottomReinforcement.barDiameter.toInt().toDouble())
        val totalSteelW = steel1 + steel2 + steelStrap

        val q1 = res.soilPressure1
        val q2 = res.soilPressure2
        // A check the engine could not decide keeps its row and states why, the way the isolated footing path does
        // (the engine flags it, the row carries notAssessed and the reason, and the card prints the reason).
        val reactionReason = fsT(
            "ردّ فعل القاعدة لم يُحسب: الهندسة لا تحلّ ذراع العزم، فاستُبدل ردّ فعل بقيمة افتراضية، ولم يُقيَّم ضغط التربة",
            "The footing reaction was not computed: the geometry does not resolve the moment arm, so a value was substituted and the soil pressure was not assessed"
        )
        val thicknessReason = fsT(
            "لم يوجد سمك حتى 2000 مم يحقق قص الاختراق: السمك المعروض هو سقف البحث لا متطلبًا",
            "No depth up to the 2000 mm search ceiling satisfies punching: the thickness shown is the search ceiling, not a requirement"
        )
        val depthReason = fsT(
            "العمق غير كافٍ: المقطع لا يستوعب العزم (K > K_bal)، فلم تُحسب مساحة التسليح المطلوبة",
            "The depth is too small: the section cannot take the moment (K > K_bal), so the required steel area was not computed"
        )
        fun depthTooSmall(label: String) = res.flexureDepthTooSmall.contains(label)
        // One check object per fact, read where it belongs. This list used to be built once and handed to BOTH pads and
        // to the strap beam, so a pad's own checks carried the other pad's punching and the strap beam's flexure and
        // shear, and the screen and the PDF showed them as its own.
        val bearing1 = DesignSafetyCheck("Soil Bearing - Footing 1", q1, soil, "kPa",
            isSafe = res.reactionsComputed && q1 <= soil * 1.001,
            notAssessed = !res.reactionsComputed, reason = if (res.reactionsComputed) null else reactionReason)
        val bearing2 = DesignSafetyCheck("Soil Bearing - Footing 2", q2, soil, "kPa",
            isSafe = res.reactionsComputed && q2 <= soil * 1.001,
            notAssessed = !res.reactionsComputed, reason = if (res.reactionsComputed) null else reactionReason)
        val punching1 = DesignSafetyCheck("Punching Shear - Footing 1", res.punchingShear1, res.punchingCapacity1, "kN",
            isSafe = res.footing1ThicknessSatisfied && res.punchingShear1 <= res.punchingCapacity1,
            notAssessed = !res.footing1ThicknessSatisfied, reason = if (res.footing1ThicknessSatisfied) null else thicknessReason)
        val punching2 = DesignSafetyCheck("Punching Shear - Footing 2", res.punchingShear2, res.punchingCapacity2, "kN",
            isSafe = res.footing2ThicknessSatisfied && res.punchingShear2 <= res.punchingCapacity2,
            notAssessed = !res.footing2ThicknessSatisfied, reason = if (res.footing2ThicknessSatisfied) null else thicknessReason)
        val strapFlexureCheck = DesignSafetyCheck("Strap Beam Flexure (As)", res.strapAsRequired, res.strapAsProvided, "mm²",
            isSafe = !depthTooSmall("Strap beam") && res.strapAsRequired <= res.strapAsProvided,
            notAssessed = depthTooSmall("Strap beam"), reason = if (depthTooSmall("Strap beam")) depthReason else null)
        val strapShearCheck = DesignSafetyCheck("Strap Beam Shear", res.strapShear, res.strapShearCapacity, "kN", res.strapShear <= res.strapShearCapacity)
        // Whether a row can be BUILT is its own check, not a note beside the flexure row: "2827 provided against 2768
        // required" is correct arithmetic and says nothing about whether nine bars fit across a 400 mm beam. Without
        // these rows the aggregate below read safe over a beam the engine had already refused, and the report printed
        // "SAFE - Design Complies with Code" over a top mat that cannot be placed. The limit is the clear spacing the
        // code requires with the aggregate it assumed; the value is the clear gap the chosen bars actually leave.
        val strapTopPlacementCheck = DesignSafetyCheck(
            "Strap Beam Top Bar Placement",
            res.strapBeam.topReinforcement.clearSpacingMm,
            res.strapBeam.topReinforcement.minClearSpacingMm,
            "mm",
            isSafe = res.strapBeam.topReinforcement.placeable,
            reason = res.strapBeam.topReinforcement.placementProblem,
            direction = CheckDirection.MINIMUM
        )
        val strapBottomPlacementCheck = DesignSafetyCheck(
            "Strap Beam Bottom Bar Placement",
            res.strapBeam.bottomReinforcement.clearSpacingMm,
            res.strapBeam.bottomReinforcement.minClearSpacingMm,
            "mm",
            isSafe = res.strapBeam.bottomReinforcement.placeable,
            reason = res.strapBeam.bottomReinforcement.placementProblem,
            direction = CheckDirection.MINIMUM
        )
        // Footing flexure steel is judged by the engine (reinforcement.isSafe); it was missing from this verdict.
        val flexure1 = DesignSafetyCheck("Flexure Steel - Footing 1", res.footing1.reinforcement.areaProvided, res.footing1.reinforcement.areaRequired, "mm²",
            isSafe = !depthTooSmall("Footing 1") && res.footing1.reinforcement.isSafe,
            notAssessed = depthTooSmall("Footing 1"), reason = if (depthTooSmall("Footing 1")) depthReason else null,
            direction = CheckDirection.MINIMUM)
        val flexure2 = DesignSafetyCheck("Flexure Steel - Footing 2", res.footing2.reinforcement.areaProvided, res.footing2.reinforcement.areaRequired, "mm²",
            isSafe = !depthTooSmall("Footing 2") && res.footing2.reinforcement.isSafe,
            notAssessed = depthTooSmall("Footing 2"), reason = if (depthTooSmall("Footing 2")) depthReason else null,
            direction = CheckDirection.MINIMUM)

        // Each pad's verdict is its own rows, and its own flexure row is among them: a pad used to read safe off bearing
        // and punching alone while its own flexure row failed, and a row the engine could not assess reads false here.
        val footing1Checks = listOf(bearing1, punching1, flexure1)
        val footing2Checks = listOf(bearing2, punching2, flexure2)
        val strapChecks = listOf(strapFlexureCheck, strapShearCheck, strapTopPlacementCheck, strapBottomPlacementCheck)
        val footing1Safe = footing1Checks.all { it.isSafe }
        val footing2Safe = footing2Checks.all { it.isSafe }
        val strapSafe = strapChecks.all { it.isSafe }
        // One verdict for the design, read from the three group verdicts above. The core's own isSafe rests on the same
        // facts (bearing, punching, flexure, shear), so it is not recomputed here a third time; keeping it in the and-chain
        // would let the aggregate read safe over a row the card shows as not assessed.
        val safetyChecks = footing1Checks + footing2Checks + strapChecks
        val isSafe = footing1Safe && footing2Safe && strapSafe
        val utilization = maxOf(
            if (soil > 0) maxOf(q1, q2) / soil else 0.0,
            if (res.punchingCapacity1 > 0) res.punchingShear1 / res.punchingCapacity1 else 0.0,
            if (res.punchingCapacity2 > 0) res.punchingShear2 / res.punchingCapacity2 else 0.0,
            if (res.strapAsProvided > 0) res.strapAsRequired / res.strapAsProvided else 0.0,
            if (res.strapShearCapacity > 0) res.strapShear / res.strapShearCapacity else 0.0
        ).coerceAtLeast(0.0) // not capped: a ratio above 1.0 is a failure and is shown as computed

        // Each pad's bottom bars, checked the way an isolated pad's are: the bars end at the cover line beyond the
        // column, so the length they anchor over is the projection from the column face to that end, in both
        // directions. The pads are the same member the isolated path designs, and until now the strap sheet said
        // nothing about them.
        fun padDevelopment(pad: CalculatorEngine.FootingResult, colW: Double, colD: Double, label: String): String? =
            FootingDevelopmentNote.line(
                listOfNotNull(
                    FootingDevelopmentNote.bottomRow(
                        code = code, strengthMpa = fcu, fyMpa = fy,
                        barDiaMm = pad.barDiameter.toDouble(), spacingMm = pad.reinforcementBottom.spacing,
                        coverMm = pad.coverMm,
                        availableMm = (pad.width - colW) / 2.0 - pad.coverMm,
                        label = "$label across the width"
                    ),
                    FootingDevelopmentNote.bottomRow(
                        code = code, strengthMpa = fcu, fyMpa = fy,
                        barDiaMm = pad.barDiameter.toDouble(), spacingMm = pad.reinforcementBottom.spacing,
                        coverMm = pad.coverMm,
                        availableMm = (pad.length - colD) / 2.0 - pad.coverMm,
                        label = "$label along the length"
                    )
                )
            )

        return StrapFootingResult(
            code = code,
            footing1 = FootingResult(
                type = FootingType.ISOLATED, width = res.footing1.width, length = res.footing1.length, thickness = res.footing1.thickness,
                reinforcementBottom = ReinforcementBar(
                    numBars = res.footing1.reinforcement.numberOfBars,
                    diameter = res.footing1.reinforcement.barDiameter.toInt(),
                    spacing = res.footing1.reinforcement.spacing,
                    weightKg = steel1
                ),
                isSafe = footing1Safe, code = code, allowablePressure = soil,
                soilPressure = q1,
                concreteVolume = vol1, steelWeight = steel1, cost = 0.0, coverMm = inputs.cover,
                coverTable = strapCoverRead?.governingTable?.takeIf { it.isNotBlank() },
                coverRow = strapCoverRead?.governingRow,
                // padSteelKg above prices (plan dimension - 2 cover) in each direction, and the sheet draws the pad bars straight
                // between covers, so the priced length IS the net length: no bend-up is added here and none is priced. It used to
                // add 2(t - c) per bar, which made the schedule 850 mm longer than the steel it described on a 2000 mm pad at
                // t 500, c 75 - 2700 mm emitted against 1850 mm priced.
                bottomBarDesignLengthXMm = res.footing1.length - 2 * inputs.cover,
                bottomBarDesignLengthYMm = res.footing1.width - 2 * inputs.cover,
                barsX = res.footing1.reinforcement.numberOfBars,
                barsY = res.footing1.reinforcement.numberOfBars,
                barDiameter = res.footing1.reinforcement.barDiameter.toInt(),
                // A pad is one mesh both ways, stated rather than left to a reader's fallback.
                transverseBottom = ReinforcementBar(
                    numBars = res.footing1.reinforcement.numberOfBars,
                    diameter = res.footing1.reinforcement.barDiameter.toInt(),
                    spacing = res.footing1.reinforcement.spacing
                ),
                // No band: the pads are sized so q1 lands at the allowable, and the verdict above already
                // refuses anything past soil * 1.001, so a 0.0..1.5 clamp could only ever hide the one case
                // it was written for - a footing the engine could not size down. Print the real ratio.
                utilizationRatio = if (soil > 0) q1 / soil else 0.0,
                safetyChecks = footing1Checks
            ).let { it.copy(bottomDevelopment = padDevelopment(it, col1W, col1D, "pad 1")) },
            footing2 = FootingResult(
                type = FootingType.ISOLATED, width = res.footing2.width, length = res.footing2.length, thickness = res.footing2.thickness,
                reinforcementBottom = ReinforcementBar(
                    numBars = res.footing2.reinforcement.numberOfBars,
                    diameter = res.footing2.reinforcement.barDiameter.toInt(),
                    spacing = res.footing2.reinforcement.spacing,
                    weightKg = steel2
                ),
                isSafe = footing2Safe, code = code, allowablePressure = soil,
                soilPressure = q2,
                concreteVolume = vol2, steelWeight = steel2, cost = 0.0, coverMm = inputs.cover,
                coverTable = strapCoverRead?.governingTable?.takeIf { it.isNotBlank() },
                coverRow = strapCoverRead?.governingRow,
                // As pad 1: the net length is the priced length, and the sheet draws these bars straight between covers.
                bottomBarDesignLengthXMm = res.footing2.length - 2 * inputs.cover,
                bottomBarDesignLengthYMm = res.footing2.width - 2 * inputs.cover,
                barsX = res.footing2.reinforcement.numberOfBars,
                barsY = res.footing2.reinforcement.numberOfBars,
                barDiameter = res.footing2.reinforcement.barDiameter.toInt(),
                transverseBottom = ReinforcementBar(
                    numBars = res.footing2.reinforcement.numberOfBars,
                    diameter = res.footing2.reinforcement.barDiameter.toInt(),
                    spacing = res.footing2.reinforcement.spacing
                ),
                utilizationRatio = if (soil > 0) q2 / soil else 0.0,
                safetyChecks = footing2Checks
            ).let { it.copy(bottomDevelopment = padDevelopment(it, col2W, col2D, "pad 2")) },
            strapBeamWidth = res.strapBeam.width,
            strapBeamDepth = res.strapBeam.depth,
            strapTopReinforcement = ReinforcementBar(
                numBars = res.strapBeam.topReinforcement.numberOfBars,
                diameter = res.strapBeam.topReinforcement.barDiameter.toInt(),
                spacing = res.strapBeam.topReinforcement.spacing,
                placeable = res.strapBeam.topReinforcement.placeable,
                placementProblem = res.strapBeam.topReinforcement.placementProblem
            ),
            strapBottomReinforcement = ReinforcementBar(
                numBars = res.strapBeam.bottomReinforcement.numberOfBars,
                diameter = res.strapBeam.bottomReinforcement.barDiameter.toInt(),
                spacing = res.strapBeam.bottomReinforcement.spacing
            ),
            reactions = res.reactions,
            isSafe = isSafe,
            warnings = res.warnings,
            warningsEn = res.warningsEn,
            concreteVolume = totalConcreteVol,
            steelWeight = totalSteelW,
            utilizationRatio = utilization,
            safetyChecks = safetyChecks,
            // The cover the design ran on, read from the inputs the engine received. The sheet draws bars and cut lengths from this record, so a
            // default here that differs from the engine's own would make the sheet disagree with its design.
            coverMm = inputs.cover,
            stirrupDiaMm = res.strapBeam.stirrupDiameter,
            stirrupSpacingMm = res.strapBeam.stirrupSpacing,
            col1WidthMm = col1W, col1DepthMm = col1D, col2WidthMm = col2W, col2DepthMm = col2D,
            distanceMm = distance,
            coverTable = strapCoverRead?.governingTable?.takeIf { it.isNotBlank() },
            coverRow = strapCoverRead?.governingRow,
            codeNotes = listOf(strapCoverLine),
            calculationSteps = (listOf(
                CalculationStep(
                    stepNumber = 1, title = "Cover",
                    formula = "", formulaWithValues = "", result = strapCoverLine,
                    codeReference = footingCoverRef(code, inputs.cover, strapCoverRead)
                )
            ) + res.calculationSteps.mapIndexed { i, line ->
                CalculationStep(
                    stepNumber = i + 2, title = "Strap Design ${i + 1}",
                    formula = "", formulaWithValues = "", result = line,
                    codeReference = if (code == DesignCode.ECP) "(strap: Eq 4-46 punching, Eq 4-30 shear, Table 4-1 K-method; other clauses not compared)" else codeNoteRef(code)
                )
            }),
            fcuMpa = fcu, fyMpa = fy
        )
    }

    /**
     * The clause that governs one step of the footing page, per code, or the app's own rule where no clause fixes the step.
     * A step that borrows another step's clause reads as if its own rule were cited, which is worse than saying the rule is
     * the app's. [minSteelGoverns] decides the flexural step: the engine's limit is max(As,flexure, As,min), so the step
     * names the requirement that produced that maximum and not both.
     */
    /**
     * Where a footing's cover came from, in one sentence. The cover read reports the table and row that won, or
     * none when the cover was typed on the page; with no read at all the value is the code's own default, or the
     * app rule where the code assigns a footing no exposure class. Naming a table the number did not come from is
     * the defect this line exists to end, so an absent read never invents one.
     */
    private fun footingCoverRef(
        code: DesignCode,
        coverMm: Double,
        read: com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover?
    ): String = when {
        read != null && read.governingTable.isNotEmpty() -> "${read.governingTable}, ${read.governingRow}"
        read != null -> "App rule: the cover entered on the page; no table gives it"
        coverMm != FootingCover.defaultMm(code) -> "App rule: the cover entered on the page; no table gives it"
        code == DesignCode.ECP -> "App rule: the default for a member cast in ground; ECP 203 assigns a footing no exposure class"
        code == DesignCode.SBC -> "SBC 304 Table 20.6.1.3.1, concrete cast against ground"
        else -> "ACI 318 Table 20.6.1.3.1, concrete cast against ground"
    }

    private fun footingCoverLine(
        code: DesignCode,
        coverMm: Double,
        read: com.civileg.app.domain.calculations.exposure.CoverOutcome.Cover?
    ): String = when {
        read != null && read.governingTable.isNotEmpty() ->
            "Cover %.0f mm: %s, %s".format(coverMm, read.governingTable, read.governingRow)
        read != null ->
            "Cover %.0f mm: %s, so it is not a table value and no table is named for it".format(coverMm, read.governingRow)
        else -> FootingCover.note(code, coverMm, enteredByUser = coverMm != FootingCover.defaultMm(code))
    }

    private val footingAppPlanRef =
        "App rule: plan area and proportions are the app's own; no clause fixes them"

    /** ECP's bearing comparison: no clause number is held for it, and the sentence must not name another code's clause. */
    private val footingAppBearingEcpRef =
        "App rule: the allowable bearing is the value you entered; no clause number is held for the comparison"

    private val footingAppBearingSbcRef =
        "App rule: the allowable bearing is the value you entered; no SBC 304 clause number is held for the comparison"

    /** The minimum-steel clause is not read from the print yet: the step says the minimum governs and names no number. */
    private val footingAppMinSteelRef =
        "App rule: the minimum steel governs; its clause is not yet read from the print"

    /** One admission for every lane that cannot say which requirement governed: the engine exposes no minimum. */
    private val footingAppMinSteelNotExposedRef = "App rule: the engine that sized this footing exposes no minimum steel, so which requirement governed is not stated here"

    private fun footingStepRef(code: DesignCode, step: Int, minSteel: MinimumSteel, requiredMm2: Double): String {
        // The minimum governs when it is the larger of the two, because the result reports max(flexure, minimum).
        val minGoverns = minSteel is MinimumSteel.Known && minSteel.mm2PerMetre >= requiredMm2 - 1e-9
        return when (code) {
            DesignCode.ECP -> when (step) {
                1, 2 -> footingAppPlanRef
                3 -> footingAppBearingEcpRef
                4 -> "Eq 4-46 (punching; net force per Eq 4-44)"
                5 -> when {
                    minSteel is MinimumSteel.NotExposed -> footingAppMinSteelNotExposedRef
                    minGoverns -> footingAppMinSteelRef
                    else -> "Eq 4-4, Table 4-1 (single-reinforcement limit)"
                }
                else -> ""
            }
            DesignCode.ACI -> when (step) {
                1, 2 -> footingAppPlanRef
                3 -> "ACI 318 13.3.1"
                4 -> "ACI 318 22.6.5.2"
                5 -> when {
                    minSteel is MinimumSteel.NotExposed -> footingAppMinSteelNotExposedRef
                    minGoverns -> "ACI 318 Table 7.6.1.1"
                    else -> "ACI 318 22.2"
                }
                else -> ""
            }
            DesignCode.SBC -> when (step) {
                1, 2 -> footingAppPlanRef
                3 -> footingAppBearingSbcRef
                4 -> "SBC 304 22.6.4.1, 22.6.5.3"
                5 -> when {
                    minSteel is MinimumSteel.NotExposed -> footingAppMinSteelNotExposedRef
                    minGoverns -> "SBC 304 Table 7.6.1.1 via 13.3.3.1"
                    else -> "SBC 304 22.2"
                }
                else -> ""
            }
        }
    }

    private fun codeNoteRef(code: DesignCode): String = when (code) {
        DesignCode.ECP -> DesignCode.ECP.version
        DesignCode.ACI -> DesignCode.ACI.version
        DesignCode.SBC -> DesignCode.SBC.version
    }

    private fun barAreaMm2(diameter: Double): Double = Math.PI / 4.0 * diameter * diameter

    fun designStaircase(type: StairType, span: Double, riser: Double, tread: Double, deadLoad: Double, liveLoad: Double, fcu: Double, fy: Double, code: DesignCode, stairWidthMm: Double = 1200.0,
        supportCondition: StairSupportCondition = StairSupportCondition.UNSPECIFIED,
        landingLengthMm: Double? = null, landingWidthMm: Double? = null, landingThicknessMm: Double? = null,
        landingSpanDirection: LandingSpanDirection? = null,
        manualMainDia: Int? = null, manualMainSpacing: Double? = null, manualTopDia: Int? = null, manualTopSpacing: Double? = null
    ): StairResult {
        InputGuard.positive("stairWidthMm", stairWidthMm)
        InputGuard.positive("span", span)
        InputGuard.positive("riser", riser)
        InputGuard.positive("tread", tread)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        // Bars entered by hand are applied on the ECP lane only. On another lane the design would
        // be the engine's own bars and the page would present them as the ones the user entered, so
        // the calculation is refused instead of being reported as an incomplete design.
        val manualBarsEntered = (manualMainDia ?: 0) > 0 || (manualTopDia ?: 0) > 0
        if (manualBarsEntered && code != DesignCode.ECP) return StairResult(
            type = type, thickness = 0.0, reinforcement = ReinforcementBar(),
            distributionReinforcement = ReinforcementBar(), isSafe = false,
            concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0, code = code,
            riser = riser, tread = tread, stairWidthMm = stairWidthMm,
            calculationFailed = true,
            suggestions = listOf(
                "Nothing was calculated: bars entered by hand are applied on the ECP lane only, so the result " +
                    "would be for the bars the engine designs, not the ones you entered / لم يتم الحساب: الحديد " +
                    "المُدخل يدويًا يُطبَّق على الكود المصري فقط، لذا ستكون النتيجة للحديد الذي يصممه البرنامج وليس " +
                    "الحديد الذي أدخلته"
            )
        )

        // A step model is a cantilever step in every code: the statics is M = wu W²/2 and V = wu W
        // (see StairStaticsAnalysis), and each lane designs it against its own resistance, its own
        // limits and its own deemed-to-satisfy row. It used to be refused on the ACI and SBC lanes
        // because the case was routed per code, which is a fact about this file, not about the stair.
        val stepCantilever = type == StairType.CANTILEVER || type == StairType.SPIRAL
        return try {
            val geometry = StairFlightGeometry.from(span, riser, tread)
            val nTreads = geometry.treadCount
            val nRisers = geometry.riserCount
            val totalRise = geometry.riseMm / 1000.0
            // Adopted waist thickness (the app has no thickness input). Sized so the code's deemed-to-satisfy
            // span/thickness table is met (ECP Table 4-10 with Eq 4-81: Ln/t <= 25/(0.40+fy/700); ACI/SBC Table 7.3.1.1:
            // h >= l/20 * (0.4+fy/700)), rounded up to 10 mm, and never below the lane's own minimum waist.
            // No upper clamp: a thicker result is reported as is.
            // A cantilever step spans the stair width, and its deemed-to-satisfy row is the
            // cantilever one in every lane: ECP 203-2025 Table 4-10 gives Ln/t <= 10 for a solid slab
            // cantilever (divided by Eq. 4-81), and ACI 318 / SBC 304 Table 7.3.1.1 gives h >= l/10.
            // So the waist follows the width and not the flight run, on every lane.
            val thicknessSpanMm = if (stepCantilever) stairWidthMm else span * 1000.0
            val requiredWaistMm = when (code) {
                DesignCode.ECP -> thicknessSpanMm * (0.40 + fy / 700.0) / if (stepCantilever) 10.0 else 25.0
                DesignCode.ACI, DesignCode.SBC ->
                    thicknessSpanMm * (0.4 + fy / 700.0) / if (stepCantilever) 10.0 else 20.0
            }
            val laneMinWaistMm = when (code) {
                DesignCode.ECP -> com.civileg.app.domain.calculations.ecp.ECPStaircase.MIN_WAIST
                DesignCode.ACI -> com.civileg.app.domain.calculations.aci.ACIStaircase.MIN_WAIST
                DesignCode.SBC -> com.civileg.app.domain.calculations.sbc.SBCStaircase.MIN_WAIST
            }
            val defaultThickness = max(kotlin.math.ceil(requiredWaistMm / 10.0) * 10.0, laneMinWaistMm)

            val input = StaircaseInput(
                stairType = type.toDomain(),
                span = span,
                totalRise = totalRise,
                stairWidth = stairWidthMm / 1000.0,
                waistThickness = defaultThickness,
                fcu = fcu,
                fy = fy,
                deadLoad = deadLoad,
                liveLoad = liveLoad,
                riserCount = nRisers,
                going = tread,
                supportCondition = supportCondition,
                landingLengthMm = landingLengthMm,
                landingWidthMm = landingWidthMm,
                landingThicknessMm = landingThicknessMm,
                landingSpanDirection = landingSpanDirection,
                manualMainDia = manualMainDia,
                manualMainSpacing = manualMainSpacing,
                manualTopDia = manualTopDia,
                manualTopSpacing = manualTopSpacing
            )

            val result = CalculationFactory.getStaircaseDesign(code).designStaircase(input)

            val mainBar = parseBarSpec(result.mainRebar, result.mainRebarArea)
            val distBar = parseBarSpec(result.distributionRebar, result.distributionRebarArea)

            val utilization = result.safetyChecks.firstOrNull {
                it.name.contains("Flexure", ignoreCase = true) || it.name.contains("K ", ignoreCase = true)
            }?.let { if (it.limit > 0) (it.value / it.limit).coerceIn(0.1, 1.5) else 0.7 } ?: 0.7

            val concreteVolume = result.inclinedLength * (stairWidthMm / 1000.0) * defaultThickness / 1000.0
            // The schedule is issued: every row's cut geometry is the shape the stair sheet draws in its bar
            // shapes panel, cut by the same Detailing rules (SBC 304-CR-2018 Tables 25.3.1 and 25.3.2).
            val quantityReview = StairQuantityReviewer.review(
                stairWidthMm, geometry.runMm, geometry.riseMm,
                when (code) { DesignCode.ACI -> 38.0; DesignCode.SBC -> 40.0; else -> 25.0 },
                mainBar.diameter, mainBar.spacing, distBar.diameter, distBar.spacing,
                fabricationScheduleAvailable = true
            )
            // Compatibility scalar is explicitly a partial net quantity, never final steel. A
            // cantilever step carries its bars the other way round: main bars across the stair
            // width, spaced along the flight, and distribution bars along the flight on top.
            fun netKg(dia: Double, count: Int, lenMm: Double) = count * lenMm / 1000.0 * (dia * dia / 162.0)
            val steelWeight = if (stepCantilever) {
                val cantRunMm = geometry.runMm
                val mainCount = (((cantRunMm - 2 * 25.0) / mainBar.spacing.coerceAtLeast(1.0)).toInt() + 1).coerceAtLeast(1)
                val distCount = (((stairWidthMm - 2 * 25.0) / distBar.spacing.coerceAtLeast(1.0)).toInt() + 1).coerceAtLeast(1)
                netKg(mainBar.diameter.toDouble(), mainCount, stairWidthMm - 2 * 25.0) +
                    netKg(distBar.diameter.toDouble(), distCount, cantRunMm)
            } else quantityReview.netFlightSteelKg
            val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

            // The pair this sheet prints, from the same object the stair engine reads, so the row cannot state a
            // combination the calculation did not apply.
            val stairGravity = CodeProvisions.forCode(code)
            val ref = when (code) {
                DesignCode.ECP -> "Reference supplied: ECP 203 (scanned); stair equation coverage incomplete"
                DesignCode.ACI -> "Reference supplied: ACI 318; equation coverage incomplete"
                DesignCode.SBC -> "Reference supplied: SBC 304; equation coverage incomplete"
            }
            val steps = listOf(
                CalculationStep(
                    stepNumber = 1, title = "Geometry",
                    formula = "nt = round(1000*span/tread); nr = nt+1; rise = nr*riser",
                    formulaWithValues = "${nRisers} risers × ${"%.0f".format(riser)} mm, ${nTreads} treads × ${"%.0f".format(tread)} mm; waist h = ${"%.0f".format(defaultThickness)} mm ADOPTED by the app (not a user input)",
                    result = "Total rise ${"%.2f".format(totalRise)}", unit = "m",
                    codeReference = ref
                ),
                CalculationStep(
                    stepNumber = 2, title = "Factored Load",
                    // Derived, never typed: this line printed 1.2*DL/cos + 1.6*LL for every non-ECP code while
                    // SBCStaircase computes GAMMA_D 1.4 / GAMMA_L 1.7 (SBC 304-CR-2018 Table 5.3.1 Eq 5.3.1b), so
                    // an SBC stair sheet stated the lighter pair for a design done on the heavier one.
                    formula = "wu = " + String.format(java.util.Locale.US, "%.1f", stairGravity.loadFactorDead) +
                        "*DL + " + String.format(java.util.Locale.US, "%.1f", stairGravity.loadFactorLive) + "*LL",
                    formulaWithValues = "wu = ${"%.2f".format(result.horizontalLoad)} kN/m2",
                    result = "${"%.2f".format(result.horizontalLoad)}", unit = "kN/m2",
                    codeReference = ref
                ),
                CalculationStep(
                    stepNumber = 3, title = "Design Moment",
                    // The span is the one the analysis used: a step model spans the stair width, not the
                    // flight run, so a coefficient divided out of the entered run was the wrong number on
                    // every cantilever and spiral sheet.
                    formula = "Mu = wu*L^2*coefficient; coefficient = " + "%.4f".format(java.util.Locale.US,
                        if (result.analysisSpanM > 0.0 && result.horizontalLoad > 0.0)
                            result.maxMoment / (result.horizontalLoad * result.analysisSpanM * result.analysisSpanM)
                        else 0.0),
                    formulaWithValues = "Mu = ${"%.1f".format(result.maxMoment)} kN·m/m",
                    result = "${"%.1f".format(result.maxMoment)}", unit = "kN·m/m",
                    codeReference = ref
                ),
                CalculationStep(
                    stepNumber = 4, title = "Main Steel",
                    formula = if(code == DesignCode.ECP) "K = Mu/(fcu*b*d^2); As,req = Mu/((fy/1.15)*z), with minimum" else "Rn = Mu/(0.9*b*d^2); As,req = rho*b*d, with minimum",
                    formulaWithValues = "As,provided = ${"%.0f".format(java.util.Locale.US,result.mainRebarArea)} mm2/m; dia ${mainBar.diameter} mm at ${"%.0f".format(java.util.Locale.US,mainBar.spacing)} mm",
                    result = mainBar.barString, unit = "",
                    codeReference = ref,
                    // The step reflects the flexure strength row only. The overall result is not a pass while any row is
                    // NOT ASSESSED, and that must not paint main steel as a failed design.
                    isPass = mainSteelStepPass(result.safetyChecks) == true,
                    status = when (mainSteelStepPass(result.safetyChecks)) {
                        true -> StepStatus.CHECK_PASS
                        false -> StepStatus.CHECK_FAIL
                        null -> StepStatus.WARNING
                    }
                ),
                CalculationStep(
                    stepNumber = 5, title = "Distribution Steel",
                    formula = if(code == DesignCode.ECP) "As,dist = max(0.20*As,main; 4 bars/m floor, spacing <= 250 mm)" else "As,dist = max(0.20*As,main; 0.0018*b*h)",
                    formulaWithValues = "As,dist,provided = ${"%.0f".format(java.util.Locale.US,result.distributionRebarArea)} mm2/m; dia ${distBar.diameter} mm at ${"%.0f".format(java.util.Locale.US,distBar.spacing)} mm",
                    result = distBar.barString, unit = "",
                    codeReference = ref
                )
            )

            // Acceptance is a derived verdict, not a standing hedge: it is complete when every check
            // that ran passed and nothing was left out for a missing input. A row the engine could not
            // assess does not pass, so it keeps acceptance incomplete through isSafe on its own.
            // Every lane designs the landing on the same terms: the three dimensions supplied and the span
            // direction chosen. The gate used to add "and the code is ECP", so an ACI or SBC dog-leg whose
            // landing the lane did design could never be accepted as complete, whatever the page showed. The
            // direction is part of the test because it is part of the lanes' own test: none of the three
            // guesses a span for the landing, it names the landing not designed instead.
            val landingDesigned = type != StairType.DOUBLE_FLIGHT ||
                (landingSpanDirection != null &&
                    listOf(landingLengthMm, landingWidthMm, landingThicknessMm)
                        .all { it != null && it.isFinite() && it > 0.0 })
            val manualBarsApplied = manualMainDia == null || code == DesignCode.ECP
            val acceptanceComplete = result.isSafe && landingDesigned && manualBarsApplied

            StairResult(
                type = type,
                thickness = defaultThickness,
                reinforcement = mainBar,
                distributionReinforcement = distBar,
                isSafe = result.isSafe, // Implemented checks only; acceptance remains separate.
                concreteVolume = concreteVolume,
                steelWeight = steelWeight,
                cost = cost,
                code = code,
                safetyChecks = result.safetyChecks.map {
                    DesignSafetyCheck(name = it.displayName, value = it.value, limit = it.limit, unit = it.unit, isSafe = it.isSafe, notAssessed = it.notAssessed, reason = it.description, direction = it.direction)
                },
                utilizationRatio = utilization,
                flexureRatio = flexureRatioOf(result.safetyChecks)?.ratio,
                flexureRatioBasis = flexureRatioOf(result.safetyChecks)?.basis ?: "",
                mu = result.maxMoment,
                wu = result.horizontalLoad,
                span = span,
                riser = result.riser,
                tread = result.going,
                fcu = fcu,
                fy = fy,
                suggestions = result.safetyChecks.filterNot { it.isSafe }.map { it.description },
                calculationSteps = steps,
                stairWidthMm = stairWidthMm,
                supportCondition = supportCondition,
                landingLengthMm = landingLengthMm,
                landingWidthMm = landingWidthMm,
                landingThicknessMm = landingThicknessMm,
                analysisStatus = result.analysisStatus,
                analysisSpanM = result.analysisSpanM,
                adoptedRunMm = result.adoptedRunMm,
                flightTopRebar = result.flightTopRebar,
                landingRebar = result.landingRebar,
                landingSpanDirection = landingSpanDirection,
                codeAcceptanceComplete = acceptanceComplete,
                quantityReview = quantityReview,
                documentaryBasisLabel = ref,
                qualificationNotes = (if (stepCantilever) listOf(
                    "The anchorage into the wall or spine is the length the scheduled bar carries; lap splices, stock-length splices and the wall or spine itself are not quantified"
                ) else quantityReview.qualifications) +
                    result.codeNotes.filterNot { Regex("(?:ECP|ACI|SBC)[^;]*20(?:19|21|24|25)").containsMatchIn(it) } +
                    "Legacy edition-specific citations omitted, not verified against supplied reference" +
                    "Anchorage, laps and the wall or spine are not designed on this page" +
                    (if (manualMainDia != null && code != DesignCode.ECP) listOf("Entered bars were NOT applied: manual steel is implemented for ECP only, auto bars shown") else emptyList()) +
                    ("Waist thickness ${"%.0f".format(defaultThickness)} mm is a calculated design choice by the app, not a user input: " +
                        "smallest 10 mm multiple meeting the deemed-to-satisfy span/thickness table (${if (code == DesignCode.ECP) "ECP 203 Table 4-10, solid slab, " else "ACI 318 / SBC 304 Table 7.3.1.1, "}${if (stepCantilever) "cantilever" else "simply supported"}; slab analogy, preliminary), " +
                        "not below the lane minimum ${"%.0f".format(laneMinWaistMm)} mm, which is a practical assumption and not a code check") +
                    if (stepCantilever) listOf("Cantilever steps: the main steel is at the top face of each step, running across the stair width; the distribution bars run along the flight on top of it") else emptyList()
            ).let { built ->
                // The steel quantity is the bar schedule's total for this stair, not the net flight bars.
                // The page designs the support top steel (Eq 6-2 plus the top-mesh floor) and, for a
                // dog-leg with its landing inputs, the landing steel; the schedule bills both, so a
                // quantity that counted only the net flight segments was short of the drawing. A schedule
                // that is withheld returns no rows, and then the net figure above is what is left, which
                // is exactly what the withheld qualification says.
                val scheduledKg = runCatching {
                    BbsGenerator.generateStairBbs("ST1", built, stairWidthMm).sumOf { it.totalWeightKg }
                }.getOrNull()?.takeIf { it > 0.0 }
                if (scheduledKg != null) built.copy(steelWeight = scheduledKg) else built
            }
        } catch (e: Exception) {
            // ADR-010: لا تُرجع isSafe=true عند الفشل — loud failure, no silent safe
            StairResult(type = type, thickness = 150.0, reinforcement = ReinforcementBar(), distributionReinforcement = ReinforcementBar(), isSafe = false, concreteVolume = 0.0, steelWeight = 0.0, cost = 0.0, code = code, riser = riser, tread = tread, stairWidthMm = stairWidthMm, calculationFailed = true,
                suggestions = listOf("Calculation failed: ${e.message?.take(200) ?: "Unknown error"} / فشل الحساب"))
        }
    }

    internal fun parseBarSpec(spec: String, area: Double): ReinforcementBar {
        if (spec.isBlank()) {
            return ReinforcementBar(
                description = spec,
                placeable = false,
                placementProblem = "the engine returned an empty bar spec"
            )
        }
        if (spec.contains("None")) {
            return ReinforcementBar(
                description = spec,
                placeable = false,
                placementProblem = "the engine's bar spec says None: it has no bars for this row"
            )
        }
        // Engine specs come in two shapes:
        //  - retaining wall: "3Φ28"          (count first)
        //  - staircase:      "Ø16 @ 150 mm c/c"  (spacing first)
        // The old code treated every number pair as [dia, spacing], so "3Φ28" collapsed
        // to Φ6@50 for every code - the retaining wall showed identical bars for ECP/ACI/SBC.
        val counted = Regex("(\\d+)\\s*[\\u03A6\\u00D8]\\s*(\\d+)").find(spec)
        if (counted != null) {
            val numBars = counted.groupValues[1].toInt()
            val dia = counted.groupValues[2].toInt().coerceIn(6, 32)
            val derivedArea = numBars * PI * (dia / 2.0).pow(2)
            val areaFinal = if (area > 0.0) area else derivedArea
            return ReinforcementBar(
                numBars = numBars,
                diameter = dia,
                spacing = 1000.0 / numBars,
                description = spec,
                weightKg = (areaFinal / 1e6) * 7850.0
            )
        }
        val spaced = Regex("[\\u03A6\\u00D8]\\s*(\\d+)\\s*@\\s*(\\d+)").find(spec)
        if (spaced != null) {
            val dia = spaced.groupValues[1].toInt().coerceIn(6, 32)
            val spacing = spaced.groupValues[2].toDouble().coerceIn(50.0, 500.0)
            return ReinforcementBar(
                diameter = dia,
                spacing = spacing,
                description = spec,
                weightKg = (area / 1e6) * 7850.0
            )
        }
        val numbers = Regex("\\d+(\\.\\d+)?").findAll(spec).map { it.value.toDouble() }.toList()
        if (numbers.isEmpty()) {
            return ReinforcementBar(
                description = spec,
                placeable = false,
                placementProblem = "the engine's bar spec holds no size or spacing that can be read"
            )
        }
        val dia = numbers[0].toInt().coerceIn(6, 32)
        val spacing = if (numbers.size > 1) numbers[1].coerceIn(50.0, 500.0) else 150.0
        return ReinforcementBar(
            diameter = dia,
            spacing = spacing,
            description = spec,
            weightKg = (area / 1e6) * 7850.0
        )
    }

    /** [heightM] is the wall height in METRES (as entered on the screen); the result length/width/height are metres too. */
    fun designTank(type: TankType, capacity: Double, heightM: Double, fcu: Double, fy: Double, code: DesignCode = DesignCode.ECP): TankResult {
        InputGuard.positive("height", heightM)
        InputGuard.positive("capacity", capacity)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        val height = heightM * 1000.0 // mm for the base engine

        val domainCode = code
        val tankEngine = CalculationFactory.getTankDesign(domainCode)

        require(height > 300.0) { "Tank height must exceed the 300 mm freeboard assumed by this design." }
        val hM = height / 1000.0
        // Size the plan area for the requested capacity at the depth the design actually uses
        // (water depth = height - 300 mm freeboard). Sizing on the full height delivered less than requested.
        val waterDepthMm = com.civileg.app.domain.calculations.base.TankWaterDepth.forHeightMm(height)
        val planAreaM2 = capacity / (waterDepthMm / 1000.0)
        val isCircularType = type == TankType.CIRCULAR_GROUND || type == TankType.CIRCULAR_ELEVATED ||
            type == TankType.CIRCULAR_UNDERGROUND
        val sideM = if (isCircularType) sqrt(4.0 * planAreaM2 / PI) else sqrt(planAreaM2)
        val sideMm = sideM * 1000.0

        val baseType = when(type) {
            TankType.CIRCULAR_GROUND -> com.civileg.app.domain.calculations.base.TankType.CIRCULAR_GROUND
            TankType.CIRCULAR_ELEVATED -> com.civileg.app.domain.calculations.base.TankType.CIRCULAR_ELEVATED
            TankType.CIRCULAR_UNDERGROUND -> com.civileg.app.domain.calculations.base.TankType.CIRCULAR_UNDERGROUND
            TankType.RECTANGULAR_ELEVATED -> com.civileg.app.domain.calculations.base.TankType.RECTANGULAR_ELEVATED
            TankType.UNDERGROUND -> com.civileg.app.domain.calculations.base.TankType.RECTANGULAR_UNDERGROUND
            else -> com.civileg.app.domain.calculations.base.TankType.RECTANGULAR_GROUND
        }

        val res = tankEngine.calculateTank(sideMm, sideMm, height, waterDepthMm, fcu, fy, baseType)

        // A row the engine did not produce carries no bars and says so. The old fallbacks here (preferredDiameter, 200 mm)
        // invented a bar for an absent one, so a sheet could print a layout for a row the engine never designed.
        val wallPlaceable = res.wallReinforcement.barDiameter > 0.0 && res.wallReinforcement.spacing > 0.0
        val wallBar = ReinforcementBar(
            numBars = res.wallReinforcement.numberOfBars,
            diameter = res.wallReinforcement.barDiameter.toInt(),
            spacing = res.wallReinforcement.spacing,
            weightKg = res.steelWeight * 0.5,
            placeable = wallPlaceable,
            placementProblem = "the tank engine returned no wall bar to place"
        )

        val isCircularWall = type == TankType.CIRCULAR_GROUND || type == TankType.CIRCULAR_ELEVATED ||
            type == TankType.CIRCULAR_UNDERGROUND
        // ReinforcementResult.tiesDiameter/tiesSpacing carry the other wall direction (rectangular: horizontal; circular: vertical)
        val tiesPlaceable = res.wallReinforcement.tiesDiameter > 0.0 && res.wallReinforcement.tiesSpacing > 0.0
        val tiesBar = ReinforcementBar(
            diameter = res.wallReinforcement.tiesDiameter.toInt(),
            spacing = res.wallReinforcement.tiesSpacing,
            placeable = tiesPlaceable,
            placementProblem = "the tank engine returned no second-direction wall bar to place"
        )
        val basePlaceable = res.baseReinforcement.barDiameter > 0.0 && res.baseReinforcement.spacing > 0.0
        val baseBar = ReinforcementBar(
            numBars = res.baseReinforcement.numberOfBars,
            diameter = res.baseReinforcement.barDiameter.toInt(),
            spacing = res.baseReinforcement.spacing,
            weightKg = res.steelWeight * 0.5,
            placeable = basePlaceable,
            placementProblem = "the tank engine returned no base bar to place"
        )

        val checks = res.safetyChecks.map {
            DesignSafetyCheck(it.name, it.value, it.limit, it.unit, it.isSafe, notAssessed = it.notAssessed, reason = it.description, direction = it.direction)
        }

        val ref = codeNoteRef(code)
        // One number for the verdict card and title block: the highest demand/capacity among the steel and shear checks
        val tankUtilization = listOfNotNull(
            res.wallReinforcement.astRequired / res.wallReinforcement.astProvided.coerceAtLeast(1e-9),
            res.baseReinforcement.astRequired / res.baseReinforcement.astProvided.coerceAtLeast(1e-9),
            res.safetyChecks.firstOrNull { it.name == "Wall Shear Capacity" }?.let { it.value / it.limit.coerceAtLeast(1e-9) }
        ).maxOrNull() ?: 0.0
        // Steel demand above capacity (bar cap reached) is a real failure only inside the sourced scope; the screen shows red on the same
        // condition, so the saved verdict, PDF and drawing must say UNSAFE too.
        val steelShortfall = res.assessmentComplete && tankUtilization > 1.0 + 1e-9

        val steps = listOf(
            CalculationStep(
                stepNumber = 1, title = "Tank Geometry",
                // The symbol follows the number: the volume below is the volume of water, at the depth the engine was
                // handed, so the formula says hw and not the tank's full height. It used to read "V = L·W·H" and leave the
                // result line to correct it with "at water depth ...", which is the printed formula and the printed
                // number disagreeing in the one place a reader checks the arithmetic.
                formula = "V = L·W·hw (water depth)",
                formulaWithValues = "L = W = ${"%.2f".format(sideM)} m, hw = ${"%.2f".format(waterDepthMm / 1000.0)} m (tank height ${"%.2f".format(hM)} m)",
                // The unit is in the sentence ("m³" and the depth in "m"); the step's unit field stays empty the way the
                // five steps below it keep theirs, so the report's Result row cannot print it a second time ("... 3.20 m m³").
                result = "V = ${"%.2f".format(planAreaM2 * waterDepthMm / 1000.0)} m³ at water depth ${"%.2f".format(waterDepthMm / 1000.0)} m", unit = "",
                codeReference = ref
            ),
            CalculationStep(
                stepNumber = 2, title = "Water Pressure",
                formula = "p = γw·hw",
                // The depth is the one the engine was handed (TankWaterDepth.forHeightMm, which floors at 100 mm), not a
                // second derivation of height less the freeboard: at a tank height just over the 300 mm freeboard the two
                // differ, and the step printed arithmetic that did not produce the number beside it.
                formulaWithValues = "p = 9.81 × ${"%.2f".format(waterDepthMm / 1000.0)} = ${"%.1f".format(res.pressure)} kN/m²",
                result = "${"%.1f".format(res.pressure)} kN/m²", unit = "",
                codeReference = ref
            ),
            CalculationStep(
                stepNumber = 3, title = "Wall Thickness",
                // The formula string stays byte-identical: CalculationStepsCard uses it as the key for the Arabic line.
                formula = "t ≥ tmin (code crack/serviceability)",
                // The limit is printed from the field the engine recorded, not derived here. The rule behind it differs by
                // shape and code (H/10 with a 250 mm floor on the ECP rectangular wall, H/12 with 200 mm elsewhere), so a
                // page that recomputed it would be wrong on the other path, and one that named a single rule would be
                // wrong on three. A design saved before the field prints the thickness without a comparison it cannot make.
                formulaWithValues = if (res.minWallThicknessMm > 0.0)
                    "t = ${"%.0f".format(res.wallThickness)} mm vs tmin = ${"%.0f".format(res.minWallThicknessMm)} mm, base = ${"%.0f".format(res.baseThickness)} mm"
                else
                    "t = ${"%.0f".format(res.wallThickness)} mm, base = ${"%.0f".format(res.baseThickness)} mm (tmin not recorded for this design)",
                result = "${"%.0f".format(res.wallThickness)} mm", unit = "",
                codeReference = ref
            ),
            CalculationStep(
                stepNumber = 4, title = "Wall Reinforcement",
                formula = "As = M / (0.87fy·j·d)",
                formulaWithValues = "As,req = ${"%.0f".format(res.wallReinforcement.astRequired)} mm²/m; provided ${"%.0f".format(res.wallReinforcement.astProvided)} mm²/m at ${"%.0f".format(res.wallReinforcement.spacing)} mm spacing (${wallBar.barString})",
                result = wallBar.barString, unit = "",
                codeReference = ref, isPass = res.wallReinforcement.astProvided >= res.wallReinforcement.astRequired - 1e-6,
                status = if (res.wallReinforcement.astProvided >= res.wallReinforcement.astRequired - 1e-6) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            CalculationStep(
                stepNumber = 5, title = "Base Reinforcement",
                formula = "As = M / (0.87fy·j·d)",
                formulaWithValues = "As,req = ${"%.0f".format(res.baseReinforcement.astRequired)} mm²/m; provided ${"%.0f".format(res.baseReinforcement.astProvided)} mm²/m at ${"%.0f".format(res.baseReinforcement.spacing)} mm spacing (${baseBar.barString})",
                result = baseBar.barString, unit = "",
                codeReference = ref, isPass = res.baseReinforcement.astProvided >= res.baseReinforcement.astRequired - 1e-6,
                status = if (res.baseReinforcement.astProvided >= res.baseReinforcement.astRequired - 1e-6) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            CalculationStep(
                stepNumber = 6, title = "Safety Checks",
                formula = "Wall shear · steel ratio · uplift (as applicable)",
                formulaWithValues = "${res.safetyChecks.count { it.isSafe }}/${res.safetyChecks.size} checks passed" + (res.safetyChecks.count { it.notAssessed }.let { n -> if (n > 0) ", $n did not run" else "" }),
                result = if (!res.isSafe || res.hasFailedCheck || (res.assessmentComplete && tankUtilization > 1.0 + 1e-9)) TankVerdict.UNSAFE else if (!res.assessmentComplete) TankVerdict.INCOMPLETE else TankVerdict.SAFE, unit = "",
                codeReference = ref, isPass = res.isSafe && res.assessmentComplete,
                status = if (!res.isSafe || res.hasFailedCheck) StepStatus.CHECK_FAIL else if (!res.assessmentComplete) StepStatus.WARNING else StepStatus.CHECK_PASS
            )
            // Base punching shear has no verified clause: row removed, the engine's codeNotes carry the "not computed" line.
        )

        return TankResult(
            type = type, length = sideM, width = sideM, height = heightM,
            wallThickness = res.wallThickness, baseThickness = res.baseThickness,
            wallReinforcement = wallBar, baseReinforcement = baseBar,
            isSafe = res.isSafe && !res.hasFailedCheck && !steelShortfall, concreteVolume = res.concreteVolume, steelWeight = res.steelWeight,
            cost = res.cost, code = code, waterPressure = res.pressure,
            codeAcceptanceComplete = res.assessmentComplete,
            capacity = planAreaM2 * waterDepthMm / 1000.0, safetyChecks = checks, fcu = fcu, fy = fy,
            // Factored wall design moment for the PDF "Design Moment" row. ECP engines store the
            // working moment (gamma_w*h^3/6, the tank design notes), so the 1.4 fluid factor (ECP 203-2025
            // Eq 3-3, printed) is applied here; SBC/ACI engines already store it factored
            // (SBC 304-CR-18 5.3.7(a), printed). No soil model exists on this page, so
            // soilPressure stays unset and the PDF does not print a Soil Pressure row.
            mu = if (tankEngine is com.civileg.app.domain.calculations.ecp.ECPTank) res.maxMomentWall * 1.4 else res.maxMomentWall,
            calculationSteps = steps,
            utilizationRatio = tankUtilization,
            // No cover substitution here: a tank engine that records no cover leaves 0 and the consumers refuse it - the
            // sheet (TankViewModel.buildDxfDrawing) and the bar schedule (TankBarSchedule) - rather than printing a cover
            // no clause and no computation produced. ECP records max(Table 4-13, Table 2-21 water contact); ACI and SBC
            // record the 50 mm app constant that their own sheet lines already declare as an app constant.
            coverMm = res.coverMm,
            waterDepthMm = res.waterDepthMm,
            wallVerticalBar = if (isCircularWall) tiesBar else wallBar,
            wallHorizontalBar = if (isCircularWall) wallBar else tiesBar,
            warnings = res.warnings,
            warningsEn = res.warningsEn,
            codeRefs = res.codeRefs,
            bondLengths = res.bondLengths
        )
    }

    fun designRetainingWall(height: Double, soilDensity: Double, frictionAngle: Double, surcharge: Double, fcu: Double, fy: Double, preferredDiameter: Int = 16, code: DesignCode = DesignCode.ECP, waterTableDepth: Double? = null): RetainingWallResult {
        InputGuard.positive("height", height)
        InputGuard.positive("soilDensity", soilDensity)
        InputGuard.positive("frictionAngle", frictionAngle)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        val domainCode = code
        val wallEngine = CalculationFactory.getRetainingWallDesign(domainCode)

        // The engines take every linear dimension in METRES (their stem depth is
        // `stemBaseThickness * 1000 - cover` and the self-weight terms are
        // 25 kN/m³ × metre-volumes). The old code passed the thicknesses in millimetres,
        // which inflated the weights/moments/required steel and produced nonsense
        // stability factors - and, because the mistake was identical for all codes, it also
        // hid the code differences.
        // The seven dimensions the design runs on are the app's, not the engineer's: the page asks for a height and six
        // soil and material values, and every dimension below is derived from the height. They come from
        // RetainingWallDerivedGeometry, which holds each number together with the sentence that says the app derived it,
        // so a value cannot reach this result without the words that disclose it.
        // The depth the page entered, when it entered one. Null keeps the derived value for the callers that never had a
        // way to say - the page always passes it, and refuses to design until it has been told.
        val geometry = RetainingWallDerivedGeometry.forHeight(height, waterTableDepth)
        val baseWidth = geometry.baseWidthM          // m
        val stemBaseThick = geometry.stemBaseThicknessM     // m
        val stemTopThick = geometry.stemTopThicknessM                          // m
        val baseThick = geometry.baseThicknessM          // m
        // Geometry must sum to B: toe + stem base thickness + heel = baseWidth. The old
        // 0.3B + 0.6B + t overran the base (2.2 m on a 2.0 m base at H=4) and credited
        // the wall with heel soil it does not have. toe = 0.3B is the usual textbook
        // first proportion; the heel takes what is left behind the stem.
        val toeLength = geometry.toeLengthM
        val heelLength = geometry.heelLengthM

        val input = RetainingWallInput(
            wallHeight = height,
            stemBaseThickness = stemBaseThick,
            stemTopThickness = stemTopThick,
            baseWidth = baseWidth,
            baseThickness = baseThick,
            toeLength = toeLength,
            heelLength = heelLength,
            soilDensity = soilDensity,
            frictionAngle = frictionAngle,
            surchargeLoad = surcharge,
            waterTableDepth = geometry.waterTableDepthM,
            fcu = fcu,
            fy = fy
        )

        val res = wallEngine.designRetainingWall(input)

        // Honor the user's preferred bar diameter (the screen's bar selector) by re-selecting
        // the bar count at that diameter against the engine's code-required area; fall back to
        // the engine's own selection when the preferred bars cannot cover the requirement
        // (selectBars allows at most 12 bars).
        val requiredStem = res.safetyChecks.firstOrNull { it.name == "Stem Flexure" }?.limit
            ?: res.stemMainRebarArea
        val preferredArea = PI / 4.0 * preferredDiameter * preferredDiameter
        val preferredCount = ceil(requiredStem / preferredArea).toInt()
        val stemBar = if (preferredCount in 1..12 && preferredCount * preferredArea >= requiredStem) {
            ReinforcementBar(
                numBars = preferredCount,
                diameter = preferredDiameter,
                spacing = 1000.0 / preferredCount,
                // The object is the arrangement that is drawn and printed, so its description names that arrangement.
                // It used to carry the engine's own string (2 phi 28) inside an object holding 6 phi 16: nothing prints
                // the description on this path today, and a future reader must not be able to.
                description = "${preferredCount}\u00D8$preferredDiameter",
                weightKg = (preferredCount * preferredArea / 1e6) * 7850.0
            )
        } else {
            parseBarSpec(res.stemMainRebar, res.stemMainRebarArea)
        }
        val baseBar = parseBarSpec(res.toeRebar, 0.0)
        val heelBar = parseBarSpec(res.heelRebar, 0.0)

        // The steel that is DRAWN and printed is stemBar. The engine's own selection (selectBars: fewest bars, first diameter in its list) can be a
        // different arrangement (2 phi 28 = 1231.5 mm2) from the preferred-diameter one the sheet shows (6 phi 16 = 1206.4 mm2), and the safety row,
        // the steel weight and the step line must all describe the steel on the sheet.
        val stemProvided = stemBar.area.takeIf { it > 0.0 } ?: res.stemMainRebarArea

        val concreteVolume = baseWidth * baseThick + (stemBaseThick + stemTopThick) / 2.0 * height
        val steelWeight = (stemProvided / 1e6) * height * 7850.0 * 2.0
        val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

        // Units were dropped ("") for every row, so the report printed "0.24 vs 0.98" with nothing to say what it was.
        fun checkUnit(name: String) = when (name) {
            "Bearing" -> "kPa"
            "Stem Flexure" -> "mm\u00B2/m"
            "Heel Flexure" -> "mm\u00B2/m"
            "Toe Flexure" -> "mm\u00B2/m"
            "Shear" -> "MPa"
            else -> ""   // OT FS and Sliding FS are dimensionless factors of safety
        }
        val checks = res.safetyChecks.map {
            if (it.name == "Stem Flexure")
                // value = steel provided (the bars on the sheet), limit = steel required; PASS when provided >= required.
                DesignSafetyCheck(it.name, stemProvided, it.limit, checkUnit(it.name), stemProvided + 1e-6 >= it.limit, direction = CheckDirection.MINIMUM)
            else DesignSafetyCheck(it.name, it.value, it.limit, checkUnit(it.name), it.isSafe, direction = it.direction)
        }.toMutableList()
        // A failing row carries its own sentence in the report's Reason column: what was compared against what, by how
        // much it missed, and what moves it. A row that passes carries none - the column exists for the reader who is
        // told something is wrong and would otherwise be left to work out what, and a pass restated there is noise.
        // Attached after the list is complete and read from the row's own fields, so a row's direction is written once,
        // where it already was, and the sentence reads it rather than repeating it.
        fun fmt2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
        fun remedyFor(name: String): String = when (name) {
            "OT FS" -> "a wider base or a longer heel raises the resisting moment"
            "Sliding FS" -> "a wider base or a base key raises the resistance to sliding"
            "Stem Flexure" -> "a larger stem bar or a closer spacing provides the area"
            "Stem Anchorage" -> "a smaller stem bar or a deeper base shortens the anchorage required"
            "Heel Flexure" -> "a larger heel bar or a closer spacing provides the area"
            "Toe Flexure" -> "a larger toe bar or a closer spacing provides the area"
            "Bearing" -> "a wider base spreads the bearing pressure"
            "Shear" -> "a thicker stem raises the shear capacity"
            else -> "the section has to be enlarged and the check re-run"
        }
        fun failReason(c: DesignSafetyCheck): String? {
            if (c.isSafe || !c.reason.isNullOrBlank()) return null
            val u = if (c.unit.isBlank()) "" else " ${c.unit}"
            // A floor row is the one whose limit cell prints a direction symbol (">="); a capacity row prints none.
            val minimum = c.direction.symbol.isNotEmpty()
            val margin = if (minimum) c.limit - c.value else c.value - c.limit
            val word = if (minimum) "short of the ${fmt2(c.limit)} minimum by" else "over the ${fmt2(c.limit)} allowable by"
            return "${c.name} ${fmt2(c.value)}$u is $word ${fmt2(margin)}$u: ${remedyFor(c.name)}."
        }
        // The row's own comparison, not a lookup that can miss: requiredStem above is the requirement the row carries
        // (the engine's Stem Flexure limit, or the engine's own area when that row is absent), so the verdict cannot
        // default to a pass on a row that was never built.
        val stemBarsOk = stemProvided + 1e-6 >= requiredStem

        // ECP 203-2025 4-2-5-1: development length of the stem tension bars into the base, Eq 4-66 with
        // alpha = 0.75 (90-degree hook, Table 4-7), beta = 0.75 (ribbed bars in tension, Table 4-8), eta = 1.0
        // (vertical bar; the 1.3 case is a top horizontal tension bar with more than 300 mm of concrete below),
        // fbu = 0.30*sqrt(fcu/1.5) (Eq 4-67). The computed length is reduced by As-required/As-provided per
        // 4-2-5-1(z) but never below the 4-2-5-1(j) floor max(40 phi, 300 mm). Available = the straight
        // embedment the schedule draws (base thickness minus the 50 mm bottom cover) plus the 12 phi hook leg
        // of Table 4-7; the bend arc is not counted, matching the sheet bar-length rule. ACI/SBC keep step 7
        // NOT ASSESSED (those clauses are not computed on this page).
        val anchorComputed: Double
        val anchorFloor: Double
        val anchorRequired: Double
        val anchorAvailable: Double
        if (code == DesignCode.ECP) {
            val fbu = 0.30 * sqrt(fcu / 1.5)
            val flexureReduction = minOf(1.0, requiredStem / stemProvided)
            anchorComputed = 0.75 * 0.75 * (fy / 1.15) / (4.0 * fbu) * preferredDiameter * flexureReduction
            anchorFloor = maxOf(40.0 * preferredDiameter, 300.0)
            anchorRequired = maxOf(anchorFloor, anchorComputed)
            anchorAvailable = (baseThick * 1000.0 - 50.0) + 12.0 * preferredDiameter
            checks += DesignSafetyCheck("Stem Anchorage", anchorAvailable, anchorRequired, "mm", anchorAvailable + 1e-6 >= anchorRequired, direction = CheckDirection.MINIMUM)
        } else {
            anchorComputed = 0.0
            anchorFloor = 0.0
            anchorRequired = 0.0
            anchorAvailable = 0.0
        }
        // ECP only, as the row above: for ACI/SBC this page does not compute step 7, so the verdict neither carries a
        // row that was never built nor turns its absence into a failure.
        val stemAnchorOk = if (code == DesignCode.ECP) anchorAvailable + 1e-6 >= anchorRequired else true

        // Heel top steel: the engine designs it (cantilever under the soil over the heel) and the schedule
        // (BBS row 05) and the DXF sheet draw the same bars, so the row values the scheduled bars against the
        // engine's required area, exactly like the Stem Flexure row.
        val heelProvided = heelBar.area.takeIf { it > 0.0 } ?: 0.0
        checks += DesignSafetyCheck("Heel Flexure", heelProvided, res.heelAs, checkUnit("Heel Flexure"), heelProvided + 1e-6 >= res.heelAs, direction = CheckDirection.MINIMUM)
        val heelBarsOk = heelProvided + 1e-6 >= res.heelAs

        // Toe bottom steel: the engine designs it from the bearing pressure under the toe and the schedule
        // (BBS row 03) and the DXF sheet draw the same bars, so the row values the scheduled bars against the
        // engine's required area, exactly like the Stem and Heel Flexure rows.
        val toeProvided = baseBar.area
        checks += DesignSafetyCheck("Toe Flexure", toeProvided, res.toeAs, checkUnit("Toe Flexure"), toeProvided + 1e-6 >= res.toeAs, direction = CheckDirection.MINIMUM)
        val toeBarsOk = toeProvided + 1e-6 >= res.toeAs

        // Utilisation = demand / capacity of the governing check, from the rows above (nothing new is assumed):
        // FS rows: target / FS; bearing and shear: value / limit; flexure: required / provided. Above 1.0 means a check fails.
        val utilisation = checks.maxOfOrNull {
            when (it.name) {
                "OT FS", "Sliding FS", "Stem Flexure", "Stem Anchorage", "Heel Flexure", "Toe Flexure" -> if (it.value > 0.0) it.limit / it.value else Double.POSITIVE_INFINITY
                else -> if (it.limit > 0.0) it.value / it.limit else Double.POSITIVE_INFINITY
            }
        } ?: 0.0

        // One number, one verdict. The steps below judge against the limit the check row carries instead of a constant
        // of the card's own, so the card and the table cannot print OK and FAIL for the same factor. A row that is
        // absent leaves its limit unstated rather than falling back to a number nobody chose.
        // The basis says which kind of number the limit is: ECP 202 Part 7 states both factors, so that card names the
        // clause; the other two codes state none, and there the limit stays an app value and says so.
        val otRow = checks.firstOrNull { it.name == "OT FS" }
        val slideRow = checks.firstOrNull { it.name == "Sliding FS" }
        val bearingRow = checks.firstOrNull { it.name == "Bearing" }
        fun limitText(limit: Double) = if (limit.isNaN()) "a limit the engine did not record" else "%.2f".format(limit)
        val fsBasis = if (code == DesignCode.ECP) "ECP 202 7/2/4" else "app limit, not a code value"
        val otLimit = otRow?.limit ?: Double.NaN
        val slideLimit = slideRow?.limit ?: Double.NaN
        val bearingLimit = bearingRow?.limit ?: Double.NaN
        val otPass = otRow?.isSafe ?: false
        val slidePass = slideRow?.isSafe ?: false
        val bearingPass = bearingRow?.isSafe ?: false

        val ref = codeNoteRef(code)
        val ka = tan(Math.toRadians(45.0 - frictionAngle / 2.0)).pow(2)
        val steps = listOf(
            CalculationStep(
                stepNumber = 1, title = "Active Earth Pressure",
                formula = "ka = tan²(45° − φ/2)",
                formulaWithValues = "ka = tan²(45° - ${"%.0f".format(frictionAngle)}°/2) = ${"%.3f".format(ka)}",
                result = "ka = ${"%.3f".format(ka)}", unit = "",
                codeReference = ref
            ),
            CalculationStep(
                stepNumber = 2, title = "Stem Moment",
                formula = "Mu = ka·γs·H³/6 + ks·q·H²/2",
                formulaWithValues = "Mu = ${"%.1f".format(res.stemMoment)} kN·m/m",
                result = "${"%.1f".format(res.stemMoment)} kN·m/m", unit = "",
                codeReference = ref
            ),
            CalculationStep(
                stepNumber = 3, title = "Stem Steel",
                formula = if(code == DesignCode.ECP) "K = Mu/(fcu*b*d^2); As,req = Mu/((fy/1.15)*z), with minimum" else "Rn = Mu/(0.9*b*d^2); As,req = rho*b*d, with minimum",
                // The stem cage is two faces (Ahmed's ruling, 23 Dec): the required area is per face, and the layer the
                // engine selects is provided on both, so the printed area must say which it is and give the two-face total.
                // No area changes here: the same per-face layer, said in full.
                formulaWithValues = "As,req = ${"%.0f".format(requiredStem)} mm²/m per face; provided ${stemBar.barString} per m per face = ${"%.0f".format(stemProvided)} mm²/m per face, both faces ${"%.0f".format(2.0 * stemProvided)} mm²/m",
                result = "${stemBar.barString} per m per face (two faces: ${"%.0f".format(2.0 * stemProvided)} mm²/m)", unit = "",
                codeReference = ref
            ),
            CalculationStep(
                stepNumber = 4, title = "Overturning Stability",
                formula = "FS,ot = Mresisting / M overturning ≥ " + limitText(otLimit) + " (" + fsBasis + ")",
                formulaWithValues = "FS = ${"%.2f".format(res.overturningFS)} vs " + limitText(otLimit),
                result = if (otPass) "OK" else "Increase base", unit = "",
                codeReference = ref, isPass = otPass,
                status = if (otPass) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            CalculationStep(
                stepNumber = 5, title = "Sliding Stability",
                formula = "FS,sl = μ·ΣV / ΣH ≥ " + limitText(slideLimit) + " (" + fsBasis + ")",
                formulaWithValues = "FS = ${"%.2f".format(res.slidingFS)} vs " + limitText(slideLimit),
                result = if (slidePass) "OK" else "Add shear key", unit = "",
                codeReference = ref, isPass = slidePass,
                status = if (slidePass) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            CalculationStep(
                stepNumber = 6, title = "Bearing Pressure",
                formula = "qmax/min = ΣV/A ± ΣM·c/I",
                formulaWithValues = "qmax = ${"%.1f".format(res.maxBearingPressure)} kPa, qmin = ${"%.1f".format(res.minBearingPressure)} kPa; allowable " + limitText(bearingLimit) + " kPa",
                result = if (bearingPass) "OK" else "Exceeds " + limitText(bearingLimit) + " kPa", unit = "",
                codeReference = ref, isPass = bearingPass,
                status = if (bearingPass) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            // The schedule draws each stem bar straight to the base bottom plus one 12 phi hook leg (ECP Table 4-7).
            // ECP: step 7 is the computed development-length check of 4-2-5-1 against that drawn embedment.
            // ACI/SBC: those anchorage clauses are not computed on this page, so it stays a not-assessed warning
            // instead of being implied by the schedule.
            if (code == DesignCode.ECP) CalculationStep(
                stepNumber = 7, title = "Stem Bar Anchorage Into Base",
                formula = "Ld = alpha x beta x eta x (fy / gamma_s) / (4 x fbu) x phi, fbu = 0.30 x sqrt(fcu / gamma_c)",
                formulaWithValues = "Ld = ${"%.0f".format(anchorComputed)} mm after flexure reduction (floor ${"%.0f".format(anchorFloor)} mm); required ${"%.0f".format(anchorRequired)} mm; available ${"%.0f".format(anchorAvailable)} mm = base ${"%.0f".format(baseThick * 1000.0 - 50.0)} mm vertical + 12 phi hook leg",
                result = if (stemAnchorOk) "OK" else "Anchorage insufficient", unit = "mm",
                codeReference = "4-2-5-1, Eq 4-66/4-67, Table 4-7, Table 4-9",
                isPass = stemAnchorOk,
                status = if (stemAnchorOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ) else CalculationStep(
                stepNumber = 7, title = "Stem Bar Anchorage Into Base",
                formula = "Ld = alpha x beta x eta x (fy / gamma_s) / (4 x fbu) x phi, fbu = 0.30 x sqrt(fcu / gamma_c)",
                formulaWithValues = "Embedment available: base ${"%.0f".format(baseThick * 1000.0 - (if (code == DesignCode.ECP) 50.0 else 75.0))} mm vertical + 12 phi hook leg. Development length not checked here",
                result = "NOT ASSESSED", unit = "",
                codeReference = ref,
                status = StepStatus.WARNING
            ),
            CalculationStep(
                stepNumber = 8, title = "Heel Top Steel",
                formula = "Mu = wu x heel^2 / 2 (cantilever under the soil over the heel); As = Mu x 1e6 / (fyd x z)",
                formulaWithValues = "Mu = ${"%.1f".format(res.heelMoment)} kNm/m; As,req = ${"%.0f".format(res.heelAs)} mm\u00B2/m (${if (res.heelAs > res.heelAsFlexure + 1e-6) "minimum steel governs; flexure needs ${"%.0f".format(res.heelAsFlexure)} mm\u00B2/m" else "flexure governs"}); provided ${heelBar.barString} per m = ${"%.0f".format(heelProvided)} mm\u00B2/m",
                result = if (heelBarsOk) "OK" else "Increase heel steel", unit = "mm\u00B2/m",
                codeReference = ref, isPass = heelBarsOk,
                status = if (heelBarsOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            CalculationStep(
                stepNumber = 9, title = "Toe Bottom Steel",
                // The card prints the engine's moment, not one of its own; the formula line named the third-point
                // trapezoid, which is the expression the engines no longer use.
                formula = "Mu from the bearing pressure under the toe (trapezoid about the stem face, peak at the end the resultant is nearer); As = Mu x 1e6 / (fyd x z)",
                formulaWithValues = "Mu = ${"%.1f".format(res.toeMoment)} kNm/m; As,req = ${"%.0f".format(res.toeAs)} mm\u00B2/m (${if (res.toeAs > res.toeAsFlexure + 1e-6) "minimum steel governs; flexure needs ${"%.0f".format(res.toeAsFlexure)} mm\u00B2/m" else "flexure governs"}); provided ${baseBar.barString} per m = ${"%.0f".format(toeProvided)} mm\u00B2/m",
                result = if (toeBarsOk) "OK" else "Increase toe steel", unit = "mm\u00B2/m",
                codeReference = ref, isPass = toeBarsOk,
                status = if (toeBarsOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ),
            run {
                val shearRow = checks.first { it.name == "Shear" }
                CalculationStep(
                    stepNumber = 10, title = "Stem Shear",
                    formula = if (code == DesignCode.ECP) "qu = Vu/(b d) vs qcu = 0.16 x sqrt(fcu / gamma_c) (Eq 4-29)" else "Vu/(b d) vs phi Vc/(b d)",
                    formulaWithValues = "qu = ${"%.3f".format(shearRow.value)} MPa vs qcu = ${"%.3f".format(shearRow.limit)} MPa",
                    result = if (shearRow.isSafe) "OK" else "Shear capacity exceeded", unit = "MPa",
                    codeReference = if (code == DesignCode.ECP) "Eq 4-29" else ref, isPass = shearRow.isSafe,
                    status = if (shearRow.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
                )
            }
        )

        return RetainingWallResult(
            height = height, stemThickness = stemBaseThick * 1000.0, baseWidth = baseWidth * 1000.0,
            stemTopThicknessMm = stemTopThick * 1000.0, baseThicknessMm = baseThick * 1000.0,
            toeLengthMm = toeLength * 1000.0, heelLengthMm = heelLength * 1000.0,
            stemReinforcement = stemBar, baseReinforcement = baseBar, stemPreferredDiameterMm = preferredDiameter,
            safetyChecks = checks.map { c -> failReason(c)?.let { c.copy(reason = it) } ?: c },
            isSafe = res.isSafe && stemBarsOk && stemAnchorOk && heelBarsOk && toeBarsOk,
            concreteVolume = concreteVolume, steelWeight = steelWeight, cost = cost, code = code,
            factorOfSafetyOverturning = res.overturningFS, factorOfSafetySliding = res.slidingFS,
            // The engine's own total, not a dry formula of the page's: the dry expression printed 61.33 on a wall
            // whose total is 74.41 once water is in it, beside factors computed on the larger number.
            pa = res.paTotal,
            paSoilKnPerM = res.paSoil,
            paSurchargeKnPerM = res.paSurcharge,
            paWaterKnPerM = res.paWater,
            surchargeKpa = res.surchargeKpa,
            waterTableDepthM = res.waterTableDepthM,
            utilizationRatio = utilisation, ka = ka, frictionAngleDeg = frictionAngle, soilDensity = soilDensity,
            baseFrictionCoeff = input.baseFrictionCoeff, soilBearingCapacityKpa = input.soilBearingCapacity,
            maxBearingPressure = res.maxBearingPressure, minBearingPressure = res.minBearingPressure,
            bearingFS = res.bearingFS, muStem = res.stemMoment, fcu = fcu, fy = fy,
            calculationSteps = steps,
            // Earth-contact cover of each engine (ECPRetainingWall 50 mm; ACI and SBC 75 mm).
            // One source for the cover: the drawing reads this value, so the two cannot disagree (see RetainingWallCover).
            coverMm = com.civileg.app.domain.calculations.base.RetainingWallCover.mmFor(code),
            heelReinforcement = heelBar,
            stemDistribution = parseBarSpec(res.stemDistributionRebar, 0.0),
            stemInnerMesh = res.stemInnerMeshRebar.takeIf { it.isNotBlank() }?.let { parseBarSpec(it, 0.0) },
            steelIsDesigned = true,
            // The same object the numbers above came from: the page cannot print a dimension without its sentence.
            derivedGeometry = geometry
        )
    }

    /**
     * Calculate seismic loads using the code-specific seismic engine via CalculationFactory.
     * Previously used an inline simplified formula — now delegates to the proper
     * ECP 201 / ASCE 7 / SBC 301 seismic design implementations.
     */
    fun calculateSeismicLoads(input: SeismicInput, code: DesignCode = DesignCode.ECP): SeismicResult {
        // Only the ECP 201 path is sourced (ECP 201-2012). ACI/ASCE zone->SDS values were invented and
        // the legacy SBC engine is marked unverified: neither may produce a number here.
        if (code != DesignCode.ECP) {
            throw UnsupportedOperationException("Seismic loads for $code are withheld: no sourced inputs (ECP 201 only here)")
        }
        InputGuard.positive("height", input.height)
        InputGuard.positive("totalWeight", input.totalWeight)
        // Zone feeds the bucket mapping below; NaN or a negative factor previously fell through
        // to ZONE_5 silently instead of failing.
        InputGuard.inRange("zone", input.zone, 0.0, 0.40)
        InputGuard.notBlank("soilType", input.soilType)
        InputGuard.positive("importance", input.importance)
        InputGuard.positive("reductionFactor", input.reductionFactor)

        val domainCode = code
        val seismicEngine = CalculationFactory.getSeismicDesign(domainCode)

        // Snap the zone factor to the nearest ECP 201 zone (Table 8-2(أ): 0.10/0.125/0.15/0.20/0.25/0.30)
        val seismicZone = when {
            input.zone <= 0.1125 -> SeismicZone.ZONE_1
            input.zone <= 0.1375 -> SeismicZone.ZONE_2
            input.zone <= 0.175 -> SeismicZone.ZONE_3
            input.zone <= 0.225 -> SeismicZone.ZONE_4
            input.zone <= 0.275 -> SeismicZone.ZONE_5
            else -> SeismicZone.ZONE_5B
        }

        // Map soil type string to SoilType enum
        val soilType = when (input.soilType.uppercase()) {
            "A" -> SoilType.A
            "B" -> SoilType.B
            "D" -> SoilType.D
            "E" -> SoilType.E
            else -> SoilType.C
        }

        val baseShearResult = seismicEngine.calculateBaseShear(
            totalWeight = input.totalWeight,
            seismicZone = seismicZone,
            soilType = soilType,
            importanceFactor = input.importance.coerceAtLeast(1.0),
            responseModificationFactor = input.reductionFactor.coerceAtLeast(1.0),
            buildingHeight = input.height
        )

        val spectrum = seismicEngine.getResponseSpectrum(
            period = 0.075 * input.height.pow(0.75),
            dampingRatio = 0.05,
            soilType = soilType,
            importanceFactor = input.importance.coerceAtLeast(1.0)
        )

        val timePeriod = 0.075 * input.height.pow(0.75)
        val drift = (0.01 * input.height) / input.reductionFactor.coerceAtLeast(1.0)

        return SeismicResult(
            baseShear = baseShearResult.baseShear,
            storyDrift = drift,
            timePeriod = timePeriod,
            spectralAcceleration = spectrum.spectralAcceleration,
            isSafe = false, // drift here is a placeholder (0.01H/R), not a code check: never a PASS
            code = code,
            zone = input.zone,
            importance = input.importance.coerceAtLeast(1.0),
            reductionFactor = input.reductionFactor.coerceAtLeast(1.0),
            totalWeight = input.totalWeight,
            height = input.height
        )
    }

    /**
     * Fillet weld capacity in kN for the selected code.
     *
     * ACI and SBC use the AISC 360 J2 form. ECP uses ECP 205 LRFD Eq 9.7, which is read on the base metal Fu, so
     * [baseMetalFuMpa] is required for ECP and the joint type decides whether Eq 9.6 applies (9.6.3 f, g).
     */
    fun calculateWeldCapacity(
        size: Double,
        length: Double,
        electrode: ElectrodeType,
        code: DesignCode,
        baseMetalFuMpa: Double? = null,
        joint: EcpWeldJoint = EcpWeldJoint.LAP
    ): Double {
        InputGuard.positive("size", size)
        InputGuard.positive("length", length)
        InputGuard.notNull("electrode", electrode)
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ACI -> AISCSteelDesignEngine().calculateFilletWeldCapacity(size, length, electrode)
            DesignCode.SBC -> SBCSteelDesignEngine().calculateFilletWeldCapacity(size, length, electrode)
            DesignCode.ECP -> {
                val fu = requireNotNull(baseMetalFuMpa) { "ECP weld capacity needs the base metal Fu of Eq 9.7" }
                InputGuard.positive("baseMetalFuMpa", fu)
                SteelConnectionDesign().designEcpWeldedConnection(
                    weldType = WeldType.FILLET,
                    weldSize = size,
                    weldLength = length,
                    electrodeType = electrode,
                    baseMetalFuMpa = fu,
                    joint = joint
                ).capacity
            }
        }
    }

    fun calculateBoltCapacity(diameter: Double, grade: BoltGrade, count: Int, code: DesignCode): Double {
        InputGuard.positive("diameter", diameter)
        InputGuard.positive("count", count)
        InputGuard.notNull("grade", grade)
        InputGuard.notNull("code", code)
        return when (code) {
            DesignCode.ACI -> AISCSteelDesignEngine().calculateBoltShearCapacity(diameter, grade, count)
            DesignCode.SBC -> SBCSteelDesignEngine().calculateBoltShearCapacity(diameter, grade, count)
            DesignCode.ECP ->
                SteelConnectionDesign().calculateBoltShearCapacity(grade, diameter, isDoubleShear = false, includeThreadedArea = true) * count
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  Missing Bridge Functions — Phase 1 Fix
    //  These functions connect the UI layer to the CalculationFactory
    //  routing that was already in place but never bridged.
    // ══════════════════════════════════════════════════════════════

    /**
     * Pile Foundation Design — delegates to code-specific engine via CalculationFactory.
     * Covers: single pile capacity, pile cap, settlement, group efficiency, lateral load.
     */
    fun designPileFoundation(input: PileInput, code: DesignCode = DesignCode.ECP): PileDesignResult {
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)

        val domainCode = code
        val engine = CalculationFactory.getPileFoundationDesign(domainCode)
        val res = engine.designPile(input)
        return res.copy(calculationSteps = pileSteps(input, res, code))
    }

    private fun pileSteps(
        input: PileInput,
        res: PileDesignResult,
        code: DesignCode
    ): List<CalculationStep> {
        val ref = codeNoteRef(code)
        // PILE-STEP-OMIT-1: a check the engine did not make is not printed on this sheet at all - no
        // NOT ASSESSED row and no INFO row; the page warning already says why. The step numbers are taken
        // from the list order at the end, so an omitted step leaves no gap and no renumbering by hand.
        val steps = buildList {
            add(CalculationStep(
                stepNumber = 0, title = "Single Pile Capacity",
                formula = "Qu = Qs + Qb; Qall = Qu / FS",
                formulaWithValues = "Qu = ${"%.1f".format(res.capacityResult.ultimateCapacity)} kN, Qall = ${"%.1f".format(res.capacityResult.allowableCapacity)} kN",
                result = "${"%.1f".format(res.capacityResult.allowableCapacity)} kN", unit = "",
                codeReference = ref
            ))
            add(CalculationStep(
                stepNumber = 0, title = "Group Efficiency",
                formula = "η = Qgroup / (n·Qsingle)",
                formulaWithValues = "η = ${"%.2f".format(res.groupResult.efficiencyFactor)}, n = ${res.groupResult.numberOfPiles} (${res.groupResult.pattern})",
                result = "Qgroup = ${"%.1f".format(res.groupResult.groupCapacity)} kN", unit = "",
                codeReference = ref
            ))
            // PILE-STEP-OMIT-1: no settlement row when the engine computed none - Es or the allowable
            // settlement missing (the default page), or a rock socket. The computed row keeps its verdict.
            if (res.settlementResult.computed) {
                add(CalculationStep(
                    stepNumber = 0, title = "Settlement",
                    formula = "δtotal ≤ δallow",
                    formulaWithValues = "δ = ${"%.1f".format(res.settlementResult.totalSettlement)} mm vs ${"%.1f".format(res.settlementResult.allowableSettlement)} mm",
                    result = if (res.settlementResult.isOk) "OK" else "Exceeds allowable",
                    unit = "mm",
                    codeReference = ref,
                    isPass = res.settlementResult.isOk,
                    status = if (res.settlementResult.isOk) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
                ))
            }
            add(CalculationStep(
                stepNumber = 0, title = "Pile Reinforcement",
                formula = "As = ρ·Ac",
                formulaWithValues = "As,req = ${"%.0f".format(res.pileReinforcement.requiredLongitudinalArea)} mm² → ${res.pileReinforcement.barString}",
                // The bar string is the arrangement and its ties, not an area: the row read "8Ø16 ties Ø10 @200 mm²".
                // The required area is in the substitution line above, with its number.
                result = res.pileReinforcement.barString, unit = "",
                codeReference = ref, isPass = res.pileReinforcement.isSafe,
                status = if (res.pileReinforcement.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ))
            // PILE-STEP-OMIT-1: no lateral row when the engine has no lateral capacity - a rock socket, or
            // a head moment that alone needs more than the pile length. A zero allowable is never printed.
            if (res.lateralCapacity > 0.0) {
                add(CalculationStep(
                    stepNumber = 0, title = "Lateral Capacity (per pile)",
                    // PILE-STEP-LAT-2: the applied demand is H, not Hu. Hu is the ultimate lateral capacity
                    // everywhere else on this page, so calling the demand Hu made the row read as if the
                    // applied load were a capacity.
                    formula = "H ≤ Hallowable (FHWA GEC-9 6.5, free head)",
                    formulaWithValues = "H = ${"%.1f".format(input.lateralLoad / maxOf(res.numberOfPiles, 1))} kN per pile applied vs Hallow = ${"%.1f".format(res.lateralCapacity)} kN per pile",
                    result = if (res.lateralUtilizationRatio <= 1.0) "OK" else "Exceeds capacity",
                    unit = "kN",
                    codeReference = ref,
                    isPass = res.lateralUtilizationRatio <= 1.0,
                    status = if (res.lateralUtilizationRatio <= 1.0) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
                ))
            }
            add(CalculationStep(
                stepNumber = 0, title = "Overall Safety",
                formula = "Capacity · settlement · structural",
                formulaWithValues = "utilization = ${"%.2f".format(res.utilizationRatio)}",
                result = if (res.isSafe) "SAFE" else "UNSAFE", unit = "",
                codeReference = ref, isPass = res.isSafe,
                status = if (res.isSafe) StepStatus.CHECK_PASS else StepStatus.CHECK_FAIL
            ))
        }
        return steps.mapIndexed { index, step -> step.copy(stepNumber = index + 1) }
    }

    /**
     * Flat Slab Design — delegates to code-specific engine via CalculationFactory.
     * Covers: DDM/EFM, moment distribution, punching shear, deflection, drop panels.
     */
    fun designFlatSlab(input: FlatSlabInput, code: DesignCode = DesignCode.ECP): FlatSlabResult {
        InputGuard.positive("lx", input.lx)
        InputGuard.positive("ly", input.ly)
        InputGuard.positive("slabThickness", input.slabThickness)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)

        val domainCode = code
        val engine = CalculationFactory.getFlatSlabDesign(domainCode)
        return engine.design(input)
    }

    /**
     * Combined Footing Design — delegates to code-specific engine via CalculationFactory.
     * Covers: two-column combined footing with soil pressure, flexure, and shear checks.
     */
    fun designCombinedFooting(
        fcu: Double, fy: Double,
        axialLoad1: Double, axialLoad2: Double,
        distanceBetweenColumns: Double,
        soilBearingCapacity: Double,
        footingDepth: Double,
        code: DesignCode = DesignCode.ECP,
        columnWidth: Double = 400.0,
        columnDepth: Double = 400.0,
        col2Width: Double = 400.0,
        col2Depth: Double = 400.0,
        serviceLoad1Kn: Double? = null,
        serviceLoad2Kn: Double? = null
    ): FootingDesignResult {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("axialLoad1", axialLoad1)
        InputGuard.positive("axialLoad2", axialLoad2)
        InputGuard.positive("distanceBetweenColumns", distanceBetweenColumns)
        InputGuard.positive("soilBearingCapacity", soilBearingCapacity)

        val domainCode = code
        val footingEngine = CalculationFactory.getFootingDesign(domainCode)
        return footingEngine.designCombinedFooting(
            fcu = fcu, fy = fy,
            axialLoad1 = axialLoad1, axialLoad2 = axialLoad2,
            distanceBetweenColumns = distanceBetweenColumns,
            soilBearingCapacity = soilBearingCapacity,
            footingDepth = footingDepth,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnWidth = columnWidth, columnDepth = columnDepth,
            col2Width = col2Width, col2Depth = col2Depth,
            serviceLoad1Kn = serviceLoad1Kn, serviceLoad2Kn = serviceLoad2Kn
        )
    }

    /**
     * Waffle Slab Design — delegates to code-specific engine via CalculationFactory.
     * Covers: rib flexure/shear, solid head design, punching shear, deflection.
     */
    fun designWaffleSlab(input: WaffleSlabDesign.WaffleSlabInput, code: DesignCode = DesignCode.ECP): WaffleSlabDesign.WaffleSlabResult {
        InputGuard.positive("lx", input.lx)
        InputGuard.positive("ly", input.ly)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)

        val domainCode = code
        val engine = CalculationFactory.getWaffleSlabDesign(domainCode)
        return engine.design(input)
    }

    private fun t(ar: String, en: String): String = if (LocaleHelper.isArabic()) ar else en
}

/** Localized Arabic label for a design code (UI presentation). */
val DesignCode.displayNameAr: String
    get() = when (this) {
        DesignCode.ECP -> "الكود المصري - ECP 203"
        DesignCode.ACI -> "الكود الأمريكي - ACI 318"
        DesignCode.SBC -> "الكود السعودي - SBC 304"
    }

/** Localized English label for a design code (UI presentation). */
val DesignCode.displayNameEn: String
    get() = when (this) {
        DesignCode.ECP -> "Egyptian Code - ECP 203"
        DesignCode.ACI -> "American Code - ACI 318"
        DesignCode.SBC -> "Saudi Code - SBC 304"
    }

/** Locale-aware label for a design code, matching the previous nested-enum text. */
val DesignCode.localizedName: String
    get() = if (LocaleHelper.isArabic()) displayNameAr else displayNameEn

/**
 * The English side of one column warning, for the pair list the result carries.
 *
 * A warning that has an English twin keeps it. A warning whose text is Arabic and has no twin prints behind
 * a marker naming its language, so the export keeps the text and the reader knows what they are reading. It
 * is never handed on bare: an Arabic line under an English sheet reads as correct to everyone who does not
 * read Arabic, which is the one defect a reader cannot catch.
 */
internal fun columnEnglishTwin(display: String, english: String?): String = when {
    english != null -> english
    display.any { it.code in 0x0600..0x06FF } -> NOT_ENGLISH_WARNING + display
    else -> display
}

/** The marker a column warning carries when it has no English text of its own. */
internal const val NOT_ENGLISH_WARNING = "[ARABIC, no English text] "

/**
 * The flexure row's name, with the clause floor named when the floor is what set the required area.
 *
 * A footing that passes flexure on the 6-7-1 item 2 minimum and one that passes on bending read identically on the
 * card, and the number is the only thing the reader checks. The engine already carries the minimum it applied and
 * the basis string for it; when the required area is that minimum, the row says which rule produced it.
 */
private fun flexureSteelName(r: com.civileg.app.domain.entities.ReinforcementResult): String {
    val governed = r.minimumMm2 > 0.0 && r.astRequired <= r.minimumMm2 + 1e-6
    return if (governed && r.minimumBasis.isNotBlank()) "Flexure Steel - minimum governs (${r.minimumBasis})" else "Flexure Steel"
}

