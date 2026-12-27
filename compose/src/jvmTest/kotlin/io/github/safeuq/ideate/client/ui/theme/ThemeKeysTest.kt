package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.ui.graphics.Color
import com.jetbrains.rd.ide.model.ColorId
import com.jetbrains.rd.ide.model.NamedColor
import com.jetbrains.rd.ide.model.RgbaColor
import com.jetbrains.rd.ide.model.ThemeColorId
import io.github.safeuq.ideate.client.ui.lux.resolveLuxColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ThemeKeysTest {
  private val grayXcf = RgbaColor(207, 207, 207, 255) // JBUI's fallback for pressedBackground

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/112
   *
   * Keys resolve from the client's UIManager table.
   */
  @Test
  fun resolvesKeysFromTheClientsUiManager() {
    assertEquals(Color(0x29FFFFFF), ThemeKeys.color("ActionButton.pressedBackground"))
    assertEquals(Color(0xFF191A1C), ThemeKeys.color("Panel.background"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/112
   *
   * A key the UIManager lacks takes the first wildcard suffix that matches.
   */
  @Test
  fun takesTheFirstWildcardSuffixForAKeyTheUiManagerLacks() {
    assertEquals(Color(0x17FFFFFF), ThemeKeys.color("Made.Up.hoverBackground"))
    assertNull(ThemeKeys.color("Made.Up.nothingLikeThis"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/112
   *
   * A named colour uses the fallback only when the key is unknown, and is transparent without one.
   */
  @Test
  fun aNamedColorUsesTheFallbackOnlyWhenTheKeyIsUnknownAndIsTransparentWithoutOne() {
    assertEquals(
      Color(0x29FFFFFF),
      resolveLuxColor(NamedColor("ActionButton.pressedBackground", grayXcf)),
    )
    assertEquals(Color(207, 207, 207), resolveLuxColor(NamedColor("Made.Up.nothing", grayXcf)))
    assertEquals(Color.Transparent, resolveLuxColor(NamedColor("Made.Up.nothing", null)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/884
   *
   * The backend names the fill of its error balloons by a `ColorId`.
   */
  @Test
  fun aBalloonsFillIsNamedByItsColorId() {
    assertEquals(
      ThemeKeys.color("Notification.ToolWindow.errorBackground"),
      assertNotNull(resolveLuxColor(ThemeColorId(ColorId.PopupErrorBg))),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/112
   *
   * Refuses aline that is not acolor.
   */
  @Test
  fun refusesALineThatIsNotAColor() {
    assertFailsWith<IllegalArgumentException> { UiColorTable.parse(listOf("Panel.background\n")) }
  }
}
