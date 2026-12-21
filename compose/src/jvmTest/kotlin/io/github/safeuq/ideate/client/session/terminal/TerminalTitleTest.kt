package io.github.safeuq.ideate.client.session.terminal

import kotlin.test.Test
import kotlin.test.assertEquals

/** The four rows of the tab title table (spec 2.2), plus the cut of a long program title. */
class TerminalTitleTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/261
   *
   * Follows the table of spec section 2.2.
   */
  @Test
  fun followsTheTableOfSpecSection2_2() {
    assertEquals("Local", terminalTabTitle(null, null, null))
    assertEquals("Remote", terminalTabTitle(null, null, "Remote"))
    assertEquals(
      "vim build.gradle.kts",
      terminalTabTitle(null, "vim build.gradle.kts", "Remote"),
    )
    assertEquals("Server", terminalTabTitle("Server", "vim build.gradle.kts", "Remote"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/261
   *
   * Cuts along program title in the middle to 30 characters.
   */
  @Test
  fun cutsALongProgramTitleInTheMiddleTo30Characters() {
    val title = terminalTabTitle(null, "user@host:~/a/very/long/path/to/some/project/folder", null)
    assertEquals("user@host:~/a/…/project/folder", title)
    assertEquals(30, title.length)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A new IJent tab's name is the first free one, as `createDefaultTabName` picks it.
   */
  @Test
  fun aNewTabTakesTheFirstFreeName() {
    assertEquals("Remote", uniqueTabName("Remote", listOf("Local")))
    assertEquals("Remote (2)", uniqueTabName("Remote", listOf("Remote")))
    assertEquals("Remote (3)", uniqueTabName("Remote", listOf("Remote", "Remote (2)")))
    assertEquals("Remote (2)", uniqueTabName("Remote", listOf("Remote", "Remote (3)")))
  }
}
