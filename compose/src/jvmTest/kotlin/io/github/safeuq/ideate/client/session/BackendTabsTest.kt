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
