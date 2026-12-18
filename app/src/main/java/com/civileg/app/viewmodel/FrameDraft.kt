package com.civileg.app.viewmodel

import com.civileg.app.db.FrameSettingsCodec
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.MemberLoad
import com.civileg.app.domain.entities.NodalLoad
import com.civileg.app.domain.entities.SlabPanel
import com.google.gson.Gson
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
    val steelFy: Double = 355.0
)

/** What reading a stored draft produced: the draft, or why it could not be read. */
internal sealed class DraftRead {
    data class Restored(val draft: FrameDraft, val decodedSettings: FrameSettingsCodec.Decoded) : DraftRead() {
        val settingsDefaulted: Boolean get() = decodedSettings.needsReview
    }
    data class Failed(val reason: String) : DraftRead()
}

internal object FrameDraftCodec {
    /** Preserve what still needs review through autosave; never serialize guessed values as confirmed inputs. */
    fun encode(draft: FrameDraft, unconfirmedKeys: Collection<String> = emptyList(), gson: Gson = Gson()): String {
        val root = gson.toJsonTree(draft).asJsonObject
        val settings = JsonParser.parseString(FrameSettingsCodec.encode(draft.settings)).asJsonObject
        unconfirmedKeys.forEach { settings.remove(it) }
        root.add(FrameSettingsCodec.KEY, settings)
        return root.toString()
    }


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
        val draft = runCatching { gson.fromJson(root.deepCopy().apply { remove(FrameSettingsCodec.KEY) }, FrameDraft::class.java) }.getOrNull()
            ?: return DraftRead.Failed("the stored draft could not be read as a frame model")
        val settingsRaw = root.get(FrameSettingsCodec.KEY)?.toString()
        val decoded = FrameSettingsCodec.decode(settingsRaw)
        return DraftRead.Restored(
            draft = draft.copy(settings = decoded.settings),
            decodedSettings = decoded
        )
    }
}
