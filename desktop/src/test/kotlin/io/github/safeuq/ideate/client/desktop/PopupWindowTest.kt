package io.github.safeuq.ideate.client.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.tooling.ComposeToolingApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeDialog
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.composecontrol.ComposeWindowInput
import io.github.safeuq.ideate.client.ui.DropDownPosition
import io.github.safeuq.ideate.client.ui.IconProvider
import io.github.safeuq.ideate.client.ui.LocalDialog
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.QuickSwitchScheme
import io.github.safeuq.ideate.client.ui.QuickSwitchSchemePopup
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.component.Menu
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.ZoomedWindow
import java.awt.AWTEvent
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.AWTEventListener
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.WindowEvent
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO
import javax.swing.JFrame
import javax.swing.JWindow
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * [WindowPopupHost] gives a popup its own window that can go past the main window's edge and is
 * measured against the screen, not the window (docs/intellij-look.md section 24). Compose's test
 * scene draws popups on one canvas, so this opens real windows.
 */
class PopupWindowTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/740
   *
   * A popup that is open while the zoom changes grows with its window: the Zoom list kept its size.
   */
  @Test
  fun anOpenPopupIsZoomed() {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    fun popupWidth(): Int {
      Thread.sleep(800)
      return ComposeWindowInput(frame).popupWindows().single().window.width
    }
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 300, 200)
      frame.setContent {
        ZoomedWindow {
          WindowPopupHost(frame).Show(
            PopupPlacement(IntOffset(0, 0), 0),
            null,
            false,
            null,
            false,
          ) {
            Box(Modifier.size(100.dp))
          }
        }
      }
      frame.isVisible = true
    }
    try {
      assertEquals(100, popupWidth())
      SwingUtilities.invokeAndWait { IdeScale.zoomTo(150) }
      assertEquals(150, popupWidth())
    } finally {
      SwingUtilities.invokeAndWait {
        IdeScale.zoomTo(IdeScale.DEFAULT)
        frame.dispose()
      }
    }
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/1134 */
  @Test
  fun aPopupWaitsForItsWindow() {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 300, 200)
      frame.setContent {
        WindowPopupHost(frame).Show(PopupPlacement(IntOffset(0, 0), 0), null, false, null, false) {
          Box(Modifier.size(100.dp))
        }
      }
      frame.addNotify()
    }
    try {
      Thread.sleep(500)
      SwingUtilities.invokeAndWait { frame.isVisible = true }
      Thread.sleep(800)
      assertEquals(100, ComposeWindowInput(frame).popupWindows().single().window.width)
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/740
   *
   * The Zoom list grows around the pointer, so the row under it stays there.
   */
  @Test
  fun theZoomListStaysUnderThePointer() {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    val quickSwitch = QuickSwitchScheme {}
    SwingUtilities.invokeAndWait {
      quickSwitch.perform("SwitchIdeScaleAction")
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 600, 600)
      frame.setContent {
        ZoomedWindow {
          CompositionLocalProvider(LocalPopupHost provides WindowPopupHost(frame)) {
            Box(Modifier.fillMaxSize()) { QuickSwitchSchemePopup(quickSwitch) }
          }
        }
      }
      frame.isVisible = true
    }
    try {
      Thread.sleep(800)
      val input = ComposeWindowInput(frame)
      val popup = input.popupWindows().single().window
      val opened = popup.bounds
      // The row of 125 %.
      val y = opened.height * 7 / 10
      SwingUtilities.invokeAndWait {
        input.move(40, y - 2, popup)
        input.move(40, y, popup)
      }
      Thread.sleep(1_500)
      val factor = IdeScale.factor
      assertTrue(factor > 1, "zoomed to $factor")
      assertEquals(opened.x - 40 * (factor - 1), popup.x.toFloat(), 1f)
      assertEquals(opened.y - y * (factor - 1), popup.y.toFloat(), 1f)
    } finally {
      SwingUtilities.invokeAndWait {
        IdeScale.zoomTo(IdeScale.DEFAULT)
        frame.dispose()
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/76
   *
   * A popup past the window's edge gets its own window, so it is whole and drawn.
   *
   * A 200 dp popup above a 400 × 300 window at (100, 400): all of it above the window's top.
   */
  @Test
  fun popupAboveTheWindowIsWholeAndDrawn() {
    val popup = showPopup(Rectangle(100, 400, 400, 300), Above) ?: return
    assertTrue(
      popup.bounds.y + popup.bounds.height <= 400 + 30,
      "popup ${popup.bounds} above y 400",
    )
    assertTrue(popup.bounds.height >= 195, "popup ${popup.bounds} should be 200 points tall")
    val drawn = popup.drawnColor
    assertTrue(drawn.red > 200 && drawn.green < 60, "popup drawn $drawn, not red")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/76
   *
   * A popup larger than the window is measured against the screen, not cut to the window.
   *
   * The same popup under a 160 × 120 window: 200 points tall, not cut to the window.
   */
  @Test
  fun popupLargerThanTheWindowIsNotCut() {
    val popup =
      showPopup(Rectangle(100, 100, 160, 120), PopupPlacement(IntOffset(0, 0), 0)) ?: return
    assertTrue(popup.bounds.height >= 195, "popup ${popup.bounds} should be 200 points tall")
    assertTrue(popup.bounds.y >= 100 + 120 - 30, "popup ${popup.bounds} under the window")
    val drawn = popup.drawnColor
    assertTrue(drawn.red > 200 && drawn.green < 60, "popup drawn $drawn, not red")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/127
   *
   * A popup that never takes the focus (the usages list): a press on it keeps it, a press in the
   * main window closes it. Pressed with posted events, not the real mouse.
   */
  @Test
  fun pressOutsideClosesAPopupWithoutFocus() {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    val shown = mutableStateOf(false)
    val dismissed = java.util.concurrent.atomic.AtomicInteger()
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 400, 300)
      frame.setContent {
        CompositionLocalProvider(LocalPopupHost provides WindowPopupHost(frame)) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.align(Alignment.BottomStart).size(10.dp)) {
              if (shown.value)
                AppPopup(
                  PopupPlacement(IntOffset(0, 0), 0),
                  onDismissRequest = { dismissed.incrementAndGet() },
                  focusable = false,
                ) {
                  Box(Modifier.size(200.dp).background(Color.Red))
                }
            }
          }
        }
      }
      frame.isVisible = true
    }
    try {
      waitForContent(frame)
      stepWithFocusRetry(frame, "press outside") {
        SwingUtilities.invokeAndWait {
          shown.value = false
          dismissed.set(0)
        }
        SwingUtilities.invokeAndWait { shown.value = true }
        val popup = assertNotNull(waitForPopup(frame), "no popup window opened")
        press(popup)
        assertEquals(0, dismissed.get(), "a press on the popup closed it")
        press(frame)
        assertEquals(1, dismissed.get(), "a press in the main window left the popup open")
      }
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/230
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/231
   *
   * Row 108: a cascade submenu stayed open only while its [SubMenu] was equal to the one clicked.
   * Entries are rebuilt on every recomposition of the menu's caller, with new `onClick` lambdas, so
   * any recomposition (seconds later, for an unrelated state change) closed the open submenu.
   */
  @Test
  fun cascadeSubmenuSurvivesRebuiltEntries() {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    val rebuilds = mutableStateOf(0)
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 400, 300)
      frame.setContent {
        CompositionLocalProvider(LocalPopupHost provides WindowPopupHost(frame)) {
          // Built in the caller, as the tool window's ⋮ menu is: equal until the caller recomposes.
          val rebuild = rebuilds.value
          // Two submenus with one label: only the one clicked opens.
          val entries =
            List(2) { SubMenu("Move To", listOf(MenuItem("Left", onClick = { println(rebuild) }))) }
          Menu(
            { entries },
            cascade = true,
            close = {},
          )
        }
      }
      frame.isVisible = true
    }
    try {
      waitForContent(frame)
      stepWithFocusRetry(frame, "submenu after rebuilt entries") {
        ComposeWindowInput(frame).click(40, 16)
        val submenu = assertNotNull(waitForWindow(frame), "the click opened no submenu")
        SwingUtilities.invokeAndWait { rebuilds.value++ }
        Thread.sleep(500)
        assertTrue(submenu.isShowing, "rebuilt entries closed the submenu")
        assertEquals(
          1,
          frame.ownedWindows.count { it.isShowing },
          "both same-label submenus opened",
        )
      }
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/233
   *
   * ListPopupImpl's Left (goBack: myParent.disposeChildren) closes the cascade and leaves the
   * parent's selection on the submenu row; Right on that row opens it again with its first item
   * selected (handleRightKeyPressed, selectFirstSelectableItem).
   */
  @Test
  fun leftClosesCascadeAndRightReopensIt() {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    val chosen = mutableListOf<String>()
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 400, 300)
      frame.setContent {
        CompositionLocalProvider(LocalPopupHost provides WindowPopupHost(frame)) {
          Menu(
            {
              listOf(
                MenuItem("Copy", onClick = { chosen += "Copy" }),
                SubMenu(
                  "Move To",
                  listOf(
                    MenuItem("Left", onClick = { chosen += "Left" }),
                    MenuItem("Right", onClick = { chosen += "Right" }),
                  ),
                ),
              )
            },
            cascade = true,
            close = {},
          )
        }
      }
      frame.isVisible = true
    }
    try {
      waitForContent(frame)
      val input = ComposeWindowInput(frame)
      stepWithFocusRetry(frame, "Left closes the cascade") {
        // Row 1 (Move To): 6 dp top inset + one 24 dp row.
        input.click(40, 42)
        val submenu = assertNotNull(waitForWindow(frame), "the click opened no submenu")
        waitForContent(submenu)
        input.press(KeyEvent.VK_LEFT, inside = submenu)
        assertTrue(waitUntil { !submenu.isShowing }, "Left left the submenu open")
        assertTrue(frame.isShowing, "Left closed the parent menu")
      }
      // The selection is back on Move To: Right opens it again, with its first item selected.
      stepWithFocusRetry(frame, "Right reopens the cascade") {
        input.press(KeyEvent.VK_RIGHT)
        val reopened = assertNotNull(waitForWindow(frame), "Right on Move To opened no submenu")
        waitForContent(reopened)
        input.press(KeyEvent.VK_ENTER, inside = reopened)
        waitUntil { chosen.isNotEmpty() }
      }
      assertEquals(listOf("Left"), chosen, "Enter did not choose the submenu's first item")
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/234
   *
   * Row 124: a menu opened from a button while a text field had the focus gave the keys to the
   * button when it closed, so typing went nowhere. IntelliJ's AbstractPopup gives the focus back to
   * the component that had it before the popup showed.
   */
  @Test
  fun escapeGivesTheKeysBackToTheField() = keysBackAfter { input, popup ->
    input.press(KeyEvent.VK_ESCAPE, inside = popup)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/234
   *
   * The same after choosing an item with a click.
   */
  @Test
  fun choosingGivesTheKeysBackToTheField() = keysBackAfter { input, popup ->
    input.click(40, 18, inside = popup)
  }

  private fun keysBackAfter(closeMenu: (ComposeWindowInput, Window) -> Unit) {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    val field = mutableStateOf(TextFieldValue(""))
    val open = mutableStateOf(false)
    val fieldFocus = FocusRequester()
    var fieldFocused = false
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 400, 300)
      frame.setContent {
        CompositionLocalProvider(LocalPopupHost provides WindowPopupHost(frame)) {
          Column {
            // The tool window ⋮ and the toolbar's icon buttons.
            Box {
              CompositionLocalProvider(
                LocalIcons provides IconProvider { ColorPainter(Color.Blue) },
              ) {
                IconButton("general/moreVertical.svg", "Options", onClick = { open.value = true })
              }
              if (open.value)
                AppPopup(PopupPlacement(IntOffset(0, 30), 0), { open.value = false }) {
                  Menu({ listOf(MenuItem("Copy", onClick = {})) }, close = { open.value = false })
                }
            }
            BasicTextField(
              field.value,
              { field.value = it },
              Modifier.focusRequester(fieldFocus).onFocusChanged { fieldFocused = it.isFocused },
            )
          }
        }
      }
      frame.isVisible = true
    }
    try {
      waitForContent(frame)
      val input = ComposeWindowInput(frame)
      stepWithFocusRetry(frame, "keys back to the field") {
        SwingUtilities.invokeAndWait {
          open.value = false
          field.value = TextFieldValue("")
          fieldFocus.requestFocus()
        }
        input.click(10, 10)
        val popup = assertNotNull(waitForWindow(frame), "the click opened no menu")
        waitForContent(popup)
        closeMenu(input, popup)
        assertTrue(waitUntil { !popup.isShowing }, "the menu stayed open")
        assertTrue(waitUntil { fieldFocused }, "the field did not get the focus back")
        input.type("x")
        waitUntil { field.value.text.isNotEmpty() }
        assertEquals("x", field.value.text, "typed keys did not reach the field")
      }
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/572
   *
   * A second click on a dropdown closes its popup and does not open it again; the third opens it.
   */
  @Test
  fun aSecondClickOnTheButtonClosesItsPopup() = onAButtonWithAPopup { frame, open, clicks ->
    val input = ComposeWindowInput(frame)
    for (popupOpen in listOf(true, false, true)) {
      input.click(20, 15)
      waitForPopupState(frame, popupOpen, open, clicks)
    }
    assertEquals(2, clicks(), "the press that closed the popup was a click too")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/572
   *
   * With a real mouse the popup loses the focus to the window, and closes, just before the press
   * comes. That press is no click either; one some time later is.
   */
  @Test
  fun aPressJustAfterThePopupLostTheFocusIsNoClick() = onAButtonWithAPopup { frame, open, clicks ->
    val input = ComposeWindowInput(frame)
    for ((pause, popupOpen) in listOf(0L to false, 600L to true)) {
      // On a busy Mac the press can come later than the 200 ms this is about: then once more.
      var tries = 0
      do {
        if (!open()) input.click(20, 15)
        waitForPopupState(frame, true, open, clicks)
        val popup = assertNotNull(waitForWindow(frame), "no popup window opened")
        val before = clicks()
        val lostAt = System.currentTimeMillis()
        SwingUtilities.invokeAndWait {
          val lost = WindowEvent(popup, WindowEvent.WINDOW_LOST_FOCUS, frame)
          popup.windowFocusListeners.forEach { it.windowLostFocus(lost) }
        }
        waitForPopupState(frame, false, open, clicks)
        Thread.sleep(pause)
        input.click(20, 15)
        val inTime = popupOpen || System.currentTimeMillis() - lostAt < 200
        if (inTime) {
          waitForPopupState(frame, popupOpen, open, clicks)
          assertEquals(if (popupOpen) 1 else 0, clicks() - before, "clicks $pause ms after")
        }
      } while (!inTime && ++tries < 20)
      assertTrue(tries < 20, "no press came within 200 ms")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/572
   *
   * The same in a dialog, which is a layer of its own in the window (Settings, Search Everywhere).
   */
  @Test
  fun aSecondClickClosesThePopupInADialogToo() =
    onAButtonWithAPopup(inDialog = true) { frame, open, clicks ->
      val input = ComposeWindowInput(frame)
      val left = (frame.contentPane.width - 200) / 2
      val top = (frame.contentPane.height - 100) / 2
      for (popupOpen in listOf(true, false, true)) {
        input.click(left + 20, top + 15)
        waitForPopupState(frame, popupOpen, open, clicks)
      }
      assertEquals(2, clicks(), "the press that closed the popup was a click too")
    }

  /**
   * Waits until the popup is open or closed, both the state and the window: the first popup of a
   * window took 491 ms on a busy Mac.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/594
   */
  private fun waitForPopupState(
    frame: Window,
    popupOpen: Boolean,
    open: () -> Boolean,
    clicks: () -> Int,
  ) {
    fun showing() = frame.ownedWindows.any { it.isShowing }
    assertTrue(
      waitUntil { open() == popupOpen && showing() == popupOpen },
      "after ${clicks()} clicks: open ${open()}, window ${showing()}, expected $popupOpen",
    )
  }

  /** Waits up to 10 s for [condition], however busy the Mac is; false when it never came true. */
  private fun waitUntil(condition: () -> Boolean): Boolean {
    val deadline = System.nanoTime() + 10_000_000_000
    while (!condition()) {
      if (System.nanoTime() > deadline) return false
      Thread.sleep(10)
    }
    return true
  }

  /** Waits until [window]'s content is laid out; a click or key before that goes nowhere. */
  @OptIn(ComposeToolingApi::class)
  private fun waitForContent(window: Window) =
    assertTrue(
      waitUntil {
        var laidOut = false
        SwingUtilities.invokeAndWait {
          val owners =
            when (window) {
              is ComposeWindow -> window.semanticsOwners
              is ComposeDialog -> window.semanticsOwners
              else -> error("no Compose window: $window")
            }
          laidOut = window.isShowing && owners.any { it.rootSemanticsNode.size != IntSize.Zero }
        }
        laidOut
      },
      "nothing was laid out in $window",
    )

  /** [check] gets a window with a button at its top left that opens a popup and counts clicks. */
  private fun onAButtonWithAPopup(
    /** The button is at the top left of a 200 x 100 dialog in the middle of the window. */
    inDialog: Boolean = false,
    check: (ComposeWindow, () -> Boolean, () -> Int) -> Unit,
  ) {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: ComposeWindow
    val open = mutableStateOf(false)
    val clicks = java.util.concurrent.atomic.AtomicInteger()
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = Rectangle(100, 100, 400, 300)
      frame.setContent {
        val host = remember { WindowPopupHost(frame) }
        CompositionLocalProvider(LocalPopupHost provides host) {
          val layer: @Composable (@Composable () -> Unit) -> Unit =
            if (inDialog) { content -> LocalDialog.current({}, DialogProperties(), false, content) }
            else { content -> host.Content(content) }
          layer {
            Box(if (inDialog) Modifier.size(200.dp, 100.dp) else Modifier.fillMaxSize()) {
              Box {
                Box(
                  Modifier.size(100.dp, 30.dp).clickable {
                    clicks.incrementAndGet()
                    open.value = true
                  },
                )
                if (open.value)
                  AppPopup(DropDownPosition(beside = false), { open.value = false }) {
                    Box(Modifier.size(80.dp).background(Color.Red))
                  }
              }
            }
          }
        }
      }
      frame.isVisible = true
    }
    try {
      waitForContent(frame)
      stepWithFocusRetry(frame, "a button with a popup") {
        SwingUtilities.invokeAndWait {
          open.value = false
          clicks.set(0)
        }
        check(frame, open::value, clicks::get)
      }
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/328
   *
   * Row 164: [step]'s decision after a failure. Another app taking a popup's focus is retried once,
   * a second time fails with [FOCUS_TAKEN]; any other failure is thrown as it is.
   */
  @Test
  fun focusTakenByAnotherAppIsRetriedOnceThenFails() {
    assertEquals(StepDecision.RETRY, afterFailure(attempt = 1, focusTaken = true))
    assertEquals(StepDecision.FOCUS_FAILURE, afterFailure(attempt = 2, focusTaken = true))
    assertEquals(StepDecision.RETHROW, afterFailure(attempt = 1, focusTaken = false))
    assertEquals(StepDecision.RETHROW, afterFailure(attempt = 2, focusTaken = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/328
   *
   * Only a popup of the frame losing the focus to no window of ours counts, from fake events.
   */
  @Test
  fun onlyAPopupLosingTheFocusToAnotherAppCounts() {
    if (GraphicsEnvironment.isHeadless()) return
    SwingUtilities.invokeAndWait {
      val frame = JFrame()
      val popup = JWindow(frame)
      val submenu = JWindow(popup)
      val otherFrame = JFrame()
      val otherPopup = JWindow(otherFrame)
      fun lost(window: Window, opposite: Window?) =
        WindowEvent(window, WindowEvent.WINDOW_LOST_FOCUS, opposite)
      try {
        assertTrue(focusTakenByAnotherApp(lost(popup, null), frame), "popup to another app")
        assertTrue(focusTakenByAnotherApp(lost(submenu, null), frame), "submenu to another app")
        assertFalse(focusTakenByAnotherApp(lost(popup, frame), frame), "a click in the frame")
        assertFalse(focusTakenByAnotherApp(lost(frame, null), frame), "the frame itself")
        assertFalse(focusTakenByAnotherApp(lost(otherPopup, null), frame), "another frame's popup")
        assertFalse(
          focusTakenByAnotherApp(WindowEvent(popup, WindowEvent.WINDOW_GAINED_FOCUS, null), frame),
          "a gained focus",
        )
      } finally {
        listOf(submenu, popup, frame, otherPopup, otherFrame).forEach { it.dispose() }
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/328
   *
   * The whole helper, with a fake focus loss fed to its listener: retry, failure, message.
   */
  @Test
  fun stepRetriesOnceAndNamesTheCause() {
    if (GraphicsEnvironment.isHeadless()) return
    lateinit var frame: JFrame
    lateinit var popup: JWindow
    SwingUtilities.invokeAndWait {
      frame = JFrame()
      popup = JWindow(frame)
    }
    fun takeTheFocus() =
      Toolkit.getDefaultToolkit().getAWTEventListeners(WINDOW_FOCUS).forEach {
        it.eventDispatched(WindowEvent(popup, WindowEvent.WINDOW_LOST_FOCUS, null))
      }
    try {
      var runs = 0
      val value =
        stepWithFocusRetry(frame, "fake") {
          runs++
          if (runs == 1) {
            takeTheFocus()
            error("closed")
          }
          "second run"
        }
      assertEquals("second run" to 2, value to runs, "one retry after a focus loss")

      runs = 0
      val twice =
        assertFailsWith<AssertionError> {
          stepWithFocusRetry(frame, "fake") {
            runs++
            takeTheFocus()
            error("closed")
          }
        }
      assertEquals("$FOCUS_TAKEN (fake)" to 2, twice.message to runs, "a second loss fails")

      runs = 0
      val other =
        assertFailsWith<IllegalStateException> {
          stepWithFocusRetry(frame, "fake") {
            runs++
            error("a real failure")
          }
        }
      assertEquals("a real failure" to 1, other.message to runs, "no retry without a focus loss")
    } finally {
      SwingUtilities.invokeAndWait {
        popup.dispose()
        frame.dispose()
      }
    }
  }

  /**
   * Row 164: another application taking the focus closes a focusable popup, as designed
   * ([WindowPopupHost]'s windowLostFocus with no opposite window), and [step] then fails on a
   * closed window (65 capped runs: 5 failures, each a disposed popup after such a loss). Runs
   * [step] again once, with [frame] brought to the front, when a popup of [frame] lost the focus to
   * another app during it; a second such loss fails with [FOCUS_TAKEN]. Any other failure is thrown
   * at once. The listener is the toolkit's, so it is in place before the popup shows.
   */
  private fun <T> stepWithFocusRetry(frame: Window, name: String, step: () -> T): T {
    var attempt = 1
    while (true) {
      val taken = AtomicBoolean()
      val listener = AWTEventListener { event ->
        if (event is WindowEvent && focusTakenByAnotherApp(event, frame)) taken.set(true)
      }
      Toolkit.getDefaultToolkit().addAWTEventListener(listener, WINDOW_FOCUS)
      try {
        return step()
      } catch (stepFailure: Throwable) {
        when (afterFailure(attempt, taken.get())) {
          StepDecision.RETHROW -> throw stepFailure
          StepDecision.FOCUS_FAILURE -> throw AssertionError("$FOCUS_TAKEN ($name)", stepFailure)
          StepDecision.RETRY -> {
            // Printed, so the retries stay countable in the test output.
            println("ROW164 retry: $name: $FOCUS_TAKEN")
            SwingUtilities.invokeAndWait {
              frame.toFront()
              frame.requestFocus()
            }
            Thread.sleep(300)
            attempt++
          }
        }
      } finally {
        Toolkit.getDefaultToolkit().removeAWTEventListener(listener)
      }
    }
  }

  private fun waitForWindow(owner: Window): Window? {
    waitUntil { owner.ownedWindows.any { it.isShowing } }
    return owner.ownedWindows.firstOrNull { it.isShowing }
  }

  private fun press(window: Window) = SwingUtilities.invokeAndWait {
    window.dispatchEvent(
      MouseEvent(
        window,
        MouseEvent.MOUSE_PRESSED,
        System.currentTimeMillis(),
        InputEvent.BUTTON1_DOWN_MASK,
        5,
        5,
        1,
        false,
        MouseEvent.BUTTON1,
      ),
    )
  }

  private class Shown(val bounds: Rectangle, val drawnColor: java.awt.Color)

  /**
   * Opens [frameBounds] with a red 200 dp popup anchored to a 10 dp box at its bottom left, placed
   * by [position]; the popup's window bounds and the colour at the centre of its own drawn picture.
   * Null when there is no display.
   */
  private fun showPopup(frameBounds: Rectangle, position: PopupPositionProvider): Shown? {
    if (GraphicsEnvironment.isHeadless()) return null
    lateinit var frame: ComposeWindow
    // Opened once the window is on screen, as menus are.
    val shown = mutableStateOf(false)
    SwingUtilities.invokeAndWait {
      frame = ComposeWindow()
      frame.bounds = frameBounds
      frame.setContent {
        CompositionLocalProvider(LocalPopupHost provides WindowPopupHost(frame)) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.align(Alignment.BottomStart).size(10.dp)) {
              if (shown.value)
                AppPopup(position, focusable = false) {
                  Box(Modifier.size(200.dp).background(Color.Red))
                }
            }
          }
        }
      }
      frame.isVisible = true
    }
    try {
      waitForContent(frame)
      return stepWithFocusRetry(frame, "popup shown") {
        SwingUtilities.invokeAndWait { shown.value = false }
        SwingUtilities.invokeAndWait { shown.value = true }
        val popup = waitForPopup(frame)
        assertNotNull(popup, "no popup window opened")
        waitForContent(popup)
        val bounds = popup.bounds
        // The popup's own Skia picture, not the screen: another app's window in front, or a locked
        // screen, made java.awt.Robot read the wrong colour (rows 158, 162). The pictures are the
        // frame's, then each popup window's.
        val picture =
          ImageIO.read(ByteArrayInputStream(ComposeWindowInput(frame).screenshots().last()))
        val color = java.awt.Color(picture.getRGB(picture.width / 2, picture.height / 2))
        println("POPUP $bounds window ${frame.bounds} centre colour $color")
        Shown(bounds, color)
      }
    } finally {
      SwingUtilities.invokeAndWait { frame.dispose() }
    }
  }

  /** The popup's window: a showing window owned by [frame] that is at least 150 points tall. */
  private fun waitForPopup(frame: Window): Window? {
    fun find() = frame.ownedWindows.firstOrNull { it.isShowing && it.height >= 150 }
    waitUntil { find() != null }
    return find()
  }

  /** Right above the anchor's top edge. */
  private object Above : PopupPositionProvider {
    override fun calculatePosition(
      anchorBounds: IntRect,
      windowSize: IntSize,
      layoutDirection: LayoutDirection,
      popupContentSize: IntSize,
    ) = IntOffset(anchorBounds.left, anchorBounds.top - 300 * 2 - popupContentSize.height)
  }
}

private const val FOCUS_TAKEN = "popup closed: another application took the focus"
private const val WINDOW_FOCUS = AWTEvent.WINDOW_FOCUS_EVENT_MASK

private enum class StepDecision {
  RETRY,
  FOCUS_FAILURE,
  RETHROW,
}

private fun afterFailure(attempt: Int, focusTaken: Boolean) =
  when {
    !focusTaken -> StepDecision.RETHROW
    attempt == 1 -> StepDecision.RETRY
    else -> StepDecision.FOCUS_FAILURE
  }

/** A window owned by [frame] (a popup, or a popup's submenu) lost the focus to no Java window. */
private fun focusTakenByAnotherApp(event: WindowEvent, frame: Window): Boolean {
  if (event.id != WindowEvent.WINDOW_LOST_FOCUS || event.oppositeWindow != null) return false
  var owner = event.window.owner
  while (owner != null) {
    if (owner == frame) return true
    owner = owner.owner
  }
  return false
}
