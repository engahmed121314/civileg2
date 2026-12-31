package com.civileg.app
import android.content.res.Configuration
import android.graphics.Bitmap
import org.junit.Assert.assertNotNull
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
 /** The PDF viewer monitor. It is installed before the export click and has to stay installed until the last step has
  *  read the compose tree: the report is written before the open intent is fired, so a monitor removed the moment the
  *  file appears can be gone before the intent arrives. The viewer then opens, the app is backgrounded, and the next read
  *  of the tree finds no hierarchy (run 47471682019: the PDF assertions passed, then :126 threw "No compose hierarchies
  *  found in the app"). Removed after every outcome, so it never leaks into the next test in the same instrumentation. */
 private var viewer:android.app.Instrumentation.ActivityMonitor?=null
 @org.junit.After fun dropViewerMonitor() {
  viewer?.let {InstrumentationRegistry.getInstrumentation().removeMonitor(it)}
  viewer=null
 }
 private val ctx get()=InstrumentationRegistry.getInstrumentation().targetContext
 private fun ar(id:Int):String {
  val c=Configuration(ctx.resources.configuration);c.setLocale(Locale("ar"))
  return com.civileg.app.utils.BidiText.isolateReferences(ctx.createConfigurationContext(c).getString(id))
 }
 /** A Beam_Report_ PDF created after [before] that is fully written (ends with the PDF end marker). */
 private fun newBeamPdf(dir:File,before:Set<String>):File? =
  dir.listFiles().orEmpty()
   .filter {it.extension=="pdf" && it.name.startsWith("Beam_Report_") && it.name !in before && it.length()>1000}
   .sortedByDescending {it.lastModified()}
   .firstOrNull {runCatching {check(it.readBytes().takeLast(1024).toByteArray().toString(Charsets.ISO_8859_1).contains("%%EOF"))}.isSuccess}
 /** Wait through rule.waitUntil, not a plain sleep: the click handler awaits Compose frames (captureToAndroidBitmap), and under the
  *  Compose test rule those frames only advance while the test thread is inside the rule's idle/clock sync. A sleeping test thread
  *  starved it for the full wait (run c844a233: capture 60165 ms, then PDF written in ~70 ms). */
 private fun awaitNewBeamPdf(dir:File,before:Set<String>,ms:Long):File? {
  var f:File?=null
  runCatching {rule.waitUntil(ms) {f=newBeamPdf(dir,before);f!=null}}
  return f ?: newBeamPdf(dir,before)
 }
 private fun pdfText(f:File):String=com.itextpdf.kernel.pdf.PdfDocument(com.itextpdf.kernel.pdf.PdfReader(f.absolutePath)).use {d->
  (1..d.numberOfPages).joinToString("\n") {com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor.getTextFromPage(d.getPage(it))}
 }.replace(Regex("\\s+")," ")
 /** Evidence for a missing PDF: directory listing with sizes and file tails, button state, error text, app logcat. */
 private var pdfClicks=0
 private fun diag(dir:File,before:Set<String>):String {
  val sb=StringBuilder()
  sb.append("documents=").append(dir.absolutePath).append("\n")
  dir.listFiles().orEmpty().sortedBy {it.name}.forEach {f->
   val tail=if(f.extension=="pdf" && f.name.startsWith("Beam_Report_")) runCatching {String(f.readBytes().takeLast(60).toByteArray(),Charsets.ISO_8859_1).replace(Regex("[^\\x20-\\x7e]"),".")}.getOrDefault("?") else ""
   sb.append(f.name).append(" size=").append(f.length()).append(" new=").append(f.name !in before).append(" tail=").append(tail).append("\n")
  }
  sb.append("pdfClicks=").append(pdfClicks).append("\n")
  val docs=ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)
  sb.append("getExternalFilesDir(DOCUMENTS)=").append(docs?.absolutePath).append(" same_as_listed=").append(docs?.absolutePath==dir.absolutePath).append("\n")
  sb.append("cacheDir=").append(ctx.cacheDir.absolutePath).append("\n")
  listOfNotNull(docs,ctx.cacheDir).forEach {d->
   sb.append("-- ls ").append(d.absolutePath).append("\n")
   d.listFiles().orEmpty().sortedBy {it.name}.forEach {f->sb.append("  ").append(f.name).append(" size=").append(f.length()).append("\n")}
  }
  val btn=rule.onAllNodesWithText(ar(R.string.pdf_report)).fetchSemanticsNodes()
  sb.append("pdf_report nodes=").append(btn.size).append(" disabled=").append(btn.map {it.config.contains(SemanticsProperties.Disabled)}).append("\n")
  val progress=runCatching {rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),useUnmergedTree=true).fetchSemanticsNodes().size}.getOrElse {-1}
  sb.append("loading_indicators(ProgressBarRangeInfo, unmerged)=").append(progress).append("\n")
  sb.append("beam_pdf_error shown=").append(rule.onAllNodesWithText(ar(R.string.beam_pdf_error)).fetchSemanticsNodes().isNotEmpty()).append("\n")
  fun sh(cmd:String)=runCatching {
   android.os.ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)).bufferedReader().readText()
  }.getOrElse {"unavailable: "+it}
  val pid=android.os.Process.myPid()
  sb.append("--- logcat app pid=").append(pid).append(" last 200, unfiltered ---\n").append(sh("logcat -d --pid="+pid+" -t 200")).append("\n")
  sb.append("--- logcat BeamExportDiag markers ---\n").append(sh("logcat -d -s BeamExportDiag:V")).append("\n")
  return sb.toString()
 }
 private fun reveal(m:SemanticsMatcher) {
  // The export ACTION_VIEW can transiently remove the compose hierarchy (viewer in front / recreate).
  // Press Back only when no scrollable hierarchy is present, then retry the scroll until it lands.
  rule.waitUntil(SampleKit.COMPOSE_WAIT_MS){
   if(runCatching{rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()}.getOrDefault(emptyList()).isEmpty()){
    runCatching{InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)}
    false
   }else runCatching{rule.onAllNodes(hasScrollAction())[0].performScrollToNode(m);true}.getOrDefault(false)
  }
  rule.waitForIdle()
 }
 @Test fun invalidInputsAreRejectedAndEditsRemovePreviousResults() {
  rule.waitForIdle()
  val documents=ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)!!
  val beforeAll=documents.listFiles().orEmpty().filter {it.extension=="pdf"}.map{it.name}.toSet()
  if(rule.onAllNodesWithText(ar(R.string.donation_decline)).fetchSemanticsNodes().isNotEmpty())
   rule.onNodeWithText(ar(R.string.donation_decline)).performClick()
  rule.onNodeWithText(ar(R.string.nav_design_hub)).performClick()
  reveal(hasText(ar(R.string.home_beam)));rule.onNodeWithText(ar(R.string.home_beam)).performClick()
  reveal(hasTestTag("field_width"));rule.onNodeWithTag("field_width").performTextReplacement("")
  reveal(hasText(ar(R.string.beam_design_now)));rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
  rule.waitForIdle()
  rule.onNodeWithTag("field_width").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
  rule.onNodeWithText(ar(R.string.beam_results_economy)).assertDoesNotExist()
  // Invalid input: the Design click clears the result (BeamScreen onClick -> clearResult), the PDF button lives
  // inside the result block, and BeamViewModel.exportToPdf returns when the result is null. No PDF can exist.
  rule.onNodeWithText(ar(R.string.pdf_report)).assertDoesNotExist()
  assertTrue("Invalid Beam input issued a PDF",documents.listFiles().orEmpty().none{it.extension=="pdf" && it.name.startsWith("Beam_Report_") && it.name !in beforeAll})
  rule.onNodeWithTag("field_width").performTextReplacement("٢٥٠")
  // The beam page opens with no steel grade chosen, so the design refuses until one is picked.
  BeamGradePicker.select(rule)
  reveal(hasText(ar(R.string.beam_design_now)));rule.onNodeWithText(ar(R.string.beam_design_now)).performClick()
  rule.waitUntil(SampleKit.COMPOSE_WAIT_MS){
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
  // Selected-code acceptance is incomplete here. BeamViewModel.exportToPdf still writes the report, on an IO
  // coroutine, stamped PRELIMINARY; it must never read as compliant. Wait for the file instead of
  // asserting absence: waitForIdle does not wait for that coroutine, so absence was a race against it.
  val before=documents.listFiles().orEmpty().filter {it.extension=="pdf"}.map{it.name}.toSet()
  // The app opens the finished PDF in a viewer; swallow that intent so the app stays in front for the steps below.
  viewer=InstrumentationRegistry.getInstrumentation().addMonitor(
   android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply {addDataType("application/pdf")},null,true)
  reveal(hasText(ar(R.string.pdf_report)));pdfClicks++;rule.onNodeWithText(ar(R.string.pdf_report)).performClick()
  // One value for the wait and for both sentences below. Nothing behavioural changes here - this wait already honoured
  // 60 s in a single window - the number is simply no longer written beside the value it describes.
  val pdfWindowMs=60_000L
  val pdf=awaitNewBeamPdf(documents,before,pdfWindowMs)
  val issued=pdf ?: run {
   val d=diag(documents,before)
   runCatching {File(out,"pdf-status.txt").writeText("NO COMPLETED PDF within ${pdfWindowMs / 1000}s\n"+d)}
   throw AssertionError("Incomplete-acceptance Beam issued no completed PDF within ${pdfWindowMs / 1000}s\n"+d.take(2500)+"\n...\n"+d.takeLast(4000))
  }
  val text=pdfText(issued)
  // The band splits the pending case in two, and this beam report is the first sentence: the review is incomplete
  // because checks did not run, not because the standing basis hedge is what keeps it unconfirmed. BeamViewModel
  // carries each check's notAssessed flag onto the result the report reads, so a row that never ran reaches the band
  // as itself - the premise this test used to rely on ("no not-assessed row, so 'some checks did not run' cannot
  // print") is gone with that mapping, and the assertion follows the sentence that now carries the warning. The
  // names inside the parentheses are the engine's, so they are asserted as present, not as a fixed list.
  val statusLine=Regex("STATUS: [A-Z][^.]*").find(text)?.value ?: "no STATUS line at all"
  val band=Regex("STATUS: PRELIMINARY - SOME CHECKS DID NOT RUN \\(([^)]*)\\)").find(text)
  assertNotNull("Beam PDF has no preliminary status banner naming the checks that did not run; the band reads \"$statusLine\"",band)
  val named=band!!.groupValues[1].trim()
  assertTrue("the band names no check, so it withholds the reason it promises below: \"$named\"",named.isNotEmpty())
  // The sentence this used to forbid no longer exists anywhere: the SAFE band now says what was verified rather
  // than claiming the design complies. Forbidding the band itself keeps the guarantee - an incomplete acceptance
  // must not print a SAFE verdict, whatever words the SAFE verdict uses.
  assertTrue("Beam PDF claims a SAFE verdict while acceptance is incomplete",!text.contains("STATUS: SAFE"))
  File(out,"pdf-status.txt").writeText("Actual Beam PDF button invoked. PDF issued (${issued.name}) with the status band reading \"STATUS: PRELIMINARY - SOME CHECKS DID NOT RUN ($named)\"; no compliance claim. Not engineering acceptance.\n")
  // The last step reads the compose tree through the activity's window, so the activity has to be the resumed one when it
  // runs. Waiting on the activity names that precondition instead of failing later with a missing hierarchy.
  rule.waitUntil(SampleKit.COMPOSE_WAIT_MS) {rule.activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)}
  reveal(hasTestTag("field_width"));rule.onNodeWithTag("field_width").performTextReplacement("300")
  rule.waitForIdle();rule.onNodeWithText(ar(R.string.beam_results_economy)).assertDoesNotExist()
  File(ctx.filesDir,"drawing-samples/beam").apply{mkdirs()}.resolve("validation.txt").writeText(
   "Actual MainActivity Beam route: blank width rejected with field error; no default result; Arabic width accepted; width edit removed solved result. Not engineering acceptance.\n")
 }
}
