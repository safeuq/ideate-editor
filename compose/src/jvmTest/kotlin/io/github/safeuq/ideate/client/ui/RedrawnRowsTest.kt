package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which rows are put together again when something changes: a row asks for its icon each time. */
@OptIn(ExperimentalTestApi::class)
class RedrawnRowsTest {
  private val scheme =
    EditorScheme(
      "Test",
      listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFFFFFFF, background = 0xFF000000))),
      listOf(emptyMap()),
      emptyMap(),
    )

  /**
   * What is drawn on the rows reaches the layout in one value ([EditorLineMarks]), which is another
   * with each move of the caret. A row whose lambda held that value was put together again each
   * time.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/706
   */
  @Test
  fun aCaretMoveDrawsOnlyItsRowsAgain() {
    val names = (0..4).map { "$it" }
    val icons = names.mapIndexed { line, name ->
      GutterIcon(line * 3, listOf(name), id = line.toLong())
    }
    var file by
      mutableStateOf(
        EditorFile("/A.java", "aa\nbb\ncc\ndd\nee", emptyList(), emptyList())
          .copy(gutterIcons = icons, caret = 12),
      )
    val drawn = sortedSetOf<String>()
    showUi(
      400,
      200,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalIcons provides
            IconProvider { path ->
              drawn += path
              null
            },
        ) {
          EditorView(
            file,
            scheme,
            EditorActions({}, {}, { _, _, _ -> }, {}, {}),
            Modifier.size(400.dp, 200.dp),
          )
        }
      },
    ) {
      fun drawnAfter(change: () -> Unit): Set<String> {
        waitForIdle()
        drawn.clear()
        change()
        waitForIdle()
        return drawn.filterTo(sortedSetOf()) { it in names }
      }
      assertEquals(setOf("0", "4"), drawnAfter { file = file.copy(caret = 1) }, "to another row")
      assertEquals(emptySet(), drawnAfter { file = file.copy(caret = 2) }, "in its row")
    }
  }
}
