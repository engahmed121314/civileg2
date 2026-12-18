package com.civileg.app.domain.calculations.ecp

/**
 * The input the 6-8-3-5 (c) test is made against, said on the page and in the report.
 *
 * The engine has one axial load and no load combinations, so 0.05 fcu Ac is tested against whatever the page
 * collected. A reader who assumes it was the earthquake combination takes a credited concrete term at face value on a
 * wall the print says must neglect it. The sentence rides with the engine's own notes, so it reaches the page behind
 * the control and the report in full, the same way every other note does.
 */
const val AXIAL_BASIS_NOTE =
    "The axial load entered is the value the 6-8-3-5 (c) test is made against: check the wall with its maximum axial compression under the earthquake combination."
