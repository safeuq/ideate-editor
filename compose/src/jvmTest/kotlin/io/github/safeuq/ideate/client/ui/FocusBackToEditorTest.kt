package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FocusBackToEditorTest {
  @Test
  fun `escape leaves the focus nowhere, so the editor gets it back`() {
    assertTrue(
      focusBackToEditor(editorHadKeys = true, popupStillShown = false, somethingFocused = false),
    )
  }

  /** Row 132: the click on the terminal that closed the popup gave the terminal the keys. */
  @Test
  fun `a click that focused another view keeps the focus there`() {
    assertFalse(
      focusBackToEditor(editorHadKeys = true, popupStillShown = false, somethingFocused = true),
    )
  }

  @Test
  fun `not while a popup still shows or when the editor did not have the keys`() {
    assertFalse(
      focusBackToEditor(editorHadKeys = true, popupStillShown = true, somethingFocused = false),
    )
    assertFalse(
      focusBackToEditor(editorHadKeys = false, popupStillShown = false, somethingFocused = false),
    )
  }
}
