package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertNotEquals

/** `statusBarTextColor` returns the right Islands colour for hover state. */
class StatusBarTextColorTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Hover and normal are different.
   */
  @Test
  fun hoverAndNormalAreDifferent() {
    val normal = statusBarTextColor(false)
    val hover = statusBarTextColor(true)
    assertNotEquals(normal, hover, "hover and normal must return different colours")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/349
   *
   * Hover and normal are non empty.
   */
  @Test
  fun hoverAndNormalAreNonEmpty() {
    val normal = statusBarTextColor(false)
    val hover = statusBarTextColor(true)
    assertNotEquals(Color.Unspecified, normal, "normal colour must not be unspecified")
    assertNotEquals(Color.Unspecified, hover, "hover colour must not be unspecified")
  }
}
