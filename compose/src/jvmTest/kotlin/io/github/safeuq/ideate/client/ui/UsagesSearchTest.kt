package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.text.AnnotatedString
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.LookupItem
import io.github.safeuq.ideate.client.session.LookupKey
import io.github.safeuq.ideate.client.session.ParameterInfoState
import io.github.safeuq.ideate.client.session.SignatureRow
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.UsageRow
import io.github.safeuq.ideate.client.session.UsagesPopup
import io.github.safeuq.ideate.client.testing.assertScreenshot
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/931
 *
 * What is typed while the usages popup is open searches its rows and never reaches the code.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class UsagesSearchTest {
  private val lines =
    listOf("int sum = total();", "print(total());", "return total() * 2;", "print(-total());")
  private var usages by
    mutableStateOf<UsagesPopup?>(
      UsagesPopup(
        "/Order.java",
        "Method total()",
        "Project",
        lines.mapIndexed { index, line ->
          val start = line.indexOf("total")
          UsageRow(
            index,
            if (index == 2) "Bill.java" else "Order.java",
            10 + index,
            line,
            start,
            start + 5,
          )
        },
        complete = true,
      ),
    )

  private var lookup by mutableStateOf<Lookup?>(null)
  private var parameterInfo by mutableStateOf<ParameterInfoState?>(null)

  /** What reached the code, and the usages that were opened. */
  private val code = mutableListOf<String>()
  private val opened = mutableListOf<Int>()
  private lateinit var softKeyboard: EditorTextTarget
  private val clipboard =
    object : ClipboardManager {
      override fun getText() = AnnotatedString("turn\n")

      override fun setText(annotatedString: AnnotatedString) = error("nothing is copied")
    }
  private val actions =
    EditorActions(
      { code += it.toString() },
      { code += it.name },
      { _, _, _ -> },
      {},
      {},
      usagesKey = { key ->
        val popup = usages!!
        when (key) {
          LookupKey.UP -> usages = popup.copy(selected = (popup.selected - 1).mod(4))
          LookupKey.DOWN -> usages = popup.copy(selected = (popup.selected + 1).mod(4))
          LookupKey.ACCEPT -> opened += popup.selected
          LookupKey.CANCEL -> usages = null
        }
      },
      selectUsage = { usages = usages?.copy(selected = it) },
      paste = { code += it },
      runAction = { id, answered ->
        code += id
        answered(true)
      },
    )

  private fun editor(check: ComposeUiTest.() -> Unit) =
    showUi(
      800,
      300,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalClipboardManager provides clipboard,
          LocalEditorTextInput provides
            { target ->
              softKeyboard = target
              Modifier
            },
        ) {
          val focus = remember { FocusRequester() }
          EditorView(
            EditorFile(
              "/Order.java",
              "class Order {}\n",
              emptyList(),
              emptyList(),
              editable = true,
            ),
            EditorScheme(
              "Test",
              listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
              listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
              emptyMap(),
            ),
            actions,
            Modifier.fillMaxSize().focusRequester(focus),
            usages = usages,
            lookup = lookup,
            parameterInfo = parameterInfo,
          )
          LaunchedEffect(Unit) { focus.requestFocus() }
        }
      },
      check,
    )

  private fun ComposeUiTest.press(key: Key, character: Int = 0xFFFF) {
    onNode(isFocused()).performKeyPress(KeyEvent(key, KeyEventType.KeyDown, character))
    waitForIdle()
  }

  private fun ComposeUiTest.typeText(text: String) = text.forEach {
    press(Key(it.uppercaseChar().code), it.code)
  }

  @Test
  fun typingGoesToTheNextRowWithTheText() = editor {
    typeText("pri")
    assertEquals(1, usages!!.selected)
    onNodeWithText("pri").assertExists()
    onNodeWithText("return total() * 2;").assertExists()
    assertScreenshot("usages-search", onNode(isPopup()))
    press(Key.DirectionDown)
    assertEquals(3, usages!!.selected)
    press(Key.DirectionDown)
    assertEquals(1, usages!!.selected)
    press(Key.DirectionUp)
    assertEquals(3, usages!!.selected)
    repeat(4) { press(Key.Backspace) }
    typeText("bill")
    assertEquals(2, usages!!.selected)
    press(Key.Escape)
    onNodeWithText("bill").assertDoesNotExist()
    press(Key.DirectionUp)
    typeText("r")
    press(Key.Enter)
    assertEquals(listOf(1), opened)
    press(Key.Escape)
    assertEquals(null, usages)
    assertEquals(emptyList(), code)
    typeText("x")
    assertEquals(listOf("x"), code)
  }

  @Test
  fun noOtherKeyReachesTheCode() = editor {
    press(Key.Spacebar, ' '.code)
    press(Key.Backspace)
    press(Key.Delete)
    press(Key.Tab)
    press(Key.NumPadEnter)
    assertEquals(emptyList(), code)
    assertEquals(listOf(0), opened)
  }

  @Test
  fun theSoftKeyboardSearchesToo() = editor {
    val soft = KeyboardText { softKeyboard }
    soft.setComposing("r")
    soft.setComposing("re")
    waitForIdle()
    assertEquals(2, usages!!.selected)
    soft.commit("re")
    soft.deleteBefore(2)
    soft.deleteBefore(1)
    waitForIdle()
    onNodeWithText("return total() * 2;").assertExists()
    soft.commit("\n")
    assertEquals(listOf(2), opened)
    assertEquals(emptyList(), code)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/914
   *
   * The usages have the keys, so the code has no caret, as in IntelliJ. Completion and Parameter
   * Info leave the keys and the caret in the code.
   */
  @Test
  fun onlyThePopupWithTheKeysHidesTheCaret() = editor {
    // Over more than one blink.
    fun isCaretDrawn() =
      (1..15).any {
        mainClock.advanceTimeBy(100)
        val pixels = onAllNodes(isRoot()).onFirst().captureToImage().toPixelMap()
        (0 until pixels.width).any { x ->
          (0 until pixels.height step 4).any { y -> pixels[x, y] == Color.Red }
        }
      }
    assertEquals(false, isCaretDrawn(), "usages")
    usages = null
    waitForIdle()
    assertEquals(true, isCaretDrawn(), "no popup")
    val item = LookupItem("1", "total", "total", "", "int", null, bold = false, strikeout = false)
    lookup = Lookup("/Order.java", listOf(item), 0, "", focused = true, advertisement = null)
    waitForIdle()
    onNode(isPopup()).assertExists()
    assertEquals(true, isCaretDrawn(), "completion")
    lookup = null
    val signature = SignatureRow("int count", 0 until 9)
    parameterInfo = ParameterInfoState("/Order.java", 0, 5, listOf(signature), 0)
    waitForIdle()
    onNode(isPopup()).assertExists()
    assertEquals(true, isCaretDrawn(), "parameter info")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/933
   *
   * The popup has the keys, so no shortcut runs in the editor behind it. Paste goes to the open
   * search field and does nothing without one.
   */
  @Test
  fun aShortcutDoesNotReachTheCode() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.DEFAULT_IDEA_KEYMAP}" />""")
    try {
      editor {
        fun control(key: Key) {
          onNode(isFocused())
            .performKeyPress(KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = true))
          waitForIdle()
        }
        control(Key.V)
        softKeyboard.pasteClipboard()
        waitForIdle()
        assertEquals(0, usages!!.selected)
        typeText("re")
        control(Key.V)
        assertEquals(2, usages!!.selected)
        onNodeWithText("return ").assertExists()
        control(Key.D)
        control(Key.Y)
        assertEquals(emptyList(), code)
        press(Key.Escape)
        press(Key.Escape)
        control(Key.V)
        assertEquals(listOf("turn\n"), code)
      }
    } finally {
      KeymapManager.loadState(null)
    }
  }
}
