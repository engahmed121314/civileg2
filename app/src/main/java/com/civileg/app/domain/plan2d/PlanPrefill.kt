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

    private var pendingColumn: Column? = null
    private var pendingFooting: Footing? = null

    fun putColumn(column: Column) {
        pendingColumn = column
    }

    fun putFooting(footing: Footing) {
        pendingFooting = footing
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

    /** Drops anything waiting, so a page opened from elsewhere cannot inherit a load nobody asked for. */
    fun clear() {
        pendingColumn = null
        pendingFooting = null
    }
}
