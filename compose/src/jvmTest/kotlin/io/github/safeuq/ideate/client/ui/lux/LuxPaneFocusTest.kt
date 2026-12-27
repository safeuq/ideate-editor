package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.jetbrains.rd.ide.model.LxDefaultCursor
import com.jetbrains.rd.ide.model.LxEvent
import com.jetbrains.rd.ide.model.LxIdeFrameRef
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxPopupWindowRef
import com.jetbrains.rd.ide.model.LxRect
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.session.LuxDialog
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.showBackendListPopup
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.LocalEditorTextInput
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.awt.Cursor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Stands for Android's `editorTextInput`, which opens the soft keyboard while [focused]. */
private class KeyboardElement(private val onFocus: (Boolean) -> Unit) :
  ModifierNodeElement<KeyboardNode>() {
  override fun create() = KeyboardNode(onFocus)

  override fun update(node: KeyboardNode) = Unit

  override fun hashCode() = 0

  override fun equals(other: Any?) = other is KeyboardElement
}

private class KeyboardNode(private val onFocus: (Boolean) -> Unit) :
  Modifier.Node(), FocusEventModifierNode {
  override fun onFocusEvent(focusState: FocusState) = onFocus(focusState.isFocused)

  override fun onDetach() = onFocus(false)
}

@OptIn(ExperimentalComposeUiApi::class)
class LuxPaneFocusTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/554
   *
   * A click on a text field of a Settings page: the backend then reports the field's caret. The
   * pane keeps the focus, so the soft keyboard opens and typed keys reach the backend. Only a tap
   * on a text opens it: a tap on the line numbers sets the caret too (issue 782).
   */
  @Test
  fun aPaneKeepsTheFocusWhenItsTextFieldGetsTheCaret() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val panel = LuxDialog(1, false, false, true, "", 300, 200)
    val sent = mutableListOf<LxEvent>()
    var keyboardOpen = false
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides { KeyboardElement { keyboardOpen = it } },
        ) {
          LuxPaneView(
            panel,
            session.state.value,
            onResize = { _, _, _, _ -> },
            onRepaint = {},
            send = { sent += it },
            session = session,
            modifier = Modifier.size(300.dp, 200.dp),
          )
        }
      },
    ) {
      fun tap(cursor: Int) {
        panel.cursor = LxDefaultCursor(cursor)
        onNode(isRoot()).performTouchInput { click(Offset(150f, 100f)) }
        mainClock.advanceTimeBy(300)
        waitForIdle()
      }
      tap(Cursor.TEXT_CURSOR)
      assertEquals(false, keyboardOpen, "no text field yet")

      panel.caret = LxRect(12, 40, 1, 18)
      waitForIdle()
      assertTrue(keyboardOpen, "the keyboard opens for the text field")
      tap(Cursor.DEFAULT_CURSOR)
      assertEquals(
        false,
        keyboardOpen,
        "closed with Back, it stays closed on a tap beside the text",
      )
      tap(Cursor.TEXT_CURSOR)
      assertTrue(keyboardOpen, "a tap on the text opens it again")
      onNode(isRoot()).performKeyInput { pressKey(Key.A) }
      assertTrue(sent.any { it is LxKeyEvent }, "keys reach the backend")

      panel.caret = null
      waitForIdle()
      assertEquals(false, keyboardOpen, "the keyboard closes with the text field")
      sent.clear()
      onNode(isRoot()).performKeyInput { pressKey(Key.A) }
      assertTrue(sent.any { it is LxKeyEvent }, "keys still reach the backend")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/705
   *
   * A click on a diff's pencil opens the file over the diff: the panel goes away under the mouse.
   * The backend hears that the mouse left, so it closes the button's tooltip.
   */
  @Test
  fun aPanelThatGoesAwayUnderTheMouseTellsTheBackendThatItLeft() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val panel = LuxDialog(1, false, false, true, "", 300, 200)
    val sent = mutableListOf<LxEvent>()
    var shows by mutableStateOf(true)
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          if (shows)
            LuxPaneView(
              panel,
              session.state.value,
              onResize = { _, _, _, _ -> },
              onRepaint = {},
              send = { sent += it },
              session = session,
              modifier = Modifier.size(300.dp, 200.dp),
            )
        }
      },
    ) {
      fun exits() = sent.count { it is LxMouseEvent && it.type == LxMouseEventType.Exited }
      onNode(isRoot()).performMouseInput { click(Offset(20f, 20f)) }
      waitForIdle()
      assertEquals(0, exits(), "the mouse is still over the panel")
      shows = false
      waitForIdle()
      assertEquals(1, exits(), "the panel went away under the mouse")

      shows = true
      waitForIdle()
      onNode(isRoot()).performMouseInput { moveTo(Offset(30f, 30f)) }
      onNode(isRoot()).performMouseInput { moveTo(Offset(390f, 290f)) }
      waitForIdle()
      sent.clear()
      shows = false
      waitForIdle()
      assertEquals(0, exits(), "the mouse had left before")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/655
   *
   * A click on a panel that isn't focusable, e.g. the diff's toolbar, reaches the backend and
   * leaves the focus where it is.
   */
  @Test
  fun aClickOnAPanelThatIsntFocusableLeavesTheFocus() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    for (focusable in listOf(false, true)) {
      val panel =
        LuxDialog(1, false, false, true, "", 300, 200).apply { this.focusable = focusable }
      val sent = mutableListOf<LxEvent>()
      val editor = FocusRequester()
      var editorFocused = false
      showUi(
        400,
        300,
        content = {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            Column {
              Box(
                Modifier.size(20.dp)
                  .onFocusChanged { editorFocused = it.isFocused }
                  .focusRequester(editor)
                  .focusable(),
              )
              LuxPaneView(
                panel,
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
        runOnIdle { editor.requestFocus() }
        onNode(isRoot()).performMouseInput { click(Offset(100f, 100f)) }
        waitForIdle()
        assertTrue(sent.any { it is LxMouseEvent }, "the click reaches the backend")
        assertEquals(!focusable, editorFocused)
      }
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/555
   *
   * The soft keyboard opens for a text field at a Settings page's bottom: the panel keeps its
   * height and scrolls to the field. When the keyboard closes it is back at its place.
   */
  @Test
  fun aPaneScrollsToItsTextFieldOverTheSoftKeyboard() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val panel = LuxDialog(1, false, false, true, "", 300, 400)
    val sent = mutableListOf<LxEvent>()
    val sizes = mutableListOf<Pair<Int, Int>>()
    var keyboardOpen by mutableStateOf(false)
    showUi(
      400,
      400,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          LuxPaneView(
            panel,
            session.state.value,
            onResize = { _, y, _, height -> sizes += y to height },
            onRepaint = {},
            send = { sent += it },
            session = session,
            modifier = Modifier.size(300.dp, if (keyboardOpen) 150.dp else 400.dp),
            softKeyboardOpen = keyboardOpen,
          )
        }
      },
    ) {
      fun clickedAt(y: Float): Int {
        sent.clear()
        onNode(isRoot()).performMouseInput { click(Offset(100f, y)) }
        waitForIdle()
        return sent.filterIsInstance<LxMouseEvent>().last().y
      }
      panel.caret = LxRect(12, 350, 1, 18)
      waitForIdle()
      assertEquals(100, clickedAt(100f))

      keyboardOpen = true
      waitForIdle()
      // The caret ends at 368, its field about 10 lower: that is at the pane's bottom, 150.
      assertEquals(100 + 378 - 150, clickedAt(100f))
      // The backend is told where the panel is now, for its popups, and the same height.
      assertEquals(150 - 378 to 400, sizes.last())

      keyboardOpen = false
      waitForIdle()
      assertEquals(100, clickedAt(100f))
      assertEquals(0 to 400, sizes.last())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/695
   *
   * `462:23` arrived as `46223` in "Go to Line:Column": the keys of `:`, `[` and `é` were dropped.
   * A key that types nothing, or a shortcut, stays Ideate's own.
   */
  @OptIn(InternalComposeUiApi::class)
  @Test
  fun everyCharacterReachesTheBackend() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val panel = LuxDialog(1, false, false, true, "", 300, 200)
    val sent = mutableListOf<LxEvent>()
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          LuxPaneView(
            panel,
            session.state.value,
            onResize = { _, _, _, _ -> },
            onRepaint = {},
            send = { sent += it },
            session = session,
            modifier = Modifier.size(300.dp, 200.dp),
          )
        }
      },
    ) {
      onNode(isRoot()).performMouseInput { click(center) }
      waitForIdle()
      fun press(
        key: Key,
        character: Char,
        shift: Boolean = false,
        control: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false,
      ): List<String> {
        sent.clear()
        onNode(isRoot())
          .performKeyPress(
            KeyEvent(
              key,
              KeyEventType.KeyDown,
              character.code,
              isCtrlPressed = control,
              isMetaPressed = meta,
              isAltPressed = alt,
              isShiftPressed = shift,
            ),
          )
        return sent.filterIsInstance<LxKeyEvent>().map {
          "${it.type} ${it.keyCode} ${it.keyChar} ${it.modifiers}"
        }
      }
      assertEquals(
        listOf("Pressed 59 : 64", "Typed 0 : 64"),
        press(Key.Semicolon, ':', shift = true),
      )
      assertEquals(listOf("Pressed 91 [ 0", "Typed 0 [ 0"), press(Key.LeftBracket, '['))
      // A German keyboard: `:` is ⇧+. , `ö` has no code, `[` is AltGr+8 or on a Mac ⌥5.
      assertEquals(listOf("Pressed 46 : 64", "Typed 0 : 64"), press(Key.Period, ':', shift = true))
      for (letter in "öäüßÖ") assertEquals(
        listOf("Pressed 0 $letter 0", "Typed 0 $letter 0"),
        press(Key.Unknown, letter),
      )
      assertEquals(
        listOf("Pressed 56 [ 640", "Typed 0 [ 0"),
        press(Key.Eight, '[', control = true, alt = true),
      )
      assertEquals(listOf("Pressed 53 [ 512", "Typed 0 [ 0"), press(Key.Five, '[', alt = true))
      // A button's shortcut keeps its Alt; other shortcuts and keys that type nothing stay
      // Ideate's.
      assertEquals(listOf("Pressed 79 o 512", "Typed 0 o 512"), press(Key.O, 'o', alt = true))
      assertEquals(emptyList(), press(Key.LeftBracket, '[', meta = true))
      assertEquals(emptyList(), press(Key.F8, '\uFFFF'))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/782
   *
   * A dialog that asks for a name has its text field in focus from the start, and the keyboard with
   * it, as Ideate's own dialogs. A dialog that opens on something else stays quiet.
   */
  @Test
  fun aDialogOpensTheKeyboardForAFocusedField() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val dialog = LuxDialog(1, false, false, true, "", 300, 200)
    var keyboardOpen = false
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalEditorTextInput provides { KeyboardElement { keyboardOpen = it } },
        ) {
          LuxSurface(dialog, session, 1f, {}, softKeyboard = true)
        }
      },
    ) {
      waitForIdle()
      assertEquals(false, keyboardOpen, "no text field in focus")
      dialog.caret = LxRect(12, 40, 1, 18)
      waitForIdle()
      assertTrue(keyboardOpen)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/848
   *
   * Two windows the backend paints, and one of Ideate's own beside them. A search field in the
   * painted Structure stayed open and its row blue after a click in Problems: the backend wasn't
   * told that the focus had left. It hears of the focus before the press that brought it, and
   * nothing when the focus goes from one painted window to the other, as from JetBrains Client.
   */
  @Test
  fun theBackendHearsWhenAPaneGetsAndLosesTheFocus() {
    fakeBackend.backend { protocol -> protocol.addSolution(1, "/work/alpha") }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    val sent = mutableListOf<String>()
    fun note(pane: Int, event: LxEvent) {
      if (event is LxWindowEvent) sent += "$pane ${event.type}"
      if (event is LxMouseEvent && event.type == LxMouseEventType.Pressed) sent += "$pane Pressed"
    }
    val own = FocusRequester()
    var secondShown by mutableStateOf(true)
    showUi(
      400,
      300,
      content = {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Column {
            for (id in 1..2) if (id == 1 || secondShown)
              LuxPaneView(
                remember { LuxDialog(id, false, false, true, "", 300, 100) },
                session.state.value,
                onResize = { _, _, _, _ -> },
                onRepaint = {},
                send = { note(id, it) },
                session = session,
                modifier = Modifier.size(300.dp, 100.dp),
              )
            Box(Modifier.size(300.dp, 50.dp).focusRequester(own).focusable())
          }
        }
      },
    ) {
      fun click(y: Float): List<String> {
        sent.clear()
        onNode(isRoot()).performMouseInput { click(Offset(150f, y)) }
        waitForIdle()
        return sent.toList()
      }
      fun leave(): List<String> {
        sent.clear()
        own.requestFocus()
        waitForIdle()
        return sent.toList()
      }
      waitForIdle()
      assertEquals(emptyList(), sent, "nothing has the focus yet")
      assertEquals(listOf("1 GainedFocus", "1 Pressed"), click(50f))
      assertEquals(listOf("1 LostFocus"), leave())
      assertEquals(listOf("1 GainedFocus", "1 Pressed"), click(50f))
      assertEquals(listOf("2 Pressed"), click(150f), "from one painted window to the other")
      assertEquals(listOf("2 LostFocus"), leave())

      click(150f)
      sent.clear()
      secondShown = false
      waitForIdle()
      assertEquals(listOf("2 LostFocus"), sent.toList(), "a window that closes with the focus")
      assertEquals(listOf("1 GainedFocus", "1 Pressed"), click(50f))

      sent.clear()
      session.setFrameFocused(false)
      session.setFrameFocused(true)
      assertEquals(listOf("1 LostFocus", "1 GainedFocus"), sent.toList(), "to another app and back")

      // A Settings page in a dialog over the pane, which keeps the focus of its own window.
      sent.clear()
      val page = LuxFocus.Panel { note(3, it) }
      session.luxFocus.enter(page)
      assertEquals(emptyList(), sent.toList())
      session.luxFocus.leave(page)
      assertEquals(listOf("3 LostFocus"), sent.toList())
      assertEquals(listOf("1 GainedFocus", "1 Pressed"), click(50f), "after the dialog")
      assertEquals(listOf("1 LostFocus"), leave())
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/848
   *
   * Amend's list of commits in the Commit window closed by itself when the panel said that the
   * focus went to the IDE's frame: the backend then finds none of its popups in focus. A dialog the
   * backend paints reports its own focus, and a loss after it would take that away again.
   */
  @Test
  fun aPaneNamesThePopupThatTakesTheFocus() {
    lateinit var project: RdProjectId
    fakeBackend.backend { project = it.addSolution(1, "/work/alpha").projectId }
    fakeBackend.settle()
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    var state = session.state.value
    val sent = mutableListOf<LxWindowEvent>()
    val focus = LuxFocus { state }
    val panel = LuxFocus.Panel { sent += it as LxWindowEvent }
    fun lost(): LxWindowEvent? {
      focus.enter(panel)
      sent.clear()
      focus.leave(panel)
      return sent.singleOrNull()
    }
    assertIs<LxIdeFrameRef>(lost()?.oppositeWindow)

    fakeBackend.backend {
      val popup = it.showBackendListPopup(7, project, "", "Last Commit")
      popup.dataId.set(42)
      popup.loaded.fire(Unit)
    }
    fakeBackend.settle()
    state = session.state.value
    assertEquals(42, assertIs<LxPopupWindowRef>(lost()?.oppositeWindow).id)

    state = state.copy(luxDialogs = listOf(LuxDialog(2, false, false, true, "", 300, 200)))
    assertEquals(null, lost(), "a painted dialog")
  }
}
