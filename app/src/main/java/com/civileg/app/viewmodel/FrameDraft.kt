package com.civileg.app.viewmodel

import com.civileg.app.db.FrameSettingsCodec
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.MemberLoad
import com.civileg.app.domain.entities.NodalLoad
import com.civileg.app.domain.entities.SlabPanel
import com.civileg.app.domain.entities.TransverseSecondaryBeam
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser

/**
 * The autosaved draft of the frames page, as it is written under "frame_modeler_draft".
 *
 * [settings] arrived after the first drafts were written, which is why reading one is a codec and not a bare
 * `Gson.fromJson`: Gson builds a class without running its constructor, so a field absent from an older draft arrives
 * as the JVM default - null for an object - and not as the Kotlin default written here. A draft restored through the
 * raw field would put null into the page's settings and then throw, and the throw used to be swallowed, so the whole
 * draft - model, loads and all - disappeared without a word.
 */
internal data class FrameDraft(
    val version: Int = 1,
    val nodes: List<FrameNode> = emptyList(),
    val members: List<FrameMember> = emptyList(),
    val nodalLoads: List<NodalLoad> = emptyList(),
    val memberLoads: List<MemberLoad> = emptyList(),
    val slabs: List<SlabPanel> = emptyList(),
    val settings: FrameAnalysisSettings = FrameAnalysisSettings(),
    val steelFy: Double = 355.0,
    val secondaryBeams: List<TransverseSecondaryBeam> = emptyList()
)

/** What reading a stored draft produced: the draft, or why it could not be read. */
internal sealed class DraftRead {
    data class Restored(val draft: FrameDraft, val settingsDefaulted: Boolean) : DraftRead()
    data class Failed(val reason: String) : DraftRead()
}

internal object FrameDraftCodec {

    /**
     * Reads a stored draft.
     *
     * The settings go through [FrameSettingsCodec], which starts from the Kotlin defaults and copies only the keys the
     * JSON actually carries, so a draft written before the settings block existed restores its model and loads and
     * takes the defaults for settings instead of restoring a null. [DraftRead.Restored.settingsDefaulted] says that
     * happened, so the page can tell the engineer rather than letting the draft look complete.
     */
    fun decode(raw: String, gson: Gson = Gson()): DraftRead {
        val parsed = runCatching { JsonParser.parseString(raw) }.getOrNull()
        if (parsed == null || !parsed.isJsonObject) return DraftRead.Failed("the stored draft is not a JSON object")
        val root = parsed.asJsonObject
        val draft = runCatching { gson.fromJson(root.deepCopy().apply { remove(TransverseBeamJson.KEY) }, FrameDraft::class.java) }.getOrNull()
            ?: return DraftRead.Failed("the stored draft could not be read as a frame model")
        val secondaryBeams = runCatching { TransverseBeamJson.decode(root.get(TransverseBeamJson.KEY), gson) }.getOrNull()
            ?: return DraftRead.Failed("the stored transverse secondary beam list could not be read")
        val settingsRaw = root.get(FrameSettingsCodec.KEY)?.takeIf { it.isJsonObject }?.toString()
        val decoded = FrameSettingsCodec.decode(settingsRaw)
        return DraftRead.Restored(
            draft = draft.copy(settings = decoded.settings, secondaryBeams = secondaryBeams),
            settingsDefaulted = !decoded.hadBlock || decoded.needsReview
        )
    }
}

/** Shared by the autosave and the saved frame input JSON. An absent list means no secondary beams. */
internal object TransverseBeamJson {
    const val KEY = "secondaryBeams"

    fun decode(el: JsonElement?, gson: Gson = Gson()): List<TransverseSecondaryBeam> {
        if (el == null) return emptyList()
        require(el.isJsonArray) { "Transverse secondary beams must be a list" }
        val beams = el.asJsonArray.map { entry ->
            require(entry.isJsonObject) { "A transverse secondary beam is not an object" }
            gson.fromJson(entry, TransverseSecondaryBeam::class.java)
        }
        // These identifiers are only for editing/removing rows, not geometry or an engineering input.
        val reserved = beams.mapNotNull { it.id?.takeIf { id -> id > 0 } }.toMutableSet()
        val seen = hashSetOf<Int>()
        var next = 1
        return beams.map { beam ->
            val id = beam.id
            if (id != null && id > 0 && seen.add(id)) beam else {
                while (next in reserved) next++
                reserved.add(next)
                beam.copy(id = next++)
            }
        }
    }
}
