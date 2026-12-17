package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.SecondarySlabDistribution
import com.civileg.app.domain.entities.SecondarySlabSides
import com.civileg.app.domain.entities.TransverseSecondaryBeam
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The draft that is on a user's phone right now, written before the settings block existed, has to restore its model.
 *
 * The shape below is that older shape: version, nodes, members, loads, slabs and steelFy, with no "settings" key at
 * all. Gson builds FrameDraft without its constructor, so the absent key used to arrive as a null settings value, the
 * page then threw on it, and the throw was swallowed by a catch that returned false - the model and the loads gone in
 * silence. These tests pin the old shape, not a round trip of the new one.
 */
class FrameDraftCodecTest {

    private val draftWithoutSettings = """
        {
          "version": 1,
          "nodes": [
            {"id": 1, "x": 0.0, "y": 0.0, "support": "Pin"},
            {"id": 2, "x": 0.0, "y": 3.4, "support": "Free"},
            {"id": 3, "x": 6.0, "y": 0.0, "support": "Pin"},
            {"id": 4, "x": 6.0, "y": 3.4, "support": "Free"}
          ],
          "members": [
            {"id": 1, "nodeI": 1, "nodeJ": 2, "materialType": "Concrete", "memberType": "Column", "name": "عمود أيمن"},
            {"id": 2, "nodeI": 3, "nodeJ": 4, "materialType": "Concrete", "memberType": "Column", "name": "عمود أيسر"},
            {"id": 3, "nodeI": 2, "nodeJ": 4, "materialType": "Concrete", "memberType": "Beam", "name": "كمرة"}
          ],
          "nodalLoads": [
            {"nodeId": 2, "fx": 0.0, "fy": -40.0, "mz": 0.0, "loadCase": "DL"},
            {"nodeId": 4, "fx": 0.0, "fy": -40.0, "mz": 0.0, "loadCase": "DL"}
          ],
          "memberLoads": [
            {"memberId": 3, "loadType": "UDL", "value": 15.0, "position": 0.0, "loadCase": "DL"}
          ],
          "slabs": [],
          "steelFy": 355.0
        }
    """.trimIndent()

    @Test
    fun aDraftWrittenBeforeTheSettingsBlockRestoresItsModelAndLoads() {
        val read = FrameDraftCodec.decode(draftWithoutSettings)
        assertTrue("the old shape must restore, not fail: $read", read is DraftRead.Restored)
        val model = (read as DraftRead.Restored).draft
        assertEquals("every joint comes back", 4, model.nodes.size)
        assertEquals("every member comes back", 3, model.members.size)
        assertEquals("the member names come back", "عمود أيمن", model.members[0].name)
        assertEquals("the nodal loads come back", 2, model.nodalLoads.size)
        assertEquals("the member load comes back", 1, model.memberLoads.size)
        assertTrue("an old draft has no new objects", model.secondaryBeams.isEmpty())
        assertEquals(15.0, model.memberLoads[0].value, 0.0)
    }

    @Test
    fun aDraftWithNoSettingsTakesTheDefaultsAndSaysSo() {
        val restored = FrameDraftCodec.decode(draftWithoutSettings) as DraftRead.Restored
        assertTrue("the page must be able to say the settings were not restored", restored.settingsDefaulted)
        assertEquals(FrameAnalysisSettings(), restored.draft.settings)
        assertEquals(ColumnBracing.Unbraced, restored.draft.settings.columnBracing)
    }

    @Test
    fun aDraftWithASettingsBlockKeepsWhatTheBlockStates() {
        val withSettings = draftWithoutSettings.replace(
            "\"steelFy\": 355.0",
            "\"steelFy\": 355.0,\n  \"settings\": {\"designCode\": \"ECP\", \"columnBracing\": \"Braced\", \"steelFy\": 355.0}"
        )
        val restored = FrameDraftCodec.decode(withSettings) as DraftRead.Restored
        assertEquals("what the block states is restored", ColumnBracing.Braced, restored.draft.settings.columnBracing)
        assertEquals("and the model still comes back", 3, restored.draft.members.size)
        assertTrue("a block that does not state every key is still reported", restored.settingsDefaulted)
    }

    @Test
    fun aDraftThatIsNotAnObjectFailsWithAReasonRatherThanDisappearing() {
        val read = FrameDraftCodec.decode("not a draft")
        assertTrue(read is DraftRead.Failed)
        assertNotNull((read as DraftRead.Failed).reason)
        assertFalse(read.reason.isBlank())
    }
    @Test
    fun anIncompleteBeamRemainsIncompleteEvenWhenZeroIsValidForSomeFields() {
        val raw = draftWithoutSettings.replace("\"steelFy\"", "\"secondaryBeams\": [{\"memberId\": 3, \"deadSlabKNm2\": 0}], \"steelFy\"")
        val beam = (FrameDraftCodec.decode(raw) as DraftRead.Restored).draft.secondaryBeams.single()
        assertEquals(1, beam.id)
        assertEquals(3, beam.memberId)
        assertEquals(0.0, beam.deadSlabKNm2!!, 0.0)
        assertEquals(null, beam.liveSlabKNm2)
        assertEquals(null, beam.positionM)
        assertEquals(null, beam.slabWidthM)
    }

    @Test
    fun aNewDraftRoundTripsInputsButNeverStoresGeneratedPointLoads() {
        val old = (FrameDraftCodec.decode(draftWithoutSettings) as DraftRead.Restored).draft
        val beam = TransverseSecondaryBeam(1, 3, 0.0, 6.0, 4.0, 250.0, 400.0, 5.0, 2.5,
            SecondarySlabDistribution.TwoWayEcp, SecondarySlabSides.Edge)
        val raw = Gson().toJson(old.copy(secondaryBeams = listOf(beam)))
        val stored = (FrameDraftCodec.decode(raw) as DraftRead.Restored).draft
        assertEquals(beam, stored.secondaryBeams.single())
        assertEquals(old.memberLoads, stored.memberLoads)
        assertTrue(stored.settings.jointTransverseBeams.isEmpty())
        assertTrue(FrameDraftCodec.decode(raw.replace("\"secondaryBeams\":[{", "\"secondaryBeams\":[null,{")) is DraftRead.Failed)
    }
}
