// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.BoundaryElementDesign
import com.civileg.app.domain.BoundaryElementType
import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallResult

/**
 * Unified interface for structural shear wall design.
 *
 * Covers:
 *  - Flexural design (wall as column under axial + bending)
 *  - Shear design (Vc + Vs)
 *  - Boundary element requirements (confined end zones)
 *  - Coupling beam design (diagonal or conventional)
 *  - Slenderness check (h/t ratio)
 */
interface ShearWallDesign {

    /**
     * Full shear wall design — main entry point.
     * @param input all design parameters
     * @return complete result including flexure, shear, boundary, coupling, quantities
     */
    fun designWall(input: ShearWallInput): ShearWallResult

    /**
     * Calculate flexural strength: moment capacity (Mn) and axial capacity (Pn).
     * Treats wall as a cantilever column with distributed + concentrated reinforcement.
     *
     * @return Pair<Mn_kN_m, Pn_kN>
     */
    fun calculateFlexuralStrength(input: ShearWallInput): Pair<Double, Double>

    // No calculateShearStrength here. It was an interface member no page called: each engine that has a use for a
    // shear helper keeps one of its own (SBC's feeds its wall shear row), and the ACI page's implementation computed
    // a Vc/Vs at a flat phi 0.75 that reached no row at all. An interface member with no caller only invites another
    // one, so the requirement went rather than the three implementations staying to satisfy it.

    /**
     * Design boundary elements when compression zone is large.
     *
     * @return the element type, the reinforcement, the zone length the engine sized, and the reason when it sized
     *   none. The result is what the page and the drawing read; neither recomputes a zone of its own.
     */
    fun designBoundaryElements(input: ShearWallInput): BoundaryElementDesign

    /**
     * Design coupling beam for coupled shear walls.
     *
     * Default null: an engine that has not implemented a coupling-beam route says "not designed" rather than
     * returning a verdict. The page prints its refusal for a coupled wall on that null, so a code whose route
     * needs a demand the app cannot compute (ECP 6-8-3-7 bands the beam on its clear span over its depth, caps its
     * shear stress with Eq 6-66 and takes the demand as the engineer's entered value, all of which the ECP wall
     * engine reports as rows rather than here; ACI 18.10.7 needs a coupling-beam demand nothing computes yet) is
     * silent instead of guessing.
     */
    fun designCouplingBeam(input: ShearWallInput): com.civileg.app.domain.CouplingBeamResult? = null

    /**
     * Check slenderness: total wall height / thickness ratio.
     * @return Pair<isOk, ratio>
     */
    fun checkSlenderness(input: ShearWallInput): Pair<Boolean, Double>
}
