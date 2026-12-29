package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.testing.MemoryText
import io.github.safeuq.ideate.client.testing.saveTabs
import io.github.safeuq.ideate.client.testing.savedTabs
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenEditorsTest {

  private fun workspace() =
    JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile())

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/22
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/98
   *
   * The store the reopen fix introduced still reads the plain JSON format those versions saved.
   */
  @Test
  fun readsWhatAnOlderVersionSaved() {
    val storage = MemoryText()
    storage.text =
      """{"project:p1": {"files": ["/p/A.java", "/p/B.java"], "selected": "/p/B.java",
        "carets": {"/p/B.java": 3120}}}"""
    val store = OpenEditors(storage, workspace())
    assertEquals(
      SavedEditors(listOf("/p/A.java", "/p/B.java"), "/p/B.java", mapOf("/p/B.java" to 3120)),
      store.read("project:p1"),
    )
    assertNull(store.read("project:other"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/34
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/98
   *
   * Pane weights are kept per connection and a later save replaces the earlier one.
   */
  @Test
  fun keepsPanesByConnection() {
    val store = OpenEditors(MemoryText(), workspace())
    val project = "link:127.0.0.1:5991"
    assertEquals(emptyMap(), store.readPanes(project))
    store.savePanes(project, mapOf("left" to 0.28f, "leftSplit" to 0.6f))
    assertEquals(mapOf("left" to 0.28f, "leftSplit" to 0.6f), store.readPanes(project))
    store.savePanes(project, mapOf("left" to 0.4f))
    assertEquals(mapOf("left" to 0.4f), store.readPanes(project))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/98
   *
   * Keeps tabs by project id and panes by connection.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/66
   *
   * Tabs are kept under the backend's project id while panes stay under the connection's key, so
   * one backend on one port does not reopen another project's tabs.
   */
  @Test
  fun keepsTabsByProjectIdAndPanesByConnection() {
    val store = OpenEditors(MemoryText(), workspace())
    // One backend on one port opens different projects (no project folder: IdeaHome).
    val port5993 = store.slot("link:127.0.0.1:5993")
    val smokeId = "23888a6f-a97e-4246-b9a9-20a835ed6667:3MDuM4gn3BvOPth1xHooNd9f6Q3"
    val smoke = listOf(WorkspaceTab("/p/smoke/Main.java", current = true))
    port5993.saveTabs(smokeId, smoke)
    port5993.savePanes(mapOf("left" to 0.3f))
    assertNull(
      port5993.savedTabs("23888a6f-a97e-4246-b9a9-20a835ed6667:3LibQCLOYF1HXBYEh7knQaw3xks"),
    )
    // The same project through another address finds its tabs; panes stay with the connection.
    val tunnel = store.slot("ssh:me@mac:/p/smoke")
    assertEquals(smoke, tunnel.savedTabs(smokeId))
    assertEquals(emptyMap(), tunnel.readPanes())
    assertEquals(mapOf("left" to 0.3f), port5993.readPanes())
  }

  /**
   * The Debug window's divider was forgotten on quit. Its place and the frames filter start with
   * what JetBrains Client stored, and a choice made here goes to Ideate's own file.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/524
   */
  @Test
  fun theDebugWindowsChoicesAreKept() {
    val root = Files.createTempDirectory("ideate").toFile()
    val options = root.resolve("options").apply { mkdirs() }
    val other = options.resolve("other.xml")
    other.writeText(
      """<application><component name="PropertyService"><![CDATA[{"keyToString":
        {"debugger.layout.watches.defaultThreadsProportion": "0.2"}}]]></component></application>""",
    )
    options
      .resolve("debugger.xml")
      .writeText(
        """<application><component name="XDebuggerSettings"><data-views>
        <option name="showLibraryStackFrames" value="true" /></data-views></component></application>""",
      )
    val before = other.readText()
    val choices = MemoryText()
    fun slot() =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), root), choices).slot("link")
    assertEquals(0.2f, slot().debugFramesProportion("p1"))
    assertEquals(true, slot().showLibraryFrames("p1"))
    slot().saveDebugFramesProportion(0.4f)
    slot().saveShowLibraryFrames(false)
    assertEquals(0.4f, slot().debugFramesProportion("p1"))
    assertEquals(false, slot().showLibraryFrames("p1"))
    assertEquals(before, other.readText())
    assertNull(OpenEditors(MemoryText(), workspace()).slot("link").debugFramesProportion("p1"))
  }

  /**
   * The layouts and the divider of files with a preview go to Ideate's own file.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/739
   */
  @Test
  fun previewLayoutsAreKept() {
    val choices = MemoryText()
    fun slot() = OpenEditors(MemoryText(), workspace(), choices).slot("link")
    assertEquals(PreviewDefaults().proportion, slot().previewDefaults().proportion)
    val markdown = TabPreview(PreviewLayout.PREVIEW, PreviewLayout.EDITOR_AND_PREVIEW)
    slot().savePreviewDefaults(PreviewDefaults(mapOf(PreviewKind.MARKDOWN to markdown), 0.3f))
    assertEquals(
      PreviewDefaults(
        mapOf(PreviewKind.MARKDOWN to markdown, PreviewKind.SVG to TabPreview()),
        0.3f,
      ),
      slot().previewDefaults(),
    )
  }

  /**
   * Scroll to Results During Typing starts as JetBrains Client stored it; a choice made here goes
   * to Ideate's own file.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   */
  @Test
  fun scrollToResultsIsKept() {
    val root = Files.createTempDirectory("ideate").toFile()
    val find = root.resolve("options").apply { mkdirs() }.resolve("find.xml")
    val before =
      """<application><component name="FindSettings">
        <option name="SCROLL_TO_RESULTS_DURING_TYPING" value="false" /></component></application>"""
    find.writeText(before)
    val choices = MemoryText()
    fun slot() =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), root), choices).slot("link")
    assertEquals(false, slot().scrollToResults("p1"))
    slot().saveScrollToResults(true)
    assertEquals(true, slot().scrollToResults("p1"))
    assertEquals(before, find.readText())
    assertEquals(true, OpenEditors(MemoryText(), workspace()).slot("link").scrollToResults("p1"))
  }

  /**
   * What all editors show starts as JetBrains Client stored it; a choice made here goes to Ideate's
   * own file.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1154
   */
  @Test
  fun whatEditorsShowIsKept() {
    val root = Files.createTempDirectory("ideate").toFile()
    val options = root.resolve("options").apply { mkdirs() }
    val before =
      """<application><component name="UISettings">
        <option name="showBreakpointsOverLineNumbers" value="false" /></component></application>"""
    options.resolve("ui.lnf.xml").writeText(before)
    val choices = MemoryText()
    fun slot() =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), root), choices).slot("link")
    assertEquals(EditorShown(breakpointsOverLineNumbers = false), slot().editorShown("p1"))
    slot().saveEditorShown(BREAKPOINTS_OVER_NUMBERS, true)
    slot().saveEditorShown(LINE_NUMBERS_SHOWN, false)
    slot().saveEditorShown(INDENT_GUIDES_SHOWN, false)
    assertEquals(EditorShown(lineNumbers = false, indentGuides = false), slot().editorShown("p1"))
    assertEquals(before, options.resolve("ui.lnf.xml").readText())
  }

  /**
   * The names under the tool windows' icons start as JetBrains Client stored them; a choice made
   * here goes to Ideate's own file.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/557
   */
  @Test
  fun theToolWindowNamesAreKept() {
    val root = Files.createTempDirectory("ideate").toFile()
    val saved = root.resolve("options").apply { mkdirs() }.resolve("ui.lnf.xml")
    fun save(vararg options: Pair<String, String>) =
      saved.writeText(
        options.joinToString(
          "",
          """<application><component name="UISettings">""",
          "</component></application>",
        ) { (name, value) ->
          """<option name="$name" value="$value" />"""
        },
      )
    val choices = MemoryText()
    fun slot() =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), root), choices).slot("link")
    assertEquals(StripeNames(), slot().stripeNames("p1"))
    save("TOOL_WINDOW_LEFT_SIDE_CUSTOM_WIDTH" to "72")
    assertEquals(StripeNames(), slot().stripeNames("p1"))
    save(
      "SHOW_TOOL_WINDOW_NAMES" to "true",
      "TOOL_WINDOW_LEFT_SIDE_CUSTOM_WIDTH" to "72",
      "TOOL_WINDOW_RIGHT_SIDE_CUSTOM_WIDTH" to "59",
    )
    val before = saved.readText()
    assertEquals(StripeNames(72, 59), slot().stripeNames("p1"))
    slot().saveStripeNames(StripeNames(80, 59))
    assertEquals(StripeNames(80, 59), slot().stripeNames("p1"))
    slot().saveStripeNames(StripeNames())
    assertEquals(StripeNames(), slot().stripeNames("p1"))
    assertEquals(before, saved.readText())
  }

  /**
   * "Show values inline" (Settings, Data Views) is on until the file says otherwise.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/534
   */
  @Test
  fun valuesShowInTheEditorUnlessTurnedOff() {
    val root = Files.createTempDirectory("ideate").toFile()
    val slot =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), root), MemoryText()).slot("link")
    assertEquals(true, slot.showValuesInline("p1"))
    root
      .resolve("options")
      .apply { mkdirs() }
      .resolve("debugger.xml")
      .writeText(
        """<application><component name="XDebuggerSettings"><data-views>
        <show-values-inline>false</show-values-inline></data-views></component></application>""",
      )
    assertEquals(false, slot.showValuesInline("p1"))
  }

  /**
   * Calculate Retained Size is there only with the memory agent switched on.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun theMemoryAgentIsOffUntilItIsSwitchedOn() {
    val root = Files.createTempDirectory("ideate").toFile()
    val slot =
      OpenEditors(MemoryText(), JetBrainsWorkspace(emptyList(), root), MemoryText()).slot("link")
    assertEquals(false, slot.memoryAgent("p1"))
    root
      .resolve("options")
      .apply { mkdirs() }
      .resolve("debugger.xml")
      .writeText(
        """<application><component name="DebuggerSettings">
        <option name="ENABLE_MEMORY_AGENT" value="true" /></component></application>""",
      )
    assertEquals(true, slot.memoryAgent("p1"))
  }
}
