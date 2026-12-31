package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.ColumnDesign
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ColumnShearDesignResult
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*

class SBCColumn : ColumnDesign {

    companion object {
        /**
         * SBC 304-CR-18 18.7.5.3: spacing of hoops in the confined length lo is not over the least of
         * (a) one-fourth of the minimum column dimension, (b) six times the smallest longitudinal bar, (c) so,
         * so = 100 + (350 - hx)/3, not over 150 mm and not taken under 100 mm. hx is the spacing of longitudinal bars
         * supported by a crosstie or hoop leg; null = not known, and so is then taken at its 100 mm floor, which is
         * never above the so a known hx would give.
         * No caller can supply hx: no layout in the column result says which bars a crosstie or hoop leg supports, so there
         * is nothing to pass. Both callers pass null and the printed note states the 100 mm floor for that reason. Do not
         * derive hx from the bar count: that would be a guess about a layout the engine does not record.
         */
        internal fun hoopSpacingLimit(minDimensionMm: Double, smallestBarMm: Double, hxMm: Double? = null): Double =
            minOf(minDimensionMm / 4.0, 6.0 * smallestBarMm, hoopSo(hxMm))

        internal fun hoopSo(hxMm: Double?): Double =
            if (hxMm == null) 100.0 else (100.0 + (350.0 - hxMm) / 3.0).coerceIn(100.0, 150.0)

        /** SBC 304-CR-18 18.7.5.1: lo is at least the greatest of the column depth, one-sixth of the clear span, and 450 mm. */
        internal fun confinedLengthLo(depthMm: Double, clearSpanMm: Double): Double =
            maxOf(depthMm, clearSpanMm / 6.0, 450.0)
    }
    
    /**
     * The ACI engine this file delegates its reinforcement design to, on the SAME cover this file reports.
     *
     * It was built with 50 mm while [getMinCover] answered 40, so the page stated one cover and the bars were designed
     * on another. 40 wins, and it is the print that picks it: SBC 304-CR-18 Table 20.6.1.3.1, "Not exposed to weather
     * or in contact with ground", member "Beams, columns, pedestals, and tension ties", reinforcement "Primary
     * reinforcement, stirrups, ties, spirals, and hoops" gives 40 mm. The row is chosen by member type, not by bar
     * size. 50 is the "Exposed to weather or in contact with ground" row, which this engine has no input to claim.
     */
    private val sbcPath = com.civileg.app.domain.calculations.aci.ACIColumn(coverMm = 40.0, sbc = true)
    
    override fun calculateAxialCapacity(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        reinforcementArea: Double,
        loadCombination: LoadCombination,
        /**
         * ACI 318 and SBC 304 have no per-position table for the maximum longitudinal steel: 10.6.1.1 and 10.6.1.1 give a
         * flat 0.08 Ag (0.06 Ag in a special moment frame column). The argument is on the interface so that every caller
         * has to say where the column sits; on this path it changes nothing, and that is the record of why it is here.
         */
        position: com.civileg.app.domain.calculations.ColumnPosition
    ): Double {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.nonNegative("reinforcementArea", reinforcementArea)
        InputGuard.notNull("loadCombination", loadCombination)

        val Ag = width * depth
        val Ast = reinforcementArea.coerceAtMost(Ag * 0.08)
        
        // SBC 304 / ACI 318: Pn = 0.85*fc'*(Ag-Ast) + fy*Ast
        // fc' = 0.8 × fcu (تحويل مقاومة المكعب لمقاومة الأسطوانة)
        val fc_prime = 0.8 * fcu
        val concreteCapacity = 0.85 * fc_prime * (Ag - Ast)
        val steelCapacity = fy * Ast
        val nominalCapacity = concreteCapacity + steelCapacity
        
        // SBC 304 / ACI 318M-14 §22.4.2.1 and Table 22.4.2.1: Pn,max = 0.80*Po (tied), Po by Eq. (22.4.2.2) + φ
        val alpha = 0.80
        val phi = 0.65
        return phi * alpha * nominalCapacity / 1000.0 // kN
    }

    override fun calculateReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        loadCombination: LoadCombination
    ): ReinforcementResult = calculateReinforcement(
        fcu, fy, width, depth, axialLoad, momentX, momentY, loadCombination,
        grossAreaMm2 = width * depth
    )

    /**
     * The same design, on a gross area the caller forms - a circular column's pi D^2 / 4 rather than the square
     * around it. See ACIColumn's overload for what the wrong area does to the 8 per cent ceiling; the sizing runs
     * through the engine below, on the SAME cover this file reports.
     */
    fun calculateReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        loadCombination: LoadCombination,
        grossAreaMm2: Double
    ): ReinforcementResult = sizeReinforcement(
        fcu, fy, width, depth, axialLoad, momentX, momentY, loadCombination, grossAreaMm2
    )

    /** The one body both entry points run, so the two cannot drift apart. */
    private fun sizeReinforcement(
        fcu: Double,
        fy: Double,
        width: Double,
        depth: Double,
        axialLoad: Double,
        momentX: Double,
        momentY: Double,
        loadCombination: LoadCombination,
        grossAreaMm2: Double
    ): ReinforcementResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("axialLoad", axialLoad)
        InputGuard.nonNegative("momentX", momentX)
        InputGuard.nonNegative("momentY", momentY)
        InputGuard.notNull("loadCombination", loadCombination)

        // SBC 304-CR-18 follows ACI 318-14 for column strength (Table 21.2.2 phi, Table 22.4.2.1 Pn,max = 0.80 Po,
        // 22.2 strain compatibility, 25.2.3 bar spacing, 25.7.2 ties), so the strain-compatibility design in
        // ACIColumn runs here with the SBC cover of Table 20.6.1.3.1 for a column not exposed to weather - 40 mm, the
        // same value getMinCover reports - and SBC notes.
        // This replaces the removed 1 + 2e/h moment factor, which had no source.
        return sbcPath.calculateReinforcement(
            fcu = fcu, fy = fy, width = width, depth = depth,
            axialLoad = axialLoad, momentX = momentX, momentY = momentY,
            loadCombination = loadCombination,
            grossAreaMm2 = grossAreaMm2
        )
    }

    override fun getMinReinforcementRatio(): Double = 0.01 // SBC 304 10.6.1.1: at least 0.01 Ag
    override fun getMaxReinforcementRatio(): Double = 0.08 // SBC 304 10.6.1.1: not over 0.08 Ag (0.06 Ag in a special moment frame column, 18.7.4.1)
    override fun getMinSpacing(): Double = 40.0
    override fun getMaxSpacing(): Double = 300.0
    override fun getMinCover(): Double = 40.0

    // ── Shear Design per SBC 304 (ACI-based with SBC f'c) ───────────────────

    /**
     * Column shear reinforcement design — SBC 304
     * Uses SBC cylinder strength: f'c_sbc = 0.8 × fcu. (This comment used to say 0.67 × fcu / 1.5 = 0.447 fcu,
     * which the code below has never computed: SBC 304-CR-18 follows ACI 318 and takes f'c = 0.8 fcu, the same
     * conversion SBCAdvancedSlab.FCU_TO_FC_PRIME_FACTOR applies. The comment was wrong, the code was right.)
     * @param Vu     factored shear force (kN)
     * @param width  column width b (mm)
     * @param depth  column depth h (mm)
     * @param fcu    concrete cube strength (MPa)
     * @param fy     steel yield strength (MPa)
     * @param cover  concrete cover (mm), default 40
     */
    fun calculateShearDesign(
        Vu: Double,
        width: Double,
        depth: Double,
        fcu: Double,
        fy: Double,
        cover: Double = 40.0,
        /**
         * The longitudinal bar the effective depth runs to the centroid of, and the tie it sits inside. Both are
         * required: d is depth - cover - tie - bar/2, so a default here would be an assumed diameter shaping a shear
         * capacity. The page has both from the member's own steel and confinement designs and passes them.
         */
        longitudinalBarDia: Double,
        tieDiaMm: Double,
        hxMm: Double? = null,
        /**
         * The axial force on the section, kN, compression positive. Null means the caller did not supply one, and the
         * no-axial equation stands; it is never read as zero compression, because zero is a value and a missing input
         * is not one. SBC 304-CR-18 22.5.6.1 (compression) and 22.5.7.1 (tension) are the two equations it selects.
         */
        axialKn: Double? = null
    ): ColumnShearDesignResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("Vu", Vu)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("cover", cover)

        val b = width
        // The effective depth is the section's own geometry: the cover, the tie the bars sit inside, and half the
        // longitudinal bar. It used to be `depth - cover - 10.0 - 8.0` - an 18 mm deduction standing in for a Dia 10
        // tie and a Dia 16 bar - which ignored the longitudinalBarDia this function is given and had no tie input at
        // all. For the Dia 20 default that read 2 mm deeper than the section is, so Vc, the required A_sv/s, the
        // capacity and the utilization were all formed on a depth the member does not have.
        val d = depth - cover - tieDiaMm - longitudinalBarDia / 2.0
        // A section whose cover, tie and bar consume the whole depth has no effective depth, and a shear capacity
        // formed on a negative one would be a number for a member that cannot be built. Refused, not clamped.
        InputGuard.positive("effective depth d = depth - cover - tie - bar/2", d)
        // SBC 304: f'c = 0.8 × fcu (cube to cylinder, same as ACI 318)
        val fc = 0.8 * fcu
        val phi = 0.75
        val codeNotes = mutableListOf<String>()

        // SBC 304-CR-18 22.5.6.1 and 22.5.7.1: the axial force enters Vc as a factor on the no-axial value,
        // 1 + Nu/(14 Ag) in compression and 1 + Nu/(3.5 Ag) in tension with Nu negative there, and Vc is not taken
        // below zero. Nu is kN and Ag mm2, so the ratio is Nu*1000/Ag. With no axial supplied the no-axial equation
        // (22.5.5.1) stands and the note says so.
        val grossArea = width * depth
        val axialFactor = when {
            axialKn == null -> 1.0
            axialKn < 0.0 -> maxOf(0.0, 1.0 + axialKn * 1000.0 / (3.5 * grossArea))
            else -> 1.0 + axialKn * 1000.0 / (14.0 * grossArea)
        }
        // Vc = 0.17 x (1 + Nu/(14 Ag) or Nu/(3.5 Ag)) x √(f'c_sbc) x b x d
        val Vc = 0.17 * axialFactor * sqrt(fc) * b * d / 1000.0  // kN
        val phiVc = phi * Vc

        val needsStirrups = Vu > phiVc

        // The yield strength used for shear reinforcement is capped at 420 MPa. SBC 304-CR-18 22.5.3.3: the values of fy and fyt used to calculate Vs shall not exceed the limits in 20.2.2.4, and
        // Table 20.2.2.4a permits 420 MPa for stirrups, ties and hoops in deformed bars. The
        // longitudinal steel keeps the entered fy, which that table allows up to 550 for ordinary members.
        val fyt = minOf(fy, 420.0)
        if (fy > 420.0) {
            codeNotes.add("Ties designed with fyt = 420 MPa: the entered fy = ${fy.toInt()} MPa is above the 420 MPa that SBC 304 Table 20.2.2.4a permits for stirrups and ties (22.5.3.3)")
        }

        // Asv/s = (Vu - φVc) / (φ × fyt × d), with fyt capped at 420 MPa
        val requiredAsvPerS = if (needsStirrups) {
            (Vu - phiVc) * 1000.0 / (phi * fyt * d)  // mm²/mm
        } else 0.0

        // The spacing limit for these ties is SBC 304-CR-18 18.7.5.3: not over the least of a quarter of the minimum
        // column dimension, six times the smallest longitudinal bar, and so. It used to be the same three terms with
        // 150 mm standing in for so - so's upper bound - so the selection allowed 120 mm on a 600 x 600 with Dia 20
        // while the line printed under it, from the same clause and the same so, said 100 mm: the member was detailed
        // at one spacing and described at another. One expression now feeds both.
        // The comment that stood here also attributed the three terms to ACI 318-19 25.7.2.2, which is the ordinary
        // column tie rule - 16 bar diameters, 48 tie diameters, the least dimension - and does not print them. The
        // terms are 18.7.5.3's, and so is the citation.
        val seismicMinDim = min(width, depth)
        val maxSpacing = hoopSpacingLimit(seismicMinDim, longitudinalBarDia, hxMm)

        // Min Asv per ACI 22.5.10.1 (adopted by SBC)
        val minAsvPerS = max(0.062 * sqrt(fc) * b / fyt, 0.35 * b / fyt)

        val designAsvPerS = max(requiredAsvPerS, if (needsStirrups) minAsvPerS else 0.0)

        // Select stirrup diameter and spacing
        val availableTies = listOf(10.0, 12.0, 14.0, 16.0)  // Metric sizes common in KSA
        var selectedDia = 10.0
        var selectedSpacing = maxSpacing

        if (designAsvPerS > 0) {
            for (dia in availableTies) {
                val asv = 2.0 * PI * dia * dia / 4.0
                val spacing = asv / designAsvPerS
                if (spacing <= maxSpacing && spacing >= getMinSpacing()) {
                    selectedDia = dia
                    selectedSpacing = min(spacing, maxSpacing)
                    break
                }
                if (spacing < getMinSpacing()) {
                    selectedDia = dia
                    selectedSpacing = getMinSpacing()
                }
            }
        }

        val providedAsvPerS = if (designAsvPerS > 0) {
            2.0 * PI * selectedDia * selectedDia / 4.0 / selectedSpacing
        } else 0.0

        val totalCapacity = phiVc + if (needsStirrups) phi * fyt * providedAsvPerS * d / 1000.0 else 0.0
        val utilizationRatio = if (totalCapacity > 0) Vu / totalCapacity else 2.0

        codeNotes.add(CodeReference.SBC.COLUMN_TIES)
        codeNotes.add("SBC 304: Column Shear Design")
        codeNotes.add("f'c = 0.8×fcu = ${String.format("%.0f", fc)} MPa")
        // The clause the factor came from goes in front of the Vc line itself, so the line the page prints carries its
        // own citation and the code name stays the first thing a reader sees. The no-axial case is named in its own
        // line, because a factor of 1.000 is not the same statement as "no axial force was supplied".
        if (axialKn == null) {
            codeNotes.add("SBC 304 22.5.5.1: no axial force supplied, so Vc is the no-axial value")
        }
        val vcLine = when {
            // No axial: the line keeps the shape it has always had, so a reader sees the no-axial equation and nothing
            // else, and the note above says the axial was not supplied.
            axialKn == null -> "SBC 304: Vc = 0.17√f'c·b·d = ${String.format("%.1f", Vc)} kN"
            axialKn < 0.0 -> "SBC 304 22.5.7.1: Vc = 0.17 x ${String.format("%.3f", axialFactor)} x √f'c x b x d = " +
                "${String.format("%.1f", Vc)} kN"
            else -> "SBC 304 22.5.6.1: Vc = 0.17 x ${String.format("%.3f", axialFactor)} x √f'c x b x d = " +
                "${String.format("%.1f", Vc)} kN"
        }
        codeNotes.add(vcLine)
        codeNotes.add("φVc = ${String.format("%.1f", phiVc)} kN  (φ=$phi)")
        if (needsStirrups) {
            codeNotes.add("Vu (${String.format("%.1f", Vu)} kN) > φVc → Stirrups required")
            codeNotes.add("Asv/s = ${String.format("%.3f", designAsvPerS)} mm²/mm")
        } else {
            codeNotes.add("Vu (${String.format("%.1f", Vu)} kN) ≤ φVc → Concrete alone sufficient")
        }
        // The ties this design returns are the ones 18.7.5.3's least-of chose whether or not the concrete alone carries
        // the shear: maxSpacing is that cap in both branches, and selectedSpacing is maxSpacing when no stirrups are
        // required. Printing the spacing and the clause only on the stirrup branch left a column detailed at the cap
        // saying nothing about the rule that set it - a printed spacing whose governing clause the page did not name.
        codeNotes.add("${selectedDia.toInt()}mm ties @ ${selectedSpacing.toInt()}mm c/c")
        codeNotes.add(String.format(
            "SBC 304 18.7.5.3: tie spacing s = least of %.0f (minimum dimension / 4), %.0f (6 x smallest longitudinal bar, %.0f mm), %.0f (so, %s) = %.0f mm",
            seismicMinDim / 4.0, 6.0 * longitudinalBarDia, longitudinalBarDia, hoopSo(hxMm),
            if (hxMm == null) "hx not entered, so taken at its 100 mm floor" else String.format("hx = %.0f mm", hxMm),
            maxSpacing))

        return ColumnShearDesignResult(
            Vu = Vu,
            Vc = Vc,
            phiVc = phiVc,
            asvPerS = requiredAsvPerS,
            minAsvPerS = minAsvPerS,
            designAsvPerS = designAsvPerS,
            stirrupDiameter = selectedDia,
            stirrupSpacing = selectedSpacing,
            providedAsvPerS = providedAsvPerS,
            maxSpacing = maxSpacing,
            needsStirrups = needsStirrups,
            isSafe = Vu <= totalCapacity,
            utilizationRatio = utilizationRatio,
            codeNotes = codeNotes
        )
    }
}
