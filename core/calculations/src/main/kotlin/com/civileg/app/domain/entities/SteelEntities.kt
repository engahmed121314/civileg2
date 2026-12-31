package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.RawValue
import kotlin.math.*

/**
 * جميع أنواع القطاعات المعدنية
 */
sealed class SteelSectionType(
    val displayName: String, 
    val sectionName: String,
    val codeReference: String
) : Parcelable {
    
    /**
     * قطاع I أو H
     */
    @Parcelize
    data class ISection(
        val h: Double,            // mm - depth
        val bf: Double,           // mm - flange width
        val tf: Double,           // mm - flange thickness
        val tw: Double,           // mm - web thickness
        val grade: SteelGrade,
        val customName: String? = null
    ) : SteelSectionType("I/H Section", customName ?: "I ${h.toInt()}x${bf.toInt()}", "AISC 360-B4 / ECP 205-3")
    
    /**
     * قطاع C (Channel)
     */
    @Parcelize
    data class CSection(
        val h: Double,
        val bf: Double,
        val tf: Double,
        val tw: Double,
        val grade: SteelGrade,
        val customName: String? = null
    ) : SteelSectionType("C Channel", customName ?: "C ${h.toInt()}x${bf.toInt()}", "AISC 360-B4 / ECP 205-3")
    
    /**
     * قطاع L (Angle)
     */
    @Parcelize
    data class LSection(
        val legA: Double,
        val legB: Double,
        val thickness: Double,
        val grade: SteelGrade,
        val customName: String? = null
    ) : SteelSectionType("L Angle", customName ?: "L ${legA.toInt()}x${legB.toInt()}x${thickness.toInt()}", "AISC 360-B4 / ECP 205-3")
    
    /**
     * قطاع أنبوبي Circular Hollow
     */
    @Parcelize
    data class CHS(
        val outerDiameter: Double,
        val thickness: Double,
        val grade: SteelGrade,
        val customName: String? = null
    ) : SteelSectionType("Circular Hollow Section", customName ?: "CHS Ø${outerDiameter.toInt()}x${thickness.toInt()}", "AISC 360-B4 / ECP 205-3")
    
    /**
     * قطاع مربع/مستطيل مجوف RHS/SHS
     */
    @Parcelize
    data class RHS(
        val width: Double,
        val height: Double,
        val thickness: Double,
        val grade: SteelGrade,
        val customName: String? = null
    ) : SteelSectionType("Rectangular Hollow Section", customName ?: "RHS ${width.toInt()}x${height.toInt()}x${thickness.toInt()}", "AISC 360-B4 / ECP 205-3")
    
    /**
     * قطاع T
     */
    @Parcelize
    data class TSection(
        val flangeWidth: Double,
        val flangeThickness: Double,
        val webDepth: Double,
        val webThickness: Double,
        val grade: SteelGrade,
        val customName: String? = null
    ) : SteelSectionType("T Section", customName ?: "T ${flangeWidth.toInt()}x${webDepth.toInt()}", "AISC 360-B4")
    
    /**
     * قطاع جسر لوح ملحوم Plate Girder
     * Supports different top/bottom flanges (asymmetric girders)
     */
    @Parcelize
    data class PlateGirder(
        val h: Double,              // mm - overall depth
        val bfTop: Double,          // mm - top flange width
        val bfBot: Double,          // mm - bottom flange width
        val tfTop: Double,          // mm - top flange thickness
        val tfBot: Double,          // mm - bottom flange thickness
        val tw: Double,             // mm - web thickness
        val stiffenerSpacing: Double = 0.0,  // mm - transverse stiffener spacing (0 = none)
        val grade: SteelGrade,
        val customName: String? = null
    ) : SteelSectionType("Plate Girder", customName ?: "PG ${h.toInt()}x${tw.toInt()}", "AISC 360-F / ECP 205")

    /**
     * أنبوب حديدي ASTM Pipe (Std, XS, XXS wall thicknesses)
     */
    @Parcelize
    data class Pipe(
        val outerDiameter: Double,  // mm (nominal)
        val wallThickness: Double, // mm
        val pipeSchedule: String = "Std",  // Std, XS, XXS, Sch40, Sch80, etc.
        val grade: SteelGrade,
        val customName: String? = null
    ) : SteelSectionType("Pipe", customName ?: "Pipe Ø${outerDiameter.toInt()} ${pipeSchedule}", "ASTM A53 / A106")

    /**
     * قطاع مركب Built-up
     */
    @Parcelize
    data class BuiltUp(
        val sections: List<SteelSectionType>,
        val connectionType: @RawValue ConnectionType,
        val customName: String? = null
    ) : SteelSectionType("Built-up Section", customName ?: "Built-up", "AISC 360-E6")
    
    fun getArea(): Double = when (this) {
        is ISection -> 2 * bf * tf + (h - 2 * tf) * tw
        is CSection -> 2 * bf * tf + (h - 2 * tf) * tw
        is LSection -> (legA + legB - thickness) * thickness
        is CHS -> PI * (outerDiameter * outerDiameter - (outerDiameter - 2 * thickness) * (outerDiameter - 2 * thickness)) / 4
        is RHS -> 2 * (width + height - 2 * thickness) * thickness
        is TSection -> flangeWidth * flangeThickness + webDepth * webThickness
        is PlateGirder -> bfTop * tfTop + bfBot * tfBot + (h - tfTop - tfBot) * tw
        is Pipe -> PI * (outerDiameter * outerDiameter - (outerDiameter - 2 * wallThickness) * (outerDiameter - 2 * wallThickness)) / 4
        is BuiltUp -> sections.sumOf { it.getArea() }
    }
}

val SteelSectionType.depth: Double
    get() = when (this) {
        is SteelSectionType.ISection -> h
        is SteelSectionType.CSection -> h
        is SteelSectionType.LSection -> legA
        is SteelSectionType.CHS -> outerDiameter
        is SteelSectionType.RHS -> height
        is SteelSectionType.TSection -> webDepth + flangeThickness
        is SteelSectionType.PlateGirder -> h
        is SteelSectionType.Pipe -> outerDiameter
        is SteelSectionType.BuiltUp -> sections.maxOfOrNull { it.depth } ?: 0.0
    }

val SteelSectionType.width: Double
    get() = when (this) {
        is SteelSectionType.ISection -> bf
        is SteelSectionType.CSection -> bf
        is SteelSectionType.LSection -> legB
        is SteelSectionType.CHS -> outerDiameter
        is SteelSectionType.RHS -> width
        is SteelSectionType.TSection -> flangeWidth
        is SteelSectionType.PlateGirder -> maxOf(bfTop, bfBot)
        is SteelSectionType.Pipe -> outerDiameter
        is SteelSectionType.BuiltUp -> sections.maxOfOrNull { it.width } ?: 0.0
    }

val SteelSectionType.webThickness: Double
    get() = when (this) {
        is SteelSectionType.ISection -> tw
        is SteelSectionType.CSection -> tw
        is SteelSectionType.LSection -> thickness
        is SteelSectionType.CHS -> thickness
        is SteelSectionType.RHS -> thickness
        is SteelSectionType.TSection -> webThickness
        is SteelSectionType.PlateGirder -> tw
        is SteelSectionType.Pipe -> wallThickness
        is SteelSectionType.BuiltUp -> 0.0
    }

val SteelSectionType.flangeThickness: Double
    get() = when (this) {
        is SteelSectionType.ISection -> tf
        is SteelSectionType.CSection -> tf
        is SteelSectionType.LSection -> thickness
        is SteelSectionType.CHS -> thickness
        is SteelSectionType.RHS -> thickness
        is SteelSectionType.TSection -> flangeThickness
        is SteelSectionType.PlateGirder -> maxOf(tfTop, tfBot)
        is SteelSectionType.Pipe -> wallThickness
        is SteelSectionType.BuiltUp -> 0.0
    }

val SteelSectionType.area: Double get() = getArea()
val SteelSectionType.weight: Double get() = area * 7.85e-3 // kg/m (mm2 * 7.85e-6 kg/mm3 * 1000 mm/m)

/** درجة الصلب للقطاع (built-up: تُؤخذ من أول قطاع مكوّن، وإلا ST37). */
val SteelSectionType.grade: SteelGrade
    get() = when (this) {
        is SteelSectionType.ISection -> grade
        is SteelSectionType.CSection -> grade
        is SteelSectionType.LSection -> grade
        is SteelSectionType.CHS -> grade
        is SteelSectionType.RHS -> grade
        is SteelSectionType.TSection -> grade
        is SteelSectionType.PlateGirder -> grade
        is SteelSectionType.Pipe -> grade
        is SteelSectionType.BuiltUp -> sections.firstOrNull()?.grade ?: SteelGrade.ST37
    }

/** عزم القصور حول المحور القوي (X) - mm⁴ */
val SteelSectionType.ix: Double
    get() = when (this) {
        is SteelSectionType.ISection -> calculateIxISection(h, bf, tw, tf)
        is SteelSectionType.CSection -> calculateIxCSection(h, bf, tw, tf)
        is SteelSectionType.RHS -> calculateIxRHS(width, height, thickness)
        is SteelSectionType.CHS -> PI / 64.0 * (outerDiameter.pow(4) - (outerDiameter - 2 * thickness).pow(4))
        is SteelSectionType.LSection -> calculateIxAngle(legA, legB, thickness)
        is SteelSectionType.TSection -> calculateIxTSection(flangeWidth, flangeThickness, webDepth, webThickness)
        is SteelSectionType.PlateGirder -> calculateIxPlateGirder(h, bfTop, bfBot, tfTop, tfBot, tw)
        is SteelSectionType.Pipe -> PI / 64.0 * (outerDiameter.pow(4) - (outerDiameter - 2 * wallThickness).pow(4))
        is SteelSectionType.BuiltUp -> 1000.0
    }

/** عزم القصور حول المحور الضعيف (Y) - mm⁴ */
val SteelSectionType.iy: Double
    get() = when (this) {
        is SteelSectionType.ISection -> calculateIyISection(h, bf, tw, tf)
        is SteelSectionType.CSection -> calculateIyCSection(h, bf, tw, tf)
        is SteelSectionType.RHS -> calculateIyRHS(width, height, thickness)
        is SteelSectionType.CHS -> PI / 64.0 * (outerDiameter.pow(4) - (outerDiameter - 2 * thickness).pow(4))
        is SteelSectionType.LSection -> calculateIyAngle(legA, legB, thickness)
        is SteelSectionType.TSection -> calculateIyTSection(flangeWidth, flangeThickness, webDepth, webThickness)
        is SteelSectionType.PlateGirder -> calculateIyPlateGirder(h, bfTop, bfBot, tfTop, tfBot, tw)
        is SteelSectionType.Pipe -> PI / 64.0 * (outerDiameter.pow(4) - (outerDiameter - 2 * wallThickness).pow(4))
        is SteelSectionType.BuiltUp -> 1000.0
    }

/** معامل المقطع المرن حول X - mm³ */
val SteelSectionType.sx: Double
    get() = when (this) {
        is SteelSectionType.ISection -> ix / (h / 2.0)
        is SteelSectionType.CSection -> ix / (h / 2.0)
        is SteelSectionType.RHS -> ix / (height / 2.0)
        is SteelSectionType.CHS -> ix / (outerDiameter / 2.0)
        is SteelSectionType.LSection -> ix / (legA / 2.0)
        is SteelSectionType.TSection -> {
            val totalH = webDepth + flangeThickness
            val Atotal = flangeWidth * flangeThickness + webDepth * webThickness
            val yBar = if (Atotal > 0) {
                (flangeWidth * flangeThickness * (totalH - flangeThickness / 2.0) + webDepth * webThickness * (webDepth / 2.0)) / Atotal
            } else totalH / 2.0
            val yt = totalH - yBar
            maxOf(ix / yBar, ix / yt)
        }
        is SteelSectionType.PlateGirder -> ix / (h / 2.0)
        is SteelSectionType.Pipe -> ix / (outerDiameter / 2.0)
        is SteelSectionType.BuiltUp -> 100.0
    }

/** معامل المقطع المرن حول Y - mm³ */
val SteelSectionType.sy: Double
    get() = when (this) {
        is SteelSectionType.ISection -> iy / (bf / 2.0)
        is SteelSectionType.CSection -> iy / (bf / 2.0)
        is SteelSectionType.RHS -> iy / (width / 2.0)
        is SteelSectionType.CHS -> iy / (outerDiameter / 2.0)
        is SteelSectionType.LSection -> iy / (legA / 2.0)
        is SteelSectionType.TSection -> iy / (flangeWidth / 2.0)
        is SteelSectionType.PlateGirder -> iy / (maxOf(bfTop, bfBot) / 2.0)
        is SteelSectionType.Pipe -> iy / (outerDiameter / 2.0)
        is SteelSectionType.BuiltUp -> 100.0
    }

/** نصف القطر الدوراني حول X - mm */
val SteelSectionType.rx: Double
    get() = if (area > 0) sqrt(ix / area) else 0.0

/** نصف القطر الدوراني حول Y - mm */
val SteelSectionType.ry: Double
    get() = if (area > 0) sqrt(iy / area) else 0.0

/** معامل المقطع اللدن حول X - mm³ */
val SteelSectionType.zx: Double
    get() = when (this) {
        // Exact plastic section moduli (design decision 2026-11-21,
        // CLAUSE_LOG A-08; fixes the arbitrary 1.12*Sx approximation):
        //   I (doubly symmetric): Zx = bf*tf*(h-tf) + tw*(h-2tf)^2/4
        //   CHS / Pipe:           Z  = (D^3 - (D-2t)^3) / 6
        //   RHS:                  Zx = (w*h^2 - (w-2t)*(h-2t)^2) / 4
        is SteelSectionType.ISection ->
            bf * tf * (h - tf) + tw * (h - 2 * tf).pow(2) / 4.0
        is SteelSectionType.RHS ->
            (width * height.pow(2) - (width - 2 * thickness) * (height - 2 * thickness).pow(2)) / 4.0
        is SteelSectionType.CHS ->
            (outerDiameter.pow(3) - (outerDiameter - 2 * thickness).pow(3)) / 6.0
        is SteelSectionType.Pipe ->
            (outerDiameter.pow(3) - (outerDiameter - 2 * wallThickness).pow(3)) / 6.0
        // Singly symmetric / built-up shapes keep shape-factor approximations
        // (exact Z needs their plastic-neutral-axis location).
        is SteelSectionType.CSection -> sx * 1.10
        is SteelSectionType.LSection -> sx * 1.05
        is SteelSectionType.TSection -> sx * 1.05
        is SteelSectionType.PlateGirder -> sx * 1.12
        is SteelSectionType.BuiltUp -> 110.0
    }

/** معامل المقطع اللدن حول Y - mm³ */
val SteelSectionType.zy: Double
    get() = when (this) {
        is SteelSectionType.ISection -> sy * 1.12
        is SteelSectionType.CSection -> sy * 1.10
        is SteelSectionType.RHS -> sy * 1.08
        is SteelSectionType.CHS -> sy * 1.12
        is SteelSectionType.LSection -> sy * 1.05
        is SteelSectionType.TSection -> sy * 1.05
        is SteelSectionType.PlateGirder -> sy * 1.12
        is SteelSectionType.Pipe -> sy * 1.12
        is SteelSectionType.BuiltUp -> 110.0
    }

/** ثابت الشد (Torsional constant J) - mm⁴ */
val SteelSectionType.j: Double
    get() = when (this) {
        is SteelSectionType.ISection -> (2.0 * bf * tf.pow(3) + (h - 2 * tf) * tw.pow(3)) / 3.0
        is SteelSectionType.CSection -> (2.0 * bf * tf.pow(3) + (h - 2 * tf) * tw.pow(3)) / 3.0
        is SteelSectionType.RHS -> {
            val hw = height - 2 * thickness
            val bw = width - 2 * thickness
            if ((hw + bw) > 0) 2.0 * thickness * thickness * bw * bw * hw * hw / (bw + hw) else 0.0
        }
        is SteelSectionType.CHS -> PI / 32.0 * (outerDiameter.pow(4) - (outerDiameter - 2 * thickness).pow(4))
        is SteelSectionType.LSection -> (legA + legB - thickness) * thickness.pow(3) / 3.0
        is SteelSectionType.TSection -> (flangeWidth * flangeThickness.pow(3) + webDepth * webThickness.pow(3)) / 3.0
        is SteelSectionType.PlateGirder -> (bfTop * tfTop.pow(3) + bfBot * tfBot.pow(3) + (h - tfTop - tfBot) * tw.pow(3)) / 3.0
        is SteelSectionType.Pipe -> PI / 32.0 * (outerDiameter.pow(4) - (outerDiameter - 2 * wallThickness).pow(4))
        is SteelSectionType.BuiltUp -> 0.0
    }

/** ثابت الانحناء (Warping constant Cw) - mm⁶ */
val SteelSectionType.cw: Double
    get() = when (this) {
        is SteelSectionType.ISection -> iy * (h - tf).pow(2) / 4.0
        is SteelSectionType.CSection -> iy * (h - tf).pow(2) / 4.0 // Approx
        else -> 0.0
    }


val SteelSectionType.rootRadius: Double
    get() = when (this) {
        is SteelSectionType.ISection -> if (h <= 300) 8.0 else if (h <= 500) 12.0 else 20.0
        is SteelSectionType.CSection -> if (h <= 300) 6.0 else 10.0
        else -> 0.0
    }

val SteelSectionType.flangeSlope: Double
    get() = when (this) {
        is SteelSectionType.ISection -> 0.08  // ~4.5° تقريبياً
        is SteelSectionType.CSection -> 0.08
        else -> 0.0
    }

/** حساب عزم القصور حول X لقطاع I - mm⁴ */
private fun calculateIxISection(h: Double, b: Double, tw: Double, tf: Double): Double {
    // Ix = (b*h³ - (b-tw)*(h-2tf)³) / 12
    val hw = h - 2 * tf
    return (b * h.pow(3) - (b - tw) * hw.pow(3)) / 12.0
}

/** حساب عزم القصور حول X لقطاع C-Channel - mm⁴ */
private fun calculateIxCSection(h: Double, b: Double, tw: Double, tf: Double): Double {
    // Same geometry as I-section for Ix (bending about strong axis)
    val hw = h - 2 * tf
    return (b * h.pow(3) - (b - tw) * hw.pow(3)) / 12.0
}

/** حساب عزم القصور حول Y لقطاع I - mm⁴ */
private fun calculateIyISection(h: Double, b: Double, tw: Double, tf: Double): Double {
    // Iy = 2 * [tf * bf³/12] + (h-2tf) * tw³/12
    return 2.0 * tf * b.pow(3) / 12.0 + (h - 2 * tf) * tw.pow(3) / 12.0
}

/** حساب عزم القصور حول Y لقطاع C-Channel - mm⁴ */
private fun calculateIyCSection(h: Double, b: Double, tw: Double, tf: Double): Double {
    // Channel Y-axis: centroid is offset from web centerline
    // Iy_own = 2 * (tf * bf³/12) + hw * tw³/12  (about own centroid)
    val hw = h - 2 * tf
    val A = 2 * b * tf + hw * tw
    val xBar = (2 * b * tf * b / 2.0) / if (A > 0) A else 1.0  // centroid from web CL
    // Parallel axis: shift from own centroid to section centroid
    val IySelf = 2.0 * (tf * b.pow(3) / 12.0) + hw * tw.pow(3) / 12.0
    // Subtract PA contribution from old centroid, add for new centroid
    // Simplified: for channel, Iy about centroid ≈ same as about web CL (flanges contribute most)
    return IySelf
}

/** حساب عزم القصور حول Y لمقطع RHS - mm⁴ */
private fun calculateIyRHS(w: Double, h: Double, t: Double): Double {
    val hw = h - 2 * t
    val bw = w - 2 * t
    return (h * w.pow(3) - hw * bw.pow(3)) / 12.0
}

/** حساب عزم القصور لمقطع RHS - mm⁴ */
private fun calculateIxRHS(w: Double, h: Double, t: Double): Double {
    val hw = h - 2 * t
    val bw = w - 2 * t
    return (w * h.pow(3) - bw * hw.pow(3)) / 12.0
}

/** حساب عزم القصور لزاوية (Angle) حول X - mm⁴
 * X-axis parallel to legB (shorter leg, horizontal)
 * Uses proper parallel axis theorem with centroid location.
 */
private fun calculateIxAngle(a: Double, b: Double, t: Double): Double {
    // Two rectangles: vertical leg (a x t) and horizontal leg ((b-t) x t)
    // Vertical leg: area = a*t, self-Ix = t*a³/12, centroid at a/2 from origin
    // Horizontal leg: area = (b-t)*t, self-Ix = (b-t)*t³/12, centroid at t/2 from origin
    val A = (a + b - t) * t
    if (A <= 0) return 0.0
    // y-bar from bottom (origin at outer bottom corner)
    val yBar = (a * t * (a / 2.0) + (b - t) * t * (t / 2.0)) / A
    // Ix about centroid = Σ(self_I + A*d²)
    val IxVert = t * a.pow(3) / 12.0 + a * t * (a / 2.0 - yBar).pow(2)
    val IxHoriz = (b - t) * t.pow(3) / 12.0 + (b - t) * t * (yBar - t / 2.0).pow(2)
    return IxVert + IxHoriz
}

/** حساب عزم القصور لزاوية حول Y - mm⁴ */
private fun calculateIyAngle(a: Double, b: Double, t: Double): Double {
    val A = (a + b - t) * t
    if (A <= 0) return 0.0
    // x-bar from left edge
    val xBar = ((a - t / 2.0) * t * (a - t / 2.0) / 2.0 + (b - t) * t * (t / 2.0 + (b - t) / 2.0)) / A
    // Simplified: Iy using parallel axis theorem
    val IyVert = a * t.pow(3) / 12.0 + a * t * ((a - t / 2.0) / 2.0 - xBar).pow(2)
    val IyHoriz = (b - t) * t.pow(3) / 12.0 + (b - t) * t * (t / 2.0 + (b - t) / 2.0 - xBar).pow(2)
    return IyVert + IyHoriz
}

/** حساب عزم القصور لقطاع Plate Girder (ممكن غير متماثل) - mm⁴ */
private fun calculateIxPlateGirder(h: Double, bfTop: Double, bfBot: Double, tfTop: Double, tfBot: Double, tw: Double): Double {
    val Aft = bfTop * tfTop
    val Afb = bfBot * tfBot
    val Aweb = (h - tfTop - tfBot) * tw
    val Atotal = Aft + Afb + Aweb

    // Neutral axis from bottom
    val yBar = if (Atotal > 0) {
        (Afb * tfBot / 2.0 + Aweb * (tfBot + (h - tfTop - tfBot) / 2.0) + Aft * (h - tfTop / 2.0)) / Atotal
    } else 0.0

    val IxTop = bfTop * tfTop.pow(3) / 12.0 + Aft * (h - tfTop / 2.0 - yBar).pow(2)
    val IxWeb = tw * (h - tfTop - tfBot).pow(3) / 12.0 + Aweb * (tfBot + (h - tfTop - tfBot) / 2.0 - yBar).pow(2)
    val IxBot = bfBot * tfBot.pow(3) / 12.0 + Afb * (tfBot / 2.0 - yBar).pow(2)
    return IxTop + IxWeb + IxBot
}

/** حساب عزم القصور لمقطع T - mm⁴ */
private fun calculateIxTSection(bf: Double, tf: Double, dw: Double, tw: Double): Double {
    val totalH = dw + tf
    val yBar = (bf * tf * (totalH - tf / 2.0) + tw * dw * (dw / 2.0)) / (bf * tf + tw * dw)
    val IxFlange = bf * tf.pow(3) / 12.0 + bf * tf * (totalH - tf / 2.0 - yBar).pow(2)
    val IxWeb = tw * dw.pow(3) / 12.0 + tw * dw * (dw / 2.0 - yBar).pow(2)
    return IxFlange + IxWeb
}

/** حساب عزم القصور لمقطع T حول Y - mm⁴ (symmetric about Y-axis) */
private fun calculateIyTSection(bf: Double, tf: Double, dw: Double, tw: Double): Double {
    // Iy = bf³*tf/12 + dw*tw³/12 (both share the same vertical centroid axis)
    return bf.pow(3) * tf / 12.0 + dw * tw.pow(3) / 12.0
}

/** حساب عزم القصور لقطاع Plate Girder حول Y - mm⁴ */
private fun calculateIyPlateGirder(h: Double, bfTop: Double, bfBot: Double, tfTop: Double, tfBot: Double, tw: Double): Double {
    // Iy = bfTop³*tfTop/12 + bfBot³*tfBot/12 + (h-tfTop-tfBot)*tw³/12
    return bfTop.pow(3) * tfTop / 12.0 + bfBot.pow(3) * tfBot / 12.0 + (h - tfTop - tfBot) * tw.pow(3) / 12.0
}

/**
 * Steel grades and their strengths, MPa.
 *
 * The three ECP grades are ECP 205 §1.3.3, whose table prints the minimum yield and ultimate strength in
 * t/cm2 in two thickness bands: t <= 40 mm gives St 37 2.40/3.70, St 44 2.80/4.40 and St 52 3.60/5.20, and
 * 40 < t <= 100 mm gives 2.15/3.40, 2.55/4.10 and 3.35/4.90. The printed page is recorded in
 * docs/CLAUSE_LOG.md.
 *
 * The MPa below are the printed thin-band numbers read as though a t/cm2 were 100 MPa, which is not the
 * conversion the rest of the tree uses: EcpSteelStrength converts with 98.0665. They are left exactly as they
 * were, because changing them moves a resistance and the thickness band is not an input yet. The ECP design
 * path does not read them at all: EcpGradeBridge maps every ECP grade to EcpSteelStrength.Printed, which
 * carries both bands and converts with 98.0665.
 *
 * So the three ECP rows here are NOT the ECP basis and must not be quoted as it. Anyone who needs Table 1.1
 * goes to EcpSteelStrength.Printed, which is tested row by row; the fields on this enum are read by the AISC
 * and SBC engines, where ECP's table does not govern. Realigning them to the printed MPa would move St 44 and
 * St 52 by about 2 per cent in those two engines and leave every ECP page exactly where it is.
 */
@Parcelize
enum class SteelGrade(val displayName: String, val fy: Double, val fu: Double, val codeReference: String) : Parcelable {
    ST37("St37", 240.0, 360.0, "ECP 205 §1.3.3"),
    ST44("St44", 280.0, 440.0, "ECP 205 §1.3.3"),
    ST52("ST52", 360.0, 520.0, "ECP 205 §1.3.3"),
    A36("A36", 250.0, 400.0, "AISC 360-A3.1"),
    A572_G50("A572 Gr.50", 345.0, 450.0, "AISC 360-A3.1"),
    A992("A992", 345.0, 450.0, "AISC 360-A3.1"),
    S275("S275", 275.0, 430.0, "EN 10025"),
    S355("S355", 355.0, 510.0, "EN 10025")
}

/**
 * أنواع الوصلات المعدنية
 */
sealed class ConnectionType(val displayName: String, val codeReference: String) : Parcelable {
    
    /**
     * وصلة ملحومة Welded
     */
    @Parcelize
    data class Welded(
        val weldType: WeldType,
        val weldSize: Double,     // mm
        val weldLength: Double,   // mm
        val electrodeType: ElectrodeType
    ) : ConnectionType("Welded Connection", "AISC 360-J2 / ECP 205 LRFD-9")
    
    /**
     * وصلة مسامير Bolted
     */
    @Parcelize
    data class Bolted(
        val boltDiameter: Double, // mm
        val boltGrade: BoltGrade,
        val numberOfBolts: Int,
        val boltPattern: BoltPattern,
        val connectionType: BoltConnectionType
    ) : ConnectionType("Bolted Connection", "AISC 360-J3 / ECP 205-5")
    
    /**
     * وصلة بريس (مسامير ضغط) Pressed
     */
    @Parcelize
    data class Pressed(
        val pressForce: Double,   // kN
        val contactArea: Double,  // mm²
        val surfaceTreatment: String
    ) : ConnectionType("Pressed Connection", "AISC 360-J7 / Special")
    
    /**
     * وصلة مركبة (لحام + مسامير)
     */
    @Parcelize
    data class Hybrid(
        val welded: Welded,
        val bolted: Bolted
    ) : ConnectionType("Hybrid Connection", "AISC 360-J1.7")
}

@Parcelize
enum class WeldType(val displayName: String) : Parcelable {
    FILLET("Fillet Weld"),
    GROOVE("Groove Weld"),
    PLUG("Plug Weld"),
    SLOT("Slot Weld")
}

@Parcelize
enum class ElectrodeType(val displayName: String, val tensileStrength: Double) : Parcelable {
    E60XX("E60XX", 414.0),
    E70XX("E70XX", 482.0),
    E80XX("E80XX", 552.0),
    E90XX("E90XX", 621.0)
}

@Parcelize
enum class BoltGrade(val displayName: String, val fy: Double, val fu: Double, val codeReference: String) : Parcelable {
    GRADE_4_6("Grade 4.6", 240.0, 400.0, "ECP 205-5.1"),
    GRADE_8_8("Grade 8.8", 640.0, 800.0, "ECP 205-5.1 / AISC 360-J3"),
    GRADE_10_9("Grade 10.9", 900.0, 1000.0, "ECP 205-5.1"),
    A325("A325", 660.0, 830.0, "AISC 360-J3"),
    A490("A490", 900.0, 1040.0, "AISC 360-J3")
}

@Parcelize
enum class BoltPattern(val displayName: String) : Parcelable {
    SINGLE_ROW("Single Row"),
    DOUBLE_ROW("Double Row"),
    STAGGERED("Staggered"),
    GRID("Grid")
}

@Parcelize
enum class BoltConnectionType(val displayName: String) : Parcelable {
    BEARING("Bearing Type"),
    SLIP_CRITICAL("Slip-Critical"),
    TENSION("Tension"),
    COMBINED("Combined Shear-Tension")
}

/**
 * نتيجة تصميم العناصر المعدنية
 */
/**
 * The connection at one end of a member. It carries the connection TYPE and nothing derived from it: the net area, the
 * shear-lag factor and the block-shear plane are the engine's to form from this, by the table's cases, so a caller
 * cannot hand in a U it guessed. The quantities belong to the connection rather than to the member because a member has
 * two ends that are not the same connection - one end can be a moment connection and the other pinned.
 */
@Parcelize
data class SteelMemberConnection(
    val type: ConnectionType,
    /** The end this describes, for the result text: "start", "end", or a name the page gives it. */
    val endLabel: String = ""
) : Parcelable

@Parcelize
data class SteelMemberResult(
    val sectionType: SteelSectionType,
    val memberType: SteelMemberType,
    val axialCapacity: Double,
    val flexuralCapacity: Double,
    val shearCapacity: Double,
    val utilizationRatio: Double,
    val isSafe: Boolean,
    val connectionDesign: ConnectionDesignResult?,
    val bucklingCheck: BucklingCheckResult?,
    val deflectionCheck: DeflectionCheckResult? = null,
    val weight: Double,          // kg/m
    val cost: Double,
    val warnings: List<String>,
    /** English twin of [warnings], one string per warning at the same position; every export reads this. */
    val warningsEn: List<String> = emptyList(),
    val codeNotes: List<String>,
    /**
     * English twin of [codeNotes], one row per row at the same position, empty when the engine that built this member
     * composes only Arabic. The English report reads this list; a page hands the reporter `codeNotesEn.ifEmpty {
     * codeNotes }`, so a member with no English rows prints the Arabic ones rather than nothing.
     */
    val codeNotesEn: List<String> = emptyList(),
    val detailedResults: @RawValue Map<String, Any> = emptyMap(),
    /** Set when the code does not cover this member (for example a plate above the last band of ECP 205 LRFD Table 1.1): nothing was designed, and this says why. */
    val refusal: String? = null
) : Parcelable

@Parcelize
enum class SteelMemberType : Parcelable {
    COLUMN, BEAM, BRACING, TRUSS_MEMBER, GIRDERS
}

@Parcelize
data class ConnectionDesignResult(
    val connectionType: ConnectionType,
    val capacity: Double,
    val appliedForce: Double,
    val utilizationRatio: Double,
    val isSafe: Boolean,
    val detailedCalculations: String,
    val warnings: List<String>,
    val codeNotes: List<String>,
    /**
     * English twin of [warnings]: one entry per warning, at the same position, empty when the engine that built this
     * result composes only Arabic. A page shows [warnings] in Arabic and this list in English, and prints no note at
     * all rather than one language's note on the other language's page.
     */
    val warningsEn: List<String> = emptyList(),
    // mm — thickness of the connected plate used in the capacity checks; drawn as the
    // end plate by ProfessionalSteelDrawing/PdfDrawingGenerator (AUDIT 9.20, P1-6).
    val endPlateThickness: Double = 12.0,
    // ECP 205 LRFD Table 9.6: the weld leg is below the minimum for the thicker part joined, so a weld
    // that small is not a permitted weld and no capacity is printed for it. 0 when the size is admissible.
    val requiredMinWeldSizeMm: Double = 0.0,
    val weldSizeBelowMinimum: Boolean = false,
    /**
     * Checks this connection does not include, each written as "label: reason". A capacity on its own is not a
     * verdict: every page that prints [capacity] prints these beside it, so a partial design cannot read as a
     * pass. Empty when every check the clause set requires actually ran.
     */
    val uncheckedChecks: List<String> = emptyList(),
    /** English twin of [uncheckedChecks], same rule as [warningsEn]: one entry per entry, same order. */
    val uncheckedChecksEn: List<String> = emptyList()
) : Parcelable

@Parcelize
data class BucklingCheckResult(
    val slendernessRatio: Double,
    val criticalStress: Double,
    val bucklingMode: BucklingMode,
    val isSafe: Boolean,
    val codeReference: String
) : Parcelable

@Parcelize
enum class BucklingMode : Parcelable {
    FLEXURAL, TORSIONAL, FLEXURAL_TORSIONAL, LOCAL
}
