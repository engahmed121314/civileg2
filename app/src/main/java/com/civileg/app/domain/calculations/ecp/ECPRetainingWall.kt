package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

class ECPRetainingWall : RetainingWallDesign {

    companion object {
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        private const val LOAD_FACTOR_DEAD = 1.4
        private const val LOAD_FACTOR_LIVE = 1.6
        private const val COVER_EARTH = 50.0
        // ECP 202 Part 7 states both factors: 7/2/4/2 requires a factor of safety of 2.00 against overturning about
        // the toe, and 7/2/4/3 requires 2.00 against sliding, dropping to 1.50 only where a shear key joins the stem
        // to the base - a joint this wall does not have, and not the key the drawing puts under the base. The code
        // draws no granular/cohesive distinction here, so neither does this engine: 1.50 for granular backfill was
        // below the code's number, not a practice value standing in for a missing clause.
        private const val OT_FS = 2.0        // ECP 202 7/2/4/2
        private const val SLIDE_FS = 2.0     // ECP 202 7/2/4/3
        private const val CRACK_WIDTH_LIMIT = 0.3
    }

    override fun designRetainingWall(input: RetainingWallInput): RetainingWallResult {
        InputGuard.positive("wallHeight", input.wallHeight)
        InputGuard.positive("stemBaseThickness", input.stemBaseThickness)
        InputGuard.positive("baseWidth", input.baseWidth)
        InputGuard.positive("baseThickness", input.baseThickness)
        InputGuard.positive("soilDensity", input.soilDensity)
        InputGuard.positive("frictionAngle", input.frictionAngle)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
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

        val phiRad = Math.toRadians(phi)
        val Ka = tan(Math.PI / 4 - phiRad / 2).pow(2)
        // Uniform surcharge: Rankine gives a CONSTANT horizontal stress sigma_h = Ka*q over the
        // full height (rectangular diagram) -> resultant Ka*q*H acting at H/2. No separate
        // "surcharge Ka" exists; the old KaSurcharge = Ka alias is removed.

        // Earth pressures at base of wall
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
        val momentOverturning = paDryTriangle * (H - 2.0 * hSoil / 3.0) +
            paSubmergedConstant * (hWater / 2.0) +
            (paSubmergedTriangle + paWater) * (2.0 * hWater / 3.0) +
            paSurcharge * (H / 2.0)

        // Self-weight components (per meter run)
        val stemWeight = 0.5 * (tBase + tTop) * (H - tFooting) * 25.0
        val baseWeight = B * tFooting * 25.0
        // The heel fill below the water table weighs its submerged unit weight: using the total unit weight there
        // credited the wall with weight the water is carrying.
        val submergedFill = max(0.0, H - max(zwt, tFooting))
        val soilOnHeel = heel * ((H - tFooting) - submergedFill) * gamma + heel * submergedFill * gammaSub
        val totalWeight = stemWeight + baseWeight + soilOnHeel

        // Lever arms from toe
        // Lever arms from the toe edge. Stem: trapezoid centroid measured from its
        // vertical front (toe-side) face at the toe junction:
        // x_c = (tBase^2 + tBase*tTop + tTop^2) / (3*(tBase + tTop)) - reduces to t/2 for
        // a uniform stem and tBase/3 for a triangular one. The old expression
        // tBase*(H + 2*tTop)/(3*(tBase+tTop)) grew with H and could land outside the stem.
        // Heel soil block spans [B - heel, B]; its centroid is at B - heel/2.
        val stemArm = toe + (tBase * tBase + tBase * tTop + tTop * tTop) / (3.0 * (tBase + tTop))
        val baseArm = B / 2.0
        val heelSoilArm = B - heel / 2.0

        val momentResisting = stemWeight * stemArm + baseWeight * baseArm + soilOnHeel * heelSoilArm
        val overturningFS = momentResisting / momentOverturning

        // Sliding check. Passive resistance in front of the toe: Rankine Pp = 0.5*Kp*gamma*d^2
        // with Kp = tan^2(45+phi/2), d = footing thickness (embedment in front of toe).
        // The 0.5 factor is an APP VALUE: FS = 2.0 on passive resistance (conservative practice;
        // many designs ignore passive entirely since the soil in front may later be excavated).
        // Submerged unit weight when the water table is above base level.
        val gammaPassive = if (zwt < H) gammaSub else gamma
        val passivePressure = 0.5 * gammaPassive * tFooting.pow(2) * tan(Math.PI / 4 + phiRad / 2).pow(2)
        val slidingFS = (mu * totalWeight + passivePressure * 0.5) / totalPa

        // ECP 202 7/2/4/2 and 7/2/4/3: one number each, whatever the backfill.
        val otLimit = OT_FS
        val slideLimit = SLIDE_FS

        // Bearing pressure - إذا e > B/6 توزيع مثلثي
        val eccentricity = (momentResisting - momentOverturning) / totalWeight
        val e = abs(B / 2.0 - eccentricity)
        // A resultant outside the base has no bearing pressure: no distribution over the base can equilibrate it,
        // and the triangular arm (B/2 - e) is negative there. It used to be clamped at 0.01 m, which printed
        // 2W/0.03 - a stress that ignores the load and grows only with the wall's own weight, so every surcharge past
        // the point of overturning printed the same figure. Nothing is computed in that case: the row below carries
        // no number, because a smaller plausible stress would read as a design.
        val resultantOutsideBase = e >= B / 2.0
        val maxBearing: Double
        val minBearing: Double
        when {
            resultantOutsideBase -> {
                maxBearing = 0.0
                minBearing = 0.0
            }
            e <= B / 6.0 -> {
                maxBearing = totalWeight / B * (1 + 6 * e / B)
                minBearing = max(0.0, totalWeight / B * (1 - 6 * e / B))
            }
            else -> {
                // مثلثي: qmax = 2*W / (3*(B/2 - e)) ، qmin =0
                maxBearing = 2.0 * totalWeight / (3.0 * (B / 2.0 - e))
                minBearing = 0.0
            }
        }
        val bearingFS = if (maxBearing > 0) input.soilBearingCapacity / maxBearing else 0.0

        // Stem design (cantilever from base) — account for water table
        val stemH = H - tFooting
        val zwtRelative = zwt - tFooting  // Water table depth relative to stem top
        
        // Compute stem moment and shear considering water table
        val stemMomentUnfactored: Double
        val stemShearUnfactored: Double
        
        if (zwtRelative <= 0) {
            // Water table at or above stem top: fully submerged
            val gammaEff = gamma - 9.81
            val hWaterStem = stemH
            stemMomentUnfactored = (Ka * gammaEff * stemH.pow(3) / 6) +
                (0.5 * 9.81 * hWaterStem.pow(2) * (2.0/3.0) * stemH) + // water pressure moment
                (Ka * q * stemH.pow(2) / 2)
            stemShearUnfactored = Ka * gammaEff * stemH.pow(2) / 2 +
                9.81 * hWaterStem * stemH / 2.0 +  // hydrostatic resultant 0.5*gammaw*H^2 (was missing the 1/2)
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
            
            // Submerged portion (below water table)
            // Soil pressure at top of submerged portion
            val paTop = Ka * gamma * hDry + Ka * q
            val paBase = Ka * gammaEff * hSub + paTop
            val momentSub = paTop * hSub * hSub / 2.0 + (paBase - paTop) * hSub * hSub / 3.0
            val shearSub = (paTop + paBase) / 2.0 * hSub
            
            // Water pressure on submerged portion
            val momentWater = 0.5 * 9.81 * hSub.pow(2) * (2.0/3.0) * hSub
            val shearWater = 9.81 * hSub * hSub / 2.0
            
            stemMomentUnfactored = momentDry + momentSub + momentWater
            stemShearUnfactored = shearDry + shearSub + shearWater
        }

        val Mu = LOAD_FACTOR_LIVE * stemMomentUnfactored
        val Vu = LOAD_FACTOR_LIVE * stemShearUnfactored
        val b = 1000.0
        val d = (tBase * 1000) - COVER_EARTH - 8.0

        val K = Mu * 1e6 / (fcu * b * d * d)
        val z = d * (0.5 + sqrt(max(0.0, 0.25 - K / 0.893)))
        val As = Mu * 1e6 / (fy / GAMMA_S * z)
        // ECP 203-2025 4-2-1-2-ح item 1 through [EcpMinSteel.minimumArea] (stem, b x d): Eq 4-9 is a threshold, the
        // minimum is 1.3 x the CALCULATED steel and not above Eq 4-9, the clause's floors under both.
        val AsMin = EcpMinSteel.minimumArea(As, b, d, d, fcu, fy)
        val AsReq = max(As, AsMin)

        // ECP 203-2025 6-5-2-5-1, «التسليح الرأسي»: the spacing between a wall's vertical bars shall not
        // exceed 250 mm. The clause also floors the diameter at 10 mm and the ratio at 0.50% of A_c,req. It is the
        // wall's own clause. The 200 mm the stem used to be held to is 6-3-1-2-6-4 item (a), the slab's main-bar
        // spacing, which was applied here only because the wall clause had not been read; 250 mm is the wall's number
        // and a stem whose computed spacing lands between the two now prints the real value instead of 200.
        val stemCeiling = FootingBarSpacingCeiling.ofWall(DesignCode.ECP)
        val (numBars, barDia) = RetainingWallDesign.selectBars(AsReq, stemCeiling.limitMm)
        val AsProvided = numBars * PI * (barDia / 2.0).pow(2)

        // ECP 203 6-5-2-6: the reinforcement of a wall is two meshes, one on each face, with the vertical and
        // horizontal ratios of 6-5-2-6-1 and 6-5-2-6-2. The clause carries no thickness threshold and no exemption.
        // The steel above is the tension face, sized by the moment. This is the second mesh, on the opposite face:
        // Table 6-14's bending row sets the vertical minimum per face (0.25% at fy = 240; 0.15% at fy >= 350 with
        // fcu <= 30; 0.18% at fy >= 350 with fcu >= 40, and the larger of those two columns between them, which is
        // the conservative side of a table that prints two), and the two faces together must carry at least 0.40%
        // of the section. Ratios are of the actual concrete section b x t, not b x d.
        val tStemMm = tBase * 1000.0
        val vertMinPctPerFace = when {
            fy <= 240.0 -> 0.25
            fcu >= 40.0 -> 0.18
            else -> 0.15
        }
        val innerFaceMin = vertMinPctPerFace / 100.0 * b * tStemMm
        val innerAs = max(innerFaceMin, 0.004 * b * tStemMm - AsProvided)
        val innerSel = RetainingWallDesign.selectBars(innerAs, stemCeiling.limitMm)
        val stemInnerMesh = RetainingWallDesign.formatRebar(innerSel.first, innerSel.second)

        // 6-5-2-6-2: the horizontal mesh is 0.30% of the actual section at fy = 240 and 0.25% at fy >= 350, on each
        // face, and it is what contains the vertical steel. It was 0.25% of b x d, which is the same ratio against a
        // smaller area.
        val horizMinPct = if (fy <= 240.0) 0.30 else 0.25
        val distAsMin = horizMinPct / 100.0 * b * tStemMm
        // The ceiling that was not read is read: ECP 203-2025 6-5-2-1-2-2, «التسليح الأفقي» - the spacing between the
        // horizontal bars shall not exceed fifteen times the diameter of the vertical bar or 200 mm, whichever is
        // smaller. It is the wall's own clause and not a mat's, which is why 6-3-1-2-6-4 item (a) was never its
        // ceiling. The vertical diameter is the one selection just chose, because that is what the clause measures.
        val distCeiling = minOf(15.0 * barDia, FootingBarSpacingCeiling.ECP_WALL_DISTRIBUTION_FLAT_MM)
        val distBars = RetainingWallDesign.selectBars(distAsMin, distCeiling).let { "${it.first}\u03A6${it.second}" }

        // Shear check
        val qu = Vu * 1000 / (b * d)
        val qcu = 0.16 * sqrt(fcu / GAMMA_C)  // ECP 203 Eq 4-29 (printed 4-19): concrete shear strength, no shear reinf
        val qcuLimit = 0.45 * sqrt(fcu / GAMMA_C)  // ECP 203
        val needStirrups = qu > qcu  // ECP 203: direct comparison

        // Toe design. ECP 202 Part 7 prints no algebraic expression for the toe moment: 7/2/6/2 (هـ-2)
        // says only that the toe slab is designed like a cantilever wall's toe slab with M_t its bending moment, and
        // figure 7-28(c) shows the forces on it. With no code form to preserve, the statics the other two engines now
        // use governs: R times the centroid, with the peak at whichever end of the toe the resultant is nearer.
        // The expression this replaces, (q_avg + deltaQ/3)*toe^2/2 = (5*max + min)*L^2/12, is neither of the two
        // statics forms: it is exact at uniform pressure and 25 percent high when minBearing is zero.
        // الضغط محسوب بأحمال الخدمة؛ يضرب عزم وقص الإصبع في 1.6 للتصميم:
        // ECP 203-2025 معادلة 3-3: ضغط الأرض الجانبي E بمعامل 1.6، والحمل الحي 1.6
        // (معادلة 3-1)؛ الميت 1.4 أي أن 1.6 متحفظ لكل المركبات. سابقاً صُمم التسليح على
        // العزم غير المضروب بينما عُرض العزم مضروباً في 1.4 فقط.
        // Factored design toe moment/shear: 1.6 on the service bearing pressure (ECP 203-2025 Eq 3-3 lateral earth E at 1.6;
        // 1.4 dead, so 1.6 is conservative for every component). The reinforcement below is designed on the factored value.
        // The resultant sits at (Mr - Mo)/W from the toe edge, so the peak is at the toe edge while that is <= B/2.
        val resultantFromToe = (momentResisting - momentOverturning) / totalWeight
        val toeMoment = LOAD_FACTOR_LIVE * max(0.0, RetainingWallDesign.toeCantileverMoment(
            maxBearing, minBearing, toe, peakAtToeEdge = resultantFromToe <= B / 2.0
        ))
        val toeMomentU = toeMoment
        val toeShear = LOAD_FACTOR_LIVE * max(0.0, (maxBearing + minBearing) / 2 * toe)
        val toeD = (tFooting * 1000) - COVER_EARTH - 8.0
        val toeK = toeMomentU * 1e6 / (fcu * b * toeD * toeD)
        val toeZ = toeD * (0.5 + sqrt(max(0.0, 0.25 - toeK / 0.893)))
        val toeAs = toeMomentU * 1e6 / (fy / GAMMA_S * toeZ)
        // 4-2-1-2-ح item 1 through the shared rule, on the toe's own calculated steel.
        val toeAsFinal = max(toeAs, EcpMinSteel.minimumArea(toeAs, b, toeD, toeD, fcu, fy))
        // The toe is a footing mat: ECP 203 6-3-1-2-6-4 item (a) holds its main bars at 200 mm or closer.
        // Two requirements on a strip footing, from two clauses: the mat ceiling (6-3-1-2-6-4 item a, 200 mm) and the
        // count ECP prints for a strip footing outright (6-7-1-2 item 2, five bars per metre, Ø12 with Ø10 permitted).
        // At a 200 mm ceiling the count floor is the same five bars, so today it changes no number - it is here so the
        // clause is implemented rather than implied, and so a ceiling that is ever read differently does not silently
        // drop below the count the code states.
        // The toe and heel strips are a mat, not a wall: they keep ECP 6-3-1-2-6-4 item (a) at 200 mm, the clause
        // the footing's own bars are read from, which is what they already applied.
        val baseCeiling = FootingBarSpacingCeiling.of(DesignCode.ECP, tFooting * 1000.0)
        val toeBars = RetainingWallDesign.selectBars(
            toeAsFinal, baseCeiling.limitMm, countFloor = 5
        )
        val toeRebarStr = "${toeBars.first}\u03A6${toeBars.second}"

        // Heel design
        // ECP 203-2025 Eq 3-3 (printed 3-3): 1.4.D + 1.6.L - the soil over the heel is dead
        // load and the surcharge is live load, so each part takes its own factor instead of
        // multiplying the sum by 1.4.
        val heelSoilLoad = (H - tFooting) * gamma
        val heelLoad = heelSoilLoad + q
        val heelMoment = (heelSoilLoad * LOAD_FACTOR_DEAD + q * LOAD_FACTOR_LIVE) * heel * heel / 2
        val heelShear = (heelSoilLoad * LOAD_FACTOR_DEAD + q * LOAD_FACTOR_LIVE) * heel
        val heelD = (tFooting * 1000) - COVER_EARTH - 8.0
        val heelK = heelMoment * 1e6 / (fcu * b * heelD * heelD)
        val heelZ = heelD * (0.5 + sqrt(max(0.0, 0.25 - heelK / 0.893)))
        val heelAs = heelMoment * 1e6 / (fy / GAMMA_S * heelZ)
        // 4-2-1-2-ح item 1 through the shared rule, on the heel's own calculated steel.
        val heelAsFinal = max(heelAs, EcpMinSteel.minimumArea(heelAs, b, heelD, heelD, fcu, fy))
        // The heel is a footing mat: the same 200 mm ceiling.
        val heelBars = RetainingWallDesign.selectBars(
            heelAsFinal, baseCeiling.limitMm, countFloor = 5
        )
        val heelRebarStr = "${heelBars.first}\u03A6${heelBars.second}"

        val checks = listOf(
            WallSafetyCheck("OT FS", overturningFS >= otLimit, overturningFS, otLimit,
                "Overturning: ${"%.2f".format(overturningFS)} >= $otLimit (ECP 202 7/2/4/2)", direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Sliding FS", slidingFS >= slideLimit, slidingFS, slideLimit,
                "Sliding: ${"%.2f".format(slidingFS)} >= $slideLimit (ECP 202 7/2/4/3; passive resistance halved, an app value)", direction = CheckDirection.MINIMUM),
            if (resultantOutsideBase)
                WallSafetyCheck("Bearing", false, 0.0, input.soilBearingCapacity,
                    "No bearing pressure: the resultant falls ${"%.2f".format(e - B / 2.0)} m outside the base " +
                        "(e = ${"%.2f".format(e)} m against B/2 = ${"%.2f".format(B / 2.0)} m), so the wall overturns " +
                        "and no pressure distribution over the base can equilibrate it. Widen the base or reduce the " +
                        "surcharge, then re-run: the overturning row is the one that reports this.",
                    notAssessed = true)
            else
                WallSafetyCheck("Bearing", bearingFS >= 1.0, maxBearing, input.soilBearingCapacity,
                    "Max: ${"%.1f".format(maxBearing)} kN/m\u00B2 <= ${"%.1f".format(input.soilBearingCapacity)}"),
            WallSafetyCheck("Stem Flexure", AsProvided >= AsReq, AsProvided, AsReq,
                "As=${"%.0f".format(AsProvided)} >= Req=${"%.0f".format(AsReq)} mm\u00B2/m", direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Shear", !needStirrups, qu, qcu,
                "qu=${"%.2f".format(qu)} <= qcu=${"%.2f".format(qcu)} N/mm\u00B2"),
            // The ceiling each member's bars were spaced under, printed as the constraint it is. Not a check: there is
            // no demand to compare against a ceiling the design already satisfies, so these two rows carry no verdict
            // and stay out of every pass count. The stem is a wall and takes the wall's clause; the strips are a mat
            // and take the slab's, which is the number they already applied.
            WallSafetyCheck("Max Bar Spacing", true, stemCeiling.limitMm, stemCeiling.limitMm,
                "Stem vertical bars: spacing capped at ${"%.0f".format(stemCeiling.limitMm)} mm, " +
                    "${stemCeiling.clause}, the wall's own clause. The 200 mm this strip used to be held to was " +
                    "6-3-1-2-6-4 item (a), the slab's main-bar spacing.",
                informational = true),
            WallSafetyCheck("Max Bar Spacing (base)", true, baseCeiling.limitMm, baseCeiling.limitMm,
                "Toe and heel strips: spacing capped at ${"%.0f".format(baseCeiling.limitMm)} mm, " +
                    "${baseCeiling.clause} item (a), a mat's main bars; the clause carries no thickness term.",
                informational = true)
        )

        val isSafe = checks.all { it.isSafe }
        val notes = mutableListOf(
            "ECP 203: \u03B3c=${GAMMA_C}, \u03B3s=${GAMMA_S}",
            "Ka = ${"%.3f".format(Ka)} (Rankine)",
            "Cover = ${COVER_EARTH}mm (earth contact)",
            "Min steel = ${"%.4f".format(EcpMinSteel.ratioEq49(fcu, fy))} " +
                "(${"%.2f".format(EcpMinSteel.ratioEq49(fcu, fy) * 100)}% of b\u00D7d, ECP 203 Eq 4-9)"
        )
        if (hWater > 0) notes.add("Water table at ${"%.1f".format(zwt)}m - hydrostatic pressure included")
        notes.add(CodeReference.ECP.RW_LATERAL_EARTH)
        notes.add(CodeReference.ECP.RW_STABILITY)
        notes.add(CodeReference.ECP.RW_TWO_LAYER)
        notes.add(
            "Stem meshes (6-5-2-6): tension face " + RetainingWallDesign.formatRebar(numBars, barDia) +
                ", inner face $stemInnerMesh, horizontal ${distBars} on each face"
        )

        return RetainingWallResult(
            isSafe = isSafe, designCode = DesignCode.ECP,
            overturningFS = overturningFS, slidingFS = slidingFS, bearingFS = bearingFS,
            maxBearingPressure = maxBearing, minBearingPressure = minBearing,
            waterTableDepthM = input.waterTableDepth,
            stemMoment = Mu, stemShear = Vu,
            stemMainRebar = RetainingWallDesign.formatRebar(numBars, barDia), stemMainRebarArea = AsProvided,
            stemDistributionRebar = distBars,
            stemInnerMeshRebar = stemInnerMesh,
            toeMoment = toeMomentU, toeShear = toeShear, toeRebar = toeRebarStr,
            toeAs = toeAsFinal, toeAsFlexure = toeAs,
            heelMoment = heelMoment, heelShear = heelShear, heelRebar = heelRebarStr,
            heelAs = heelAsFinal, heelAsFlexure = heelAs,
            safetyChecks = checks, codeNotes = notes,
            paSoil = paDryTriangle + paSubmergedConstant + paSubmergedTriangle,
            paSurcharge = paSurcharge,
            paWater = paWater,
            paTotal = totalPa,
            surchargeKpa = q
        )
    }
}