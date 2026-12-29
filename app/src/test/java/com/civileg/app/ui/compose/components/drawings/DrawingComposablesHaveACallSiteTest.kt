package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every drawing composable the app declares is called from the app.
 *
 * Why this exists: the beam page stopped drawing `ProfessionalBeamDrawing` and renders the exported sheet instead, and a
 * test forbids it from coming back - but the composable stayed in the tree with no call site in `app/src/main` and only
 * two tests touching it. A sweep for drawing sites then counted eight of its guards as page surface and aimed a whole
 * patch order at a file no reader can see. Dead code reads as surface, and the count it produces is wrong in the
 * expensive direction: it invents work and it hides the fact that a page has no drawing at all.
 *
 * The rule is the app's call sites and not the module's: a composable called only from a test is still dead in the app,
 * which is exactly the shape `ProfessionalBeamDrawing` has.
 *
 * The allow-list carries a reason per entry and may only shrink. An entry whose composable has gained a call site fails
 * the test, so the list cannot outlive the condition it documents.
 */
class DrawingComposablesHaveACallSiteTest {

    /**
     * Drawing composables that are declared and not called, with the reason each one is still here.
     *
     * Only ever remove a line: a new entry means new dead code, which is the thing this test exists to stop.
     */
    private val knownDead = mapOf(
        "ProfessionalBeamDrawing" to
            "the beam page draws the exported sheet (BeamScreen uses DxfSheetView and BeamPageDrawsTheExportedSheetTest " +
            "forbids the Compose one); the file stays until the removal is approved, and it is not page surface"
    )

    private fun root(): File {
        val candidates = listOf(File("app/src/main"), File("src/main"))
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("app/src/main not found from " + File(".").absolutePath)
    }

    private fun sourceFiles(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    /** Top-level `fun NameDrawing(` declarations: a page drawing is a composable, and these are the ones that look like one. */
    private fun declaredDrawings(file: File): List<String> =
        Regex("^fun ([A-Za-z0-9_]+Drawing)\\(", RegexOption.MULTILINE)
            .findAll(file.readText())
            .map { it.groupValues[1] }
            .toList()

    @Test
    fun `a drawing composable with no call site in the app is named`() {
        val main = root()
        val all = sourceFiles(main)
        val drawingDirs = all.filter { it.parentFile.name == "drawings" }
        val dead = mutableListOf<String>()

        for (file in drawingDirs) {
            for (name in declaredDrawings(file)) {
                val calledElsewhere = all.any { other ->
                    other != file && Regex("\\b" + Regex.escape(name) + "\\(").containsMatchIn(other.readText())
                }
                if (!calledElsewhere && !knownDead.containsKey(name)) dead += "$name (${file.name})"
            }
        }

        assertTrue(
            "dead code reads as surface: these drawing composables are declared and called from nowhere in app/src/main, " +
                "so a sweep or an order that counts them is counting a file no reader sees. Either wire them or add them " +
                "to knownDead with the reason: $dead",
            dead.isEmpty()
        )
    }

    @Test
    fun `the allow-list does not outlive the condition it documents`() {
        val main = root()
        val all = sourceFiles(main)
        val stale = mutableListOf<String>()

        for ((name, _) in knownDead) {
            val declaring = all.firstOrNull { declaredDrawings(it).contains(name) }
                ?: run { stale += "$name (declared nowhere)"; return@run }
            val calledElsewhere = all.any { other ->
                other != declaring && Regex("\\b" + Regex.escape(name) + "\\(").containsMatchIn(other.readText())
            }
            if (calledElsewhere) stale += name
        }

        assertTrue(
            "these entries in knownDead now have a call site or no longer exist, so the allow-list is out of date and " +
                "may only shrink: $stale",
            stale.isEmpty()
        )
    }
}
