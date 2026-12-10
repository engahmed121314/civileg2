package com.civileg.app.domain.calculations.shearwall

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A null basis must never render as nothing: the SBC and ACI engines leave the basis null, and a blank where the
 * ECP lane shows a basis reads as "no basis needed" rather than "this engine does not state one". The approved
 * wording therefore lives in both locales, and this test pins the exact words so a later edit cannot soften them
 * back into a blank or into a sentence about the app.
 */
class ShearWallBasisNotStatedStringTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")

    private fun stringOf(path: String, key: String): String? {
        val text = File(root, path).readText()
        val m = Regex("""<string name="$key">(.*?)</string>""").find(text) ?: return null
        return m.groupValues[1]
    }

    @Test
    fun theNotStatedBasisIsWordedInBothLocales() {
        val en = stringOf("app/src/main/res/values/strings.xml", "shear_wall_basis_not_stated")
        val ar = stringOf("app/src/main/res/values-ar/strings.xml", "shear_wall_basis_not_stated")
        assertTrue("the English string is missing", en != null)
        assertTrue("the Arabic string is missing", ar != null)
        assertTrue("English wording changed: $en", en == "The design basis is not stated.")
        assertTrue("Arabic wording changed: $ar", ar == "أساس التصميم غير مذكور.")
    }
}
