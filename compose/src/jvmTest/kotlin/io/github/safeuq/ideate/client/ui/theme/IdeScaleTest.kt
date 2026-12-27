package io.github.safeuq.ideate.client.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import com.jetbrains.rd.ide.model.LxMouseEvent
import io.github.safeuq.ideate.client.connect.ConnectApp
import io.github.safeuq.ideate.client.connect.testConnectController
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.InlinePiece
import io.github.safeuq.ideate.client.session.InlineValue
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.ClientScreen
import io.github.safeuq.ideate.client.ui.EditorActions
import io.github.safeuq.ideate.client.ui.EditorView
import io.github.safeuq.ideate.client.ui.InlineValueLinks
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.Place
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.ToolWindow
import io.github.safeuq.ideate.client.ui.ToolWindowState
import io.github.safeuq.ideate.client.ui.ZoomedUnderPointer
import io.github.safeuq.ideate.client.ui.dialog.DialogWindow
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.lux.addLuxScreenListener
import io.github.safeuq.ideate.client.ui.lux.luxScreenScale
import io.github.safeuq.ideate.client.ui.popup.ClientListPopupView
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Zoom IDE, macOS keymap: ⌃⌥=, ⌃⌥- and ⌃⌥0.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/740
 */
@OptIn(ExperimentalTestApi::class)
class IdeScaleTest {
  private val fakeBackend = FakeBackend()
  private val stored = MemoryText()
  private val panes = MemoryText()
  private val workspace =
    JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())
  private val windows = ToolWindowState()

  @BeforeTest
  fun macKeys() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    IdeScale.storage = stored
    IdeScale.loadState(null)
  }

  @AfterTest
  fun reset() {
    fakeBackend.close()
    IdeScale.storage = null
    IdeScale.loadState(null)
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  private fun ComposeUiTest.press(key: Key, modifiers: List<Key> = emptyList()) {
    onAllNodes(isRoot()).onLast().performKeyInput { withKeysDown(modifiers) { pressKey(key) } }
    waitForIdle()
  }

  private fun ComposeUiTest.zoom(key: Key) = press(key, listOf(Key.CtrlLeft, Key.AltLeft))

  private fun session(): ClientSession {
    fakeBackend.backend { it.addSolution(1, "/home/demo") }
    fakeBackend.settle()
    return fakeBackend
      .session("/home/demo", savedEditors = OpenEditors(panes, workspace).slot("link"))
      .also { fakeBackend.settle() }
  }

  /** A 1600 × 1100 window with windows open on the left, right and bottom. */
  private fun screen(session: ClientSession, check: ComposeUiTest.() -> Unit) =
    showUi(
      1600,
      1100,
      {
        ZoomedWindow {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            ClientScreen(session.state.collectAsState().value, session, windows = windows)
          }
        }
      },
      check,
    )

  private fun openWindows() {
    windows.open(ToolWindow("Structure", "Structure", null, Place.LEFT_BOTTOM))
    windows.open(ToolWindow("Database", "Database", null, Place.RIGHT_TOP))
    windows.open(ToolWindow("Find", "Find", null, Place.BOTTOM_LEFT))
  }

  private fun SemanticsNode.all(): List<SemanticsNode> =
    listOf(this) + children.flatMap { it.all() }

  /** The islands' bounds in px. */
  private fun ComposeUiTest.islands(): List<Rect> {
    waitForIdle()
    return onRoot()
      .fetchSemanticsNode()
      .all()
      .filter {
        it.config.getOrNull(SemanticsProperties.Shape) is RoundedCornerShape &&
          it.boundsInRoot.width > 150 &&
          it.boundsInRoot.height > 150
      }
      .map { it.boundsInRoot }
      .distinct()
      .sortedWith(compareBy({ it.left }, { it.top }))
  }

  @Test
  fun theStepsAreIntelliJsAndTheLastOneIsKept() {
    val steps =
      generateSequence(100) {
        IdeScale.perform("ZoomInIdeAction")
        IdeScale.percent.takeIf { now -> now != it }
      }
    assertEquals(listOf(100, 110, 125, 150, 175, 200), steps.toList())
    assertEquals("200", stored.text)
    assertEquals(false, IdeScale.isOn("ZoomInIdeAction"))
    // Its key still belongs to it: nothing is typed.
    assertTrue(IdeScale.perform("ZoomInIdeAction"))
    repeat(20) { IdeScale.perform("ZoomOutIdeAction") }
    assertEquals(70, IdeScale.percent)
    IdeScale.perform("ResetIdeScaleAction")
    assertEquals(100, IdeScale.percent)
    assertEquals(false, IdeScale.isOn("ResetIdeScaleAction"))
    assertEquals(false, IdeScale.perform("GotoFile"))
    for ((text, percent) in
      listOf("125" to 125, "130" to 100, "-1" to 100, "x" to 100, "" to 100)) {
      IdeScale.loadState(text)
      assertEquals(percent, IdeScale.percent, "from \"$text\"")
    }
  }

  /** Zoomed, closed and opened again: the tool windows keep their size on the screen. */
  @Test
  fun theToolWindowsKeepTheirSizeAlsoAfterStarts() {
    val session = session()
    openWindows()
    lateinit var at100: List<Rect>
    lateinit var at125: List<Rect>
    var saved: String? = null
    screen(session) {
      at100 = islands()
      saved = panes.text
      zoom(Key.Equals)
      zoom(Key.Equals)
      assertEquals(125, IdeScale.percent)
      at125 = islands()
      mainClock.advanceTimeBy(5_000)
    }
    assertEquals(at100.size, at125.size)
    // The left, right and bottom areas; the gaps and bars around them are zoomed.
    for ((before, after) in at100.zip(at125)) assertTrue(
      abs(before.width - after.width) < 60,
      "$before, zoomed $after",
    )
    repeat(3) {
      IdeScale.loadState(stored.text)
      screen(session) {
        assertEquals(at125, islands())
        mainClock.advanceTimeBy(5_000)
      }
    }
    assertEquals(saved, panes.text, "the saved shares")
    screen(session) {
      zoom(Key.Zero)
      assertEquals(at100, islands())
    }
  }

  /** At 200 % this window has a phone's room; back at 100 % all its windows are there. */
  @Test
  fun aPhonesRoomInBetweenClosesNothing() {
    val session = session()
    openWindows()
    screen(session) {
      val before = islands()
      val open = windows.open.toMap()
      repeat(5) { zoom(Key.Equals) }
      assertEquals(200, IdeScale.percent)
      mainClock.advanceTimeBy(5_000)
      assertEquals(open, windows.open.toMap())
      zoom(Key.Zero)
      assertEquals(before, islands())
    }
  }

  private var menus: List<SubMenu> =
    listOf(SubMenu("View", listOf(SubMenu("Appearance", emptyList()))))

  /** View | Appearance | Zoom IDE, the only one, with the zoom of now. */
  private fun zoomRow(session: ClientSession, percent: Int): MenuItem {
    menus = session.withClientRows(menus)
    val appearance =
      menus.first().entries.filterIsInstance<SubMenu>().single { it.label == "Appearance" }
    val rows = appearance.entries.filterIsInstance<MenuItem>().filter { "Zoom IDE" in it.label }
    assertEquals(
      listOf("Zoom IDE (Current: $percent%)…" to true),
      rows.map { it.label to it.enabled },
    )
    return rows.single()
  }

  /** The way back without a key: View | Appearance | Zoom IDE opens the list, also at 200 %. */
  @Test
  fun theListShowsAStepAtOnceAndEscapeTakesItBack() {
    val session = session()
    IdeScale.loadState("200")
    screen(session) {
      zoomRow(session, 200).onClick()
      waitForIdle()
      onNodeWithText("Zoom").assertExists()
      press(Key.DirectionUp)
      mainClock.advanceTimeBy(600)
      assertEquals(175, IdeScale.percent)
      press(Key.Escape)
      assertEquals(200, IdeScale.percent)
      zoomRow(session, 200).onClick()
      waitForIdle()
      onNodeWithText("100%").performMouseInput { click() }
      waitForIdle()
      assertEquals(100, IdeScale.percent)
      zoomRow(session, 100)
      onAllNodesWithText("125%").fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }
  }

  /** The balloon names the new zoom and leads back; the list and a new window show none. */
  @Test
  fun aStepShowsTheZoomAndTheWayBack() {
    val session = session()
    IdeScale.perform("ZoomInIdeAction")
    IdeScale.loadState(null)
    screen(session) {
      val balloon = onAllNodes(hasTestTag("ide-scale-indicator"))
      balloon.assertCountEquals(0)
      runOnIdle { IdeScale.zoomTo(125) }
      waitForIdle()
      balloon.assertCountEquals(0)
      mainClock.autoAdvance = false
      runOnIdle { IdeScale.perform("ZoomInIdeAction") }
      mainClock.advanceTimeBy(500)
      onNodeWithText("Zoom to 150%").assertExists()
      // Stays while the pointer is on it, and goes once it has left.
      balloon.onFirst().performMouseInput { moveTo(center) }
      mainClock.advanceTimeBy(8_000)
      balloon.assertCountEquals(1)
      balloon.onFirst().performMouseInput { exit() }
      mainClock.advanceTimeBy(1_500)
      balloon.assertCountEquals(0)
      runOnIdle { IdeScale.perform("ZoomOutIdeAction") }
      mainClock.advanceTimeBy(500)
      onNodeWithText("Reset to 100%").performMouseInput { click() }
      mainClock.advanceTimeBy(500)
      assertEquals(100, IdeScale.percent)
      onNodeWithText("Zoom to 100%").assertExists()
      onAllNodesWithText("Reset to 100%").assertCountEquals(0)
      mainClock.advanceTimeBy(4_500)
      balloon.assertCountEquals(0)
    }
  }

  /** The list grows around the pointer: the row under it stays there. */
  @Test
  fun theListStaysUnderThePointer() {
    val position = ZoomedUnderPointer()
    val window = IntSize(1000, 800)
    fun place(size: IntSize) =
      position.calculatePosition(IntRect(IntOffset.Zero, window), window, LayoutDirection.Ltr, size)
    val opened = place(IntSize(200, 300))
    position.pointerAt(Offset(100f, 200f))
    IdeScale.zoomTo(150)
    assertEquals(opened - IntOffset(50, 100), place(IntSize(300, 450)))
    // Measured twice for one zoom: no second step.
    assertEquals(opened - IntOffset(50, 100), place(IntSize(300, 450)))
    IdeScale.zoomTo(100)
    assertEquals(opened, place(IntSize(200, 300)))
  }

  /**
   * Rows that a zoom moves under a mouse that rests aren't selected, or the zoom flips for ever.
   */
  @Test
  fun aRestingMouseSelectsNothing() {
    val list = PopupList(List(5) { PopupRow(null, "Row $it") }, listPopup = true)
    var top by mutableStateOf(0.dp)
    showUi(
      400,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.offset(y = top)) { ClientListPopupView(list, onChoose = {}, onCancel = {}) }
        }
      },
    ) {
      val row = onNodeWithText("Row 2").getBoundsInRoot()
      val mouse = with(density) { Offset(row.left.toPx() + 5, (row.top + row.height / 2).toPx()) }
      onRoot().performMouseInput {
        moveTo(mouse - Offset(1f, 0f))
        moveTo(mouse)
      }
      waitForIdle()
      assertEquals(2, list.selected)
      top = row.height
      waitForIdle()
      assertEquals(2, list.selected)
      onRoot().performMouseInput { moveTo(mouse + Offset(1f, 0f)) }
      waitForIdle()
      assertEquals(1, list.selected)
    }
  }

  @Test
  fun theConnectionsWindowHasTheKeys() =
    showUi(
      1000,
      700,
      {
        ZoomedWindow {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            ConnectApp(testConnectController(), testFonts)
          }
        }
      },
    ) {
      zoom(Key.Equals)
      assertEquals(110, IdeScale.percent)
      zoom(Key.Zero)
      assertEquals(100, IdeScale.percent)
    }

  /** A dialog on Android starts with the device's density; one on the desktop with the zoomed. */
  @Test
  fun aLayerIsZoomedOnce() {
    IdeScale.loadState("150")
    val seen = mutableListOf<Float>()
    showUi(
      600,
      600,
      {
        ZoomedWindow {
          ZoomedLayer { seen += LocalDensity.current.density }
          CompositionLocalProvider(LocalDensity provides Density(1f)) {
            ZoomedLayer { seen += LocalDensity.current.density }
          }
        }
      },
    ) {}
    assertEquals(setOf(1.5f), seen.toSet())
  }

  /** Five quick steps: the backend is told its screen once, with the last one. */
  @Test
  fun thePanelsFollowOnceAfterTheLastStep() {
    val scale = luxScreenScale
    val told = mutableListOf<Float>()
    val remove = addLuxScreenListener { told += luxScreenScale }
    showUi(600, 600, { ZoomedWindow { Box(Modifier.fillMaxSize()) } }) {
      mainClock.autoAdvance = false
      repeat(5) {
        IdeScale.perform("ZoomInIdeAction")
        mainClock.advanceTimeBy(100)
      }
      assertEquals(emptyList(), told)
      mainClock.advanceTimeBy(1_000)
      assertEquals(listOf(scale * 2), told)
    }
    remove()
  }

  /** A click in a painted panel reaches the pixel drawn under it. */
  @Test
  fun aPanelIsClickedInItsOwnPixels() {
    val session = session()
    for ((percent, pixel) in listOf("125" to 80, "175" to 57)) {
      IdeScale.loadState(percent)
      val sent = mutableListOf<LxEvent>()
      val sizes = mutableListOf<Pair<Int, Int>>()
      val panel = LuxDialog(1, false, false, true, "", 300, 200)
      showUi(
        600,
        600,
        {
          ZoomedWindow {
            CompositionLocalProvider(LocalClientFonts provides testFonts) {
              LuxPaneView(
                panel,
                session.state.value,
                onResize = { _, _, width, height -> sizes += width to height },
                onRepaint = {},
                send = { sent += it },
                session = session,
                modifier = Modifier.size(300.dp, 200.dp),
              )
            }
          }
        },
      ) {
        onRoot().performMouseInput { click(Offset(100f, 100f)) }
        waitForIdle()
        val mouse = sent.filterIsInstance<LxMouseEvent>().last()
        assertEquals(300 to 200, sizes.last(), "at $percent %")
        assertEquals(pixel to pixel, mouse.x to mouse.y, "at $percent %")
      }
    }
  }

  /**
   * The zoom keys in a focused painted panel, e.g. a Settings page: Ideate zooms, and the backend
   * doesn't get the key, with which it would change the user's own IntelliJ.
   */
  @Test
  fun aFocusedPanelDoesNotSendTheZoomKeys() {
    val session = session()
    val sent = mutableListOf<LxEvent>()
    showUi(
      600,
      600,
      {
        ZoomedWindow {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            LuxPaneView(
              LuxDialog(1, false, false, true, "", 300, 200),
              session.state.value,
              onResize = { _, _, _, _ -> },
              onRepaint = {},
              send = { sent += it },
              session = session,
              modifier = Modifier.size(300.dp, 200.dp),
            )
          }
        }
      },
    ) {
      onRoot().performMouseInput { click(Offset(100f, 100f)) }
      waitForIdle()
      onRoot().performKeyInput {
        withKeysDown(listOf(Key.CtrlLeft, Key.AltLeft)) { pressKey(Key.Minus) }
        pressKey(Key.A)
      }
      waitForIdle()
    }
    val pressed = sent.filterIsInstance<LxKeyEvent>().filter { it.type == LxKeyEventType.Pressed }
    assertEquals(90, IdeScale.percent)
    assertTrue(pressed.none { it.keyCode == '-'.code }, "$pressed")
    assertTrue(pressed.any { it.keyCode == 'A'.code }, "$pressed")
  }

  /** The zoom keys in a dialog, which has the keys to itself. */
  @Test
  fun aDialogTakesTheZoomKeys() {
    showUi(
      600,
      600,
      {
        ZoomedWindow {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            DialogWindow(emptyList(), {}, focusFrame = true) { Box(Modifier.size(100.dp)) }
          }
        }
      },
    ) {
      waitForIdle()
      onAllNodes(isRoot()).onLast().performKeyInput {
        withKeysDown(listOf(Key.CtrlLeft, Key.AltLeft)) { pressKey(Key.Equals) }
      }
      waitForIdle()
    }
    assertEquals(110, IdeScale.percent)
  }

  /** An open editor after a zoom looks as one opened at that zoom: text, values and places. */
  @Test
  fun anOpenEditorIsMeasuredAnew() {
    fun picture(percents: List<String>): List<Color> {
      val pixels = mutableListOf<Color>()
      IdeScale.loadState(percents.first())
      showUi(
        600,
        200,
        {
          ZoomedWindow {
            CompositionLocalProvider(LocalClientFonts provides testFonts) {
              EditorView(
                EditorFile("/A.java", "int a;\nb\n", emptyList(), emptyList(), editable = true),
                EditorScheme(
                  "Test",
                  listOf(
                    mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000)),
                  ),
                  listOf(emptyMap()),
                  emptyMap(),
                ),
                EditorActions({}, {}, { _, _, _ -> }, {}, {}),
                Modifier.fillMaxSize(),
                inlineValues =
                  InlineValueLinks(
                    mapOf(0 to listOf(InlineValue("a", listOf(InlinePiece("MM", false)), row = 0))),
                  ),
              )
            }
          }
        },
      ) {
        percents.drop(1).forEach { runOnIdle { IdeScale.zoomTo(it.toInt()) } }
        waitForIdle()
        val image = onRoot().captureToImage().toPixelMap()
        for (y in 0 until image.height) for (x in 0 until image.width) pixels += image[x, y]
      }
      return pixels
    }
    val opened = picture(listOf("110"))
    val zoomed = picture(listOf("125", "110"))
    val different = opened.indices.filter { opened[it] != zoomed[it] }
    assertEquals(emptyList(), different.map { it % 600 to it / 600 }, "x, y in px")
  }
}
