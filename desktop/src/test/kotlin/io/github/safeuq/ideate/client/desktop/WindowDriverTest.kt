package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.session.ClientSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Self-test of [WindowDriver] on the `smoke` project. Skipped unless `DRIVER_LINK` is set. The Run
 * panel's Rerun button is painted by the backend into the pane's bitmap, so it is clicked at
 * [RERUN_OFFSET_X] × [RERUN_OFFSET_Y] px from the pane's top-left (the icon's centre minus the
 * pane's top-left, both measured off the test's own shot).
 */
class WindowDriverTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/435
   *
   * Hover click and type.
   */
  @Test
  @androidx.compose.runtime.tooling.ComposeToolingApi
  fun hoverClickAndType() {
    val link = System.getenv("DRIVER_LINK")
    assumeTrue(link != null, "DRIVER_LINK is not set")
    val session = ClientSession(JoinLink.parse(requireNotNull(link)), initialFile = null)
    session.start()
    val driver = WindowDriver.open(session)
    try {
      driver.waitUntil(60.seconds, "the project to open") {
        session.state.value.project.projectName != null
      }
      session.runConfiguration("Application.Main")
      driver.waitUntil(60.seconds, "Main's console") { session.state.value.consoles.isNotEmpty() }
      // The panel's buttons change when the run ends, and the backend hides a tooltip then: wait
      // until the Run panel has not changed for 2 s.
      var panel = session.state.value.toolWindowsState.backendViews["Run"]?.panel
      var changedAt = System.nanoTime()
      driver.waitUntil(30.seconds, "the Run panel to settle") {
        val now = session.state.value.toolWindowsState.backendViews["Run"]?.panel
        if (now != panel) {
          panel = now
          changedAt = System.nanoTime()
        }
        System.nanoTime() - changedAt > 2.seconds.inWholeNanoseconds
      }
      driver.screenshot("before-hover")

      // The semantics bounds are in physical px; the helper divides them by the pane's layout
      // density so the point is in the logical coordinates the input events use.
      val rerun = panePoint(driver.window.semanticsOwners, RERUN_OFFSET_X, RERUN_OFFSET_Y)
      driver.move((rerun.x - 30).toInt(), rerun.y.toInt())
      driver.move(rerun.x.toInt(), rerun.y.toInt())
      // The Rerun tooltip is a popup window. It must stay: one Lux dialog with the same id for
      // 3 s (before the fix it was replaced about every 0.75 s).
      driver.waitUntil(10.seconds, "the tooltip's Lux dialog and window") {
        session.state.value.luxDialogs.isNotEmpty() && driver.popupWindows().isNotEmpty()
      }
      val tooltipIds = session.state.value.luxDialogs.map { it.id }
      assertEquals(1, tooltipIds.size, "one tooltip dialog, got $tooltipIds")
      driver.screenshot("hover")
      val start = System.nanoTime()
      val stable = start + 3.seconds.inWholeNanoseconds
      val timeline = mutableListOf<String>()
      var last = tooltipIds
      while (System.nanoTime() < stable) {
        val now = session.state.value.luxDialogs.map { it.id }
        if (now != last)
          timeline +=
            "${(System.nanoTime() - start) / 1_000_000}ms $now windows=${driver.popupWindows().size}"
        last = now
        Thread.sleep(20)
      }
      assertTrue(timeline.isEmpty(), "the tooltip changed from $tooltipIds: $timeline")
      assertTrue(driver.popupWindows().isNotEmpty(), "the tooltip's window closed")

      // A menu goes through WindowPopupHost too. The Project tool window's title: a semantics
      // node with the text "Project", clicked at its centre.
      val projectTitle = nodePoint(driver.window.semanticsOwners, "Project")
      driver.move(projectTitle.x.toInt(), projectTitle.y.toInt())
      driver.waitUntil(10.seconds, "the tooltip to go") {
        session.state.value.luxDialogs.isEmpty() && driver.popupWindows().isEmpty()
      }
      driver.click(projectTitle.x.toInt(), projectTitle.y.toInt())
      driver.waitUntil(10.seconds, "the menu window") { driver.popupWindows().isNotEmpty() }
      driver.screenshot("menu")
      driver.dismissPopups()
      driver.waitUntil(10.seconds, "the menu window to close") { driver.popupWindows().isEmpty() }

      // Keys while the window is not focused: open a file, click into it, type.
      val projectFolder =
        session.state.value.tree.nodes.values
          .first { it.parentId == null && it.path != null }
          .path!!
      val file = "$projectFolder/src/demo/Main.java"
      session.open(file)
      driver.waitUntil(10.seconds, "Main.java in an editor") {
        session.state.value.editors.any { it.path == file }
      }
      val before = session.state.value.editors.first { it.path == file }.text
      // The editor view renders after the backend opens the file: without the settle the click
      // below landed on the empty background twice on 2026-12-09 and the typing went nowhere.
      Thread.sleep(2_000)
      // The editor's own text carries no semantics and a click on the tab focuses the tab, not
      // the document, so the click lands in the code area — right of the Project panel (x 414),
      // below the tab strip — on the second line of the file (the caret and the typing below
      // verified with it, 2026-12-09).
      driver.click(600, 160)
      driver.type("Q")
      driver.waitUntil(10.seconds, "the typed character in the document") {
        session.state.value.editors.first { it.path == file }.text.length == before.length + 1
      }
      driver.screenshot("typed")

      // A tool window button: the Terminal stripe button opens a terminal tab. The stripe button
      // carries the content description "Terminal", but the main toolbar's buttons can too, so it
      // is the one on the left edge (the rule `RunTabsLiveTest`'s stripeIndex applies). The stripe
      // fills in as the backend lists the windows: wait for it to appear, then settle as
      // openStripe does before clicking, at the node's centre (LuxPaneClicks.stripeCenter).
      driver.waitUntil(40.seconds, "the Terminal stripe button") {
        stripeCenter(driver.window.semanticsOwners, "Terminal") != null
      }
      Thread.sleep(1_500)
      val terminal = requireNotNull(stripeCenter(driver.window.semanticsOwners, "Terminal"))
      driver.click(terminal.x.toInt(), terminal.y.toInt())
      driver.waitUntil(30.seconds, "a terminal tab") { session.state.value.terminals.isNotEmpty() }
      driver.screenshot("terminal")
    } finally {
      driver.close()
      session.stop()
    }
  }

  /**
   * The Rerun glyph's centre minus the Run pane's top-left in logical px: the glyph centre (61.75,
   * 589.5) and the pane's top-left (41, 572.5), both read off the same `smoke` shot
   * (out/before-hover-0.png, a 2400 × 1600 capture of the 1200 × 800 window, 2026-12-09).
   */
  private companion object {
    const val RERUN_OFFSET_X = 21f
    const val RERUN_OFFSET_Y = 17f
  }
}
