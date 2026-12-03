package io.github.safeuq.ideate.client.ui

import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Settings' tree (wide selection) paints no hover, as JetBrains Client's; other trees do. */
class TreeRowHighlightTest {
  @Test
  fun hoverOnlyWithoutWideSelection() {
    assertEquals(
      Islands.treeHover,
      treeRowHighlight(false, true, hovered = true, wideSelection = false),
    )
    assertNull(treeRowHighlight(false, true, hovered = true, wideSelection = true))
    assertEquals(
      Islands.selectionBackground,
      treeRowHighlight(true, true, hovered = true, wideSelection = true),
    )
  }
}
