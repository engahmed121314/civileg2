package com.civileg.app.domain.entities

/**
 * The fields a save writes into a project row that already exists.
 *
 * Saving a design under a project used to build a fresh row from the domain model, which carries a
 * name, notes and a code and nothing else: the project's location and client name were replaced with
 * an empty string every time. Those are the engineer's own entries on a project, so the stored ones
 * are kept, and a stored code this build cannot read is kept too (see [StoredDesignCode]).
 *
 * Two entity fields are deliberately not handled here: the row's status and its creation time are
 * enum and date values on the Room entity, and they are a separate row so that this one carries
 * nothing that is not proven by its test.
 */
object ProjectRecordSave {

    /** The stored values this decision reads. Null for a row that does not exist yet. */
    data class Stored(val code: String?, val location: String?, val clientName: String?)

    /** The values the save writes. */
    data class Fields(val code: String, val location: String, val clientName: String)

    fun fields(stored: Stored?, chosen: DesignCode): Fields = Fields(
        code = StoredDesignCode.onSave(stored?.code, chosen),
        location = stored?.location.orEmpty(),
        clientName = stored?.clientName.orEmpty()
    )
}
