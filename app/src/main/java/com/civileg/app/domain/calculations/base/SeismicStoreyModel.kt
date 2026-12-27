// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

/**
 * The three values the seismic page derives from what the engineer types, kept in one place so the ECP and
 * SBC branches cannot drift apart: the weight each storey carries, the level heights the forces are
 * distributed on, and the building height the period is computed from.
 *
 * The total weight is typed by the engineer, and the page splits it equally over the storeys, the roof
 * included. That equal split is the page's assumption, not a rule of ECP 201: the code distributes the
 * lateral force on the storey weights, and nothing in it says the roof weighs the same as a typical floor.
 * A page that assumed otherwise would need per-storey weights as input.
 *
 * Level heights are measured from the base, one storey height per level, and the building height is the top
 * level, so it is nFloors x floorHeightM. Nothing here adds a foundation depth: the basis of H is still the
 * first floor, which is a defect recorded separately and not changed by this function.
 */
data class SeismicStoreyModel(
    val storeyWeightsKn: List<Double>,
    val levelHeightsM: List<Double>,
    val buildingHeightM: Double
) {
    companion object {
        /**
         * @param totalWeightKn the seismic weight the engineer typed, in kN
         * @param nFloors the storey count, at least one
         * @param floorHeightM the average storey height, in metres
         */
        fun derive(totalWeightKn: Double, nFloors: Int, floorHeightM: Double): SeismicStoreyModel {
            require(nFloors >= 1) { "nFloors must be at least 1, was $nFloors" }
            return SeismicStoreyModel(
                storeyWeightsKn = List(nFloors) { totalWeightKn / nFloors },
                levelHeightsM = List(nFloors) { (it + 1) * floorHeightM },
                buildingHeightM = nFloors * floorHeightM
            )
        }
    }
}
