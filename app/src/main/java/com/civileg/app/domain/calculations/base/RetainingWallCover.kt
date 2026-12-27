package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode

/**
 * The concrete cover a retaining wall design runs on, in millimetres, for the earth-contact face.
 *
 * One number, one place. It used to live twice: the engine took 50 mm on ECP and 75 mm on ACI and SBC
 * (CalculatorEngine.kt:5933), while the screen's drawing passed its own table - 50, 75 and 65 - so the sheet drew bars
 * at 65 mm on SBC against a design computed at 75 and a note that cited the table for 75. The 65 had no citation and
 * nothing in the table produces it.
 *
 * ACI and SBC: ACI 318 Table 20.6.1.3.1, which SBC 304-CR-18 prints as its own Table 20.6.1.3.1 - cast against and
 * permanently in contact with ground, all members, all reinforcement: 75 mm. A retaining wall's earth face is cast
 * against ground, so it is that row.
 *
 * ECP: the app's value. No clause is verified for it, and the drawing's note says exactly that rather than implying a
 * citation.
 *
 * One cover for the whole section, which is not what the table says: the table splits the earth face (75 mm) from the
 * exposed face (50 mm for Dia 18 and larger, 40 mm below that). 75 is the larger of the two and it governs the
 * effective depth, so a single value is the safe choice, but it is not the table's statement. If the exposed face ever
 * gets its own input, this becomes two values and the report row splits with it.
 */
object RetainingWallCover {

    /** The earth-contact cover for [code], in millimetres. */
    fun mmFor(code: DesignCode): Double = when (code) {
        // NOT SOURCED. 50 mm is this page's own value: no ECP clause has been found or verified for it, and the
        // report row and the drawing note both say "APP VALUE, ECP 203 CLAUSE NOT VERIFIED" because of this line.
        // When the ECP cover clause is found, this is the one place to change, and the note in coverBasis
        // (RetainingWallViewModel) changes with it.
        DesignCode.ECP -> 50.0
        DesignCode.ACI -> 75.0
        DesignCode.SBC -> 75.0
    }
}
