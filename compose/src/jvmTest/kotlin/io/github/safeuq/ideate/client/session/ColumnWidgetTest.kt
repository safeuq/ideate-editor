package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The status bar in column selection mode.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/660
 */
class ColumnWidgetTest {
  private fun widget(id: String, text: String?) = StatusWidget(id, text, null, null)

  /** `ColumnSelectionModePanel` stands left of the caret's position, as in JetBrains Client. */
  @Test
  fun columnStandsFirst() {
    val widgets = listOf("Position", "LineSeparator").map { widget(it, it) }
    assertEquals(
      listOf("Column", "Position", "LineSeparator"),
      withColumnWidget(widgets).map { it.text },
    )
    assertEquals("Column selection mode", withColumnWidget(emptyList()).single().tooltip)
  }

  @Test
  fun theIndentIsReadFromItsWidget() {
    fun indent(text: String?) = indentOf(listOf(widget("CodeStyleStatusBarWidget", text)))
    assertEquals(2, indent("2 spaces"))
    assertEquals(1, indent("1 space"))
    assertEquals(null, indent("Tab"))
    assertEquals(null, indent(null))
    assertEquals(null, indentOf(emptyList()))
    fun tabs(text: String?) = indentsWithTabs(listOf(widget("CodeStyleStatusBarWidget", text)))
    assertEquals(listOf(true, false, false), listOf(tabs("Tab"), tabs("4 spaces"), tabs(null)))
  }
}
