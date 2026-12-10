package com.civileg.app.domain.entities

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A code reference says what the check was traced to. Whether that check was verified is a property of the
 * result - codeAcceptanceComplete and the engine's own assessment - and it is not a phrase inside the string
 * a reader sees. A suffix in the text is read by nobody and cannot be acted on; it only tells the reader the
 * app is unsure without saying which part is unsure.
 */
class CodeReferenceTextTest {

    private fun constantsOf(owner: Class<*>): List<Pair<String, String>> =
        owner.declaredFields
            .filter { it.type == String::class.java }
            .map { "${owner.simpleName}.${it.name}" to (it.get(null) as String) }

    @Test
    fun `no code reference constant carries a verification suffix`() {
        val owners = listOf(
            CodeReference.ECP::class.java,
            CodeReference.ACI::class.java,
            CodeReference.SBC::class.java,
        )
        val offenders = owners
            .flatMap { constantsOf(it) }
            .filter { (_, text) -> text.contains("clause not verified", ignoreCase = true) }
        assertTrue(
            "constants still carrying a verification suffix: ${offenders.map { it.first }}",
            offenders.isEmpty(),
        )
    }
}
