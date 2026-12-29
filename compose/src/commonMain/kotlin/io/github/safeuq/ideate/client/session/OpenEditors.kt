package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * A project's open editors as an older version kept them in JSON: the files in tab order, the
 * selected one, and each file's caret offset, e.g. `carets = {"/Users/me/smoke/src/demo/Big.java":
 * 3120}`. Only read now, to reopen them once (the tabs are in [JetBrainsWorkspace] since).
 */
data class SavedEditors(
  val files: List<String>,
  val selected: String?,
  val carets: Map<String, Int> = emptyMap(),
)

/**
 * The editors open in each project, and the sizes of its tool window panes, kept on this device so
 * the next connection reopens them, as JetBrains Client keeps its own `FileEditorManager` state
 * (the backend leaves reopening to the frontend while the registry key
 * `editor.rd.reopen.editors.on.frontend` is true, the 263 default). The tabs are kept in
 * [workspace], the panes as one JSON object in [storage], keyed by connection, e.g.
 * `{"link:127.0.0.1:5993": {"panes": {"left": 0.28, "leftSplit": 0.6}}}`; entries an older version
 * wrote also hold `files`, `selected` and `carets` (see [SavedEditors]).
 */
class OpenEditors(
  private val storage: StoredText,
  private val workspace: JetBrainsWorkspace,
  /**
   * Choices JetBrains Client keeps app-wide in its options folder, one `name=value` line each
   * (deviation D24, docs/deviations.md); null keeps none.
   */
  private val uiChoices: StoredText? = null,
  /** The platform shows files in windows of their own; not on Android (deviation D96). */
  private val opensWindows: Boolean = false,
) {
  fun read(project: String): SavedEditors? {
    val entry = all()[project]?.jsonObject ?: return null
    return SavedEditors(
      entry.getValue("files").jsonArray.map { it.jsonPrimitive.content },
      entry["selected"]?.jsonPrimitive?.contentOrNull,
      // Saved before carets were kept: none.
      entry["carets"]?.jsonObject?.mapValues { it.value.jsonPrimitive.int }.orEmpty(),
    )
  }

  /** [project]'s pane sizes by name, e.g. `{"left": 0.28}`; empty when none were saved. */
  fun readPanes(project: String): Map<String, Float> =
    all()[project]
      ?.jsonObject
      ?.get("panes")
      ?.jsonObject
      ?.mapValues {
        it.value.jsonPrimitive.float
      }
      .orEmpty()

  fun savePanes(project: String, panes: Map<String, Float>) =
    merge(
      project,
      buildJsonObject { put("panes", JsonObject(panes.mapValues { JsonPrimitive(it.value) })) },
    )

  /** [project]'s entry with [fields] put in, the rest kept. */
  private fun merge(project: String, fields: JsonObject) {
    val all = all()
    val kept = all[project]?.jsonObject.orEmpty()
    storage.write(JsonObject(all + (project to JsonObject(kept + fields))).toString())
  }

  /**
   * One [ClientSession]'s editors and panes. The tabs are kept by the backend's project id, as
   * JetBrains Client keeps its state (`ThinClientProjectUtil.createProjectDir(RdProjectId)`):
   * `23888a6f-a97e-4246-b9a9-20a835ed6667:3MDuM4gn3BvOPth1xHooNd9f6Q3`. One backend can open
   * different projects on the same port, and one project can be reached by different addresses. The
   * panes stay under the connection's key [connection] (`link:127.0.0.1:5993`), because the screen
   * reads them before the backend names the project.
   */
  fun slot(connection: String) =
    object : Slot {
      override fun readTabs(projectId: String) = workspace.read(projectId)

      override fun saveTabs(projectId: String, tabs: SplitTree<WorkspaceWindow>) =
        workspace.save(projectId, tabs)

      override val opensWindows = this@OpenEditors.opensWindows

      override fun readDocks(projectId: String) =
        if (opensWindows) workspace.readDocks(projectId) else emptyList()

      override fun saveDocks(projectId: String, docks: List<WorkspaceDock>) {
        if (opensWindows) workspace.saveDocks(projectId, docks)
      }

      override fun readLayout(projectId: String) = workspace.readLayout(projectId)

      override fun saveLayout(projectId: String, layout: SavedLayout) =
        workspace.saveLayout(projectId, layout)

      override fun rememberSizeForEachToolWindow(projectId: String) =
        workspace.rememberSizeForEachToolWindow(projectId)

      override fun stripeNames(projectId: String): StripeNames {
        val chosen = uiChoices.choices()
        return if (SHOW_NAMES in chosen) StripeNames.of(chosen::get)
        else workspace.stripeNames(projectId)
      }

      override fun saveStripeNames(names: StripeNames) {
        uiChoices.choose(LEFT_NAMES_WIDTH, names.left.toString())
        uiChoices.choose(RIGHT_NAMES_WIDTH, names.right.toString())
        uiChoices.choose(SHOW_NAMES, names.shown.toString())
      }

      override fun ligatures(projectId: String) = workspace.ligatures(projectId)

      override fun editorFont(projectId: String) = workspace.editorFont(projectId, chosenFontSize())

      override fun saveEditorFontSize(size: Float?) =
        uiChoices.choose(EDITOR_FONT_SIZE, size?.toString())

      private fun chosenFontSize() = uiChoices.choices()[EDITOR_FONT_SIZE]?.toFloatOrNull()

      override fun consoleFont(projectId: String) =
        workspace.consoleFont(projectId, chosenFontSize())

      override fun lineNumberFontSizeDelta(projectId: String) =
        workspace.lineNumberFontSizeDelta(projectId)

      override fun splitSettings(projectId: String) = workspace.splitSettings(projectId)

      override fun alwaysShowsHeaderIcons(projectId: String) =
        workspace.alwaysShowsHeaderIcons(projectId)

      override fun uiFontSize(projectId: String) = workspace.uiFontSize(projectId)

      override fun caretBlinking(projectId: String) = workspace.caretBlinking(projectId)

      override fun terminalOptions(projectId: String) = workspace.terminalOptions(projectId)

      override fun processClose(projectId: String) = workspace.processClose(projectId)

      override fun debugFramesProportion(projectId: String?) =
        uiChoices.choices()[DEBUG_FRAMES_PROPORTION]?.toFloatOrNull()
          ?: projectId?.let(workspace::debugFramesProportion)

      override fun saveDebugFramesProportion(proportion: Float) =
        uiChoices.choose(DEBUG_FRAMES_PROPORTION, proportion.toString())

      override fun evaluationMode() =
        uiChoices.choices()[EVALUATION_MODE]?.let { kept ->
          EvaluationMode.entries.firstOrNull { it.name == kept }
        }

      override fun saveEvaluationMode(mode: EvaluationMode) =
        uiChoices.choose(EVALUATION_MODE, mode.name)

      override fun evaluateDialogProportion() =
        uiChoices.choices()[EVALUATE_PROPORTION]?.toFloatOrNull()

      override fun saveEvaluateDialogProportion(proportion: Float) =
        uiChoices.choose(EVALUATE_PROPORTION, proportion.toString())

      override fun previewDefaults(): PreviewDefaults {
        val chosen = uiChoices.choices()
        val none = TabPreview()
        return PreviewDefaults(
          PreviewKind.entries.associateWith {
            TabPreview(
              PreviewLayout.of(chosen[it.key]) ?: none.wide,
              PreviewLayout.of(chosen[it.key + NARROW]) ?: none.narrow,
            )
          },
          chosen[PREVIEW_PROPORTION]?.toFloatOrNull()?.takeIf { it > 0 && it < 1 }
            ?: PreviewDefaults().proportion,
        )
      }

      override fun savePreviewDefaults(defaults: PreviewDefaults) {
        for ((kind, preview) in defaults.layouts) {
          uiChoices.choose(kind.key, preview.wide.id)
          uiChoices.choose(kind.key + NARROW, preview.narrow.id)
        }
        uiChoices.choose(PREVIEW_PROPORTION, defaults.proportion.toString())
      }

      override fun showLibraryFrames(projectId: String?) =
        uiChoices.choices()[SHOW_LIBRARY_FRAMES]?.toBoolean()
          ?: (projectId != null && workspace.showLibraryFrames(projectId))

      override fun showValuesInline(projectId: String) = workspace.showValuesInline(projectId)

      override fun memoryAgent(projectId: String) = workspace.memoryAgent(projectId)

      override fun saveShowLibraryFrames(show: Boolean) =
        uiChoices.choose(SHOW_LIBRARY_FRAMES, show.toString())

      override fun scrollToResults(projectId: String) =
        uiChoices.choices()[SCROLL_TO_RESULTS]?.toBoolean() ?: workspace.scrollToResults(projectId)

      override fun saveScrollToResults(scroll: Boolean) =
        uiChoices.choose(SCROLL_TO_RESULTS, scroll.toString())

      override fun editorTabsOptions(projectId: String) =
        EditorTabsOptions.of(uiChoices.choices(), workspace.uiSettings(projectId))

      override fun saveEditorTabsOptions(changed: Map<String, String>) {
        for ((name, value) in changed) uiChoices.choose(name, value)
      }

      override fun branchOptionsOff(projectId: String): Set<BranchOption> {
        val off = uiChoices.choices()[BRANCH_OPTIONS_OFF + projectId]?.split(',').orEmpty()
        return BranchOption.entries.filterTo(mutableSetOf()) { it.name in off }
      }

      override fun saveBranchOptionsOff(projectId: String, off: Set<BranchOption>) =
        uiChoices.choose(
          BRANCH_OPTIONS_OFF + projectId,
          off.joinToString(",") { it.name }.ifEmpty { null },
        )

      override fun showsIntentionPreview() = uiChoices.choices()[INTENTION_PREVIEW] != "false"

      override fun saveShowsIntentionPreview(show: Boolean) =
        uiChoices.choose(INTENTION_PREVIEW, show.toString())

      override fun documentationOptions(): DocumentationOptions {
        val chosen = uiChoices.choices()
        return DocumentationOptions(
          popupFirst = chosen[SKIP_DOCUMENTATION_POPUP] != "true",
          autoUpdate = chosen[UPDATE_DOCUMENTATION] != "false",
          onHover = chosen[HOVER_DOCUMENTATION] != "false",
          fontSize = DocumentationFontSize.of(chosen[DOCUMENTATION_FONT_SIZE]),
        )
      }

      override fun saveDocumentationOptions(options: DocumentationOptions) {
        uiChoices.choose(SKIP_DOCUMENTATION_POPUP, (!options.popupFirst).toString())
        uiChoices.choose(UPDATE_DOCUMENTATION, options.autoUpdate.toString())
        uiChoices.choose(HOVER_DOCUMENTATION, options.onHover.toString())
        uiChoices.choose(DOCUMENTATION_FONT_SIZE, options.fontSize.name)
      }

      override fun editorShown(projectId: String) =
        workspace.editorShown(projectId).with(uiChoices.choices())

      override fun saveEditorShown(option: String, on: Boolean) =
        uiChoices.choose(option, on.toString())

      override fun terminalFont(projectId: String) =
        workspace.terminalFont(projectId, chosenFontSize())

      override fun readProblemsOptions(projectId: String) = workspace.readProblemsOptions(projectId)

      override fun saveProblemsOptions(projectId: String, options: ProblemsOptions) =
        workspace.saveProblemsOptions(projectId, options)

      override fun readStructureTab(projectId: String) = workspace.readStructureTab(projectId)

      override fun saveStructureTab(projectId: String, tab: String) =
        workspace.saveStructureTab(projectId, tab)

      override fun readTerminalTabs(projectId: String) = workspace.readTerminalTabs(projectId)

      override fun saveTerminalTabs(projectId: String, tabs: List<TerminalSessionPersistedTab>) =
        workspace.saveTerminalTabs(projectId, tabs)

      override fun readRecentExpressions(projectId: String, id: String) =
        workspace.readRecentExpressions(projectId, id)

      override fun addRecentExpression(
        projectId: String,
        id: String,
        expression: RecentExpression,
      ) = workspace.addRecentExpression(projectId, id, expression)

      override fun readRecentDirectories(projectId: String) =
        workspace.readRecentDirectories(projectId)

      override fun addRecentDirectory(projectId: String, directory: String) =
        workspace.addRecentDirectory(projectId, directory)

      override fun readLastSearch(projectId: String) = workspace.readLastSearch(projectId)

      override fun addRecentSearch(projectId: String, text: String) =
        workspace.addRecentSearch(projectId, text)

      override fun readLastReplacement(projectId: String) = workspace.readLastReplacement(projectId)

      override fun addRecentReplacement(projectId: String, text: String) =
        workspace.addRecentReplacement(projectId, text)

      override fun readWatches(projectId: String) = workspace.readWatches(projectId)

      override fun saveWatches(
        projectId: String,
        configuration: String,
        watches: List<DebugWatch>,
      ) = workspace.saveWatches(projectId, configuration, watches)

      override fun readInlineWatches(projectId: String) = workspace.readInlineWatches(projectId)

      override fun saveInlineWatches(projectId: String, watches: List<DebugWatch>) =
        workspace.saveInlineWatches(projectId, watches)

      override fun readPinnedMembers(projectId: String) = workspace.readPinnedMembers(projectId)

      override fun savePinnedMembers(projectId: String, members: Set<PinnedMember>) =
        workspace.savePinnedMembers(projectId, members)

      override fun readProjectProperty(projectId: String, key: String) =
        workspace.readProjectProperty(projectId, key)

      override fun saveProjectProperty(projectId: String, key: String, value: String) =
        workspace.saveProjectProperty(projectId, key, value)

      override fun readSavedEditors(projectId: String): SavedEditors? =
        this@OpenEditors.read(PROJECT_PREFIX + projectId)

      override fun readPanes() = readPanes(connection)

      override fun savePanes(panes: Map<String, Float>) = savePanes(connection, panes)
    }

  /** Tabs by the backend's project id (`Solution.projectId`), panes by the connection. */
  interface Slot {
    /** The project's tabs in order; null when none were ever saved. */
    fun readTabs(projectId: String): SplitTree<WorkspaceWindow>?

    fun saveTabs(projectId: String, tabs: SplitTree<WorkspaceWindow>)

    val opensWindows: Boolean

    /** The project's windows with only editors; none where they can't be shown. */
    fun readDocks(projectId: String): List<WorkspaceDock>

    /** Leaves the stored ones as they are where they can't be shown. */
    fun saveDocks(projectId: String, docks: List<WorkspaceDock>)

    /** The project's tool window layout; null when none was ever saved. */
    fun readLayout(projectId: String): SavedLayout?

    fun saveLayout(projectId: String, layout: SavedLayout)

    /** IntelliJ's "Remember size for each tool window" for the project's JetBrains folder. */
    fun rememberSizeForEachToolWindow(projectId: String): Boolean

    /** The names under the tool windows' icons ([JetBrainsWorkspace.stripeNames]). */
    fun stripeNames(projectId: String): StripeNames = StripeNames()

    fun saveStripeNames(names: StripeNames) {}

    /**
     * IntelliJ's "Enable ligatures" for the editor and the terminal
     * ([JetBrainsWorkspace.ligatures]).
     */
    fun ligatures(projectId: String): Ligatures = Ligatures()

    /** The editor's font size and line spacing ([JetBrainsWorkspace.editorFont]). */
    fun editorFont(projectId: String): EditorFont = EditorFont()

    /** Keeps the size chosen in Ideate for all editors; it goes before the file's. Null: none. */
    fun saveEditorFontSize(size: Float?) {}

    /** The console's font size and line spacing ([JetBrainsWorkspace.consoleFont]). */
    fun consoleFont(projectId: String): EditorFont = EditorFont()

    /** The line-number size delta ([JetBrainsWorkspace.lineNumberFontSizeDelta]). */
    fun lineNumberFontSizeDelta(projectId: String): Int = -1

    /** The advanced settings for editor splits ([JetBrainsWorkspace.splitSettings]). */
    fun splitSettings(projectId: String): SplitSettings = SplitSettings()

    /** "Always show tool window header icons" ([JetBrainsWorkspace.alwaysShowsHeaderIcons]). */
    fun alwaysShowsHeaderIcons(projectId: String): Boolean = false

    /** The UI font size ([JetBrainsWorkspace.uiFontSize]). */
    fun uiFontSize(projectId: String): Float = 13f

    /** The caret's blinking ([JetBrainsWorkspace.caretBlinking]). */
    fun caretBlinking(projectId: String): CaretBlinking = CaretBlinking()

    /** The terminal's options ([JetBrainsWorkspace.terminalOptions]). */
    fun terminalOptions(projectId: String): TerminalOptions = TerminalOptions()

    /** Closing a tab whose process runs ([JetBrainsWorkspace.processClose]). */
    fun processClose(projectId: String): ProcessClose = ProcessClose.ASK

    /** The Debug window's divider ([JetBrainsWorkspace.debugFramesProportion]). */
    fun debugFramesProportion(projectId: String?): Float? = null

    fun saveDebugFramesProportion(proportion: Float) {}

    /**
     * What the branches popup's gear switched off in the project when the backend last said so.
     * JetBrains Client keeps it as `GitVcsSettings` in its workspace file; Ideate keeps it here.
     */
    fun branchOptionsOff(projectId: String): Set<BranchOption> = emptySet()

    fun saveBranchOptionsOff(projectId: String, off: Set<BranchOption>) {}

    /** The Evaluate dialog's mode, kept here and not in IntelliJ's settings; null: never chosen. */
    fun evaluationMode(): EvaluationMode? = null

    fun saveEvaluationMode(mode: EvaluationMode) {}

    /** The Evaluate dialog's divider; null until it is moved. */
    fun evaluateDialogProportion(): Float? = null

    fun saveEvaluateDialogProportion(proportion: Float) {}

    /** What a file with a preview starts with. */
    fun previewDefaults(): PreviewDefaults = PreviewDefaults()

    fun savePreviewDefaults(defaults: PreviewDefaults) {}

    /** Whether the frame list has the libraries' ([JetBrainsWorkspace.showLibraryFrames]). */
    fun showLibraryFrames(projectId: String?): Boolean = false

    fun saveShowLibraryFrames(show: Boolean) {}

    /** Scroll to Results During Typing ([JetBrainsWorkspace.scrollToResults]). */
    fun scrollToResults(projectId: String): Boolean = true

    fun saveScrollToResults(scroll: Boolean) {}

    /**
     * The Editor Tabs page: the user's choices in Ideate, until then IntelliJ's own
     * ([JetBrainsWorkspace.uiSettings], docs/deviations.md D118).
     */
    fun editorTabsOptions(projectId: String): EditorTabsOptions = EditorTabsOptions()

    /** Keeps the options from [EditorTabsOptions.changedSince]. */
    fun saveEditorTabsOptions(changed: Map<String, String>) {}

    /** Whether the editor shows the variables ([JetBrainsWorkspace.showValuesInline]). */
    fun showValuesInline(projectId: String): Boolean = true

    /** Whether objects' retained sizes can be asked for ([JetBrainsWorkspace.memoryAgent]). */
    fun memoryAgent(projectId: String): Boolean = false

    /** Whether Alt+Enter's list has a preview beside it, app-wide in Ideate's own file. */
    fun showsIntentionPreview(): Boolean = true

    fun saveShowsIntentionPreview(show: Boolean) {}

    /** The Documentation menus' choices, app-wide in Ideate's own file. */
    fun documentationOptions(): DocumentationOptions = DocumentationOptions()

    fun saveDocumentationOptions(options: DocumentationOptions) {}

    /** What editors show ([JetBrainsWorkspace.editorShown]). */
    fun editorShown(projectId: String): EditorShown = EditorShown()

    /** One of its options ([EditorShown.with]), app-wide in Ideate's own file. */
    fun saveEditorShown(option: String, on: Boolean) {}

    /** The terminal's font size and line spacing ([JetBrainsWorkspace.terminalFont]). */
    fun terminalFont(projectId: String): EditorFont = EditorFont(lineSpacing = 1f)

    /** The project's Problems View Options; null when none were saved. */
    fun readProblemsOptions(projectId: String): ProblemsOptions? = null

    fun saveProblemsOptions(projectId: String, options: ProblemsOptions) {}

    /**
     * The project's Structure tab ([JetBrainsWorkspace.readStructureTab]); null when none saved.
     */
    fun readStructureTab(projectId: String): String? = null

    fun saveStructureTab(projectId: String, tab: String) {}

    /** The project's stored terminal tabs ([JetBrainsWorkspace.readTerminalTabs]). */
    fun readTerminalTabs(projectId: String): List<TerminalSessionPersistedTab> = emptyList()

    fun saveTerminalTabs(projectId: String, tabs: List<TerminalSessionPersistedTab>) {}

    /** The recent debugger expressions ([JetBrainsWorkspace.readRecentExpressions]). */
    fun readRecentExpressions(projectId: String, id: String): List<String> = emptyList()

    fun addRecentExpression(projectId: String, id: String, expression: RecentExpression) {}

    /** Find in Files' recent folders ([JetBrainsWorkspace.readRecentDirectories]). */
    fun readRecentDirectories(projectId: String): List<String> = emptyList()

    fun addRecentDirectory(projectId: String, directory: String) {}

    /** Find in Files' last text and replacement ([JetBrainsWorkspace.readLastSearch]). */
    fun readLastSearch(projectId: String): String? = null

    fun addRecentSearch(projectId: String, text: String) {}

    fun readLastReplacement(projectId: String): String? = null

    fun addRecentReplacement(projectId: String, text: String) {}

    /** The Debug window's watches ([JetBrainsWorkspace.readWatches]). */
    fun readWatches(projectId: String): Map<String, List<DebugWatch>> = emptyMap()

    fun saveWatches(projectId: String, configuration: String, watches: List<DebugWatch>) {}

    fun readInlineWatches(projectId: String): List<DebugWatch> = emptyList()

    fun saveInlineWatches(projectId: String, watches: List<DebugWatch>) {}

    /** What the debugger shows first ([JetBrainsWorkspace.readPinnedMembers]). */
    fun readPinnedMembers(projectId: String): Set<PinnedMember> = emptySet()

    fun savePinnedMembers(projectId: String, members: Set<PinnedMember>) {}

    /** A `PropertiesComponent` value ([JetBrainsWorkspace.readProjectProperty]). */
    fun readProjectProperty(projectId: String, key: String): String? = null

    fun saveProjectProperty(projectId: String, key: String, value: String) {}

    /** What an older version saved, for a project with no tabs saved yet. */
    fun readSavedEditors(projectId: String): SavedEditors?

    fun readPanes(): Map<String, Float>

    fun savePanes(panes: Map<String, Float>)
  }

  private companion object {
    const val PROJECT_PREFIX = "project:"

    /** Named after the option of `editor-font.xml`. */
    const val EDITOR_FONT_SIZE = "FONT_SIZE_2D"
  }

  private fun all(): JsonObject = Json.parseToJsonElement(storage.read() ?: "{}").jsonObject
}

/** With the project's id behind it, e.g. `branches-popup-off:<id>=BY_DIRECTORY,TAGS`. */
private const val BRANCH_OPTIONS_OFF = "branches-popup-off:"

/** The layout of a narrow window, which IntelliJ doesn't have. */
private const val NARROW = ".narrow"
/** `XDebuggerGeneralSettings`' tag, and `XDebuggerEvaluationDialog`'s splitter key. */
private const val EVALUATION_MODE = "evaluation-dialog-mode"
private const val EVALUATE_PROPORTION = "#xdebugger.evaluate.splitter"
private const val PREVIEW_PROPORTION = "TextEditorWithPreview.SplitterProportionKey"
