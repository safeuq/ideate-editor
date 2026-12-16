package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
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
        moveCaret = { _, _ -> },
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
}
