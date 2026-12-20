package com.civileg.app.ui.compose.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strip and raft cards print one headline where the verdict belongs. On a design given only the
 * simple set that headline was the enter-Es prompt, because the page fell through to it when the
 * rigidity check could not be assessed - a sentence standing in a number's slot, asking the user for
 * an input he was never offered. Es and K move behind the advanced panel, and the prompt moves with
 * them: with the panel closed the headline reports the checks that ran, never an input.
 */
class FootingRigidityHeadlineSourceTest {

    private fun source(name: String): String {
        val tried = listOf(
            File("src/main/java/com/civileg/app/ui/compose/screens/$name"),
            File("app/src/main/java/com/civileg/app/ui/compose/screens/$name")
        )
        val found = tried.firstOrNull { it.exists() }
            ?: error("$name not found; tried ${tried.joinToString { it.absolutePath }}")
        return found.readText()
    }

    @Test
    fun `the strip card headline cannot ask for a soil modulus the user was not offered`() {
        val src = source("StripFoundationScreen.kt")
        assertFalse(
            "StripFoundationScreen.kt still chooses an enter-Es/K string itself, so the card headline can " +
                "print an instruction where the verdict belongs when the advanced panel is closed",
            src.contains("rigidity_enter")
        )
        assertTrue(
            "StripFoundationScreen.kt does not gate the soil-stiffness inputs behind a panel flag, so Es and K " +
                "are still asked for on the plain page",
            src.contains("showSoilStiffness")
        )
    }

    @Test
    fun `the raft card headline cannot ask for a soil modulus the user was not offered`() {
        val src = source("RaftFoundationScreen.kt")
        assertFalse(
            "RaftFoundationScreen.kt still chooses an enter-Es/K string itself, so the card headline can " +
                "print an instruction where the verdict belongs when the advanced panel is closed",
            src.contains("rigidity_enter")
        )
        assertTrue(
            "RaftFoundationScreen.kt does not gate the soil-stiffness inputs behind a panel flag, so Es and K " +
                "are still asked for on the plain page",
            src.contains("showSoilStiffness")
        )
    }
}
