package com.civileg.app.domain.calculations

import com.civileg.app.domain.WallType

/**
 * The inputs table of the shear wall report, as rows.
 *
 * The report is the sheet the engineer hands over, so its inputs table is the account of what the design was computed
 * from. It stated the wall type, the geometry, the three material strengths and the three forces, and it left out the
 * cover - the input that turns the thickness into the effective depth every steel area is computed on - the tie
 * diameter that narrows s0, and, on a coupled wall, every dimension of the beam the page checks. A reader could not
 * recover the depth the design ran on from the sheet it was printed on.
 *
 * Pure on purpose: it takes the values and returns the rows, so the table can be checked without a report renderer.
 */
object ShearWallReportInputs {

    /** The page's inputs, in the order the table prints them. Blank means the page was not told. */
    data class Source(
        val wallTypeKey: String,
        val wallShape: String,
        val designCode: String,
        val wallLengthMm: String,
        val wallThicknessMm: String,
        val storyHeightM: String,
        val numberOfStories: String,
        val fcuMpa: String,
        val fyMpa: String,
        val fyvMpa: String,
        val axialLoadKn: String,
        val shearForceKn: String,
        val bendingMomentKnm: String,
        val clearCoverMm: String,
        val shearDepthMm: String = "",
        val clearHeightMm: String = "",
        val endBarCount: String = "",
        val endBarDiameter: String = "",
        val endZoneLengthMm: String = "",
        val tieDiameterMm: String = "",
        val flangeWidthMm: String = "0",
        val flangeThicknessMm: String = "0",
        val couplingBeamLengthM: String = "0",
        val couplingBeamHeightM: String = "0",
        val couplingBeamClearSpanM: String = "0",
        val couplingBeamEffectiveDepthMm: String = "",
        val couplingDiagonalBarCount: String = "",
        val couplingDiagonalBarDiameterMm: String = "",
        val couplingDiagonalAngleDeg: String = "",
        val couplingBeamShearKn: String = ""
    )

    private const val NOT_ENTERED = "not entered"

    fun rows(s: Source): Map<String, String> {
        val type = ShearWallTypeChoice.of(s.wallTypeKey)
        fun value(text: String, unit: String) = if (text.isBlank()) NOT_ENTERED else "$text $unit"
        val m = linkedMapOf(
            "Wall Type" to (type?.displayName ?: "not chosen"),
            "Wall Shape" to s.wallShape,
            "Wall Length" to "${s.wallLengthMm} mm",
            "Wall Thickness" to "${s.wallThicknessMm} mm",
            "Story Height" to "${s.storyHeightM} m",
            "Number of Stories" to s.numberOfStories,
            (if (s.designCode != "ECP") "f'c (cylinder)" else "fcu") to "${s.fcuMpa} MPa",
            "fy" to "${s.fyMpa} MPa",
            "fyv" to "${s.fyvMpa} MPa",
            "Pu" to "${s.axialLoadKn} kN",
            "Vu" to "${s.shearForceKn} kN",
            "Mu" to "${s.bendingMomentKnm} kN.m",
            // The cover every depth in the design was measured from. Without it the reader can compute the effective
            // depth only by guessing which cover the page used.
            "Clear Cover" to "${s.clearCoverMm} mm",
            "Design Code" to s.designCode
        )
        if (s.designCode == "ECP") {
            m["Effective depth d (Eq 6-65)"] = value(s.shearDepthMm, "mm")
            m["Clear storey height hu"] = value(s.clearHeightMm, "mm")
            if (type != null && type != WallType.ORDINARY) {
                m["End-zone bars per end"] =
                    if (s.endBarCount.isBlank() || s.endBarDiameter.isBlank()) NOT_ENTERED
                    else "${s.endBarCount} T${s.endBarDiameter}"
                m["End-zone length"] = value(s.endZoneLengthMm, "mm")
            }
        }
        // A tie narrows s0, so the sheet says whether one was designed with.
        if (s.tieDiameterMm.isNotBlank()) m["Tie diameter"] = "${s.tieDiameterMm} mm"
        // Flanged walls are designed on a flange, and the section is not the rectangle the thickness alone describes.
        if (s.flangeWidthMm.toDoubleOrNull()?.let { it > 0.0 } == true) {
            m["Flange width"] = "${s.flangeWidthMm} mm"
            m["Flange thickness"] = "${s.flangeThicknessMm} mm"
        }
        // A coupled wall's beam is checked on this page, so its dimensions belong in the account of the design.
        if (type == WallType.COUPLED) {
            m["Coupling beam length"] = "${s.couplingBeamLengthM} m"
            m["Coupling beam height"] = "${s.couplingBeamHeightM} m"
            m["Coupling beam clear span"] = "${s.couplingBeamClearSpanM} m"
            m["Coupling beam effective depth"] = value(s.couplingBeamEffectiveDepthMm, "mm")
            m["Coupling diagonal bars"] =
                if (s.couplingDiagonalBarCount.isBlank() || s.couplingDiagonalBarDiameterMm.isBlank()) NOT_ENTERED
                else "${s.couplingDiagonalBarCount} T${s.couplingDiagonalBarDiameterMm}"
            m["Coupling diagonal angle"] = value(s.couplingDiagonalAngleDeg, "\u00B0")
            m["Coupling beam shear"] = value(s.couplingBeamShearKn, "kN")
        }
        return m
    }
}
