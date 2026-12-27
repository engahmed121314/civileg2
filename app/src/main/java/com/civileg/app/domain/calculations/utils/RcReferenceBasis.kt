// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/** Reference editions authorized for the current repair. A basis identifier is
 * not a claim that every existing method has been rebuilt or accepted to it.
 * New editions are separate entries, never aliases over old formulas.
 */
enum class RcReferenceBasis(val code: String, val edition: String, val verifiedPrimaryTitle: String) {
    ECP_2025("ECP", "ECP 203", "Egyptian Code for Design and Construction of Concrete Structures, 2025"),
    ACI_METRIC_2014("ACI", "ACI 318", "Building Code Requirements for Structural Concrete (ACI 318) and Commentary (ACI 318RM-14)"),
    SBC_CR_2018("SBC", "SBC 304-CR", "Saudi Concrete Structures Code, SBC 304-CR");

    companion object {
        fun forCode(code: String): RcReferenceBasis = entries.single { it.code == code }
    }
}
