package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.entities.PTField
import com.civileg.app.domain.entities.PostTensionCalculations

/**
 * What the advanced page's post-tensioning card prints, decided here rather than in the composable so it can be
 * checked without a device.
 *
 * The card used to print four numbers unconditionally and be hidden whenever the effective force was zero, which on a
 * post-tensioned ECP slab meant no card at all and no word about why. The rule now: print every number the member has,
 * and for every number it does not have, name the number and say what it waits for. A number that was never computed
 * is never printed as a zero, and it is never silently dropped either.
 */
internal object PostTensionCardContent {

    /** A number this member has: the label the card prints, and the formatted value. */
    data class Row(val label: String, val value: String)

    /** A number this member does not have: the same label, and the input it waits for. */
    data class Missing(val label: String, val reason: String)

    /** [summary] is the engine's one-line account of what is missing across the card, printed once under the names. */
    data class Content(val rows: List<Row>, val missing: List<Missing>, val summary: String?) {
        val isEmpty: Boolean get() = rows.isEmpty() && missing.isEmpty()
    }

    /** The label for each field, in the order the card prints them. */
    fun label(field: PTField): String = when (field) {
        PTField.PRESTRESS_FORCE -> "Effective prestress Pe"
        PTField.BALANCED_LOAD -> "Balanced load 8 Pe e / l²"
        PTField.CAMBER -> "Elastic camber, uncracked section"
        PTField.STRESS_AT_SERVICE -> "Concrete stress at midspan"
        PTField.STRESS_AT_TRANSFER -> "Concrete stress at transfer"
    }

    /** The unit and precision each number is printed with, unchanged from what the card printed before. */
    private fun formatOf(field: PTField): String = when (field) {
        PTField.PRESTRESS_FORCE -> "%.0f kN/m"
        PTField.BALANCED_LOAD -> "%.2f kN/m²"
        PTField.CAMBER -> "%.2f mm"
        PTField.STRESS_AT_SERVICE -> "%.2f MPa"
        PTField.STRESS_AT_TRANSFER -> "%.2f MPa"
    }

    fun of(pt: PostTensionCalculations): Content {
        val values: List<Pair<PTField, Double?>> = listOf(
            PTField.PRESTRESS_FORCE to pt.prestressForce,
            PTField.BALANCED_LOAD to pt.equivalentLoad,
            PTField.CAMBER to pt.camber,
            PTField.STRESS_AT_SERVICE to pt.stressAtService,
            PTField.STRESS_AT_TRANSFER to pt.stressAtTransfer
        )
        val reasons = pt.notComputed.associate { it.field to it.reason }
        val rows = ArrayList<Row>(values.size)
        val missing = ArrayList<Missing>()
        values.forEach { (field, value) ->
            if (value == null) {
                // PostTensionCalculations refuses to be built with a null field it did not name, so the reason is
                // always here; getValue would throw rather than print an empty line if that ever stopped holding.
                missing.add(Missing(label(field), reasons.getValue(field)))
            } else {
                rows.add(Row(label(field), formatOf(field).format(value)))
            }
        }
        return Content(rows, missing, pt.notComputedReason)
    }
}
