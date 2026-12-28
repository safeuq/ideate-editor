package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher.Companion.keyIsDefined
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.WindowLayerPopupHost
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where a right-click menu opens and how high it gets. */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class MenuPlaceTest {
  private fun rows(count: Int) = List(count) { MenuItem("Row $it") }

  private fun ComposeUiTest.menu(): Rect {
    onAllNodes(isRoot()).onFirst().performMouseInput { rightClick(Offset(50f, 70f)) }
    waitForIdle()
    return onNode(keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
      .fetchSemanticsNode()
      .boundsInWindow
  }

  private fun menuIn(
    width: Int,
    height: Int,
    rows: Int,
    isDesktop: Boolean,
    insets: PlatformInsets = PlatformInsets(bottom = 0),
    keyboard: PlatformInsets = PlatformInsets(bottom = 0),
  ): Rect {
    lateinit var place: Rect
    val windowInsets =
      object : PlatformWindowInsets {
        override val systemBars = insets
        override val ime = keyboard
      }
    showUi(
      width,
      height,
      {
        CompositionLocalProvider(
          LocalPopupHost provides
            if (isDesktop) PhoneScreenTest.DesktopPopups else WindowLayerPopupHost,
          LocalPlatformWindowInsets provides windowInsets,
        ) {
          ContextMenuArea({ rows(rows) }) { Box(Modifier.fillMaxSize()) }
        }
      },
    ) {
      place = menu()
    }
    return place
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1113
   *
   * On the desktop a menu has the whole screen, so in a narrow window too it opens at the pointer.
   * On a phone it opens in the middle.
   */
  @Test
  fun aNarrowDesktopWindowsMenuOpensAtThePointer() {
    assertEquals(Offset(50f, 70f), menuIn(412, 900, rows = 3, isDesktop = true).topLeft)
    val onPhone = menuIn(412, 900, rows = 3, isDesktop = false)
    assertEquals(450f, onPhone.center.y, 1f)
    assertEquals(206f, onPhone.center.x, 1f)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1110
   *
   * A menu is as high as its rows, up to the height there is; it scrolled from 560 dp.
   */
  @Test
  fun aLongMenuIsAsHighAsItsRows() {
    assertEquals(30 * 24 + 12f, menuIn(1600, 900, rows = 30, isDesktop = true).height)
    assertEquals(900f, menuIn(1600, 900, rows = 60, isDesktop = true).height)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1110
   *
   * On a phone a long menu ends at the bars and at the open soft keyboard.
   */
  @Test
  fun aLongMenuOnAPhoneLeavesTheBarsAndTheKeyboard() {
    val bars = PlatformInsets(top = 30, bottom = 20)
    assertEquals(850f, menuIn(412, 900, 60, isDesktop = false, bars).height)
    val keyboard = PlatformInsets(bottom = 300)
    assertEquals(570f, menuIn(412, 900, 60, isDesktop = false, bars, keyboard).height)
  }
}
