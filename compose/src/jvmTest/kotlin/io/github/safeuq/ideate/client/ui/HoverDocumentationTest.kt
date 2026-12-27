package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.Lookup
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The documentation of the symbol the mouse rests on.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/714
 */
@OptIn(ExperimentalTestApi::class)
class HoverDocumentationTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
      listOf(mapOf("CARET_ROW_COLOR" to 0xFF26282E)),
      emptyMap(),
    )
  private val asked = mutableListOf<Int?>()
  private var page by mutableStateOf<Int?>(null)
  private var lookup by mutableStateOf<Lookup?>(null)

  private fun show(test: ComposeUiTest.() -> Unit) {
    val file =
      EditorFile("/A.java", "aSymbolWithALongName()\n\n", emptyList(), emptyList(), editable = true)
    val actions =
      EditorActions(
        {},
        {},
        { _, _, _ -> },
        {},
        {},
        hoverDocumentation = {
          asked += it
          page = it
        },
      )
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(400.dp, 200.dp).testTag("editor"),
            lookup = lookup,
            hoverDocumentation =
              page?.let { offset ->
                { BasicText("page at $offset", Modifier.size(80.dp, 40.dp).testTag("page")) }
              },
          )
        }
      },
    ) {
      mainClock.autoAdvance = false
      test()
    }
  }

  /** The mouse goes there, in dp, and rests. */
  private fun ComposeUiTest.restAt(tag: String, x: Float, y: Float, milliseconds: Long = 1500) {
    onNodeWithTag(tag).performMouseInput { moveTo(Offset(x * density, y * density)) }
    mainClock.advanceTimeBy(milliseconds)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * It is asked for once, with the symbol's start, after the mouse rested. It stays while the mouse
   * is over it and after a click in it; a click in the editor closes it.
   */
  @Test
  fun theMouseOnASymbolShowsItsPage() = show {
    restAt("editor", 100f, 10f, milliseconds = 100)
    assertEquals(emptyList(), asked)
    restAt("editor", 104f, 10f)
    assertEquals(listOf<Int?>(0), asked)
    onNodeWithText("page at 0").assertExists()

    restAt("page", 5f, 5f)
    onNodeWithText("page at 0").assertExists()
    onNodeWithTag("page").performMouseInput { click(Offset(5f, 5f)) }
    restAt("editor", 380f, 190f)
    onNodeWithText("page at 0").assertExists()

    onNodeWithTag("editor").performMouseInput { click(Offset(380f * density, 190f * density)) }
    mainClock.advanceTimeBy(500)
    onNodeWithText("page at 0").assertDoesNotExist()
    assertEquals(listOf(0, null), asked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/947
   *
   * With the completion list open the mouse shows no page over it, and after it only once it moves.
   */
  @Test
  fun anOpenCompletionListKeepsThePageAway() = show {
    lookup = Lookup("/A.java", emptyList(), 0, "", true, null)
    mainClock.advanceTimeBy(100)
    restAt("editor", 100f, 10f)
    lookup = null
    mainClock.advanceTimeBy(1500)
    assertEquals(emptyList(), asked)
    restAt("editor", 104f, 10f)
    assertEquals(listOf<Int?>(0), asked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * Without a click it closes soon after the mouse left the symbol and the popup.
   */
  @Test
  fun itClosesWhenTheMouseLeaves() = show {
    restAt("editor", 100f, 10f)
    restAt("editor", 380f, 190f)
    onNodeWithText("page at 0").assertDoesNotExist()
    assertEquals(listOf(0, null), asked)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/714
   *
   * The page can go by a click in it, to the tool window: the next move shows it again.
   */
  @Test
  fun theMouseWorksAfterThePageWentElsewhere() = show {
    restAt("editor", 100f, 10f)
    restAt("page", 5f, 5f)
    onNodeWithTag("page").performMouseInput { click(Offset(5f, 5f)) }
    page = null
    mainClock.advanceTimeBy(500)
    restAt("editor", 100f, 10f)
    restAt("editor", 104f, 10f)
    onNodeWithText("page at 0").assertExists()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/714 */
  @Test
  fun aSymbolIsAnIdentifierOrOneCharacter() {
    val text = "a.count1 (b)"
    assertEquals(
      listOf(0..0, 1..1, 2..7, 2..7, null, 9..9, null),
      listOf(0, 1, 2, 7, 8, 9, 12).map { HoverContext.wordAt(text, it) },
    )
  }
}
