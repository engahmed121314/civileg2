// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.DesignCode

/**
 * ACI 318 6.2.5.3 and SBC 304-CR-18 6.2.6: the moment including second-order effects shall not exceed 1.4 times the
 * first-order moment.
 *
 * One rule, every caller. The standalone column page, the ACI advanced column page and the SBC advanced column page all
 * ask this object instead of comparing against the number themselves, so the limit cannot drift between pages and a page
 * cannot quietly gain a row it should not have. ECP is exempt: 6-4-5 gives the additional moment as its own quantity
 * with no such cap, so the exemption lives here rather than at each call site.
 *
 * The ratio itself is never clamped. A magnifier above the limit is still the moment the section is designed for; this
 * check exists to say so, not to make the number acceptable.
 */
object SecondOrderLimit {

    /** Mu including second-order effects shall not exceed 1.4 Mu from first-order effects. */
    const val LIMIT = 1.4

    /** True when a second-order ratio of [delta] is within the cap. [exempt] is the ECP case. */
    fun within(delta: Double, exempt: Boolean = false): Boolean = exempt || delta <= LIMIT + 1e-9

    /** The same question asked of a design code, so a call site cannot forget the ECP exemption. */
    fun within(delta: Double, code: DesignCode): Boolean = within(delta, code == DesignCode.ECP)
}
