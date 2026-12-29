package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.WindowBounds
import io.github.safeuq.ideate.client.session.terminal.PersistentToolWindowEditorTabPath
import io.github.safeuq.ideate.client.session.terminal.terminalEditorPath
import io.github.safeuq.ideate.client.session.terminal.terminalIdOf
import io.github.safeuq.ideate.client.ui.Place
import io.github.safeuq.ideate.client.ui.Side
import io.github.safeuq.ideate.client.ui.groupsTabs
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.SAXParserFactory
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.w3c.dom.CDATASection
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.Text
import org.w3c.dom.UserDataHandler
import org.xml.sax.Attributes
import org.xml.sax.SAXException
import org.xml.sax.ext.LexicalHandler
import org.xml.sax.helpers.DefaultHandler

/** A place in a document, both counted from 0: offset 4 of `"ab\ncd\nef"` is line 1, column 1. */
data class TextPosition(val line: Int, val column: Int)

/** A text editor's caret and selection, as IntelliJ keeps them in `<caret>`. */
data class WorkspaceCaret(
  val position: TextPosition,
  val selectionStart: TextPosition,
  val selectionEnd: TextPosition,
)

/**
 * The end of the selection that stays put when the caret moves; the caret when nothing is selected.
 */
fun WorkspaceCaret.anchorPosition(): TextPosition =
  if (position == selectionEnd) selectionStart else selectionEnd

/**
 * One editor tab, as IntelliJ's `FileEntry` has it. [path] is the backend's path, e.g.
 * `/Users/me/smoke/src/demo/Main.java`, kept as `cwm:///Users/me/smoke/src/demo/Main.java`. [caret]
 * null: unknown, so a stored tab keeps its stored caret.
 */
data class WorkspaceTab(
  val path: String,
  val current: Boolean = false,
  val caret: WorkspaceCaret? = null,
  val pinned: Boolean = false,
  val preview: Boolean = false,
  /**
   * The caret line's top, in pixels below the editor's top (`relative-caret-position`, e.g. 306);
   * null: unknown, so a stored tab keeps its stored value.
   */
  val relativeCaretPosition: Int? = null,
  /**
   * The VFS URL of a file outside the local file system, e.g. `jrt:///…!/java.base/java/lang/
   * String.class`, kept as the entry's `ideate-url` attribute; null for a local file or an entry
   * saved before it was kept, which are found by [path].
   */
  val url: String? = null,
  /** The terminal the tab shows (Open as Editor Tab); [path] is its `terminalEditorPath`. */
  val terminal: WorkspaceTerminal? = null,
  /** How the text and its preview are shown; null: unknown, or a file without a preview. */
  val previewLayout: TabPreview? = null,
)

/** One part of the editor area; [isCurrent]: the user worked in it last. */
data class WorkspaceWindow(val tabs: List<WorkspaceTab>, val isCurrent: Boolean = false) {
  /** `EditorsSplitters.UiBuilder.process`: the first tabs over [limit] don't come back. */
  fun trimmed(limit: Int): WorkspaceWindow {
    val over = (tabs.count { it.terminal == null } - limit).coerceAtLeast(0)
    return copy(tabs = tabs - tabs.filter { it.terminal == null && !it.pinned }.take(over).toSet())
  }
}

/**
 * A window of the system with only editors (`DockWindow`). [id] is the file's name for it, e.g.
 * `1`; null for one not saved yet. [place] is null when none was saved.
 */
data class WorkspaceDock(
  val id: String?,
  val tabs: SplitTree<WorkspaceWindow>,
  val place: DockPlace?,
)

/** [bounds], and the [screen] they are on, which JetBrains Client needs to find another one. */
data class DockPlace(val bounds: WindowBounds, val screen: WindowBounds? = null)

/**
 * A terminal in the editor: [title] is the tab's text when it was saved, e.g. `vim`, shown until
 * the terminal starts; [tab] is what starts it, the same record the Terminal window's tabs have.
 */
data class WorkspaceTerminal(val title: String, val tab: TerminalSessionPersistedTab)

/**
 * A project's tool window layout as JetBrains Client keeps it in the `layoutV2` element of its
 * `ToolWindowManager` component (IntelliJ's `ToolWindowManagerState`, `DesktopLayout`), e.g.
 * `visible = {"Project", "Run"}`, `unifiedWeights = {"left": 0.2028, "bottom": 0.3298, "right":
 * 0.2503}` (`UnifiedToolWindowWeights`), `sideWeights = {"Project": 0.6}` (each window's share of
 * its split side, `WindowInfoImpl.sideWeight`), `places = {"Commit": LEFT_TOP, "Run": BOTTOM_LEFT}`
 * (from `anchor` and `side_tool`; on save, where a window new to the file goes). The screen
 * restores each window at its own button's place, not at the one read here: moved windows are not
 * handled yet. [windowWeights] is each window's own `weight` (`WindowInfoImpl.weight`), e.g.
 * `{"Commit": 0.4, "Project": 0.2}`; the screen uses it only when IntelliJ's "Remember size for
 * each tool window" is on ([JetBrainsWorkspace.rememberSizeForEachToolWindow]).
 */
data class SavedLayout(
  val visible: Set<String>,
  val unifiedWeights: Map<String, Float>,
  val sideWeights: Map<String, Float>,
  val places: Map<String, Place> = emptyMap(),
  val windowWeights: Map<String, Float> = emptyMap(),
  /** Each window's button `order` among its anchor's windows, when 0 or more: `{"Commit": 0}`. */
  val orders: Map<String, Int> = emptyMap(),
  /** The bar ⋯ is on, LEFT or RIGHT (`<moreButton side="right" />`); null saved: it stays. */
  val moreSide: Side? = null,
  /** Windows whose bar button the user hid (`show_stripe_button="false"`): `{"Database"}`. */
  val hiddenButtons: Set<String> = emptySet(),
  /**
   * Whether a window's tabs are one drop-down, Group Tabs (`content_ui="combo"`): `{"Project":
   * true, "Run": false}`. A window that isn't in it has its default ([groupsTabs]), and saving
   * leaves its entry in the file as it is.
   */
  val grouped: Map<String, Boolean> = emptyMap(),
  /**
   * JetBrains Client's `<recentWindows>`, most recently used first: `["Structure", "Project"]`.
   * Empty when saved: the file's list stays as it is.
   */
  val recent: List<String> = emptyList(),
  /** Ideate's own `IdeateToolWindowLayout` component; null when saved: the component stays. */
  val ideate: IdeateLayout? = null,
)

/**
 * What the phone layouts show, kept in the workspace file as `<component
 * name="IdeateToolWindowLayout"><portrait page="left"/><compact width="0.42"
 * page="bottom"/></component>`. [portraitPage]: the upright page, null for the editor.
 * [compactWidth]: the COMPACT pane's share of the screen, e.g. 0.42; null keeps Ideate's own
 * `panes.compact`. [compactPage]: the side shown beside the editor when sideways, null for the
 * editor alone.
 */
data class IdeateLayout(
  val portraitPage: Side? = null,
  val compactWidth: Float? = null,
  val compactPage: Side? = null,
)

/**
 * One stored terminal tab, JetBrains Client's `TerminalSessionPersistedTab`
 * (plugins/terminal/src/.../settings/impl/TerminalSessionPersistedTab.kt), e.g. `name = "Remote
 * (2)"`, `workingDirectory = "/$tcp.ij/rd-23888a6f-a97e-4246-b9a9-20a835ed6667-posix/home/me/app"`,
 * `envVariables = {}`, `processType = "SHELL"`. [workingDirectory] is the folder as a path on the
 * client, which names the backend's machine (see `rdEelPath`); [processType] is the
 * `TerminalProcessType` name (`SHELL`, `NON_SHELL`).
 */
data class TerminalSessionPersistedTab(
  val name: String?,
  val isUserDefinedName: Boolean = false,
  val shellCommand: List<String>? = null,
  val workingDirectory: String? = null,
  val envVariables: Map<String, String>? = null,
  val processType: String? = null,
)

/**
 * A recent debugger expression, `XDebuggerHistoryManager.ExpressionState`, e.g. `text = "total >
 * 5"`, `languageId = "JAVA"`, `mode = "EXPRESSION"` (or `CODE_FRAGMENT`).
 */
data class RecentExpression(
  val text: String,
  val languageId: String? = null,
  val customInfo: String? = null,
  val mode: String = "EXPRESSION",
)

/**
 * A watch of the Debug window (`WatchState`). Not a data class: two watches of the same expression
 * are two watches.
 */
class DebugWatch(
  val expression: RecentExpression,
  /** Shown without its value, as JetBrains Client's Pause Watch leaves it. */
  val paused: Boolean = false,
  val canBePaused: Boolean = true,
  /** Set for an inline watch (`InlineWatch`): its value shows behind this line too. */
  val place: WatchPlace? = null,
)

/** Where an inline watch is, e.g. `/home/me/app/src/Main.java` and 9 for line 10. */
data class WatchPlace(val path: String, val line: Int)

/**
 * `InlineWatchInplaceEditor`: the field in an editor's line, for a watch of the debug session [id]
 * at [place], with [expression] in it at first. The new watch takes the place of [replaced].
 */
data class InlineWatchField(
  val id: String,
  val place: WatchPlace,
  val expression: RecentExpression? = null,
  val replaced: DebugWatch? = null,
)

/**
 * The editor tabs in JetBrains Client's own files, so Ideate and an installed JetBrains Client
 * share them for the same backend project. A project's folder is `<root>/projects/<sha1 of the
 * project id>` (`ThinClientProjectUtil.createProjectDir`), e.g. `projects/90838c85…ba48`; its
 * `.idea/workspace.xml` names the project (`<component name="ProjectId" id="3M6vsZ6t…">`), and the
 * tabs are the `FileEditorManager` component of `<root>/workspace/<that id>.xml`: a `<leaf>` for
 * each part of the editor area, in `<splitter>`s when it is split. Every other component stays as
 * it is.
 *
 * The root is the first of [productRoots] (e.g. `~/Library/Application Support/JetBrains/
 * IntelliJIdea2026.3`, newest first) that has the project's folder, else the first that has any
 * `projects` folder, else [ownRoot].
 */
class JetBrainsWorkspace(private val productRoots: List<File>, private val ownRoot: File) {
  /** The files that couldn't be read: they aren't written (`FileBasedStorage.blockSaving`). */
  private val unreadable: MutableSet<File> = ConcurrentHashMap.newKeySet()

  /**
   * [projectId]'s tabs in order, for each part of a split editor area; null when no tabs were ever
   * saved for it.
   */
  fun read(projectId: String): SplitTree<WorkspaceWindow>? {
    val root = rootFor(projectId)
    val workspaceFile =
      workspaceFile(root, workspaceId(root, projectId, create = false) ?: return null)
    if (!workspaceFile.isFile) return null
    return readArea(parse(workspaceFile).documentElement.component(EDITOR_MANAGER) ?: return null)
  }

  /** The tabs under [area], the component or a dock's `<state>`; null when it has no `<leaf>`. */
  private fun readArea(area: Element): SplitTree<WorkspaceWindow>? {
    val tabs =
      leaves(area)?.map { leaf ->
        WorkspaceWindow(
          leaf.children("file").mapNotNull(::readTab),
          leaf.getAttribute(CURRENT_ATTRIBUTE) == "true",
        )
      } ?: return null
    // `EditorWindow.removeIfEmpty`: a part none of whose tabs Ideate can show isn't there.
    return tabs.mapNotNull { window -> window.takeIf { it.tabs.isNotEmpty() } }
      ?: SplitTree.Part(WorkspaceWindow(emptyList()))
  }

  /** `EditorsSplitters.UiBuilder.process`: the `<leaf>`s under [element], as they are split. */
  private fun leaves(element: Element): SplitTree<Element>? {
    val splitter = element.children("splitter").firstOrNull()
    val first = splitter?.children("split-first")?.firstOrNull()
    val second = splitter?.children("split-second")?.firstOrNull()
    if (first == null || second == null)
      return element.children("leaf").firstOrNull()?.let { SplitTree.Part(it) }
    val firstLeaves = leaves(first) ?: return leaves(second)
    return SplitTree.Split(
      // "vertical": one above the other.
      stacked = splitter.getAttribute("split-orientation") == "vertical",
      firstLeaves,
      leaves(second) ?: return firstLeaves,
      splitter.getAttribute("split-proportion").toFloatOrNull()?.coerceIn(0.1f, 0.9f) ?: 0.5f,
    )
  }

  /**
   * Makes [tabs] the project's tabs, creating its folder and workspace file when missing. Tabs
   * Ideate can't show stay where they are, also when a part has no others and isn't in [tabs].
   */
  @Synchronized
  fun save(projectId: String, tabs: SplitTree<WorkspaceWindow>) {
    val root = rootFor(projectId)
    val workspaceFile = workspaceFile(root, workspaceId(root, projectId, create = true) ?: return)
    val document = if (workspaceFile.isFile) parse(workspaceFile) else newDocument()
    saveArea(
      document,
      document.component(EDITOR_MANAGER),
      tabs,
      locationHash(root, projectId),
    )
    write(workspaceFile, document)
  }

  /**
   * [projectId]'s windows with only editors (`DockManagerImpl`), with their places. One that can't
   * be read or has no tab Ideate can show is left out, and [saveDocks] leaves it as it is.
   */
  fun readDocks(projectId: String): List<WorkspaceDock> {
    val root = rootFor(projectId)
    val file =
      workspaceFile(root, workspaceId(root, projectId, create = false) ?: return emptyList())
    if (!file.isFile) return emptyList()
    val project = parse(file).documentElement
    return project.component(DOCK_MANAGER)?.children("window").orEmpty().mapNotNull { window ->
      val tabs =
        dockArea(window)?.let(::readArea)?.takeIf { it.hasTabs() } ?: return@mapNotNull null
      val id = window.getAttribute("id")
      WorkspaceDock(id, tabs, project.component(WINDOW_PLACES)?.let { readPlace(it, id) })
    }
  }

  /** Makes [docks] the project's windows with only editors; those not in it were closed. */
  @Synchronized
  fun saveDocks(projectId: String, docks: List<WorkspaceDock>) {
    val root = rootFor(projectId)
    val file = workspaceFile(root, workspaceId(root, projectId, create = true) ?: return)
    val document = if (file.isFile) parse(file) else newDocument()
    if (docks.isEmpty() && document.documentElement.component(DOCK_MANAGER) == null) return
    val manager = document.component(DOCK_MANAGER)
    val locationHash = locationHash(root, projectId)
    val stored = manager.children("window")
    val ids = stored.map { it.getAttribute("id") }.toMutableSet()
    for (window in stored) {
      val area = dockArea(window)?.takeIf { readArea(it)?.hasTabs() == true } ?: continue
      val dock = docks.firstOrNull { it.id == window.getAttribute("id") }
      saveArea(
        document,
        area,
        dock?.tabs ?: SplitTree.Part(WorkspaceWindow(emptyList())),
        locationHash,
      )
      // A tab Ideate can't show keeps its window.
      val hasFiles = leaves(area)?.parts().orEmpty().any { it.children("file").any() }
      if (dock != null || hasFiles) continue
      manager.removeChild(window)
      ids -= window.getAttribute("id")
    }
    for (dock in docks) {
      val id = dock.id ?: generateSequence(1) { it + 1 }.map { "$it" }.first { it !in ids }
      if (ids.add(id)) {
        val window = manager.append(document.createElement("window"))
        window.setAttribute("id", id)
        window.setAttribute("withNorthPanel", "true")
        window.setAttribute("withToolWindowPane", "true")
        val content = window.append(document.createElement("content"))
        content.setAttribute("type", FILE_EDITORS)
        val area = content.append(document.createElement("state"))
        saveArea(document, area, dock.tabs, locationHash)
      }
      dock.place?.let { savePlace(document.component(WINDOW_PLACES), id, it) }
    }
    write(file, document)
  }

  private fun SplitTree<WorkspaceWindow>.hasTabs() = parts().any { it.tabs.isNotEmpty() }

  /** The `<state>` with the tabs of a dock's [window]; null for one that isn't of editors. */
  private fun dockArea(window: Element): Element? =
    window
      .takeIf { it.getAttribute("id").isNotEmpty() }
      ?.children("content")
      ?.firstOrNull()
      ?.takeIf { it.getAttribute("type") == FILE_EDITORS }
      ?.children("state")
      ?.firstOrNull()

  /** `WindowStateServiceImpl.getFor`: the place at today's zoom, else the one at 100 %. */
  private fun readPlace(places: Element, dock: String): DockPlace? {
    val states = places.children("state").associateBy { it.getAttribute("key") }
    val state = states[placeKey(dock)] ?: states["$DOCK_WINDOW$dock"] ?: return null
    fun number(name: String) = state.getAttribute(name).toIntOrNull()
    return DockPlace(
      WindowBounds(
        number("x") ?: return null,
        number("y") ?: return null,
        number("width") ?: return null,
        number("height") ?: return null,
        maximized = state.getAttribute("maximized") == "true",
        fullScreen = state.getAttribute("full-screen") == "true",
      ),
    )
  }

  /** `WindowStateServiceImpl.putFor`. */
  private fun savePlace(places: Element, dock: String, place: DockPlace) {
    val key = placeKey(dock)
    // Also the ones for each set of screens (`getAbsoluteKey`), which JetBrains Client prefers.
    for (old in places.children("state")) {
      if (old.getAttribute("key").substringBefore('/') == key) places.removeChild(old)
    }
    val document = places.ownerDocument
    val state = places.append(document.createElement("state"))
    state.setBounds(place.bounds)
    if (place.bounds.maximized) state.setAttribute("maximized", "true")
    if (place.bounds.fullScreen) state.setAttribute("full-screen", "true")
    state.setAttribute("key", key)
    state.setAttribute("timestamp", "${System.currentTimeMillis()}")
    place.screen?.let { state.append(document.createElement("screen")).setBounds(it) }
  }

  private fun placeKey(dock: String) =
    if (IdeScale.percent == IdeScale.DEFAULT) "$DOCK_WINDOW$dock"
    else "$DOCK_WINDOW$dock.ideScale=${IdeScale.percent}"

  private fun Element.setBounds(bounds: WindowBounds) {
    setAttribute("x", "${bounds.x}")
    setAttribute("y", "${bounds.y}")
    setAttribute("width", "${bounds.width}")
    setAttribute("height", "${bounds.height}")
  }

  /** The component [name], added when there is none. */
  private fun Document.component(name: String): Element =
    documentElement.component(name)
      ?: documentElement.append(createElement("component")).apply { setAttribute("name", name) }

  /** Makes [tabs] those under [component], which can also be a dock's `<state>`; see [save]. */
  private fun saveArea(
    document: Document,
    component: Element,
    tabs: SplitTree<WorkspaceWindow>,
    locationHash: String,
  ) {
    val all = leaves(component)
    // The parts [read] gives, in its order.
    val drawn =
      all?.parts().orEmpty().filter { leaf -> leaf.children("file").any { readTab(it) != null } }
    val paths = tabs.parts().flatMap { window -> window.tabs.map { it.path } }.toSet()
    val closed =
      drawn
        .filter { leaf -> leaf.children("file").none { readTab(it)?.path in paths } }
        .take(
          if (paths.isEmpty()) drawn.size else (drawn.size - tabs.parts().size).coerceAtLeast(0),
        )
    val stored = drawn - closed.toSet()
    val files = stored.map { leaf -> leaf.children("file").associateBy { readTab(it)?.path } }
    var index = 0
    val leaves = tabs.map { window ->
      val own = index++
      // Without its files, and without the fingerprint: IntelliJ works that out again.
      val leaf =
        (stored.getOrNull(own) ?: drawn.getOrNull(own))?.without("file")
          ?: document.createElement("leaf")
      leaf.removeAttribute("ideFingerprint")
      // IntelliJ doesn't keep which part was the current one.
      if (window.isCurrent && tabs is SplitTree.Split) leaf.setAttribute(CURRENT_ATTRIBUTE, "true")
      else leaf.removeAttribute(CURRENT_ATTRIBUTE)
      // One <file> per path: `EditorWindow` has a file once.
      val once =
        window.tabs
          .groupBy { it.path }
          .values
          .map { same ->
            same.firstOrNull { it.current } ?: same[0]
          }
      for (tab in once) {
        // What is stored in another part, e.g. the provider's state, goes along with a moved tab. A
        // copy: a tab can be in two parts, and Android's DOM crashes on an element appended twice.
        val before =
          (files.getOrNull(own)?.get(tab.path) ?: files.firstNotNullOfOrNull { it[tab.path] })
            ?.cloneNode(true) as Element?
        leaf.append(
          tab.terminal?.let { terminalFile(document, before, locationHash, tab, it) }
            ?: updated(document, before, tab),
        )
      }
      leaf
    }
    val kept = all?.mapNotNull { leaf ->
      if (leaf in stored) leaf else leaf.withoutReadable().takeIf { it.children("file").any() }
    }
    val parts = if (kept != null && paths.isEmpty()) kept else merged(kept, leaves) { it in stored }
    val area = splitter(document, parts, component)
    for (old in component.children("splitter") + component.children("leaf")) component.removeChild(
      old,
    )
    component.append(area)
  }

  /** A copy with only the tabs Ideate can't show. */
  private fun Element.withoutReadable(): Element {
    val copy = without()
    val readable = copy.children("file").filter { readTab(it) != null }
    if (readable.isEmpty()) return copy
    readable.forEach(copy::removeChild)
    copy.removeAttribute("ideFingerprint")
    copy.removeAttribute(CURRENT_ATTRIBUTE)
    return copy
  }

  /**
   * [leaves] with the parts of [stored] that Ideate doesn't draw at their places. A tab it can't
   * show stays in its part, or goes to the one before when that is there no more.
   */
  private fun merged(
    stored: SplitTree<Element>?,
    leaves: SplitTree<Element>,
    isDrawn: (Element) -> Boolean,
  ): SplitTree<Element> {
    if (stored == null) return leaves
    if (stored is SplitTree.Split) {
      if (stored.second.parts().none(isDrawn))
        return stored.copy(first = merged(stored.first, leaves, isDrawn))
      if (stored.first.parts().none(isDrawn))
        return stored.copy(second = merged(stored.second, leaves, isDrawn))
      if (leaves is SplitTree.Split)
        return leaves.copy(
          first = merged(stored.first, leaves.first, isDrawn),
          second = merged(stored.second, leaves.second, isDrawn),
        )
    }
    val parts = leaves.parts()
    var drawn = 0
    for (old in stored.parts()) {
      if (isDrawn(old)) drawn++
      val leaf = parts[(drawn - 1).coerceIn(parts.indices)]
      old.children("file").forEachIndexed { place, file ->
        if (readTab(file) == null)
          leaf.insertBefore(file.cloneNode(true), leaf.children("file").getOrNull(place))
      }
    }
    return leaves
  }

  /**
   * `EditorsSplitters.writePanel`; what else the split at the same place under [stored] has is
   * kept.
   */
  private fun splitter(
    document: Document,
    leaves: SplitTree<Element>,
    stored: Element?,
  ): Element {
    if (leaves !is SplitTree.Split) return (leaves as SplitTree.Part).part
    val before = stored?.children("splitter")?.firstOrNull()
    val splitter =
      before?.without("split-first", "split-second") ?: document.createElement("splitter")
    splitter.setAttribute("split-orientation", if (leaves.stacked) "vertical" else "horizontal")
    splitter.setAttribute("split-proportion", "${leaves.proportion}")
    for ((name, part) in listOf("split-first" to leaves.first, "split-second" to leaves.second)) {
      val half = before?.children(name)?.firstOrNull()
      splitter
        .append(half?.without("splitter", "leaf") ?: document.createElement(name))
        .append(splitter(document, part, half))
    }
    return splitter
  }

  /** A copy without the children called [names]. */
  private fun Element.without(vararg names: String): Element =
    (cloneNode(true) as Element).also { copy ->
      for (name in names) copy.children(name).forEach(copy::removeChild)
    }

  /**
   * [projectId]'s Problems View Options from IntelliJ's `ProblemsViewState` component, so Ideate
   * and JetBrains Client share them (pending row 98); null when the file has none. `BaseState`
   * writes only values that differ from the defaults, e.g. `<option name="sortByName" value="true"
   * />` and, for the hidden severities (`@XCollection(style = v2)`), `<hideBySeverity><option
   * value="200" /></hideBySeverity>`.
   */
  fun readProblemsOptions(projectId: String): ProblemsOptions? {
    takeOver(projectId, PROBLEMS_STATE)
    val file = projectFile(projectId)
    if (!file.isFile) return null
    val component = parse(file).documentElement.component(PROBLEMS_STATE) ?: return null
    val values =
      component.children("option").associate { it.getAttribute("name") to it.getAttribute("value") }
    fun flag(name: String, default: Boolean) = values[name]?.toBooleanStrictOrNull() ?: default
    // The v2 element; an `<option name="hideBySeverity">` wrapper is read too.
    val hidden =
      component.children(HIDE_BY_SEVERITY) +
        component.children("option").filter { it.getAttribute("name") == HIDE_BY_SEVERITY }
    return ProblemsOptions(
      hiddenSeverities =
        hidden
          .flatMap {
            it.getElementsByTagName("option").let { nodes ->
              List(nodes.length) { i -> nodes.item(i) as Element }
            }
          }
          .mapNotNull { it.getAttribute("value").toIntOrNull() }
          .toSet(),
      bySeverity = flag(SORT_BY_SEVERITY, true),
      byName = flag(SORT_BY_NAME, false),
      groupByTool = flag(GROUP_BY_TOOL_ID, false),
      showPreview = flag(SHOW_PREVIEW, false),
    )
  }

  /**
   * Writes [options] into the project's `ProblemsViewState`, the way `BaseState` does: defaults
   * left out, the component's other options (`selectedTabId`, `proportion`, …) kept.
   */
  @Synchronized
  fun saveProblemsOptions(projectId: String, options: ProblemsOptions) {
    takeOver(projectId, PROBLEMS_STATE)
    // Writes the file with its ProjectId when there is none yet.
    workspaceId(rootFor(projectId), projectId, create = true) ?: return
    val file = projectFile(projectId)
    val document = parse(file)
    val component =
      document.documentElement.component(PROBLEMS_STATE)
        ?: document.documentElement.append(document.createElement("component")).apply {
          setAttribute("name", PROBLEMS_STATE)
        }
    val ours =
      setOf(SORT_BY_SEVERITY, SORT_BY_NAME, GROUP_BY_TOOL_ID, HIDE_BY_SEVERITY, SHOW_PREVIEW)
    (component.children("option").filter { it.getAttribute("name") in ours } +
        component.children(HIDE_BY_SEVERITY))
      .forEach(component::removeChild)
    fun option(name: String, value: Boolean, default: Boolean) {
      if (value != default)
        component.append(document.createElement("option")).apply {
          setAttribute("name", name)
          setAttribute("value", "$value")
        }
    }
    option(GROUP_BY_TOOL_ID, options.groupByTool, false)
    option(SHOW_PREVIEW, options.showPreview, false)
    option(SORT_BY_SEVERITY, options.bySeverity, true)
    option(SORT_BY_NAME, options.byName, false)
    if (options.hiddenSeverities.isNotEmpty()) {
      val set = component.append(document.createElement(HIDE_BY_SEVERITY))
      for (severity in options.hiddenSeverities.sorted()) set
        .append(document.createElement("option"))
        .setAttribute("value", "$severity")
    }
    write(file, document)
  }

  /**
   * [projectId]'s Structure tab (`Logical`, `Physical`) from IntelliJ's `StructureViewState`
   * (`<option name="selectedTab" value="Physical" />`); null when none was saved.
   */
  fun readStructureTab(projectId: String): String? {
    takeOver(projectId, STRUCTURE_STATE)
    val file = projectFile(projectId)
    if (!file.isFile) return null
    val component = parse(file).documentElement.component(STRUCTURE_STATE) ?: return null
    return component
      .children("option")
      .firstOrNull { it.getAttribute("name") == SELECTED_TAB }
      ?.getAttribute("value")
      ?.takeIf { it.isNotEmpty() }
  }

  /** Writes [tab] into the project's `StructureViewState`, the component's other options kept. */
  @Synchronized
  fun saveStructureTab(projectId: String, tab: String) {
    takeOver(projectId, STRUCTURE_STATE)
    // Writes the file with its ProjectId when there is none yet.
    workspaceId(rootFor(projectId), projectId, create = true) ?: return
    val file = projectFile(projectId)
    val document = parse(file)
    val component =
      document.documentElement.component(STRUCTURE_STATE)
        ?: document.documentElement.append(document.createElement("component")).apply {
          setAttribute("name", STRUCTURE_STATE)
        }
    component
      .children("option")
      .filter { it.getAttribute("name") == SELECTED_TAB }
      .forEach(component::removeChild)
    component.append(document.createElement("option")).apply {
      setAttribute("name", SELECTED_TAB)
      setAttribute("value", tab)
    }
    write(file, document)
  }

  /**
   * Ideate once kept [name] in the wrong file, `workspace/<id>.xml`; IntelliJ's place for it is the
   * project's `.idea/workspace.xml` (`StoragePathMacros.WORKSPACE_FILE`). Moves it there once,
   * unless JetBrains Client has written its own by now. The old one goes last, so a stop in between
   * loses nothing.
   */
  @Synchronized
  private fun takeOver(projectId: String, name: String) {
    val root = rootFor(projectId)
    val oldFile = workspaceFile(root, workspaceId(root, projectId, create = false) ?: return)
    if (!oldFile.isFile) return
    val oldDocument = parse(oldFile)
    val old = oldDocument.documentElement.component(name) ?: return
    val file = projectFile(projectId)
    val document = parse(file)
    if (file in unreadable) return
    val current = document.documentElement.component(name)
    if (current?.hasChildNodes() != true) {
      current?.let(document.documentElement::removeChild)
      document.documentElement.append(document.importNode(old, true))
      write(file, document)
    }
    oldDocument.documentElement.removeChild(old)
    write(oldFile, oldDocument)
  }

  /**
   * The texts of [projectId]'s recent expressions under [id], e.g. `breakpointCondition`, newest
   * first (`XDebuggerHistoryManager.getRecentExpressions`); empty when none were saved.
   */
  fun readRecentExpressions(projectId: String, id: String): List<String> {
    val root = rootFor(projectId)
    val workspaceFile =
      workspaceFile(root, workspaceId(root, projectId, create = false) ?: return emptyList())
    if (!workspaceFile.isFile) return emptyList()
    return parse(workspaceFile)
      .documentElement
      .component(DEBUGGER_HISTORY)
      ?.children(EXPRESSIONS)
      ?.firstOrNull { it.getAttribute("id") == id }
      ?.children(EXPRESSION)
      .orEmpty()
      .mapNotNull { it.recentExpression()?.text }
  }

  /**
   * Puts [expression] first under [id] in the project's `debuggerHistoryManager`, as
   * `XDebuggerHistoryManager.addRecentExpression` does: trimmed, an equal older one removed, at
   * most [MAX_RECENT_EXPRESSIONS] kept. The other ids and components stay. A blank or very long
   * expression isn't kept, nor one with a character XML can't hold.
   */
  // Deviation D26 (docs/deviations.md): JetBrains Client's balloon keeps these on the backend.
  @Synchronized
  fun addRecentExpression(projectId: String, id: String, expression: RecentExpression) {
    val text = expression.text
    if (text.isBlank() || text.length > MAX_EXPRESSION_LENGTH || NOT_IN_XML.containsMatchIn(text))
      return
    val root = rootFor(projectId)
    val workspaceFile = workspaceFile(root, workspaceId(root, projectId, create = true) ?: return)
    val document = if (workspaceFile.isFile) parse(workspaceFile) else newDocument()
    val component =
      document.documentElement.component(DEBUGGER_HISTORY)
        ?: document.documentElement.append(document.createElement("component")).apply {
          setAttribute("name", DEBUGGER_HISTORY)
        }
    val list =
      component.children(EXPRESSIONS).firstOrNull { it.getAttribute("id") == id }
        ?: component.append(document.createElement(EXPRESSIONS)).apply { setAttribute("id", id) }
    val trimmed = expression.copy(text = text.trim())
    val saved = list.children(EXPRESSION)
    saved.drop(MAX_RECENT_EXPRESSIONS - 1).forEach(list::removeChild)
    saved
      .take(MAX_RECENT_EXPRESSIONS - 1)
      .filter { it.recentExpression() == trimmed }
      .forEach(list::removeChild)
    val element = document.createElement(EXPRESSION)
    list.insertBefore(element, list.firstChild)
    fun tag(name: String, value: String?) {
      if (value != null)
        element.append(document.createElement(name)).append(document.createTextNode(value))
    }
    tag("expression-string", trimmed.text)
    tag("language-id", trimmed.languageId)
    tag("custom-info", trimmed.customInfo)
    tag("evaluation-mode", trimmed.mode)
    write(workspaceFile, document)
  }

  /**
   * The folders [projectId]'s Find in Files searched, newest first
   * (`FindInProjectSettings.getRecentDirectories`); empty when none were saved.
   *
   * shortcut: a folder JetBrains Client wrote with a path macro (`$PROJECT_DIR$`, `$USER_HOME$`) is
   * left out, since those are folders on this device; read them when the client's are known.
   */
  fun readRecentDirectories(projectId: String): List<String> =
    readFindRecents(projectId, DIRECTORIES, DIRECTORY).filterNot {
      it.isBlank() || it.startsWith('$')
    }

  /** The text of [projectId]'s last search (`getMostRecentFindString`); null: none was saved. */
  fun readLastSearch(projectId: String): String? =
    readFindRecents(projectId, SEARCHES, SEARCH).firstOrNull()

  /** The last replacement (`getMostRecentReplaceString`); null: none was saved. */
  fun readLastReplacement(projectId: String): String? =
    readFindRecents(projectId, REPLACEMENTS, REPLACEMENT).firstOrNull()

  private fun readFindRecents(projectId: String, list: String, entry: String): List<String> {
    val root = rootFor(projectId)
    val workspaceFile =
      workspaceFile(root, workspaceId(root, projectId, create = false) ?: return emptyList())
    if (!workspaceFile.isFile) return emptyList()
    return parse(workspaceFile)
      .documentElement
      .component(FIND_RECENTS)
      ?.children(list)
      ?.firstOrNull()
      ?.children(entry)
      .orEmpty()
      .map { it.textContent }
      .reversed()
  }

  fun addRecentDirectory(projectId: String, directory: String) {
    if (directory.isNotBlank()) addFindRecent(projectId, DIRECTORIES, DIRECTORY, directory)
  }

  /** An empty text too, as IntelliJ: the next popup is empty then. */
  fun addRecentSearch(projectId: String, text: String) =
    addFindRecent(projectId, SEARCHES, SEARCH, text)

  fun addRecentReplacement(projectId: String, text: String) =
    addFindRecent(projectId, REPLACEMENTS, REPLACEMENT, text)

  /**
   * Puts [text] last in [list] of the project's `FindInProjectRecents`, as
   * `FindInProjectSettingsBase.addRecentStringToList` does: an equal older one removed, at most
   * [MAX_FIND_RECENTS] kept. The other lists there stay. A text with a character XML can't hold
   * isn't kept.
   */
  @Synchronized
  private fun addFindRecent(projectId: String, list: String, entry: String, text: String) {
    if (NOT_IN_XML.containsMatchIn(text)) return
    val root = rootFor(projectId)
    val workspaceFile = workspaceFile(root, workspaceId(root, projectId, create = true) ?: return)
    val document = if (workspaceFile.isFile) parse(workspaceFile) else newDocument()
    val component =
      document.documentElement.component(FIND_RECENTS)
        ?: document.documentElement.append(document.createElement("component")).apply {
          setAttribute("name", FIND_RECENTS)
        }
    val recents =
      component.children(list).firstOrNull() ?: component.append(document.createElement(list))
    if (recents.children(entry).lastOrNull()?.textContent == text) return
    recents.children(entry).filter { it.textContent == text }.forEach(recents::removeChild)
    recents.children(entry).dropLast(MAX_FIND_RECENTS - 1).forEach(recents::removeChild)
    recents.append(document.createElement(entry)).append(document.createTextNode(text))
    write(workspaceFile, document)
  }

  /**
   * The project's watches by configuration name, e.g. `Application` (`WatchesManagerState`, saved
   * by JetBrains Client's `XDebuggerManagerImpl`): `<watches-manager><configuration
   * name="Application"><watch expression="total" language="JAVA"
   * /></configuration></watches-manager>`.
   */
  fun readWatches(projectId: String): Map<String, List<DebugWatch>> {
    val root = rootFor(projectId)
    val workspaceFile =
      workspaceFile(root, workspaceId(root, projectId, create = false) ?: return emptyMap())
    if (!workspaceFile.isFile) return emptyMap()
    return parse(workspaceFile)
      .documentElement
      .component(DEBUGGER_MANAGER)
      ?.children(WATCHES)
      ?.firstOrNull()
      ?.children(CONFIGURATION)
      .orEmpty()
      .associate { it.getAttribute("name") to it.children(WATCH).mapNotNull(::readWatch) }
  }

  /**
   * The project's inline watches, which belong to no configuration (`InlineWatchState`):
   * `<watches-manager><inline-watch fileUrl="cwm:///home/me/app/src/Main.java" line="9"><watch
   * expression="total" language="JAVA" /></inline-watch></watches-manager>`. JetBrains Client reads
   * no `paused` there.
   */
  fun readInlineWatches(projectId: String): List<DebugWatch> {
    val root = rootFor(projectId)
    val workspaceFile =
      workspaceFile(root, workspaceId(root, projectId, create = false) ?: return emptyList())
    if (!workspaceFile.isFile) return emptyList()
    return parse(workspaceFile)
      .documentElement
      .component(DEBUGGER_MANAGER)
      ?.children(WATCHES)
      ?.firstOrNull()
      ?.children(INLINE_WATCH)
      .orEmpty()
      .mapNotNull { inline ->
        // Another kind of URL isn't one a JetBrains Client has written.
        val url = inline.getAttribute("fileUrl")
        val line = inline.getAttribute("line").toIntOrNull()?.takeIf { it >= 0 }
        val watch = inline.children(WATCH).firstOrNull()?.let(::readWatch)
        if (line == null || watch == null || !url.startsWith(URL_PREFIX)) null
        else DebugWatch(watch.expression, place = WatchPlace(url.removePrefix(URL_PREFIX), line))
      }
  }

  private fun readWatch(watch: Element): DebugWatch? {
    fun attribute(name: String) = watch.getAttributeNode(name)?.value
    return DebugWatch(
      RecentExpression(
        attribute(EXPRESSION)?.takeIf { it.isNotBlank() } ?: return null,
        attribute("language"),
        attribute("custom"),
        attribute("mode") ?: "EXPRESSION",
      ),
      attribute("paused") == "true",
      attribute("canBePaused") != "false",
    )
  }

  /**
   * Saves [configuration]'s [watches]; the other configurations, the inline watches and the
   * breakpoints beside them stay. A watch with a character XML can't hold isn't kept.
   */
  @Synchronized
  fun saveWatches(projectId: String, configuration: String, watches: List<DebugWatch>) {
    changeWatchesManager(projectId) { manager ->
      val old =
        manager.children(CONFIGURATION).firstOrNull {
          it.getAttribute("name") == configuration
        }
      val kept = watches.filter(::canBeKept)
      if (kept.isEmpty()) old?.let(manager::removeChild)
      else {
        val element = manager.ownerDocument.createElement(CONFIGURATION)
        element.setAttribute("name", configuration)
        if (old != null) manager.replaceChild(element, old)
        else manager.insertBefore(element, manager.children(INLINE_WATCH).firstOrNull())
        kept.forEach { element.appendWatch(it) }
      }
    }
  }

  /** Saves the project's inline watches in place of the ones before; the rest stays. */
  @Synchronized
  fun saveInlineWatches(projectId: String, watches: List<DebugWatch>) {
    changeWatchesManager(projectId) { manager ->
      manager.children(INLINE_WATCH).forEach(manager::removeChild)
      watches.filter(::canBeKept).forEach { watch ->
        val place = checkNotNull(watch.place) { "Not an inline watch" }
        val element = manager.append(manager.ownerDocument.createElement(INLINE_WATCH))
        element.setAttribute("fileUrl", URL_PREFIX + place.path)
        element.setAttribute("line", place.line.toString())
        element.appendWatch(DebugWatch(watch.expression))
      }
    }
  }

  /**
   * The members that show first in every value of their type (`PinToTopManagerState`):
   * `<pin-to-top-manager><pinned-members><PinnedItemInfo parentTag="java.util.ArrayList"
   * memberName="size" /></pinned-members></pin-to-top-manager>`.
   */
  fun readPinnedMembers(projectId: String): Set<PinnedMember> {
    val root = rootFor(projectId)
    val workspaceFile =
      workspaceFile(root, workspaceId(root, projectId, create = false) ?: return emptySet())
    if (!workspaceFile.isFile) return emptySet()
    return parse(workspaceFile)
      .documentElement
      .component(DEBUGGER_MANAGER)
      ?.children(PIN_TO_TOP)
      ?.firstOrNull()
      ?.children(PINNED_MEMBERS)
      ?.firstOrNull()
      ?.children(PINNED_MEMBER)
      .orEmpty()
      .map { PinnedMember(it.getAttribute("parentTag"), it.getAttribute("memberName")) }
      .toSet()
  }

  /** Saves the pinned [members]; the watches and the breakpoints beside them stay. */
  @Synchronized
  fun savePinnedMembers(projectId: String, members: Set<PinnedMember>) {
    changeDebuggerManager(projectId, PIN_TO_TOP) { manager ->
      manager.children(PINNED_MEMBERS).forEach(manager::removeChild)
      val kept = members.filterNot { NOT_IN_XML.containsMatchIn(it.parentTag + it.name) }
      if (kept.isEmpty()) manager.parentNode.removeChild(manager)
      else {
        val list = manager.append(manager.ownerDocument.createElement(PINNED_MEMBERS))
        kept.forEach { member ->
          val saved = list.append(list.ownerDocument.createElement(PINNED_MEMBER))
          saved.setAttribute("parentTag", member.parentTag)
          saved.setAttribute("memberName", member.name)
        }
      }
    }
  }

  private fun changeWatchesManager(projectId: String, change: (Element) -> Unit) =
    changeDebuggerManager(projectId, WATCHES, change)

  /** Changes the part [tag] of the project's `XDebuggerManager`, a new one if there is none. */
  private fun changeDebuggerManager(projectId: String, tag: String, change: (Element) -> Unit) {
    val root = rootFor(projectId)
    val workspaceFile = workspaceFile(root, workspaceId(root, projectId, create = true) ?: return)
    val document = if (workspaceFile.isFile) parse(workspaceFile) else newDocument()
    val component =
      document.documentElement.component(DEBUGGER_MANAGER)
        ?: document.documentElement.append(document.createElement("component")).apply {
          setAttribute("name", DEBUGGER_MANAGER)
        }
    change(
      component.children(tag).firstOrNull() ?: component.append(document.createElement(tag)),
    )
    write(workspaceFile, document)
  }

  private fun canBeKept(watch: DebugWatch) =
    watch.expression.text.length <= MAX_EXPRESSION_LENGTH &&
      !NOT_IN_XML.containsMatchIn(watch.expression.text)

  private fun Element.appendWatch(watch: DebugWatch) {
    val saved = append(ownerDocument.createElement(WATCH))
    if (!watch.canBePaused) saved.setAttribute("canBePaused", "false")
    if (watch.paused) saved.setAttribute("paused", "true")
    saved.setAttribute(EXPRESSION, watch.expression.text)
    watch.expression.languageId?.let { saved.setAttribute("language", it) }
    watch.expression.customInfo?.let { saved.setAttribute("custom", it) }
    if (watch.expression.mode != "EXPRESSION") saved.setAttribute("mode", watch.expression.mode)
  }

  private fun Element.recentExpression(): RecentExpression? {
    fun tag(name: String) = children(name).firstOrNull()?.textContent
    return RecentExpression(
      tag("expression-string") ?: return null,
      tag("language-id"),
      tag("custom-info"),
      tag("evaluation-mode") ?: "EXPRESSION",
    )
  }

  /**
   * [projectId]'s stored terminal tabs: JetBrains Client's `TerminalTabsStorage` component, in the
   * workspace file the editor tabs are in, so Ideate and JetBrains Client restore each other's
   * tabs, e.g. `<option name="tabs"><TerminalSessionPersistedTab name="Remote"
   * workingDirectory="/$tcp.ij/rd-…-posix/home/me/app" processType="SHELL"><option
   * name="envVariables"><map /></option></TerminalSessionPersistedTab></option>`. Empty when none
   * were saved (`noStateLoaded` loads the empty `State`).
   */
  fun readTerminalTabs(projectId: String): List<TerminalSessionPersistedTab> {
    val root = rootFor(projectId)
    val workspaceFile =
      workspaceFile(root, workspaceId(root, projectId, create = false) ?: return emptyList())
    if (!workspaceFile.isFile) return emptyList()
    val component =
      parse(workspaceFile).documentElement.component(TERMINAL_TABS) ?: return emptyList()
    return component.options(TABS)?.children(PERSISTED_TAB).orEmpty().map(::readPersistedTab)
  }

  private fun readPersistedTab(tab: Element): TerminalSessionPersistedTab {
    fun attribute(name: String) = tab.getAttributeNode(name)?.value
    return TerminalSessionPersistedTab(
      name = attribute("name"),
      isUserDefinedName = attribute("isUserDefinedName") == "true",
      shellCommand =
        tab.options("shellCommand")?.children("option")?.map { it.getAttribute("value") },
      workingDirectory = attribute("workingDirectory"),
      envVariables =
        tab.options("envVariables")?.children("map")?.firstOrNull()?.children("entry")?.associate {
          it.getAttribute("key") to it.getAttribute("value")
        },
      processType = attribute("processType"),
    )
  }

  /**
   * Writes [tabs] as `TerminalTabsStorage`, the way the XML serializer writes the state: defaults
   * (a null field, `isUserDefinedName` false) left out, lists as `@XCollection` v1 (`<option
   * name="shellCommand"><option value="/bin/zsh" /></option>`), and no component without tabs.
   */
  @Synchronized
  fun saveTerminalTabs(projectId: String, tabs: List<TerminalSessionPersistedTab>) {
    val root = rootFor(projectId)
    val workspaceFile = workspaceFile(root, workspaceId(root, projectId, create = true) ?: return)
    val document = if (workspaceFile.isFile) parse(workspaceFile) else newDocument()
    val existing = document.documentElement.component(TERMINAL_TABS)
    if (tabs.isEmpty()) {
      existing?.options(TABS)?.let(existing::removeChild)
      if (existing?.hasChildNodes() == false) document.documentElement.removeChild(existing)
      return write(workspaceFile, document)
    }
    val component =
      existing
        ?: document.documentElement.append(document.createElement("component")).apply {
          setAttribute("name", TERMINAL_TABS)
        }
    val before = component.options(TABS)
    before?.let(component::removeChild)
    val stored = before?.children(PERSISTED_TAB).orEmpty()
    val list =
      component.append(document.createElement("option")).apply { setAttribute("name", TABS) }
    for (tab in tabs) writePersistedTab(
      list,
      tab,
      stored.firstOrNull { readPersistedTab(it) == tab },
    )
    write(workspaceFile, document)
  }

  /** Adds [tab] to [parent]; what else [stored], its entry until now, has is kept. */
  private fun writePersistedTab(
    parent: Element,
    tab: TerminalSessionPersistedTab,
    stored: Element?,
  ) {
    val document = parent.ownerDocument
    val element =
      parent.append(stored?.cloneNode(true) as Element? ?: document.createElement(PERSISTED_TAB))
    if (stored != null && readPersistedTab(stored) == tab) return
    for (name in listOf("name", "isUserDefinedName", "workingDirectory", "processType")) element
      .removeAttribute(name)
    for (name in listOf("shellCommand", "envVariables")) element
      .options(name)
      ?.let(element::removeChild)
    fun option(name: String) =
      element.append(document.createElement("option")).apply { setAttribute("name", name) }
    tab.name?.let { element.setAttribute("name", it) }
    if (tab.isUserDefinedName) element.setAttribute("isUserDefinedName", "true")
    tab.shellCommand?.let { command ->
      val option = option("shellCommand")
      for (part in command) option
        .append(document.createElement("option"))
        .setAttribute("value", part)
    }
    tab.workingDirectory?.let { element.setAttribute("workingDirectory", it) }
    tab.envVariables?.let { env ->
      val map = option("envVariables").append(document.createElement("map"))
      for ((key, value) in env) map.append(document.createElement("entry")).apply {
        setAttribute("key", key)
        setAttribute("value", value)
      }
    }
    tab.processType?.let { element.setAttribute("processType", it) }
  }

  /**
   * [key] in [projectId]'s `PropertiesComponent`, which JetBrains Client keeps in the project's
   * `.idea/workspace.xml` as JSON, e.g. `<component name="PropertiesComponent"><![CDATA[{
   * "keyToString": { "terminal.tabs.storage.migrated.from.backend.2026.2": "true" } }]]>`; an older
   * file's `<property name="…" value="…" />` is read too. Null when it isn't set.
   */
  fun readProjectProperty(projectId: String, key: String): String? {
    val file = projectFile(projectId)
    if (!file.isFile) return null
    return parse(file).documentElement.component(PROPERTIES)?.properties()?.get(key)
  }

  /** Sets [key] in [projectId]'s `PropertiesComponent`; its other keys stay. */
  @Synchronized
  fun saveProjectProperty(projectId: String, key: String, value: String) {
    // Writes the file with its ProjectId when there is none yet.
    workspaceId(rootFor(projectId), projectId, create = true)
    val file = projectFile(projectId)
    val document = parse(file)
    val component =
      document.documentElement.component(PROPERTIES)
        ?: document.documentElement.append(document.createElement("component")).apply {
          setAttribute("name", PROPERTIES)
        }
    val json = component.propertiesJson()
    val keyToString = component.properties() + (key to value)
    while (component.hasChildNodes()) component.removeChild(component.firstChild)
    component.append(
      document.createCDATASection(
        propertiesFormat.encodeToString(
          JsonObject.serializer(),
          JsonObject(
            json + (KEY_TO_STRING to JsonObject(keyToString.mapValues { JsonPrimitive(it.value) })),
          ),
        ),
      ),
    )
    write(file, document)
  }

  private fun projectFile(projectId: String) =
    File(rootFor(projectId), "projects/${sha1(projectId)}/.idea/workspace.xml")

  private fun Element.propertiesJson(): JsonObject =
    textContent.trim().takeIf { it.startsWith("{") }?.let { Json.parseToJsonElement(it).jsonObject }
      ?: JsonObject(emptyMap())

  private fun Element.properties(): Map<String, String> =
    children("property").associate { it.getAttribute("name") to it.getAttribute("value") } +
      propertiesJson()[KEY_TO_STRING]
        ?.jsonObject
        ?.mapValues { it.value.jsonPrimitive.content }
        .orEmpty()

  /** The `<option name="[name]">` child holding a collection. */
  private fun Element.options(name: String) =
    children("option").firstOrNull { it.getAttribute("name") == name }

  /** [projectId]'s tool window layout; null when its file has no `ToolWindowManager` yet. */
  fun readLayout(projectId: String): SavedLayout? {
    val root = rootFor(projectId)
    val workspaceFile =
      workspaceFile(root, workspaceId(root, projectId, create = false) ?: return null)
    if (!workspaceFile.isFile) return null
    val document = parse(workspaceFile)
    val component = document.documentElement.component(WINDOW_MANAGER) ?: return null
    val layout = component.children(LAYOUT).firstOrNull()
    val ideate = document.documentElement.component(IDEATE_LAYOUT)
    val portrait = ideate?.children("portrait")?.firstOrNull()
    val compact = ideate?.children("compact")?.firstOrNull()
    val windows = layout?.children("window_info").orEmpty()
    val unified = layout?.children("unified_weights")?.firstOrNull()
    return SavedLayout(
      visible =
        windows
          .filter { it.getAttribute("visible") == "true" }
          .map { it.getAttribute("id") }
          .toSet(),
      unifiedWeights =
        listOf("top", "left", "bottom", "right")
          .mapNotNull { side -> unified?.getAttribute(side)?.toFloatOrNull()?.let { side to it } }
          .toMap(),
      sideWeights =
        windows
          .mapNotNull { window ->
            window.getAttribute("sideWeight").toFloatOrNull()?.let {
              window.getAttribute("id") to it
            }
          }
          .toMap(),
      windowWeights =
        windows
          .mapNotNull { window ->
            window.getAttribute("weight").toFloatOrNull()?.let { window.getAttribute("id") to it }
          }
          .toMap(),
      orders =
        windows
          .mapNotNull { window ->
            window
              .getAttribute("order")
              .toIntOrNull()
              ?.takeIf { it >= 0 }
              ?.let {
                window.getAttribute("id") to it
              }
          }
          .toMap(),
      moreSide =
        if (component.children(MORE_BUTTON).firstOrNull()?.getAttribute("side") == "right")
          Side.RIGHT
        else Side.LEFT,
      hiddenButtons =
        windows
          .filter { it.getAttribute("show_stripe_button") == "false" }
          .map { it.getAttribute("id") }
          .toSet(),
      // An entry with order -1 was made by Ideate, which wrote no content_ui before issue 505: its
      // Project would become eight tabs. JetBrains Client writes a real order; Group Tabs switched
      // off on such an entry is "tabs" (see saveLayout).
      grouped =
        windows
          .filter {
            it.hasAttribute("content_ui") || (it.getAttribute("order").toIntOrNull() ?: -1) >= 0
          }
          .associate { it.getAttribute("id") to (it.getAttribute("content_ui") == "combo") },
      recent =
        component.children(RECENT).firstOrNull()?.children("value").orEmpty().map {
          it.textContent.trim()
        },
      ideate =
        ideate?.let {
          IdeateLayout(
            portraitPage = portrait?.side("page"),
            compactWidth = compact?.getAttribute("width")?.toFloatOrNull(),
            compactPage = compact?.side("page"),
          )
        },
      places =
        windows.associate { window ->
          window.getAttribute("id") to
            Place.of(
              window.getAttribute("anchor").uppercase(),
              window.getAttribute("side_tool") == "true",
            )
        },
    )
  }

  /**
   * Merges [layout] into the project's `ToolWindowManager` `layoutV2`, as IntelliJ's
   * `WindowInfoImpl` writes it: each window in [SavedLayout.places] gets `visible="true"` or loses
   * the attribute, and `show_stripe_button="false"` while in [SavedLayout.hiddenButtons] (a closed
   * window the file doesn't list, its button not hidden, is left out), and `content_ui="combo"` as
   * [SavedLayout.grouped] says; a visible window's `weight` is its side's unified weight; a window
   * new to the file gets `<window_info id="Commit" order="-1" …>` with `anchor` ("left" left out)
   * and `side_tool`. `sideWeight` is set from [SavedLayout.sideWeights]; a window in
   * [SavedLayout.windowWeights] gets that as its own `weight` instead, open or closed
   * (`ToolWindowManagerDecorators.movedOrResized` keeps each window's own weight);
   * `unified_weights` left, right and bottom are replaced. Every other element, attribute and
   * window stays as it is. Empty [SavedLayout.unifiedWeights] and [SavedLayout.windowWeights] (the
   * phone layouts) write no `weight` and no `unified_weights`. [SavedLayout.recent] non-empty
   * replaces `<recentWindows>` (made right after `layoutV2` when missing); [SavedLayout.ideate]
   * non-null replaces the `IdeateToolWindowLayout` component. A file without a layout gets the
   * current named layout first: JetBrains Client takes that itself only while the file has none
   * (`ToolWindowManagerState.noStateLoaded`), and then shows only what is listed.
   */
  @Synchronized
  fun saveLayout(projectId: String, layout: SavedLayout) {
    val root = rootFor(projectId)
    val workspaceFile = workspaceFile(root, workspaceId(root, projectId, create = true) ?: return)
    val document = if (workspaceFile.isFile) parse(workspaceFile) else newDocument()
    val component =
      document.documentElement.component(WINDOW_MANAGER)
        ?: document.documentElement.append(document.createElement("component")).apply {
          setAttribute("name", WINDOW_MANAGER)
        }
    val layoutElement =
      component.children(LAYOUT).firstOrNull()
        ?: component.insertBefore(document.createElement(LAYOUT), component.firstChild) as Element
    val unified =
      layoutElement.children("unified_weights").firstOrNull()
        ?: if (layout.unifiedWeights.isEmpty()) null
        else layoutElement.append(document.createElement("unified_weights"))
    if (layoutElement.children("window_info").isEmpty()) {
      val default = ToolWindowDefaultLayoutManager.activeLayout
      for (window in default.v2) layoutElement.insertBefore(document.windowInfo(window), unified)
      // A phone writes no sizes of its own; a wide screen's replace these below.
      if (unified == null && default.unifiedWeights.isNotEmpty()) {
        val weights = layoutElement.append(document.createElement("unified_weights"))
        for ((side, weight) in default.unifiedWeights) weights.setAttribute(side, "$weight")
      }
    }
    val stored = layoutElement.children("window_info").associateBy { it.getAttribute("id") }
    for ((id, place) in layout.places) {
      // A closed window the file doesn't list stays out: JetBrains Client keeps its own default
      // for it, as for any window its layout hasn't met.
      if (
        id !in stored &&
          id !in layout.visible &&
          id !in layout.windowWeights &&
          id !in layout.hiddenButtons &&
          id !in layout.orders &&
          layout.grouped[id] != true
      )
        continue
      val window =
        stored[id]
          ?: document.createElement("window_info").also { created ->
            val anchor = place.side.name.lowercase()
            if (anchor != "left") created.setAttribute("anchor", anchor)
            created.setAttribute("id", id)
            created.setAttribute("order", "-1")
            if (place.split) created.setAttribute("side_tool", "true")
            layoutElement.insertBefore(created, unified)
          }
      // The window's side and half, also for one the file already lists (Move To).
      val anchor = place.side.name.lowercase()
      if (anchor == "left") window.removeAttribute("anchor")
      else window.setAttribute("anchor", anchor)
      if (place.split) window.setAttribute("side_tool", "true")
      else window.removeAttribute("side_tool")
      if (id in layout.visible) {
        window.setAttribute("visible", "true")
        layout.unifiedWeights[place.side.name.lowercase()]?.let {
          window.setAttribute("weight", "$it")
        }
      } else window.removeAttribute("visible")
      layout.windowWeights[id]?.let { window.setAttribute("weight", "$it") }
      layout.sideWeights[id]?.let { window.setAttribute("sideWeight", "$it") }
      // WindowInfoImpl.isShowStripeButton: written only when it isn't the default, true.
      if (id in layout.hiddenButtons) window.setAttribute("show_stripe_button", "false")
      else window.removeAttribute("show_stripe_button")
      // The first real order on an entry Ideate made: without content_ui it would now read as tabs.
      layout.orders[id]?.let { order ->
        val hadNoOrder = (window.getAttribute("order").toIntOrNull() ?: -1) < 0
        if (hadNoOrder && !window.hasAttribute("content_ui") && layout.groupsTabs(id))
          window.setAttribute("content_ui", "combo")
        window.setAttribute("order", "$order")
      }
      // WindowInfoImpl.contentUiType: written only when it isn't the default, TABBED. An entry with
      // order -1 needs it in words, as readLayout takes a missing one for unknown.
      layout.grouped[id]?.let {
        if (it) window.setAttribute("content_ui", "combo")
        else if ((window.getAttribute("order").toIntOrNull() ?: -1) < 0)
          window.setAttribute("content_ui", "tabs")
        else window.removeAttribute("content_ui")
      }
    }
    // A window the backend doesn't list now (Commit without version control) shares its side's
    // order: a move shifts it too.
    for ((id, order) in layout.orders) if (id !in layout.places)
      stored[id]?.setAttribute("order", "$order")
    for (side in Side.entries) {
      val name = side.name.lowercase()
      layout.unifiedWeights[name]?.let { unified?.setAttribute(name, "$it") }
    }
    // ToolWindowManagerStateImpl.getState writes it only when it isn't the default, left.
    layout.moreSide?.let { side ->
      component.children(MORE_BUTTON).forEach { component.removeChild(it) }
      if (side != Side.LEFT)
        component
          .append(document.createElement(MORE_BUTTON))
          .setAttribute("side", side.name.lowercase())
    }
    if (layout.recent.isNotEmpty()) {
      val recent =
        component.children(RECENT).firstOrNull()
          ?: component.insertBefore(document.createElement(RECENT), layoutElement.nextSibling)
            as Element
      while (recent.hasChildNodes()) recent.removeChild(recent.firstChild)
      for (id in layout.recent) recent.append(document.createElement("value")).textContent = id
    }
    layout.ideate?.let { ideate ->
      val element =
        document.createElement("component").apply { setAttribute("name", IDEATE_LAYOUT) }
      // Replaced where it stands; a new one goes after the other components.
      document.documentElement.component(IDEATE_LAYOUT)?.let {
        document.documentElement.replaceChild(element, it)
      } ?: document.documentElement.append(element)
      val portrait = element.append(document.createElement("portrait"))
      ideate.portraitPage?.let { portrait.setAttribute("page", it.name.lowercase()) }
      val compact = element.append(document.createElement("compact"))
      ideate.compactWidth?.let { compact.setAttribute("width", "$it") }
      ideate.compactPage?.let { compact.setAttribute("page", it.name.lowercase()) }
    }
    write(workspaceFile, document)
  }

  /**
   * [window] as `WindowInfoImpl` writes it, defaults left out.
   *
   * shortcut: a floating window is written docked, as its bounds are a child element; write both
   * once Ideate shows floating windows (docs/deviations.md, D35).
   */
  private fun Document.windowInfo(window: ToolWindowDescriptor): Element =
    createElement("window_info").apply {
      val default = ToolWindowDescriptor(window.id)
      if (window.anchor != default.anchor) setAttribute("anchor", window.anchor.name.lowercase())
      if (window.contentUiType != default.contentUiType) setAttribute("content_ui", "combo")
      setAttribute("id", window.id)
      setAttribute("order", "${window.order}")
      if (!window.isShowStripeButton) setAttribute("show_stripe_button", "false")
      if (window.sideWeight != default.sideWeight)
        setAttribute("sideWeight", "${window.sideWeight}")
      if (window.isSplit) setAttribute("side_tool", "true")
      if (window.isVisible) setAttribute("visible", "true")
      if (window.weight != default.weight) setAttribute("weight", "${window.weight}")
    }

  /**
   * IntelliJ's named tool window layouts as JSON, from the newest `<product folder>/options/
   * window.layouts.xml`: `<component name="ToolWindowLayout"><![CDATA[{"layouts": {"Custom": {"v2":
   * [{"id": "Project", "order": 0, …}]}}}]]></component>`. Null when there is none or it can't be
   * read.
   */
  fun toolWindowLayouts(): String? = runCatching {
    productRoots
      .map { File(it, "options/window.layouts.xml") }
      .firstOrNull { it.isFile }
      ?.let { parse(it).documentElement.component("ToolWindowLayout")?.textContent }
  }
    .getOrNull()

  /**
   * JetBrains Client's trusted domains, from the newest `<product folder>/options/
   * trusted-domains.xml`: `<component name="trustedDomains"><option name="trustedDomains"><option
   * value="www.jetbrains.com" />…`. Empty when there is none or it can't be read.
   */
  fun trustedDomains(): List<String> = runCatching {
    val file =
      productRoots.map { File(it, "options/trusted-domains.xml") }.firstOrNull { it.isFile }
    val options = file?.let {
      parse(it).documentElement.component("trustedDomains")?.getElementsByTagName("option")
    }
    List(options?.length ?: 0) { (options!!.item(it) as Element).getAttribute("value") }
      .filter { it.isNotEmpty() }
  }
    .getOrDefault(emptyList())

  /**
   * IntelliJ's "Remember size for each tool window"
   * (`UISettings.rememberSizeForEachToolWindowNewUI`, `UISettingsState.kt:97`, default false), read
   * from `<root>/options/ui.lnf.xml`, where it is written only when on: `<component
   * name="UISettings"><option name="REMEMBER_SIZE_FOR_EACH_TOOL_WINDOW_NEW_UI" value="true"
   * /></component>`. Off, every window of a side takes the side's unified weight
   * (`ToolWindowManagerImpl.activateToolWindow`); on, each keeps its own. A missing file or option
   * is off.
   */
  fun rememberSizeForEachToolWindow(projectId: String): Boolean =
    optionIsTrue(projectId, "ui.lnf.xml", "UISettings", "REMEMBER_SIZE_FOR_EACH_TOOL_WINDOW_NEW_UI")

  /**
   * The options of the same component, by name, for [EditorTabsOptions]. The client's own values
   * count, not the backend's.
   */
  fun uiSettings(projectId: String): Map<String, String> =
    settingsComponent(projectId, "ui.lnf.xml", "UISettings")
      ?.children("option")
      .orEmpty()
      .associate { it.getAttribute("name") to it.getAttribute("value") }

  /** Show Tool Window Names and the bars' widths, from the same component. */
  fun stripeNames(projectId: String): StripeNames = StripeNames.of {
    optionValue(projectId, "ui.lnf.xml", "UISettings", it)
  }

  /**
   * IntelliJ's "Enable ligatures", read from the same folder: the editor's from
   * `options/editor-font.xml` (`AppEditorFontOptions`, component `DefaultFont`), the terminal's
   * from `options/terminal-font.xml` (`TerminalFontSettingsService`, `TerminalFontOptions`), each
   * `<option name="USE_LIGATURES" value="true" />` when on. They are separate, and a missing file
   * or option is off, IntelliJ's default (`FontPreferencesImpl`). Measured in JetBrains Client:
   * these client-side files decide, not the backend's (docs/plans/ligatures.md, row 169). The
   * console's (`AppConsoleFontOptions.java`, platform/editor-ui-ex, options/console-font.xml,
   * component `ConsoleFont`) is the editor's unless the file has `USE_EDITOR_FONT` = "false" (its
   * default is true, `ConsoleFontState.USE_EDITOR_FONT`), then its own `USE_LIGATURES`
   * (`AbstractColorsScheme.getConsoleFontPreferences`, lines 813-816).
   */
  fun ligatures(projectId: String): Ligatures {
    val editor = optionIsTrue(projectId, "editor-font.xml", "DefaultFont", "USE_LIGATURES")
    val terminal =
      optionIsTrue(projectId, "terminal-font.xml", "TerminalFontOptions", "USE_LIGATURES")
    val console =
      if (optionValue(projectId, "console-font.xml", "ConsoleFont", "USE_EDITOR_FONT") == "false") {
        optionIsTrue(projectId, "console-font.xml", "ConsoleFont", "USE_LIGATURES")
      } else {
        editor
      }
    return Ligatures(editor = editor, terminal = terminal, console = console)
  }

  /**
   * The editor's font size and line spacing from `options/editor-font.xml` (`AppEditorFontOptions`,
   * component `DefaultFont`): the size is `FONT_SIZE_2D` when it is not IntelliJ's default, else
   * `FONT_SIZE` (`AppFontOptions.copyState`, lines 74-75); the line spacing is `LINE_SPACING` (line
   * 80). A missing file, option or an unparsable value gives IntelliJ's default for that field:
   * `FontPreferences.java`:21 `DEFAULT_FONT_SIZE` and :23 `DEFAULT_LINE_SPACING`. A size chosen in
   * Ideate ([chosenSize], deviation D24) goes before the file's, here and where the console and the
   * terminal take the editor's font.
   */
  fun editorFont(projectId: String, chosenSize: Float? = null): EditorFont {
    val lineSpacing =
      optionValue(projectId, "editor-font.xml", "DefaultFont", "LINE_SPACING")?.toFloatOrNull()
        ?: 1.2f
    return EditorFont(
      size = chosenSize ?: fontSize(projectId, "editor-font.xml", "DefaultFont"),
      lineSpacing = lineSpacing,
      family = fontFamily(projectId, "editor-font.xml", "DefaultFont"),
    )
  }

  /** `FONT_FAMILY` of `options/[file]`'s `[component]`; null for JetBrains Mono, the default. */
  private fun fontFamily(projectId: String, file: String, component: String): String? =
    optionValue(projectId, file, component, "FONT_FAMILY")?.takeIf {
      it.isNotBlank() && it != EditorScheme.DEFAULT_FONT_FAMILY
    }

  /**
   * The size from `options/[file]`'s `[component]`: `FONT_SIZE_2D` when it is not IntelliJ's
   * default, else `FONT_SIZE`, else the default (`AppFontOptions.copyState`, lines 73-74;
   * `FontPreferences.java`:21).
   */
  private fun fontSize(projectId: String, file: String, component: String): Float =
    optionValue(projectId, file, component, "FONT_SIZE_2D")?.toFloatOrNull()?.takeIf {
      it != 13f
    } // The default 2D value loses to FONT_SIZE (AppFontOptions.java:74-75).
    ?: optionValue(projectId, file, component, "FONT_SIZE")?.toFloatOrNull() ?: 13f

  /**
   * Whether the caret blinks and how often, from "Caret blinking (ms)" (`options/editor.xml`,
   * component `EditorSettings`, `EditorSettingsExternalizable.java`:44, 80-81): `IS_CARET_BLINKING`
   * defaults to true, only "false" turns it off; `CARET_BLINKING_PERIOD` defaults to 500 and is
   * clamped to 10..1500 (`BLINKING_RANGE`, line 47, `UINumericRange.fit`). A missing file, option
   * or unparsable value means the default.
   */
  /**
   * IntelliJ's terminal options Ideate follows, from `options/terminal.xml`: `<component
   * name="TerminalOptionsProvider"> <option name="myCopyOnSelection" value="true" />`. Client-side
   * settings in JetBrains Client (`TerminalOptionsConfigurable` is in the frontend module). A
   * missing file or option is IntelliJ's default ([TerminalOptions]).
   */
  fun terminalOptions(projectId: String): TerminalOptions {
    fun option(name: String) =
      optionValue(projectId, "terminal.xml", "TerminalOptionsProvider", name)
    return TerminalOptions(
      copyOnSelection = option("myCopyOnSelection") == "true",
      mouseReporting = option("myReportMouse") != "false",
      audibleBell = option("mySoundBell") != "false",
    )
  }

  /**
   * What closing a tab with a running process does: `processCloseConfirmation` of `GeneralSettings`
   * in `options/ide.general.xml`, `ASK` by default.
   */
  fun processClose(projectId: String): ProcessClose {
    val saved =
      optionValue(projectId, "ide.general.xml", "GeneralSettings", "processCloseConfirmation")
    return ProcessClose.entries.firstOrNull { it.name == saved } ?: ProcessClose.ASK
  }

  /**
   * The frames' part of the Debug window, `debugger.layout.watches.defaultThreadsProportion` in the
   * app's `PropertyService` (`options/other.xml`); null when the divider was never moved.
   */
  fun debugFramesProportion(projectId: String): Float? =
    settingsComponent(projectId, "other.xml", "PropertyService")
      ?.properties()
      ?.get(DEBUG_FRAMES_PROPORTION)
      ?.toFloatOrNull()

  private fun debuggerDataViews(projectId: String) =
    settingsComponent(projectId, "debugger.xml", "XDebuggerSettings")
      ?.children("data-views")
      ?.firstOrNull()

  /** `XDebuggerDataViewSettings.isShowValuesInline` in `options/debugger.xml`; on by default. */
  fun showValuesInline(projectId: String): Boolean =
    debuggerDataViews(projectId)?.children("show-values-inline")?.firstOrNull()?.textContent !=
      "false"

  /** `XDebuggerDataViewSettings.isShowLibraryStackFrames` in `options/debugger.xml`. */
  fun showLibraryFrames(projectId: String): Boolean =
    debuggerDataViews(projectId)
      ?.children("option")
      ?.firstOrNull { it.getAttribute("name") == SHOW_LIBRARY_FRAMES }
      ?.getAttribute("value") == "true"

  /**
   * `DebuggerSettings.ENABLE_MEMORY_AGENT` in `options/debugger.xml`. A missing option is off, the
   * default of a release build; only IntelliJ's preview builds have it on.
   */
  fun memoryAgent(projectId: String): Boolean =
    optionIsTrue(projectId, "debugger.xml", "DebuggerSettings", "ENABLE_MEMORY_AGENT")

  /** `FindSettings.isScrollToResultsDuringTyping` in `options/find.xml`; on by default. */
  fun scrollToResults(projectId: String): Boolean =
    optionValue(projectId, "find.xml", "FindSettings", SCROLL_TO_RESULTS) != "false"

  fun caretBlinking(projectId: String): CaretBlinking {
    val blinking =
      optionValue(projectId, "editor.xml", "EditorSettings", "IS_CARET_BLINKING") != "false"
    val periodMillis =
      optionValue(projectId, "editor.xml", "EditorSettings", "CARET_BLINKING_PERIOD")
        ?.toLongOrNull()
        ?.coerceIn(10L, 1500L) ?: 500L
    return CaretBlinking(blinking = blinking, periodMillis = periodMillis)
  }

  /**
   * What editors show (`options/editor.xml`, component `EditorSettings`):
   * `EditorSettingsExternalizable.java`:53, 84, 86-89, 93, 99, 101, 102, 109-113, 116, 362 — line
   * numbers, gutter icons, the folding outline, indent guides and sticky lines all default to true,
   * only "false" turns either off; Smart Home defaults to true as well (line 99); the block caret
   * and the full line height caret default to false, only "true" turns them on (lines 101 and 102);
   * the whitespace marks default to off, only "true" turns them on (lines 109-113); the line
   * numeration defaults to ABSOLUTE, a name the enum does not know included (lines 53, 86, 362).
   * Dragging selected text (`IS_DND_ENABLED`, line 122) defaults to true. `STICKY_LINES_LIMIT`
   * (line 94) defaults to 5 and is not clamped (`StickyLinesManager.kt`:65 reads
   * `editor.settings.stickyLinesLimit`).
   */
  fun editorShown(projectId: String): EditorShown =
    EditorShown(
      lineNumbers =
        optionValue(projectId, "editor.xml", "EditorSettings", LINE_NUMBERS_SHOWN) != "false",
      indentGuides =
        optionValue(projectId, "editor.xml", "EditorSettings", INDENT_GUIDES_SHOWN) != "false",
      stickyLines =
        optionValue(projectId, "editor.xml", "EditorSettings", "SHOW_STICKY_LINES") != "false",
      stickyLinesLimit =
        optionValue(projectId, "editor.xml", "EditorSettings", "STICKY_LINES_LIMIT")?.toIntOrNull()
          ?: 5,
      blockCaret =
        optionValue(projectId, "editor.xml", "EditorSettings", "IS_BLOCK_CURSOR") == "true",
      foldingOutline =
        optionValue(
          projectId,
          "editor.xml",
          "EditorSettings",
          "IS_FOLDING_OUTLINE_SHOWN",
        ) != "false",
      foldingOutlineOnlyOnHover =
        optionValue(
          projectId,
          "editor.xml",
          "EditorSettings",
          "IS_FOLDING_OUTLINE_SHOWN_ONLY_ON_HOVER",
        ) != "false",
      gutterIcons =
        optionValue(
          projectId,
          "editor.xml",
          "EditorSettings",
          "ARE_GUTTER_ICONS_SHOWN",
        ) != "false",
      fullLineHeightCaret =
        optionValue(
          projectId,
          "editor.xml",
          "EditorSettings",
          "IS_FULL_LINE_HEIGHT_CURSOR",
        ) == "true",
      smartHome = optionValue(projectId, "editor.xml", "EditorSettings", "SMART_HOME") != "false",
      camelWords =
        optionValue(projectId, "editor.xml", "EditorSettings", "IS_CAMEL_WORDS") == "true",
      lineNumeration =
        LineNumeration.entries.firstOrNull {
          it.name == optionValue(projectId, "editor.xml", "EditorSettings", "LINE_NUMERATION")
        } ?: LineNumeration.ABSOLUTE,
      breakpointsOverLineNumbers =
        optionValue(projectId, "ui.lnf.xml", "UISettings", BREAKPOINTS_OVER_NUMBERS) != "false",
      softWraps = softWraps(projectId),
      dragAndDrop =
        optionValue(projectId, "editor.xml", "EditorSettings", "IS_DND_ENABLED") != "false",
      spaceAtBottom =
        optionValue(projectId, "editor.xml", "EditorSettings", "ADDITIONAL_PAGE_AT_BOTTOM") ==
          "true",
      whitespaces =
        Whitespaces(
          shown =
            optionValue(projectId, "editor.xml", "EditorSettings", "IS_WHITESPACES_SHOWN") ==
              "true",
          leading =
            optionValue(
              projectId,
              "editor.xml",
              "EditorSettings",
              "IS_LEADING_WHITESPACES_SHOWN",
            ) != "false",
          inner =
            optionValue(
              projectId,
              "editor.xml",
              "EditorSettings",
              "IS_INNER_WHITESPACES_SHOWN",
            ) != "false",
          trailing =
            optionValue(
              projectId,
              "editor.xml",
              "EditorSettings",
              "IS_TRAILING_WHITESPACES_SHOWN",
            ) != "false",
          selection =
            optionValue(
              projectId,
              "editor.xml",
              "EditorSettings",
              "IS_SELECTION_WHITESPACES_SHOWN",
            ) != "false",
        ),
    )

  /**
   * The UI font size from "Use custom font" (`options/other.xml`, component
   * `NotRoamableUiSettings`, `NotRoamableUiSettings.kt`:21-30; options lines 150-175): `fontSize`
   * when `overrideLafFonts` is "true" and the size is above 0 (lines 88-90), else the default 13 on
   * macOS. `fontScale` (`UISettings.restoreFontSize`) is not applied, as for the editor.
   */
  fun uiFontSize(projectId: String): Float {
    val override = optionIsTrue(projectId, "other.xml", "NotRoamableUiSettings", "overrideLafFonts")
    if (!override) return 13f
    return optionValue(projectId, "other.xml", "NotRoamableUiSettings", "fontSize")
      ?.toFloatOrNull()
      ?.takeIf {
        it > 0f
      } // 0 or less means "not set" (lines 88-90).
    ?: 13f
  }

  /**
   * The line-number size delta: the `editor.gutter.linenumber.font.size.delta` entry of
   * `options/advancedSettings.xml`'s `settings` map (component `AdvancedSettings`,
   * `AdvancedSettingsImpl.kt`:297-304), whose default is -1 (intellij.platform.ide.impl.xml:1558).
   * IntelliJ writes only settings that differ from their default, so a missing file, entry, or a
   * value that is not a whole number gives -1.
   */
  fun lineNumberFontSizeDelta(projectId: String): Int =
    advancedSetting(projectId, "editor.gutter.linenumber.font.size.delta")?.toIntOrNull() ?: -1

  /** The two advanced settings for editor splits, from the same map as the line-number size. */
  fun splitSettings(projectId: String) =
    SplitSettings(
      equalizes = advancedSetting(projectId, "editor.normalize.splits") == "true",
      prefersOpenTab = advancedSetting(projectId, "editor.open.inactive.splitter") != "false",
    )

  /**
   * "Always show tool window header icons", from the same map
   * (`InternalDecoratorImpl.updateActiveAndHoverState`).
   */
  fun alwaysShowsHeaderIcons(projectId: String): Boolean =
    advancedSetting(projectId, "ide.always.show.tool.window.header.icons") == "true"

  /** Null when the setting has its default. */
  private fun advancedSetting(projectId: String, key: String): String? {
    val settings = File(rootFor(projectId), "options/advancedSettings.xml")
    if (!settings.isFile) return null
    return parse(settings)
      .documentElement
      .component("AdvancedSettings")
      ?.children("option")
      ?.firstOrNull { it.getAttribute("name") == "settings" }
      ?.children("map")
      ?.firstOrNull()
      ?.children("entry")
      ?.firstOrNull { it.getAttribute("key") == key }
      ?.getAttribute("value")
  }

  /**
   * The console's font size and line spacing (`AbstractColorsScheme.getConsoleFontPreferences`,
   * lines 813-816): the editor's whole font unless `console-font.xml` (`ConsoleFont`) has
   * `USE_EDITOR_FONT` = "false", then the console file's own font with the shared size rule and
   * `LINE_SPACING`, missing → 1.2 (`FontPreferences.DEFAULT_LINE_SPACING`,
   * FontPreferences.java:23).
   */
  fun consoleFont(projectId: String, chosenSize: Float? = null): EditorFont {
    if (optionValue(projectId, "console-font.xml", "ConsoleFont", "USE_EDITOR_FONT") == "false") {
      return EditorFont(
        size = fontSize(projectId, "console-font.xml", "ConsoleFont"),
        lineSpacing =
          optionValue(projectId, "console-font.xml", "ConsoleFont", "LINE_SPACING")?.toFloatOrNull()
            ?: 1.2f,
        family = fontFamily(projectId, "console-font.xml", "ConsoleFont"),
      )
    }
    return editorFont(projectId, chosenSize)
  }

  /**
   * The terminal's font size and line spacing (`plugins/terminal`,
   * `TerminalFontSettingsService.kt`): from `options/terminal-font.xml` (component
   * `TerminalFontOptions`, line 35; the editor's base class, line 31) when the file is there, with
   * the shared size rule and `LINE_SPACING` defaulting to 1.0 (`TerminalFontSettingsState()`, lines
   * 314-318; `DEFAULT_TERMINAL_LINE_SPACING`, line 327). With no file the terminal takes the
   * console's font (`noStateLoaded`, lines 96-106): the editor's unless `console-font.xml`
   * (`ConsoleFont`) has `USE_EDITOR_FONT` = "false", then the console file's; and when that line
   * spacing is the default 1.2 (lines 101-104) the terminal uses 1.0.
   */
  fun terminalFont(projectId: String, chosenSize: Float? = null): EditorFont {
    if (File(rootFor(projectId), "options/terminal-font.xml").isFile) {
      return EditorFont(
        size = fontSize(projectId, "terminal-font.xml", "TerminalFontOptions"),
        lineSpacing =
          optionValue(projectId, "terminal-font.xml", "TerminalFontOptions", "LINE_SPACING")
            ?.toFloatOrNull() ?: 1.0f,
        // The column spacing widens every character cell
        // (TerminalUiUtils.kt:501, 533-538); default 1.0
        // (TerminalFontSettingsService.kt:323, 328).
        columnSpacing =
          optionValue(projectId, "terminal-font.xml", "TerminalFontOptions", "COLUMN_SPACING")
            ?.toFloatOrNull() ?: 1.0f,
        family = fontFamily(projectId, "terminal-font.xml", "TerminalFontOptions"),
      )
    }
    // NoStateLoaded: the console's font, and its line spacing unless it is the default 1.2.
    val console = consoleFont(projectId, chosenSize)
    return EditorFont(
      size = console.size,
      lineSpacing =
        console.lineSpacing.takeIf {
          it != 1.2f
        } ?: 1.0f,
      family = console.family,
    )
  }

  /**
   * `USE_SOFT_WRAPS` lists the places, e.g. `MAIN_EDITOR;CONSOLE`; missing means the main editor.
   */
  private fun softWraps(projectId: String): SoftWrapSettings {
    fun option(name: String) = optionValue(projectId, "editor.xml", "EditorSettings", name)
    val places = option("USE_SOFT_WRAPS")
    fun isOn(place: String) = places.orEmpty().split(';').any { it.trim() == place }
    return SoftWrapSettings(
      masks =
        if (places == null || isOn("MAIN_EDITOR"))
          option("SOFT_WRAP_FILE_MASKS") ?: SoftWrapSettings.DEFAULT_MASKS
        else null,
      indent =
        if (option("USE_CUSTOM_SOFT_WRAP_INDENT") == "false") null
        else option("CUSTOM_SOFT_WRAP_INDENT")?.toIntOrNull() ?: 0,
      consoles = isOn("CONSOLE"),
      previews = isOn("PREVIEW"),
    )
  }

  /**
   * The `value` of the first `<option name=[option]>` under `<root>/options/[file]`'s `<component
   * name=[component]>`; null when the file, the component or the option is missing.
   */
  private fun optionValue(
    projectId: String,
    file: String,
    component: String,
    option: String,
  ): String? =
    settingsComponent(projectId, file, component)
      ?.children("option")
      ?.firstOrNull { it.getAttribute("name") == option }
      ?.getAttribute("value")

  /** `<root>/options/[file]`'s `<component name=[component]>`. */
  private fun settingsComponent(projectId: String, file: String, component: String): Element? {
    val settings = File(rootFor(projectId), "options/$file")
    if (!settings.isFile) return null
    return parse(settings).documentElement.component(component)
  }

  /**
   * `<root>/options/[file]`'s `<component name=[component]>` has `<option name=[option]
   * value="true">`.
   */
  private fun optionIsTrue(
    projectId: String,
    file: String,
    component: String,
    option: String,
  ): Boolean = optionValue(projectId, file, component, option) == "true"

  private fun rootFor(projectId: String): File {
    val hash = sha1(projectId)
    return productRoots.firstOrNull { File(it, "projects/$hash").isDirectory }
      ?: productRoots.firstOrNull { File(it, "projects").isDirectory }
      ?: ownRoot
  }

  /**
   * The project's id in `.idea/workspace.xml`; [create] writes it when there is none. Null with
   * [create] too when that file can't be read: the id may be in it.
   */
  private fun workspaceId(root: File, projectId: String, create: Boolean): String? {
    val file = File(root, "projects/${sha1(projectId)}/.idea/workspace.xml")
    val document = if (file.isFile) parse(file) else newDocument()
    document.documentElement
      .component(PROJECT_ID)
      ?.getAttribute("id")
      ?.takeIf { it.isNotEmpty() }
      ?.let {
        return it
      }
    if (!create || file in unreadable) return null
    val id = "3" + String(CharArray(26) { ID_ALPHABET[random.nextInt(ID_ALPHABET.length)] })
    document.documentElement.append(document.createElement("component")).apply {
      setAttribute("name", PROJECT_ID)
      setAttribute("id", id)
    }
    write(file, document)
    return id
  }

  private fun workspaceFile(root: File, id: String) = File(root, "workspace/$id.xml")

  private fun readTab(file: Element): WorkspaceTab? {
    val entry = file.children("entry").firstOrNull() ?: return null
    val url = entry.getAttribute("file")
    if (url.startsWith(TOOL_WINDOW_TAB_PREFIX)) return readTerminal(file, entry, url)
    if (!url.startsWith(URL_PREFIX)) return null
    val state = selectedProvider(entry)?.let { textState(it, create = false) }
    val caret = state?.children("caret")?.firstOrNull()
    return WorkspaceTab(
      url.removePrefix(URL_PREFIX),
      current = file.getAttribute("current-in-tab") == "true",
      caret =
        caret?.let {
          WorkspaceCaret(
            TextPosition(it.int("line"), it.int("column")),
            TextPosition(it.int("selection-start-line"), it.int("selection-start-column")),
            TextPosition(it.int("selection-end-line"), it.int("selection-end-column")),
          )
        },
      pinned = file.getAttribute("pinned") == "true",
      preview = entry.getAttribute("preview") == "true",
      relativeCaretPosition = state?.getAttribute("relative-caret-position")?.toIntOrNull(),
      url = entry.getAttribute(URL_ATTRIBUTE).ifEmpty { null },
      previewLayout = readPreviewLayout(entry),
    )
  }

  /**
   * `TextEditorWithPreviewProvider.readState`, and what IntelliJ has no place for: the narrow
   * window's layout, e.g. `ideate-preview="EDITOR_AND_PREVIEW PREVIEW true"`.
   */
  private fun readPreviewLayout(entry: Element): TabPreview? {
    val own = entry.getAttribute(PREVIEW_ATTRIBUTE).split(' ')
    fun layout(name: String?) = PreviewLayout.entries.firstOrNull { it.name == name }
    val state = selectedProvider(entry)?.takeIf(::isSplitEditor)?.children("state")?.firstOrNull()
    val wide =
      layout(state?.getAttribute(SPLIT_LAYOUT)?.removePrefix("SHOW_")) ?: layout(own.first())
    return TabPreview(
      wide ?: return null,
      layout(own.getOrNull(1)) ?: TabPreview().narrow,
      (state?.getAttribute(VERTICAL_SPLIT) ?: own.getOrNull(2)).toBoolean(),
    )
  }

  /**
   * A terminal's editor tab, as `ToolWindowEditorTabFileEditorProvider` keeps it: the state holds
   * the terminal, and the URL is `tool-window-editor-tab://` and
   * [PersistentToolWindowEditorTabPath]. Null for another tool window's tab, which Ideate can't
   * show.
   */
  private fun readTerminal(file: Element, entry: Element, url: String): WorkspaceTab? {
    val path =
      PersistentToolWindowEditorTabPath.parse(url.removePrefix(TOOL_WINDOW_TAB_PREFIX))
        ?: return null
    if (path.toolWindowId != TERMINAL_WINDOW) return null
    val tab =
      entry
        .children("provider")
        .firstOrNull { it.getAttribute("editor-type-id") == TOOL_WINDOW_TAB_EDITOR }
        ?.children("state")
        ?.firstOrNull()
        ?.children(PERSISTED_TAB)
        ?.singleOrNull() ?: return null
    return WorkspaceTab(
      terminalEditorPath(path.persistenceId),
      current = file.getAttribute("current-in-tab") == "true",
      pinned = file.getAttribute("pinned") == "true",
      terminal = WorkspaceTerminal(path.name, readPersistedTab(tab)),
    )
  }

  /**
   * The `<file>` [readTerminal] reads, as `writeFileEntry` writes it: [stored] with the terminal
   * put in, e.g. its icon kept; a new one when there is none.
   */
  private fun terminalFile(
    document: Document,
    stored: Element?,
    locationHash: String,
    tab: WorkspaceTab,
    terminal: WorkspaceTerminal,
  ): Element {
    val id = checkNotNull(terminalIdOf(tab.path)) { "Not a terminal's editor tab: ${tab.path}" }
    val file = stored ?: newTerminalFile(document)
    file.setPinned(tab)
    if (tab.current) file.setAttribute("current-in-tab", "true")
    else file.removeAttribute("current-in-tab")
    val entry = file.children("entry").first()
    val before =
      PersistentToolWindowEditorTabPath.parse(
        entry.getAttribute("file").removePrefix(TOOL_WINDOW_TAB_PREFIX),
      )
    val path =
      PersistentToolWindowEditorTabPath(
        locationHash,
        TERMINAL_WINDOW,
        id,
        terminal.title,
        before?.icon.orEmpty(),
      )
    entry.setAttribute("file", TOOL_WINDOW_TAB_PREFIX + path)
    val provider =
      entry.children("provider").first {
        it.getAttribute("editor-type-id") == TOOL_WINDOW_TAB_EDITOR
      }
    val state = checkNotNull(provider.stateChild("state", create = true))
    val record = state.children(PERSISTED_TAB).firstOrNull()
    record?.let(state::removeChild)
    writePersistedTab(state, terminal.tab, record)
    putTitle(file, terminal.title)
    return file
  }

  private fun newTerminalFile(document: Document): Element {
    val file = document.createElement("file")
    file.setAttribute("excluded-from-tab-limit", "true")
    file.append(document.createElement("entry")).append(document.createElement("provider")).apply {
      setAttribute("selected", "true")
      setAttribute("editor-type-id", TOOL_WINDOW_TAB_EDITOR)
    }
    return file
  }

  /** Puts [title] into [file]'s `FileEntryTab`, whose colour and icon stay. */
  private fun putTitle(file: Element, title: String) {
    val tab = checkNotNull(file.stateChild("tab", create = true))
    val details = runCatching {
      Json.parseToJsonElement(tab.textContent).jsonObject
    }
      .getOrNull()
      .orEmpty()
    val value = JsonPrimitive(title)
    if (details["tabTitle"] == value) return
    while (tab.hasChildNodes()) tab.removeChild(tab.firstChild)
    tab.append(
      file.ownerDocument.createCDATASection("${JsonObject(details + ("tabTitle" to value))}"),
    )
  }

  /**
   * JetBrains Client's `Project.getLocationHash` for [projectId]'s folder (`ProjectStoreImpl`),
   * e.g. `5c1f0a7b`: it drops a restored editor tab of another project.
   */
  private fun locationHash(root: File, projectId: String) =
    Integer.toHexString(
      File(root, "projects/${sha1(projectId)}").absoluteFile.invariantSeparatorsPath.hashCode(),
    )

  private fun Element.setPinned(tab: WorkspaceTab) {
    if (tab.pinned) setAttribute("pinned", "true") else removeAttribute("pinned")
  }

  /** [stored] with [tab]'s flags and caret put in; a new `<file>` when there is none. */
  private fun updated(document: Document, stored: Element?, tab: WorkspaceTab): Element {
    val file = stored ?: newFile(document, tab)
    file.setPinned(tab)
    if (tab.current) file.setAttribute("current-in-tab", "true")
    else file.removeAttribute("current-in-tab")
    val entry = file.children("entry").first()
    // HistoryEntry.writeExternal; a kept tab must not come back as a preview.
    if (tab.preview) entry.setAttribute("preview", "true") else entry.removeAttribute("preview")
    tab.url?.let { entry.setAttribute(URL_ATTRIBUTE, it) }
    val provider = selectedProvider(entry)
    if (
      provider?.getAttribute("editor-type-id") == TEXT_EDITOR &&
        PreviewKind.of(tab.path) == PreviewKind.MARKDOWN &&
        (tab.caret != null || tab.previewLayout != null)
    )
      toMarkdownEditor(provider)
    tab.previewLayout?.let { preview ->
      val (wide, narrow, isStacked) = preview
      val split = provider?.takeIf(::isSplitEditor)
      split?.stateChild("state", create = true)?.apply {
        setAttribute(SPLIT_LAYOUT, "SHOW_$wide")
        setAttribute(VERTICAL_SPLIT, "$isStacked")
      }
      if (split != null && narrow == TabPreview().narrow) entry.removeAttribute(PREVIEW_ATTRIBUTE)
      else entry.setAttribute(PREVIEW_ATTRIBUTE, "$wide $narrow $isStacked")
    }
    val caret = tab.caret
    val state = if (caret == null) null else provider?.let { textState(it, create = true) }
    if (state != null && caret != null) {
      tab.relativeCaretPosition?.let { state.putInt("relative-caret-position", it) }
      val element =
        state.children("caret").firstOrNull() ?: state.append(document.createElement("caret"))
      // IntelliJ leaves out an attribute that is 0.
      element.putInt("line", caret.position.line)
      element.putInt("column", caret.position.column)
      element.putInt("selection-start-line", caret.selectionStart.line)
      element.putInt("selection-start-column", caret.selectionStart.column)
      element.putInt("selection-end-line", caret.selectionEnd.line)
      element.putInt("selection-end-column", caret.selectionEnd.column)
    }
    return file
  }

  private fun newFile(document: Document, tab: WorkspaceTab): Element {
    val file = document.createElement("file")
    val entry = file.append(document.createElement("entry"))
    entry.setAttribute("file", URL_PREFIX + tab.path)
    entry.append(document.createElement("provider")).apply {
      setAttribute("editor-type-id", TEXT_EDITOR)
      setAttribute("selected", "true")
    }
    val title = buildJsonObject { put("tabTitle", tab.path.substringAfterLast('/')) }
    file.append(document.createElement("tab")).append(document.createCDATASection("$title"))
    return file
  }

  private fun selectedProvider(entry: Element): Element? =
    entry.children("provider").let { providers ->
      providers.firstOrNull { it.getAttribute("selected") == "true" } ?: providers.firstOrNull()
    }

  /** `createSplitEditorProviderTypeId`: the text beside its preview. */
  private fun isSplitEditor(provider: Element) =
    provider.getAttribute("editor-type-id").startsWith("split-provider[$TEXT_EDITOR;")

  /** IntelliJ opens Markdown in this editor; the text's state becomes the first editor's. */
  private fun toMarkdownEditor(provider: Element) {
    provider.setAttribute("editor-type-id", MARKDOWN_EDITOR)
    val text = provider.children("state").firstOrNull()
    if (text != null) provider.removeChild(text)
    val first = checkNotNull(textState(provider, create = true))
    for (child in text?.children("caret").orEmpty()) first.append(child)
    text
      ?.getAttribute("relative-caret-position")
      ?.ifEmpty { null }
      ?.let {
        first.setAttribute("relative-caret-position", it)
      }
  }

  private fun Element.stateChild(name: String, create: Boolean): Element? =
    children(name).firstOrNull() ?: if (create) append(ownerDocument.createElement(name)) else null

  /**
   * The text editor's state in [provider], of its own or as the first of a split editor's; null for
   * another editor, and for a state that isn't there without [create].
   */
  private fun textState(provider: Element, create: Boolean): Element? =
    when {
      provider.getAttribute("editor-type-id") == TEXT_EDITOR -> provider.stateChild("state", create)
      isSplitEditor(provider) ->
        provider.stateChild("state", create)?.stateChild("first_editor", create)
      else -> null
    }

  /**
   * Parses a workspace file into a DOM that still knows its attributes' source order (issue 363). A
   * SAX parse feeds the elements in the file's order, which [DomBuilder] copies into each element's
   * [ATTRIBUTE_ORDER] user data for [writeXml] to follow. The JDK's DOM builder feeds them the same
   * way, but its `NamedNodeMap` then iterates them alphabetically, so everything written from the
   * DOM came out with sorted attributes. Whitespace-only text between elements is dropped, and
   * CDATA sections are kept through the `LexicalHandler`.
   *
   * A file that can't be read is like an empty one, but [write] leaves it as it is; an empty one is
   * written anew (`FileBasedStorage.loadLocalData` and `processReadException`).
   */
  private fun parse(file: File): Document {
    val document =
      try {
        if (file.length() == 0L) newDocument() else parseText(file)
      } catch (failure: SAXException) {
        return unreadable(file, failure)
      } catch (failure: IOException) {
        return unreadable(file, failure)
      }
    unreadable -= file
    return document
  }

  private fun unreadable(file: File, failure: Exception): Document {
    if (unreadable.add(file)) println("Can't read ${file.name}, so it isn't saved: $failure")
    return newDocument()
  }

  private fun parseText(file: File): Document {
    val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
    val handler = DomBuilder(document)
    // The parser only calls the LexicalHandler methods when it is told to (CDATA, comments).
    SAXParserFactory.newInstance()
      .newSAXParser()
      .apply { setProperty("http://xml.org/sax/properties/lexical-handler", handler) }
      .parse(file, handler)
    return document
  }

  /** `cloneNode` leaves the user data out. */
  private object KeptByCopies : UserDataHandler {
    override fun handle(operation: Short, key: String, data: Any?, source: Node, copy: Node?) {
      copy?.setUserData(key, data, this)
    }
  }

  /** Builds the DOM from the file's SAX events, in the file's order; see [parse]. */
  private class DomBuilder(private val document: Document) : DefaultHandler(), LexicalHandler {
    private val open = mutableListOf<Element>()
    private var cdata: CDATASection? = null

    override fun startElement(
      uri: String,
      localName: String,
      qName: String,
      attributes: Attributes,
    ) {
      dropBlankText()
      val element = document.createElement(qName)
      val names = mutableListOf<String>()
      for (index in 0 until attributes.length) {
        val name = attributes.getQName(index)
        element.setAttribute(name, attributes.getValue(index))
        names += name
      }
      element.setUserData(ATTRIBUTE_ORDER, names, KeptByCopies)
      val parent: Node = open.lastOrNull() ?: document
      parent.appendChild(element)
      open += element
    }

    override fun endElement(uri: String, localName: String, qName: String) {
      dropBlankText()
      open.removeAt(open.lastIndex)
    }

    /**
     * The parser hands one text over in pieces, split at entity references (`x &lt; &gt; y` comes
     * as `x `, `<`, ` `, `>`, ` y`) and at its buffer's end, so the pieces are joined into one
     * node; a blank piece on its own is real text then, and only a whole blank run is dropped
     * ([dropBlankText]).
     */
    override fun characters(ch: CharArray, start: Int, length: Int) {
      // A document node takes no text: whitespace around the root element is not content.
      val parent = open.lastOrNull() ?: return
      val text = String(ch, start, length)
      val section = cdata
      val last = parent.lastChild
      when {
        section != null -> section.appendData(text)
        last is Text && last !is CDATASection -> last.appendData(text)
        else -> parent.appendChild(document.createTextNode(text))
      }
    }

    override fun startCDATA() {
      cdata = document.createCDATASection("").also { current().appendChild(it) }
    }

    override fun endCDATA() {
      cdata = null
    }

    /**
     * Removes the whitespace-only text that stood between two tags, e.g. the line break and indent.
     */
    private fun dropBlankText() {
      val last = current().lastChild
      if (last is Text && last !is CDATASection && last.data.isBlank()) current().removeChild(last)
    }

    override fun comment(ch: CharArray, start: Int, length: Int) {
      dropBlankText()
      current().appendChild(document.createComment(String(ch, start, length)))
    }

    // A document type, entity declarations and ignorable whitespace never stand in these files.
    override fun startDTD(name: String, publicId: String, systemId: String) = Unit

    override fun endDTD() = Unit

    override fun startEntity(name: String) = Unit

    override fun endEntity(name: String) = Unit

    private fun current(): Node = open.lastOrNull() ?: document
  }

  private fun newDocument(): Document =
    DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument().also {
      it.appendChild(it.createElement("project")).let { project ->
        (project as Element).setAttribute("version", "4")
      }
    }

  /**
   * Writes a temporary file beside [file] and moves it over, so a reader never sees half of it. The
   * formatting is IntelliJ's (issue 363): [writeXml], not the JDK transformer whose output sorted
   * the attributes and ended the file with a newline.
   */
  private fun write(file: File, document: Document) {
    if (file in unreadable && file.isFile) return
    file.parentFile.mkdirs()
    val temporary = File(file.parentFile, "${file.name}.tmp")
    temporary.outputStream().bufferedWriter(Charsets.UTF_8).use { writer ->
      writeXml(document.documentElement, writer, 0)
    }
    Files.move(
      temporary.toPath(),
      file.toPath(),
      StandardCopyOption.ATOMIC_MOVE,
      StandardCopyOption.REPLACE_EXISTING,
    )
  }

  private fun Element.children(name: String): List<Element> =
    List(childNodes.length) { childNodes.item(it) }
      .filterIsInstance<Element>()
      .filter { it.tagName == name }

  private fun Element.component(name: String) =
    children("component").firstOrNull { it.getAttribute("name") == name }

  private fun <T : Node> Node.append(child: T): T = appendChild(child) as T

  /** `left`, `right` or `bottom` as a [Side]; anything else is null. */
  private fun Element.side(name: String) =
    Side.entries.firstOrNull { it.name.lowercase() == getAttribute(name) }

  private fun Element.int(name: String) = getAttribute(name).toIntOrNull() ?: 0

  private fun Element.putInt(name: String, value: Int) =
    if (value == 0) removeAttribute(name) else setAttribute(name, "$value")

  private companion object {
    const val EDITOR_MANAGER = "FileEditorManager"
    const val DOCK_MANAGER = "DockManager"
    const val FILE_EDITORS = "file-editors"
    const val WINDOW_PLACES = "WindowStateProjectService"
    const val DOCK_WINDOW = "dock-window-"
    const val PROBLEMS_STATE = "ProblemsViewState"
    const val STRUCTURE_STATE = "StructureViewState"
    const val SELECTED_TAB = "selectedTab"
    const val HIDE_BY_SEVERITY = "hideBySeverity"
    const val SORT_BY_SEVERITY = "sortBySeverity"
    const val SORT_BY_NAME = "sortByName"
    const val GROUP_BY_TOOL_ID = "groupByToolId"
    const val SHOW_PREVIEW = "showPreview"
    const val PROJECT_ID = "ProjectId"
    const val DEBUGGER_HISTORY = "debuggerHistoryManager"
    const val FIND_RECENTS = "FindInProjectRecents"
    const val DIRECTORIES = "dirStrings"
    const val DIRECTORY = "dir"
    const val SEARCHES = "findStrings"
    const val SEARCH = "find"
    const val REPLACEMENTS = "replaceStrings"
    const val REPLACEMENT = "replace"

    /** `FindInProjectSettingsBase.MAX_RECENT_SIZE`. */
    const val MAX_FIND_RECENTS = 300
    const val EXPRESSIONS = "expressions"
    const val EXPRESSION = "expression"
    const val DEBUGGER_MANAGER = "XDebuggerManager"
    const val WATCHES = "watches-manager"
    const val CONFIGURATION = "configuration"
    const val WATCH = "watch"
    const val INLINE_WATCH = "inline-watch"
    const val PIN_TO_TOP = "pin-to-top-manager"
    const val PINNED_MEMBERS = "pinned-members"
    const val PINNED_MEMBER = "PinnedItemInfo"

    /** The advanced setting `debugger.max.recent.expressions`' default. */
    const val MAX_RECENT_EXPRESSIONS = 50
    const val MAX_EXPRESSION_LENGTH = 100_000

    /** The characters XML 1.0 can't hold: a file with one can't be read again. */
    val NOT_IN_XML =
      Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\uD800-\\uDFFF\\uFFFE\\uFFFF]")
    const val TERMINAL_TABS = "TerminalTabsStorage"
    const val TABS = "tabs"
    const val PERSISTED_TAB = "TerminalSessionPersistedTab"
    const val PROPERTIES = "PropertiesComponent"
    const val KEY_TO_STRING = "keyToString"

    /** As `PropertiesComponentImpl` writes its JSON: two-space indents. */
    @OptIn(ExperimentalSerializationApi::class)
    val propertiesFormat = Json {
      prettyPrint = true
      prettyPrintIndent = "  "
    }
    const val WINDOW_MANAGER = "ToolWindowManager"

    const val LAYOUT = "layoutV2"
    const val RECENT = "recentWindows"
    const val MORE_BUTTON = "moreButton"
    const val IDEATE_LAYOUT = "IdeateToolWindowLayout"
    const val TEXT_EDITOR = "text-editor"
    const val MARKDOWN_EDITOR = "split-provider[text-editor;markdown-preview-editor]"
    const val URL_PREFIX = "cwm://"
    const val TOOL_WINDOW_TAB_PREFIX = "tool-window-editor-tab://"
    const val TOOL_WINDOW_TAB_EDITOR = "ToolWindowEditorTabFileEditor"
    const val TERMINAL_WINDOW = "Terminal"
    const val URL_ATTRIBUTE = "ideate-url"
    const val CURRENT_ATTRIBUTE = "ideate-current"
    const val PREVIEW_ATTRIBUTE = "ideate-preview"
    const val SPLIT_LAYOUT = "split_layout"
    const val VERTICAL_SPLIT = "is_vertical_split"
    const val ID_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    val random = SecureRandom()

    fun sha1(text: String) =
      MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") {
        "%02x".format(it)
      }
  }
}

/** [offset] of [text] as a line and column; a tab counts as one column. */
fun positionOf(text: String, offset: Int): TextPosition {
  val clamped = offset.coerceIn(0, text.length)
  val lineStart = text.lastIndexOf('\n', clamped - 1) + 1
  var line = 0
  var lineBreak = text.indexOf('\n')
  while (lineBreak in 0 until clamped) {
    line++
    lineBreak = text.indexOf('\n', lineBreak + 1)
  }
  return TextPosition(line, clamped - lineStart)
}

/** The offset of [position] in [text]; a position past the end of its line or text is clamped. */
fun offsetOf(text: String, position: TextPosition): Int {
  var lineStart = 0
  repeat(position.line) {
    val newline = text.indexOf('\n', lineStart)
    if (newline < 0) return text.length
    lineStart = newline + 1
  }
  val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
  return minOf(lineStart + position.column, lineEnd)
}

/**
 * IntelliJ's "Enable ligatures" for the editor, the terminal and consoles; all off by default, a
 * console following the editor's unless it has its own font.
 */
data class Ligatures(
  val editor: Boolean = false,
  val terminal: Boolean = false,
  val console: Boolean = editor,
)

/**
 * The editor's font size and line spacing; the defaults are IntelliJ's, from
 * `FontPreferences.java`:21 `DEFAULT_FONT_SIZE` (13 on macOS with JetBrains Mono) and :23
 * `DEFAULT_LINE_SPACING`. [columnSpacing] is used by the terminal only.
 */
data class EditorFont(
  val size: Float = 13f,
  val lineSpacing: Float = 1.2f,
  val columnSpacing: Float = 1f,
  /** The chosen family, e.g. "Menlo"; null is the bundled JetBrains Mono. */
  val family: String? = null,
  /** The family's own measures, known once it is found on this computer. */
  val shape: FontShape = FontShape.JETBRAINS_MONO,
)

/** What Java's `LineMetrics` reports for a font of size 1, all measured from the baseline. */
data class FontShape(
  val ascent: Float,
  val descent: Float,
  val leading: Float,
  /** Under the baseline. */
  val underlineOffset: Float,
  val underlineThickness: Float,
  /** Above the baseline. */
  val strikeoutOffset: Float,
  val strikeoutThickness: Float,
) {
  val height
    get() = ascent + descent + leading

  companion object {
    /**
     * The bundled font's tables, of 1000 units per em: `hhea` ascent 1020, descent 300; `post`
     * underlinePosition -155, underlineThickness 50; `OS/2` yStrikeoutPosition 320,
     * yStrikeoutSize 50.
     */
    val JETBRAINS_MONO =
      FontShape(
        ascent = 1.02f,
        descent = 0.30f,
        leading = 0f,
        underlineOffset = 0.155f,
        underlineThickness = 0.05f,
        strikeoutOffset = 0.32f,
        strikeoutThickness = 0.05f,
      )
  }
}

/**
 * The caret's blinking: whether it blinks and every how many milliseconds; the defaults are
 * IntelliJ's (`EditorSettingsExternalizable.java`:80-81, `BLINKING_RANGE` at :47).
 */
data class CaretBlinking(val blinking: Boolean = true, val periodMillis: Long = 500)

/**
 * IntelliJ's terminal options Ideate follows, with `TerminalOptionsProvider.State`'s defaults:
 * "Copy to clipboard on selection" (`myCopyOnSelection`), "Mouse reporting" (`myReportMouse`) and
 * "Audible bell" (`mySoundBell`).
 */
data class TerminalOptions(
  val copyOnSelection: Boolean = false,
  val mouseReporting: Boolean = true,
  val audibleBell: Boolean = true,
)

/**
 * What editors show: line numbers, indent guides, sticky lines, the folding outline and the gutter
 * icons, all on by default, the block caret off, and the most sticky lines pinned, 5 by default
 * (`EditorSettingsExternalizable.java`:84, 87, 88, 93, 94, 101, 116).
 */
data class EditorShown(
  val lineNumbers: Boolean = true,
  val indentGuides: Boolean = true,
  val stickyLines: Boolean = true,
  val stickyLinesLimit: Int = 5,
  /** A block caret instead of the bar (`EditorSettingsExternalizable.java`:101), off by default. */
  val blockCaret: Boolean = false,
  /**
   * The code folding outline (`EditorSettingsExternalizable.java`:88), on by default; off hides the
   * fold icons and their clicks, the regions stay folded.
   */
  val foldingOutline: Boolean = true,
  /**
   * The fold icons of expanded regions show only under the pointer
   * (`EditorSettingsExternalizable.java`:89), on by default; off shows them always.
   */
  val foldingOutlineOnlyOnHover: Boolean = true,
  /**
   * The gutter icons (`EditorSettingsExternalizable.java`:87), on by default; off hides them and
   * their clicks and collapses the icons column and the gap after it to 0.
   */
  val gutterIcons: Boolean = true,
  /**
   * The caret spans the whole line (`EditorSettingsExternalizable.java`:102), off by default; on,
   * its top is the line's top and its height the line height (EditorView.java:829, 847-850).
   */
  val fullLineHeightCaret: Boolean = false,
  /**
   * Smart Home (`EditorSettingsExternalizable.java`:99), on by default; off moves Home to column 0
   * (`EditorActionUtil.moveCaretToLineStart`, in `ui/HomeKey.kt`).
   */
  val smartHome: Boolean = true,
  /**
   * CamelHumps words (`EditorSettingsExternalizable.java`:119, `IS_CAMEL_WORDS`), off by default;
   * on makes Next/Previous Word stop at camel humps (`NextPrevWordHandler.java`:43-46,
   * `EditorActionUtil.isHumpBound`, in `ui/HomeKey.kt`).
   */
  val camelWords: Boolean = false,
  /**
   * Which whitespace characters get a mark (`EditorSettingsExternalizable.java`:109-113); the marks
   * themselves are off until "Show whitespace" turns them on.
   */
  val whitespaces: Whitespaces = Whitespaces(),
  /**
   * How the gutter numbers the lines (`EditorSettingsExternalizable.java`:53, 86, 362,
   * `LINE_NUMERATION`): absolute, relative to the caret's line, or hybrid.
   */
  val lineNumeration: LineNumeration = LineNumeration.ABSOLUTE,
  /** On for the default masks unless the user chose otherwise. */
  val softWraps: SoftWrapSettings = SoftWrapSettings(),
  /** "Move code fragments with drag-and-drop"; off, a drag in the selection selects anew. */
  val dragAndDrop: Boolean = true,
  /** "Show virtual space at file bottom" (`ADDITIONAL_PAGE_AT_BOTTOM`), off by default. */
  val spaceAtBottom: Boolean = false,
  /**
   * "Breakpoints Over Line Numbers" (`UISettingsState.showBreakpointsOverLineNumbers`), on by
   * default; off draws a breakpoint beside the gutter icons and leaves the numbers' clicks alone.
   */
  val breakpointsOverLineNumbers: Boolean = true,
) {
  /** With what the user chose in Ideate itself, by the options' names ([OpenEditors.Slot]). */
  fun with(chosen: Map<String, String>) =
    copy(
      lineNumbers = chosen[LINE_NUMBERS_SHOWN]?.toBoolean() ?: lineNumbers,
      indentGuides = chosen[INDENT_GUIDES_SHOWN]?.toBoolean() ?: indentGuides,
      breakpointsOverLineNumbers =
        chosen[BREAKPOINTS_OVER_NUMBERS]?.toBoolean() ?: breakpointsOverLineNumbers,
    )
}

/** The names of [EditorShown]'s options in IntelliJ's files and in Ideate's own. */
internal const val LINE_NUMBERS_SHOWN = "ARE_LINE_NUMBERS_SHOWN"
internal const val INDENT_GUIDES_SHOWN = "IS_INDENT_GUIDES_SHOWN"
internal const val BREAKPOINTS_OVER_NUMBERS = "showBreakpointsOverLineNumbers"

/**
 * The line numbering of `option` LINE_NUMERATION (`EditorSettings.java`:264-268): the gutter shows
 * absolute numbers, numbers relative to the caret's line, or both — the caret's line absolute, the
 * rest relative.
 */
enum class LineNumeration {
  /** The line's own number, 1-based. */
  ABSOLUTE,
  /** The distance to the caret's row; the caret's row shows 0. */
  RELATIVE,
  /** The caret's row shows its first line's number, the others their distance to it. */
  HYBRID,
}

/**
 * The whitespace settings of `options/editor.xml`, component `EditorSettings`
 * (`EditorSettingsExternalizable.java`:109-113): the marks are off until `IS_WHITESPACES_SHOWN` is
 * "true"; leading, inner, trailing and selection whitespace are on by default and only "false"
 * turns them off.
 */
data class Whitespaces(
  val shown: Boolean = false,
  val leading: Boolean = true,
  val inner: Boolean = true,
  val trailing: Boolean = true,
  val selection: Boolean = true,
)

/** `XDebugSessionTab3.VIEW_PROPORTION_KEY`. */
internal const val DEBUG_FRAMES_PROPORTION = "debugger.layout.watches.defaultThreadsProportion"
internal const val SHOW_LIBRARY_FRAMES = "showLibraryStackFrames"
internal const val PREVIEW_TAB = "OPEN_IN_PREVIEW_TAB_IF_POSSIBLE"
internal const val SEPARATE_PINNED = "SHOW_PINNED_TABS_IN_A_SEPARATE_ROW"

/** `UISettingsState.hideTabsIfNeeded`: false squeezes the tabs that don't fit. */
internal const val SCROLLS_TABS = "HIDE_TABS_IF_NEED"
internal const val TAB_PLACEMENT = "EDITOR_TAB_PLACEMENT"
internal const val SCROLL_TO_RESULTS = "SCROLL_TO_RESULTS_DURING_TYPING"
internal const val SKIP_DOCUMENTATION_POPUP = "documentation.skip.popup"
internal const val UPDATE_DOCUMENTATION = "documentation.auto.update"
internal const val HOVER_DOCUMENTATION = "SHOW_QUICK_DOC_ON_MOUSE_OVER_ELEMENT"
internal const val DOCUMENTATION_FONT_SIZE = "quick.doc.font.size.v3"

/** `EditorSettingsExternalizable.isShowIntentionPreview`. */
internal const val INTENTION_PREVIEW = "SHOW_INTENTION_PREVIEW"

/**
 * IntelliJ's "Show Tool Window Names" (`UISettings.showToolWindowsNames`): the width of the left
 * and the right bar with the names under the icons, in dp with the bar's 1 dp line, e.g. 59; 0: no
 * names (`toolWindowLeftSideCustomWidth`, `toolWindowRightSideCustomWidth`).
 */
data class StripeNames(val left: Int = 0, val right: Int = 0) {
  val shown
    get() = left > 0

  companion object {
    /** `ResizeStripeManager.applyShowNames`: both bars as wide as this at first. */
    val SHOWN = StripeNames(59, 59)

    /** `ResizeStripeManager.checkMinMax`: what a bar without a saved width gets. */
    private const val LEAST = 40

    /** From the three options as saved, e.g. `true`, `72`, `59`. */
    internal fun of(option: (String) -> String?): StripeNames {
      if (option(SHOW_NAMES) != "true") return StripeNames()
      fun width(name: String) = option(name)?.toIntOrNull()?.takeIf { it > 0 } ?: LEAST
      return StripeNames(width(LEFT_NAMES_WIDTH), width(RIGHT_NAMES_WIDTH))
    }
  }
}

internal const val SHOW_NAMES = "SHOW_TOOL_WINDOW_NAMES"
internal const val LEFT_NAMES_WIDTH = "TOOL_WINDOW_LEFT_SIDE_CUSTOM_WIDTH"
internal const val RIGHT_NAMES_WIDTH = "TOOL_WINDOW_RIGHT_SIDE_CUSTOM_WIDTH"
