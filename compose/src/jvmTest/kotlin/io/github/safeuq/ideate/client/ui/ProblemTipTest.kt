package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.HighlightInfo
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test

class ProblemTipTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFF26282E)),
      emptyMap(),
    )

  /**
   * The tip lay over the open Quick Documentation popup, which has the same place.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/715
   */
  @Test
  fun noProblemsTipWhileAPopupIsOpenAtTheCaret() {
    var withPopup by mutableStateOf(false)
    val info = HighlightInfo("WARNING", 300, "Never used", null, null, null, false, false)
    val unused = Highlight(1, 0, 10, 0, TextStyle(), info)
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            EditorFile(
              "/A.java",
              "int unused;\n\n\n",
              listOf(unused),
              emptyList(),
              editable = true,
            ),
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            caretPopup =
              if (withPopup) EditorCaretPopup({ Box(Modifier.size(60.dp, 40.dp)) }) else null,
          )
        }
      },
    ) {
      onNodeWithTag("editor").performMouseInput {
        moveTo(Offset(100 * density, 10 * density))
        moveTo(Offset(101 * density, 10 * density))
      }
      mainClock.advanceTimeBy(2_000)
      waitForIdle()
      onAllNodesWithText("Never used").assertCountEquals(1)
      // At once: a little later it closes anyway here, where the popup takes the mouse from the
      // editor. In the app the popup is a window of its own and the mouse stays.
      mainClock.autoAdvance = false
      withPopup = true
      repeat(3) { mainClock.advanceTimeByFrame() }
      onAllNodesWithText("Never used").assertCountEquals(0)
    }
  }
}
