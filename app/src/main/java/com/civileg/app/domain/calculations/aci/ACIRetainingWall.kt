package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

class ACIRetainingWall : RetainingWallDesign {

    companion object {
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        private const val LF_DEAD = 1.2
        private const val LF_LIVE = 1.6
        private const val LF_LATERAL = 1.6
        private const val COVER_EARTH = 75.0
        private const val MIN_STEEL_RATIO = 0.0018
        // رملي: انقلاب 2.0 / انزلاق 1.5 - طيني (متماسك): 2.0 / 2.0
        // (قيم ممارسة جيوتقنية، ليست بند كود)
        private const val OT_FS_GRANULAR = 2.0
        private const val SLIDE_FS_GRANULAR = 1.5
        private const val OT_FS_COHESIVE = 2.0
        private const val SLIDE_FS_COHESIVE = 2.0
    }

    override fun designRetainingWall(input: RetainingWallInput): RetainingWallResult {
        InputGuard.positive("wallHeight", input.wallHeight)
        InputGuard.positive("stemBaseThickness", input.stemBaseThickness)
        InputGuard.positive("stemTopThickness", input.stemTopThickness)
        InputGuard.positive("baseWidth", input.baseWidth)
        InputGuard.positive("baseThickness", input.baseThickness)
        InputGuard.positive("toeLength", input.toeLength)
        InputGuard.positive("heelLength", input.heelLength)
        InputGuard.positive("soilDensity", input.soilDensity)
        InputGuard.positive("frictionAngle", input.frictionAngle)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("baseFrictionCoeff", input.baseFrictionCoeff)
        InputGuard.positive("soilBearingCapacity", input.soilBearingCapacity)
        val H = input.wallHeight
        val tBase = input.stemBaseThickness
        val tTop = input.stemTopThickness
        val B = input.baseWidth
        val tFooting = input.baseThickness
        val toe = input.toeLength
        val heel = input.heelLength
        val gamma = input.soilDensity
        val phi = input.frictionAngle
        val q = input.surchargeLoad
        val zwt = input.waterTableDepth
        val fcu = input.fcu
        val fy = input.fy
        val mu = input.baseFrictionCoeff
        val fc = 0.8 * fcu // ACI conversion

        val phiRad = Math.toRadians(phi)
        val Ka = tan(Math.PI / 4 - phiRad / 2).pow(2)

        // Effective-stress active thrust, in the components that each carry their own lever arm. Above the water the
        // soil's own triangle; across the submerged height the constant pressure the soil above the water puts on it,
        // the submerged soil's effective triangle, and the water's triangle; plus the surcharge's rectangle. With the
        // water below the base every submerged term is zero and this reduces exactly to the dry expression it replaces,
        // so the dry case does not move.
        val hSoil = if (zwt >= H) H else zwt
        val hWater = max(0.0, H - zwt)
        val gammaSub = gamma - 9.81
        val paDryTriangle = 0.5 * Ka * gamma * hSoil.pow(2)
        val paSubmergedConstant = Ka * gamma * hSoil * hWater
        val paSubmergedTriangle = 0.5 * Ka * gammaSub * hWater.pow(2)
        val paWater = 0.5 * 9.81 * hWater.pow(2)
        val paSurcharge = Ka * q * H
        val totalPa = paDryTriangle + paSubmergedConstant + paSubmergedTriangle + paWater + paSurcharge
        val momentOT = paDryTriangle * (H - 2.0 * hSoil / 3.0) +
            paSubmergedConstant * (hWater / 2.0) +
            (paSubmergedTriangle + paWater) * (2.0 * hWater / 3.0) +
            paSurcharge * (H / 2.0)

        val stemW = 0.5 * (tBase + tTop) * (H - tFooting) * 25.0
        val baseW = B * tFooting * 25.0
        // Submerged unit weight for the heel fill below the water table, as the thrust side now uses.
        val submergedFill = max(0.0, H - max(zwt, tFooting))
        val soilW = heel * ((H - tFooting) - submergedFill) * gamma + heel * submergedFill * gammaSub
        val totalW = stemW + baseW + soilW

        // Lever arms from the toe edge (same trapezoid-centroid fix as ECPRetainingWall):
        // stem x_c = (tBase^2 + tBase*tTop + tTop^2) / (3*(tBase + tTop)) from its vertical
        // front face at the toe junction; heel soil block spans [B - heel, B], centroid B - heel/2.
        val stemArm = toe + (tBase * tBase + tBase * tTop + tTop * tTop) / (3.0 * (tBase + tTop))
        val baseArm = B / 2.0
        val heelArm = B - heel / 2.0

        val momentR = stemW * stemArm + baseW * baseArm + soilW * heelArm
        val otFS = momentR / momentOT

        val Kp = tan(Math.PI / 4 + phiRad / 2).pow(2)
        val pp = 0.5 * gamma * tFooting.pow(2) * Kp
        val slideFS = (mu * totalW + pp * 0.5) / totalPa

        val otLimit = if (input.isCohesiveBackfill) OT_FS_COHESIVE else OT_FS_GRANULAR
        val slideLimit = if (input.isCohesiveBackfill) SLIDE_FS_COHESIVE else SLIDE_FS_GRANULAR
        val soilLabel = if (input.isCohesiveBackfill) "ردم طيني" else "ردم رملي"

        val ecc = abs(B / 2.0 - (momentR - momentOT) / totalW)
        // Past the middle third the linear distribution stops applying: the resultant leaves the kern, part of the
        // base lifts, and the pressure is a triangle over 3*(B/2 - e). Without this branch maxBP kept the linear
        // expression, which understates the peak - by a quarter at e = B/3 - while minBP was clamped to zero.
        // A resultant outside the base has no bearing pressure: no distribution over the base can equilibrate it,
        // and the triangular arm (B/2 - e) is negative there. It used to be clamped at 0.01 m, which printed
        // 2W/0.03 - a stress that ignores the load and grows only with the wall's own weight, so every surcharge past
        // the point of overturning printed the same figure. Nothing is computed in that case: the row below carries
        // no number, because a smaller plausible stress would read as a design.
        val resultantOutsideBase = ecc >= B / 2.0
        val maxBP: Double
        val minBP: Double
        when {
            resultantOutsideBase -> {
                maxBP = 0.0
                minBP = 0.0
            }
            ecc <= B / 6.0 -> {
                maxBP = totalW / B * (1 + 6 * ecc / B)
                minBP = max(0.0, totalW / B * (1 - 6 * ecc / B))
            }
            else -> {
                maxBP = 2.0 * totalW / (3.0 * (B / 2.0 - ecc))
                minBP = 0.0
            }
        }
        val bearingFS = if (maxBP > 0) input.soilBearingCapacity / maxBP else 0.0

        // Stem - cantilever
        val stemH = H - tFooting
        // Stem design (cantilever from base) — account for water table (same 3-branch model as the
        // ECP engine): dry unit weight above the table, submerged weight below, plus full
        // hydrostatic pressure on the submerged part. Pre-fix the stem used dry gamma for the whole
        // height and ignored hydrostatic pressure entirely.
        val zwtRelative = zwt - tFooting  // water table depth relative to stem top
        val stemMomentUnfactored: Double
        val stemShearUnfactored: Double
        if (zwtRelative <= 0) {
            // Water table at or above stem top: fully submerged
            val gammaEff = gamma - 9.81
            stemMomentUnfactored = (Ka * gammaEff * stemH.pow(3) / 6) +
                (9.81 * stemH.pow(3) / 3) +  // hydrostatic: 0.5*g*H^2 at 2H/3
                (Ka * q * stemH.pow(2) / 2)
            stemShearUnfactored = Ka * gammaEff * stemH.pow(2) / 2 +
                9.81 * stemH.pow(2) / 2 +
                Ka * q * stemH
        } else if (zwtRelative >= stemH) {
            // Water table below stem base: dry stem
            stemMomentUnfactored = (Ka * gamma * stemH.pow(3) / 6) + (Ka * q * stemH.pow(2) / 2)
            stemShearUnfactored = Ka * gamma * stemH.pow(2) / 2 + Ka * q * stemH
        } else {
            // Water table within stem height: partial submergence
            val hDry = zwtRelative
            val hSub = stemH - zwtRelative
            val gammaEff = gamma - 9.81

            // Dry portion (above water table)
            val momentDry = (Ka * gamma * hDry.pow(3) / 6) + (Ka * q * hDry.pow(2) / 2)
            val shearDry = Ka * gamma * hDry.pow(2) / 2 + Ka * q * hDry

            // Submerged portion (below water table): trapezoidal soil pressure + hydrostatic
            val paTop = Ka * gamma * hDry + Ka * q
            val paBase = Ka * gammaEff * hSub + paTop
            val momentSub = paTop * hSub * hSub / 2.0 + (paBase - paTop) * hSub * hSub / 3.0
            val shearSub = (paTop + paBase) / 2.0 * hSub
            val momentWater = 9.81 * hSub.pow(3) / 3
            val shearWater = 9.81 * hSub * hSub / 2.0

            stemMomentUnfactored = momentDry + momentSub + momentWater
            stemShearUnfactored = shearDry + shearSub + shearWater
        }
        val MuStem = LF_LATERAL * stemMomentUnfactored * 1e6  // N.mm
        val VuStem = LF_LATERAL * stemShearUnfactored  // kN
        val b = 1000.0
        val d = tBase * 1000 - COVER_EARTH - 10.0

        // ACI Rn-ρ method
        val Rn = MuStem / (PHI_FLEXURE * b * d * d)
        // The radicand goes negative once the section is over-reinforced, and sqrt of it is NaN, which then reached the
        // bar count as a non-number. Its SBC sibling (SBCRetainingWall:210) wraps the same expression in max(0.0, ...);
        // this applies the guard that already existed one file over.
        val rho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * Rn / (0.85 * fc))))
        val rhoMin = MIN_STEEL_RATIO
        val rhoMax = 0.025
        val rhoFinal = rho.coerceIn(rhoMin, rhoMax)
        val As = rhoFinal * b * d
        // The ceilings this member is held to, kept as values so the rows below print the number the selector used.
        val stemCeiling = FootingBarSpacingCeiling.ofWall(DesignCode.ACI, tBase * 1000.0)
        val distCeiling = FootingBarSpacingCeiling.ofWall(DesignCode.ACI, tTop * 1000.0)
        val baseCeiling = FootingBarSpacingCeiling.of(DesignCode.ACI, tFooting * 1000.0)
        val (nBars, barDia) = RetainingWallDesign.selectBars(As, stemCeiling.limitMm)
        val AsProv = nBars * PI * (barDia / 2.0).pow(2)
        val distAs = max(rhoMin * b * d * 0.25, 100.0)
        val distBars = RetainingWallDesign.selectBars(distAs, distCeiling.limitMm)

        // Shear
        val qu = VuStem * 1000 / (b * d)
        val phiVc = PHI_SHEAR * 0.17 * sqrt(fc) * b * d // N
        val shearOk = VuStem * 1000 <= phiVc

        // Toe
        // Design the toe on the FACTORED pressure: maxBP/minBP are service-level; lateral earth
        // pressure carries 1.6 (SBC 304 5.3.8, printed pp.30-31 / ACI 318-14 5.3.1(e)); dead carries
        // less, so LF_LATERAL is conservative for every component. Pre-fix demand was unfactored.
        // The trapezoid adds its small-pressure term; the form this replaces subtracted it, which made a uniform
        // toe read q*toe^2/3 against a true q*toe^2/2.
        // Which end of the toe carries the peak: the resultant sits at (Mr - Mo)/W from the toe edge, so it is
        // toe-ward of the base centreline - and the peak is at the toe edge - while that distance is under B/2.
        val resultantFromToe = (momentR - momentOT) / totalW
        val toeMu = max(0.0, RetainingWallDesign.toeCantileverMoment(
            maxBP, minBP, toe, peakAtToeEdge = resultantFromToe <= B / 2.0
        )) * LF_LATERAL * 1e6
        val toeD = tFooting * 1000 - COVER_EARTH - 10.0
        val toeRn = toeMu / (PHI_FLEXURE * b * toeD * toeD)
        val toeRho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * toeRn / (0.85 * fc))))
        val toeAs = max(toeRho, rhoMin) * b * toeD
        val tb = RetainingWallDesign.selectBars(toeAs, baseCeiling.limitMm)

        // Heel
        // ACI 318-14 5.3.1(b): U = 1.2.D + 1.6.L - the soil over the heel is dead load and the
        // surcharge is live load, so each part takes its own factor instead of the sum at 1.2.
        val heelSoilLoad = (H - tFooting) * gamma
        val heelLoad = heelSoilLoad + q
        val heelMu = (heelSoilLoad * LF_DEAD + q * LF_LIVE) * heel * heel / 2 * 1e6
        val heelD = tFooting * 1000 - COVER_EARTH - 10.0
        val heelRn = heelMu / (PHI_FLEXURE * b * heelD * heelD)
        val heelRho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * heelRn / (0.85 * fc))))
        val heelAs = max(heelRho, rhoMin) * b * heelD
        val hb = RetainingWallDesign.selectBars(heelAs, baseCeiling.limitMm)

        val checks = listOf(
            WallSafetyCheck("OT FS", otFS >= otLimit, otFS, otLimit,
                "FS=${"%.2f".format(otFS)} >= $otLimit (${soilLabel}; geotechnical practice value, not a code value)", direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Sliding FS", slideFS >= slideLimit, slideFS, slideLimit,
                "FS=${"%.2f".format(slideFS)} >= $slideLimit (${soilLabel}; geotechnical practice value, not a code value; " +
                    "half of Rankine passive at the DRY unit weight, whatever the water table does)", direction = CheckDirection.MINIMUM),
            if (resultantOutsideBase)
                WallSafetyCheck("Bearing", false, 0.0, input.soilBearingCapacity,
                    "No bearing pressure: the resultant falls ${"%.2f".format(ecc - B / 2.0)} m outside the base " +
                        "(e = ${"%.2f".format(ecc)} m against B/2 = ${"%.2f".format(B / 2.0)} m), so the wall overturns " +
                        "and no pressure distribution over the base can equilibrate it. Widen the base or reduce the " +
                        "surcharge, then re-run: the overturning row is the one that reports this.",
                    notAssessed = true)
            else
                WallSafetyCheck("Bearing", maxBP <= input.soilBearingCapacity, maxBP, input.soilBearingCapacity,
                    "${"%.1f".format(maxBP)} <= ${"%.1f".format(input.soilBearingCapacity)} kN/m\u00B2"),
            WallSafetyCheck("Stem Flexure", AsProv >= As, AsProv, As,
                "\u03C1=${"%.4f".format(rhoFinal)} (min=${rhoMin})"),
            WallSafetyCheck("Shear", shearOk, qu, phiVc / (b * d),
                "Vu=${"%.0f".format(qu)} <= \u03C6Vc=${"%.0f".format(phiVc / (b * d))} N/mm\u00B2"),
            // The ceiling each member's bars were spaced under, printed as the constraint it is. Not a check: there is
            // no demand to compare against a ceiling the design already satisfies, so these two rows carry no verdict
            // and stay out of every pass count.
            WallSafetyCheck("Max Bar Spacing", true, stemCeiling.limitMm, stemCeiling.limitMm,
                "Stem longitudinal bars: spacing capped at ${"%.0f".format(stemCeiling.limitMm)} mm, the lesser of 3h and " +
                    "450 mm; ${stemCeiling.governingTerm} governs (${stemCeiling.clause}).",
                informational = true),
            WallSafetyCheck("Max Bar Spacing (base)", true, baseCeiling.limitMm, baseCeiling.limitMm,
                "Toe and heel strips: spacing capped at ${"%.0f".format(baseCeiling.limitMm)} mm, the lesser of 3h and " +
                    "450 mm; ${baseCeiling.governingTerm} governs (${baseCeiling.clause}).",
                informational = true)
        )

        val isSafe = checks.all { it.isSafe }
        val notes = mutableListOf(
            "ACI 318: \u03C6f=${PHI_FLEXURE}, \u03C6v=${PHI_SHEAR}",
            "f'c = 0.8\u00D7fcu = ${"%.0f".format(fc)} MPa",
            "Ka = ${"%.3f".format(Ka)} (Rankine)",
            "Cover = ${COVER_EARTH}mm (earth contact)",
            "Min \u03C1 = ${MIN_STEEL_RATIO}"
        )
        if (hWater > 0) notes.add("Water table at ${"%.1f".format(zwt)}m - hydrostatic pressure included")
        notes.add(CodeReference.ACI.RW_LATERAL_EARTH)
        notes.add(CodeReference.ACI.RW_STABILITY)
        notes.add(CodeReference.ACI.RW_TWO_LAYER)

        return RetainingWallResult(
            isSafe = isSafe, designCode = DesignCode.ACI,
            overturningFS = otFS, slidingFS = slideFS, bearingFS = bearingFS,
            maxBearingPressure = maxBP, minBearingPressure = minBP,
            waterTableDepthM = input.waterTableDepth,
            stemMoment = MuStem / 1e6, stemShear = VuStem,
            stemMainRebar = RetainingWallDesign.formatRebar(nBars, barDia), stemMainRebarArea = AsProv,
            stemDistributionRebar = "${distBars.first}\u03A6${distBars.second}",
            toeMoment = toeMu / 1e6, toeShear = maxBP * toe * LF_LATERAL, toeRebar = "${tb.first}\u03A6${tb.second}",
            toeAs = toeAs, toeAsFlexure = toeRho * b * toeD,
            heelMoment = heelMu / 1e6, heelShear = (heelSoilLoad * LF_DEAD + q * LF_LIVE) * heel, heelRebar = "${hb.first}\u03A6${hb.second}",
            heelAs = heelAs, heelAsFlexure = heelRho * b * heelD,
            safetyChecks = checks, codeNotes = notes,
            paSoil = paDryTriangle + paSubmergedConstant + paSubmergedTriangle,
            paSurcharge = paSurcharge,
            paWater = paWater,
            paTotal = totalPa,
            surchargeKpa = q
        )
    }
}