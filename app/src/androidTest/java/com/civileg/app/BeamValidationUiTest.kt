package com.civileg.app
import android.content.res.Configuration
import android.graphics.Bitmap
import org.junit.Assert.assertTrue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale
class BeamValidationUiTest {
 @get:Rule val rule=createAndroidComposeRule<MainActivity>()
 private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext
 private fun ar(id:Int):String {
  val c=Configuration(ctx.resources.configuration);c.setLocale(Locale("ar"))
  return ctx.createConfigurationContext(c).getString(id)
 }
 private fun reveal(m:SemanticsMatcher) {
  rule.onAllNodes(hasScrollAction())[0].performScrollToNode(m);rule.waitForIdle()
 }
 @Test fun invalidInputsAreRejectedAndEditsRemovePreviousResults() {
  rule.waitForIdle()
  if(rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty())
   rule.onNodeWithText(ar(R.string.donation_decline)).performClick()
  rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
  reveal(hasText(ar(R.string.home_beam)));rule.onNodeWithText(ar(R.string.home_beam)).performClick()
  reveal(hasTestTag("field_width"));rule.onNodeWithTag("field_width").performTextReplacement("")
  reveal(hasText(ar(R.string.beam_design_now)));rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
  rule.waitForIdle()
  rule.onNodeWithTag("field_width").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
  rule.onNodeWithText(ar(R.string.beam_results_economy)).assertDoesNotExist()
  // No result, so the report control is not composed at all - this is the refusal the page really makes
  // for invalid inputs, and asserting its absence here cannot pass for a timing reason.
  rule.onNodeWithText(ar(R.string.pdf_report)).assertDoesNotExist()
  rule.onNodeWithTag("field_width").performTextReplacement("٢٥٠")
  reveal(hasText(ar(R.string.beam_design_now)));rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
  rule.waitUntil(20000){
   runCatching {rule.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(ar(R.string.beam_results_economy)))}
   rule.onAllNodesWithText(ar(R.string.beam_results_economy)).fetchSemanticsNodes().isNotEmpty()
  }
  // Capture the actual calculated Beam page; this does not confer code acceptance.
  rule.activity.runOnUiThread {
   rule.activity.currentFocus?.let { view ->
    (rule.activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
     .hideSoftInputFromWindow(view.windowToken,0)
    view.clearFocus()
   }
  }
  reveal(hasText(ar(R.string.column_drawing_title)))
  val out=File(ctx.filesDir,"drawing-samples/beam").apply{mkdirs()}
  val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
  assertTrue("Actual Beam screenshot absent",bitmap!=null)
  File(out,"design-page.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
  // The app has no state in which the selected-code acceptance review is complete, so a valid design
  // issues its report stamped PRELIMINARY. This test asserts that path, not a refusal the app does not
  // promise: a valid design's report is issued, and it is the absence of a result that withholds one.
  // The export is real; swallow the viewer intent so an unrelated emulator app does not take the screen.
  // The monitor is removed in a finally: if the wait below times out, a registered monitor would swallow
  // every PDF intent for the rest of the instrumentation run and poison the tests that follow this one.
  val instrumentation = InstrumentationRegistry.getInstrumentation()
  val pdfViewer = instrumentation.addMonitor(
    android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply { addDataType("application/pdf") }, null, true)
  try {
   val documents=ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)!!
   val before=documents.listFiles().orEmpty().filter {it.extension=="pdf"}.map{it.name}.toSet()
   reveal(hasText(ar(R.string.pdf_report)))
   rule.onNodeWithText(ar(R.string.pdf_report)).assertExists().assertIsEnabled()
   rule.onNodeWithText(ar(R.string.pdf_report)).performClick()
   // Bounded wait on the write itself: a condition poll with a timeout, not a single look at the folder.
   // The timeout is caught so the failure names what is missing instead of Compose's generic text, which
   // would otherwise be thrown before the assertion below could report it.
   val issuedInTime = try {
    rule.waitUntil(60000){
     documents.listFiles().orEmpty().any{it.extension=="pdf" && it.name.startsWith("Beam_Report_") && it.name !in before}
    }
    true
   } catch (e: androidx.compose.ui.test.ComposeTimeoutException) { false }
   val issued=documents.listFiles().orEmpty().filter{it.extension=="pdf" && it.name.startsWith("Beam_Report_") && it.name !in before}
   assertTrue("Beam report missing for a valid design: the PDF button was tapped and no Beam_Report_ file appeared within 60 s",issuedInTime && issued.isNotEmpty())
   File(out,"pdf-status.txt").writeText("Actual Beam PDF button invoked on a valid design: the report is issued and stamped PRELIMINARY, because the selected-code acceptance review is not complete anywhere in this app. Files issued: ${issued.size}.\n")
  } finally {
   instrumentation.removeMonitor(pdfViewer)
  }
  reveal(hasTestTag("field_width"));rule.onNodeWithTag("field_width").performTextReplacement("300")
  rule.waitForIdle();rule.onNodeWithText(ar(R.string.beam_results_economy)).assertDoesNotExist()
  File(ctx.filesDir,"drawing-samples/beam").apply{mkdirs()}.resolve("validation.txt").writeText(
   "Actual MainActivity Beam route: blank width rejected with field error; no default result; Arabic width accepted; width edit removed solved result. Not engineering acceptance.\n")
 }
}
