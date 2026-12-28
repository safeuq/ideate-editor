package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.CodeVisionEntry
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EditorTab
import io.github.safeuq.ideate.client.session.Highlight
import io.github.safeuq.ideate.client.session.SavedScreen
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.session.ViewPlace
import io.github.safeuq.ideate.client.session.settled
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class SavedScreenPlaceTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(mapOf("CARET_COLOR" to 0xFFFF0000)),
      emptyMap(),
    )

  /** The first row on screen of [file], after [scrollTo] when given, and the last report. */
  private fun show(file: EditorFile, scrollTo: Int? = null): Pair<Int, ViewPlace> {
    val places = EditorPlaces()
    var reported: ViewPlace? = null
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        caretFromTop = { _, fromTop, top -> reported = ViewPlace(fromTop, top) },
      )
    var first = -1
    showUi(
      600,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.requiredSize(600.dp), places = places)
        }
      },
    ) {
      val list = places.of(file.path).listState
      if (scrollTo != null) runOnIdle { runBlocking { list.scrollToItem(scrollTo) } }
      waitForIdle()
      first = list.firstVisibleItemIndex
    }
    return first to checkNotNull(reported)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1120
   *
   * The screen saved while the user reads far from the caret opens where they were reading, also
   * with texts above lines between the two.
   */
  @Test
  fun theSavedScreenOpensWhereTheUserWasReading() {
    val usages = CodeVisionEntry("references", "2 usages")
    val file =
      EditorFile(
        "/Main.java",
        "line\n".repeat(2_000),
        List(200) {
          Highlight(it.toLong(), it * 50, it * 50 + 4, 0, TextStyle(), codeVision = usages)
        },
        emptyList(),
        editable = true,
        caret = 25,
      )
    val (first, place) = show(file, scrollTo = 1_503)
    assertEquals(1_503 to 1_503 * 5, first to place.top)
    val shown = SessionState(editors = listOf(file), selectedEditor = file.path).settled()
    val tab = EditorTab(shown.splitters.currentWindow.id, file.path)
    val saved = SavedScreen.of(shown, emptyMap(), mapOf(tab to place)).toState()
    assertEquals(1_503, show(saved.editors.single()).first)
  }
}
