package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.BePopupPositionScreenPointContext
import com.jetbrains.rd.ide.model.LxAbstractComponent
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.session.SettingsOpen
import io.github.safeuq.ideate.client.session.pointAnchor
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addLuxPanel
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendPopup
import io.github.safeuq.ideate.client.testing.showLuxDialog
import io.github.safeuq.ideate.client.testing.showLuxPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.overWindow
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Backend panels follow the font size setting (docs/deviations.md D38), here [Density.fontScale].
 */
@OptIn(ExperimentalComposeUiApi::class)
class LuxScreenTest {
  private val fakeBackend = FakeBackend()
  private val screenBefore = Triple(luxScreenScale, luxScreenSize, luxFactor)

  @AfterTest
  fun restore() {
    luxScreenScale = screenBefore.first
    luxScreenSize = screenBefore.second
    luxFactor = screenBefore.third
    fakeBackend.close()
  }

  private fun session() = run {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    fakeBackend.session("/work/alpha").also { fakeBackend.settle() }
  }

  /** [content] in a 600 × 600 window at density 1, with the font size setting [fontScale]. */
  private fun showAt(
    fontScale: Float,
    content: @Composable () -> Unit,
    check: ComposeUiTest.() -> Unit,
  ) =
    showUi(
      600,
      600,
      content = {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalDensity provides Density(1f, fontScale),
          LocalDialog provides { _, _, _, dialog -> Box(Modifier.size(600.dp)) { dialog() } },
          content = content,
        )
      },
      check = check,
    )

  private fun ComposeUiTest.clickAt(x: Float, y: Float) {
    onAllNodes(isRoot()).onLast().performMouseInput { click(Offset(x, y)) }
    waitForIdle()
    fakeBackend.settle()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/561
   *
   * With the usual font size nothing changes, and Lux content in Lux content isn't scaled twice.
   */
  @Test
  fun theDensityChangesOnlyWithTheFontSize() {
    for (density in listOf(1f, 1.5f, 2f, 2.625f, 2.75f, 3f)) assertEquals(
      density,
      luxDensity(Density(density)).density,
    )
    for (fontScale in listOf(0.9f, 1.5f)) {
      val once = luxDensity(Density(2f, fontScale))
      assertEquals(2f * fontScale, once.density, 0.0001f)
      assertEquals(once.density, luxDensity(once).density)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/561
   *
   * A panel in a 300 × 200 dp pane: the backend lays it out for the room it has in its pixels, and
   * a click reaches the pixel drawn under it.
   */
  @Test
  fun aPanelIsLaidOutAndClickedInItsOwnPixels() {
    val session = session()
    for ((fontScale, size, click) in
      listOf(
        Triple(0.9f, 333 to 222, 100),
        Triple(1f, 300 to 200, 90),
        Triple(1.5f, 200 to 133, 60),
      )) {
      val sent = mutableListOf<LxEvent>()
      val sizes = mutableListOf<Pair<Int, Int>>()
      val panel = LuxDialog(1, false, false, true, "", size.first, size.second)
      showAt(
        fontScale,
        {
          LuxPaneView(
            panel,
            session.state.value,
            onResize = { _, _, width, height -> sizes += width to height },
            onRepaint = {},
            send = { sent += it },
            session = session,
            modifier = Modifier.size(300.dp, 200.dp),
          )
        },
      ) {
        clickAt(90f, 90f)
        val mouse = sent.filterIsInstance<LxMouseEvent>().last()
        assertEquals(size, sizes.last(), "at $fontScale")
        assertEquals(click to click, mouse.x to mouse.y, "at $fontScale")
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/561
   *
   * Over the soft keyboard the panel scrolls to its text field at another font size too.
   */
  @Test
  fun aPanelScrollsToItsCaretInItsOwnPixels() {
    val session = session()
    val sent = mutableListOf<LxEvent>()
    val panel = LuxDialog(1, false, false, true, "", 200, 200)
    var keyboardOpen by mutableStateOf(false)
    showAt(
      1.5f,
      {
        LuxPaneView(
          panel,
          session.state.value,
          onResize = { _, _, _, _ -> },
          onRepaint = {},
          send = { sent += it },
          session = session,
          modifier = Modifier.size(300.dp, if (keyboardOpen) 150.dp else 300.dp),
          softKeyboardOpen = keyboardOpen,
        )
      },
    ) {
      panel.caret = LxRect(12, 150, 1, 18)
      waitForIdle()
      keyboardOpen = true
      waitForIdle()
      clickAt(90f, 90f)
      // The pane shows 100 of the 200; the caret's margin ends at 178: 78 to 178 are in view.
      assertEquals(78 + 60, sent.filterIsInstance<LxMouseEvent>().last().y)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/561
   *
   * A backend dialog, at the window's top left here, takes a click at the pixel drawn under it.
   */
  @Test
  fun aDialogIsClickedInItsOwnPixels() {
    val session = session()
    val clicks = CopyOnWriteArrayList<Pair<Int, Int>>()
    fakeBackend.backend { protocol ->
      protocol.showLuxDialog(1, LxSize(200, 100)).logClicks(clicks)
    }
    fakeBackend.settle()
    val rows = mutableListOf<Pair<Int, Int>>()
    for (fontScale in listOf(1f, 1.5f)) showAt(
      fontScale,
      { LuxDialogs(session.state.value, session) {} },
    ) {
      clickAt(150f, 75f)
      val first = clicks.last()
      clickAt(180f, 105f)
      rows += clicks.last().first - first.first to clicks.last().second - first.second
    }
    // 30 dp further is 30 pixels, or 20 at 150 %.
    assertEquals(listOf(30 to 30, 20 to 20), rows)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/561
   *
   * A popup window the backend put at (100, 80) of its pixels is drawn there: at 150 % at (150,
   * 120) dp, so a click 15 dp further reaches its pixel (10, 10).
   */
  @Test
  fun aPopupOpensAtItsAnchor() {
    val session = session()
    val clicks = CopyOnWriteArrayList<Pair<Int, Int>>()
    lateinit var popup: LxAbstractComponent
    fakeBackend.backend { protocol ->
      popup = protocol.showLuxPopup(2, LxSize(60, 40)).also { it.logClicks(clicks) }
    }
    fakeBackend.settle()
    fakeBackend.backend { popup.position.set(LxPoint(100.0, 80.0)) }
    fakeBackend.settle()
    showAt(
      1.5f,
      { Box(Modifier.fillMaxSize()) { LuxDialogs(session.state.value, session) {} } },
    ) {
      clickAt(165f, 135f)
    }
    assertEquals(listOf(10 to 10), clicks.distinct())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/564
   *
   * A combo's list on a Settings page: Android puts the Settings window over all that the main
   * window draws, so the page draws the list. The page is 10 dp off the place the backend was told
   * here, and the list moves with it. The backend's other popups fill the window from its top left.
   */
  @Test
  fun aSettingsPageDrawsItsOwnPopups() {
    val session = session()
    val clicks = CopyOnWriteArrayList<Pair<Int, Int>>()
    lateinit var popup: LxAbstractComponent
    fakeBackend.backend { protocol ->
      popup = protocol.showLuxPopup(2, LxSize(60, 40)).also { it.logClicks(clicks) }
    }
    fakeBackend.settle()
    fakeBackend.backend { popup.position.set(LxPoint(50.0, 100.0)) }
    fakeBackend.settle()
    val page = LuxDialog(1, false, false, true, "", 200, 100)
    page.x = 30
    page.y = 40
    var overWindow: Rect? = null
    showAt(
      1f,
      {
        val state = session.state.value.copy(settings = SettingsOpen())
        LuxDialogs(state, session) {}
        val owner = popupsInDialog(state)
        Box(Modifier.padding(start = 40.dp, top = 50.dp)) {
          LuxPaneView(
            page,
            state,
            onResize = { _, _, _, _ -> },
            onRepaint = {},
            send = {},
            session = session,
            modifier = Modifier.size(200.dp, 100.dp),
            popups = if (owner == PopupOwner.SETTINGS) state.luxDialogs else emptyList(),
          )
          Box(Modifier.overWindow().onGloballyPositioned { overWindow = it.boundsInRoot() })
        }
      },
    ) {
      clickAt(70f, 120f)
      waitForIdle()
      assertEquals(Offset.Zero, overWindow?.topLeft)
    }
    assertEquals(listOf(10 to 10), clicks.distinct())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/580
   *
   * Live Templates' + on the desktop: its list was drawn in the main window, under Settings.
   */
  @Test
  fun theTopmostDialogDrawsTheListPopups() {
    val state = session().state.value
    val dialog = LuxDialog(1, false, false, false, "", 200, 100)
    assertEquals(null, topmostDialog(state))
    val settings = state.copy(settings = SettingsOpen())
    assertEquals(PopupOwner.SETTINGS, topmostDialog(settings))
    assertEquals(PopupOwner.LUX_DIALOG, topmostDialog(settings.copy(luxDialogs = listOf(dialog))))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/561
   *
   * A place in the window goes to the backend in its pixels and comes back in dp.
   */
  @Test
  fun aPlaceGoesToTheBackendInItsPixels() {
    setLuxScreen(Density(2f, 1.5f), 400, 800)
    assertEquals(IntRect(20, 40, 60, 80), IntRect(30, 60, 90, 120).toBackendPixels())
    assertEquals(
      LxPoint(30.0, 60.0),
      pointAnchor(BePopupPositionScreenPointContext(20, 40), null),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/561
   *
   * A list the backend placed under a button of its panel: the panel's place plus the point, both
   * in its pixels, is (57, 191), which is (85.5, 286.5) dp at 150 %.
   */
  @Test
  fun aListOpensUnderItsButton() {
    setLuxScreen(Density(2f, 1.5f), 400, 800)
    lateinit var popup: BeAbstractPopup
    fakeBackend.backend { protocol ->
      val project = protocol.addSolution(1, "/home/demo").projectId
      protocol.addLuxPanel(3).position.set(LxPoint(40.0, 100.0))
      popup =
        protocol.showBackendPopup(
          7,
          project,
          BeLabel(false),
          BePopupPositionDirectTransferContext(3, 17, 91, BePosition.BOTTOM),
        )
    }
    fakeBackend.settle()
    val session = fakeBackend.session("/home/demo")
    fakeBackend.settle()
    fakeBackend.backend { popup.loaded.fire(Unit) }
    fakeBackend.settle()
    assertEquals(LxPoint(85.5, 286.5), session.state.value.backendPopups.single().anchor)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/561
   *
   * The screen the backend is told, and again when the font size changes while a dialog is open.
   */
  @Test
  fun aNewFontSizeReachesTheBackend() {
    setLuxScreen(Density(2f, 0.9f), 360, 720)
    assertEquals(1.8f, luxScreenScale, 0.0001f)
    assertEquals(IntSize(400, 800), luxScreenSize)
    session()
    lateinit var dialog: LxAbstractComponent
    fakeBackend.backend { protocol -> dialog = protocol.showLuxDialog(1, LxSize(200, 100)) }
    fakeBackend.settle()
    setLuxScreen(Density(2f, 1.5f), 360, 720)
    fakeBackend.settle()
    val told = dialog.graphicsConfiguration.valueOrNull
    assertEquals(LxRect(0, 0, 240, 480), told?.bounds)
    assertEquals(3.0, told!!.defaultTransform.matrix[0], 0.0001)
  }

  private fun LxAbstractComponent.logClicks(clicks: MutableList<Pair<Int, Int>>) =
    events.advise(Lifetime.Eternal) { event ->
      // The view leaves with the test's window: that exit is no part of the click.
      if (event is LxMouseEvent && event.type != LxMouseEventType.Exited)
        clicks += event.x to event.y
    }
}
