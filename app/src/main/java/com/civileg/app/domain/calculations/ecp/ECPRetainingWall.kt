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
        // رملي: 1.5/1.5 - طيني (متماسك): 2.0/2.0
        // (قيم ممارسة جيوتقنية، ليست بند كود)
        private const val OT_FS_GRANULAR = 1.5
        private const val SLIDE_FS_GRANULAR = 1.5
        private const val OT_FS_COHESIVE = 2.0
        private const val SLIDE_FS_COHESIVE = 2.0
        private const val CRACK_WIDTH_LIMIT = 0.3

        /**
         * Horizontal bars that satisfy 6-5-2-2-2: not smaller than [minDiameter], spaced at most
         * [maxSpacing] (so at least ceil(1000 / maxSpacing) bars per metre), covering [requiredArea], and at
         * most 12 bars. The arrangement with the least steel that meets all four wins, which is why this is
         * not selectBars: selectBars takes the fewest bars, and 4 phi 18 at 250 mm is fewer bars than the
         * 200 mm spacing the clause allows.
         */
        fun selectDistributionBars(requiredArea: Double, minDiameter: Double, maxSpacing: Double): Pair<Int, Int> {
            val minCount = ceil(1000.0 / maxSpacing).toInt()
            var best: Pair<Int, Int>? = null
            var bestArea = Double.MAX_VALUE
            for (dia in intArrayOf(10, 12, 13, 16, 18, 20, 22, 25, 28, 32)) {
                if (dia < minDiameter) continue
                val perBar = PI * (dia / 2.0).pow(2)
                val count = max(minCount, ceil(requiredArea / perBar).toInt())
                if (count > 12) continue
                val provided = count * perBar
                if (provided < bestArea - 1e-9) {
                    bestArea = provided
                    best = Pair(count, dia)
                }
            }
            return best ?: RetainingWallDesign.selectBars(requiredArea)
        }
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

        val paSoil = 0.5 * Ka * gamma * hSoil.pow(2)
        val paWater = 0.5 * 9.81 * hWater.pow(2)
        val paSurcharge = Ka * q * H  // Rankine rectangular surcharge diagram, at H/2
        val totalPa = paSoil + paWater + paSurcharge
        val paHeight = H / 3.0
        val surchargeHeight = H / 2.0

        val momentOverturning = paSoil * paHeight + paWater * (hWater / 3.0 + hSoil) + paSurcharge * surchargeHeight

        // Self-weight components (per meter run)
        val stemWeight = 0.5 * (tBase + tTop) * H * 25.0
        val baseWeight = B * tFooting * 25.0
        val soilOnHeel = heel * (H - tFooting) * gamma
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
        // ECP minimum steel for the stem: the wall minima of 6-5-2-2 on the gross Ac, the conditional 30 per
        // cent term of 4-2-1-2-4-c item 1 taken from the steel this section requires, and the requirement itself
        // - the greatest governing (EcpWallMinSteel holds the rules and the sentence the page prints). The 0.26
        // sqrt(fcu)/fy form that stood here has no printed sentence behind it in the text and is gone.
        val stemMin = EcpWallMinSteel.stem(fcu, fy, b, d, tBase * 1000.0, As)
        val AsMin = stemMin.area
        val AsReq = max(As, AsMin)

        // 6-5-2-2-1 also caps the spacing of the wall's vertical bars at 250 mm, which is a floor on the count and
        // not on the area: four bars per metre whatever the required area works out to.
        val (numBars, barDia) = RetainingWallDesign.selectBars(
            AsReq, minBars = EcpWallMinSteel.minBarsPerMetre(EcpWallMinSteel.WALL_MAX_SPACING_MM)
        )
        val AsProvided = numBars * PI * (barDia / 2.0).pow(2)
        // ECP 203 6-5-2-2-2: the horizontal steel is 0.30% of the gross Ac for ordinary mild
        // steel and 0.25% for high-grade ribbed steel; the bar is not smaller than 0.25 x the vertical bar
        // diameter and not less than 8 mm; the spacing is not more than 15 x the vertical bar diameter or 200 mm.
        // The line that stood here applied the high-grade 0.25% to b x d, had no 0.30% branch at fy = 240, and
        // left the bar and spacing rules unchecked - which is how 4 phi 18 at 250 mm passed a 200 mm limit.
        val distAsMin = EcpWallMinSteel.horizontalRatio(fy) * b * (tBase * 1000.0)
        val distMinDia = EcpWallMinSteel.horizontalMinDiameter(barDia)
        val distMaxSpacing = EcpWallMinSteel.horizontalMaxSpacing(barDia)
        val (distNum, distDia) = selectDistributionBars(distAsMin, distMinDia, distMaxSpacing)
        val distSpacing = 1000.0 / distNum
        val distBars = "${distNum}\u03A6${distDia}"

        // Shear check
        val qu = Vu * 1000 / (b * d)
        val qcu = 0.16 * sqrt(fcu / GAMMA_C)  // ECP 203-2025 Eq 4-29 (printed 4-19): concrete shear strength, no shear reinf
        val qcuLimit = 0.45 * sqrt(fcu / GAMMA_C)  // ECP 203
        val needStirrups = qu > qcu  // ECP 203: direct comparison

        // Toe design - q_avg و Δq : M = (q_avg + Δq/3)*toe²/2 حيث q_avg=(max+min)/2, Δq=max-min
        // الضغط محسوب بأحمال الخدمة؛ يضرب عزم وقص الإصبع في 1.6 للتصميم:
        // ECP 203-2025 معادلة 3-3 (ص 3-3 مطبوع): ضغط الأرض الجانبي E بمعامل 1.6، والحمل الحي 1.6
        // (معادلة 3-1، ص 3-2)؛ الميت 1.4 أي أن 1.6 متحفظ لكل المركبات. سابقاً صُمم التسليح على
        // العزم غير المضروب بينما عُرض العزم مضروباً في 1.4 فقط.
        val qAvg = (maxBearing + minBearing) / 2.0
        val deltaQ = maxBearing - minBearing
        // Factored design toe moment/shear: 1.6 on the service bearing pressure (ECP 203-2025 Eq 3-3 lateral earth E at 1.6;
        // 1.4 dead, so 1.6 is conservative for every component). The reinforcement below is designed on the factored value.
        val toeMoment = LOAD_FACTOR_LIVE * max(0.0, (qAvg + deltaQ / 3.0) * toe * toe / 2.0)
        val toeMomentU = toeMoment
        val toeShear = LOAD_FACTOR_LIVE * max(0.0, (maxBearing + minBearing) / 2 * toe)
        val toeD = (tFooting * 1000) - COVER_EARTH - 8.0
        val toeK = toeMomentU * 1e6 / (fcu * b * toeD * toeD)
        val toeZ = toeD * (0.5 + sqrt(max(0.0, 0.25 - toeK / 0.893)))
        val toeAs = toeMomentU * 1e6 / (fy / GAMMA_S * toeZ)
        // ECP 6-7-1-1 item 2 for the foundation minimum, carried with the conditional 30 per cent term of
        // 4-2-1-2-4-c item 1 and with the steel the toe itself requires.
        val toeMin = EcpWallMinSteel.footing(fcu, fy, b, toeD, tFooting * 1000.0, toeAs, "Toe bottom")
        val toeAsFinal = max(toeAs, toeMin.area)
        // The strip is detailed to the slab spacing rule of 6-2-1-3-2 item 4, five bars per metre at most 200 mm
        // apart: the foundation clauses 6-7-1-1 and 6-7-2 state no maximum spacing of their own, so the area alone
        // would have printed one bar at 1000 mm.
        val toeBars = RetainingWallDesign.selectBars(
            toeAsFinal, minBars = EcpWallMinSteel.minBarsPerMetre(EcpWallMinSteel.SLAB_MAX_SPACING_MM)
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
        val heelMin = EcpWallMinSteel.footing(fcu, fy, b, heelD, tFooting * 1000.0, heelAs, "Heel top")
        val heelAsFinal = max(heelAs, heelMin.area)
        val heelBars = RetainingWallDesign.selectBars(
            heelAsFinal, minBars = EcpWallMinSteel.minBarsPerMetre(EcpWallMinSteel.SLAB_MAX_SPACING_MM)
        )
        val heelRebarStr = "${heelBars.first}\u03A6${heelBars.second}"

        val checks = listOf(
            WallSafetyCheck("OT FS", overturningFS >= otLimit, overturningFS, otLimit,
                "Overturning: ${"%.2f".format(overturningFS)} >= $otLimit (${soilLabel}; geotechnical practice value, not a code value)", direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Sliding FS", slidingFS >= slideLimit, slidingFS, slideLimit,
                "Sliding: ${"%.2f".format(slidingFS)} >= $slideLimit (${soilLabel}; geotechnical practice value, not a code value; includes halved passive = FS 2.0 on Rankine Pp)", direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Bearing", bearingFS >= 1.0, maxBearing, input.soilBearingCapacity,
                "Max: ${"%.1f".format(maxBearing)} kN/m\u00B2 <= ${"%.1f".format(input.soilBearingCapacity)}"),
            WallSafetyCheck("Stem Flexure", AsProvided >= AsReq, AsProvided, AsReq,
                "As=${"%.0f".format(AsProvided)} >= Req=${"%.0f".format(AsReq)} mm\u00B2/m", direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Stem Dist. Bar", distDia >= distMinDia, distDia.toDouble(), distMinDia,
                "Horizontal bar ${distDia} mm >= ${"%.0f".format(distMinDia)} mm (0.25 x the vertical ${barDia} mm, and not less than 8 mm; ECP 203 6-5-2-2-2)",
                direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Stem Dist. Spacing", distSpacing <= distMaxSpacing, distSpacing, distMaxSpacing,
                "Horizontal spacing ${"%.0f".format(distSpacing)} mm <= ${"%.0f".format(distMaxSpacing)} mm (15 x the vertical ${barDia} mm, capped at 200 mm; ECP 203 6-5-2-2-2)"),
            WallSafetyCheck("Shear", !needStirrups, qu, qcu,
                "qu=${"%.2f".format(qu)} <= qcu=${"%.2f".format(qcu)} N/mm\u00B2")
        )

        val isSafe = checks.all { it.isSafe }
        val notes = mutableListOf(
            "ECP 203: \u03B3c=${GAMMA_C}, \u03B3s=${GAMMA_S}",
            "Ka = ${"%.3f".format(Ka)} (Rankine)",
            "Cover = ${COVER_EARTH}mm (earth contact)"
        )
        // The minimum actually applied, element by element, with the clause that governed it. The old line here
        // printed "Min steel = 0.0013 (0.13%)" - the constant lower bound - while the minimum applied was the
        // 0.26 sqrt(fcu)/fy term, so the note stated a number the page did not use.
        notes.add(stemMin.statement)
        notes.add(toeMin.statement)
        notes.add(heelMin.statement)
        // The count per metre is limited by the printed spacing rules as well as by the area, and the sheet has to
        // say which rule the arrangement obeys: a reader who disagrees with applying the slab rule to the strip
        // can see exactly what to disagree with.
        notes.add(
            "Bar spacing: toe and heel main bars not more than 200 mm apart (6-2-1-3-2 item 4, applied to the " +
                "strip because 6-7-1-1 and 6-7-2 state no maximum spacing of their own); stem vertical bars not " +
                "more than 250 mm apart (6-5-2-2-1)."
        )
        if (hWater > 0) notes.add("Water table at ${"%.1f".format(zwt)}m - hydrostatic pressure included")
        notes.add(CodeReference.ECP.RW_LATERAL_EARTH)
        notes.add(CodeReference.ECP.RW_STABILITY)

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
            safetyChecks = checks, codeNotes = notes,
            minSteelStatements = listOf(stemMin.statement, toeMin.statement, heelMin.statement)
        )
    }
}