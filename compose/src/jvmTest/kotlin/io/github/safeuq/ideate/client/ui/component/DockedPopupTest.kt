package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.testing.ResizableWindow
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.ui.LocalKeyboardOfPopup
import io.github.safeuq.ideate.client.ui.dialog.dialogFrame
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [AppPopup] with `docks`: at the lower edge of a small screen, at its place on any other. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DockedPopupTest {
  private var size by mutableStateOf(PHONE)
  private var keyboard by mutableStateOf(0)
  private var contentHeight by mutableStateOf(200.dp)
  private var dock: Dock? = null
  private var innerDock: Dock? = null
  private var composed = 0
  private var innerPlace: PopupPositionProvider = PopupPlacement(IntOffset(0, 0), 0)

  /** A popup 240 dp wide at (40, 50), over a navigation bar of 24 and under a status bar of 30. */
  private fun popup(
    docks: Boolean = true,
    frame: @Composable Modifier.() -> Modifier = { popupContainer(8.dp) },
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      1000,
      1000,
      {
        val insets =
          object : PlatformWindowInsets {
            override val ime = PlatformInsets(bottom = keyboard)
            override val navigationBars = PlatformInsets(bottom = NAVIGATION_BAR)
            // Not as `systemBars`: the test's Popup would move by them, which Android's doesn't.
            override val displayCutout = PlatformInsets(top = STATUS_BAR)
          }
        CompositionLocalProvider(LocalPlatformWindowInsets provides insets) {
          ResizableWindow(size) {
            Box(Modifier.fillMaxSize().background(Color.Green)) {
              AppPopup(PopupPlacement(IntOffset(40, 50), 0), docks = docks) {
                dock = LocalDock.current
                remember { composed++ }
                Box(Modifier.testTag("popup").width(240.dp).frame()) {
                  Box(Modifier.testTag("content").fillMaxWidth().height(contentHeight))
                }
                AppPopup(innerPlace) {
                  innerDock = LocalDock.current
                  Box(Modifier.testTag("inner").size(10.dp))
                }
              }
            }
          }
        }
      },
      check,
    )

  private fun ComposeUiTest.bounds(tag: String): DpRect {
    waitForIdle()
    return onNodeWithTag(tag).getBoundsInRoot()
  }

  private fun rect(left: Dp, top: Dp, right: Dp, bottom: Dp) = DpRect(left, top, right, bottom)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * As wide as the window, its frame at the lower edge and its last row above the navigation bar.
   */
  @Test
  fun onAPhoneItIsAtTheLowerEdge() = popup {
    assertEquals(rect(0.dp, 691.dp, 412.dp, 915.dp), bounds("popup"))
    assertEquals(rect(0.dp, 691.dp, 412.dp, 891.dp), bounds("content"))
    assertEquals(Dock(NAVIGATION_BAR, 915), dock)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1129
   *
   * Android gives a popup in a docked one 200000 px of room. It gets the window's, over the
   * navigation bar or the soft keyboard.
   */
  @Test
  fun aPopupInADockedOneHasTheWindowsRoom() {
    var room = IntSize.Zero
    innerPlace =
      object : PopupPositionProvider {
        override fun calculatePosition(
          anchorBounds: IntRect,
          windowSize: IntSize,
          layoutDirection: LayoutDirection,
          popupContentSize: IntSize,
        ): IntOffset {
          room = windowSize
          return IntOffset.Zero
        }
      }
    popup {
      waitForIdle()
      assertEquals(IntSize(412, 891), room)
      keyboard = 336
      waitForIdle()
      assertEquals(IntSize(412, 579), room)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/958
   *
   * The popup's window sees the old keyboard until it is gone. Taken for the popup's own, the main
   * window kept its area free, and it stayed blank.
   */
  @Test
  fun aKeyboardThatClosesIsNotThePopups() {
    keyboard = 336
    var isFollowed = false
    val insets =
      object : PlatformWindowInsets {
        override val ime
          get() = PlatformInsets(bottom = keyboard)
      }
    showUi(
      1000,
      1000,
      {
        CompositionLocalProvider(
          LocalPlatformWindowInsets provides insets,
          LocalKeyboardOfPopup provides
            {
              DisposableEffect(Unit) {
                isFollowed = true
                onDispose { isFollowed = false }
              }
            },
        ) {
          ResizableWindow(size) {
            DocksWhereKeyboardCloses {
              AppPopup(PopupPlacement(IntOffset(40, 50), 0), docks = true) {
                Box(Modifier.size(10.dp))
              }
            }
          }
        }
      },
    ) {
      assertFalse(isFollowed)
      keyboard = 0
      waitForIdle()
      assertTrue(isFollowed)
      // One that opens for the popup's own field.
      keyboard = 336
      waitForIdle()
      assertTrue(isFollowed)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * On the soft keyboard when that opens, also when what is left is wider than tall. The keyboard
   * covers the navigation bar, so nothing is left free for it.
   */
  @Test
  fun itSitsOnTheKeyboard() = popup {
    keyboard = 560
    assertEquals(rect(0.dp, 155.dp, 412.dp, 355.dp), bounds("popup"))
    assertEquals(bounds("popup"), bounds("content"))
    keyboard = 0
    assertEquals(915.dp, bounds("popup").bottom)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A floating keyboard has the navigation bar's inset, measured on a Samsung tablet.
   */
  @Test
  fun aFloatingKeyboardMovesNothing() = popup {
    keyboard = NAVIGATION_BAR
    assertEquals(rect(0.dp, 691.dp, 412.dp, 915.dp), bounds("popup"))
    assertEquals(891.dp, bounds("content").bottom)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Long content ends under the main toolbar.
   */
  @Test
  fun itIsNeverHigherThanTheToolbarsLowerEdge() = popup {
    contentHeight = 2000.dp
    val toolbarBottom = STATUS_BAR.dp + Islands.toolbarHeight
    assertEquals(rect(0.dp, toolbarBottom, 412.dp, 915.dp), bounds("popup"))
    keyboard = 300
    assertEquals(rect(0.dp, toolbarBottom, 412.dp, 615.dp), bounds("popup"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Turned sideways it goes back to its place, and docks again upright, with its state kept.
   */
  @Test
  fun turningThePhoneMovesIt() = popup {
    bounds("popup")
    size = DpSize(915.dp, 412.dp)
    assertEquals(rect(40.dp, 50.dp, 280.dp, 250.dp), bounds("popup"))
    assertNull(dock)
    size = PHONE
    assertEquals(rect(0.dp, 691.dp, 412.dp, 915.dp), bounds("popup"))
    assertNotNull(dock)
    assertEquals(1, composed)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun fromAPhonesWidthOnItKeepsItsPlace() = popup {
    size = DpSize(599.dp, 915.dp)
    assertEquals(599.dp, bounds("popup").right)
    for (wide in listOf(DpSize(600.dp, 915.dp), DpSize(500.dp, 500.dp))) {
      size = wide
      assertEquals(rect(40.dp, 50.dp, 280.dp, 250.dp), bounds("popup"))
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/858 */
  @Test
  fun withoutDocksAPhoneShowsItAtItsPlace() =
    popup(docks = false) {
      assertEquals(rect(40.dp, 50.dp, 280.dp, 250.dp), bounds("popup"))
      assertNull(dock)
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * A menu or another popup it opens is an ordinary one.
   */
  @Test
  fun aPopupInItIsNotDocked() = popup {
    bounds("inner")
    assertNotNull(dock)
    assertNull(innerDock)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Square, with a line along the upper edge only; undocked it has its round corners and all lines.
   */
  @Test
  fun aDockedFrameHasOnlyTheUpperLine() {
    fun ComposeUiTest.pixels(): PixelMap {
      waitForIdle()
      return onNodeWithTag("popup").captureToImage().toPixelMap()
    }
    popup {
      val docked = pixels()
      assertLineAboveOnly(docked, Islands.popupBorder, Islands.popupBackground)
      size = DpSize(700.dp, 915.dp)
      val undocked = pixels()
      assertEquals(Islands.popupBorder, undocked[0, undocked.height / 2])
      assertNotEquals(Islands.popupBorder, undocked[0, 0])
    }
    size = PHONE
    popup(frame = { dialogFrame(Color.Blue, Color.Red) }) {
      assertLineAboveOnly(pixels(), Color.Red, Color.Blue)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/858
   *
   * Only a bar that the popup cuts is blank and takes no clicks, not one over it, such as the
   * breadcrumbs of the upper of two editors. It follows the popup's height and the keyboard.
   */
  @Test
  fun onlyABarThePopupCutsIsBlank() {
    val clicks = mutableListOf<Int>()
    showUi(
      412,
      915,
      {
        val insets =
          object : PlatformWindowInsets {
            override val ime = PlatformInsets(bottom = keyboard)
          }
        CompositionLocalProvider(LocalPlatformWindowInsets provides insets) {
          Box(Modifier.fillMaxSize())
          for (top in listOf(300, 700)) Box(
            Modifier.offset(y = top.dp)
              .fillMaxWidth()
              .height(30.dp)
              .blankUnderDock(Color.Blue)
              .background(Color.Green)
              .clickable(null, null) { clicks += top },
          )
          AppPopup(PopupPlacement(IntOffset(0, 0), 0), focusable = false, docks = true) {
            Box(Modifier.fillMaxWidth().height(contentHeight))
          }
        }
      },
    ) {
      fun assertBlank(vararg blank: Int) {
        waitForIdle()
        clicks.clear()
        for (top in listOf(300, 700)) {
          val screen = onAllNodes(isRoot()).onFirst()
          val colour = if (top in blank) Color.Blue else Color.Green
          assertEquals(colour, screen.captureToImage().toPixelMap()[200, top + 2], "bar $top")
          screen.performTouchInput { click(Offset(200f, top + 2f)) }
          waitForIdle()
        }
        assertEquals(listOf(300, 700) - blank.toSet(), clicks.toList())
      }
      assertBlank(700) // the popup starts at 715
      contentHeight = 185.dp // at 730, right under the bar
      assertBlank()
      contentHeight = 186.dp
      assertBlank(700)
      keyboard = 400 // at 329
      assertBlank(300, 700)
    }
  }

  private fun assertLineAboveOnly(pixels: PixelMap, line: Color, background: Color) {
    val right = pixels.width - 1
    for (x in listOf(0, pixels.width / 2, right)) {
      assertEquals(line, pixels[x, 0])
      assertEquals(background, pixels[x, 1])
      assertEquals(background, pixels[x, pixels.height - 1])
    }
  }

  private companion object {
    val PHONE = DpSize(412.dp, 915.dp)
    const val NAVIGATION_BAR = 24
    const val STATUS_BAR = 30
  }
}
