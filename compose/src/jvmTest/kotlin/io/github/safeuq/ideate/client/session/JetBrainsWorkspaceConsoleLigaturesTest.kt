package io.github.safeuq.ideate.client.session

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Row 169's leftover: the console's "Enable ligatures". IntelliJ's console uses the editor's font
 * settings unless "Use console font instead of the default" is on (`AppConsoleFontOptions`,
 * `options/console-font.xml`, component `ConsoleFont`, `USE_EDITOR_FONT` default true, written as
 * `value="false"` only when off); then its own `USE_LIGATURES` (`AbstractColorsScheme
 * .getConsoleFontPreferences`, lines 813-816).
 */
class JetBrainsWorkspaceConsoleLigaturesTest {
  private val projectId = "6d9b208e-6ee1-4ef7-90f7-ad353e610b57:3M6vsUcRFtWmIj7kcJysZPs4ZkY"
  private val root = Files.createTempDirectory("ideate-jetbrains").toFile()
  private val workspace = JetBrainsWorkspace(emptyList(), root)

  private fun font(file: String, component: String, options: String) {
    File(root, "options").mkdirs()
    File(root, "options/$file")
      .writeText("""<application><component name="$component">$options</component></application>""")
  }

  private val editorOn = """<option name="USE_LIGATURES" value="true" />"""
  private val ownFont = """<option name="USE_EDITOR_FONT" value="false" />"""

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Without console file the console follows the editor.
   */
  @Test
  fun withoutConsoleFileTheConsoleFollowsTheEditor() {
    assertEquals(false, workspace.ligatures(projectId).console)
    font("editor-font.xml", "DefaultFont", editorOn)
    assertEquals(
      Ligatures(editor = true, terminal = false, console = true),
      workspace.ligatures(projectId),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Console file without use editor font false still follows the editor.
   */
  @Test
  fun consoleFileWithoutUseEditorFontFalseStillFollowsTheEditor() {
    font("editor-font.xml", "DefaultFont", editorOn)
    // USE_EDITOR_FONT left out (its default, true): the console's own USE_LIGATURES is not used.
    font("console-font.xml", "ConsoleFont", """<option name="USE_LIGATURES" value="false" />""")
    assertEquals(true, workspace.ligatures(projectId).console)
    font("console-font.xml", "ConsoleFont", """<option name="USE_EDITOR_FONT" value="true" />""")
    assertEquals(true, workspace.ligatures(projectId).console)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Own console font uses its own ligatures.
   */
  @Test
  fun ownConsoleFontUsesItsOwnLigatures() {
    font("editor-font.xml", "DefaultFont", editorOn)
    font("console-font.xml", "ConsoleFont", ownFont)
    assertEquals(
      Ligatures(editor = true, terminal = false, console = false),
      workspace.ligatures(projectId),
    )
    font("editor-font.xml", "DefaultFont", "")
    font("console-font.xml", "ConsoleFont", ownFont + editorOn)
    assertEquals(
      Ligatures(editor = false, terminal = false, console = true),
      workspace.ligatures(projectId),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Options under another component are not the setting.
   */
  @Test
  fun optionsUnderAnotherComponentAreNotTheSetting() {
    font("console-font.xml", "DefaultFont", ownFont + editorOn)
    assertEquals(false, workspace.ligatures(projectId).console)
  }
}
