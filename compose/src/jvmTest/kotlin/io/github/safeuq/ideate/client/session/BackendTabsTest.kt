package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Run window's tabs: a `BeTab` per run, named after its configuration. */
class BackendTabsTest {
  private fun tab(name: String, closeable: Boolean) =
    BeTab(BeLabel(false).also { it.text.value = name }, BeLabel(false), closeable)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/261
   *
   * Tab names follow the backend's tabs.
   */
  @Test
  fun tabNamesFollowTheBackendTabs() {
    assertEquals(listOf("Main", "Slow"), tabNames(listOf(tab("Main", true), tab("Slow", false))))
    assertEquals(emptyList(), tabNames(emptyList()))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/879
   *
   * Analyze > Data Flow from Here names its tab in HTML, and the tab showed the tags. A name that
   * only contains "<" stays as it is.
   */
  @Test
  fun anHtmlNameShowsItsText() {
    val html = "<html><body>field <b><code>side</code></b></body></html>"
    val names = listOf(html, "Usages of List<String>", "a < b &amp; <b>c</b>")
    assertEquals(
      listOf("field side", "Usages of List<String>", "a < b &amp; <b>c</b>"),
      tabNames(names.map { tab(it, closeable = true) }),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/174
   *
   * A single tab without a name shows no tab label.
   */
  @Test
  fun aSingleTabWithoutANameShowsNoTabLabel() {
    assertFalse(BackendToolWindowView(tabs = listOf("")).hasTabLabels())
    assertTrue(BackendToolWindowView(tabs = listOf("Main")).hasTabLabels())
    assertTrue(BackendToolWindowView(tabs = listOf("Main", "Slow")).hasTabLabels())
  }
}
