package io.github.safeuq.ideate.client.testing

import com.jetbrains.codeWithMe.model.BeControlConfigurableComponentContent
import com.jetbrains.codeWithMe.model.ConfigurableComponent
import com.jetbrains.codeWithMe.model.ConfigurableGroupInfo
import com.jetbrains.codeWithMe.model.ConfigurableInfo
import com.jetbrains.codeWithMe.model.NavBarElementModel
import com.jetbrains.codeWithMe.model.RdColoredFragment
import com.jetbrains.codeWithMe.model.RdFileProperties
import com.jetbrains.codeWithMe.model.RdFileSnapshot
import com.jetbrains.codeWithMe.model.RdProjectViewAsyncPane
import com.jetbrains.codeWithMe.model.RdProjectViewBePane
import com.jetbrains.codeWithMe.model.RdProjectViewItem
import com.jetbrains.codeWithMe.model.RdProjectViewItemDescriptor
import com.jetbrains.codeWithMe.model.RemoteSettingsSession
import com.jetbrains.codeWithMe.model.RemoteSettingsSessionKey
import com.jetbrains.codeWithMe.model.codeWithMeConnectionExtModel
import com.jetbrains.codeWithMe.model.navigationBarModel
import com.jetbrains.codeWithMe.model.projectViewModel
import com.jetbrains.codeWithMe.model.remoteSettingsModel
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeEntry
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeModel
import com.jetbrains.ide.model.highlighterRegistration.DefaultRegistryModel
import com.jetbrains.ide.model.highlighterRegistration.HighlighterProperties
import com.jetbrains.ide.model.highlighterRegistration.IdeaEffectType
import com.jetbrains.ide.model.highlighterRegistration.IdeaHighlightInfoType
import com.jetbrains.ide.model.highlighterRegistration.IdeaTextAttributes
import com.jetbrains.ide.model.highlighterRegistration.IdeaTextAttributesKey
import com.jetbrains.ide.model.highlighterRegistration.highlighterRegistrationHostModel
import com.jetbrains.ide.model.popups.RdPopupMenuItemKind
import com.jetbrains.ide.model.uiautomation.BeAlignment
import com.jetbrains.ide.model.uiautomation.BeButton
import com.jetbrains.ide.model.uiautomation.BeButtonStyle
import com.jetbrains.ide.model.uiautomation.BeCheckbox
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeControlSizeCustom
import com.jetbrains.ide.model.uiautomation.BeControlSizeFixed
import com.jetbrains.ide.model.uiautomation.BeControlSizeType
import com.jetbrains.ide.model.uiautomation.BeDock
import com.jetbrains.ide.model.uiautomation.BeEmptyAction
import com.jetbrains.ide.model.uiautomation.BeFontSize
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeGridElement
import com.jetbrains.ide.model.uiautomation.BeHeader
import com.jetbrains.ide.model.uiautomation.BeHtmlViewer
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeMargin
import com.jetbrains.ide.model.uiautomation.BeMarginItem
import com.jetbrains.ide.model.uiautomation.BeMarginModifier
import com.jetbrains.ide.model.uiautomation.BeMarginType
import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.ide.model.uiautomation.BeProgress
import com.jetbrains.ide.model.uiautomation.BeProgressColor
import com.jetbrains.ide.model.uiautomation.BeRichText
import com.jetbrains.ide.model.uiautomation.BeScrollablePanel
import com.jetbrains.ide.model.uiautomation.BeScrollbarPolicy
import com.jetbrains.ide.model.uiautomation.BeSizingType
import com.jetbrains.ide.model.uiautomation.BeSpacer
import com.jetbrains.ide.model.uiautomation.BeStyleControl
import com.jetbrains.ide.model.uiautomation.BeTab
import com.jetbrains.ide.model.uiautomation.BeTabbedControl
import com.jetbrains.ide.model.uiautomation.BeTabbedStyle
import com.jetbrains.ide.model.uiautomation.BeTextBox
import com.jetbrains.ide.model.uiautomation.BeTextBoxSettings
import com.jetbrains.ide.model.uiautomation.BeTextControl
import com.jetbrains.ide.model.uiautomation.BeTextControlWithLanguage
import com.jetbrains.ide.model.uiautomation.BeToolWindow
import com.jetbrains.ide.model.uiautomation.BeUnitSize
import com.jetbrains.ide.model.uiautomation.BeUserAction
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.ide.model.uiautomation.ControlVisibility
import com.jetbrains.ide.model.uiautomation.DefiniteProgress
import com.jetbrains.ide.model.uiautomation.DialogLayoutPersistenceMode
import com.jetbrains.ide.model.uiautomation.DialogModality
import com.jetbrains.ide.model.uiautomation.GridOrientation
import com.jetbrains.ide.model.uiautomation.HeaderStyle
import com.jetbrains.ide.model.uiautomation.UpdateSourceTrigger
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.ide.model.ActionBehaviourSpecificationModel
import com.jetbrains.rd.ide.model.ActionIdAndPresentationModel
import com.jetbrains.rd.ide.model.ActionModel
import com.jetbrains.rd.ide.model.ActionReferenceModel
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.AlignmentModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.AsyncActionUpdateRequest
import com.jetbrains.rd.ide.model.BackendControlCenterPanel
import com.jetbrains.rd.ide.model.BackgroundType
import com.jetbrains.rd.ide.model.BeAbstractPopup
import com.jetbrains.rd.ide.model.BeAbstractPopupSettings
import com.jetbrains.rd.ide.model.BeBalloon
import com.jetbrains.rd.ide.model.BeBalloonSettings
import com.jetbrains.rd.ide.model.BeIdeaToolWindow
import com.jetbrains.rd.ide.model.BeListPopupLine
import com.jetbrains.rd.ide.model.BePopupContent
import com.jetbrains.rd.ide.model.BePopupPositionContext
import com.jetbrains.rd.ide.model.BeSideBySideDiffViewer
import com.jetbrains.rd.ide.model.BeUnifiedDiffViewer
import com.jetbrains.rd.ide.model.BorderType
import com.jetbrains.rd.ide.model.ChangeReason
import com.jetbrains.rd.ide.model.CodeVisionHighlighterModel
import com.jetbrains.rd.ide.model.CreationSide
import com.jetbrains.rd.ide.model.DefaultFileEditorModel
import com.jetbrains.rd.ide.model.DefaultHighlighterModel
import com.jetbrains.rd.ide.model.DefaultPopupContent
import com.jetbrains.rd.ide.model.DeferredCompositeModel
import com.jetbrains.rd.ide.model.DiffExtensionData
import com.jetbrains.rd.ide.model.DiffLineMarkHighlighterModel
import com.jetbrains.rd.ide.model.DiffMarkerType
import com.jetbrains.rd.ide.model.DiffPaintMode
import com.jetbrains.rd.ide.model.DocOffsetAndVirtualModel
import com.jetbrains.rd.ide.model.DocumentExtension
import com.jetbrains.rd.ide.model.EffectStyle
import com.jetbrains.rd.ide.model.EmptyIconModel
import com.jetbrains.rd.ide.model.FileEditorCompositeModel
import com.jetbrains.rd.ide.model.FileEditorIdAndModel
import com.jetbrains.rd.ide.model.FileEditorPolicyKind
import com.jetbrains.rd.ide.model.FileEditorProviderModel
import com.jetbrains.rd.ide.model.FillingLineMarkerRendererModel
import com.jetbrains.rd.ide.model.FontStyle
import com.jetbrains.rd.ide.model.FrontendDocumentIdDocumentExtension
import com.jetbrains.rd.ide.model.GatewayClientBranding
import com.jetbrains.rd.ide.model.GatewayExitCustomizationInfo
import com.jetbrains.rd.ide.model.GatewayHostnameDisplayKind
import com.jetbrains.rd.ide.model.GroupIdAndChildrenModel
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.GutterMarkHighlighterModel
import com.jetbrains.rd.ide.model.GutterMarkRendererModel
import com.jetbrains.rd.ide.model.HighlightInfoModel
import com.jetbrains.rd.ide.model.HighlighterElement
import com.jetbrains.rd.ide.model.HighlighterIdList
import com.jetbrains.rd.ide.model.HighlighterList
import com.jetbrains.rd.ide.model.HighlighterModel
import com.jetbrains.rd.ide.model.HintInlayHighlighterModel
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.ImageIconModel
import com.jetbrains.rd.ide.model.ImageIconModelId
import com.jetbrains.rd.ide.model.InlayPlacement
import com.jetbrains.rd.ide.model.InlayProperties
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.LineMarkerActionModel
import com.jetbrains.rd.ide.model.LineMarkerHighlighterModel
import com.jetbrains.rd.ide.model.LineMarkerPosition
import com.jetbrains.rd.ide.model.LiveTemplateHighlighterModel
import com.jetbrains.rd.ide.model.LuxLayoutSource
import com.jetbrains.rd.ide.model.LxDialog
import com.jetbrains.rd.ide.model.LxDialogInfo
import com.jetbrains.rd.ide.model.LxIdeFrameRef
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxPanelInfo
import com.jetbrains.rd.ide.model.LxSize
import com.jetbrains.rd.ide.model.LxWindow
import com.jetbrains.rd.ide.model.MarkupTextControlExtension
import com.jetbrains.rd.ide.model.NamedColor
import com.jetbrains.rd.ide.model.OpenModeModel
import com.jetbrains.rd.ide.model.OpenWithFocusRequest
import com.jetbrains.rd.ide.model.OwnerAccessRequirementsModel
import com.jetbrains.rd.ide.model.PatchEngineDocumentModel
import com.jetbrains.rd.ide.model.PatchEngineTextControlModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.ProjectTimestampModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdCaret
import com.jetbrains.rd.ide.model.RdCaretId
import com.jetbrains.rd.ide.model.RdCaretState
import com.jetbrains.rd.ide.model.RdCaretStateSnapshot
import com.jetbrains.rd.ide.model.RdCodeWithMeProject
import com.jetbrains.rd.ide.model.RdDndTargetType
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileEditorId
import com.jetbrains.rd.ide.model.RdFileId
import com.jetbrains.rd.ide.model.RdFileIdInMem
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdFileType
import com.jetbrains.rd.ide.model.RdLanguage
import com.jetbrains.rd.ide.model.RdMarkupModel
import com.jetbrains.rd.ide.model.RdOpenSolution
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdPatchDocumentVersion
import com.jetbrains.rd.ide.model.RdPatchWithMetadata
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdSelection
import com.jetbrains.rd.ide.model.RdSimpleTextAttributes
import com.jetbrains.rd.ide.model.RgbColor
import com.jetbrains.rd.ide.model.RgbaColor
import com.jetbrains.rd.ide.model.RichStringModel
import com.jetbrains.rd.ide.model.RichTextModel
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.StepPopupContent
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.TextCodeVisionEntry
import com.jetbrains.rd.ide.model.TextControlExtension
import com.jetbrains.rd.ide.model.TextControlInitialState
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.WelcomeScreenProjectModel
import com.jetbrains.rd.ide.model.WizardPopupContent
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.diffViewer.DiffBeFileEditorModel
import com.jetbrains.rd.ide.model.diffViewer.diffViewersModel
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.gatewayCustomizationModel
import com.jetbrains.rd.ide.model.luxModel
import com.jetbrains.rd.ide.model.requestResponseModel
import com.jetbrains.rd.ide.model.solutionModel
import com.jetbrains.rd.ide.model.toolWindowModel
import com.jetbrains.rd.ide.model.vcsModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.session.EditorIdentity
import io.github.safeuq.ideate.client.session.VersionHashes
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What the backend does, one function per step a test needs; added only when a test needs one
 * (docs/plans/protocol-replay-tests.md). Each runs on the backend's scheduler, inside
 * [FakeBackend.backend].
 */

/**
 * Opens a project at [hostPath], e.g. "/work/alpha", as the solution under [key]; [welcome] makes
 * it IntelliJ's welcome project (IdeaHome), which the backend opens when no project was given.
 */
internal fun IProtocol.addSolution(key: Int, hostPath: String, welcome: Boolean = false): Solution {
  val name = hostPath.trimEnd('/').substringAfterLast('/')
  val solution =
    Solution(
      RdProjectId("p-$name"),
      RdOpenSolution(
        RdCodeWithMeProject(name, "user", "kernel-$name", hostPath, hostPath),
        false,
      ),
      emptyList(),
    )
  if (welcome) solution.welcomeScreenProject.set(WelcomeScreenProjectModel(false))
  solutionModel.solutions[key] = solution
  return solution
}

/**
 * The backend opens [path] with [text], e.g. "/demo/Main.java" and "class Main {}": a document for
 * an [RdFileIdOld] (the file has no path the client's VFS knows, so no `findFile` answer is needed)
 * goes into `documentsOperationModel.documents` with an EditorTab text control whose [projectId]
 * must be the shown solution's, or the client drops the control as belonging to a foreign project,
 * and a reset patch for [text] follows, making the client's edit session ready and giving the file
 * a tab. The tab index is 24, the first composite of the file. A [kind] other than EditorTab (e.g.
 * `Diff`, the diff of a closed file) gives the document no tab. [fileId] is the id a file opened by
 * path has, e.g. [answerFileOpen]'s `RdFileIdNew`; [withCaret] also sends the editor's caret at
 * [caretOffset], as the real backend's first patch does, after which the client may move the caret
 * (a saved caret is put back then). [controlName] names the control (its `kernelEditorId`, e.g.
 * "diff-left" for one diff side; the client keys a diff side by it), and [withMarkup] gives the
 * control the markup extension a diff side's change colours come through ([addDiffMark]). A null
 * [text] comes later, with [resetDocument].
 */
internal fun IProtocol.openDocument(
  projectId: RdProjectId,
  path: String,
  text: String?,
  kind: TextControlLocation = TextControlLocation.EditorTab,
  fileId: RdFileId = RdFileIdOld("file", path.substringAfterLast('/')),
  withCaret: Boolean = false,
  controlName: String = "editor",
  withMarkup: Boolean = false,
  documentId: RdDocumentId = RdDocumentIdWithFileId(fileId),
  caretOffset: Int = 0,
  extensions: List<DocumentExtension> = emptyList(),
): RdDocumentId {
  val document =
    PatchEngineDocumentModel(extensions, CreationSide.Backend, false, documentId.toString())
  val control =
    KernelAwareTextControlId(
      controlName,
      documentId,
      24,
      kind,
      "c",
      projectId,
    )
  document.textControls[control] =
    textControlModel(if (withMarkup) arrayOf(MarkupTextControlExtension()) else emptyArray())
  documentsOperationModel.documents[documentId] = document
  if (text == null) return documentId
  val version = RdDocumentVersion(0, VersionHashes.reset(text))
  documentsOperationModel.requestResponseModel.backendPatches.fire(
    RdPatchWithMetadata(
      RdPatch(
        listOfNotNull(
          RdResetDocumentChange(text, documentId, version, RdDocumentVersion(-1, 0), ""),
          caretAt(caretOffset, version, control).takeIf { withCaret },
        ),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(version, "", documentId)),
      ),
      ChangeReason.INIT,
      "",
      0,
    ),
  )
  return documentId
}

/**
 * The backend's answer to `XBreakpointApi.createDocument` (issue 444), as traced on JetBrains
 * Client: an in-memory document (`RdFileIdInMem`, like the commit message box's) carrying
 * `FrontendDocumentIdDocumentExtension([frontendDocumentId])`, with no text control (the client
 * adds its own), then a reset patch for [text]. Returns the document's id.
 */
internal fun IProtocol.addExpressionDocument(
  frontendDocumentId: String,
  text: String,
): RdDocumentId {
  val documentId = RdDocumentIdWithFileId(RdFileIdInMem("fragment-$frontendDocumentId"))
  documentsOperationModel.documents[documentId] =
    PatchEngineDocumentModel(
      listOf(FrontendDocumentIdDocumentExtension(frontendDocumentId)),
      CreationSide.Backend,
      false,
      documentId.toString(),
    )
  resetDocument(documentId, text)
  return documentId
}

/** The backend sends the whole [text] of [documentId], as it does once when a document opens. */
internal fun IProtocol.resetDocument(documentId: RdDocumentId, text: String) {
  val version = RdDocumentVersion(0, VersionHashes.reset(text))
  documentsOperationModel.requestResponseModel.backendPatches.fire(
    RdPatchWithMetadata(
      RdPatch(
        listOf(RdResetDocumentChange(text, documentId, version, RdDocumentVersion(-1, 0), "")),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(version, "", documentId)),
      ),
      ChangeReason.INIT,
      "",
      0,
    ),
  )
}

/**
 * The backend makes a second editor of [documentId], with the composite index [tabIndex], as for a
 * file open in two parts of the window: the document stays, only the editor's caret is sent. [text]
 * is the document's text, not changed since [openDocument]. Returns the function that closes it.
 */
internal fun IProtocol.openSecondEditor(
  projectId: RdProjectId,
  documentId: RdDocumentId,
  text: String,
  tabIndex: Int,
): () -> Unit {
  val control =
    KernelAwareTextControlId(
      "editor$tabIndex",
      documentId,
      tabIndex,
      TextControlLocation.EditorTab,
      "c",
      projectId,
    )
  val document =
    requireNotNull(documentsOperationModel.documents[documentId]) { "No document $documentId" }
  document.textControls[control] = textControlModel(arrayOf(MarkupTextControlExtension()))
  val version = RdDocumentVersion(0, VersionHashes.reset(text))
  documentsOperationModel.requestResponseModel.backendPatches.fire(
    RdPatchWithMetadata(
      RdPatch(
        listOf(caretAt(0, version, control)),
        emptyList(),
        emptyList(),
        listOf(RdPatchDocumentVersion(version, "", documentId)),
      ),
      ChangeReason.INIT,
      "",
      0,
    ),
  )
  return { document.textControls.remove(control) }
}

/** The caret snapshot of [control]'s editor: the caret at [offset] of [version], no selection. */
private fun caretAt(offset: Int, version: RdDocumentVersion, control: KernelAwareTextControlId) =
  DocOffsetAndVirtualModel(offset, 0, false).let { start ->
    val caretId = RdCaretId(true, 1)
    RdCaretStateSnapshot(
      false,
      RdCaretState(caretId, listOf(RdCaret(caretId, start, RdSelection(start, start))), version),
      control,
    )
  }

/**
 * The text control [openDocument] puts on its document, the caret at offset 0 of the reset
 * document.
 *
 * The generated class publishes no constructor Kotlin can name: its metadata shows the 26-parameter
 * constructor as private, and the five-parameter constructor the backend's own code calls exists
 * only in the class file's bytecode. This helper reaches that public constructor through Java
 * reflection — the same one a real backend caller uses, with parameters focusOnCreation: Boolean?,
 * creationSide: CreationSide, extensions: Array<TextControlExtension>, initialState:
 * TextControlInitialState, deferFrontendBound: Boolean.
 */
internal fun textControlModel(
  extensions: Array<TextControlExtension> = emptyArray(),
): PatchEngineTextControlModel =
  PatchEngineTextControlModel::class
    .java
    .getConstructor(
      Boolean::class.javaObjectType,
      CreationSide::class.java,
      Array<TextControlExtension>::class.java,
      TextControlInitialState::class.java,
      Boolean::class.javaPrimitiveType,
    )
    .newInstance(
      null,
      CreationSide.Backend,
      extensions,
      TextControlInitialState(
        RdCaretState(RdCaretId(false, 0), emptyList(), RdDocumentVersion(-1, 0)),
      ),
      false,
    ) as PatchEngineTextControlModel

/**
 * The solution the backend opened for [projectId]; the composite and document scenes reach the
 * solution's models through it, e.g. the composite scene for `RdProjectId("p-alpha")` finds the
 * solution [addSolution] made for "/work/alpha".
 */
internal fun IProtocol.solutionFor(projectId: RdProjectId): Solution =
  requireNotNull(solutionModel.solutions.values.singleOrNull { it.projectId == projectId }) {
    "No solution for $projectId in solutionModel.solutions: call addSolution first"
  }

/**
 * The backend makes a composite for a file: an entry in the solution's
 * `fileEditorsModel.backendDeferredComposites`, e.g. `addComposite(RdFileIdOld("file",
 * "Main.java"), RdFileEditorCompositeId(fileId, "c", 24, RdProjectId("p-alpha")))`. The entry comes
 * before the composite's model, as the backend sends it; [setCompositeEditor] sets the model
 * afterwards. [requestFocus] and [selectAsCurrent] are true for a file the backend itself shows.
 */
internal fun IProtocol.addComposite(
  fileId: RdFileId,
  compositeId: RdFileEditorCompositeId,
  requestFocus: Boolean = false,
  selectAsCurrent: Boolean = false,
  openMode: OpenModeModel = OpenModeModel.DEFAULT,
) {
  solutionFor(compositeId.projectId).fileEditorsModel.backendDeferredComposites[compositeId] =
    DeferredCompositeModel(
      OpenWithFocusRequest(
        0,
        requestFocus,
        selectAsCurrent,
        openMode,
        false,
        false,
        false,
      ),
      false,
    )
}

/**
 * The composite's model arrives with its text editor in it, e.g. `setCompositeEditor(composite(29),
 * 29)` sends `FileEditorCompositeModel` with `text-editor#29` as the only editor, the way the
 * backend names it (`text-editor` with the composite's index). The client's edit session takes this
 * id and no longer holds the user's actions.
 */
internal fun IProtocol.setCompositeEditor(
  compositeId: RdFileEditorCompositeId,
  index: Int,
  /** "images" for a picture. */
  provider: String = EditorIdentity.TEXT_EDITOR_PROVIDER,
  /** A `BeneluxView` for an SVG. */
  content: BeControl = BeLabel(false),
) {
  val deferred =
    requireNotNull(
      solutionFor(compositeId.projectId).fileEditorsModel.backendDeferredComposites[compositeId],
    ) {
      "No deferred composite $compositeId: call addComposite first"
    }
  val editorId = RdFileEditorId(compositeId, provider, index)
  deferred.model.set(
    FileEditorCompositeModel(
      compositeId.fileId,
      listOf(
        FileEditorIdAndModel(
          editorId,
          DefaultFileEditorModel(
            content,
            FileEditorProviderModel(provider, FileEditorPolicyKind.NONE),
          ),
        ),
      ),
    ),
  )
}

/**
 * A few of the backend's real Settings pages for [projectId] (ids, names, parents and weights from
 * docs/plans/settings-host-pages.tsv), built as SettingsTreeTest builds them: System Settings with
 * HTTP Proxy under it in Appearance & Behavior, Breadcrumbs under the client's Editor page, and
 * Plugins at the top (row 157).
 */
internal fun settingsPages(projectId: RdProjectId): List<ConfigurableInfo> {
  fun page(id: String, parentId: String, name: String, weight: Int = 0) =
    ConfigurableInfo(id, parentId, name, "", emptyList(), weight, false, projectId, "Wrapper")
  return listOf(
    page("preferences.general", "appearance", "System Settings", 120),
    page("http.proxy", "preferences.general", "HTTP Proxy"),
    page("editor.breadcrumbs", "preferences.editor", "Breadcrumbs"),
    page("preferences.pluginManager", "root", "Plugins", 55),
  )
}

/** The groups [settingsPages] needs: Appearance & Behavior and Editor. */
internal fun settingsGroups(): List<ConfigurableGroupInfo> =
  listOf(
    ConfigurableGroupInfo("appearance", "null", 70, "Appearance & Behavior", ""),
    ConfigurableGroupInfo("editor", "null", 60, "Editor", ""),
  )

/**
 * Opens the project's Settings session: a `RemoteSettingsSession` with [pages] and [groups] under
 * the project's key. The backend makes it by itself within a second of the client connecting, not
 * when the Settings window opens (docs/plans/settings-and-project-structure.md, addendum 13:19
 * IST).
 */
internal fun IProtocol.addSettingsSession(
  projectId: RdProjectId,
  pages: List<ConfigurableInfo> = settingsPages(projectId),
  groups: List<ConfigurableGroupInfo> = settingsGroups(),
): RemoteSettingsSession {
  val session = RemoteSettingsSession(pages, groups)
  remoteSettingsModel.remoteSettingsSessions[RemoteSettingsSessionKey(projectId)] = session
  return session
}

/**
 * The backend's side of a Settings [session], made with [answerSettings] inside
 * [FakeBackend.backend]. It answers every new `contentComponent` a page gets, and keeps what it saw
 * in order in [seen], e.g. `["model added http.proxy", "content asked http.proxy", "page apply
 * http.proxy", "session apply"]`. The entries:
 * - `model added <id>`, `model removed <id>`: the page's `ConfigurableModel` in
 *   `configurablesModels`
 * - `content asked <id>`, `content released <id>`: its `contentComponent` set, or set to null
 * - `checkIsModified <id>`, `page apply <id>`, `page reset <id>`: the page's signals
 * - `session show`, `session apply`, `session cancel`: the session's signals
 */
internal class SettingsBackend(private val session: RemoteSettingsSession) {
  val seen: MutableList<String> = CopyOnWriteArrayList()

  /**
   * Sets page [id]'s `isModified`, as the backend does when its form changes. Call in `backend`.
   */
  fun setModified(id: String, modified: Boolean) {
    val model = requireNotNull(session.configurablesModels[id]) { "No page model for $id yet" }
    model.isModified.set(modified)
  }
}

/**
 * Makes the [SettingsBackend] of this session; [content] is each page's answer, by default a label
 * with the page's id, e.g. `BeLabel` "http.proxy" (the Lux panel stays out, row 157).
 */
internal fun RemoteSettingsSession.answerSettings(
  lifetime: Lifetime,
  content: (id: String) -> BeControl = { id -> BeLabel(false).also { it.text.set(id) } },
): SettingsBackend {
  val backend = SettingsBackend(this)
  val seen = backend.seen
  show.advise(lifetime) { seen += "session show" }
  updateSpotlights.advise(lifetime) { seen += "found option $it" }
  apply.advise(lifetime) { seen += "session apply" }
  cancel.advise(lifetime) { seen += "session cancel" }
  configurablesModels.view(lifetime) { pageLifetime, id, model ->
    seen += "model added $id"
    pageLifetime.onTermination { seen += "model removed $id" }
    fun answer(component: ConfigurableComponent?) {
      if (component == null) {
        seen += "content released $id"
        return
      }
      seen += "content asked $id"
      component.content.set(BeControlConfigurableComponentContent(content(id)))
    }
    // A model can arrive with its component set already; later ones come as changes.
    model.contentComponent.value?.let(::answer)
    model.contentComponent.change.advise(pageLifetime, ::answer)
    model.checkIsModified.advise(pageLifetime) { seen += "checkIsModified $id" }
    model.apply.advise(pageLifetime) { seen += "page apply $id" }
    model.reset.advise(pageLifetime) { seen += "page reset $id" }
  }
  return backend
}

/**
 * The backend shows a dialog (`LxDialog`, not modal, owned by the IDE frame) under [id] in
 * `luxModel.components`: it asks for [preferred], e.g. `LxSize(555, 158)`, then turns visible.
 * Returns the dialog, so the test can change its properties afterwards as the backend would.
 */
internal fun IProtocol.showLuxDialog(id: Int, preferred: LxSize): LxDialog {
  val info = LxDialogInfo("ideate-test", "ideate-test")
  val dialog =
    LxDialog(
      false,
      false,
      LxIdeFrameRef(),
      false,
      false,
      false,
      emptyList(),
      LuxLayoutSource.Backend,
      true,
      info,
    )
  luxModel.components[id] = dialog
  dialog.preferredSize.set(preferred)
  dialog.visible.set(true)
  return dialog
}

/**
 * The backend shows popup window [id] (an `LxWindow` that is no frame, e.g. a dialog's combo list)
 * at [preferred] size. [focusable] is its `focusableWindowState`.
 */
internal fun IProtocol.showLuxPopup(
  id: Int,
  preferred: LxSize,
  focusable: Boolean = true,
): LxWindow {
  val popup =
    LxWindow(
      LxIdeFrameRef(),
      false,
      true,
      false,
      emptyList(),
      LuxLayoutSource.Backend,
      true,
      LxDialogInfo("ideate-test-popup", "ideate-test-popup"),
    )
  luxModel.components[id] = popup
  popup.focusableWindowState.set(focusable)
  popup.preferredSize.set(preferred)
  popup.visible.set(true)
  return popup
}

/**
 * [solution]'s Project window gets a default pane the backend paints itself, as the welcome
 * project's "Projects and Files": an `RdProjectViewBePane` whose control is a `BeneluxView` of the
 * `LxPanel` put under [luxId] in `luxModel.components`. Returns the panel.
 */
internal fun IProtocol.showLuxPane(solution: Solution, luxId: Int): LxPanel {
  val panel = addLuxPanel(luxId)
  // As textControlModel: the public constructor (id, name, weight, isDefaultPane, icon,
  // popupActionGroup) is in the bytecode only, so Java reflection reaches it.
  val pane =
    RdProjectViewBePane::class
      .java
      .getConstructor(
        String::class.java,
        String::class.java,
        Int::class.javaPrimitiveType,
        Boolean::class.javaPrimitiveType,
        IconModel::class.java,
        String::class.java,
      )
      .newInstance("WelcomePane", "Projects and Files", 0, true, null, "") as RdProjectViewBePane
  solution.projectViewModel.panes.add(pane)
  pane.control.set(BeneluxView(luxId))
  return panel
}

/**
 * The backend opens a diff tab (Show Diff): a composite for [compositeId] whose only editor is a
 * `DiffBeFileEditorModel` with [content], e.g. `diffGrid(sideBySideViewer(left, right))`. The
 * client names the tab `diff:<index>:<fileId>`.
 */
internal fun IProtocol.showDiffTab(compositeId: RdFileEditorCompositeId, content: BeControl) {
  val solution = solutionFor(compositeId.projectId)
  // The diff models' serializers, as the backend registers them before a diff composite.
  solution.diffViewersModel
  solution.vcsModel
  addComposite(compositeId.fileId, compositeId)
  val editorId = RdFileEditorId(compositeId, "diff", 0)
  solution.fileEditorsModel.backendDeferredComposites
    .getValue(compositeId)
    .model
    .set(
      FileEditorCompositeModel(
        compositeId.fileId,
        listOf(
          FileEditorIdAndModel(
            editorId,
            DiffBeFileEditorModel(
              content,
              FileEditorProviderModel("diff", FileEditorPolicyKind.NONE),
            ),
          ),
        ),
      ),
    )
}

/**
 * A panel the backend paints (Lux), laid out by the client: the content of a `BeneluxView(luxId)`,
 * e.g. a tool window pane or the diff toolbar.
 */
internal fun IProtocol.addLuxPanel(luxId: Int): LxPanel {
  val panel = LxPanel(LuxLayoutSource.Frontend, true, LxPanelInfo(emptyList(), "ideate-test", ""))
  luxModel.components[luxId] = panel
  return panel
}

/**
 * A grid holding [controls] top to bottom, as the diff tab holds its toolbar and viewer; a viewer
 * switch sets new `items`.
 */
internal fun diffGrid(vararg controls: BeControl): BeGrid =
  BeGrid(GridOrientation.Vertical, BeMarginType.None).apply { items.set(diffGridItems(*controls)) }

/** The `items` of a [diffGrid] showing [controls]. */
internal fun diffGridItems(vararg controls: BeControl): List<BeGridElement> = controls.map {
  BeGridElement(it, BeUnitSize(BeSizingType.Fill, 0), BeAlignment.Left)
}

/** A side by side diff viewer over the text controls [left] and [right]. */
internal fun sideBySideViewer(left: KernelAwareTextControlId, right: KernelAwareTextControlId) =
  BeSideBySideDiffViewer(
    BeLabel(false),
    left,
    ActionReferenceModel("Diff.Left"),
    right,
    ActionReferenceModel("Diff.Right"),
    DiffExtensionData("", emptyList(), emptyList()),
  )

/** A Unified diff viewer: one text control holds both sides' lines. */
internal fun unifiedViewer(control: KernelAwareTextControlId) =
  BeUnifiedDiffViewer(
    BeLabel(false),
    control,
    ActionReferenceModel("Diff.Unified"),
    DiffExtensionData("", emptyList(), emptyList()),
    control.documentId,
  )

/**
 * The backend answers every breadcrumbs request of [solution] (`getNavBarElements`) with [texts],
 * given from the project in, e.g. `"demo", "Crumb.java"`; the backend lists them from the caret
 * out, so they are sent reversed. Each is a folder with no file of its own. Each request's context
 * (the project and the editor it is for) is added to [asked].
 */
internal fun answerBreadcrumbs(
  solution: Solution,
  vararg texts: String,
  asked: MutableList<ActionTimestampSetModel>? = null,
) {
  val elements = texts.mapIndexed { index, text ->
    NavBarElementModel(index.toLong(), text, null, true, false, false, true, "/$text", "/$text")
  }
  solution.navigationBarModel.getNavBarElements.set { context ->
    asked?.add(context)
    elements.asReversed()
  }
}

/**
 * The backend sends its editor colour schemes to the registry the client set: "Darcula" with only
 * TEXT (#BCBEC4 on #1E1F22) and "Islands Dark", empty, on top of it. That is enough for the
 * client's default theme (Islands Dark) to resolve a scheme, which an editor needs before it shows.
 * Call [expectEditorSchemes] before the session starts and this after it exists, as the backend
 * sends them once the client set the registry.
 */
internal fun IProtocol.sendEditorSchemes() {
  val registry =
    requireNotNull(highlighterRegistrationHostModel.registry.valueOrNull as? DefaultRegistryModel) {
      "No highlighter registry yet: create the session first"
    }
  val text =
    ColorsSchemeEntry(
      IdeaTextAttributesKey(fallback = null, externalName = "TEXT"),
      false,
      IdeaTextAttributes(
        foregroundColor = RgbColor(0xBC, 0xBE, 0xC4),
        backgroundColor = RgbColor(0x1E, 0x1F, 0x22),
        effectColor = null,
        errorStripeColor = null,
        effectType = IdeaEffectType.BOXED,
        fontType = 0,
      ),
    )
  registry.colorsScheme.fire(ColorsSchemeModel("Darcula", listOf(text), emptyList()))
  registry.colorsScheme.fire(ColorsSchemeModel("Islands Dark", emptyList(), emptyList()))
}

/**
 * The backend's side of the highlighter registry, made before the client sets it: a value the
 * client sends to an extension the backend has not made yet is lost. For [sendEditorSchemes].
 */
internal fun IProtocol.expectEditorSchemes() {
  highlighterRegistrationHostModel
}

/**
 * A second text control on [documentId], e.g. kind `Diff` for the diff viewer's side of a file that
 * [openDocument] opened in a tab (Compare with Same Repository Version).
 */
internal fun IProtocol.addTextControl(
  documentId: RdDocumentId,
  projectId: RdProjectId,
  name: String,
  kind: TextControlLocation,
) {
  val document =
    requireNotNull(documentsOperationModel.documents[documentId]) { "No document $documentId" }
  val control = KernelAwareTextControlId(name, documentId, 25, kind, "c", projectId)
  document.textControls[control] = textControlModel()
}

/**
 * The backend marks [start] to [end] of [text], the text of [documentId], as a changed block
 * (`DiffLineMarkHighlighterModel`, MODIFIED) in the markup the client set on the document's only
 * text control, which [openDocument] made with `withMarkup` in the solution of [projectId]. The
 * client sets that markup when the control arrives, so settle first.
 */
internal fun IProtocol.addDiffMark(
  projectId: RdProjectId,
  documentId: RdDocumentId,
  text: String,
  id: Long,
  start: Int,
  end: Int,
) {
  // The diff marks' serializers, which VcsModel registers (as for [showDiffTab]).
  solutionFor(projectId).vcsModel
  val paint = DiffPaintMode(BackgroundType.DEFAULT, BorderType.NONE)
  val mark =
    DiffLineMarkHighlighterModel(
      type = DiffMarkerType.MODIFIED,
      editorMode = paint,
      gutterMode = paint,
      isEmptyRange = false,
      isEOF = false,
      layer = 0,
      isExactRange = true,
      documentVersion = RdDocumentVersion(0, VersionHashes.reset(text)),
      isGreedyToLeft = false,
      isGreedyToRight = false,
      isThinErrorStripeMark = false,
      textToHighlight = null,
      textAttributesKey = null,
      id = id,
      properties = HighlighterProperties("", "", false, false, false, false),
      start = start,
      end = end,
    )
  addHighlighter(documentId, mark)
}

/**
 * The backend puts the icon [icon] with a left click action in the gutter at [start] of [text], the
 * text of [documentId], which [openDocument] made with `withMarkup`; settle first, as for
 * [addDiffMark]. With [update] it sends the icon [id] once more, e.g. with a new [start]. [model]
 * is for an icon that isn't a file.
 */
internal fun IProtocol.addGutterIcon(
  documentId: RdDocumentId,
  text: String,
  id: Long,
  start: Int,
  icon: String,
  update: Boolean = false,
  model: IconModel = ImageIconModel(ImageIconModelId(1, icon, "", ""), 16, 16, 0, null),
) {
  addHighlighter(
    documentId,
    GutterMarkHighlighterModel(
      GutterMarkRendererModel(
        model,
        emptyList(),
        RdPopupMenuItemKind.Gutter,
        false,
        AlignmentModel.LEFT,
        true,
        PresentationModel(0x3, "", null, null, emptyList(), false),
        null,
        null,
        null,
      ),
      null,
      0,
      true,
      RdDocumentVersion(0, VersionHashes.reset(text)),
      false,
      false,
      false,
      null,
      null,
      id,
      HighlighterProperties("", "", false, false, false, false),
      start,
      start,
    ),
    update,
  )
}

/**
 * The backend marks the line of [start] with a bar in the gutter, as a line's coverage, in [key]'s
 * colour, which falls back to TEXT's; see [addGutterIcon].
 */
internal fun IProtocol.addGutterFill(
  documentId: RdDocumentId,
  text: String,
  id: Long,
  start: Int,
  key: String,
) {
  addHighlighter(
    documentId,
    LineMarkerHighlighterModel(
      FillingLineMarkerRendererModel(
        IdeaTextAttributesKey(IdeaTextAttributesKey(null, "TEXT"), key),
        null,
        8,
        "",
      ),
      LineMarkerPosition.LEFT,
      true,
      5999,
      true,
      RdDocumentVersion(0, VersionHashes.reset(text)),
      false,
      false,
      false,
      null,
      null,
      id,
      HighlighterProperties("", "", false, false, false, false),
      start,
      start,
    ),
  )
}

/**
 * A problem of [severityId], e.g. `ERROR`, at the first character of [text]; see [addGutterIcon].
 */
internal fun IProtocol.addProblem(
  documentId: RdDocumentId,
  text: String,
  id: Long,
  severityId: String,
) =
  addHighlighter(
    documentId,
    DefaultHighlighterModel(
      HighlightInfoModel(
        IdeaHighlightInfoType(
          severityId,
          0,
          IdeaTextAttributesKey(fallback = null, externalName = ""),
          false,
        ),
        null,
        null,
        null,
        null,
        false,
        false,
        false,
      ),
      false,
      null,
      false,
      false,
      0,
      true,
      RdDocumentVersion(0, VersionHashes.reset(text)),
      false,
      false,
      false,
      null,
      null,
      id,
      HighlighterProperties("", "", false, false, false, false),
      0,
      1,
    ),
  )

/** The clicks on [documentId]'s line markers go to [clicks], by their ids. */
internal fun IProtocol.recordLineMarkerClicks(documentId: RdDocumentId, clicks: MutableList<Long>) =
  markupOf(documentId).extensions.filterIsInstance<LineMarkerActionModel>().single().click.advise(
    lifetime,
  ) {
    clicks += it.id
  }

private fun IProtocol.addHighlighter(
  documentId: RdDocumentId,
  highlighter: HighlighterModel,
  update: Boolean = false,
) {
  val sent = HighlighterList(listOf(HighlighterElement(highlighter, emptyList())))
  val markup = markupOf(documentId)
  if (update) markup.highlightersUpdated.fire(sent) else markup.highlightersAdded.fire(sent)
}

/** The backend removes the highlighters [ids] in one message. */
internal fun IProtocol.removeHighlighters(documentId: RdDocumentId, vararg ids: Long) =
  markupOf(documentId).highlightersRemoved.fire(HighlighterIdList(ids.toList()))

/** A Code Vision entry, e.g. `1 usage`, over [range] of [text]; see [addGutterIcon]. */
internal fun IProtocol.addCodeVision(
  documentId: RdDocumentId,
  text: String,
  id: Long,
  range: IntRange,
  entry: String,
  update: Boolean = false,
) =
  addHighlighter(
    documentId,
    CodeVisionHighlighterModel(
      TextCodeVisionEntry(entry, "java.references", null, entry, "", emptyList()),
      0,
      true,
      RdDocumentVersion(0, VersionHashes.reset(text)),
      false,
      false,
      false,
      null,
      null,
      id,
      HighlighterProperties("", "", false, false, false, false),
      range.first,
      range.last + 1,
    ),
    update,
  )

/** The markup of [documentId]'s newest text control. */
private fun IProtocol.markupOf(documentId: RdDocumentId): RdMarkupModel {
  val document =
    requireNotNull(documentsOperationModel.documents[documentId]) { "No document $documentId" }
  return requireNotNull(
    document.textControls.values
      .last()
      .extensions
      .filterIsInstance<MarkupTextControlExtension>()
      .single()
      .markup
      .valueOrNull as? RdMarkupModel,
  ) {
    "The client set no markup on $documentId's control yet: settle first"
  }
}

/** A field of a live template, as `LiveTemplateProtocolHighlighterModelCreator` sends it. */
internal fun IProtocol.addTemplateField(
  documentId: RdDocumentId,
  documentText: String,
  id: Long,
  range: IntRange,
) =
  addHighlighter(
    documentId,
    LiveTemplateHighlighterModel(
      layer = 0,
      isExactRange = true,
      documentVersion = RdDocumentVersion(0, VersionHashes.reset(documentText)),
      isGreedyToLeft = true,
      isGreedyToRight = true,
      isThinErrorStripeMark = false,
      textToHighlight = null,
      textAttributesKey = null,
      id = id,
      properties = HighlighterProperties("", "", false, false, false, false),
      start = range.first,
      end = range.last + 1,
    ),
  )

/** An inline hint, e.g. `e1:`, at [offset] of the document [openDocument] made `withMarkup`. */
internal fun IProtocol.addHint(
  documentId: RdDocumentId,
  documentText: String,
  id: Long,
  offset: Int,
  hint: String,
  relatesToPrecedingText: Boolean,
  /** The document version [offset] is for. */
  version: Int = 0,
) =
  addHighlighter(
    documentId,
    HintInlayHighlighterModel(
      placement = InlayPlacement.INLINE,
      relatesToPrecedingText = relatesToPrecedingText,
      priority = 0,
      text =
        RichTextModel(
          listOf(RichStringModel(hint, null, null, null, EffectStyle.None, FontStyle.Regular)),
        ),
      icon = null,
      inlayProperties = InlayProperties(false, false, false, false, false, false, null),
      layer = 0,
      isExactRange = true,
      documentVersion = RdDocumentVersion(version, VersionHashes.reset(documentText)),
      isGreedyToLeft = false,
      isGreedyToRight = false,
      isThinErrorStripeMark = false,
      textToHighlight = null,
      textAttributesKey = null,
      id = id,
      properties = HighlighterProperties("", "", false, false, false, false),
      start = offset,
      end = offset,
    ),
  )

/**
 * The backend answers the client opening [path] (e.g. "/home/demo/Main.java"), as for a tap in the
 * Project tree: the VFS's `findFile` gives the file id `RdFileIdNew(backendId)`, and
 * `requestComposite` gives composite [index] and adds it to `backendDeferredComposites`, with no
 * model yet ([setCompositeEditor] sends it). The file at [missing] is gone. Returns the composite's
 * id.
 */
internal fun IProtocol.answerFileOpen(
  projectId: RdProjectId,
  path: String,
  backendId: Int,
  index: Int,
  length: Long = 0,
  missing: String? = null,
  /** The files opened before by their paths, each found again as itself. */
  known: MutableMap<String, Int> = mutableMapOf(),
): RdFileEditorCompositeId {
  known[path] = backendId
  val fileId = RdFileIdNew(backendId, backendId, 0)
  val compositeId = RdFileEditorCompositeId(fileId, "c", index, projectId)
  val properties = javaFile(path, length)
  vfsModel.findFile.set { file ->
    val other = known[file.path]?.takeIf { it != backendId }
    when {
      missing != null && file.path == missing -> null
      other != null ->
        RdFileSnapshot(RdFileIdNew(other, other, 0), javaFile(checkNotNull(file.path)))
      else -> RdFileSnapshot(fileId, properties)
    }
  }
  solutionFor(projectId).fileEditorsModel.requestComposite.set { _ ->
    addComposite(fileId, compositeId)
    SuccessfulRequestComposite(compositeId)
  }
  return compositeId
}

internal fun javaFile(path: String, length: Long = 0): RdFileProperties {
  val fileType = RdFileType("JAVA", "Java", "java", null, false, false, RdLanguage("JAVA"))
  return RdFileProperties(
    path.substringAfterLast('/'),
    path,
    "file",
    true,
    0,
    0,
    length,
    null,
    true,
    fileType,
    false,
  )
}

/** The file [backendId] was renamed or moved in the backend: it is at [path] now. */
internal fun IProtocol.renameFile(backendId: Int, path: String) =
  vfsModel.updates.fire(RdFileSnapshot(RdFileIdNew(backendId, backendId, 0), javaFile(path)))

/**
 * The backend registers tool window [id] (e.g. "Build") in [solution], with no tabs and its tabs
 * closeable, as `toolWindowModel.availableToolWindows` gets it. Returns the window, whose `state`
 * the backend sets.
 */
internal fun addToolWindow(
  solution: Solution,
  id: String,
  position: BePosition = BePosition.LEFT,
): BeToolWindow {
  val window =
    BeToolWindow(
      BeLabel(false),
      BeTabbedControl(BeDock.TOP, BeTabbedStyle.HORIZONTAL),
      true,
      position,
      false,
      false,
      GridOrientation.Vertical,
      solution.projectId,
    )
  solution.toolWindowModel.availableToolWindows[id] = BeIdeaToolWindow(window)
  return window
}

/** A Project tree row under [parentId] (null for the root), e.g. `projectRow(1, "src", true)`. */
internal fun projectRow(
  parentId: Int?,
  text: String,
  folder: Boolean,
  path: String? = "/$text",
): RdProjectViewItem =
  RdProjectViewItem(
    parentId,
    RdProjectViewItemDescriptor(
      listOf(RdColoredFragment(text, "", RdSimpleTextAttributes())),
      null,
      folder,
      true,
      true,
      folder,
      null,
      folder,
      "",
      path,
      0,
      RdDndTargetType.Default,
    ),
  )

/**
 * The backend's Project pane in [solution] (`projectViewModel.panes`, id "ProjectPane") with [rows]
 * by id; an `expand` of a row adds the rows [children] lists under it before it answers, as the
 * backend does, e.g. `mapOf(1 to mapOf(2 to projectRow(1, "src", true)))`.
 */
internal fun addProjectPane(
  solution: Solution,
  rows: Map<Int, RdProjectViewItem>,
  children: Map<Int, Map<Int, RdProjectViewItem>> = emptyMap(),
  dndEnabled: Boolean = false,
): RdProjectViewAsyncPane {
  val pane = RdProjectViewAsyncPane(dndEnabled, "ProjectPane", "Project", 0, false, null, "")
  pane.expand.set { id -> children[id]?.let { pane.items.putAll(it) } }
  solution.projectViewModel.panes.add(pane)
  pane.items.putAll(rows)
  return pane
}

/**
 * The backend shows popup [id] holding [content] (`activePopups`, a `DefaultPopupContent`), placed
 * at [position], e.g. `BePopupPositionDirectTransferContext(3, 17, 91, BePosition.BOTTOM)`, just
 * under a button of Lux panel 3. The client reads the popup once the backend fires its `loaded`,
 * which a test does after a settle, when the client watches the popup.
 */
internal fun IProtocol.showBackendPopup(
  id: Int,
  projectId: RdProjectId,
  content: BeControl,
  position: BePopupPositionContext?,
  /** False for a tooltip. */
  focused: Boolean = true,
  /** False for the balloon at a wrong value (`ComponentValidator`). */
  cancelOnClickOutside: Boolean = true,
  /** True for a chooser popup: Enter also closes it. */
  closeOnEnter: Boolean = false,
  title: String? = null,
  /** False for a popup that closes itself on Escape (Run Anything). */
  cancelKeyEnabled: Boolean = true,
  resizable: Boolean = false,
): BeAbstractPopup =
  showPopup(
    id,
    projectId,
    DefaultPopupContent(content, BeControlSizeCustom(200, 100)),
    position,
    focused,
    cancelOnClickOutside,
    closeOnEnter = closeOnEnter,
    title = title,
    cancelKeyEnabled = cancelKeyEnabled,
    resizable = resizable,
  )

/**
 * The backend shows balloon [id] with [html] at [position], as "No related symbols"
 * (`GotoRelatedSymbolAction`): above its place, gone after 3 s, at a key or a press outside.
 */
internal fun IProtocol.showBackendBalloon(
  id: Int,
  html: BeHtmlViewer,
  position: BePopupPositionContext,
  hideOnKeyOutside: Boolean = true,
): BeBalloon {
  val color = RgbaColor(255, 204, 204, 255)
  val settings =
    BeBalloonSettings(
      title = null,
      borderColor = color,
      fillColor = color,
      shadow = true,
      showCallout = true,
      closeButtonEnabled = false,
      fadeoutTime = 3000,
      animationCycle = 500,
      requestFocus = false,
      blockClicks = false,
      closeOnClick = false,
      hideOnAction = true,
      hideOnCloseClick = true,
      hideOnClickOutside = true,
      hideOnKeyOutside = hideOnKeyOutside,
      hideOnFrameResize = true,
      hideOnLinkClick = false,
      dialogMode = false,
      smallVariant = false,
    )
  val balloon = BeBalloon(html, settings)
  balloon.context.set(position)
  uIAutomationInteractionModel.beBalloons[id] = balloon
  return balloon
}

/**
 * The backend shows list popup [id] titled [title] with one row per [rows] text, as a `ListPopup`
 * of the backend's (`WizardPopupContent`), e.g. New ▾ on the welcome project. A row's
 * [BeListPopupLine.signal] fires when the client chooses it.
 */
internal fun IProtocol.showBackendListPopup(
  id: Int,
  projectId: RdProjectId,
  title: String,
  vararg rows: String,
  position: BePopupPositionContext? = null,
  /** The text of a search field that is always shown. */
  searchHint: String? = null,
): BeAbstractPopup {
  val step = StepPopupContent(title)
  step.isSearchEnabled.set(searchHint != null)
  step.items.addAll(
    rows.map { text -> BeListPopupLine(false, listOf(BeLabel(false).also { it.text.set(text) })) },
  )
  return showPopup(
    id,
    projectId,
    WizardPopupContent(step, emptyList()),
    position,
    searchHint = searchHint,
  )
}

private fun IProtocol.showPopup(
  id: Int,
  projectId: RdProjectId,
  popupContent: BePopupContent,
  position: BePopupPositionContext?,
  focused: Boolean = true,
  cancelOnClickOutside: Boolean = true,
  searchHint: String? = null,
  closeOnEnter: Boolean = false,
  title: String? = null,
  cancelKeyEnabled: Boolean = true,
  resizable: Boolean = false,
): BeAbstractPopup {
  val settings =
    BeAbstractPopupSettings(
      "",
      focused,
      resizable,
      false,
      closeOnEnter,
      cancelKeyEnabled,
      true,
      cancelOnClickOutside,
      false,
      false,
      searchHint != null,
      searchHint.orEmpty(),
      DialogModality.NON_MODAL,
      DialogLayoutPersistenceMode.NONE,
      false,
      false,
    )
  val popup =
    BeAbstractPopup(
      projectId,
      popupContent,
      title?.let { text -> BeLabel(false).also { it.text.set(text) } },
      // No title toolbars and no footer: empty labels.
      BeLabel(false),
      BeLabel(false),
      BeLabel(false),
      settings,
      false,
    )
  position?.let(popup.context::set)
  uIAutomationInteractionModel.activePopups[id] = popup
  return popup
}

/**
 * The backend finds every action enabled when the client asks (`update`), and each action the
 * client then runs (`RdCallActionRequest`, e.g. `Diff.ShowDiff`) is added to [calls].
 */
internal fun IProtocol.recordActionCalls(calls: MutableList<RdCallActionRequest>) {
  asyncActionsModel.update.set { request ->
    PresentationModel(0x3, request.actionId, null, null, emptyList(), false)
  }
  documentsOperationModel.requestResponseModel.requestsWithTime.advise(lifetime) { requests ->
    calls += requests.requests.map { it.request }.filterIsInstance<RdCallActionRequest>()
  }
}

/**
 * The backend expands each group of [groups] to its actions (ids), each visible and enabled, and
 * every other group to nothing; each request is added to [asked]. For toolbars the client asks for
 * by group, e.g. the editor's floating toolbar (`ExternalSystem.ProjectRefreshActionGroup`).
 * Actions of [withoutText] have none in their presentation, as those with their own component. An
 * action that is a group of [groups] itself comes with its rows, not as a submenu.
 */
internal fun IProtocol.answerToolbarGroups(
  groups: Map<String, List<String>>,
  asked: MutableList<AsyncActionUpdateRequest> = CopyOnWriteArrayList(),
  withoutText: Set<String> = emptySet(),
) {
  asyncActionsModel.expandGroup.set { request ->
    asked += request
    val actionIds = groups[request.actionId].orEmpty()
    AsyncActionGroupExpandResponse(
      actionIds.map { id ->
        val text = id.takeUnless { it in withoutText }
        ActionIdAndPresentationModel(
          id,
          PresentationModel(0x3, text, null, null, emptyList(), false),
        )
      },
      (listOf(request.actionId) + actionIds.filter { it in groups }).map { groupId ->
        GroupIdAndChildrenModel(
          groupId,
          groups[groupId].orEmpty().map { id ->
            val presentation =
              PresentationModel(
                0x3,
                id.takeUnless { it in withoutText },
                null,
                null,
                emptyList(),
                false,
              )
            val access = OwnerAccessRequirementsModel()
            val behaviour = ActionBehaviourSpecificationModel.BackendOnly
            if (id in groups)
              GroupModel(
                false,
                presentation,
                emptyList(),
                access,
                behaviour,
                false,
                false,
                false,
                id,
              )
            else ActionModel(presentation, emptyList(), access, behaviour, false, false, false, id)
          },
        )
      },
      emptyList(),
    )
  }
}

/**
 * The backend's Close Project action (`CloseProject`, needs [recordActionCalls] for its `update`):
 * the project's id goes to [closed] and its solution is removed, as the backend disposes the
 * project. While [cancelled] says so, the user answers Cancel to the question about a running
 * program, and the project stays. The client's own signal
 * (`CodeWithMeConnectionExtModel.closeProject`) would close it without that question: it fails the
 * test.
 */
internal fun IProtocol.closeProjectsWhenAsked(
  closed: MutableList<RdProjectId>,
  cancelled: () -> Boolean = { false },
) {
  codeWithMeConnectionExtModel.closeProject.advise(lifetime) { error("Closed without a question") }
  documentsOperationModel.requestResponseModel.requestsWithTime.advise(lifetime) { requests ->
    requests.requests
      .map { it.request }
      .filterIsInstance<RdCallActionRequest>()
      .filter { it.actionId == "CloseProject" && !cancelled() }
      .flatMap { it.timestampSetModel.models }
      .filterIsInstance<ProjectTimestampModel>()
      .forEach { project ->
        closed += project.projectId
        solutionModel.solutions.entries
          .filter { it.value.projectId == project.projectId }
          .forEach { solutionModel.solutions.remove(it.key) }
      }
  }
}

/**
 * The backend's question before the client leaves [solution], as IntelliJ IDEA 263 sends it
 * (`GatewayExitCustomizationInfo`), and each signal the client fires (`exitCall`, `primary`,
 * `secondary`, `third`) added to [fired]. Both answers leave the client.
 */
internal fun IProtocol.stopOrKeepRunningQuestion(
  solution: Solution,
  fired: MutableList<String>,
  exitSilently: Boolean = false,
  key: String = "DefaultGatewayExitMsg",
) {
  val model = solution.gatewayCustomizationModel
  val info =
    GatewayExitCustomizationInfo(
      key,
      "Stop the IDE Backend or Keep It Running",
      "You are about to close the JetBrains Client. Do you also want to stop the IDE backend or " +
        "keep it running on the host?",
      exitSilently,
      "Close and Stop",
      "Close and Keep Running",
      null,
    )
  info.secondaryActionWillExit.set(true)
  model.exitCustomizationInfo.set(info)
  model.exitCall.advise(lifetime) { fired += "exitCall" }
  model.exitPrimaryAction.advise(lifetime) { fired += "primary" }
  model.exitSecondaryAction.advise(lifetime) { fired += "secondary" }
  model.exitThirdAction.advise(lifetime) { fired += "third" }
}

/** The parts of [connectionPanel] a test changes while the popup shows. */
internal class ConnectionPanel(
  val memory: DefiniteProgress,
  val panel: BackendControlCenterPanel,
  /** The maximum heap size in Settings. */
  val heapSize: BeTextBox,
  /** The buttons clicked in Settings. */
  val clicked: List<String>,
  /** The log's end in Output. */
  val output: BeTextControl,
)

/**
 * The connection widget and its popup as IntelliJ IDEA 263 sends them, cut down: the button
 * (`clientBranding`), the header with the IDE's name and the user, and the tabs Performance (the
 * latency, the load and the memory), Ports (with [ports] in it), Settings (the maximum heap size,
 * once it is selected) and one with a control Ideate has no drawing for.
 */
internal fun IProtocol.connectionPanel(
  solution: Solution,
  hostname: String = "#GTW_CLIENT_HOSTNAME#",
  ports: BeControl? = null,
): ConnectionPanel {
  val model = solution.gatewayCustomizationModel
  val branding =
    GatewayClientBranding(
      "IntelliJ IDEA",
      EmptyIconModel(16, 16),
      GatewayHostnameDisplayKind.ShowHostnameOnNavbar,
    )
  branding.hostnameShort.set(hostname)
  branding.hostnameShortMaxLength.set(22)
  model.clientBranding.set(branding)

  fun text(value: String, id: String = "") =
    BeLabel(false).apply {
      text.set(value)
      controlId.set(id)
    }
  fun grey(value: String, id: String = "") =
    BeRichText(false).apply {
      controlId.set(id)
      text.set(
        RichTextModel(
          listOf(
            RichStringModel(
              value,
              NamedColor("Component.infoForeground", null),
              null,
              null,
              EffectStyle.None,
              FontStyle.Regular,
            ),
          ),
        ),
      )
    }
  fun grid(orientation: GridOrientation, vararg cells: BeControl) =
    BeGrid(orientation, BeMarginType.DefaultIntercellSpacing).apply {
      items.set(
        cells.map {
          val unit = if (it is BeSpacer) BeSizingType.Fill else BeSizingType.Fit
          BeGridElement(it, BeUnitSize(unit, 1), BeAlignment.Left)
        },
      )
    }
  fun margin(left: Int, top: Int, right: Int, bottom: Int, content: BeControl) =
    BeStyleControl(content).apply {
      fun item(size: Int) = BeMarginItem(BeMarginType.OnePx, size)
      margin.set(BeMarginModifier(BeMargin(item(left), item(top), item(right), item(bottom))))
    }

  val name = BeHeader(HeaderStyle.BOLD).apply { text.set("IntelliJ IDEA 2026.3") }
  val more =
    BeButton(BeEmptyAction(), text(""), BeButtonStyle.DEFAULT).apply {
      controlId.set("ControlCenterMoreButton")
    }
  model.backendControlCenterUi.header.set(
    grid(
      GridOrientation.Vertical,
      margin(25, 10, 25, 0, grid(GridOrientation.Horizontal, name, BeSpacer(), more)),
      margin(25, 5, 25, 10, text("user@#GTW_CLIENT_HOSTNAME#", "UsernameAndHost")),
    ),
  )

  val noConnection =
    text("No connection", "NoConnectionLabel").apply { visible.set(ControlVisibility.Collapsed) }
  val memory = DefiniteProgress(null, null).apply { fraction.set(81.117) }
  val bar =
    BeProgress().apply {
      execute.set(memory)
      color.set(BeProgressColor.Yellow)
    }
  val performance =
    margin(
      25,
      25,
      25,
      25,
      grid(
        GridOrientation.Vertical,
        grid(
          GridOrientation.Horizontal,
          noConnection,
          text("Total latency:"),
          text("", "PingLabel"),
          BeSpacer(),
          text("Load average:"),
          text("3.21", "LoadAverageMainLabel"),
        ),
        grid(
          GridOrientation.Horizontal,
          text("Memory"),
          BeSpacer(),
          grey("20.31GB / 24.00GB", "MemoryControlProviderValueText"),
          text("85%", "MemoryControlProviderPercentage"),
        ),
        bar,
      ),
    )
  // SettingsGatewayTab.getControl.
  val clicked = CopyOnWriteArrayList<String>()
  fun button(name: String) =
    BeButton(
      BeUserAction().also { action -> action.click.advise(Lifetime.Eternal) { clicked += name } },
      text(name),
      BeButtonStyle.DEFAULT,
    )
  val heapSize =
    BeTextBox(BeTextBoxSettings(UpdateSourceTrigger.TextChanged)).apply { text.set("2048") }
  val explanation =
    BeLabel(true).apply {
      text.set("<html><body> The maximum <b>heap</b> size of the backend</body></html>")
    }
  val settings =
    margin(
      25,
      25,
      25,
      25,
      grid(
        GridOrientation.Vertical,
        BeScrollablePanel(
          BeScrollbarPolicy.NONE,
          BeControlSizeFixed(BeControlSizeType.FIT_TO_CONTENT, BeControlSizeType.FIT_TO_CONTENT),
          explanation,
        ),
        margin(
          0,
          20,
          0,
          10,
          grid(
            GridOrientation.Horizontal,
            text("Maximum heap size:"),
            heapSize,
            text("MiB -Xmx"),
          ),
        ),
        grey("More than 60% is not recommended").apply {
          settings.fontSize.set(BeFontSize.SMALLER)
        },
        grid(GridOrientation.Horizontal, button("Save"), button("Save and restart")),
      ),
    )
  // OutputGatewayTab.getControl.
  val output = BeTextControl(BeTextBoxSettings(UpdateSourceTrigger.TextChanged))
  output.settings.readonly.set(true)
  output.text.set("first line\n")
  val outputPanel =
    BeScrollablePanel(
      BeScrollbarPolicy.VERTICAL,
      BeControlSizeFixed(BeControlSizeType.FIT_TO_CONTENT, BeControlSizeType.FIT_TO_CONTENT),
      BeTextControlWithLanguage(solution.projectId, output, RdLanguage("Plain"), null, false),
    )
  // As every tab but the first, empty until the client selects it.
  val outputTab = grid(GridOrientation.Vertical)
  val settingsTab = grid(GridOrientation.Vertical)
  val tabs = BeTabbedControl(BeDock.TOP, BeTabbedStyle.HORIZONTAL)
  tabs.selectedIndex.advise(Lifetime.Eternal) { index ->
    val (tab, content) =
      when (index) {
        2 -> outputTab to outputPanel
        3 -> settingsTab to settings
        else -> return@advise
      }
    if (tab.items.valueOrNull.isNullOrEmpty())
      tab.items.set(
        listOf(BeGridElement(content, BeUnitSize(BeSizingType.Fit, 1), BeAlignment.Left)),
      )
  }
  listOf(
      BeTab(text("Performance"), performance, false),
      BeTab(
        text("Ports"),
        grid(GridOrientation.Vertical, *listOfNotNull(ports).toTypedArray()),
        false,
      ),
      BeTab(text("Output"), outputTab, false),
      BeTab(text("Settings"), settingsTab, false),
      BeTab(text("Config"), grid(GridOrientation.Vertical, BeCheckbox(text("On"))), false),
    )
    .forEach { tabs.tabs.add(it) }
  model.backendControlCenterUi.tabs.set(tabs)
  return ConnectionPanel(memory, model.backendControlCenterUi, heapSize, clicked, output)
}
