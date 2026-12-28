package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.EditorShown
import io.github.safeuq.ideate.client.session.EditorSwitch
import io.github.safeuq.ideate.client.session.GutterIcon
import io.github.safeuq.ideate.client.session.IndentGuide
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.editorShown
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse

class EditorSwitchTest {
  private var file by
    mutableStateOf(
      EditorFile(
        "/a.txt",
        "a {\n    b {\n        c\n    }\n}\n",
        emptyList(),
        listOf(IndentGuide(4, 1, 3)),
        gutterIcons = List(3) { GutterIcon(0, listOf("expui/run/run.svg"), id = it + 1L) },
      ),
    )

  @AfterTest
  fun resetSettings() {
    editorShown = EditorShown()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1102
   *
   * A switch turned in one editor makes it look as the setting does for all editors, and turning it
   * back makes it as before.
   */
  @Test
  fun `a switch changes the editor as the setting does`() {
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(mapOf("WHITESPACES" to 0xFF6F737A, "INDENT_GUIDE" to 0xFF313438)),
        emptyMap(),
      )
    val actions =
      EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {})
    val turned =
      mapOf(
        EditorSwitch.WHITESPACES to
          EditorShown().run { copy(whitespaces = whitespaces.copy(shown = true)) },
        EditorSwitch.LINE_NUMBERS to EditorShown(lineNumbers = false),
        EditorSwitch.GUTTER_ICONS to EditorShown(gutterIcons = false),
        EditorSwitch.INDENT_GUIDES to EditorShown(indentGuides = false),
      )
    showUi(
      300,
      160,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.size(300.dp, 160.dp).testTag("editor"))
        }
      },
    ) {
      fun pixels(): IntArray {
        waitForIdle()
        return onNodeWithTag("editor").captureToImage().toPixelMap().buffer.copyOf()
      }
      val before = pixels()
      for ((switch, setting) in turned) {
        editorShown = setting
        val wanted = pixels()
        assertFalse(wanted.contentEquals(before), "$switch: the setting changes nothing")
        editorShown = EditorShown()
        file = file.copy(switches = mapOf(switch to (switch == EditorSwitch.WHITESPACES)))
        assertContentEquals(wanted, pixels(), "$switch")
        file = file.copy(switches = emptyMap())
        assertContentEquals(before, pixels(), "$switch turned back")
      }
    }
  }
}
