package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.testing.readTabs
import io.github.safeuq.ideate.client.testing.save
import io.github.safeuq.ideate.client.ui.Place
import io.github.safeuq.ideate.client.ui.Side
import io.github.safeuq.ideate.client.ui.morePlace
import io.github.safeuq.ideate.client.ui.toolWindowButtons
import io.github.safeuq.ideate.client.ui.withMoreOn
import java.io.File
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.w3c.dom.Element

class JetBrainsWorkspaceTest {
  private val projectId = "6d9b208e-6ee1-4ef7-90f7-ad353e610b57:3M6vsUcRFtWmIj7kcJysZPs4ZkY"
  private val projectFolder = "projects/90838c858145b5a10d1aa545ebcbdb58dc32ba48"
  private val xtool = "/data/data/com.termux/files/home/Files/Projects/Xflow/xtool"

  private fun newRoot() = Files.createTempDirectory("ideate-jetbrains").toFile()

  private fun xml(file: File): Element =
    DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement

  private fun Element.all(name: String) =
    (0 until getElementsByTagName(name).length).map {
      getElementsByTagName(name).item(it) as Element
    }

  /** A root holding the real sample, as JetBrains Client left it for [projectId]. */
  private fun rootWithSample(): File {
    val root = newRoot()
    File(root, "$projectFolder/.idea").mkdirs()
    File(root, "$projectFolder/.idea/workspace.xml")
      .writeText(
        """<project version="4"><component name="ProjectId" id="3M6vsZ6tIYOZU24M22V6piMwnxX" /></project>""",
      )
    File(root, "workspace").mkdirs()
    File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")
      .writeText(javaClass.getResource("/jetbrains-workspace-sample.xml")!!.readText())
    return root
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/98
   *
   * Reads the tabs jet brains client saved.
   */
  @Test
  fun readsTheTabsJetBrainsClientSaved() {
    val workspace = JetBrainsWorkspace(emptyList(), rootWithSample())
    val tabs = checkNotNull(workspace.readTabs(projectId))
    assertEquals(5, tabs.size)
    assertEquals("$xtool/README.md", tabs[0].path)
    assertEquals(listOf(3), tabs.indices.filter { tabs[it].current })
    assertEquals(
      WorkspaceCaret(TextPosition(15, 0), TextPosition(15, 0), TextPosition(15, 0)),
      tabs[4].caret,
    )
    assertEquals(273, tabs[3].relativeCaretPosition)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A Markdown tab an older Ideate saved as plain text becomes IntelliJ's editor with a preview,
   * and keeps its caret.
   */
  @Test
  fun aMarkdownTabIsSavedInIntelliJsEditor() {
    val root = rootWithSample()
    val file = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")
    val old =
      """<leaf><file current-in-tab="true"><entry file="cwm:///p/Notes.md"><provider editor-type-id="text-editor" selected="true"><state relative-caret-position="40"><caret line="3" /></state></provider></entry></file></leaf>"""
    val sample = file.readText()
    file.writeText(
      sample.replaceRange(sample.indexOf("<leaf"), sample.indexOf("</leaf>") + 7, old),
    )
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val tab = checkNotNull(workspace.readTabs(projectId)).single()
    val chosen = tab.copy(previewLayout = TabPreview(PreviewLayout.PREVIEW))
    workspace.save(projectId, listOf(chosen.copy(caret = null, relativeCaretPosition = null)))
    assertEquals(chosen, workspace.readTabs(projectId)?.single())
    assertEquals(
      "split-provider[text-editor;markdown-preview-editor]",
      xml(file).all("provider").single().getAttribute("editor-type-id"),
    )
  }

  /** The sample's `<leaf>` in a split beside [other], as JetBrains Client writes one. */
  private fun splitSample(file: File, other: String) {
    // IntelliJ works the fingerprint out again.
    val sample = file.readText().replace(Regex(""" ideFingerprint="[^"]*""""), "")
    val leaf = sample.substring(sample.indexOf("<leaf"), sample.indexOf("</leaf>") + 7)
    file.writeText(
      sample.replace(
        leaf,
        """<splitter split-orientation="horizontal" split-proportion="0.3"><split-first>$leaf</split-first><split-second>$other</split-second></splitter>""",
      ),
    )
  }

  private val otherLeaf =
    """<leaf SIDE_TABS_SIZE_LIMIT_KEY="-1"><file pinned="true" current-in-tab="true"><entry file="cwm:///p/Other.java"><provider editor-type-id="text-editor" selected="true"><state><caret line="3" /></state></provider></entry></file></leaf>"""

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A split JetBrains Client saved comes back with its places and tabs, and a file open in both
   * halves keeps a caret in each. Before, Ideate knew only the first half.
   */
  @Test
  fun aSplitJetBrainsClientSavedIsReadAndSaved() {
    val root = rootWithSample()
    val file = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")
    splitSample(file, otherLeaf)
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val split = workspace.read(projectId) as SplitTree.Split
    assertEquals(listOf(5, 1), split.parts().map { it.tabs.size })
    assertEquals(false to 0.3f, split.stacked to split.proportion)
    val before = xml(file)

    workspace.save(projectId, split)
    assertEquals(split, workspace.read(projectId))
    fun Element.described(name: String) =
      all(name).map {
        it.textContent.filterNot(Char::isWhitespace) to it.attributes.length
      }
    for (name in listOf("splitter", "leaf", "file", "entry", "provider", "caret")) assertEquals(
      before.described(name),
      xml(file).described(name),
      name,
    )

    val shared = split.parts()[1].tabs.single()
    val elsewhere = WorkspaceCaret(TextPosition(9, 0), TextPosition(9, 0), TextPosition(9, 0))
    val changed =
      split.copy(
        first =
          SplitTree.Part(
            WorkspaceWindow(
              split.parts()[0].tabs + shared.copy(caret = elsewhere, current = false),
              isCurrent = true,
            ),
          ),
      )
    workspace.save(projectId, changed)
    assertEquals(changed, workspace.read(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A split in a split, one above the other, and back to one part.
   */
  @Test
  fun aSplitInASplitIsReadAsItWasSaved() {
    val root = rootWithSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    fun part(name: String) =
      SplitTree.Part(WorkspaceWindow(listOf(WorkspaceTab("/p/$name.java", current = true))))
    val nested =
      SplitTree.Split(
        stacked = false,
        part("A"),
        SplitTree.Split(stacked = true, part("B"), part("A"), 0.75f),
        0.25f,
      )
    workspace.save(projectId, nested)
    assertEquals(nested, workspace.read(projectId))
    workspace.save(projectId, part("B"))
    assertEquals(part("B"), workspace.read(projectId))
    val project = xml(File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml"))
    assertEquals(0 to 1, project.all("splitter").size to project.all("leaf").size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A half whose tabs Ideate can't show isn't an empty part of the screen.
   */
  @Test
  fun aHalfWithoutTabsIdeateKnowsIsLeftOut() {
    val root = rootWithSample()
    splitSample(File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml"), "<leaf />")
    assertEquals(5, JetBrainsWorkspace(emptyList(), root).readTabs(projectId)?.size)
  }

  /** The editor area in [file], e.g. `A|(B/U)`; U is a Run tab, which Ideate can't show. */
  private fun area(file: File): String {
    fun Element.kids(name: String) =
      (0 until childNodes.length)
        .mapNotNull { childNodes.item(it) as? Element }
        .filter { it.tagName == name }
    fun described(element: Element, inside: Boolean): String {
      val splitter = element.kids("splitter").singleOrNull()
      if (splitter == null)
        return element.kids("leaf").single().all("entry").joinToString("+") {
          it.getAttribute("file").removePrefix("cwm:///p/").replace(Regex("^tool.*"), "U")
        }
      val line = if (splitter.getAttribute("split-orientation") == "vertical") "/" else "|"
      val halves =
        listOf("split-first", "split-second").joinToString(line) {
          described(splitter.kids(it).single(), inside = true)
        }
      return if (inside) "($halves)" else halves
    }
    return described(
      xml(file).all("component").single { it.getAttribute("name") == "FileEditorManager" },
      inside = false,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * A half with only tabs Ideate can't show isn't drawn, but stays at its place in the file.
   * Before, its tabs went into the half before it, and JetBrains Client had one half less.
   */
  @Test
  fun aHalfIdeateDoesNotDrawStaysInTheFile() {
    fun leaf(vararg names: String) =
      names.joinToString("", "<leaf>", "</leaf>") { name ->
        val url = if (name == "U") toolWindowUrl("Run", "Main") else "cwm:///p/$name"
        """<file><entry file="$url"><provider editor-type-id="text-editor" selected="true" /></entry></file>"""
      }
    fun split(line: String, first: String, second: String) =
      """<splitter split-orientation="${if (line == "/") "vertical" else "horizontal"}" split-proportion="0.3"><split-first>$first</split-first><split-second>$second</split-second></splitter>"""
    fun part(vararg names: String) =
      SplitTree.Part(
        WorkspaceWindow(
          names.mapIndexed { at, name -> WorkspaceTab("/p/$name", current = at == 0) },
        ),
      )
    fun beside(first: SplitTree<WorkspaceWindow>, second: SplitTree<WorkspaceWindow>) =
      SplitTree.Split(stacked = false, first, second, 0.6f)
    val none = SplitTree.Part(WorkspaceWindow(emptyList()))

    fun saved(area: String, tabs: SplitTree<WorkspaceWindow>): String {
      val root = rootWithSample()
      val file = File(root, workspaceName)
      val sample = file.readText()
      val end = sample.indexOf("</leaf>") + 7
      file.writeText(sample.replaceRange(sample.indexOf("<leaf"), end, area))
      val workspace = JetBrainsWorkspace(emptyList(), root)
      workspace.save(projectId, tabs)
      assertEquals(
        tabs.parts().map { window -> window.tabs.map { it.path } },
        workspace.read(projectId)?.parts()?.map { window -> window.tabs.map { it.path } },
      )
      val once = file.readText()
      workspace.save(projectId, tabs)
      assertEquals(once, file.readText())
      return area(file)
    }
    val left = split("|", leaf("U"), leaf("A"))
    assertEquals("U|A", saved(left, part("A")))
    assertEquals("U|(A|B)", saved(left, beside(part("A"), part("B"))))
    assertEquals("U|C", saved(left, part("C")))
    assertEquals("U", saved(left, none))
    val nested = split("|", leaf("A"), split("/", leaf("B"), leaf("U")))
    assertEquals("A|(B/U)", saved(nested, beside(part("A"), part("B"))))
    assertEquals("A|U", saved(nested, part("A")))
    assertEquals("B/U", saved(nested, part("B")))
    assertEquals("U+A+B", saved(nested, part("A", "B")))
    // The half whose only file was closed still has the other tab.
    val mixed = split("|", leaf("A"), leaf("B", "U"))
    assertEquals("A|U", saved(mixed, part("A")))
    assertEquals("A|B+U", saved(mixed, beside(part("A"), part("B"))))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/737
   *
   * The layout of text and preview is IntelliJ's own in its split editor; the narrow window's is
   * kept beside it.
   */
  @Test
  fun aTabKeepsHowItsPreviewIsShown() {
    val root = rootWithSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val tabs = checkNotNull(workspace.readTabs(projectId))
    assertEquals(PreviewLayout.PREVIEW, tabs[0].previewLayout?.wide)
    val both = TabPreview(PreviewLayout.EDITOR_AND_PREVIEW, PreviewLayout.PREVIEW, isStacked = true)
    val picture = WorkspaceTab("/p/logo.svg", previewLayout = both)
    val changed = listOf(tabs[0].copy(previewLayout = both), picture) + tabs.drop(1)
    workspace.save(projectId, changed)
    assertEquals(changed, workspace.readTabs(projectId))
    val state = xml(File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")).all("state").first()
    assertEquals("SHOW_EDITOR_AND_PREVIEW", state.getAttribute("split_layout"))
    assertEquals("true", state.getAttribute("is_vertical_split"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/364
   *
   * A file open in two tabs is saved once, as the current tab when either is. Before, its stored
   * `<file>` was appended twice: the JDK DOM moved it (the later tab's place and state won), and
   * Android's DOM threw IndexOutOfBoundsException on every save, which crashed the app.
   */
  @Test
  fun aFileOpenTwiceIsSavedOnce() {
    val workspace = JetBrainsWorkspace(emptyList(), newRoot())
    workspace.save(projectId, listOf(WorkspaceTab("/p/A.java")))
    workspace.save(
      projectId,
      listOf(
        WorkspaceTab("/p/A.java", current = true),
        WorkspaceTab("/p/B.java"),
        WorkspaceTab("/p/A.java"),
      ),
    )
    val tabs = checkNotNull(workspace.readTabs(projectId))
    assertEquals(listOf("/p/A.java", "/p/B.java"), tabs.map { it.path })
    assertTrue(tabs[0].current)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/301
   *
   * Row 149: a JDK class tab keeps its VFS URL, and an entry saved without one still reads.
   */
  @Test
  fun aLibraryTabKeepsItsUrl() {
    val workspace = JetBrainsWorkspace(emptyList(), newRoot())
    val jdk = "/jdk/25.0.5!/java.base/java/lang/String.class"
    workspace.save(
      projectId,
      listOf(WorkspaceTab("/p/Main.java"), WorkspaceTab(jdk, current = true, url = "jrt://$jdk")),
    )
    val tabs = checkNotNull(workspace.readTabs(projectId))
    assertEquals(listOf(null, "jrt://$jdk"), tabs.map { it.url })
    assertEquals(jdk, tabs[1].path)
    assertTrue(tabs[1].current)
    // An older entry, without the attribute: found by its path as before.
    val old = checkNotNull(JetBrainsWorkspace(emptyList(), rootWithSample()).readTabs(projectId))
    assertTrue(old.all { it.url == null })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/98
   *
   * Writing keeps everything but the changed caret.
   */
  @Test
  fun writingKeepsEverythingButTheChangedCaret() {
    val root = rootWithSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val tabs = checkNotNull(workspace.readTabs(projectId))
    val moved = WorkspaceCaret(TextPosition(16, 4), TextPosition(16, 4), TextPosition(18, 0))
    workspace.save(
      projectId,
      tabs.mapIndexed { index, tab -> if (index == 4) tab.copy(caret = moved) else tab },
    )
    val project = xml(File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml"))
    // Other components stay.
    assertEquals(
      listOf("BookmarksManager", "FileEditorManager", "IdeDocumentHistory"),
      project.all("component").map { it.getAttribute("name") },
    )
    assertEquals("{}", project.all("component").last().textContent)
    // The leaf's cached tab info is left for JetBrains to work out again.
    assertFalse(project.all("leaf").single().hasAttribute("ideFingerprint"))
    assertEquals("-1", project.all("leaf").single().getAttribute("SIDE_TABS_SIZE_LIMIT_KEY"))
    // What we don't understand stays on its tab.
    val entries = project.all("entry")
    assertEquals("48451", entries[0].getAttribute("file-id"))
    assertEquals("1794673134749", entries[0].getAttribute("managing-fs"))
    assertEquals("file", entries[0].getAttribute("protocol"))
    assertEquals(
      "split-provider[text-editor;markdown-preview-editor]",
      entries[0].all("provider").single().getAttribute("editor-type-id"),
    )
    assertEquals("SHOW_PREVIEW", entries[0].all("state").single().getAttribute("split_layout"))
    assertEquals("true", entries[3].all("caret").single().getAttribute("lean-forward"))
    assertTrue(
      project.all("tab")[2].textContent.contains(""""tabTitle":"ContentionResolution.java""""),
    )
    // The changed caret is written as IntelliJ does: attributes that are 0 are left out.
    val caret = entries[4].all("caret").single()
    assertEquals(
      mapOf(
        "line" to "16",
        "column" to "4",
        "selection-start-line" to "16",
        "selection-start-column" to "4",
        "selection-end-line" to "18",
      ),
      (0 until caret.attributes.length).associate {
        caret.attributes.item(it).let { a -> a.nodeName to a.nodeValue }
      },
    )
    assertEquals("210", entries[4].all("state").single().getAttribute("relative-caret-position"))
    assertEquals(tabs.map { it.path }, checkNotNull(workspace.readTabs(projectId)).map { it.path })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/100
   *
   * Keeps the scroll unless given one.
   */
  @Test
  fun keepsTheScrollUnlessGivenOne() {
    val workspace = JetBrainsWorkspace(emptyList(), rootWithSample())
    val tabs = checkNotNull(workspace.readTabs(projectId))
    // Unknown (null) keeps the stored 273; a reported value replaces it.
    workspace.save(projectId, tabs.map { it.copy(relativeCaretPosition = null) })
    assertEquals(273, checkNotNull(workspace.readTabs(projectId))[3].relativeCaretPosition)
    workspace.save(
      projectId,
      tabs.mapIndexed { index, tab ->
        if (index == 3) tab.copy(relativeCaretPosition = 306) else tab
      },
    )
    assertEquals(306, checkNotNull(workspace.readTabs(projectId))[3].relativeCaretPosition)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/100
   *
   * Anchor is the selection end that is not the caret.
   */
  @Test
  fun anchorIsTheSelectionEndThatIsNotTheCaret() {
    val start = TextPosition(2, 1)
    val end = TextPosition(4, 0)
    // The caret at the end of the selection: the anchor is its start, and the other way round.
    assertEquals(start, WorkspaceCaret(end, start, end).anchorPosition())
    assertEquals(end, WorkspaceCaret(start, start, end).anchorPosition())
    // No selection: the anchor is the caret.
    assertEquals(start, WorkspaceCaret(start, start, start).anchorPosition())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/98
   *
   * Creates the project folder and its id.
   */
  @Test
  fun createsTheProjectFolderAndItsId() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(null, workspace.readTabs(projectId))
    workspace.save(projectId, listOf(WorkspaceTab("/p/Main.java", current = true)))
    val id =
      xml(File(root, "$projectFolder/.idea/workspace.xml"))
        .all("component")
        .single { it.getAttribute("name") == "ProjectId" }
        .getAttribute("id")
    assertEquals(27, id.length)
    assertTrue(File(root, "workspace/$id.xml").isFile)
    // The next save finds the same id.
    workspace.save(projectId, emptyList())
    assertEquals(listOf("$id.xml"), File(root, "workspace").list()!!.toList())
    assertEquals(emptyList(), workspace.readTabs(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/98
   *
   * Writes atab it has no entry for plainly.
   */
  @Test
  fun writesATabItHasNoEntryForPlainly() {
    val root = rootWithSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val backendOpened =
      WorkspaceTab(
        "/p/search/Hello.java",
        current = true,
        caret = WorkspaceCaret(TextPosition(2, 5), TextPosition(2, 5), TextPosition(2, 5)),
      )
    workspace.save(
      projectId,
      checkNotNull(workspace.readTabs(projectId)).map { it.copy(current = false) } + backendOpened,
    )
    val project = xml(File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml"))
    val file = project.all("file").last()
    assertEquals("true", file.getAttribute("current-in-tab"))
    // The earlier current tab is no longer current.
    assertFalse(project.all("file")[3].hasAttribute("current-in-tab"))
    val entry = file.all("entry").single()
    assertEquals("cwm:///p/search/Hello.java", entry.getAttribute("file"))
    assertEquals(
      listOf("file"),
      (0 until entry.attributes.length).map { entry.attributes.item(it).nodeName },
    )
    assertEquals("""{"tabTitle":"Hello.java"}""", file.all("tab").single().textContent)
    assertEquals(backendOpened, checkNotNull(workspace.readTabs(projectId)).last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/98
   *
   * Picks the product folder that has the project.
   */
  @Test
  fun picksTheProductFolderThatHasTheProject() {
    val without = newRoot().also { File(it, "projects/other").mkdirs() }
    val with = newRoot().also { File(it, projectFolder).mkdirs() }
    val own = newRoot()
    JetBrainsWorkspace(listOf(without, with), own).save(projectId, emptyList())
    assertTrue(File(with, "$projectFolder/.idea/workspace.xml").isFile)
    assertFalse(File(without, projectFolder).exists())
    // No product folder has the project: the first one with any `projects` folder.
    val another = "11111111-1111-1111-1111-111111111111:abc"
    JetBrainsWorkspace(listOf(newRoot(), without, with), own).save(another, emptyList())
    assertEquals(2, File(without, "projects").list()!!.size)
    assertNotNull(own)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/98
   *
   * Converts between offsets and positions.
   */
  @Test
  fun convertsBetweenOffsetsAndPositions() {
    val text = "ab\ncd\n\nef"
    for (offset in 0..text.length) assertEquals(offset, offsetOf(text, positionOf(text, offset)))
    assertEquals(TextPosition(1, 1), positionOf(text, 4))
    assertEquals(TextPosition(3, 0), positionOf(text, 7))
    // Past the end of a line or of the text.
    assertEquals(5, offsetOf(text, TextPosition(1, 40)))
    assertEquals(text.length, offsetOf(text, TextPosition(40, 0)))
  }

  /** The plan's sample (docs/plans/tool-window-layout.md, row 71 addendum). */
  private fun rootWithLayoutSample(): File {
    val root = newRoot()
    File(root, "$projectFolder/.idea").mkdirs()
    File(root, "$projectFolder/.idea/workspace.xml")
      .writeText("""<project version="4"><component name="ProjectId" id="3M6sfp1V" /></project>""")
    File(root, "workspace").mkdirs()
    File(root, "workspace/3M6sfp1V.xml")
      .writeText(
        """
        |<project version="4"><component name="ToolWindowManager"><layoutV2>
        |<window_info content_ui="combo" id="Project" order="0" visible="true" weight="0.20283565" />
        |<window_info id="Commit" order="2" weight="0.25" />
        |<window_info id="Structure" order="3" side_tool="true" weight="0.25" />
        |<window_info active="true" anchor="bottom" id="Run" order="5" visible="true" weight="0.32979703" />
        |<window_info anchor="right" id="Notifications" order="0" weight="0.25028935" />
        |<unified_weights bottom="0.32979703" left="0.20283565" right="0.25028935" top="0.4" />
        |</layoutV2><recentWindows><value>Run</value><value>Project</value></recentWindows></component></project>
        """
          .trimMargin(),
      )
    return root
  }

  private fun windowInfo(root: File, id: String) =
    xml(File(root, "workspace/3M6sfp1V.xml")).all("window_info").first {
      it.getAttribute("id") == id
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/171 Bug:
   * https://github.com/safeuq/ideate-editor/issues/172
   *
   * Layout round trip.
   */
  @Test
  fun layoutRoundTrip() {
    val workspace = JetBrainsWorkspace(emptyList(), newRoot())
    val layout =
      SavedLayout(
        visible = setOf("Commit", "Run"),
        unifiedWeights = mapOf("left" to 0.4f, "right" to 0.33f, "bottom" to 0.3f),
        sideWeights = emptyMap(),
        places =
          mapOf(
            "Commit" to Place.LEFT_TOP,
            "Run" to Place.BOTTOM_LEFT,
            "Project" to Place.LEFT_TOP,
          ),
        windowWeights = mapOf("Commit" to 0.4f, "Run" to 0.3f),
      )
    workspace.saveLayout(projectId, layout)
    val read = workspace.readLayout(projectId)!!
    assertEquals(layout.visible, read.visible)
    assertEquals(layout.unifiedWeights, read.unifiedWeights)
    assertEquals(layout.places, read.places.filterKeys { it in layout.places })
    assertEquals(layout.windowWeights, read.windowWeights.filterKeys { it in layout.windowWeights })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/505
   *
   * A project first opened in Ideate gets IntelliJ's whole default layout with Ideate's windows
   * merged in: JetBrains Client uses its own default only when the file has no layout
   * (`ToolWindowManagerState.noStateLoaded`), and a bundled window the file leaves out has no
   * button (`ToolWindowManagerImpl.isButtonNeeded`).
   */
  @Test
  fun theFirstSaveWritesIntelliJsDefaultLayout() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    workspace.saveLayout(
      projectId,
      SavedLayout(
        visible = setOf("Project", "Run"),
        unifiedWeights = emptyMap(),
        sideWeights = emptyMap(),
        places = mapOf("Project" to Place.LEFT_TOP, "Run" to Place.BOTTOM_LEFT),
      ),
    )
    val file = File(root, "workspace").listFiles()!!.single()
    fun line(window: Element) =
      listOf("anchor", "id", "order", "side_tool", "content_ui", "weight", "visible")
        .map { window.getAttribute(it) }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
    assertEquals(
      listOf(
        "Project 0 combo 0.25 true",
        "Commit 1 0.25",
        "Structure 2 true 0.25",
        "right Notifications 0 combo 0.25",
        "right AIAssistant 1 0.25",
        "right Database 2 0.25",
        "right Gradle 3 0.25",
        "right Maven 4 0.25",
        "bottom Version Control 0",
        "bottom Problems 1",
        "bottom Problems View 2",
        "bottom Terminal 3",
        "bottom Services 4",
        "bottom Run -1 true",
      ),
      xml(file).all("window_info").map(::line),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/505
   *
   * A file that has a layout gets no defaults, and a window only JetBrains Client knows keeps its
   * entry as it is.
   */
  @Test
  fun aLayoutTheClientWroteKeepsItsOwnWindows() {
    val root = rootWithLayoutSample()
    val file = File(root, "workspace/3M6sfp1V.xml")
    val own =
      """<window_info anchor="right" content_ui="combo" id="Air" order="1" show_stripe_button="false" weight="0.4" />"""
    file.writeText(file.readText().replace("<unified_weights", "$own<unified_weights"))
    val before = xml(file).all("window_info").map { it.getAttribute("id") }
    JetBrainsWorkspace(emptyList(), root)
      .saveLayout(
        projectId,
        SavedLayout(
          visible = setOf("Project"),
          unifiedWeights = emptyMap(),
          sideWeights = emptyMap(),
          places = mapOf("Project" to Place.LEFT_TOP, "Gradle" to Place.RIGHT_TOP),
        ),
      )
    assertEquals(before, xml(file).all("window_info").map { it.getAttribute("id") })
    val air = windowInfo(root, "Air")
    assertEquals("right", air.getAttribute("anchor"))
    assertEquals("combo", air.getAttribute("content_ui"))
    assertEquals("1", air.getAttribute("order"))
    assertEquals("false", air.getAttribute("show_stripe_button"))
    assertEquals("0.4", air.getAttribute("weight"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * A moved window's `order` is saved, also for a closed window the file didn't list, and read
   * back. An entry that had order -1 keeps Project's drop-down, which a missing `content_ui` would
   * now turn into tabs.
   */
  @Test
  fun theOrderOfTheButtonsIsSaved() {
    val root = rootWithLayoutSample()
    val file = File(root, "workspace/3M6sfp1V.xml")
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val places = mapOf("Bookmarks" to Place.LEFT_TOP, "Project" to Place.LEFT_TOP)
    val layout =
      SavedLayout(
        visible = emptySet(),
        unifiedWeights = emptyMap(),
        sideWeights = emptyMap(),
        places = places,
        orders = mapOf("Bookmarks" to 0, "Project" to 1),
      )
    workspace.saveLayout(projectId, layout)
    val orders = workspace.readLayout(projectId)!!.orders
    assertEquals(layout.orders, orders.filterKeys { it in places })

    // Run is in the file but not listed by the backend now: only its order changes.
    val run = windowInfo(root, "Run")
    workspace.saveLayout(projectId, layout.copy(orders = layout.orders + ("Run" to 7)))
    assertEquals("7", windowInfo(root, "Run").getAttribute("order"))
    assertEquals(run.getAttribute("anchor"), windowInfo(root, "Run").getAttribute("anchor"))
    assertEquals(run.getAttribute("visible"), windowInfo(root, "Run").getAttribute("visible"))

    file.writeText(
      file.readText().replace(Regex("""<window_info [^>]*id="Project"[^>]*/>"""), ""),
    )
    workspace.saveLayout(projectId, layout.copy(visible = setOf("Project"), orders = emptyMap()))
    assertEquals("-1", windowInfo(root, "Project").getAttribute("order"))
    workspace.saveLayout(projectId, layout)
    assertEquals("1", windowInfo(root, "Project").getAttribute("order"))
    assertEquals("combo", windowInfo(root, "Project").getAttribute("content_ui"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/536
   *
   * The bar ⋯ is on is `<moreButton side="right" />`, left out for the left one, as
   * `ToolWindowManagerStateImpl` writes it. A layout that says nothing leaves it.
   */
  @Test
  fun theSideOfTheMoreButtonIsSaved() {
    val root = rootWithLayoutSample()
    val file = File(root, "workspace/3M6sfp1V.xml")
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val layout = SavedLayout(emptySet(), emptyMap(), emptyMap())
    assertEquals(Side.LEFT, workspace.readLayout(projectId)!!.moreSide)
    workspace.saveLayout(projectId, layout.withMoreOn(Side.RIGHT))
    assertTrue(Regex("""<moreButton side="right" ?/>""") in file.readText())
    workspace.saveLayout(projectId, layout)
    val saved = workspace.readLayout(projectId)!!
    assertEquals(Side.RIGHT, saved.moreSide)

    // Under the right bar's last group.
    val buttons = toolWindowButtons(emptyList(), saved)
    assertEquals(Place.RIGHT_TOP, buttons.copy(byPlace = emptyMap()).morePlace())

    workspace.saveLayout(projectId, layout.withMoreOn(Side.LEFT))
    assertTrue("moreButton" !in file.readText())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/482
   *
   * Group Tabs is `content_ui="combo"`, left out for tabs; a window nothing is known of keeps its
   * entry. An entry Ideate made (order -1) without the attribute says nothing.
   */
  @Test
  fun groupTabsIsSavedAsContentUi() {
    val root = rootWithLayoutSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val read = workspace.readLayout(projectId)!!
    assertEquals(true, read.grouped["Project"])
    assertEquals(false, read.grouped["Run"])
    val layout =
      SavedLayout(
        visible = emptySet(),
        unifiedWeights = emptyMap(),
        sideWeights = emptyMap(),
        places =
          mapOf(
            "Project" to Place.LEFT_TOP,
            "Run" to Place.BOTTOM_LEFT,
            "Find" to Place.BOTTOM_LEFT,
          ),
      )
    workspace.saveLayout(
      projectId,
      layout.copy(visible = setOf("Find"), grouped = mapOf("Run" to true)),
    )
    assertEquals("combo", windowInfo(root, "Run").getAttribute("content_ui"))
    assertEquals("combo", windowInfo(root, "Project").getAttribute("content_ui"))
    assertEquals(null, workspace.readLayout(projectId)!!.grouped["Find"])

    workspace.saveLayout(
      projectId,
      layout.copy(grouped = mapOf("Run" to false, "Project" to false)),
    )
    assertFalse(windowInfo(root, "Run").hasAttribute("content_ui"))
    assertEquals(false, workspace.readLayout(projectId)!!.grouped["Project"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/512
   *
   * On a file an older Ideate wrote (order -1, no `content_ui`), Project is a drop-down until Group
   * Tabs is switched off, which is still off after the next read.
   */
  @Test
  fun groupTabsStaysOffOnAnOldLayoutFile() {
    val root = rootWithLayoutSample()
    val file = File(root, "workspace/3M6sfp1V.xml")
    file.writeText(
      file
        .readText()
        .replace(
          Regex("""<window_info[^>]*id="Project"[^>]*>"""),
          """<window_info id="Project" order="-1" visible="true" weight="0.33" />""",
        ),
    )
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val old = workspace.readLayout(projectId)!!
    assertEquals(null, old.grouped["Project"])
    workspace.saveLayout(projectId, old)
    assertFalse(windowInfo(root, "Project").hasAttribute("content_ui"))

    workspace.saveLayout(projectId, old.copy(grouped = old.grouped + ("Project" to false)))
    assertEquals("tabs", windowInfo(root, "Project").getAttribute("content_ui"))
    assertEquals(false, workspace.readLayout(projectId)!!.grouped["Project"])

    workspace.saveLayout(projectId, old.copy(grouped = old.grouped + ("Project" to true)))
    assertEquals(true, workspace.readLayout(projectId)!!.grouped["Project"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/171
   *
   * Saving into the sample keeps the rest.
   */
  @Test
  fun savingIntoTheSampleKeepsTheRest() {
    val root = rootWithLayoutSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    workspace.saveLayout(
      projectId,
      SavedLayout(
        visible = setOf("Commit", "Run"),
        unifiedWeights = mapOf("left" to 0.3f, "right" to 0.25f, "bottom" to 0.35f),
        sideWeights = emptyMap(),
        places =
          mapOf(
            "Project" to Place.LEFT_TOP,
            "Commit" to Place.LEFT_TOP,
            "Run" to Place.BOTTOM_LEFT,
          ),
      ),
    )
    val project = windowInfo(root, "Project")
    assertEquals("combo", project.getAttribute("content_ui"))
    assertEquals("0", project.getAttribute("order"))
    assertFalse(project.hasAttribute("visible"))
    assertEquals("true", windowInfo(root, "Commit").getAttribute("visible"))
    assertEquals("0.3", windowInfo(root, "Commit").getAttribute("weight"))
    assertEquals("5", windowInfo(root, "Run").getAttribute("order"))
    assertEquals("0.35", windowInfo(root, "Run").getAttribute("weight"))
    val notifications = windowInfo(root, "Notifications")
    assertEquals("right", notifications.getAttribute("anchor"))
    assertEquals("0.25028935", notifications.getAttribute("weight"))
    val document = xml(File(root, "workspace/3M6sfp1V.xml"))
    assertEquals(listOf("Run", "Project"), document.all("value").map { it.textContent })
    val unified = document.all("unified_weights").single()
    assertEquals("0.4", unified.getAttribute("top"))
    assertEquals("0.3", unified.getAttribute("left"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Each window keeps its own weight.
   */
  @Test
  fun eachWindowKeepsItsOwnWeight() {
    val root = rootWithLayoutSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    // Commit (closed) widened to 0.4 earlier; Project open at 0.2; Learn closed and new to the
    // file.
    workspace.saveLayout(
      projectId,
      SavedLayout(
        visible = setOf("Project"),
        unifiedWeights = mapOf("left" to 0.2f),
        sideWeights = emptyMap(),
        places =
          mapOf(
            "Project" to Place.LEFT_TOP,
            "Commit" to Place.LEFT_TOP,
            "Learn" to Place.LEFT_TOP,
            "Gradle" to Place.RIGHT_TOP,
          ),
        windowWeights = mapOf("Commit" to 0.4f, "Project" to 0.2f, "Learn" to 0.3f),
      ),
    )
    assertEquals("0.4", windowInfo(root, "Commit").getAttribute("weight"))
    assertFalse(windowInfo(root, "Commit").hasAttribute("visible"))
    assertEquals("0.2", windowInfo(root, "Project").getAttribute("weight"))
    // A closed window with its own weight is written; one with neither stays out.
    assertEquals("0.3", windowInfo(root, "Learn").getAttribute("weight"))
    assertTrue(
      xml(File(root, "workspace/3M6sfp1V.xml")).all("window_info").none {
        it.getAttribute("id") == "Gradle"
      },
    )
    val read = workspace.readLayout(projectId)!!
    assertEquals(0.4f, read.windowWeights["Commit"])
    assertEquals(0.25028935f, read.windowWeights["Notifications"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Row 169: each file on its own; a missing file or option, or false, is off.
   */
  @Test
  fun readsLigaturesForTheEditorAndTheTerminalSeparately() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(Ligatures(editor = false, terminal = false), workspace.ligatures(projectId))
    File(root, "options").mkdirs()
    fun font(file: String, component: String, option: String) =
      File(root, "options/$file")
        .writeText(
          """<application><component name="$component">$option</component></application>""",
        )
    font("editor-font.xml", "DefaultFont", """<option name="FONT_SIZE" value="12" />""")
    font("terminal-font.xml", "TerminalFontOptions", """<option name="FONT_SIZE" value="12" />""")
    assertEquals(Ligatures(editor = false, terminal = false), workspace.ligatures(projectId))
    font("editor-font.xml", "DefaultFont", """<option name="USE_LIGATURES" value="false" />""")
    font(
      "terminal-font.xml",
      "TerminalFontOptions",
      """<option name="USE_LIGATURES" value="false" />""",
    )
    assertEquals(Ligatures(editor = false, terminal = false), workspace.ligatures(projectId))
    font("editor-font.xml", "DefaultFont", """<option name="USE_LIGATURES" value="true" />""")
    assertEquals(Ligatures(editor = true, terminal = false), workspace.ligatures(projectId))
    font("editor-font.xml", "DefaultFont", "")
    font(
      "terminal-font.xml",
      "TerminalFontOptions",
      """<option name="USE_LIGATURES" value="true" />""",
    )
    assertEquals(Ligatures(editor = false, terminal = true), workspace.ligatures(projectId))
    // The option under another component is not the setting.
    font("editor-font.xml", "ConsoleFont", """<option name="USE_LIGATURES" value="true" />""")
    assertFalse(workspace.ligatures(projectId).editor)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Row 169: the size is FONT_SIZE_2D unless it is the default, then FONT_SIZE; unparsable is
   * IntelliJ's default.
   */
  @Test
  fun readsEditorFontSizeAndLineSpacing() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    // No file: IntelliJ's defaults (FontPreferences.java:21 and :23).
    assertEquals(EditorFont(size = 13f, lineSpacing = 1.2f), workspace.editorFont(projectId))
    File(root, "options").mkdirs()
    fun font(options: String) =
      File(root, "options/editor-font.xml")
        .writeText(
          """<application><component name="DefaultFont">$options</component></application>""",
        )
    font(
      """<option name="FONT_SIZE" value="12" />
              <option name="LINE_SPACING" value="1.5" />""",
    )
    assertEquals(EditorFont(size = 12f, lineSpacing = 1.5f), workspace.editorFont(projectId))
    // FONT_SIZE_2D that is not the default wins over FONT_SIZE (AppFontOptions.java:74-75).
    font(
      """<option name="FONT_SIZE" value="12" />
              <option name="FONT_SIZE_2D" value="14.5" />""",
    )
    assertEquals(EditorFont(size = 14.5f, lineSpacing = 1.2f), workspace.editorFont(projectId))
    // A FONT_SIZE_2D at the default loses to FONT_SIZE.
    font(
      """<option name="FONT_SIZE" value="12" />
              <option name="FONT_SIZE_2D" value="13" />""",
    )
    assertEquals(EditorFont(size = 12f, lineSpacing = 1.2f), workspace.editorFont(projectId))
    // Unparsable values and a missing LINE_SPACING give IntelliJ's defaults for those fields.
    font(
      """<option name="FONT_SIZE" value="big" />
              <option name="LINE_SPACING" value="wide" />""",
    )
    assertEquals(EditorFont(size = 13f, lineSpacing = 1.2f), workspace.editorFont(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/497
   *
   * The editor's and the terminal's families are read each from its own file; without a terminal
   * file the terminal takes the console's, which is the editor's. JetBrains Mono is the bundled
   * font, so naming it changes nothing.
   */
  @Test
  fun readsTheFontFamilies() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    File(root, "options").mkdirs()
    fun family(file: String, component: String, name: String) =
      File(root, "options/$file")
        .writeText(
          """<application><component name="$component">
              <option name="FONT_FAMILY" value="$name" /></component></application>""",
        )
    family("editor-font.xml", "DefaultFont", "JetBrains Mono")
    assertEquals(EditorFont(), workspace.editorFont(projectId))
    family("editor-font.xml", "DefaultFont", "Menlo")
    assertEquals(EditorFont(family = "Menlo"), workspace.editorFont(projectId))
    assertEquals(EditorFont(family = "Menlo"), workspace.consoleFont(projectId))
    assertEquals("Menlo", workspace.terminalFont(projectId).family)
    family("terminal-font.xml", "TerminalFontOptions", "Courier New")
    assertEquals("Menlo", workspace.editorFont(projectId).family)
    assertEquals("Courier New", workspace.terminalFont(projectId).family)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Row 169: the terminal's own file wins, its line spacing defaults to 1.0; without it the
   * console's font, a 1.2 line spacing becoming 1.0.
   */
  @Test
  fun readsTerminalFontSizeAndLineSpacing() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    File(root, "options").mkdirs()
    fun font(file: String, component: String, options: String) =
      File(root, "options/$file")
        .writeText(
          """<application><component name="$component">$options</component></application>""",
        )
    // The terminal's own file: size and line spacing from it.
    font(
      "terminal-font.xml",
      "TerminalFontOptions",
      """<option name="FONT_SIZE" value="14" /><option name="LINE_SPACING" value="1.1" />""",
    )
    assertEquals(EditorFont(size = 14f, lineSpacing = 1.1f), workspace.terminalFont(projectId))
    // No LINE_SPACING there: the terminal's default 1.0, not the editor's 1.2.
    font(
      "terminal-font.xml",
      "TerminalFontOptions",
      """<option name="FONT_SIZE" value="14" />""",
    )
    assertEquals(EditorFont(size = 14f, lineSpacing = 1.0f), workspace.terminalFont(projectId))
    // No terminal file: the console's font, which is the editor's; a default line spacing
    // becomes 1.0.
    File(root, "options/terminal-font.xml").delete()
    font("editor-font.xml", "DefaultFont", """<option name="FONT_SIZE" value="12" />""")
    assertEquals(EditorFont(size = 12f, lineSpacing = 1.0f), workspace.terminalFont(projectId))
    // A line spacing that is not the default is kept.
    font(
      "editor-font.xml",
      "DefaultFont",
      """<option name="FONT_SIZE" value="12" /><option name="LINE_SPACING" value="1.5" />""",
    )
    assertEquals(EditorFont(size = 12f, lineSpacing = 1.5f), workspace.terminalFont(projectId))
    // The console's own font when USE_EDITOR_FONT is false.
    font(
      "console-font.xml",
      "ConsoleFont",
      """<option name="USE_EDITOR_FONT" value="false" /><option name="FONT_SIZE" value="16" />""",
    )
    assertEquals(EditorFont(size = 16f, lineSpacing = 1.0f), workspace.terminalFont(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Row 169: the terminal's column spacing, 1.0 unless a whole setting widens the cells.
   */
  @Test
  fun readsTerminalColumnSpacing() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    File(root, "options").mkdirs()
    fun font(options: String) =
      File(root, "options/terminal-font.xml")
        .writeText(
          """<application><component name="TerminalFontOptions">$options</component></application>""",
        )
    // COLUMN_SPACING 1.2 widens the cells.
    font("""<option name="COLUMN_SPACING" value="1.2" />""")
    assertEquals(1.2f, workspace.terminalFont(projectId).columnSpacing)
    // No COLUMN_SPACING: the default 1.0.
    font("""<option name="FONT_SIZE" value="14" />""")
    assertEquals(1.0f, workspace.terminalFont(projectId).columnSpacing)
    // A value that does not parse: the default 1.0.
    font("""<option name="COLUMN_SPACING" value="x" />""")
    assertEquals(1.0f, workspace.terminalFont(projectId).columnSpacing)
    // No terminal-font.xml at all: 1.0.
    File(root, "options/terminal-font.xml").delete()
    assertEquals(1.0f, workspace.terminalFont(projectId).columnSpacing)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Row 169: the console's font is the editor's unless the console file says otherwise.
   */
  @Test
  fun readsConsoleFontSizeAndLineSpacing() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    File(root, "options").mkdirs()
    fun font(file: String, component: String, options: String) =
      File(root, "options/$file")
        .writeText(
          """<application><component name="$component">$options</component></application>""",
        )
    // No console file: the editor's values.
    font("editor-font.xml", "DefaultFont", """<option name="FONT_SIZE" value="12" />""")
    assertEquals(EditorFont(size = 12f, lineSpacing = 1.2f), workspace.consoleFont(projectId))
    // The console's own font: size by the shared rule, LINE_SPACING from the file.
    font(
      "console-font.xml",
      "ConsoleFont",
      """<option name="USE_EDITOR_FONT" value="false" /><option name="FONT_SIZE" value="15" /><option name="LINE_SPACING" value="1.4" />""",
    )
    assertEquals(EditorFont(size = 15f, lineSpacing = 1.4f), workspace.consoleFont(projectId))
    // No LINE_SPACING: the default 1.2, not the terminal's 1.0.
    font(
      "console-font.xml",
      "ConsoleFont",
      """<option name="USE_EDITOR_FONT" value="false" /><option name="FONT_SIZE" value="15" />""",
    )
    assertEquals(EditorFont(size = 15f, lineSpacing = 1.2f), workspace.consoleFont(projectId))
    // USE_EDITOR_FONT true: the editor's values even with a size in the console file.
    font(
      "console-font.xml",
      "ConsoleFont",
      """<option name="USE_EDITOR_FONT" value="true" /><option name="FONT_SIZE" value="15" />""",
    )
    assertEquals(EditorFont(size = 12f, lineSpacing = 1.2f), workspace.consoleFont(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/763
   *
   * The advanced settings for splits; the file has only those that differ from the default.
   */
  @Test
  fun readsSplitSettings() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(SplitSettings(), workspace.splitSettings(projectId))
    File(root, "options").mkdirs()
    File(root, "options/advancedSettings.xml")
      .writeText(
        """<application><component name="AdvancedSettings"><option name="settings"><map>
          <entry key="editor.normalize.splits" value="true" />
          <entry key="editor.open.inactive.splitter" value="false" />
          </map></option></component></application>""",
      )
    assertEquals(
      SplitSettings(equalizes = true, prefersOpenTab = false),
      workspace.splitSettings(projectId),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1025
   *
   * "Always show tool window header icons" is off unless the file says otherwise.
   */
  @Test
  fun readsAlwaysShowsHeaderIcons() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertFalse(workspace.alwaysShowsHeaderIcons(projectId))
    File(root, "options").mkdirs()
    File(root, "options/advancedSettings.xml")
      .writeText(
        """<application><component name="AdvancedSettings"><option name="settings"><map>
          <entry key="ide.always.show.tool.window.header.icons" value="true" />
          </map></option></component></application>""",
      )
    assertTrue(workspace.alwaysShowsHeaderIcons(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/196
   *
   * Row 169: the advanced setting's line-number size delta, -1 unless a whole number is saved.
   */
  @Test
  fun readsLineNumberFontSizeDelta() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    File(root, "options").mkdirs()
    val settings = File(root, "options/advancedSettings.xml")
    fun advanced(entries: String) =
      settings.writeText(
        """<application><component name="AdvancedSettings"><option name="settings"><map>$entries</map></option></component></application>""",
      )
    // No file: the default -1.
    assertEquals(-1, workspace.lineNumberFontSizeDelta(projectId))
    // A whole number wins.
    advanced("""<entry key="editor.gutter.linenumber.font.size.delta" value="0" />""")
    assertEquals(0, workspace.lineNumberFontSizeDelta(projectId))
    advanced("""<entry key="editor.gutter.linenumber.font.size.delta" value="2" />""")
    assertEquals(2, workspace.lineNumberFontSizeDelta(projectId))
    // A value that is not a whole number: the default -1.
    advanced("""<entry key="editor.gutter.linenumber.font.size.delta" value="x" />""")
    assertEquals(-1, workspace.lineNumberFontSizeDelta(projectId))
    // Other entries only: the default -1.
    advanced("""<entry key="ide.first.visible.frame.on.the.screen" value="true" />""")
    assertEquals(-1, workspace.lineNumberFontSizeDelta(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/436
   *
   * "Use custom font": the saved size only with overrideLafFonts, above 0; else macOS's 13.
   */
  @Test
  fun readsUiFontSize() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    File(root, "options").mkdirs()
    fun other(options: String) =
      File(root, "options/other.xml")
        .writeText(
          """<application><component name="NotRoamableUiSettings">$options</component></application>""",
        )
    // No file: the default 13.
    assertEquals(13f, workspace.uiFontSize(projectId))
    // The override with a size above 0 wins.
    other(
      """<option name="overrideLafFonts" value="true" /><option name="fontSize" value="15.0" />""",
    )
    assertEquals(15f, workspace.uiFontSize(projectId))
    // A size without the override: the default 13.
    other("""<option name="fontSize" value="15.0" />""")
    assertEquals(13f, workspace.uiFontSize(projectId))
    // 0 means "not set" (NotRoamableUiSettings.kt lines 88-90).
    other("""<option name="overrideLafFonts" value="true" /><option name="fontSize" value="0" />""")
    assertEquals(13f, workspace.uiFontSize(projectId))
    // A value that is not a number: the default 13.
    other("""<option name="overrideLafFonts" value="true" /><option name="fontSize" value="x" />""")
    assertEquals(13f, workspace.uiFontSize(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The terminal's options from `TerminalOptionsProvider`: IntelliJ's defaults without the file
   * (copy on selection off, mouse reporting and the audible bell on); `myCopyOnSelection` turns on
   * only for "true", `myReportMouse` and `mySoundBell` turn off only for "false".
   */
  @Test
  fun readsTerminalOptions() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    File(root, "options").mkdirs()
    fun terminal(options: String) =
      File(root, "options/terminal.xml")
        .writeText(
          """<application><component name="TerminalOptionsProvider">$options</component></application>""",
        )
    assertEquals(TerminalOptions(), workspace.terminalOptions(projectId))
    terminal(
      """<option name="myCopyOnSelection" value="true" /><option name="myReportMouse" value="false" /><option name="mySoundBell" value="false" />""",
    )
    assertEquals(
      TerminalOptions(copyOnSelection = true, mouseReporting = false, audibleBell = false),
      workspace.terminalOptions(projectId),
    )
    terminal("""<option name="myCopyOnSelection" value="false" />""")
    assertEquals(TerminalOptions(), workspace.terminalOptions(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/437
   *
   * Caret blinking (ms): the defaults, "false" turning the blinking off, the period clamped.
   */
  @Test
  fun readsCaretBlinking() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    File(root, "options").mkdirs()
    fun editor(options: String) =
      File(root, "options/editor.xml")
        .writeText(
          """<application><component name="EditorSettings">$options</component></application>""",
        )
    // No file: the defaults.
    assertEquals(CaretBlinking(), workspace.caretBlinking(projectId))
    // Only "false" turns the blinking off.
    editor("""<option name="IS_CARET_BLINKING" value="false" />""")
    assertEquals(CaretBlinking(blinking = false), workspace.caretBlinking(projectId))
    // The period: 800 is kept; below 10 and above 1500 are clamped into BLINKING_RANGE.
    editor("""<option name="CARET_BLINKING_PERIOD" value="800" />""")
    assertEquals(800L, workspace.caretBlinking(projectId).periodMillis)
    editor("""<option name="CARET_BLINKING_PERIOD" value="5" />""")
    assertEquals(10L, workspace.caretBlinking(projectId).periodMillis)
    editor("""<option name="CARET_BLINKING_PERIOD" value="4000" />""")
    assertEquals(1500L, workspace.caretBlinking(projectId).periodMillis)
    // A value that does not parse: the default 500.
    editor("""<option name="CARET_BLINKING_PERIOD" value="x" />""")
    assertEquals(500L, workspace.caretBlinking(projectId).periodMillis)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/438
   *
   * "Show line numbers" and "Show indent guides": both on by default, only "false" turns off.
   */
  @Test
  fun readsEditorShown() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    File(root, "options").mkdirs()
    fun editor(options: String) =
      File(root, "options/editor.xml")
        .writeText(
          """<application><component name="EditorSettings">$options</component></application>""",
        )
    // No file: both shown.
    assertEquals(EditorShown(), workspace.editorShown(projectId))
    // Each option "false" turns that one off.
    editor("""<option name="ARE_LINE_NUMBERS_SHOWN" value="false" />""")
    assertEquals(EditorShown(lineNumbers = false), workspace.editorShown(projectId))
    editor("""<option name="IS_INDENT_GUIDES_SHOWN" value="false" />""")
    assertEquals(EditorShown(indentGuides = false), workspace.editorShown(projectId))
    editor(
      """<option name="ARE_LINE_NUMBERS_SHOWN" value="true" />""",
    )
    // "true" keeps it on, and so does a value that is not a boolean.
    assertEquals(EditorShown(lineNumbers = true), workspace.editorShown(projectId))
    editor("""<option name="ARE_LINE_NUMBERS_SHOWN" value="x" />""")
    assertEquals(EditorShown(lineNumbers = true), workspace.editorShown(projectId))
    // Sticky lines: on by default, only "false" turns it off; the limit defaults to 5 and a
    // value that is not a number means 5.
    assertEquals(5, workspace.editorShown(projectId).stickyLinesLimit)
    editor("""<option name="SHOW_STICKY_LINES" value="false" />""")
    assertEquals(EditorShown(stickyLines = false), workspace.editorShown(projectId))
    editor("""<option name="STICKY_LINES_LIMIT" value="3" />""")
    assertEquals(3, workspace.editorShown(projectId).stickyLinesLimit)
    editor("""<option name="STICKY_LINES_LIMIT" value="x" />""")
    assertEquals(5, workspace.editorShown(projectId).stickyLinesLimit)
    editor("""<option name="ADDITIONAL_PAGE_AT_BOTTOM" value="true" />""")
    assertEquals(EditorShown(spaceAtBottom = true), workspace.editorShown(projectId))
    // Soft wraps: on for the default masks until the main editor is not among the places.
    editor("""<option name="USE_SOFT_WRAPS" value="CONSOLE;MAIN_EDITOR" />""")
    assertEquals(SoftWrapSettings(consoles = true), workspace.editorShown(projectId).softWraps)
    editor("""<option name="USE_SOFT_WRAPS" value="PREVIEW" />""")
    assertEquals(
      SoftWrapSettings(masks = null, previews = true),
      workspace.editorShown(projectId).softWraps,
    )
    editor("""<option name="USE_SOFT_WRAPS" value="" />""")
    assertEquals(SoftWrapSettings(masks = null), workspace.editorShown(projectId).softWraps)
    editor(
      """<option name="SOFT_WRAP_FILE_MASKS" value="*.java" />""" +
        """<option name="CUSTOM_SOFT_WRAP_INDENT" value="4" />""",
    )
    assertEquals(SoftWrapSettings("*.java", 4), workspace.editorShown(projectId).softWraps)
    editor("""<option name="USE_CUSTOM_SOFT_WRAP_INDENT" value="false" />""")
    assertEquals(SoftWrapSettings(indent = null), workspace.editorShown(projectId).softWraps)
    // Dragging selected text: on by default, only "false" turns it off.
    editor("""<option name="IS_DND_ENABLED" value="false" />""")
    assertEquals(EditorShown(dragAndDrop = false), workspace.editorShown(projectId))
    editor("")
    // The block caret: off by default, only "true" turns it on.
    assertEquals(EditorShown(), workspace.editorShown(projectId))
    editor("""<option name="IS_BLOCK_CURSOR" value="true" />""")
    assertEquals(EditorShown(blockCaret = true), workspace.editorShown(projectId))
    editor("""<option name="IS_BLOCK_CURSOR" value="x" />""")
    assertEquals(EditorShown(), workspace.editorShown(projectId))
    // The folding outline: on by default, only "false" turns it off.
    assertTrue(workspace.editorShown(projectId).foldingOutline)
    editor("""<option name="IS_FOLDING_OUTLINE_SHOWN" value="false" />""")
    assertEquals(EditorShown(foldingOutline = false), workspace.editorShown(projectId))
    editor("""<option name="IS_FOLDING_OUTLINE_SHOWN" value="x" />""")
    assertEquals(EditorShown(), workspace.editorShown(projectId))
    // Fold icons only on hover: on by default, only "false" turns it off.
    assertTrue(workspace.editorShown(projectId).foldingOutlineOnlyOnHover)
    editor("""<option name="IS_FOLDING_OUTLINE_SHOWN_ONLY_ON_HOVER" value="false" />""")
    assertEquals(
      EditorShown(foldingOutlineOnlyOnHover = false),
      workspace.editorShown(projectId),
    )
    editor("""<option name="IS_FOLDING_OUTLINE_SHOWN_ONLY_ON_HOVER" value="x" />""")
    assertTrue(workspace.editorShown(projectId).foldingOutlineOnlyOnHover)
    // The gutter icons: on by default, only "false" turns them off.
    assertTrue(workspace.editorShown(projectId).gutterIcons)
    editor("""<option name="ARE_GUTTER_ICONS_SHOWN" value="false" />""")
    assertEquals(EditorShown(gutterIcons = false), workspace.editorShown(projectId))
    editor("""<option name="ARE_GUTTER_ICONS_SHOWN" value="x" />""")
    assertEquals(EditorShown(), workspace.editorShown(projectId))
    // The full line height caret: off by default, only "true" turns it on.
    assertEquals(false, workspace.editorShown(projectId).fullLineHeightCaret)
    editor("""<option name="IS_FULL_LINE_HEIGHT_CURSOR" value="true" />""")
    assertEquals(true, workspace.editorShown(projectId).fullLineHeightCaret)
    editor("""<option name="IS_FULL_LINE_HEIGHT_CURSOR" value="x" />""")
    assertEquals(false, workspace.editorShown(projectId).fullLineHeightCaret)
    // Smart Home: on by default, only "false" turns it off.
    assertTrue(workspace.editorShown(projectId).smartHome)
    editor("""<option name="SMART_HOME" value="false" />""")
    assertEquals(
      EditorShown(smartHome = false),
      workspace.editorShown(projectId),
    )
    editor("""<option name="SMART_HOME" value="x" />""")
    assertTrue(workspace.editorShown(projectId).smartHome)
    // The whitespace settings: the marks are off by default, only "true" turns them on.
    assertEquals(Whitespaces(), workspace.editorShown(projectId).whitespaces)
    editor("""<option name="IS_WHITESPACES_SHOWN" value="true" />""")
    assertEquals(Whitespaces(shown = true), workspace.editorShown(projectId).whitespaces)
    editor(
      """<option name="IS_TRAILING_WHITESPACES_SHOWN" value="false" />
         <option name="IS_WHITESPACES_SHOWN" value="true" />""",
    )
    assertEquals(
      Whitespaces(shown = true, trailing = false),
      workspace.editorShown(projectId).whitespaces,
    )
    // Line numeration: ABSOLUTE by default, a name the enum does not know included.
    assertEquals(LineNumeration.ABSOLUTE, workspace.editorShown(projectId).lineNumeration)
    editor("""<option name="LINE_NUMERATION" value="RELATIVE" />""")
    assertEquals(LineNumeration.RELATIVE, workspace.editorShown(projectId).lineNumeration)
    editor("""<option name="LINE_NUMERATION" value="HYBRID" />""")
    assertEquals(LineNumeration.HYBRID, workspace.editorShown(projectId).lineNumeration)
    editor("""<option name="LINE_NUMERATION" value="x" />""")
    assertEquals(LineNumeration.ABSOLUTE, workspace.editorShown(projectId).lineNumeration)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Reads remember size for each tool window.
   */
  @Test
  fun readsRememberSizeForEachToolWindow() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertFalse(workspace.rememberSizeForEachToolWindow(projectId))
    File(root, "options").mkdirs()
    val settings = File(root, "options/ui.lnf.xml")
    settings.writeText(
      """<application><component name="UISettings"><option name="SHOW_MAIN_TOOLBAR" value="true" /></component></application>""",
    )
    assertFalse(workspace.rememberSizeForEachToolWindow(projectId))
    settings.writeText(
      """<application><component name="UISettings"><option name="REMEMBER_SIZE_FOR_EACH_TOOL_WINDOW_NEW_UI" value="true" /></component></application>""",
    )
    assertTrue(workspace.rememberSizeForEachToolWindow(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/171
   *
   * A split side gets a side weight pair.
   */
  @Test
  fun aSplitSideGetsASideWeightPair() {
    val root = rootWithLayoutSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    workspace.saveLayout(
      projectId,
      SavedLayout(
        visible = setOf("Project", "Structure"),
        unifiedWeights = mapOf("left" to 0.3f),
        sideWeights = mapOf("Project" to 0.6f, "Structure" to 0.4f),
        places = mapOf("Project" to Place.LEFT_TOP, "Structure" to Place.LEFT_BOTTOM),
      ),
    )
    assertEquals("0.6", windowInfo(root, "Project").getAttribute("sideWeight"))
    assertEquals("0.4", windowInfo(root, "Structure").getAttribute("sideWeight"))
    assertEquals(
      mapOf("Project" to 0.6f, "Structure" to 0.4f),
      workspace.readLayout(projectId)?.sideWeights,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/171
   *
   * A new window gets its place.
   */
  @Test
  fun aNewWindowGetsItsPlace() {
    val root = rootWithLayoutSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    workspace.saveLayout(
      projectId,
      SavedLayout(
        visible = setOf("Terminal", "Git", "Gradle"),
        unifiedWeights = mapOf("bottom" to 0.3f),
        sideWeights = emptyMap(),
        places =
          mapOf(
            "Terminal" to Place.BOTTOM_LEFT,
            "Gradle" to Place.RIGHT_TOP,
            "Git" to Place.LEFT_BOTTOM,
            "Learn" to Place.LEFT_TOP,
          ),
      ),
    )
    val terminal = windowInfo(root, "Terminal")
    assertEquals("bottom", terminal.getAttribute("anchor"))
    assertEquals("-1", terminal.getAttribute("order"))
    assertEquals("true", terminal.getAttribute("visible"))
    assertEquals("0.3", terminal.getAttribute("weight"))
    assertFalse(terminal.hasAttribute("side_tool"))
    assertEquals("right", windowInfo(root, "Gradle").getAttribute("anchor"))
    val git = windowInfo(root, "Git")
    assertFalse(git.hasAttribute("anchor"))
    assertEquals("true", git.getAttribute("side_tool"))
    // Closed and not in the file: left out, so JetBrains Client keeps its own default for it.
    assertTrue(
      xml(File(root, "workspace/3M6sfp1V.xml")).all("window_info").none {
        it.getAttribute("id") == "Learn"
      },
    )
  }

  /** The phone layouts' save: open windows, recent and Ideate's component, no widths. */
  private fun narrowLayout(ideate: IdeateLayout?, recent: List<String> = emptyList()) =
    SavedLayout(
      visible = setOf("Project", "Run"),
      unifiedWeights = emptyMap(),
      sideWeights = emptyMap(),
      places = mapOf("Project" to Place.LEFT_TOP, "Run" to Place.BOTTOM_LEFT),
      recent = recent,
      ideate = ideate,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Reads recent windows and Ideate layout.
   */
  @Test
  fun readsRecentWindowsAndIdeateLayout() {
    val root = rootWithLayoutSample()
    val file = File(root, "workspace/3M6sfp1V.xml")
    file.writeText(
      file
        .readText()
        .replace(
          "</project>",
          """<component name="IdeateToolWindowLayout"><portrait page="left"/>""" +
            """<compact width="0.42" page="bottom"/></component></project>""",
        ),
    )
    val layout = JetBrainsWorkspace(emptyList(), root).readLayout(projectId)!!
    assertEquals(listOf("Run", "Project"), layout.recent)
    assertEquals(IdeateLayout(Side.LEFT, 0.42f, Side.BOTTOM), layout.ideate)
    assertEquals(
      null,
      JetBrainsWorkspace(emptyList(), rootWithLayoutSample()).readLayout(projectId)!!.ideate,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Narrow save writes no widths.
   */
  @Test
  fun narrowSaveWritesNoWidths() {
    val root = rootWithLayoutSample()
    JetBrainsWorkspace(emptyList(), root).saveLayout(projectId, narrowLayout(IdeateLayout()))
    // Run is visible and keeps its own weight; Project gets none written.
    assertEquals("true", windowInfo(root, "Run").getAttribute("visible"))
    assertEquals("0.32979703", windowInfo(root, "Run").getAttribute("weight"))
    assertEquals("0.20283565", windowInfo(root, "Project").getAttribute("weight"))
    val unified = xml(File(root, "workspace/3M6sfp1V.xml")).all("unified_weights").single()
    assertEquals("0.20283565", unified.getAttribute("left"))
    assertEquals("0.32979703", unified.getAttribute("bottom"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * A new visible window gets no weight when narrow.
   */
  @Test
  fun aNewVisibleWindowGetsNoWeightWhenNarrow() {
    val workspace = JetBrainsWorkspace(emptyList(), newRoot())
    workspace.saveLayout(projectId, narrowLayout(null))
    val layout = workspace.readLayout(projectId)!!
    assertEquals(setOf("Project", "Run"), layout.visible)
    assertFalse("Run" in layout.windowWeights)
    assertEquals(emptyMap(), layout.unifiedWeights)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Ideate null leaves the component.
   */
  @Test
  fun ideateNullLeavesTheComponent() {
    val workspace = JetBrainsWorkspace(emptyList(), newRoot())
    workspace.saveLayout(projectId, narrowLayout(IdeateLayout(Side.RIGHT, 0.4f, null)))
    workspace.saveLayout(projectId, narrowLayout(null))
    assertEquals(IdeateLayout(Side.RIGHT, 0.4f, null), workspace.readLayout(projectId)!!.ideate)
    workspace.saveLayout(projectId, narrowLayout(IdeateLayout(compactPage = Side.LEFT)))
    assertEquals(IdeateLayout(compactPage = Side.LEFT), workspace.readLayout(projectId)!!.ideate)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/172
   *
   * Recent is written after layout v2.
   */
  @Test
  fun recentIsWrittenAfterLayoutV2() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    workspace.saveLayout(projectId, narrowLayout(null, recent = listOf("Run", "Project")))
    assertEquals(listOf("Run", "Project"), workspace.readLayout(projectId)!!.recent)
    val manager =
      File(root, "workspace").listFiles()!!.single().let(::xml).all("component").first {
        it.getAttribute("name") == "ToolWindowManager"
      }
    val children =
      (0 until manager.childNodes.length).mapNotNull {
        (manager.childNodes.item(it) as? Element)?.tagName
      }
    assertEquals(listOf("layoutV2", "recentWindows"), children)
    // Empty recent leaves the list as it is.
    workspace.saveLayout(projectId, narrowLayout(null))
    assertEquals(listOf("Run", "Project"), workspace.readLayout(projectId)!!.recent)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/245
   *
   * Problems options round trip keeps the rest.
   */
  @Test
  fun problemsOptionsRoundTripKeepsTheRest() {
    val root = rootWithSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(null, workspace.readProblemsOptions(projectId))
    val file = File(root, "$projectFolder/.idea/workspace.xml")
    // JetBrains Client's own options in the component stay.
    file.writeText(
      file
        .readText()
        .replace(
          "</project>",
          """<component name="ProblemsViewState"><option name="selectedTabId" value="ProjectErrors" />""" +
            """<option name="sortByName" value="true" /></component></project>""",
        ),
    )
    assertEquals(
      ProblemsOptions(emptySet(), byName = true),
      workspace.readProblemsOptions(projectId),
    )
    val options = ProblemsOptions(setOf(200, 100), bySeverity = false, groupByTool = true)
    workspace.saveProblemsOptions(projectId, options)
    assertEquals(options, workspace.readProblemsOptions(projectId))
    val state = xml(file).all("component").first { it.getAttribute("name") == "ProblemsViewState" }
    val named = state.all("option").map { it.getAttribute("name") }.filter { it.isNotEmpty() }
    // Defaults left out, as BaseState does; sortByName is back to its default.
    assertEquals(listOf("selectedTabId", "groupByToolId", "sortBySeverity"), named)
    assertEquals(
      listOf("100", "200"),
      state.all("hideBySeverity").single().all("option").map { it.getAttribute("value") },
    )
    assertTrue(xml(file).all("component").any { it.getAttribute("name") == "ProjectId" })
    // The old `<option name="hideBySeverity">` nesting reads too.
    file.writeText(
      file
        .readText()
        .replace(
          Regex("<hideBySeverity>.*?</hideBySeverity>", RegexOption.DOT_MATCHES_ALL),
          """<option name="hideBySeverity"><set><option value="300" /></set></option>""",
        ),
    )
    assertEquals(setOf(300), workspace.readProblemsOptions(projectId)!!.hiddenSeverities)
  }

  /**
   * A workspace.xml in the format IntelliJ writes (issue 363): ` />` empties, source attribute
   * order, `&quot;`/`&#10;`/`&#9;` in values, a CDATA `<tab>`, no final newline.
   */
  private fun formatSample() =
    """
    |<project version="4">
    |  <component name="VcsManagerConfiguration">
    |    <option name="MESSAGE" value="say &quot;hi&quot;&#10;again" />
    |    <option name="MAX_LINE" value="120&#9;t" />
    |    <option name="LAST_COMMIT_MESSAGE">x &lt; &gt; y</option>
    |  </component>
    |  <component name="FileEditorManager">
    |    <leaf SIDE_TABS_SIZE_LIMIT_KEY="300">
    |      <file pinned="true" current-in-tab="true">
    |        <entry file="cwm:///data/home/smoke/src/Main.java" file-id="48451" managing-fs="1794673134749" protocol="file">
    |          <provider editor-type-id="text-editor" selected="true">
    |            <state relative-caret-position="273">
    |              <caret line="13" column="31" selection-start-line="13" selection-start-column="31" selection-end-line="13" selection-end-column="31" />
    |            </state>
    |          </provider>
    |        </entry>
    |        <tab><![CDATA[{"tabTitle":"Main.java","foregroundColor":-3025959,"textAttributes":{"name":"a"},"icon":[]}]]></tab>
    |      </file>
    |      <file>
    |        <entry file="cwm:///data/home/smoke/src/Notes.md" file-id="48452" managing-fs="1794673134749" protocol="file">
    |          <provider editor-type-id="split-provider[text-editor;markdown-preview-editor]" selected="true">
    |            <state split_layout="SHOW_PREVIEW" is_vertical_split="false">
    |              <first_editor />
    |              <second_editor />
    |            </state>
    |          </provider>
    |        </entry>
    |        <tab><![CDATA[{"tabTitle":"Notes.md","foregroundColor":-3025959,"textAttributes":{"name":"a"},"icon":[]}]]></tab>
    |      </file>
    |    </leaf>
    |  </component>
    |</project>
    """
      .trimMargin()

  private fun layoutSample() =
    """
    |<project version="4">
    |  <component name="ToolWindowManager">
    |    <layoutV2>
    |      <window_info anchor="bottom" id="Run" order="5" visible="true" weight="0.3" />
    |      <window_info anchor="right" id="Notifications" order="0" visible="true" weight="0.25" />
    |      <unified_weights bottom="0.3" right="0.25" />
    |    </layoutV2>
    |    <recentWindows>
    |      <value>Run</value>
    |    </recentWindows>
    |  </component>
    |</project>
    """
      .trimMargin()

  private fun rootWithFormatSample(text: String): File {
    val root = newRoot()
    File(root, "$projectFolder/.idea").mkdirs()
    File(root, "$projectFolder/.idea/workspace.xml")
      .writeText(
        """<project version="4"><component name="ProjectId" id="3M6vsZ6tIYOZU24M22V6piMwnxX" /></project>""",
      )
    File(root, "workspace").mkdirs()
    File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml").writeText(text)
    return root
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/363
   *
   * A file IntelliJ wrote comes back byte for byte when nothing changed, entity-split text
   * included.
   */
  @Test
  fun aFileInIntelliJsFormatIsWrittenBackByteForByte() {
    val original = formatSample()
    val root = rootWithFormatSample(original)
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val tabs = checkNotNull(workspace.readTabs(projectId))
    workspace.save(projectId, tabs)
    val written = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml").readText()
    assertEquals(original, written)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/363
   *
   * With one tab's caret moved, only that tab's caret line differs.
   */
  @Test
  fun onlyTheChangedTabLinesDiffer() {
    val original = formatSample()
    val root = rootWithFormatSample(original)
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val tabs = checkNotNull(workspace.readTabs(projectId))
    val moved = WorkspaceCaret(TextPosition(14, 2), TextPosition(14, 2), TextPosition(14, 2))
    workspace.save(
      projectId,
      tabs.mapIndexed { index, tab -> if (index == 0) tab.copy(caret = moved) else tab },
    )
    val before = original.lines()
    val after = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml").readText().lines()
    assertEquals(before.size, after.size)
    val differing = before.indices.filter { before[it] != after[it] }
    assertEquals(
      listOf(before.indexOfFirst { it.contains("<caret ") }),
      differing,
      "Only the moved tab's caret line may differ",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/363
   *
   * An unchanged layout is written back byte for byte too.
   */
  @Test
  fun saveLayoutKeepsTheFormat() {
    val original = layoutSample()
    val root = rootWithFormatSample(original)
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val layout = checkNotNull(workspace.readLayout(projectId))
    workspace.saveLayout(projectId, layout)
    val written = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml").readText()
    assertEquals(original, written)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/473
   *
   * The Structure tab is kept per project in `StructureViewState`, as IntelliJ keeps `selectedTab`;
   * saving again replaces it and leaves the file's tabs alone.
   */
  @Test
  fun structureTabRoundTrip() {
    val root = rootWithSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val tabs = workspace.readTabs(projectId)
    assertEquals(null, workspace.readStructureTab(projectId))

    workspace.saveStructureTab(projectId, "Physical")
    workspace.saveStructureTab(projectId, "Logical")
    workspace.saveStructureTab(projectId, "Physical")

    assertEquals("Physical", workspace.readStructureTab(projectId))
    val options =
      xml(File(root, "$projectFolder/.idea/workspace.xml"))
        .all("component")
        .single { it.getAttribute("name") == "StructureViewState" }
        .all("option")
    assertEquals(
      listOf("selectedTab" to "Physical"),
      options.map {
        it.getAttribute("name") to it.getAttribute("value")
      },
    )
    assertEquals(tabs, workspace.readTabs(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/831
   *
   * Problems' options and the Structure tab are in the file JetBrains Client reads them from, the
   * project's `.idea/workspace.xml`. What Ideate kept in `workspace/<id>.xml` moves there once,
   * unless JetBrains Client has its own; a file that can't be read stops the move.
   */
  @Test
  fun problemsAndStructureMoveToTheProjectsFile() {
    val problems =
      """<component name="ProblemsViewState"><option name="sortByName" value="true" />""" +
        "<hideBySeverity><option value=\"100\" /></hideBySeverity></component>"
    fun structure(tab: String) =
      """<component name="StructureViewState"><option name="selectedTab" value="$tab" /></component>"""
    fun File.add(components: String) =
      writeText(readText().replace("</project>", "$components</project>"))
    fun names(file: File) = xml(file).all("component").map { it.getAttribute("name") }
    val root = rootWithSample()
    val old = File(root, workspaceName)
    val project = File(root, "$projectFolder/.idea/workspace.xml")
    val oldNames = names(old)
    old.add(problems + structure("Physical"))
    project.add("""<component name="Unknown"><a b="c" /></component>""" + structure("Logical"))
    val whole = project.readText()
    val before = old.readText()

    project.writeText("<project")
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(null, workspace.readProblemsOptions(projectId))
    workspace.saveStructureTab(projectId, "Physical")
    assertEquals("<project", project.readText())
    assertEquals(before, old.readText())

    project.writeText(whole)
    val options = ProblemsOptions(setOf(100), byName = true)
    assertEquals(options, workspace.readProblemsOptions(projectId))
    assertEquals("Logical", workspace.readStructureTab(projectId), "JetBrains Client's own")
    assertEquals(oldNames, names(old))
    assertEquals(
      listOf("ProjectId", "Unknown", "StructureViewState", "ProblemsViewState"),
      names(project),
    )
    assertEquals("c", xml(project).all("a").single().getAttribute("b"))
    val after = old.readText()
    workspace.saveProblemsOptions(projectId, options.copy(byName = false))
    workspace.saveStructureTab(projectId, "Physical")
    assertEquals(after, old.readText())
    assertEquals(
      options.copy(byName = false),
      JetBrainsWorkspace(emptyList(), root).readProblemsOptions(projectId),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/503
   *
   * A breakpoint's expression goes into a `debuggerHistoryManager` JetBrains Client wrote for its
   * Evaluate dialog: that id and every other component stay as they were, character for character.
   */
  @Test
  fun aRecentExpressionLeavesTheRestOfTheFileAlone() {
    val root = rootWithSample()
    val file = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")
    val workspace = JetBrainsWorkspace(emptyList(), root)
    // One save first, so the file is in the writer's own layout.
    workspace.save(projectId, checkNotNull(workspace.read(projectId)))
    val evaluate =
      """
      |    <expressions id="evaluateExpression">
      |      <expression>
      |        <expression-string>a &lt; b &amp;&amp; c</expression-string>
      |        <language-id>JAVA</language-id>
      |        <evaluation-mode>CODE_FRAGMENT</evaluation-mode>
      |      </expression>
      |    </expressions>
      |"""
        .trimMargin()
    val before =
      file
        .readText()
        .replace(
          "</project>",
          "  <component name=\"debuggerHistoryManager\">\n$evaluate  </component>\n</project>",
        )
    file.writeText(before)

    workspace.addRecentExpression(
      projectId,
      "breakpointCondition",
      RecentExpression(" total > 5\n  && x ", "JAVA"),
    )

    val added =
      """
      |    <expressions id="breakpointCondition">
      |      <expression>
      |        <expression-string>total &gt; 5
      |  &amp;&amp; x</expression-string>
      |        <language-id>JAVA</language-id>
      |        <evaluation-mode>EXPRESSION</evaluation-mode>
      |      </expression>
      |    </expressions>
      |"""
        .trimMargin()
    assertEquals(before.replace(evaluate, evaluate + added), file.readText())
    assertEquals(
      listOf("total > 5\n  && x"),
      workspace.readRecentExpressions(projectId, "breakpointCondition"),
    )
    assertEquals(
      listOf("a < b && c"),
      workspace.readRecentExpressions(projectId, "evaluateExpression"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * Find in Files' folders are kept where JetBrains Client keeps them, the newest last, at most 300
   * and each once. Its search texts there and everything else stay as they were.
   */
  @Test
  fun recentDirectoriesAreKeptWithTheSearchTextsBesideThem() {
    val root = rootWithSample()
    val file = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")
    val workspace = JetBrainsWorkspace(emptyList(), root)
    // One save first, so the file is in the writer's own layout.
    workspace.save(projectId, checkNotNull(workspace.read(projectId)))
    fun component(vararg directories: String) =
      """
      |  <component name="FindInProjectRecents">
      |    <findStrings>
      |      <find>a &lt; b</find>
      |    </findStrings>
      |    <replaceStrings>
      |      <replace>c</replace>
      |    </replaceStrings>
      |    <dirStrings>
      |${directories.joinToString("\n") { "      <dir>$it</dir>" }}
      |    </dirStrings>
      |  </component>
      |</project>"""
        .trimMargin()
        .trimStart('\n')
    val before = file.readText()
    fun whole(vararg directories: String) = before.replace("</project>", component(*directories))
    assertEquals(emptyList(), workspace.readRecentDirectories(projectId))
    file.writeText(whole("/p/a", "\$PROJECT_DIR\$/../p", "", "/p/b"))
    assertEquals(listOf("/p/b", "/p/a"), workspace.readRecentDirectories(projectId))
    file.writeText(whole("/p/a", "/p/b"))

    listOf("/p/a", "/p/a", " ", "\u0001").forEach { workspace.addRecentDirectory(projectId, it) }
    assertEquals(whole("/p/b", "/p/a"), file.readText())
    (1..305).forEach { workspace.addRecentDirectory(projectId, "/$it") }
    assertEquals((305 downTo 6).map { "/$it" }, workspace.readRecentDirectories(projectId))
  }

  /**
   * Inline watches were lost with the program's end. JetBrains Client's own are read and written;
   * one without a line or of another kind of file is left out.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/582
   */
  @Test
  fun inlineWatchesAreKeptWithTheirPlaces() {
    val root = rootWithSample()
    val file = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(emptyList(), workspace.readInlineWatches(projectId))
    fun inline(attributes: String) =
      """<inline-watch $attributes><watch expression="i" language="JAVA" /></inline-watch>"""
    file.writeText(
      file
        .readText()
        .replace(
          "</project>",
          """<component name="XDebuggerManager"><watches-manager><configuration name="JUnit"><watch
            expression="a" language="JAVA" /></configuration>
            ${inline("line=\"3\" fileUrl=\"cwm:///p/Main.java\"")}
            ${inline("fileUrl=\"cwm:///p/Main.java\"")}
            ${inline("line=\"3\" fileUrl=\"file:///p/Main.java\"")}
            </watches-manager></component></project>""",
        ),
    )
    val watch = workspace.readInlineWatches(projectId).single()
    assertEquals(WatchPlace("/p/Main.java", 3), watch.place)
    assertEquals(RecentExpression("i", "JAVA"), watch.expression)

    val added = DebugWatch(RecentExpression("j", "JAVA"), place = WatchPlace("/p/A.java", 0))
    workspace.saveInlineWatches(projectId, listOf(watch, added))
    assertEquals(
      listOf("i" to WatchPlace("/p/Main.java", 3), "j" to WatchPlace("/p/A.java", 0)),
      workspace.readInlineWatches(projectId).map { it.expression.text to it.place },
    )
    assertEquals("a", workspace.readWatches(projectId).getValue("JUnit").single().expression.text)
    workspace.saveInlineWatches(projectId, emptyList())
    assertTrue("inline-watch" !in file.readText())
  }

  /**
   * The debugger's pinned members weren't read from the project's file, or kept there. The watches
   * beside them stay.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/863
   */
  @Test
  fun pinnedMembersAreKeptBesideTheWatches() {
    val root = rootWithSample()
    val file = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(emptySet(), workspace.readPinnedMembers(projectId))
    file.writeText(
      file
        .readText()
        .replace(
          "</project>",
          """<component name="XDebuggerManager"><pin-to-top-manager><pinned-members>
            <PinnedItemInfo parentTag="java.util.ArrayList" memberName="size" />
            </pinned-members></pin-to-top-manager></component></project>""",
        ),
    )
    val size = PinnedMember("java.util.ArrayList", "size")
    assertEquals(setOf(size), workspace.readPinnedMembers(projectId))

    val watches = listOf(DebugWatch(RecentExpression("total", "JAVA")))
    workspace.saveWatches(projectId, "Main", watches)
    fun watch() = workspace.readWatches(projectId).getValue("Main").single().expression.text
    val name = PinnedMember("a.Map<K>", "name")
    workspace.savePinnedMembers(projectId, setOf(size, name))
    assertEquals(setOf(size, name), workspace.readPinnedMembers(projectId))
    assertEquals("total", watch())
    workspace.savePinnedMembers(projectId, emptySet())
    assertTrue("pin-to-top-manager" !in file.readText())
    assertEquals("total", watch())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/508
   *
   * Watches are kept in IntelliJ's `XDebuggerManager`, whose breakpoints, inline watches and other
   * configurations stay as they were, character for character.
   */
  @Test
  fun watchesLeaveTheRestOfTheDebuggersStateAlone() {
    val root = rootWithSample()
    val file = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(emptyMap(), workspace.readWatches(projectId))
    // One save first, so the file is in the writer's own layout.
    workspace.save(projectId, checkNotNull(workspace.read(projectId)))
    fun debugger(application: String) =
      """
      |  <component name="XDebuggerManager">
      |    <breakpoint-manager>
      |      <option name="defaultGroup" value="mine" />
      |    </breakpoint-manager>
      |    <watches-manager>
      |      <configuration name="JUnit">
      |        <watch expression="a &lt; b" language="JAVA" paused="true" />
      |      </configuration>
      |$application      <inline-watch line="3" fileUrl="file:///Main.java">
      |        <watch expression="i" language="JAVA" />
      |      </inline-watch>
      |    </watches-manager>
      |  </component>
      |</project>"""
        .trimMargin()
    val without = file.readText().replace("</project>", debugger(""))
    file.writeText(without)

    val read = workspace.readWatches(projectId)
    assertEquals(setOf("JUnit"), read.keys)
    assertTrue(read.getValue("JUnit").single().paused)
    assertEquals(RecentExpression("a < b", "JAVA"), read.getValue("JUnit").single().expression)

    val watches = listOf("total", "\u0001", "x").map { DebugWatch(RecentExpression(it, "JAVA")) }
    workspace.saveWatches(projectId, "Application", watches)
    val added =
      """
      |      <configuration name="Application">
      |        <watch expression="total" language="JAVA" />
      |        <watch expression="x" language="JAVA" />
      |      </configuration>
      |"""
        .trimMargin()
    assertEquals(without.replace(debugger(""), debugger(added)), file.readText())
    workspace.saveWatches(projectId, "JUnit", read.getValue("JUnit"))
    workspace.saveWatches(projectId, "Application", emptyList())
    assertEquals(without, file.readText())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/503
   *
   * `XDebuggerHistoryManager.addRecentExpression`'s rules: newest first, no duplicates, at most 50,
   * nothing blank; and nothing that would make the file unreadable.
   */
  @Test
  fun recentExpressionsAreNewestFirstWithoutDuplicatesAndAtMost50() {
    val root = rootWithSample()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    fun add(text: String) =
      workspace.addRecentExpression(projectId, "breakpointCondition", RecentExpression(text))
    fun read() = workspace.readRecentExpressions(projectId, "breakpointCondition")
    assertEquals(emptyList(), read())
    listOf("a", "b", " a ", "  ", "\u0001").forEach(::add)
    assertEquals(listOf("a", "b"), read())
    (1..60).forEach { add("x$it") }
    assertEquals((60 downTo 11).map { "x$it" }, read())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * Reads the terminal tabs JetBrains Client stored (its `TerminalTabsStorage` as written on
   * 2026-12-21, plus a renamed tab with a command and env), and writes them back the same way.
   */
  @Test
  fun readsAndWritesTheTerminalTabsJetBrainsClientStored() {
    val root = rootWithSample()
    val file = File(root, "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml")
    val folder = "/\$tcp.ij/rd-23888a6f-a97e-4246-b9a9-20a835ed6667-posix/home/me/app"
    file.writeText(
      file
        .readText()
        .replace(
          "</project>",
          """<component name="TerminalTabsStorage">
            |<option name="tabs">
            |<TerminalSessionPersistedTab name="Remote" workingDirectory="$folder" processType="SHELL">
            |<option name="envVariables"><map /></option>
            |</TerminalSessionPersistedTab>
            |<TerminalSessionPersistedTab name="Build" isUserDefinedName="true" processType="SHELL">
            |<option name="shellCommand"><option value="/bin/zsh" /><option value="-l" /></option>
            |<option name="envVariables"><map><entry key="A" value="1" /></map></option>
            |</TerminalSessionPersistedTab>
            |</option>
            |</component></project>"""
            .trimMargin(),
        ),
    )
    val stored =
      listOf(
        TerminalSessionPersistedTab(
          "Remote",
          workingDirectory = folder,
          envVariables = emptyMap(),
          processType = "SHELL",
        ),
        TerminalSessionPersistedTab(
          "Build",
          isUserDefinedName = true,
          shellCommand = listOf("/bin/zsh", "-l"),
          envVariables = mapOf("A" to "1"),
          processType = "SHELL",
        ),
      )
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(stored, workspace.readTerminalTabs(projectId))
    val before = workspace.readTabs(projectId)
    workspace.saveTerminalTabs(projectId, stored.reversed())
    assertEquals(stored.reversed(), workspace.readTerminalTabs(projectId))
    // The serializer leaves the defaults out.
    assertFalse(xml(file).all("TerminalSessionPersistedTab")[1].hasAttribute("isUserDefinedName"))
    // The editor tabs in the same file stay.
    assertEquals(before, workspace.readTabs(projectId))
    workspace.saveTerminalTabs(projectId, emptyList())
    assertTrue(xml(file).all("component").none { it.getAttribute("name") == "TerminalTabsStorage" })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A `PropertiesComponent` value is set in the project's `.idea/workspace.xml` JSON as JetBrains
   * Client keeps it; its other keys stay, and an older file's `<property>` is read.
   */
  @Test
  fun aProjectPropertyKeepsTheOtherKeys() {
    val root = rootWithSample()
    val file = File(root, "$projectFolder/.idea/workspace.xml")
    file.writeText(
      file
        .readText()
        .replace(
          "</project>",
          """
          |<component name="PropertiesComponent"><![CDATA[{
          |  "keyToString": {
          |    "RunOnceActivity.ShowReadmeOnStart": "true"
          |  }
          |}]]></component></project>
          """
            .trimMargin(),
        ),
    )
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val key = "terminal.tabs.storage.migrated.from.backend.2026.2"
    assertEquals(null, workspace.readProjectProperty(projectId, key))
    workspace.saveProjectProperty(projectId, key, "true")
    assertEquals("true", workspace.readProjectProperty(projectId, key))
    assertEquals(
      "true",
      workspace.readProjectProperty(projectId, "RunOnceActivity.ShowReadmeOnStart"),
    )
    assertTrue(file.readText().contains("<![CDATA[{"))
    val older = rootWithSample()
    File(older, "$projectFolder/.idea/workspace.xml")
      .writeText(
        """<project version="4"><component name="ProjectId" id="3M6vsZ6tIYOZU24M22V6piMwnxX" />
          |<component name="PropertiesComponent"><property name="$key" value="true" /></component>
          |</project>"""
          .trimMargin(),
      )
    assertEquals("true", JetBrainsWorkspace(emptyList(), older).readProjectProperty(projectId, key))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A terminal in the editor is kept as JetBrains Client keeps it: a
   * `ToolWindowEditorTabFileEditor` whose state is the terminal's record, between the file tabs.
   */
  @Test
  fun aTerminalsEditorTabRoundTrip() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val record =
      TerminalSessionPersistedTab(
        "Remote",
        shellCommand = listOf("/bin/zsh", "--login"),
        envVariables = mapOf("A" to "1"),
        processType = "SHELL",
      )
    val tabs =
      listOf(
        WorkspaceTab("/p/A.java"),
        WorkspaceTab(
          "tool-window-editor-tab://Terminal/IjentSession#mx-1",
          current = true,
          terminal = WorkspaceTerminal("vim", record),
        ),
        WorkspaceTab("/p/B.java"),
      )
    workspace.save(projectId, tabs)
    assertEquals(tabs, workspace.readTabs(projectId))
    val file = checkNotNull(File(root, "workspace").listFiles()).single()
    val provider =
      xml(file).all("provider").single {
        it.getAttribute("editor-type-id") == "ToolWindowEditorTabFileEditor"
      }
    val entry = provider.parentNode as Element
    val url = entry.getAttribute("file")
    val hash = Integer.toHexString(File(root, projectFolder).path.hashCode())
    val expected =
      listOf(hash, "Terminal", "IjentSession#mx-1", "vim").joinToString("") {
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray()) + "/"
      }
    assertEquals("tool-window-editor-tab://$expected", url)
    assertEquals(1, provider.all("TerminalSessionPersistedTab").size)
    workspace.save(projectId, tabs - tabs[1])
    assertEquals(tabs - tabs[1], workspace.readTabs(projectId))
  }

  private val workspaceName = "workspace/3M6vsZ6tIYOZU24M22V6piMwnxX.xml"

  /** `Terminal`'s and another tool window's stored editor tab address, with an icon. */
  private fun toolWindowUrl(window: String, title: String) =
    "tool-window-editor-tab://" +
      listOf("5c1f0a7b", window, "$window#1", title, "icon").joinToString("/") {
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray())
      }

  /** A half with a terminal, another tool window's tab, a file, and things nobody knows. */
  private val leafWithUnknownParts =
    """<leaf SIDE_TABS_SIZE_LIMIT_KEY="-1" unknown="leaf"><other kept="yes" /><file excluded-from-tab-limit="true" unknown="file"><entry file="${toolWindowUrl("Terminal", "Remote")}" managing-fs="-1"><provider editor-type-id="ToolWindowEditorTabFileEditor" selected="true"><state><TerminalSessionPersistedTab name="Remote" isUserDefinedName="false" unknown="tab"><option name="unknown" value="option" /></TerminalSessionPersistedTab></state></provider></entry><tab><![CDATA[{"tabTitle":"Remote","icon":[1,2]}]]></tab></file><file><entry file="${toolWindowUrl("Run", "Main")}" managing-fs="-1"><provider editor-type-id="ToolWindowEditorTabFileEditor" selected="true"><state><Run /></state></provider></entry></file><file current-in-tab="true"><entry file="cwm:///p/Other.java"><provider editor-type-id="text-editor" selected="true" /></entry></file></leaf>"""

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/811
   *
   * What Ideate doesn't know in a half stays as it was: a terminal's icon and flags, another tool
   * window's tab at its place, unknown attributes and elements. Before, a terminal's `<file>` was
   * written anew, and the rest was gone.
   */
  @Test
  fun savingKeepsWhatIdeateDoesNotKnowInAHalf() {
    val root = rootWithSample()
    val file = File(root, workspaceName)
    splitSample(file, leafWithUnknownParts)
    file.writeText(
      file
        .readText()
        .replace("<splitter ", """<splitter unknown="splitter" """)
        .replace("<split-second>", """<split-second unknown="half">"""),
    )
    val workspace = JetBrainsWorkspace(emptyList(), root)
    // One save gives the file its own form (the current part, the project's hash).
    workspace.save(projectId, checkNotNull(workspace.read(projectId)))
    val split = checkNotNull(workspace.read(projectId))
    assertEquals(
      listOf("tool-window-editor-tab://Terminal/Terminal#1", "/p/Other.java"),
      split.parts()[1].tabs.map { it.path },
    )
    val saved = file.readText()
    val stored = xml(file)
    val half = stored.all("leaf")[1]
    assertEquals("leaf", half.getAttribute("unknown"))
    assertEquals("yes", half.all("other").single().getAttribute("kept"))
    assertEquals("splitter", stored.all("splitter").single().getAttribute("unknown"))
    assertEquals("half", stored.all("split-second").single().getAttribute("unknown"))
    val (terminal, run) = half.all("file")
    assertEquals(3, half.all("file").size)
    assertEquals("true", terminal.getAttribute("excluded-from-tab-limit"))
    assertEquals("file", terminal.getAttribute("unknown"))
    val address = terminal.all("entry").single().getAttribute("file")
    assertEquals(
      toolWindowUrl("Terminal", "Remote").substringAfter("//").substringAfter('/'),
      address.substringAfter("//").substringAfter('/'),
    )
    assertEquals("""{"tabTitle":"Remote","icon":[1,2]}""", terminal.all("tab").single().textContent)
    val tab = terminal.all("TerminalSessionPersistedTab").single()
    assertEquals(
      "false" to "tab",
      tab.getAttribute("isUserDefinedName") to tab.getAttribute("unknown"),
    )
    assertEquals(toolWindowUrl("Run", "Main"), run.all("entry").single().getAttribute("file"))
    workspace.save(projectId, split)
    assertEquals(saved, file.readText())

    file.writeText(
      saved.replace(
        "</project>",
        """<component name="TerminalTabsStorage"><option name="tabs"><TerminalSessionPersistedTab name="Remote" unknown="stored" /></option><other kept="yes" /></component></project>""",
      ),
    )
    workspace.saveTerminalTabs(
      projectId,
      listOf(TerminalSessionPersistedTab("new")) + workspace.readTerminalTabs(projectId),
    )
    val storage =
      xml(file).all("component").single { it.getAttribute("name") == "TerminalTabsStorage" }
    assertEquals(
      listOf("", "stored"),
      storage.all("TerminalSessionPersistedTab").map { it.getAttribute("unknown") },
    )
    workspace.saveTerminalTabs(projectId, emptyList())
    assertEquals(2, xml(file).all("other").size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/811
   *
   * A terminal with a new name keeps the rest of its tab, and what Ideate doesn't know moves along
   * when its half is closed; a closed terminal's tab doesn't stay.
   */
  @Test
  fun aChangedTerminalKeepsTheRestOfItsTab() {
    val root = rootWithSample()
    val file = File(root, workspaceName)
    splitSample(file, leafWithUnknownParts)
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val split = workspace.read(projectId) as SplitTree.Split
    val tabs = split.parts()[1].tabs
    val record = TerminalSessionPersistedTab("vim", isUserDefinedName = true, processType = "SHELL")
    val renamed = tabs[0].copy(terminal = WorkspaceTerminal("vim", record))
    val changed = split.copy(second = SplitTree.Part(WorkspaceWindow(listOf(renamed, tabs[1]))))
    workspace.save(projectId, changed)
    assertEquals(changed, workspace.read(projectId))
    val terminal = xml(file).all("leaf")[1].all("file").first()
    assertEquals("""{"tabTitle":"vim","icon":[1,2]}""", terminal.all("tab").single().textContent)
    assertEquals(
      toolWindowUrl("Terminal", "vim").substringAfterLast('/'),
      terminal.all("entry").single().getAttribute("file").substringAfterLast('/'),
    )
    val tab = terminal.all("TerminalSessionPersistedTab").single()
    assertEquals("tab", tab.getAttribute("unknown"))
    assertEquals("option", tab.all("option").single().getAttribute("value"))

    workspace.save(projectId, changed.first)
    val files = xml(file).all("entry").map { it.getAttribute("file") }
    assertEquals(1, files.count { it == toolWindowUrl("Run", "Main") })
    assertEquals(1, files.count { it.startsWith("tool-window-editor-tab") })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/812
   *
   * A workspace file that can't be read, e.g. cut off, is like one without tabs, and saving leaves
   * it as it is (`FileBasedStorage.blockSaving`); once it can be read again, saving goes on. An
   * empty one is written anew.
   */
  @Test
  fun aFileThatCantBeReadIsLeftAsItWas() {
    val root = rootWithSample()
    val file = File(root, workspaceName)
    val whole = file.readText()
    val cutOff = whole.take(whole.length / 2)
    file.writeText(cutOff)
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val tabs = listOf(WorkspaceTab("/p/A.java", current = true))
    assertEquals(null, workspace.read(projectId))
    assertEquals(emptyList(), workspace.readTerminalTabs(projectId))
    workspace.save(projectId, tabs)
    workspace.saveTerminalTabs(projectId, listOf(TerminalSessionPersistedTab("Remote")))
    workspace.addRecentDirectory(projectId, "/p")
    assertEquals(cutOff, file.readText())
    for (readable in listOf(whole, "")) {
      file.writeText(readable)
      workspace.save(projectId, tabs)
      assertEquals(tabs, workspace.readTabs(projectId))
    }

    val project = File(root, "$projectFolder/.idea/workspace.xml")
    val before = checkNotNull(File(root, "workspace").listFiles()).toSet()
    project.writeText("<project")
    assertEquals(null, workspace.read(projectId))
    workspace.save(projectId, tabs)
    workspace.saveProjectProperty(projectId, "key", "value")
    workspace.saveProblemsOptions(projectId, ProblemsOptions(byName = true))
    workspace.saveStructureTab(projectId, "Physical")
    assertEquals("<project", project.readText())
    assertEquals(before, checkNotNull(File(root, "workspace").listFiles()).toSet())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The path starts with the hash of the project's folder in JetBrains Client's config folder, not
   * in Ideate's own: JetBrains Client drops a tab with another hash.
   */
  @Test
  fun aTerminalsEditorTabHasTheHashOfJetBrainsClientsFolder() {
    val clientRoot = newRoot()
    File(clientRoot, projectFolder).mkdirs()
    val path = "tool-window-editor-tab://Terminal/IjentSession#mx-1"
    val terminal = WorkspaceTerminal("vim", TerminalSessionPersistedTab("Remote"))
    JetBrainsWorkspace(listOf(clientRoot), newRoot())
      .save(projectId, listOf(WorkspaceTab(path, current = true, terminal = terminal)))
    val file = checkNotNull(File(clientRoot, "workspace").listFiles()).single()
    val url = (xml(file).all("provider").single().parentNode as Element).getAttribute("file")
    val hash = Integer.toHexString(File(clientRoot, projectFolder).path.hashCode())
    assertEquals(
      hash,
      String(
        java.util.Base64.getUrlDecoder()
          .decode(url.removePrefix("tool-window-editor-tab://").substringBefore('/')),
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * "When closing a tool window with a running process" set in JetBrains Client: anything but Ask
   * closes a terminal without the question.
   */
  @Test
  fun readsWhetherToAskBeforeTerminating() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(ProcessClose.ASK, workspace.processClose(projectId))
    File(root, "options").mkdirs()
    fun general(value: String) =
      File(root, "options/ide.general.xml")
        .writeText(
          """<application><component name="GeneralSettings"><option name="processCloseConfirmation" value="$value" /></component></application>""",
        )
    general("TERMINATE")
    assertEquals(ProcessClose.TERMINATE, workspace.processClose(projectId))
    general("DISCONNECT")
    assertEquals(ProcessClose.DISCONNECT, workspace.processClose(projectId))
    general("ASK")
    assertEquals(ProcessClose.ASK, workspace.processClose(projectId))
  }

  /** As JetBrains Client 263.7307.200 writes them for a tab in a window of its own (⇧F4). */
  private val extraWindow =
    listOf(
      """<component name="DockManager">
    <window id="1" withNorthPanel="true" withToolWindowPane="true">
      <content type="file-editors">
        <state>
          <leaf ideFingerprint="131mb43ccy5zh">
            <file current-in-tab="true">
              <entry file="cwm:///p/Fields.java" file-id="94144" managing-fs="1798136246361" protocol="file">
                <provider editor-type-id="text-editor" selected="true" />
              </entry>
              <tab><![CDATA[{"tabTitle":"Fields.java","icon":[10,52]}]]></tab>
            </file>
          </leaf>
        </state>
      </content>
    </window>
  </component>""",
      """<component name="WindowStateProjectService">
    <state x="264" y="175" width="1200" height="800" key="dock-window-1" timestamp="1798157687577">
      <screen x="0" y="33" width="1728" height="1084" />
    </state>
  </component>""",
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * JetBrains Client's extra editor windows and their places stay in the file, letter for letter,
   * whatever Ideate saves there; their tabs aren't taken for the main window's.
   */
  @Test
  fun savingKeepsTheExtraWindows() {
    val root = rootWithSample()
    val file = File(root, workspaceName)
    val inFile = extraWindow.joinToString("\n  ", "  ", "\n")
    file.writeText(file.readText().replace("</project>", "$inFile</project>"))
    val project = File(root, "$projectFolder/.idea/workspace.xml")
    val unknown = "<component name=\"Unknown\">\n    <a b=\"c\" />\n  </component>"
    project.writeText(project.readText().replace("</project>", "$unknown</project>"))
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val tabs = checkNotNull(workspace.read(projectId))
    assertFalse(tabs.parts().any { window -> window.tabs.any { it.path == "/p/Fields.java" } })
    fun assertKept(what: String) {
      val saved = file.readText()
      for (component in extraWindow) assertTrue(component in saved, "$what: $saved")
      assertTrue(unknown in project.readText(), "$what: ${project.readText()}")
    }
    workspace.save(projectId, tabs)
    assertKept("the tabs")
    workspace.save(projectId, SplitTree.Part(WorkspaceWindow(emptyList())))
    assertKept("no tabs")
    workspace.saveProblemsOptions(projectId, ProblemsOptions())
    workspace.saveStructureTab(projectId, "Logical")
    workspace.saveTerminalTabs(projectId, listOf(TerminalSessionPersistedTab("new")))
    workspace.saveProjectProperty(projectId, "key", "value")
    workspace.saveInlineWatches(projectId, emptyList())
    workspace.saveWatches(projectId, "Main", listOf(DebugWatch(RecentExpression("total", "JAVA"))))
    workspace.addRecentExpression(
      projectId,
      "evaluateExpression",
      RecentExpression("total", "JAVA"),
    )
    workspace.saveLayout(
      projectId,
      SavedLayout(
        visible = setOf("Commit"),
        unifiedWeights = mapOf("left" to 0.4f),
        sideWeights = emptyMap(),
        places = mapOf("Commit" to Place.LEFT_TOP),
      ),
    )
    assertKept("the rest")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * The window JetBrains Client saved is read with its place, and changed in the same entry: what
   * else the entry has stays. Its place for one set of screens goes, JetBrains Client would prefer
   * it. A new window gets the next free number, a closed one goes.
   */
  @Test
  fun theExtraWindowsAreSharedWithJetBrainsClient() {
    val root = rootWithSample()
    val file = File(root, workspaceName)
    val onScreens =
      """<state x="1" y="2" width="3" height="4" key="dock-window-1/0.33.1728.1084@0.33.1728.1084" />"""
    val inFile =
      extraWindow.joinToString("").replace("</state>\n  </comp", "</state>$onScreens</comp")
    assertTrue(onScreens in inFile)
    file.writeText(file.readText().replace("</project>", "$inFile</project>"))
    val workspace = JetBrainsWorkspace(emptyList(), root)
    val dock = workspace.readDocks(projectId).single()
    assertEquals("1", dock.id)
    assertEquals(DockPlace(WindowBounds(264, 175, 1200, 800)), dock.place)
    assertEquals("/p/Fields.java", dock.tabs.parts().single().tabs.single().path)

    val moved = DockPlace(WindowBounds(10, 40, 900, 700, maximized = true))
    val other = SplitTree.Part(WorkspaceWindow(listOf(WorkspaceTab("/p/New.java", current = true))))
    val mainTabs = workspace.read(projectId)
    workspace.saveDocks(
      projectId,
      listOf(dock.copy(place = moved), WorkspaceDock(null, other, null)),
    )
    val saved = workspace.readDocks(projectId)
    assertEquals(listOf("1", "2"), saved.map { it.id })
    assertEquals(listOf(moved, null), saved.map { it.place })
    assertEquals(dock.tabs, saved[0].tabs)
    assertEquals("/p/New.java", saved[1].tabs.parts().single().tabs.single().path)
    assertTrue("managing-fs=\"1798136246361\"" in file.readText())
    assertFalse("dock-window-1/" in file.readText())
    assertEquals(mainTabs, workspace.read(projectId))

    workspace.saveDocks(projectId, listOf(saved[1]))
    assertEquals(listOf("2"), workspace.readDocks(projectId).map { it.id })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/738
   *
   * Entries Ideate can't read: another kind of content, no id, no tabs, a tab of an unknown
   * protocol. They aren't opened and stay, whatever is saved beside them.
   */
  @Test
  fun unreadableExtraWindowsStay() {
    val root = rootWithSample()
    val file = File(root, workspaceName)
    val leaf = """<leaf><file><entry file="what://x" /></file></leaf>"""
    fun window(attributes: String, type: String, state: String) =
      """<window $attributes><content type="$type"><state>$state</state></content></window>"""
    val entries =
      window("""id="1"""", "something-else", leaf) +
        window("""name="none"""", "file-editors", leaf) +
        """<window id="3"><content type="file-editors"><state /></content></window>""" +
        window("""id="4"""", "file-editors", leaf) +
        """<window id="5" />"""
    val inFile = """<component name="DockManager">$entries</component>"""
    file.writeText(file.readText().replace("</project>", "$inFile</project>"))
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(emptyList(), workspace.readDocks(projectId))
    fun kept() =
      file
        .readText()
        .substringAfter("DockManager")
        .substringBefore("</component>")
        .replace(Regex("\\s*([<>])\\s*"), "$1")
    val before = kept()
    val tabs = SplitTree.Part(WorkspaceWindow(listOf(WorkspaceTab("/p/New.java", current = true))))
    workspace.saveDocks(projectId, listOf(WorkspaceDock(null, tabs, null)))
    assertEquals(listOf("2"), workspace.readDocks(projectId).map { it.id })
    workspace.saveDocks(projectId, emptyList())
    assertEquals(before.replace(" />", "/>"), kept().replace(" />", "/>"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/847
   *
   * The tab limit is the client's own `UISettings.editorTabLimit`; 30 without the option.
   */
  @Test
  fun readsTheTabLimit() {
    val root = newRoot()
    val workspace = JetBrainsWorkspace(emptyList(), root)
    assertEquals(30, EditorTabsOptions.of(emptyMap(), workspace.uiSettings(projectId)).limit)
    File(root, "options").mkdirs()
    File(root, "options/ui.lnf.xml")
      .writeText(
        """<application><component name="UISettings"><option name="EDITOR_TAB_LIMIT" value="2" /></component></application>""",
      )
    assertEquals(mapOf("EDITOR_TAB_LIMIT" to "2"), workspace.uiSettings(projectId))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/847
   *
   * Of too many saved tabs the first ones don't come back; a pinned one does.
   */
  @Test
  fun tooManySavedTabsAreTrimmedFromTheStart() {
    val pinned = WorkspaceTab("/a", pinned = true)
    val tabs = listOf(pinned) + listOf("/b", "/c", "/d").map { WorkspaceTab(it) }
    val window = WorkspaceWindow(tabs)
    assertEquals(tabs, window.trimmed(4).tabs)
    assertEquals(listOf("/a", "/d"), window.trimmed(2).tabs.map { it.path })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/851
   *
   * A pin is saved, and goes from the file when the tab has none any more.
   */
  @Test
  fun aPinIsSaved() {
    val workspace = JetBrainsWorkspace(emptyList(), rootWithSample())
    fun pinned() =
      workspace
        .read(projectId)
        ?.parts()
        .orEmpty()
        .flatMap { it.tabs }
        .filter { it.pinned }
        .map { it.path }
    val tabs = checkNotNull(workspace.read(projectId))
    val path = tabs.parts()[0].tabs[1].path
    fun saved(isPinned: Boolean) =
      workspace.save(
        projectId,
        tabs.map { part ->
          part.copy(tabs = part.tabs.map { it.copy(pinned = isPinned && it.path == path) })
        },
      )
    saved(true)
    assertEquals(listOf(path), pinned())
    saved(false)
    assertEquals(emptyList(), pinned())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/835
   *
   * A preview is saved as one, and as a normal tab once it is kept.
   */
  @Test
  fun aKeptPreviewIsSavedAsANormalTab() {
    val workspace = JetBrainsWorkspace(emptyList(), rootWithSample())
    fun tabs() = checkNotNull(workspace.read(projectId)).parts().flatMap { it.tabs }
    val path = tabs()[1].path
    for (isPreview in listOf(true, false)) {
      val layout = checkNotNull(workspace.read(projectId))
      workspace.save(
        projectId,
        layout.map { part ->
          part.copy(tabs = part.tabs.map { it.copy(preview = isPreview && it.path == path) })
        },
      )
      assertEquals(
        if (isPreview) listOf(path) else emptyList(),
        tabs().filter { it.preview }.map { it.path },
      )
    }
  }
}
