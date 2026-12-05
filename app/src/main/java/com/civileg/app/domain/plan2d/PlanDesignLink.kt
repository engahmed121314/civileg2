package com.civileg.app.domain.plan2d

/**
 * The rules that turn a saved design row into what the plan draws, kept free of JSON and of the database.
 *
 * The row's results JSON is read in the database layer, which is where the JSON library already lives; this
 * file only decides what the numbers mean. Everything here answers null rather than guessing, so a row this
 * file does not recognise leaves the element on its no-result path instead of on a size nothing supports.
 */
object PlanDesignLink {

    /**
     * The verdict for a design row's `isSafe`.
     *
     * A row that does not carry the field at all is [FootingStatus.NO_RESULT], not a pass: the absence of a
     * verdict is not a verdict.
     */
    fun statusOf(isSafe: Boolean?): FootingStatus = when (isSafe) {
        null -> FootingStatus.NO_RESULT
        true -> FootingStatus.DESIGNED
        false -> FootingStatus.UNSAFE
    }

    /**
     * The footing kind a design row belongs to, or null when this plan does not draw that row as a footing.
     *
     * [kindTag] is the tag the save path writes into the row's input data, because a strip footing and a raft
     * are saved under the same design type as an isolated one and the type alone cannot tell them apart.
     */
    fun footingKindOf(designType: String?, kindTag: String?, isCombined: Boolean = false): FootingKind? {
        if (designType.isNullOrBlank()) return null
        return when (designType) {
            "COMBINED_FOOTING" -> FootingKind.COMBINED
            "PILE_FOUNDATION" -> FootingKind.PILE_CAP
            "FOOTING" -> when (kindTag?.trim()?.uppercase()) {
                "STRIP" -> FootingKind.STRIP
                "RAFT" -> FootingKind.RAFT
                "PILE_CAP" -> FootingKind.PILE_CAP
                "COMBINED" -> FootingKind.COMBINED
                "ISOLATED" -> FootingKind.ISOLATED
                else -> if (isCombined) FootingKind.COMBINED else FootingKind.ISOLATED
            }
            else -> null
        }
    }

    /**
     * The plan dimensions of a strip footing: the designed width, and the run the element occupies.
     *
     * The engine gives the required width; it does not give the length of the wall it supports, because that
     * is what the user drew. So a strip with no drawn run has no outline and draws as a marker.
     */
    fun stripLengthMm(runLengthMm: Double?): Double? =
        if (runLengthMm != null && runLengthMm > 0.0) runLengthMm else null
}
