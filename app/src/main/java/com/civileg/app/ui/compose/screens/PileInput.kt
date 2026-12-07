package com.civileg.app.ui.compose.screens

import androidx.annotation.StringRes
import com.civileg.app.R

/** Which required pile input is missing or out of range. The screen maps each one to a localized string. */
internal enum class PileInputProblem {
    AXIAL_LOAD, PILE_DIAMETER, PILE_LENGTH, NUMBER_OF_PILES, FCU, FY
}

@StringRes
internal fun PileInputProblem.messageRes(): Int = when (this) {
    PileInputProblem.AXIAL_LOAD -> R.string.pile_err_axial_load
    PileInputProblem.PILE_DIAMETER -> R.string.pile_err_diameter
    PileInputProblem.PILE_LENGTH -> R.string.pile_err_length
    PileInputProblem.NUMBER_OF_PILES -> R.string.pile_err_num_piles
    PileInputProblem.FCU -> R.string.pile_err_fcu
    PileInputProblem.FY -> R.string.pile_err_fy
}

/**
 * Required-input check for the pile foundation design button.
 *
 * The button used to be disabled by a six-term validity expression that printed nothing, so a blank
 * axial load left a dead button and no explanation anywhere on the page. The six required values are
 * read once here: either they are all present and the design runs, or the press names the one field
 * that refused it. Only the ranges the fields are named for are enforced (a load, a dimension and a
 * strength above zero; a whole number of piles), and nothing else is invented.
 */
internal object PileInput {

    data class Values(
        val axialLoad: Double,
        val pileDiameter: Double,
        val pileLength: Double,
        val numberOfPiles: Int,
        val fcu: Double,
        val fy: Double
    )

    sealed interface Read {
        data class Ready(val values: Values) : Read
        data class Rejected(val problem: PileInputProblem) : Read
    }

    private fun number(raw: String): Double? =
        raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

    fun read(
        axialLoad: String,
        pileDiameter: String,
        pileLength: String,
        numberOfPiles: String,
        fcu: String,
        fy: String
    ): Read {
        val n = number(axialLoad)?.takeIf { it > 0.0 } ?: return Read.Rejected(PileInputProblem.AXIAL_LOAD)
        val d = number(pileDiameter)?.takeIf { it > 0.0 } ?: return Read.Rejected(PileInputProblem.PILE_DIAMETER)
        val l = number(pileLength)?.takeIf { it > 0.0 } ?: return Read.Rejected(PileInputProblem.PILE_LENGTH)
        val count = numberOfPiles.trim().toIntOrNull()?.takeIf { it > 0 }
            ?: return Read.Rejected(PileInputProblem.NUMBER_OF_PILES)
        val fc = number(fcu)?.takeIf { it > 0.0 } ?: return Read.Rejected(PileInputProblem.FCU)
        val steel = number(fy)?.takeIf { it > 0.0 } ?: return Read.Rejected(PileInputProblem.FY)
        return Read.Ready(Values(n, d, l, count, fc, steel))
    }
}
