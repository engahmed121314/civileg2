package com.civileg.app.ui.compose.screens

import com.civileg.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * What the strip and raft cards read in the verdict slot. The state that matters is the one the plain
 * user is in: he never opens the advanced panel, so Es and K are absent and the rigidity check cannot
 * be assessed. That headline reports the checks that ran; it never asks him for an input the page did
 * not offer, and it never claims the design is safe.
 */
class FootingRigidityHeadlineTest {

    private val promptIds = setOf(
        R.string.strip_rigidity_enter_esoil_k, R.string.strip_rigidity_enter_esoil, R.string.strip_rigidity_enter_k,
        R.string.raft_rigidity_enter_esoil_k, R.string.raft_rigidity_enter_esoil, R.string.raft_rigidity_enter_k
    )

    @Test
    fun `strip with the panel closed and the checks passing reports the checks that ran`() {
        val res = stripHeadlineRes(
            advancedOpen = false, isSafe = false, checksOk = true, notRigid = false,
            krNull = true, needsK = true, betaNull = true
        )
        assertEquals(R.string.footing_safe_review, res)
        assertNotEquals(R.string.raft_safe, res)
    }

    @Test
    fun `strip with the panel closed never asks for a soil modulus`() {
        for (checksOk in listOf(true, false)) {
            for (notRigid in listOf(true, false)) {
                val res = stripHeadlineRes(
                    advancedOpen = false, isSafe = false, checksOk = checksOk, notRigid = notRigid,
                    krNull = true, needsK = true, betaNull = true
                )
                assertEquals("closed panel printed an enter-Es prompt", false, res in promptIds)
            }
        }
    }

    @Test
    fun `strip with the panel open still names the input the check waits for`() {
        assertEquals(
            R.string.strip_rigidity_enter_esoil_k,
            stripHeadlineRes(true, false, true, false, krNull = true, needsK = true, betaNull = true)
        )
        assertEquals(
            R.string.strip_rigidity_enter_esoil,
            stripHeadlineRes(true, false, true, false, krNull = true, needsK = false, betaNull = true)
        )
    }

    @Test
    fun `a failed check outranks everything and a failed rigidity keeps its own line`() {
        assertEquals(
            R.string.raft_unsafe,
            stripHeadlineRes(false, isSafe = false, checksOk = false, notRigid = false, krNull = true, needsK = true, betaNull = true)
        )
        assertEquals(
            R.string.strip_rigidity_not_rigid,
            stripHeadlineRes(false, isSafe = false, checksOk = true, notRigid = true, krNull = false, needsK = true, betaNull = false)
        )
        assertEquals(
            R.string.raft_rigidity_not_rigid,
            raftHeadlineRes(false, isSafe = false, checksOk = true, notRigid = true, krNull = false, needsK = true, betaNull = false)
        )
    }

    @Test
    fun `raft with the panel closed reads the same narrower wording as strip`() {
        assertEquals(
            R.string.footing_safe_review,
            raftHeadlineRes(false, false, true, false, krNull = true, needsK = true, betaNull = true)
        )
        assertEquals(
            R.string.raft_rigidity_enter_esoil_k,
            raftHeadlineRes(true, false, true, false, krNull = true, needsK = true, betaNull = true)
        )
    }
}
