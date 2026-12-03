package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

class ECPRetainingWall : RetainingWallDesign {

    companion object {
        // ECP 203-2025 3-2-1-2, Eqs 3-15-a/b (printed p.3-5): gamma_c 1.50, gamma_s 1.15 for axial
        // and eccentric tension, bending, shear, torsion, punching and bond. 3-15 applies to the
        // stem, not 3-16 (bending with axial compression): this page designs the stem as a pure
        // cantilever with no axial term, and a retaining stem's e/t (large lateral moment over
        // self-weight only) exceeds 0.5, where 3-16 reduces to the same base values.
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        private const val LOAD_FACTOR_DEAD = 1.4
        private const val LOAD_FACTOR_LIVE = 1.6
        private const val COVER_EARTH = 50.0
        // رملي: 1.5/1.5 - طيني (متماسك): 2.0/2.0
        // (قيم ممارسة جيوتقنية، ليست بند كود)
        private const val OT_FS_GRANULAR = 1.5
        private const val SLIDE_FS_GRANULAR = 1.5
        private const val OT_FS_COHESIVE = 2.0
        private const val SLIDE_FS_COHESIVE = 2.0
        private const val CRACK_WIDTH_LIMIT = 0.3

        // ECP 203-2025 6-5-2-2, Table 6-14 (printed pp.6-61/6-62), bending row - this page's
        // reading: 6-5 covers plate members and has no retaining-wall section (stated on the
        // result notes). Per vertical mesh, of the ACTUAL concrete area: 0.25% for fy 240;
        // 0.15% (fcu <= 30) / 0.18% (fcu >= 40) for fy >= 350, linear between; 240 < fy < 350
        // is not in the table, so the 240 row is used. The two vertical meshes must also total
        // >= 0.40% of Ac, so each mesh is floored at the larger of the row and 0.20% of Ac.
        fun minVerticalMeshRatio(fcu: Double, fy: Double): Double {
            val row = if (fy >= 350.0) {
                when {
                    fcu <= 30.0 -> 0.0015
                    fcu >= 40.0 -> 0.0018
                    else -> 0.0015 + (fcu - 30.0) / 10.0 * 0.0003
                }
            } else 0.0025
            return max(row, 0.0020)
        }

        // Horizontal (distribution) steel, ECP 203-2025 6-5-2-2-2 (printed p.6-62): 0.30% of the
        // actual Ac for fy 240, 0.25% for fy >= 350 (240 < fy < 350 not in the clause: 0.30% used).
        fun minHorizontalMeshRatio(fy: Double): Double = if (fy >= 350.0) 0.0025 else 0.0030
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
        val hSoil = if (zwt >= H) H else zwt
        val hWater = max(0.0, H - zwt)
        val gammaSub = gamma - 9.81

        // Lateral pressure with a water table: the dry-zone triangle over hSoil, then below the table
        // the soil keeps pushing - a rectangle from the dry-zone pressure (Ka*gamma*hSoil) plus a
        // triangle at the buoyant unit weight (Ka*gammaSub) - and the hydrostatic triangle. Every
        // component's resultant takes its own lever arm; nothing uses H/3 unless the wall is dry.
        val paSoilDry = 0.5 * Ka * gamma * hSoil.pow(2)          // acts at hWater + hSoil/3
        val paSoilSubRect = Ka * gamma * hSoil * hWater          // acts at hWater/2
        val paSoilSubTri = 0.5 * Ka * gammaSub * hWater.pow(2)   // acts at hWater/3
        val paWater = 0.5 * 9.81 * hWater.pow(2)                 // acts at hWater/3
        val paSurcharge = Ka * q * H  // Rankine rectangular surcharge diagram, at H/2
        val totalPa = paSoilDry + paSoilSubRect + paSoilSubTri + paWater + paSurcharge

        val momentOverturning = paSoilDry * (hWater + hSoil / 3.0) +
            paSoilSubRect * (hWater / 2.0) +
            (paSoilSubTri + paWater) * (hWater / 3.0) +
            paSurcharge * (H / 2.0)

        // Self-weight components (per meter run). Below the water table each part keeps its buoyant
        // unit weight (concrete 25 - 9.81, soil gamma - 9.81) - the same effective-stress convention
        // the lateral pressure and passive terms already use; the lever arms do not move.
        val gammaCSub = 25.0 - 9.81
        val stemSub = min(H, hWater)
        val baseSub = min(tFooting, hWater)
        val heelSoilSub = min(H - tFooting, max(0.0, hWater - tFooting))
        val stemWeight = 0.5 * (tBase + tTop) * (25.0 * (H - stemSub) + gammaCSub * stemSub)
        val baseWeight = B * (25.0 * (tFooting - baseSub) + gammaCSub * baseSub)
        val soilOnHeel = heel * (gamma * (H - tFooting - heelSoilSub) + gammaSub * heelSoilSub)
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

        // حدود معامل الأمان حسب نوع الردم (رملي 1.5 / طيني 2.0)
        val otLimit = if (input.isCohesiveBackfill) OT_FS_COHESIVE else OT_FS_GRANULAR
        val slideLimit = if (input.isCohesiveBackfill) SLIDE_FS_COHESIVE else SLIDE_FS_GRANULAR
        val soilLabel = if (input.isCohesiveBackfill) "ردم طيني" else "ردم رملي"

        // Bearing pressure - إذا e > B/6 توزيع مثلثي
        val eccentricity = (momentResisting - momentOverturning) / totalWeight
        val e = abs(B / 2.0 - eccentricity)
        val maxBearing: Double
        val minBearing: Double
        if (e <= B / 6.0) {
            maxBearing = totalWeight / B * (1 + 6 * e / B)
            minBearing = max(0.0, totalWeight / B * (1 - 6 * e / B))
        } else {
            // مثلثي: qmax = 2*W / (3*(B/2 - e)) ، qmin =0
            val y = (B / 2.0 - e).coerceAtLeast(0.01)
            maxBearing = 2.0 * totalWeight / (3.0 * y)
            minBearing = 0.0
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
        // Table 6-14 floor on the ACTUAL section area (b x stem base thickness), not b x d.
        val AsMin = minVerticalMeshRatio(fcu, fy) * b * (tBase * 1000)
        val AsReq = max(As, AsMin)

        val (numBars, barDia) = RetainingWallDesign.selectWallBars(AsReq)
        val AsProvided = numBars * PI * (barDia / 2.0).pow(2)
        // Horizontal (distribution) steel: 6-5-2-2-2 percentage of the ACTUAL area, with the
        // clause's bar limits: diameter >= max(0.25 x vertical bar, 8 mm) and
        // spacing <= min(15 x vertical bar, 200 mm).
        val distAsMin = minHorizontalMeshRatio(fy) * b * (tBase * 1000)
        val distMinBars = kotlin.math.ceil(1000.0 / min(15.0 * barDia, 200.0)).toInt()
        val distMinDia = max(8, (0.25 * barDia).toInt())
        val distBars = RetainingWallDesign.selectWallBars(distAsMin, minBars = distMinBars, minDia = distMinDia).let { "${it.first}\u03A6${it.second}" }

        // Shear check
        val qu = Vu * 1000 / (b * d)
        val qcu = 0.16 * sqrt(fcu / GAMMA_C)  // ECP 203-2025 Eq 4-29 (printed 4-19): concrete shear strength, no shear reinf
        val qcuLimit = 0.45 * sqrt(fcu / GAMMA_C)  // ECP 203
        val needStirrups = qu > qcu  // ECP 203: direct comparison

        // Bearing pressure at distance x from the toe edge, honoring both branches of the
        // diagram: the full-base trapezoid (e <= B/6) and the triangular case (e > B/6), where
        // pressure dies out at 3*(B/2 - e) from the toe and is zero beyond.
        fun bearingAt(x: Double): Double = if (e <= B / 6.0) {
            maxBearing + (minBearing - maxBearing) * x / B
        } else {
            val reach = 3.0 * (B / 2.0 - e).coerceAtLeast(0.01)
            if (x >= reach) 0.0 else maxBearing * (1.0 - x / reach)
        }

        // Upward bearing resultant over [x0, x0 + len] and its moment about x0, exact for both
        // branches (the segment is first clamped to the loaded length in the triangular case).
        // Returns (resultant kN/m, moment kNm/m).
        fun bearingResultant(x0: Double, len: Double): Pair<Double, Double> {
            if (len <= 0.0) return 0.0 to 0.0
            val loaded = if (e > B / 6.0) {
                val reach = 3.0 * (B / 2.0 - e).coerceAtLeast(0.01)
                min(len, max(0.0, reach - x0))
            } else len
            if (loaded <= 0.0) return 0.0 to 0.0
            val p0 = bearingAt(x0)
            val p1 = bearingAt(x0 + loaded)
            // Pressure varies linearly p0 -> p1 over the segment; moment taken about x0.
            return (p0 + p1) / 2.0 * loaded to (p0 * loaded * loaded / 6.0 + p1 * loaded * loaded / 3.0)
        }

        // Toe design - q_avg و Δq : M = (q_avg + Δq/3)*toe²/2 حيث q_avg=(max+min)/2, Δq=max-min
        // الضغط محسوب بأحمال الخدمة؛ يضرب عزم وقص الإصبع في 1.6 للتصميم:
        // ECP 203-2025 معادلة 3-3 (ص 3-3 مطبوع): ضغط الأرض الجانبي E بمعامل 1.6، والحمل الحي 1.6
        // (معادلة 3-1، ص 3-2)؛ الميت 1.4 أي أن 1.6 متحفظ لكل المركبات.
        // Net-moment sign decides the face: the upward bearing (kept on the page's established
        // trapezoid moment approximation) against the toe's own weight. Each direction is checked
        // with the RELIEVING side at service (1.0): factoring the relieving side would overstate
        // one case and understate the other. Upward governing = BOTTOM steel (the usual case).
        val qAvg = (maxBearing + minBearing) / 2.0
        val deltaQ = maxBearing - minBearing
        val toeSelf = tFooting * 25.0
        val toeUpMomentServ = max(0.0, (qAvg + deltaQ / 3.0) * toe * toe / 2.0)
        val toeMomentBottom = LOAD_FACTOR_LIVE * toeUpMomentServ - toeSelf * toe * toe / 2.0
        val toeMomentTop = LOAD_FACTOR_DEAD * toeSelf * toe * toe / 2.0 - toeUpMomentServ
        val toeSteelOnTop = toeMomentTop > toeMomentBottom
        val toeMomentU = max(0.0, max(toeMomentBottom, toeMomentTop))
        // One-way shear at d from the stem front face (ECP 203-2025 Eq 4-29 (printed 4-19),
        // concrete only): the actual bearing diagram over the remaining toe length, either direction.
        val toeD = (tFooting * 1000) - COVER_EARTH - 8.0
        val dToeM = toeD / 1000.0
        val toeShearSpan = max(0.0, toe - dToeM)
        val toeUpShearServ = bearingResultant(0.0, toeShearSpan).first
        val toeShear = max(0.0, max(
            LOAD_FACTOR_LIVE * toeUpShearServ - toeSelf * toeShearSpan,
            LOAD_FACTOR_DEAD * toeSelf * toeShearSpan - toeUpShearServ
        ))
        val toeQu = toeShear * 1000.0 / (b * toeD)
        val toeK = toeMomentU * 1e6 / (fcu * b * toeD * toeD)
        val toeZ = toeD * (0.5 + sqrt(max(0.0, 0.25 - toeK / 0.893)))
        val toeAs = toeMomentU * 1e6 / (fy / GAMMA_S * toeZ)
        // Table 6-14 floor on the actual footing area (b x base thickness), not b x d.
        val toeAsFinal = max(toeAs, minVerticalMeshRatio(fcu, fy) * b * (tFooting * 1000))
        val toeBars = RetainingWallDesign.selectWallBars(toeAsFinal)
        val toeRebarStr = "${toeBars.first}\u03A6${toeBars.second}"

        // Heel design
        // ECP 203-2025 Eq 3-3 (printed 3-3): 1.4.D + 1.6.L - the soil over the heel and the heel's
        // own weight are dead load and the surcharge is live load, so each part takes its own factor.
        // Net-moment sign decides the face: downward (soil + heel self-weight + surcharge) against
        // the upward bearing diagram under the heel, relieving side at service (1.0) as on the toe.
        // Downward governing = TOP steel (the usual heel case); upward = BOTTOM steel.
        val heelSoilLoad = (H - tFooting) * gamma
        val heelLoad = heelSoilLoad + q
        val heelSelf = tFooting * 25.0
        val heelDownFact = (heelSoilLoad + heelSelf) * LOAD_FACTOR_DEAD + q * LOAD_FACTOR_LIVE
        val heelDownServ = heelSoilLoad + heelSelf + q
        val heelUpMomentServ = bearingResultant(B - heel, heel).second
        val heelMomentTop = heelDownFact * heel * heel / 2.0 - heelUpMomentServ
        val heelMomentBottom = LOAD_FACTOR_LIVE * heelUpMomentServ - heelDownServ * heel * heel / 2.0
        val heelSteelOnTop = heelMomentTop >= heelMomentBottom
        val heelMoment = max(0.0, max(heelMomentTop, heelMomentBottom))
        // One-way shear at d from the stem back face (Eq 4-29, concrete only), either direction.
        val heelD = (tFooting * 1000) - COVER_EARTH - 8.0
        val dHeelM = heelD / 1000.0
        val heelShearSpan = max(0.0, heel - dHeelM)
        val heelUpShearServ = bearingResultant(B - heel, heelShearSpan).first
        val heelShear = max(0.0, max(
            heelDownFact * heelShearSpan - heelUpShearServ,
            LOAD_FACTOR_LIVE * heelUpShearServ - heelDownServ * heelShearSpan
        ))
        val heelQu = heelShear * 1000.0 / (b * heelD)
        val heelK = heelMoment * 1e6 / (fcu * b * heelD * heelD)
        val heelZ = heelD * (0.5 + sqrt(max(0.0, 0.25 - heelK / 0.893)))
        val heelAs = heelMoment * 1e6 / (fy / GAMMA_S * heelZ)
        // Table 6-14 floor on the actual footing area (b x base thickness), not b x d.
        val heelAsFinal = max(heelAs, minVerticalMeshRatio(fcu, fy) * b * (tFooting * 1000))
        val heelBars = RetainingWallDesign.selectWallBars(heelAsFinal)
        val heelRebarStr = "${heelBars.first}\u03A6${heelBars.second}"

        // Table 6-14 bar limits also cap the steel ratio at 4% of the actual section; the row
        // reports the largest of the three designed members.
        val toeAsProv = toeBars.first * PI * (toeBars.second / 2.0).pow(2)
        val heelAsProv = heelBars.first * PI * (heelBars.second / 2.0).pow(2)
        val stemRatio = AsProvided / (b * tBase * 1000)
        val toeRatio = toeAsProv / (b * tFooting * 1000)
        val heelRatio = heelAsProv / (b * tFooting * 1000)
        val maxRatio = max(stemRatio, max(toeRatio, heelRatio))
        val maxRatioMember = if (maxRatio == stemRatio) "stem" else if (maxRatio == toeRatio) "toe" else "heel"

        val checks = listOf(
            WallSafetyCheck("OT FS", overturningFS >= otLimit, overturningFS, otLimit,
                "Overturning: ${"%.2f".format(overturningFS)} >= $otLimit (${soilLabel}; geotechnical practice value, not a code value)"),
            WallSafetyCheck("Sliding FS", slidingFS >= slideLimit, slidingFS, slideLimit,
                "Sliding: ${"%.2f".format(slidingFS)} >= $slideLimit (${soilLabel}; geotechnical practice value, not a code value; includes halved passive = FS 2.0 on Rankine Pp)"),
            WallSafetyCheck("Bearing", bearingFS >= 1.0, maxBearing, input.soilBearingCapacity,
                "Max: ${"%.1f".format(maxBearing)} kN/m\u00B2 <= ${"%.1f".format(input.soilBearingCapacity)}"),
            WallSafetyCheck("Stem Flexure", AsProvided >= AsReq, AsProvided, AsReq,
                "As=${"%.0f".format(AsProvided)} >= Req=${"%.0f".format(AsReq)} mm\u00B2/m"),
            WallSafetyCheck("Shear", !needStirrups, qu, qcu,
                "qu=${"%.2f".format(qu)} <= qcu=${"%.2f".format(qcu)} N/mm\u00B2"),
            WallSafetyCheck("Toe One-Way Shear", toeQu <= qcu, toeQu, qcu,
                "qu=${"%.2f".format(toeQu)} <= qcu=${"%.2f".format(qcu)} N/mm\u00B2 at d from the stem face (ECP 203-2025 Eq 4-29 (printed 4-19))"),
            WallSafetyCheck("Heel One-Way Shear", heelQu <= qcu, heelQu, qcu,
                "qu=${"%.2f".format(heelQu)} <= qcu=${"%.2f".format(qcu)} N/mm\u00B2 at d from the stem face (ECP 203-2025 Eq 4-29 (printed 4-19))"),
            WallSafetyCheck("Max Steel Ratio", maxRatio <= 0.04, maxRatio * 100, 4.0,
                "rho=${"%.2f".format(maxRatio * 100)}% <= 4% of the actual area (Table 6-14 bar limits; $maxRatioMember)")
        )

        val isSafe = checks.all { it.isSafe }
        val notes = mutableListOf(
            // The page's basis, where the user reads the numbers: ECP 203-2025 covers the member
            // design checks only; the stability method itself is geotechnical practice, and the
            // code has no retaining-wall design method (the printed 2025 edition has no such section).
            "Method: an app method built on geotechnical practice with ECP 203-2025 member design checks. ECP 203-2025 has no retaining wall design method.",
            "\u03B3c=${GAMMA_C}, \u03B3s=${GAMMA_S} (ECP 203-2025 3-2-1-2, Eqs 3-15-a/b, printed p.3-5)",
            "Ka = ${"%.3f".format(Ka)} (Rankine)",
            "Cover = ${COVER_EARTH}mm (earth contact)",
            // The bending row is this page's reading: 6-5 covers plate members, no retaining-wall
            // section - the result must say so where the user reads it.
            "Min vertical steel: ECP 203-2025 6-5-2-2, Table 6-14 bending row (our reading - 6-5 covers plate members, no retaining-wall section): ${"%.2f".format(minVerticalMeshRatio(fcu, fy) * 100)}% of the actual concrete area per mesh, min bar 10 mm, spacing <= 250 mm, ratio <= 4%",
            "Table 6-14 needs the two vertical meshes to total >= 0.40% of Ac, so each mesh is floored at the larger of its row and 0.20% of Ac",
            "A paragraph beside the table reads 'not less than 0.50% of Ac(required)'; it does not reconcile with the table values and is unresolved - the table values above are the ones used",
            "Distribution (horizontal) steel: ECP 203-2025 6-5-2-2-2 (printed p.6-62): ${"%.2f".format(minHorizontalMeshRatio(fy) * 100)}% of the actual concrete area; bar >= max(0.25 x vertical bar, 8 mm), spacing <= min(15 x vertical bar, 200 mm)"
        )
        if (hWater > 0) notes.add("Water table at ${"%.1f".format(zwt)}m - hydrostatic pressure included; weights below it at buoyant unit weight")
        notes.add("Toe steel: ${if (toeSteelOnTop) "TOP" else "BOTTOM"} face (net moment ${if (toeSteelOnTop) "downward" else "upward bearing"} governs; relieving side at service load)")
        notes.add("Heel steel: ${if (heelSteelOnTop) "TOP" else "BOTTOM"} face (net moment ${if (heelSteelOnTop) "downward" else "upward bearing"} governs; relieving side at service load)")

        return RetainingWallResult(
            isSafe = isSafe, designCode = DesignCode.ECP,
            overturningFS = overturningFS, slidingFS = slidingFS, bearingFS = bearingFS,
            maxBearingPressure = maxBearing, minBearingPressure = minBearing,
            stemMoment = Mu, stemShear = Vu,
            stemMainRebar = RetainingWallDesign.formatRebar(numBars, barDia), stemMainRebarArea = AsProvided,
            stemDistributionRebar = distBars,
            toeMoment = toeMomentU, toeShear = toeShear, toeRebar = toeRebarStr,
            toeAs = toeAsFinal, toeAsFlexure = toeAs,
            heelMoment = heelMoment, heelShear = heelShear, heelRebar = heelRebarStr,
            heelAs = heelAsFinal, heelAsFlexure = heelAs,
            toeSteelFace = if (toeSteelOnTop) "TOP" else "BOTTOM",
            heelSteelFace = if (heelSteelOnTop) "TOP" else "BOTTOM",
            safetyChecks = checks, codeNotes = notes
        )
    }
}