package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * Joint loading class, ECP 203-2025 section 6-6 (monolithic beam-column connections),
 * per main's read of the scan.
 *  - Type I: frames carrying vertical plus wind or other horizontal loads, no special requirements. lambda = 1.0.
 *  - Type II: frames resisting earthquake forces, with the ductile-frame provisions. lambda = 1.25.
 * The app does not model the ductile-frame provisions. Choosing Type II only selects the kj column.
 */
enum class JointLoadingType(val lambda: Double) {
    TypeI(1.0),
    TypeII(1.25)
}

/**
 * Beams framing into a joint from OUT of the frame plane. A plane frame cannot hold these, so they are an input,
 * not a code class the user picks. [count] is 0, 1 or 2. [widthMm] is the beam width (the same for both if count = 2).
 */
@Parcelize
data class JointTransverseBeams(
    val nodeId: Int,
    val count: Int = 0,
    val widthMm: Double = 0.0,
    val depthMm: Double = 0.0    // 0 = not supplied: the beam is then judged on width only (see JointClassifier)
) : Parcelable

/** Confinement case of a joint (ECP 203-2025 6-6, item 7 and Table 6-15). */
enum class JointConfinement { FourSides, ThreeSides, Other }

/** Result of classifying one beam-column joint. kj is null when the joint is not a beam-column joint. */
data class JointClassification(
    val nodeId: Int,
    val columnContinuesAbove: Boolean,     // false = column stops at this joint (roof level)
    val inPlaneBeamIds: List<Int>,
    val inPlaneConfiningBeams: Int,        // beams that pass the 0.75 width rule
    val transverseConfiningBeams: Int,
    val confinedSides: Int,                // 0..4
    val confinement: JointConfinement,
    val loadingType: JointLoadingType,
    val kj: Double,
    val columnFaceInPlaneMm: Double,       // column out-of-plane dimension b: the face an in-plane beam meets
    val columnFaceTransverseMm: Double,    // column in-plane dimension h: the face a transverse beam meets
    val columnFaceAreaMm2: Double = 0.0,   // b x h: the section area item 7 compares a beam's area against
    val minConfiningBeamAreaMm2: Double = 0.0, // 0.75 x columnFaceAreaMm2: the smallest confining beam area
    val areaConfinedSides: Int = 0,        // sides confined by the section-area reading: the one used for kj
    val widthConfinedSides: Int = 0,       // sides the width reading would count: only to disclose a disagreement
    val transverseJudgedOnWidth: Boolean = false // true when a transverse beam had no depth, so the area rule could not run
)

/** Joint shear check, ECP 203-2025 Eq 6-57 and 6-58 (per main's read of the scan, crops). */
data class JointShearCheck(
    val nodeId: Int,
    val assessed: Boolean,
    val reason: JointShearReason? = null,   // why it was not assessed; the UI maps this to a string resource
    val interior: Boolean = false,          // two in-plane beams (Eq 6-57 interior form); false = exterior form
    val demand57aKn: Double = 0.0,          // Qujh from 57a
    val demand57bKn: Double = 0.0,          // Qujh from 57b (the other sway direction)
    val demandKn: Double = 0.0,             // larger of the two, never below 0
    val bjMm: Double = 0.0,
    val ajMm2: Double = 0.0,
    val capacityKn: Double = 0.0,           // Qujmax = kj Aj sqrt(fcu/gamma_c)
    val utilization: Double = 0.0,
    val passes: Boolean = false
)

/** Why a joint shear check was not assessed. A code, not text: the screen maps it to a string in the user's language. */
enum class JointShearReason { EcpOnly, NodeMissing, NoInPlaneBeam, BeamNotDesigned, BeamWiderThanColumn }

// ECP 203-2025 member type (6-4-1, 6-5-1, 6-3-2). See MemberTypeClassifier for the clauses.
enum class MemberKind { Column, Wall, Beam, DeepBeam }
enum class SpanCondition { Simple, Continuous, Mixed }
enum class MemberTypeReason { EcpOnly, NotConcrete, Brace, NoGeometry }

data class MemberTypeCheck(
    val memberId: Int,
    val declared: FrameMemberType,
    val assessed: Boolean,
    val reason: MemberTypeReason? = null,
    val kind: MemberKind? = null,
    val sectionRatio: Double = 0.0,                 // larger / smaller section dimension (columns)
    val wallThicknessOk: Boolean? = null,           // wall only: thickness not less than 120 mm
    val maxCompressionKn: Double? = null,           // columns: largest compression from the envelope; null when none
    val smallAxialLimitKn: Double = 0.0,            // 0.04 fcu Ac
    val treatedAsFlexural: Boolean = false,         // 6-4-1 (ج)
    val spanOverDepth: Double = 0.0,                // beams
    val spanMm: Double = 0.0,                       // beams: the L used (node to node)
    val effectiveDepthMm: Double = 0.0,             // beams: the d used (h - cover - 10 mm)
    val spanCondition: SpanCondition? = null,
    val simplifiedDesignAllowed: Boolean? = null,   // deep beams only; null when span condition is mixed
    // ACI 318 9.9.1.1 branch. ACI's test is clear span over the OVERALL depth h, not the effective depth d, so it
    // is not the ECP ratio with another constant. See MemberTypeClassifier for why the two are not harmonised.
    val aci: Boolean = false,                       // true when this check came from the ACI branch
    val clearSpanMm: Double = 0.0,                  // ACI: the clear span used (node-to-node length, an approximation)
    val overallDepthMm: Double = 0.0,               // ACI: h, the overall member depth
    val spanOverOverallDepth: Double = 0.0,         // ACI: clear span / h
    val aciConditionBAssessed: Boolean = false      // ACI 9.9.1.1 (b): always false, the app collects no load position
) {
    /** True when the section says something different from what the user chose. */
    val disagrees: Boolean
        get() = assessed && ((declared == FrameMemberType.Column && kind == MemberKind.Wall) ||
            (declared == FrameMemberType.Beam && kind == MemberKind.DeepBeam))
}

// ECP 203-2025 column slenderness (6-4-2, 6-4-4, 6-4-5). See SlendernessClassifier for the clauses.
enum class ColumnBracing { Braced, Unbraced }
enum class SlendernessClass { Short, Slender, NotPermitted }
enum class SlendernessReason { EcpOnly, NotConcrete, Wall, NotVertical, NoGeometry, EndRatioUndefined }

data class SlendernessCheck(
    val memberId: Int,
    val assessed: Boolean,
    val reason: SlendernessReason? = null,
    val bracing: ColumnBracing = ColumnBracing.Unbraced,
    val exemptSmallAxial: Boolean = false,      // 6-4-1 (ج): Tables 6-7 and 6-8 do not apply
    val hoMm: Double = 0.0,
    val alphaI: Double = 0.0,
    val alphaJ: Double = 0.0,
    val heFormulaAMm: Double = 0.0,             // Eq 6-33 (braced) or 6-34 (unbraced)
    val heFormulaBMm: Double = 0.0,             // the second formula of the pair
    val heMm: Double = 0.0,                     // the smaller of the two, then capped or floored at Ho; used
    val tMm: Double = 0.0,
    val lambda: Double = 0.0,
    val shortLimit: Double = 0.0,               // Table 6-7
    val maxLimit: Double = 0.0,                 // Table 6-8
    val slendernessClass: SlendernessClass? = null,
    /** The radius of gyration the ratio was formed with, when a code forms it that way (SBC 304 6.2.5.1). */
    val radiusOfGyrationMm: Double = 0.0,
    /** The clause and the arithmetic behind the limit, verbatim, when the limit is not a table row (SBC 304 6.2.5). */
    val limitBasis: String? = null
)
