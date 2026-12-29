package com.civileg.app.domain.calculations.column

import kotlin.math.PI

/**
 * The gross concrete area of a column section, formed in one place.
 *
 * The column engines carry a section as two numbers and a flag saying whether it is circular, and several of them
 * formed the area by hand: width * depth in five places, pi d squared / 4 in another. That is how a circular column
 * came to be sized on the square around it - one site formed pi D squared / 4, the next formed D * D, and nothing in
 * the code said which was the section. The conversion lives here now, so a caller asks for the area instead of
 * remembering the arithmetic, and the next section shape is a branch in this function rather than a search across
 * the engines.
 *
 * A circular section is passed as (D, D) by callers that need a width and a depth for rectangle-shaped arithmetic;
 * its area is pi D squared / 4, never D * D.
 */
object ColumnSectionArea {

    fun grossAreaMm2(width: Double, depth: Double, circular: Boolean): Double =
        if (circular) PI * width * width / 4.0 else width * depth
}
