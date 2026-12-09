package com.civileg.app.utils

import com.civileg.app.utils.RebarCalculator.CrackWidthResult
import com.civileg.app.utils.RebarCalculator.DesignCode
import com.civileg.app.utils.RebarCalculator.DevelopmentLengthResult
import com.civileg.app.utils.RebarCalculator.LapSpliceResult
import com.civileg.app.utils.RebarCalculator.LapType
import com.civileg.app.utils.RebarCalculator.RebarScheduleResult
import com.civileg.app.utils.RebarCalculator.WeightResult

/**
 * The rebar tool's five tabs, each with one sheet, and nothing shared between them.
 *
 * The page shows the sheet of the tab that is showing, the PDF embeds that same sheet and the DXF sibling carries
 * it. A tab that is not showing contributes nothing: no number, no line and no title of another tab reaches the
 * file. This object holds the mapping, kept free of Android and of ViewModel state, so the property is testable
 * without a device.
 */
object RebarToolSheets {

    data class WeightArgs(val diameterMm: Double, val lengthM: Double, val quantity: Int)

    data class DevArgs(
        val diameterMm: Double,
        val fyMpa: Double,
        val fcuMpa: Double,
        val isTopBar: Boolean,
        val excessRatio: Double
    )

    data class LapArgs(
        val diameterMm: Double,
        val fyMpa: Double,
        val fcuMpa: Double,
        val lapType: LapType,
        val spliceClass: String
    )

    data class CrackArgs(
        val steelStressMpa: Double,
        val diameterMm: Double,
        val spacingMm: Double,
        val coverMm: Double
    )

    /** What each tab has solved, with the inputs it was solved from. */
    data class Solved(
        val weight: WeightResult? = null,
        val weightArgs: WeightArgs? = null,
        val dev: DevelopmentLengthResult? = null,
        val devArgs: DevArgs? = null,
        val lap: LapSpliceResult? = null,
        val lapArgs: LapArgs? = null,
        val schedule: RebarScheduleResult? = null,
        val crack: CrackWidthResult? = null,
        val crackArgs: CrackArgs? = null
    )

    /** The design code's name as the page's selector says it. */
    fun codeLabel(code: DesignCode): String = when (code) {
        DesignCode.ECP_203 -> "ECP 203"
        DesignCode.ACI_318 -> "ACI 318"
        DesignCode.SBC_304 -> "SBC 304"
    }

    /**
     * The sheet of one tab, or null when that tab holds no result. Null is not a failure: the report then says in
     * its own words that no drawing was produced for this result and why.
     */
    fun sheetFor(tab: Int, solved: Solved): DxfDrawable? = when (tab) {
        0 -> {
            val r = solved.weight
            val a = solved.weightArgs
            if (r == null || a == null) null else ElementDxfDrawings.rebarWeightSheet(
                title = "REBAR WEIGHT TAKE-OFF",
                codeLabel = "MASS FROM THE BAR'S NOMINAL MASS PER METRE",
                diameterMm = a.diameterMm,
                lengthM = a.lengthM,
                quantity = a.quantity,
                weightPerMeter = r.weightPerMeter,
                totalLengthM = r.totalLength,
                totalWeightKg = r.totalWeight,
                notes = listOf("REVIEW ONLY - A WEIGHT TAKE-OFF, NOT A CUTTING LIST")
            )
        }
        1 -> {
            val r = solved.dev
            val a = solved.devArgs
            if (r == null || a == null) null else ElementDxfDrawings.rebarDevLengthSheet(
                title = "DEVELOPMENT LENGTH",
                codeLabel = codeLabel(r.code),
                diameterMm = a.diameterMm,
                fyMpa = a.fyMpa,
                fcuMpa = a.fcuMpa,
                isTopBar = a.isTopBar,
                excessRatio = a.excessRatio,
                basicLdMm = r.basicLd,
                modifiedLdMm = r.modifiedLd,
                topBarModifier = r.topBarModifier,
                confinementModifier = r.confinementModifier,
                excessModifier = r.excessRebarModifier,
                notes = listOf("REVIEW ONLY - A DEVELOPMENT LENGTH, NOT A FABRICATION DETAIL") + r.notes
            )
        }
        2 -> {
            val r = solved.lap
            val a = solved.lapArgs
            if (r == null || a == null) null else ElementDxfDrawings.rebarLapSheet(
                title = "LAP SPLICE LENGTH",
                codeLabel = codeLabel(r.code),
                diameterMm = a.diameterMm,
                lapTypeLabel = r.lapType.name,
                basicLdMm = r.basicLd,
                modifier = r.modifier,
                lapLengthMm = r.lapLength,
                notes = listOf("REVIEW ONLY - A LAP LENGTH, NOT A FABRICATION DETAIL")
            )
        }
        3 -> {
            val r = solved.schedule
            if (r == null) null else ElementDxfDrawings.rebarScheduleSheet(
                title = "BAR BENDING SCHEDULE",
                codeLabel = "MASS FROM THE BAR'S NOMINAL MASS PER METRE",
                elementLabel = r.elementType.name,
                rows = r.items.map {
                    ElementDxfDrawings.RebarScheduleRow(
                        mark = it.mark,
                        diameterMm = it.diameter,
                        numberOfBars = it.numberOfBars,
                        barLengthM = it.barLength,
                        totalLengthM = it.totalLength,
                        weightPerMeter = it.weightPerMeter,
                        totalWeight = it.totalWeight,
                        shape = it.shape,
                        description = it.description
                    )
                },
                totalBars = r.totalBars,
                totalWeightKg = r.totalWeight,
                notes = listOf("REVIEW ONLY - A SCHEDULE, NOT A CUTTING LIST")
            )
        }
        4 -> {
            val r = solved.crack
            val a = solved.crackArgs
            if (r == null || a == null) null else ElementDxfDrawings.rebarCrackSheet(
                title = "CRACK WIDTH",
                codeLabel = "THE CODE THE PAGE SELECTED",
                diameterMm = a.diameterMm,
                crackWidthMm = r.crackWidth,
                limitingWidthMm = r.limitingCrackWidth,
                acceptable = r.isAcceptable,
                steelStressMpa = r.steelStress,
                barSpacingMm = r.barSpacing,
                coverToCentreMm = r.coverToBarCenter,
                notes = listOf("REVIEW ONLY - A CRACK WIDTH CHECK, NOT A SERVICEABILITY VERDICT FOR THE MEMBER") + r.notes
            )
        }
        else -> null
    }
}
