package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Editor tab close button visibility: shown only when selected or hovered, matching IntelliJ's
 * `ActionPanel.paint` which hides it on unselected, unhovered, non-modified, unpinned tabs. Ideate
 * has no modified state for editors.
 */
class EditorTabCloseButtonTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/355
   *
   * Shown when selected or hovered.
   */
  @Test
  fun shownWhenSelectedOrHovered() {
    // Selected but not hovered → visible
    assertTrue(editorTabShowsClose(selected = true, hovered = false))
    // Hovered but not selected → visible
    assertTrue(editorTabShowsClose(selected = false, hovered = true))
    // Both selected and hovered → visible
    assertTrue(editorTabShowsClose(selected = true, hovered = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/355
   *
   * Hidden when neither selected nor hovered.
   */
  @Test
  fun hiddenWhenNeitherSelectedNorHovered() {
    // Unselected and unhovered → hidden
    assertFalse(editorTabShowsClose(selected = false, hovered = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/851
   *
   * A pinned tab always shows its pin.
   */
  @Test
  fun shownWhenPinned() {
    assertTrue(editorTabShowsClose(selected = false, hovered = false, isPinned = true))
  }
}
