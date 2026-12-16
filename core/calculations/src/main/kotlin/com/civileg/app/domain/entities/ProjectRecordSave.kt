package com.civileg.app.domain.entities

/**
 * The fields a save writes into a project row that already exists.
 *
 * Saving a design under a project used to build a fresh row from the domain model, which carries a
 * name, notes and a code and nothing else: the project's location and client name were replaced with
 * an empty string every time. Those are the engineer's own entries on a project, so the stored ones
 * are kept, and a stored code this build cannot read is kept too (see [StoredDesignCode]).
 *
 * The row's status and creation time are carried too: the save used to let both fall to their
 * defaults, so a completed project came back active and the creation time became the moment of the
 * save. They are kept as the plain values the entity stores, a status name and epoch milliseconds,
 * so that the decision stays provable without the Android toolchain; the repository maps them back.
 */
object ProjectRecordSave {

    /** The stored values this decision reads. Null for a row that does not exist yet. */
    data class Stored(
        val code: String?,
        val location: String?,
        val clientName: String?,
        /** The row's status name, as the entity stores it. */
        val status: String? = null,
        /** The row's creation time, epoch milliseconds. */
        val createdAt: Long? = null
    )

    /** The values the save writes. A null status or creation time means the row does not have one yet. */
    data class Fields(
        val code: String,
        val location: String,
        val clientName: String,
        val status: String?,
        val createdAt: Long?
    )

    fun fields(stored: Stored?, chosen: DesignCode): Fields = Fields(
        code = StoredDesignCode.onSave(stored?.code, chosen),
        location = stored?.location.orEmpty(),
        clientName = stored?.clientName.orEmpty(),
        status = stored?.status,
        createdAt = stored?.createdAt
    )
}
