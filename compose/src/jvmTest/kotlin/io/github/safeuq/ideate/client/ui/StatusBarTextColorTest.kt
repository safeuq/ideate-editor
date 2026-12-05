package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertNotEquals

/** `statusBarTextColor` returns the right Islands colour for hover state. */
class StatusBarTextColorTest {
  @Test
  fun hoverAndNormalAreDifferent() {
    val normal = statusBarTextColor(false)
    val hover = statusBarTextColor(true)
    assertNotEquals(normal, hover, "hover and normal must return different colours")
  }

  @Test
  fun hoverAndNormalAreNonEmpty() {
    val normal = statusBarTextColor(false)
    val hover = statusBarTextColor(true)
    assertNotEquals(Color.Unspecified, normal, "normal colour must not be unspecified")
    assertNotEquals(Color.Unspecified, hover, "hover colour must not be unspecified")
  }
}
