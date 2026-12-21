package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The column result states its own stirrups, and the entity's declared default is not left to stand in for them.
 *
 * `StirrupReinforcement` declares `description: String = "5Φ8/m'"` (CalculatorEngine.kt:189). The column path built the
 * object without passing one, so that default printed on every column report - a bar the design never chose, on a
 * printed sheet, beside a drawing that printed the right one. The beam path already builds its own.
 *
 * This is a source guard because the construction site is inside CalculatorEngine, which does not compile in the
 * sandbox this was written in; ColumnStirrupTextTest carries the behaviour and runs anywhere.
 */
class ColumnStirrupsStateTheirOwnBarTest {

    private fun engine(): String {
        val candidates = listOf(
            File("src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt"),
            File("app/src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt"),
            File("../app/src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "CalculatorEngine was not found from " + File(".").absolutePath +
                    "; looked in " + candidates.joinToString { it.absolutePath }
            )
        return file.readText()
    }

    @Test
    fun `the column's stirrups carry a description built from their own numbers`() {
        val text = engine()
        assertTrue(
            "the column's StirrupReinforcement must pass description = columnStirrupText(...); without it the declared " +
                "default \"5Φ8/m'\" prints on every column report",
            text.contains("description = columnStirrupText(")
        )
    }
}
