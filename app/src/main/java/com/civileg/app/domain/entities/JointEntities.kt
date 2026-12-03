package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * Joint loading class, ECP 203-2025 section 6-6 (monolithic beam-column connections), printed pp.6-64 to 6-66,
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
    val widthMm: Double = 0.0
) : Parcelable

/** Confinement case of a joint (ECP 203-2025 6-6, printed p.6-66 item 7 and Table 6-15, printed p.6-67). */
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
    val columnFaceTransverseMm: Double     // column in-plane dimension h: the face a transverse beam meets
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
