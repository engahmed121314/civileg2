package com.civileg.app.domain.calculations.compositebeam

import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

enum class CompositeDesignCode(val code: String, val label: String) {
    ECP("ECP 203", "Egyptian Code ECP 203"),
    ACI("ACI 318", "American Concrete Institute ACI 318"),
    SBC("SBC 304", "Saudi Building Code SBC 304")
}

/** This page's code enum, as the app's design code, so the gravity pair can come from the one object that holds it. */
private fun designCodeOf(code: CompositeDesignCode): DesignCode = when (code) {
    CompositeDesignCode.ECP -> DesignCode.ECP
    CompositeDesignCode.ACI -> DesignCode.ACI
    CompositeDesignCode.SBC -> DesignCode.SBC
}

data class CompositeBeamInput(
    val code: CompositeDesignCode,
    val spanM: Double,
    val beamSpacingM: Double,
    val slabThicknessMm: Double,
    val steelBeamDepthMm: Double,
    val steelBeamAreaMm2: Double,
    val steelBeamInertiaMm4: Double,
    val steelYieldStrengthMPa: Double,
    val concreteStrengthMPa: Double,
    val steelFlangeWidthMm: Double = 200.0,
    val shearStudDiameterMm: Double = 19.0,
    val shearStudHeightMm: Double = 100.0,
    val shearStudUltimateStrengthMPa: Double = 450.0,
    val studsPerRow: Int = 1,
    val liveLoadKPa: Double = 5.0,
    val superimposedDeadLoadKPa: Double = 2.0,
    val steelSelfWeightKNPerM: Double = 0.0,
    val partialShearConnectionRatio: Double = 1.0,
    val deflectionLimitRatio: Double = 360.0,
    val steelModulusMPa: Double = 210_000.0,
    val concreteModulusMPa: Double? = null,
    val providedStuds: Int? = null,
    /**
     * Flange and web thickness of the steel section. Left null, both are derived from the section's own area, depth,
     * flange width and inertia, which assumes a doubly symmetric I with no fillets. A rolled profile, or any shape
     * whose fillets make that assumption a few per cent out, enters them on the form and the result says they were
     * entered rather than derived.
     */
    val steelFlangeThicknessMm: Double? = null,
    val steelWebThicknessMm: Double? = null
) {
    init {
        require(spanM > 0.0) { "Span must be positive" }
        require(beamSpacingM > 0.0) { "Beam spacing must be positive" }
        require(slabThicknessMm > 0.0) { "Slab thickness must be positive" }
        require(steelBeamDepthMm > 0.0) { "Steel beam depth must be positive" }
        require(steelBeamAreaMm2 > 0.0) { "Steel beam area must be positive" }
        require(steelBeamInertiaMm4 > 0.0) { "Steel beam inertia must be positive" }
        require(steelYieldStrengthMPa > 0.0) { "Steel yield strength must be positive" }
        require(concreteStrengthMPa > 0.0) { "Concrete strength must be positive" }
        require(steelFlangeWidthMm > 0.0) { "Steel flange width must be positive" }
        require(shearStudDiameterMm > 0.0) { "Shear stud diameter must be positive" }
        require(shearStudHeightMm > 0.0) { "Shear stud height must be positive" }
        require(shearStudUltimateStrengthMPa > 0.0) { "Shear stud ultimate strength must be positive" }
        require(studsPerRow >= 1) { "At least one stud per row is required" }
        require(liveLoadKPa >= 0.0) { "Live load cannot be negative" }
        require(superimposedDeadLoadKPa >= 0.0) { "Superimposed dead load cannot be negative" }
        require(steelSelfWeightKNPerM >= 0.0) { "Steel self weight cannot be negative" }
        require(partialShearConnectionRatio in 0.4..1.0) {
            "Partial shear connection ratio must be between 0.4 and 1.0"
        }
        require(deflectionLimitRatio > 0.0) { "Deflection limit ratio must be positive" }
        require(steelModulusMPa > 0.0) { "Steel modulus must be positive" }
        require(concreteModulusMPa == null || concreteModulusMPa > 0.0) {
            "Concrete modulus must be positive"
        }
        require(providedStuds == null || providedStuds >= 0) { "Provided studs cannot be negative" }
        require(steelFlangeThicknessMm == null || steelFlangeThicknessMm > 0.0) { "Flange thickness must be positive" }
        require(steelWebThicknessMm == null || steelWebThicknessMm > 0.0) { "Web thickness must be positive" }
    }
}

data class CompositeBeamDesignResult(
    val effectiveWidthMm: Double,
    val concreteDesignStrengthMPa: Double,
    val beta1: Double,
    val steelTensionForceKN: Double,
    val concreteCompressionForceKN: Double,
    val fullShearConnectionForceKN: Double,
    val designShearConnectionForceKN: Double,
    val compressionBlockDepthMm: Double,
    /** The steel section's own plastic moment Fy Zx, the floor a partially connected beam cannot fall below. */
    val steelPlasticMomentKNm: Double,
    val flangeThicknessMm: Double,
    val webThicknessMm: Double,
    /** Which of the two ways the flange and web thicknesses came: derived from the section, or entered on the form. */
    val sectionThicknessNote: String,
    val nominalFlexuralCapacityKNm: Double,
    val flexuralCapacityKNm: Double,
    val designMomentKNm: Double,
    val momentUtilization: Double,
    val flexureOk: Boolean,
    val shearStudCapacityKN: Double,
    val requiredStuds: Int,
    val requiredStudRows: Int,
    val providedStuds: Int,
    val shearConnectionOk: Boolean,
    val concreteModulusMPa: Double,
    val modularRatio: Double,
    val transformedInertiaMm4: Double,
    val serviceLoadKNPerM: Double,
    val deflectionMm: Double,
    val deflectionLimitMm: Double,
    val deflectionOk: Boolean,
    val warnings: List<String>,
    val notes: List<String>
)

object CompositeBeamDesign {

    const val CONCRETE_UNIT_WEIGHT_KN_M3 = 24.0

    fun effectiveWidthMm(input: CompositeBeamInput): Double {
        val spanLimitMm = input.spanM * 1000.0 / 4.0
        val spacingMm = input.beamSpacingM * 1000.0
        val slabLimitMm = when (input.code) {
            CompositeDesignCode.ECP -> input.steelFlangeWidthMm + 12.0 * input.slabThicknessMm
            CompositeDesignCode.ACI, CompositeDesignCode.SBC ->
                input.steelFlangeWidthMm + 16.0 * input.slabThicknessMm
        }
        return minOf(spanLimitMm, spacingMm, slabLimitMm)
    }

    fun concreteDesignStrengthMPa(input: CompositeBeamInput): Double = when (input.code) {
        CompositeDesignCode.ECP -> 0.67 * input.concreteStrengthMPa / 1.5
        CompositeDesignCode.ACI, CompositeDesignCode.SBC -> 0.85 * input.concreteStrengthMPa
    }

    fun beta1(input: CompositeBeamInput): Double = when (input.code) {
        CompositeDesignCode.ECP -> {
            if (input.concreteStrengthMPa <= 30.0) {
                0.80
            } else {
                (0.80 - (input.concreteStrengthMPa - 30.0) / 70.0).coerceAtLeast(0.65)
            }
        }
        CompositeDesignCode.ACI, CompositeDesignCode.SBC -> {
            if (input.concreteStrengthMPa <= 28.0) {
                0.85
            } else {
                (0.85 - (input.concreteStrengthMPa - 28.0) * 0.05 / 7.0).coerceAtLeast(0.65)
            }
        }
    }

    fun flexuralResistanceFactor(code: CompositeDesignCode): Double = when (code) {
        CompositeDesignCode.ECP -> 0.85
        CompositeDesignCode.ACI, CompositeDesignCode.SBC -> 0.90
    }

    /** Flange and web thickness, and where they came from. */
    data class Thicknesses(val flangeMm: Double, val webMm: Double, val derived: Boolean, val note: String)

    /**
     * The two thicknesses the plastic stress distribution needs to place the plastic neutral axis and to take moments
     * about it. The page collects the section's area, depth, flange width and inertia, so they are derived from those
     * four properties unless the form carries them.
     *
     * The derivation fits a doubly symmetric I with no fillets to the section: the web follows from the area, and the
     * flange thickness is the one whose shape reproduces the section's inertia most closely. The area is reproduced
     * exactly, so As Fy - the force the whole plastic distribution is built on - is the section's own; the inertia is
     * reproduced to whatever the shape allows, and the note says how closely. A rolled profile carries fillets that add
     * area without adding their share of inertia, so on real table data the fit is a few per cent out and the two
     * advanced fields exist to replace it with the section's own values. A plausible-but-wrong thickness is exactly the
     * failure this row is about, so the note never hides where the numbers came from.
     */
    fun sectionThicknesses(input: CompositeBeamInput): Thicknesses? {
        val d = input.steelBeamDepthMm
        val bf = input.steelFlangeWidthMm
        val area = input.steelBeamAreaMm2
        val inertia = input.steelBeamInertiaMm4
        val tfGiven = input.steelFlangeThicknessMm ?: 0.0
        val twGiven = input.steelWebThicknessMm ?: 0.0
        if (tfGiven > 0.0 && twGiven > 0.0) {
            return Thicknesses(tfGiven, twGiven, derived = false,
                note = "Flange thickness ${"%.1f".format(tfGiven)} mm and web thickness ${"%.1f".format(twGiven)} mm " +
                    "were entered for this section, not derived from its area, depth, flange width and inertia.")
        }
        if (tfGiven > 0.0) {
            val tw = (area - 2.0 * bf * tfGiven) / (d - 2.0 * tfGiven)
            if (tw > 0.0) {
                return Thicknesses(tfGiven, tw, derived = true,
                    note = "Flange thickness ${"%.1f".format(tfGiven)} mm was entered; the web thickness " +
                        "${"%.1f".format(tw)} mm follows from the section's area and depth.")
            }
        }
        if (twGiven > 0.0 && twGiven != bf) {
            val tf = (area - twGiven * d) / (2.0 * (bf - twGiven))
            if (tf > 0.0 && tf < d / 2.0) {
                return Thicknesses(tf, twGiven, derived = true,
                    note = "Web thickness ${"%.1f".format(twGiven)} mm was entered; the flange thickness " +
                        "${"%.1f".format(tf)} mm follows from the section's area and depth.")
            }
        }
        val tf = fitFlangeMm(d, bf, area, inertia) ?: return null
        val tw = (area - 2.0 * bf * tf) / (d - 2.0 * tf)
        if (!(tw > 0.0) || tw >= bf || tf >= d / 2.0) return null
        val h = d - 2.0 * tf
        val fittedInertia = (bf * d * d * d - (bf - tw) * h * h * h) / 12.0
        val errorPercent = if (inertia > 0.0) kotlin.math.abs(fittedInertia - inertia) / inertia * 100.0 else 0.0
        return Thicknesses(tf, tw, derived = true,
            note = "Flange thickness ${"%.1f".format(tf)} mm and web thickness ${"%.1f".format(tw)} mm were derived " +
                "from this section's own area, depth, flange width and inertia, fitting a doubly symmetric I with no " +
                "fillets: the derived shape reproduces the area exactly and the inertia to within " +
                "${"%.1f".format(errorPercent)} per cent. A rolled profile's fillets are not in that shape, so enter " +
                "both thicknesses on the form to use the section's own values.")
    }

    /**
     * Flange thickness of the fillet-free doubly symmetric I whose area and depth are the section's and whose inertia
     * is as close to it as the shape allows. The web follows from the area at every trial thickness, so the only
     * unknown is the flange; the inertia of that family rises and then falls with the flange thickness, so the closest
     * fit is found by sampling the range and then narrowing around the best sample.
     */
    private fun fitFlangeMm(d: Double, bf: Double, area: Double, inertia: Double): Double? {
        val hi = minOf(d / 2.0, area / (2.0 * bf)) - 1e-6
        // A flange thinner than 1 mm is not a section this app places, so the search stops there. That is an app floor,
        // not a code value, and it only bites when the four properties do not describe an I-section at all - the note
        // then reports how far the fitted shape is from the section's inertia.
        val lo = 1.0
        if (hi <= lo) return null
        fun residual(tf: Double): Double {
            val h = d - 2.0 * tf
            val tw = (area - 2.0 * bf * tf) / (d - 2.0 * tf)
            return kotlin.math.abs((bf * d * d * d - (bf - tw) * h * h * h) / 12.0 - inertia)
        }
        val steps = 2000
        var best = lo
        var bestResidual = residual(lo)
        for (i in 0..steps) {
            val tf = lo + (hi - lo) * i / steps
            val r = residual(tf)
            if (r < bestResidual) {
                bestResidual = r
                best = tf
            }
        }
        var a = maxOf(lo, best - (hi - lo) / steps)
        var b = minOf(hi, best + (hi - lo) / steps)
        repeat(200) {
            val m1 = a + (b - a) / 3.0
            val m2 = b - (b - a) / 3.0
            if (residual(m1) < residual(m2)) b = m2 else a = m1
        }
        return (a + b) / 2.0
    }

    /** First moment of a horizontal strip of the steel section about the top of the steel, mm3. */
    private fun stripFirstMoment(widthMm: Double, fromMm: Double, toMm: Double): Double =
        if (toMm <= fromMm) 0.0 else widthMm * (toMm - fromMm) * (fromMm + toMm) / 2.0

    /**
     * Nominal positive moment from the plastic stress distribution on the composite section, AISC 360-16 I3.2a.
     *
     * The slab carries the connection force C between the point of maximum moment and the point of zero moment, the
     * smaller of As Fy, 0.85 fc' Ac and the sum of the stud strengths (Commentary Eqs C-I3-6 to C-I3-8), over a block
     * depth C/(0.85 fc' b) (Eq C-I3-9); the moment is taken about the plastic neutral axis (Eq C-I3-10).
     *
     * The steel carries tension below the axis and compression above it. The two differ by C, so the steel compression
     * force is (As Fy - C)/2 and the axis sits where the steel area above it carries that force. When C reaches As Fy
     * the axis reaches the top of the steel and the whole section is in tension, which is the fully composite case; as
     * C falls the axis falls and the moment falls with it to the steel's own plastic moment Fy Zx, never below it.
     *
     * The expression this replaced used C twice, once as the slab compression and once as the steel tension, so the
     * steel term was short by (As Fy - C) d/2 and the moment went to zero with the connection instead of to Fy Zx.
     */
    fun plasticMomentKNm(
        input: CompositeBeamInput,
        connectionForceKN: Double,
        flangeThicknessMm: Double,
        webThicknessMm: Double
    ): Double {
        val d = input.steelBeamDepthMm
        val bf = input.steelFlangeWidthMm
        val tf = flangeThicknessMm
        val tw = webThicknessMm
        val fy = input.steelYieldStrengthMPa
        val steelTensionKN = input.steelBeamAreaMm2 * fy / 1000.0
        val c = connectionForceKN
        val blockDepthMm = c * 1000.0 / (concreteDesignStrengthMPa(input) * effectiveWidthMm(input))
        val compressionAreaMm2 = if (c < steelTensionKN) (steelTensionKN - c) * 1000.0 / (2.0 * fy) else 0.0
        val axisMm = when {
            compressionAreaMm2 <= 0.0 -> 0.0
            compressionAreaMm2 <= bf * tf -> compressionAreaMm2 / bf
            else -> tf + (compressionAreaMm2 - bf * tf) / tw
        }
        val belowAxis = stripFirstMoment(bf, minOf(axisMm, tf), tf) +
            stripFirstMoment(tw, maxOf(axisMm, tf), d - tf) +
            stripFirstMoment(bf, d - tf, d)
        val aboveAxis = stripFirstMoment(bf, 0.0, minOf(axisMm, tf)) + stripFirstMoment(tw, tf, axisMm)
        val steelMomentKNmm = fy * (belowAxis - aboveAxis) / 1000.0
        return (steelMomentKNmm + c * (input.slabThicknessMm - blockDepthMm / 2.0)) / 1000.0
    }

    fun concreteModulusMPa(input: CompositeBeamInput): Double =
        input.concreteModulusMPa ?: when (input.code) {
            CompositeDesignCode.ECP -> 4400.0 * sqrt(input.concreteStrengthMPa)
            CompositeDesignCode.ACI, CompositeDesignCode.SBC ->
                4700.0 * sqrt(input.concreteStrengthMPa)
        }

    fun fullShearConnectionForceKN(input: CompositeBeamInput): Double {
        val steelTensionKN = input.steelBeamAreaMm2 * input.steelYieldStrengthMPa / 1000.0
        val concreteCompressionKN = concreteDesignStrengthMPa(input) *
            effectiveWidthMm(input) * input.slabThicknessMm / 1000.0
        return min(steelTensionKN, concreteCompressionKN)
    }

    fun shearStudCapacityKN(input: CompositeBeamInput): Double {
        val areaMm2 = PI * input.shearStudDiameterMm * input.shearStudDiameterMm / 4.0
        return when (input.code) {
            CompositeDesignCode.ECP ->
                0.8 * areaMm2 * input.shearStudUltimateStrengthMPa / 1000.0
            CompositeDesignCode.ACI, CompositeDesignCode.SBC -> {
                val concreteModulus = concreteModulusMPa(input)
                val concreteLimitN = 0.5 * areaMm2 *
                    sqrt(input.concreteStrengthMPa * concreteModulus)
                val steelLimitN = areaMm2 * input.shearStudUltimateStrengthMPa
                min(concreteLimitN, steelLimitN) / 1000.0
            }
        }
    }

    /**
     * What the selected code supplies for this page, and what it does not.
     *
     * SBC 304-CR-18 is a concrete code. Its composite provisions are 16.4, horizontal shear transfer in composite
     * concrete flexural members; 10.2.2, composite columns; and 20.5, headed shear stud reinforcement, which is the
     * ASTM A1044 stud rail and not a stud connector. Chapter 17 covers headed studs as anchors. None of them designs
     * a steel beam acting compositely with a slab through headed studs, so the connector capacity and the composite
     * section on this page come from the steel design route, AISC 360-16 Chapter I - the route this app's steel
     * engine already cites. The demand side and the concrete parameters are SBC 304's own, and the note names the
     * clauses they come from.
     *
     * A page that mixed two bases and printed one verdict without saying so left the engineer to assume the whole
     * result was the code they selected. This returns null where the note would be untrue or unverifiable: no SBC
     * print is held for the other two codes' composite clauses, so nothing is claimed about them here.
     *
     * Every clause this note names for SBC was read from the SBC 304-CR-2018 print rather than recalled, including
     * the scope sentence in Chapter 9 that puts a composite structural steel-concrete beam outside that chapter.
     */
    fun basisNote(code: CompositeDesignCode): String? = when (code) {
        CompositeDesignCode.SBC -> "Basis: the loads and the concrete values are SBC 304's own - the " +
            "Table 5.3.1 factors, 0.85 fc' (22.2.2.4.1), beta1 (Table 22.2.2.4.3), phi = 0.90 (Table 21.2.1 and " +
            "21.2.2) and Ec = 4700 sqrt(fc') (19.2.2.1). The composite action and the headed-stud connector are " +
            "not SBC 304's: that Code has no provision for a steel beam acting compositely with a slab through " +
            "studs. Chapter 9, the beams chapter, takes composite beams into its scope at 9.1.1 only as composite " +
            "beams of concrete elements, and the chapter summary says in terms that composite structural " +
            "steel-concrete beams are not covered in that chapter. Its composite clauses are 16.4 (horizontal shear transfer in composite concrete flexural " +
            "members), 10.2.2 (composite columns) and 20.5 (headed shear stud reinforcement, the ASTM A1044 stud " +
            "rail), and Chapter 17 covers headed studs as anchors. Those come from AISC 360-16 Chapter I, so this " +
            "result is SBC 304 demand over a resistance route SBC 304 does not contain."
        else -> null
    }

    fun deadLoadKNPerM(input: CompositeBeamInput): Double {
        val slabSelfWeight = CONCRETE_UNIT_WEIGHT_KN_M3 *
            (input.slabThicknessMm / 1000.0) * input.beamSpacingM
        val superimposed = input.superimposedDeadLoadKPa * input.beamSpacingM
        return slabSelfWeight + superimposed + input.steelSelfWeightKNPerM
    }

    fun liveLoadKNPerM(input: CompositeBeamInput): Double =
        input.liveLoadKPa * input.beamSpacingM

    fun factoredLoadKNPerM(input: CompositeBeamInput): Double {
        val dead = deadLoadKNPerM(input)
        val live = liveLoadKNPerM(input)
        // The pair comes from CodeProvisions, never from a local copy. SBC 304-CR-2018 Table 5.3.1 Eq 5.3.1b is
        // 1.4D + 1.7L; the reduced 1.2D + 1.6L of footnote [1] needs a special inspection professional approved by the
        // authority having jurisdiction, which this app records nothing about, so SBC does not share ACI's pair.
        // This line held its own copy with SBC on ACI's pair, so an SBC composite beam was designed light.
        // The reduced factors of footnote [1] are deliberately not offered: the app cannot establish the approval that footnote requires.
        val gravity = CodeProvisions.forCode(designCodeOf(input.code))
        return gravity.loadFactorDead * dead + gravity.loadFactorLive * live
    }

    fun serviceLoadKNPerM(input: CompositeBeamInput): Double =
        deadLoadKNPerM(input) + liveLoadKNPerM(input)

    fun designMomentKNm(input: CompositeBeamInput): Double =
        factoredLoadKNPerM(input) * input.spanM * input.spanM / 8.0

    fun design(input: CompositeBeamInput): CompositeBeamDesignResult {
        val effectiveWidth = effectiveWidthMm(input)
        val concreteStress = concreteDesignStrengthMPa(input)
        val steelTensionKN = input.steelBeamAreaMm2 * input.steelYieldStrengthMPa / 1000.0
        val concreteCompressionKN =
            concreteStress * effectiveWidth * input.slabThicknessMm / 1000.0
        val fullShearForceKN = min(steelTensionKN, concreteCompressionKN)
        val designShearForceKN = fullShearForceKN * input.partialShearConnectionRatio
        val compressionForceKN = min(steelTensionKN, designShearForceKN)
        val compressionBlockDepthMm = compressionForceKN * 1000.0 / (concreteStress * effectiveWidth)
        // The thicknesses the plastic stress distribution needs, derived from the section unless the form carries them.
        // A section whose four properties have no such shape is refused here rather than given a thickness that does
        // not belong to it.
        val thicknesses = sectionThicknesses(input) ?: throw IllegalArgumentException(
            "The steel section's flange and web thicknesses are needed to place the plastic neutral axis, and no " +
                "doubly symmetric I has this section's area, depth, flange width and inertia. Check those four " +
                "properties, or enter both thicknesses on the form."
        )
        val nominalMomentKNm = plasticMomentKNm(input, compressionForceKN, thicknesses.flangeMm, thicknesses.webMm)
        val steelPlasticMomentKNm = plasticMomentKNm(input, 0.0, thicknesses.flangeMm, thicknesses.webMm)
        val capacityKNm = flexuralResistanceFactor(input.code) * nominalMomentKNm
        val momentKNm = designMomentKNm(input)
        val utilization = if (capacityKNm > 0.0) momentKNm / capacityKNm else Double.POSITIVE_INFINITY

        val studCapacityKN = shearStudCapacityKN(input)
        val requiredStuds = if (studCapacityKN > 0.0) {
            ceil(designShearForceKN / studCapacityKN).toInt().coerceAtLeast(1)
        } else {
            Int.MAX_VALUE
        }
        val providedStuds = input.providedStuds ?: requiredStuds
        val requiredStudRows = ceil(requiredStuds.toDouble() / input.studsPerRow).toInt()

        val concreteModulus = concreteModulusMPa(input)
        val modularRatio = input.steelModulusMPa / concreteModulus
        val transformedSlabWidthMm = effectiveWidth / modularRatio
        val slabAreaMm2 = transformedSlabWidthMm * input.slabThicknessMm
        val steelCentroidMm = input.steelBeamDepthMm / 2.0
        val slabCentroidMm = input.steelBeamDepthMm + input.slabThicknessMm / 2.0
        val centroidMm = (
            slabAreaMm2 * slabCentroidMm +
                input.steelBeamAreaMm2 * steelCentroidMm
            ) / (slabAreaMm2 + input.steelBeamAreaMm2)
        val transformedSlabInertiaMm4 = transformedSlabWidthMm *
            input.slabThicknessMm.pow(3) / 12.0 +
            slabAreaMm2 * (slabCentroidMm - centroidMm).pow(2)
        val steelInertiaMm4 = input.steelBeamInertiaMm4 +
            input.steelBeamAreaMm2 * (steelCentroidMm - centroidMm).pow(2)
        val transformedInertiaMm4 = transformedSlabInertiaMm4 + steelInertiaMm4

        val spanMm = input.spanM * 1000.0
        val serviceLoad = serviceLoadKNPerM(input)
        val deflectionMm = if (transformedInertiaMm4 > 0.0) {
            5.0 * serviceLoad * spanMm.pow(4) /
                (384.0 * input.steelModulusMPa * transformedInertiaMm4)
        } else {
            Double.POSITIVE_INFINITY
        }
        val deflectionLimitMm = spanMm / input.deflectionLimitRatio
        val deflectionOk = deflectionMm <= deflectionLimitMm

        val warnings = mutableListOf<String>()
        val notes = mutableListOf<String>()
        basisNote(input.code)?.let { notes.add(it) }
        notes.add(thicknesses.note)
        notes.add(
            "Nominal moment is the plastic stress distribution on the composite section, AISC 360 Section I3.2a: the slab " +
                "carries the connection force, the steel carries compression above the plastic neutral axis and tension " +
                "below it. A partially connected beam therefore keeps a moment above the steel section's own plastic " +
                "moment of ${format(steelPlasticMomentKNm)} kN.m."
        )

        if (steelTensionKN > concreteCompressionKN + 1e-6) {
            warnings.add(
                "Plastic neutral axis lies in the steel section; capacity is limited by the " +
                    "concrete slab compression strength."
            )
        }
        if (utilization > 1.0) {
            warnings.add(
                "Flexural demand ${format(momentKNm)} kN.m exceeds capacity " +
                    "${format(capacityKNm)} kN.m."
            )
        }
        if (!deflectionOk) {
            warnings.add(
                "Service deflection ${format(deflectionMm)} mm exceeds the limit " +
                    "${format(deflectionLimitMm)} mm."
            )
        }
        if (providedStuds < requiredStuds) {
            warnings.add(
                "Provided studs ($providedStuds) are fewer than the required " +
                    "$requiredStuds studs."
            )
        }
        if (input.shearStudHeightMm < 4.0 * input.shearStudDiameterMm) {
            warnings.add("Headed stud height should be at least 4 times its diameter.")
        }
        if (input.partialShearConnectionRatio < 1.0) {
            notes.add(
                "Partial shear connection applied with ratio " +
                    "${format(input.partialShearConnectionRatio)}."
            )
        }
        if (requiredStuds == Int.MAX_VALUE) {
            warnings.add("Shear stud capacity is not positive; check stud properties.")
        }

        return CompositeBeamDesignResult(
            effectiveWidthMm = effectiveWidth,
            concreteDesignStrengthMPa = concreteStress,
            beta1 = beta1(input),
            steelTensionForceKN = steelTensionKN,
            concreteCompressionForceKN = concreteCompressionKN,
            fullShearConnectionForceKN = fullShearForceKN,
            designShearConnectionForceKN = designShearForceKN,
            compressionBlockDepthMm = compressionBlockDepthMm,
            steelPlasticMomentKNm = steelPlasticMomentKNm,
            flangeThicknessMm = thicknesses.flangeMm,
            webThicknessMm = thicknesses.webMm,
            sectionThicknessNote = thicknesses.note,
            nominalFlexuralCapacityKNm = nominalMomentKNm,
            flexuralCapacityKNm = capacityKNm,
            designMomentKNm = momentKNm,
            momentUtilization = utilization,
            flexureOk = momentKNm <= capacityKNm,
            shearStudCapacityKN = studCapacityKN,
            requiredStuds = requiredStuds,
            requiredStudRows = requiredStudRows,
            providedStuds = providedStuds,
            shearConnectionOk = providedStuds >= requiredStuds,
            concreteModulusMPa = concreteModulus,
            modularRatio = modularRatio,
            transformedInertiaMm4 = transformedInertiaMm4,
            serviceLoadKNPerM = serviceLoad,
            deflectionMm = deflectionMm,
            deflectionLimitMm = deflectionLimitMm,
            deflectionOk = deflectionOk,
            warnings = warnings,
            notes = notes
        )
    }

    private fun format(value: Double): String = "%.2f".format(value)
}
