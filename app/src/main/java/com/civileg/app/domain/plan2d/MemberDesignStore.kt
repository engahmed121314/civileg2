package com.civileg.app.domain.plan2d

import android.content.Context
import org.json.JSONObject

/**
 * Stores each member's design beside the plan, per project, keyed by [MemberDesign.beamKey].
 *
 * The beam page writes here when it saves; the plan only reads. Nothing in this store computes a beam: the numbers
 * it hands back are the numbers the page wrote, and a member with no entry has no design rather than a default one.
 */
object MemberDesignStore {

    private const val PREFS = "plan2d_member_designs"

    /**
     * The designs that still belong to a member of this plan. An entry whose key names a beam the plan no longer
     * has is dropped, not carried: the grid changed, so that geometry is not a member any more and showing its old
     * design on a neighbour would be a plausible-looking wrong answer.
     */
    fun load(context: Context, projectId: Long, liveKeys: Set<String>): Map<String, MemberDesign.Stored> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(projectId), null)
            ?: return emptyMap()
        val all = runCatching {
            val root = JSONObject(raw)
            root.keys().asSequence().mapNotNull { k ->
                val o = root.optJSONObject(k) ?: return@mapNotNull null
                val result = runCatching { read(k, o) }.getOrNull() ?: return@mapNotNull null
                val fp = runCatching {
                    MemberDesign.Fingerprint(
                        deadKn = o.getDouble("fpDeadKn"),
                        liveKn = o.getDouble("fpLiveKn"),
                        widthMm = o.getDouble("fpWidthMm"),
                        depthMm = o.getDouble("fpDepthMm"),
                        code = o.getString("fpCode")
                    )
                }.getOrNull() ?: return@mapNotNull null
                k to MemberDesign.Stored(result, o.optLong("designedAtMs", 0L), fp)
            }.toMap()
        }.getOrDefault(emptyMap())
        if (all.isEmpty()) return emptyMap()
        val live = all.filterKeys { it in liveKeys }
        // Stale entries are removed on read, so a design cannot resurface if the grid later returns to that shape.
        if (live.size != all.size) write(context, projectId, live)
        return live
    }

    /** Records [result] for the member its own key names, stamped now. */
    fun save(
        context: Context,
        projectId: Long,
        key: String,
        result: MemberDesign.BeamResult,
        fingerprint: MemberDesign.Fingerprint,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (!MemberDesign.isMemberKey(key)) return
        val current = loadAll(context, projectId)
        write(context, projectId, current + (key to MemberDesign.Stored(result, nowMs, fingerprint)))
    }

    /** Forgets one member's design, for a member that was designed and then cleared. */
    fun clear(context: Context, projectId: Long, key: String) {
        val current = loadAll(context, projectId)
        if (key !in current) return
        write(context, projectId, current - key)
    }

    private fun loadAll(context: Context, projectId: Long): Map<String, MemberDesign.Stored> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(projectId), null)
            ?: return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            root.keys().asSequence().mapNotNull { k ->
                val o = root.optJSONObject(k) ?: return@mapNotNull null
                val result = runCatching { read(k, o) }.getOrNull() ?: return@mapNotNull null
                val fp = runCatching {
                    MemberDesign.Fingerprint(
                        deadKn = o.getDouble("fpDeadKn"),
                        liveKn = o.getDouble("fpLiveKn"),
                        widthMm = o.getDouble("fpWidthMm"),
                        depthMm = o.getDouble("fpDepthMm"),
                        code = o.getString("fpCode")
                    )
                }.getOrNull() ?: return@mapNotNull null
                k to MemberDesign.Stored(result, o.optLong("designedAtMs", 0L), fp)
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun write(context: Context, projectId: Long, entries: Map<String, MemberDesign.Stored>) {
        val root = JSONObject()
        entries.forEach { (k, e) ->
            root.put(k, JSONObject()
                .put("mark", e.result.mark)
                .put("fpDeadKn", e.fingerprint.deadKn)
                .put("fpLiveKn", e.fingerprint.liveKn)
                .put("fpWidthMm", e.fingerprint.widthMm)
                .put("fpDepthMm", e.fingerprint.depthMm)
                .put("fpCode", e.fingerprint.code)
                .put("widthMm", e.result.widthMm)
                .put("depthMm", e.result.depthMm)
                .put("spanM", e.result.spanM)
                .put("verdict", e.result.verdict.name)
                .put("designedAtMs", e.designedAtMs)
                // A number the page did not report is stored as JSON null and read back as null, never as zero.
                .put("reason", e.result.reason ?: JSONObject.NULL)
                .put("utilization", e.result.utilization ?: JSONObject.NULL)
                .put("steelKg", e.result.steelKg ?: JSONObject.NULL)
                .put("concreteM3", e.result.concreteM3 ?: JSONObject.NULL))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key(projectId), root.toString()).apply()
    }

    private fun read(key: String, o: JSONObject): MemberDesign.BeamResult {
        val verdict = MemberDesign.Verdict.entries.firstOrNull { it.name == o.getString("verdict") }
            ?: MemberDesign.Verdict.NOT_DESIGNED
        return MemberDesign.BeamResult(
            mark = o.optString("mark", ""),
            widthMm = o.getDouble("widthMm"),
            depthMm = o.getDouble("depthMm"),
            spanM = o.getDouble("spanM"),
            verdict = verdict,
            reason = if (o.isNull("reason")) null else o.getString("reason"),
            utilization = if (o.isNull("utilization")) null else o.getDouble("utilization"),
            steelKg = if (o.isNull("steelKg")) null else o.getDouble("steelKg"),
            concreteM3 = if (o.isNull("concreteM3")) null else o.getDouble("concreteM3")
        )
    }

    private fun key(projectId: Long) = "project_$projectId"
}
