package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The light bulb, as IntelliJ's `IntentionsUIImpl` and `IntentionHintComponent` show it. */
class EditorBulbTest {
  private val file =
    EditorFile("/Main.java", "class Main {}\n", emptyList(), emptyList(), editable = true)
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(emptyMap()),
      emptyMap(),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/479
   *
   * An editor without the focus (it is in a Log box) asks for no bulb, as `IntentionsUIImpl.update`
   * returns when `editor.getContentComponent().hasFocus()` is false; a click into it asks again.
   */
  @Test
  fun onlyTheFocusedEditorAsksForTheBulb() {
    val asked = mutableListOf<Int>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        bulbAt = { offset, found ->
          asked += offset
          found(null)
        },
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.size(300.dp, 200.dp))
        }
      },
    ) {
      mainClock.advanceTimeBy(BULB_DELAY_MILLIS * 3)
      assertEquals(emptyList(), asked)
      onRoot().performClick()
      mainClock.advanceTimeBy(BULB_DELAY_MILLIS * 3)
      assertTrue(asked.isNotEmpty())
    }
  }

  /**
   * On a phone the Project window slides over the editor. The bulb was a popup, so it stayed on top
   * of that window and took its clicks.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/713
   */
  @Test
  fun aBulbLiesUnderWhatCoversTheEditor() {
    var covered by mutableStateOf(false)
    val clicked = mutableListOf<String>()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        bulbAt = { _, found -> found("bulb.svg") },
        runAction = { id, _ -> clicked += id },
      )
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          Box {
            EditorView(file, scheme, actions, Modifier.size(300.dp, 200.dp))
            if (covered) Box(Modifier.size(300.dp, 200.dp).clickable { clicked += "window" })
          }
        }
      },
    ) {
      onRoot().performClick()
      mainClock.advanceTimeBy(BULB_DELAY_MILLIS * 3)
      val bulb =
        onNodeWithContentDescription(IdeateBundle.message("editor.menu.show.context.actions"))
      bulb.performClick()
      covered = true
      waitForIdle()
      bulb.performClick()
      assertEquals(listOf("ShowIntentionActions", "window"), clicked)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/481
   *
   * `InlayRunToCursorEditorListener` sets `SHOW_INTENTION_BULB_ON_ANOTHER_LINE` while a program is
   * paused: the bulb leaves the caret line and goes right by the button's width and gap.
   */
  @Test
  fun aPausedProgramMovesTheBulbAwayFromTheRunToCursorButton() {
    var isPaused by mutableStateOf(false)
    val text = "class A {\n\n      first();\n}"
    val paused = RunToCursorActions(null, { _, answer -> answer(true) }, {}, {})
    val actions =
      EditorActions({}, {}, { _, _, _ -> }, {}, {}, bulbAt = { _, found -> found("bulb.svg") })
    showUi(
      300,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile("/A.java", text, emptyList(), emptyList(), caret = text.indexOf("first")),
            scheme,
            actions,
            Modifier.size(300.dp, 200.dp),
            inlineValues =
              rememberInlineValueLinks(
                "/A.java",
                emptyMap(),
                runToCursor = paused.takeIf { isPaused },
              ) { _, _, _, _ ->
              },
          )
        }
      },
    ) {
      onRoot().performClick()
      mainClock.advanceTimeBy(BULB_DELAY_MILLIS * 3)
      fun bulb() =
        onNodeWithContentDescription(IdeateBundle.message("editor.menu.show.context.actions"))
          .fetchSemanticsNode()
          .boundsInRoot
      val running = bulb()
      assertEquals(44f + 3f, running.top, "in the caret line, the third of 22 px")
      isPaused = true
      waitForIdle()
      assertEquals(running.left + 24f, bulb().left)
      assertEquals(44f - 16f - 6f, bulb().top, "above the caret line")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/479
   *
   * `IntentionHintComponent.getPositionMultiLine`: with no room left of the text the bulb goes
   * above the line only when it fits in the visible area, else under it; on line 1 it went over the
   * tabs.
   */
  @Test
  fun aBulbWithNoRoomAboveGoesUnderTheLine() {
    // Line 20 px high; panel 6 + 16 + 6.
    assertEquals(20f + 6f, bulbTop(0f, 20f, roomLeft = false, icon = 16f, border = 6f))
    assertEquals(100f - 16f - 6f, bulbTop(100f, 20f, roomLeft = false, icon = 16f, border = 6f))
    assertEquals(100f + 2f, bulbTop(100f, 20f, roomLeft = true, icon = 16f, border = 6f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/479
   *
   * On a line with a logpoint's box (a block inlay above the text) the bulb goes above the box, by
   * `getPositionMultiLine`'s `panelAndInlayHeight = inlay + lineHeight - (inlay - panel) / 2`, and
   * is centred in the text line, not in the line plus its box.
   */
  @Test
  fun aBulbOnALineWithALogpointBoxClearsTheBox() {
    // Box 40 px above a 20 px line whose text starts at 140; panel 28: 40 + 20 - 6 = 54 above.
    assertEquals(140f - 54f + 6f, bulbTop(140f, 20f, false, 16f, 6f, inlayAbove = 40f))
    assertEquals(140f + 2f, bulbTop(140f, 20f, true, 16f, 6f, inlayAbove = 40f))
    // No room above the box: under the line.
    assertEquals(40f + 20f + 6f, bulbTop(40f, 20f, false, 16f, 6f, inlayAbove = 40f))
  }
}
