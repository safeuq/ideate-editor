package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.session.TextStyle
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.expectEditorSchemes
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.sendEditorSchemes
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.keymap.Keymap
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.changeEditorFontSize
import io.github.safeuq.ideate.client.ui.theme.consoleFont
import io.github.safeuq.ideate.client.ui.theme.editorFont
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/**
 * Increase and Decrease Font Size in All Editors.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/678
 */
@OptIn(ExperimentalTestApi::class)
class EditorFontSizeTest {
  @AfterTest
  fun reset() {
    changeEditorFontSize(13f)
    editorFont = EditorFont()
    consoleFont = EditorFont()
    KeymapDispatcher.reset()
    KeymapManager.loadState(null)
  }

  /** The macOS keys ⌃⇧. and ⌃⇧, one step each, from 8 to 40. */
  @Test
  fun theKeysChangeTheSizeWithinItsLimits() {
    KeymapManager.loadState("""<active_keymap name="${Keymap.MAC_OS_X_10_5_PLUS_KEYMAP}" />""")
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(emptyMap()),
        emptyMap(),
      )
    val file = EditorFile("/A.java", "a\nb\n", emptyList(), emptyList(), editable = true)
    val actions =
      EditorActions(type = {}, key = {}, moveCaret = { _, _, _ -> }, undo = {}, redo = {})
    showUi(
      200,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(file, scheme, actions, Modifier.size(200.dp, 100.dp).testTag("editor"))
        }
      },
    ) {
      fun press(key: Key) {
        onNodeWithTag("editor").performKeyInput {
          withKeysDown(listOf(Key.CtrlLeft, Key.ShiftLeft)) { pressKey(key) }
        }
        waitForIdle()
      }
      onNodeWithTag("editor").performMouseInput { click() }
      press(Key.Period)
      press(Key.Period)
      assertEquals(EditorFont(size = 15f), editorFont)
      press(Key.Comma)
      assertEquals(14f, editorFont.size)
      editorFont = EditorFont(size = 40f)
      waitForIdle()
      press(Key.Period)
      assertEquals(40f, editorFont.size)
      editorFont = EditorFont(size = 8f)
      waitForIdle()
      press(Key.Comma)
      assertEquals(8f, editorFont.size)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1148
   *
   * Active Editor > Increase and Decrease Font Size change this editor only, from 8 to 40; back at
   * the size of all editors it follows them again. In All Editors goes on from this editor's size
   * and takes it away.
   */
  @Test
  fun anEditorHasASizeOfItsOwn() {
    val scheme =
      EditorScheme(
        "Test",
        listOf(mapOf("TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = 0xFF1E1F22))),
        listOf(emptyMap()),
        emptyMap(),
      )
    var file by mutableStateOf(EditorFile("/A.java", "MMMM\nb\n", emptyList(), emptyList()))
    val shownEditor = ShownEditor()
    val actions =
      EditorActions(
        type = {},
        key = {},
        moveCaret = { _, _, _ -> },
        undo = {},
        redo = {},
        setFontSize = { file = file.copy(fontSize = it) },
      )
    showUi(
      200,
      100,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          EditorView(
            file,
            scheme,
            actions,
            Modifier.size(200.dp, 100.dp).testTag("editor"),
            shownEditor = shownEditor,
          )
        }
      },
    ) {
      fun pixels(): IntArray {
        waitForIdle()
        return onNodeWithTag("editor").captureToImage().toPixelMap().buffer.copyOf()
      }
      fun sizesAfter(actionId: String): Pair<Float?, Float> {
        waitForIdle()
        checkNotNull(shownEditor.perform)(actionId)
        waitForIdle()
        return file.fontSize to editorFont.size
      }
      val before = pixels()
      editorFont = EditorFont(size = 14f)
      val larger = pixels()
      editorFont = EditorFont()
      assertContentEquals(before, pixels())

      assertEquals(14f to 13f, sizesAfter("EditorIncreaseFontSize"))
      assertContentEquals(larger, pixels())
      assertEquals(null to 13f, sizesAfter("EditorDecreaseFontSize"))
      assertContentEquals(before, pixels())

      file = file.copy(fontSize = 20f)
      assertEquals(null to 21f, sizesAfter("EditorIncreaseFontSizeGlobal"))
      file = file.copy(fontSize = 40f)
      assertEquals(40f to 21f, sizesAfter("EditorIncreaseFontSize"))
      assertEquals(40f to 21f, sizesAfter("EditorIncreaseFontSizeGlobal"))
      file = file.copy(fontSize = 8f)
      assertEquals(8f to 21f, sizesAfter("EditorDecreaseFontSize"))
      sizesAfter("EditorResetFontSizeGlobal")
      assertEquals(null, file.fontSize)
    }
  }

  /**
   * The size is kept in Ideate's own file (deviation D24), goes before the one in
   * `editor-font.xml`, and the console and the terminal, which take the editor's font, follow.
   */
  @Test
  fun theChosenSizeIsKept() {
    val root = Files.createTempDirectory("ideate").toFile()
    val settings = root.resolve("options/editor-font.xml").apply { parentFile.mkdirs() }
    settings.writeText(
      """<application><component name="DefaultFont"><option name="FONT_SIZE" value="16" />
        <option name="LINE_SPACING" value="1.4" /></component></application>""",
    )
    val before = settings.readText()
    val choices = MemoryText()
    fun slot() =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), root), choices).slot("link")
    val fakeBackend = FakeBackend()
    try {
      fakeBackend.backend { protocol -> protocol.addSolution(1, "/home/demo") }
      fakeBackend.settle()
      val session = fakeBackend.session("/home/demo", savedEditors = slot())
      fakeBackend.settle()
      showUi(
        1200,
        900,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            ClientScreen(session.state.collectAsState().value, session)
          }
        },
      ) {
        waitUntil { editorFont.size == 16f }
        runOnIdle { changeEditorFontSize(17f) }
        waitUntil { consoleFont.size == 17f }
      }
    } finally {
      fakeBackend.close()
    }
    assertEquals(EditorFont(size = 17f, lineSpacing = 1.4f), slot().editorFont("p1"))
    assertEquals(17f, slot().consoleFont("p1").size)
    assertEquals(17f, slot().terminalFont("p1").size)
    assertEquals(before, settings.readText())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/758
   *
   * The main menu's rows act on the editor, which has no focus then. Reset removes the kept size,
   * so the one in `editor-font.xml` applies again.
   */
  @Test
  fun theMenuRowsChangeAndResetTheSize() {
    val root = Files.createTempDirectory("ideate").toFile()
    root
      .resolve("options/editor-font.xml")
      .apply { parentFile.mkdirs() }
      .writeText(
        """<application><component name="DefaultFont"><option name="FONT_SIZE" value="16" />
        </component></application>""",
      )
    val choices = MemoryText()
    choices.write("OTHER=kept")
    val slot =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), root), choices).slot("link")
    val fakeBackend = FakeBackend()
    try {
      fakeBackend.backend { protocol ->
        protocol.expectEditorSchemes()
        val solution = protocol.addSolution(1, "/home/demo")
        protocol.openDocument(solution.projectId, "/home/demo/A.java", "class A {}\n")
      }
      fakeBackend.settle()
      val session = fakeBackend.session("/home/demo", savedEditors = slot)
      fakeBackend.settle()
      fakeBackend.backend { protocol -> protocol.sendEditorSchemes() }
      fakeBackend.settle()
      showUi(
        1200,
        900,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            ClientScreen(session.state.collectAsState().value, session)
          }
        },
      ) {
        fun choose(label: String) {
          val menus = session.withClientRows(listOf(SubMenu("View", emptyList())))
          val row =
            menus.first().entries.filterIsInstance<MenuItem>().single {
              it.label == label
            }
          assertEquals(true, row.enabled)
          runOnIdle { row.onClick() }
          waitForIdle()
        }
        waitUntil { editorFont.size == 16f }
        choose("Increase Font Size in All Editors")
        waitUntil { consoleFont.size == 17f }
        assertEquals(17f, editorFont.size)
        choose("Reset Font Size in All Editors")
        waitUntil { consoleFont.size == 16f }
        assertEquals(16f, editorFont.size)
        assertEquals("OTHER=kept", choices.read())
      }
    } finally {
      fakeBackend.close()
    }
  }
}
