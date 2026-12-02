package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.entities.BracingPreliminary
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SteelSectionType
import com.civileg.app.domain.entities.area
import com.civileg.app.domain.entities.rx
import com.civileg.app.domain.entities.ry
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sqrt

/**
 * X-bracing of the side walls: geometry, quantities and the tension-only brace force from an
 * ENTERED lateral load. No capacity check: steel code text is not in the supplied references.
 */
object WarehouseBracing {

    fun compute(
        bayM: Double,
        eaveM: Double,
        numBays: Int,
        section: SteelSectionType?,
        bracedBaysInput: List<Int>?,
        lateralLoadPerPanelKn: Double?,
        code: DesignCode = DesignCode.ECP,
        fyMpa: Double? = null,
        fuMpa: Double? = null,
        netAreaMm2: Double? = null
    ): BracingPreliminary {
        if (section == null) return BracingPreliminary(issued = false, reason = "NOT ISSUED: no brace section entered (no source sizes the brace, so none is assumed)", numBays = numBays)
        val usedDefault = bracedBaysInput == null
        val braced = (bracedBaysInput ?: if (numBays <= 1) listOf(1) else listOf(1, numBays)).distinct().sorted()
        if (braced.isEmpty() || braced.any { it < 1 || it > numBays }) {
            return BracingPreliminary(issued = false, reason = "NOT ISSUED: braced bays must be between 1 and $numBays", numBays = numBays)
        }
        val lengthM = sqrt(bayM * bayM + eaveM * eaveM)
        val angleDeg = Math.toDegrees(atan2(eaveM, bayM))
        val area = section.area
        val weightKgM = area * 7.85e-3          // mm2 x 7.85e-3 = kg/m (7850 kg/m3)
        val perBraceKg = weightKgM * lengthM
        val count = braced.size * 2 * 2         // 2 side walls x 2 diagonals (X) per braced bay
        // Angles: the governing radius of gyration is about the PRINCIPAL minor axis, not the x or y axis the section model reports
        // (for L100x100x10: x-axis r = 30.8 mm but principal minor r = 19.7 mm, which matches the catalog 1.95 cm). Other shapes: min(rx, ry).
        val rMin = if (section is SteelSectionType.LSection) angleMinPrincipalR(section.legA, section.legB, section.thickness) else min(section.rx, section.ry)
        val slender = if (rMin > 0.0) lengthM * 1000.0 / rMin else null

        val lines = mutableListOf<String>()
        lines += "Brace length L = sqrt(bay^2 + eave^2) = sqrt(${f(bayM)}^2 + ${f(eaveM)}^2) = ${f(lengthM)} m"
        lines += "Angle to horizontal = atan(eave / bay) = atan(${f(eaveM)} / ${f(bayM)}) = ${f(angleDeg)} deg"
        lines += "Section ${section.sectionName}: A = ${f(area)} mm2, w = A x 7.85e-3 = ${f(weightKgM)} kg/m"
        lines += "Weight per diagonal = ${f(weightKgM)} x ${f(lengthM)} = ${f(perBraceKg)} kg; ${count} diagonals = ${f(perBraceKg * count)} kg"
        var slenderCheck: String? = null
        if (slender != null) {
            if (code == DesignCode.ECP) {
                // ECP 205 LRFD 2008 Table 2.3: tension members 300 (K = 1.0 for tension members, 2.2.1.1). The table also lists
                // "bracing systems and secondary compression members" at 200; these braces are tension-only, so the tension row is used.
                slenderCheck = if (slender <= 300.0) "PASS" else "FAIL"
                lines += "Slenderness L/r(min) = ${f(lengthM * 1000.0)} / ${f(rMin)} = ${f(slender)} vs 300 (ECP 205 LRFD 2008 Table 2.3, tension members) -> $slenderCheck (r from the section model's dimensions, unverified)"
            } else lines += "Slenderness L/r(min) = ${f(lengthM * 1000.0)} / ${f(rMin)} = ${f(slender)} (r from the section model's dimensions; no limit compared)"
        }

        var force: Double? = null
        var stress: Double? = null
        var tension: String? = null
        var util: Double? = null
        if (lateralLoadPerPanelKn != null && lateralLoadPerPanelKn > 0.0) {
            val cosT = cos(Math.toRadians(angleDeg))
            force = lateralLoadPerPanelKn / cosT
            stress = force * 1000.0 / area
            lines += "Tension-only, one diagonal active per braced panel: N = H / cos(angle) = ${f(lateralLoadPerPanelKn)} / ${f(cosT, 4)} = ${f(force)} kN (H entered per braced panel)"
            lines += "Axial stress N / A = ${f(force * 1000.0)} / ${f(area)} = ${f(stress)} MPa"
            if (code == DesignCode.ACI || code == DesignCode.ECP) {
                // ACI selection: AISC 360-10 Section D2, Specification (14th ed. Manual): phi 0.90 yield, 0.75 rupture.
                // ECP selection: ECP 205 LRFD 2008 Section 3.1.1, Eq. 3.1 and 3.2: phi 0.85 yield, 0.70 fracture.
                // LRFD only; N is taken as the entered factored load.
                val american = code == DesignCode.ACI
                val phiY = if (american) 0.90 else 0.85
                val phiU = if (american) 0.75 else 0.70
                val ref = if (american) "AISC 360-10 D2" else "ECP 205 LRFD 2008 3.1.1 (Eq. 3.1, 3.2)"
                val fy = fyMpa; val fu = fuMpa; val ae = netAreaMm2
                val missing = listOfNotNull(if (fy == null || fy <= 0.0) "Fy" else null, if (fu == null || fu <= 0.0) "Fu" else null, if (ae == null || ae <= 0.0) "net area Ae" else null)
                if (missing.isNotEmpty()) {
                    lines += "$ref tension check: not computed (enter ${missing.joinToString(", ")})"
                } else if (ae!! > area + 1e-9) {
                    lines += "$ref tension check: not computed (net area Ae ${f(ae)} mm2 exceeds the brace gross area Ag ${f(area)} mm2; Ae must be Ag or less)"
                } else {
                    val yieldKn = phiY * fy!! * area / 1000.0
                    val ruptureKn = phiU * fu!! * ae / 1000.0
                    val cap = min(yieldKn, ruptureKn)
                    util = force / cap
                    tension = if (util <= 1.0 + 1e-9) "PASS" else "FAIL"
                    lines += "$ref, LRFD: yielding phi Pn = ${f(phiY)} x Fy x Ag = ${f(phiY)} x ${f(fy)} x ${f(area)} / 1000 = ${f(yieldKn)} kN (D2-1)"
                    lines += "${if (american) "Rupture" else "Fracture"} phi Pn = ${f(phiU)} x Fu x Ae = ${f(phiU)} x ${f(fu)} x ${f(ae)} / 1000 = ${f(ruptureKn)} kN (D2-2); governing phi Pn = ${f(cap)} kN"
                    lines += "N / phi Pn = ${f(force)} / ${f(cap)} = ${f(util, 3)} -> $tension (tension member only; Ag from the section model, Ae and Fy, Fu as entered)"
                }
            } else {
<<<<<<< HEAD
                lines += "Brace capacity check: not computed for ${code.displayName} (no sourced steel code text)"
=======
                // No sourced steel code text for ${code.displayName}: no capacity is claimed here.
                // The closing line of this sheet records that brace capacity is outside its scope.
>>>>>>> origin/master
            }
        } else {
            lines += "Brace force: not computed (enter the lateral load H per braced panel, kN)"
        }
<<<<<<< HEAD
        lines += "not computed: wind derivation, base fixity, connections (bolts and block shear need bolt layout), frame stability, sway${if (code == DesignCode.ACI || code == DesignCode.ECP) "" else ", brace capacity/utilisation"}"
        // ISSUED only when every available code check ran AND passed. Selecting a section alone issues nothing.
        val notIssuedReasons = mutableListOf<String>()
        if (code != DesignCode.ACI && code != DesignCode.ECP) notIssuedReasons += "no sourced steel code text for ${code.displayName}, brace capacity cannot be checked"
        else {
            if (tension == null) notIssuedReasons += "tension check not run (enter H, Fy, Fu and net area Ae)" else if (tension != "PASS") notIssuedReasons += "tension check FAILS"
            if (code == DesignCode.ECP && slenderCheck != "PASS") notIssuedReasons += if (slenderCheck == null) "slenderness limit not computed" else "slenderness limit FAILS (ECP 205 Table 2.3)"
        }
        val verified = notIssuedReasons.isEmpty()
=======
        lines += "Outside this preliminary sheet: wind derivation, base fixity, connections (bolts and block shear need bolt layout), frame stability, sway${if (code == DesignCode.ACI || code == DesignCode.ECP) "" else ", brace capacity/utilisation"}"
>>>>>>> origin/master
        return BracingPreliminary(
            issued = verified, reason = if (verified) null else "NOT ISSUED: " + notIssuedReasons.joinToString("; ") + ". Geometry and statics shown for information only.", numBays = numBays, bracedBays = braced, usedDefaultBays = usedDefault,
            bayM = bayM, eaveM = eaveM, lengthM = lengthM, angleDeg = angleDeg, sectionName = section.sectionName,
            areaMm2 = area, weightKgM = weightKgM, weightPerBraceKg = perBraceKg, braceCount = count,
            totalWeightKg = perBraceKg * count, slenderness = slender,
            lateralLoadPerPanelKn = lateralLoadPerPanelKn, braceForceKn = force, stressMpa = stress, tensionCheck = tension, tensionUtilisation = util, slendernessCheck = slenderCheck, lines = lines
        )
    }

    /** Minor principal-axis radius of gyration (mm) of the two-rectangle angle model (leg a vertical, leg b horizontal, thickness t). */
    internal fun angleMinPrincipalR(a: Double, b: Double, t: Double): Double {
        val a1 = a * t; val a2 = (b - t) * t; val area = a1 + a2
        if (area <= 0.0) return 0.0
        val x1 = t / 2.0; val y1 = a / 2.0; val x2 = t + (b - t) / 2.0; val y2 = t / 2.0
        val xb = (a1 * x1 + a2 * x2) / area; val yb = (a1 * y1 + a2 * y2) / area
        val ix = t * a * a * a / 12.0 + a1 * (y1 - yb) * (y1 - yb) + (b - t) * t * t * t / 12.0 + a2 * (y2 - yb) * (y2 - yb)
        val iy = a * t * t * t / 12.0 + a1 * (x1 - xb) * (x1 - xb) + t * (b - t) * (b - t) * (b - t) / 12.0 + a2 * (x2 - xb) * (x2 - xb)
        val ixy = a1 * (x1 - xb) * (y1 - yb) + a2 * (x2 - xb) * (y2 - yb)
        val iMin = (ix + iy) / 2.0 - sqrt(((ix - iy) / 2.0) * ((ix - iy) / 2.0) + ixy * ixy)
        return sqrt(iMin / area)
    }

    private fun f(v: Double, d: Int = 2) = String.format(java.util.Locale.US, "%.${d}f", v)
}
