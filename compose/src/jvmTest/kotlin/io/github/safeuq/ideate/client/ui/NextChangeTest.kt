package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.ChangeMarker
import io.github.safeuq.ideate.client.session.ChangeMarkers
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NextChangeTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFF1E1F22)),
      emptyMap(),
    )

  // Lines of 10 characters each: line n starts at 10 n.
  private val text = (0..199).joinToString("\n") { "line %04d".format(it) }

  private var file by
    mutableStateOf(
      EditorFile(
        "/a.txt",
        text,
        emptyList(),
        emptyList(),
        changeMarkers =
          listOf(
            // Lines 50 to 52, and a deletion before line 120.
            ChangeMarker(1, 500, 529, ChangeMarkers.MODIFIED),
            ChangeMarker(2, 1200, 1200, ChangeMarkers.DELETED),
          ),
      ),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/760
   *
   * Next Change moves the caret to the last line of the first change below it, scrolls there and
   * shows the change's popup under that line; Previous Change goes back. Without a change that way
   * nothing happens.
   */
  @Test
  fun `next and previous change`() {
    val shownEditor = ShownEditor()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { caret, anchor, _ ->
          file = file.copy(caret = caret, selectionStart = anchor, selectionEnd = caret)
        },
        undo = {},
        redo = {},
      )
    showUi(
      400,
      300,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(400.dp, 300.dp).testTag("editor"),
            shownEditor = shownEditor,
          )
        }
      },
    ) {
      fun run(actionId: String): Int {
        runOnIdle { assertTrue(checkNotNull(shownEditor.perform)(actionId)) }
        waitForIdle()
        return file.caret
      }
      // ScrollType.CENTER: the change's last line is a third of the 300 dp down, the popup under
      // it.
      fun assertPopup(next: Boolean) {
        val button = onNodeWithContentDescription("Next Change")
        val top = button.getUnclippedBoundsInRoot().top
        assertTrue(top in 110.dp..140.dp, "The popup's button is at $top")
        if (next) button.assertIsEnabled() else button.assertIsNotEnabled()
      }
      assertEquals(0, run("VcsShowPrevChangeMarker"), "no change above")
      assertEquals(520, run("VcsShowNextChangeMarker"))
      assertPopup(next = true)
      assertEquals(1200, run("VcsShowNextChangeMarker"))
      assertPopup(next = false)
      assertEquals(1200, run("VcsShowNextChangeMarker"), "no change below")
      assertEquals(520, run("VcsShowPrevChangeMarker"))
      assertPopup(next = true)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/777
   *
   * Android's Back closes the popup, as Escape does. It left the session.
   */
  @Test
  fun `back closes the change popup`() {
    val shownEditor = ShownEditor()
    var back: (() -> Unit)? = null
    showUi(
      400,
      300,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalBackHandler provides { enabled, onBack -> back = onBack.takeIf { enabled } },
        ) {
          EditorView(
            file,
            scheme,
            EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {}),
            Modifier.size(400.dp, 300.dp),
            shownEditor = shownEditor,
          )
        }
      },
    ) {
      assertNull(back, "nothing to close")
      runOnIdle { checkNotNull(shownEditor.perform)("VcsShowNextChangeMarker") }
      waitForIdle()
      onNodeWithContentDescription("Next Change").assertExists()
      runOnIdle { checkNotNull(back)() }
      waitForIdle()
      onNodeWithContentDescription("Next Change").assertDoesNotExist()
      assertNull(back, "the next Back is the session's")
    }
  }
}
