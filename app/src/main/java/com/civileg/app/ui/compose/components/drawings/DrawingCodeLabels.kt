package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.DesignCode

/**
 * The code family a page designs to, as printed on the sheet and on the result card.
 *
 * Family only: no edition year and no edition wording. A printed year is a claim about which edition the
 * calculation follows, and the clauses inside one engine come from more than one place, so the claim cannot be
 * made per sheet. The family name is always true.
 */
fun codeFamilyLabel(code: DesignCode): String = when (code) {
    DesignCode.ECP -> "ECP 203"
    DesignCode.ACI -> "ACI 318"
    DesignCode.SBC -> "SBC 304"
}
