package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class HeaderFadeTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The header buttons fade as IntelliJ's `ShowHideAnimator`: in at once over 130 ms, out after a
   * 140 ms wait over 150 ms, and a fade that starts part way takes only the part left.
   */
  @Test
  fun theHeaderButtonsFadeWithIntelliJsTiming() {
    fun timing(visible: Boolean, from: Float) =
      headerFade(visible, from).let { it.delay to it.durationMillis }
    assertEquals(0 to 130, timing(visible = true, from = 0f))
    assertEquals(140 to 150, timing(visible = false, from = 1f))
    assertEquals(0 to 65, timing(visible = true, from = 0.5f))
    assertEquals(0 to 75, timing(visible = false, from = 0.5f))
  }
}
