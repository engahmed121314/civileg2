// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.detailing.SlabBarDetailing
import com.civileg.app.domain.entities.DesignCode

/**
 * Bridges a page's selected code and material grades to the lap context of [SlabBarDetailing], so every
 * slab schedule builds it the same way.
 *
 * Null when a grade is missing (<= 0): the schedule then issues one piece per bar and its withheld list
 * says that the 12 m stock limit and the splice lengths are not applied. Nothing is defaulted here.
 *
 * [slabThicknessMm] bounds the concrete cast below a top bar, so the top-bar factor (ECP eta = 1.30,
 * SBC/ACI psi_t = 1.3) applies only to a slab deeper than 300 mm, which is the only place it can apply.
 */
object SlabLapContext {

    fun of(
        designCode: DesignCode,
        fcuMpa: Double,
        fyMpa: Double,
        slabThicknessMm: Double
    ): SlabBarDetailing.CodeContext? {
        if (fcuMpa <= 0.0 || fyMpa <= 0.0) return null
        val code = when (designCode) {
            DesignCode.ECP -> SlabBarDetailing.Code.ECP
            DesignCode.ACI -> SlabBarDetailing.Code.ACI
            DesignCode.SBC -> SlabBarDetailing.Code.SBC
        }
        return SlabBarDetailing.CodeContext(code, fcuMpa, fyMpa, concreteBelowTopBarMm = slabThicknessMm)
    }
}
