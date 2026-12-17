package com.civileg.app.domain.plan2d

/**
 * A load handed from the plan to a design page: the numbers the take-down computed for one element, waiting
 * for the page that designs it.
 *
 * Taken once and cleared as it is taken, so a page opened later for another element never silently carries
 * the previous element's load, and a page opened with nothing waiting starts on its own defaults as before.
 */
object PlanPrefill {

    /** A column's service loads, as the column page takes them. */
    data class Column(val projectId: Long, val mark: String, val deadKn: Double, val liveKn: Double)

    /** A footing's loads, as the footing page takes them. */
    data class Footing(val projectId: Long, val mark: String, val serviceKn: Double, val factoredKn: Double)

    /**
     * A beam's geometry and loads, as the plan derived them, waiting for the beam page.
     *
     * [key] travels with it because the page writes its design back against that key: the member is the
     * geometry, so a design saved under a key the plan no longer holds is a design of a beam that moved.
     * A width or depth the section settings do not hold travels as null, and the page keeps its own default
     * rather than being handed a number nobody entered.
     */
    data class Member(
        val projectId: Long,
        val key: String,
        val mark: String,
        val spanMm: Double,
        val widthMm: Double?,
        val depthMm: Double?,
        val deadKn: Double,
        val liveKn: Double,
        /**
         * The inputs the plan derived this member from. The page hands it back when it saves, so the plan can
         * tell later whether the design still answers the question the plan is asking.
         */
        val fingerprint: MemberDesign.Fingerprint
    )

    private var pendingColumn: Column? = null
    private var pendingFooting: Footing? = null
    private var pendingMember: Member? = null

    fun putColumn(column: Column) {
        pendingColumn = column
    }

    fun putFooting(footing: Footing) {
        pendingFooting = footing
    }

    fun putMember(member: Member) {
        pendingMember = member
    }

    /** The column load waiting for [projectId], or null. Cleared when it is taken. */
    fun takeColumn(projectId: Long): Column? {
        val waiting = pendingColumn ?: return null
        if (waiting.projectId != projectId) return null
        pendingColumn = null
        return waiting
    }

    /** The footing load waiting for [projectId], or null. Cleared when it is taken. */
    fun takeFooting(projectId: Long): Footing? {
        val waiting = pendingFooting ?: return null
        if (waiting.projectId != projectId) return null
        pendingFooting = null
        return waiting
    }

    /** The beam waiting for [projectId], or null. Cleared when it is taken. */
    fun takeMember(projectId: Long): Member? {
        val waiting = pendingMember ?: return null
        if (waiting.projectId != projectId) return null
        pendingMember = null
        return waiting
    }

    /** Drops anything waiting, so a page opened from elsewhere cannot inherit a load nobody asked for. */
    fun clear() {
        pendingColumn = null
        pendingFooting = null
        pendingMember = null
    }
}
