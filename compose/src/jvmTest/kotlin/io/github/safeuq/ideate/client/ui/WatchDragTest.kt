package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EditorShown
import io.github.safeuq.ideate.client.session.TextDrop
import io.github.safeuq.ideate.client.session.TextDropBetween
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorShown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class WatchDragTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFF26282E)),
      emptyMap(),
    )
  private val added = mutableListOf<String>()
  private val carets = mutableListOf<Pair<Int, Int?>>()

  /** Presses at [from] of the tagged element, moves to [to] and lets go. */
  private fun ComposeUiTest.drag(from: Offset, to: Offset, beforeDrop: () -> Unit = {}) {
    val area = onNodeWithTag("area")
    area.performMouseInput {
      moveTo(from)
      press()
      moveTo(from + Offset(3f, 0f))
      moveTo(from + Offset(10f, 0f))
      moveTo(to)
    }
    waitForIdle()
    beforeDrop()
    area.performMouseInput { release() }
    waitForIdle()
  }

  /**
   * Selected text could not be dragged to the watches. Without the variables on screen, and from
   * outside the selection, the mouse still selects.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/748
   */
  @Test
  fun selectedTextIsDraggedToTheWatches() {
    val text = "total + other + more"
    val file =
      EditorFile("/A.java", "$text\nb\n", emptyList(), emptyList(), editable = true)
        .copy(selectionStart = 0, selectionEnd = text.length, caret = text.length)
    lateinit var drag: WatchDrag
    showUi(
      400,
      300,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.size(400.dp, 300.dp).testTag("area")) {
            WatchDragArea {
              drag = LocalWatchDrag.current
              EditorView(
                file,
                scheme,
                EditorActions(
                  type = {},
                  key = {},
                  moveCaret = { caret, anchor, _ -> carets += caret to anchor },
                  undo = {},
                  redo = {},
                ),
                Modifier.size(400.dp, 200.dp),
                inlineValues = rememberInlineValueLinks(file.path, emptyMap()) { _, _, _, _ -> },
              )
            }
          }
        }
      },
    ) {
      val inText = Offset(100f, 10f)
      val below = Offset(200f, 250f)
      drag(inText, below)
      assertEquals(emptyList(), added)
      assertEquals(false, carets.isEmpty(), "the mouse selected nothing")

      carets.clear()
      drag.target = WatchDrag.Target(Rect(0f, 200f, 400f, 300f)) { added += it }
      val hint = IdeateBundle.message("debug.watch.drop")
      drag(inText, below) { onNodeWithText(hint).assertExists() }
      onNodeWithText(hint).assertDoesNotExist()
      assertEquals(listOf(text), added)
      assertEquals(emptyList(), carets)
      // Let go in the editor nothing happens.
      drag(inText, Offset(100f, 150f)) { onNodeWithText(hint).assertDoesNotExist() }
      assertEquals(listOf(text), added)
      assertEquals(emptyList(), carets)
      // A click in the selection still places the caret.
      onNodeWithTag("area").performMouseInput {
        moveTo(inText)
        press()
        release()
      }
      mainClock.advanceTimeBy(1000)
      waitForIdle()
      assertEquals(false, carets.isEmpty(), "the click placed no caret")
    }
  }

  /**
   * Selected text is dragged to another place of the editor, where a caret shows; Escape, a drop on
   * itself and the setting turned off move nothing.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/767
   */
  @Test
  fun selectedTextIsDraggedInTheEditor() {
    val content = "one two\nthree\nfour"
    val file =
      EditorFile("/work/Notes.txt", content, emptyList(), emptyList(), editable = true)
        .copy(selectionStart = 0, selectionEnd = 7, caret = 7)
    val drops = mutableListOf<TextDrop>()
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.size(400.dp, 200.dp).testTag("area")) {
            WatchDragArea {
              EditorView(
                file,
                scheme,
                EditorActions(
                  type = {},
                  key = {},
                  moveCaret = { caret, anchor, _ -> carets += caret to anchor },
                  undo = {},
                  redo = {},
                  dropText = { drops += it },
                ),
                Modifier.size(400.dp, 200.dp),
                inlineValues = rememberInlineValueLinks(file.path, emptyMap()) { _, _, _, _ -> },
              )
            }
          }
        }
      },
    ) {
      val inText = Offset(100f, 10f)
      val below = Offset(390f, 150f)
      drag(inText, below) { onNodeWithTag("drop caret").assertExists() }
      assertEquals(listOf(TextDrop(content, 0, 7, content.length, copies = false)), drops)
      assertEquals(emptyList(), carets)
      onNodeWithTag("drop caret").assertDoesNotExist()

      drops.clear()
      drag(inText, Offset(110f, 10f)) { onNodeWithTag("drop caret").assertDoesNotExist() }
      drag(inText, below) {
        onNodeWithTag("area").performKeyInput { pressKey(Key.Escape) }
        onNodeWithTag("drop caret").assertDoesNotExist()
      }
      assertEquals(emptyList(), drops)
      assertEquals(emptyList(), carets)

      try {
        editorShown = EditorShown(dragAndDrop = false)
        drag(inText, below)
      } finally {
        editorShown = EditorShown()
      }
      assertEquals(emptyList(), drops)
      assertEquals(false, carets.isEmpty(), "the mouse selected nothing")
    }
  }

  /**
   * Selected text is dragged to the editor beside: another file, or the same one in both halves of
   * a split.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/849
   */
  @Test
  fun selectedTextIsDraggedToTheEditorBeside() {
    val left =
      EditorFile(
          "/work/Left.txt",
          "one two\nthree\nfour",
          emptyList(),
          emptyList(),
          editable = true,
        )
        .copy(selectionStart = 0, selectionEnd = 7, caret = 7)
    var right by
      mutableStateOf(
        EditorFile("/work/Right.txt", "five\nsix", emptyList(), emptyList(), editable = true),
      )
    val drops = mutableListOf<Pair<String, Any>>()
    @Composable
    fun Editor(name: String, file: EditorFile) =
      EditorView(
        file,
        scheme,
        EditorActions(
          type = {},
          key = {},
          moveCaret = { caret, anchor, _ -> carets += caret to anchor },
          undo = {},
          redo = {},
          dropText = { drops += name to it },
          dropFrom = { drops += name to it },
        ),
        Modifier.size(300.dp, 200.dp),
        inlineValues = rememberInlineValueLinks(file.path, emptyMap()) { _, _, _, _ -> },
      )
    showUi(
      600,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.size(600.dp, 200.dp).testTag("area")) {
            WatchDragArea {
              Row {
                Editor("left", left)
                Editor("right", right)
              }
            }
          }
        }
      },
    ) {
      val inText = Offset(100f, 10f)
      val beside = Offset(590f, 150f)
      drag(inText, beside) {
        val place = onNodeWithTag("drop caret").fetchSemanticsNode().positionInRoot
        assertTrue(place.x > 300, "the caret is at $place")
      }
      onNodeWithTag("drop caret").assertDoesNotExist()
      val end = right.text.length
      assertEquals("right" to TextDropBetween(left, right, end, copies = false), drops.single())
      assertEquals(emptyList(), carets)

      drops.clear()
      right = left
      waitForIdle()
      drag(inText, beside)
      val moved = TextDrop(left.text, 0, 7, left.text.length, copies = false)
      assertEquals("right" to moved, drops.single())
      // In the dragged text itself, in the other half.
      drops.clear()
      drag(inText, Offset(400f, 10f)) { onNodeWithTag("drop caret").assertDoesNotExist() }
      assertEquals(emptyList(), drops)
    }
  }

  /**
   * Another file opened in the same place: a press below its text is counted in its own lines, not
   * in those of the longer file before it.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/849
   */
  @Test
  fun aPressBelowTheTextAfterAnotherFileWasOpened() {
    fun file(name: String, text: String) =
      EditorFile("/work/$name", text, emptyList(), emptyList(), editable = true)
    var shown by mutableStateOf(file("Long.txt", "line\n".repeat(20)))
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.size(300.dp, 200.dp).testTag("area")) {
            WatchDragArea {
              EditorView(
                shown,
                scheme,
                EditorActions(
                  type = {},
                  key = {},
                  moveCaret = { caret, anchor, _ -> carets += caret to anchor },
                  undo = {},
                  redo = {},
                  dropText = {},
                ),
                Modifier.size(300.dp, 200.dp),
                inlineValues = rememberInlineValueLinks(shown.path, emptyMap()) { _, _, _, _ -> },
              )
            }
          }
        }
      },
    ) {
      shown = file("Short.txt", "one\ntwo").copy(selectionStart = 0, selectionEnd = 3, caret = 3)
      waitForIdle()
      onNodeWithTag("area").performMouseInput {
        moveTo(Offset(150f, 170f))
        press()
        release()
      }
      waitForIdle()
      assertEquals("one\ntwo".length, carets.last().first)
    }
  }

  /**
   * A value's row is dragged, but not on itself; a click stays a click.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/748
   */
  @Test
  fun aRowIsDraggedToTheWatches() {
    showUi(
      200,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box(Modifier.size(200.dp).testTag("area")) {
            WatchDragArea {
              val drag = LocalWatchDrag.current
              drag.target = WatchDrag.Target(Rect(0f, 0f, 200f, 200f)) { added += it }
              Column {
                listOf("total", "names").forEach { name ->
                  Box(
                    Modifier.size(200.dp, 40.dp).height(40.dp).dragsToWatches(name, drag) { own ->
                      WatchDrag.Dragged(name, null, own) { it.add(name) }
                    },
                  )
                }
              }
            }
          }
        }
      },
    ) {
      drag(Offset(20f, 20f), Offset(80f, 25f))
      assertEquals(emptyList(), added)
      drag(Offset(20f, 60f), Offset(80f, 25f))
      drag(Offset(20f, 20f), Offset(80f, 150f))
      assertEquals(listOf("names", "total"), added)
    }
  }
}
