package io.github.safeuq.ideate.client.session

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.intellij.platform.ijent.impl.proto.FileType
import com.intellij.platform.ijent.impl.proto.OpenFileErrorType
import com.jediterm.core.input.MouseEvent
import com.jediterm.core.util.TermSize
import com.jetbrains.codeWithMe.model.AbstractRdProjectViewDndAction
import com.jetbrains.codeWithMe.model.AbstractRdProjectViewDndResult
import com.jetbrains.codeWithMe.model.CwmRunConfigurationExecuteArgs
import com.jetbrains.codeWithMe.model.DndFileFromBackendToClientFs
import com.jetbrains.codeWithMe.model.DndFileFromBackendToClientFsResult
import com.jetbrains.codeWithMe.model.DndFileFromClientFsToBackend
import com.jetbrains.codeWithMe.model.DndItemsInsideSelf
import com.jetbrains.codeWithMe.model.EditorTabsModel
import com.jetbrains.codeWithMe.model.RdEditorAreaFocusLocation
import com.jetbrains.codeWithMe.model.RdFileIconParams
import com.jetbrains.codeWithMe.model.RdFileProperties
import com.jetbrains.codeWithMe.model.RdFileSnapshot
import com.jetbrains.codeWithMe.model.RdFindFileParams
import com.jetbrains.codeWithMe.model.RdProjectViewAsyncPane
import com.jetbrains.codeWithMe.model.RdProjectViewItem
import com.jetbrains.codeWithMe.model.RdProjectViewNavigation
import com.jetbrains.codeWithMe.model.RdToolWindowFocusLocation
import com.jetbrains.codeWithMe.model.SyntaxHighlighterModel
import com.jetbrains.codeWithMe.model.UserPermissionModel
import com.jetbrains.codeWithMe.model.VfsModel
import com.jetbrains.codeWithMe.model.codeWithMeDiagnosticsModel
import com.jetbrains.codeWithMe.model.codeWithMeExternalSystemNotificationModel
import com.jetbrains.codeWithMe.model.codeWithMeRunConfigurationsModel
import com.jetbrains.codeWithMe.model.editorTabsModel
import com.jetbrains.codeWithMe.model.navigationBarModel
import com.jetbrains.codeWithMe.model.newNotificationsModel
import com.jetbrains.codeWithMe.model.projectViewModel
import com.jetbrains.codeWithMe.model.remoteSearchableOptions
import com.jetbrains.codeWithMe.model.userFocusModel
import com.jetbrains.codeWithMe.model.userPermissionModel
import com.jetbrains.codeWithMe.model.vfsModel
import com.jetbrains.ide.model.highlighterRegistration.ColorsSchemeModel
import com.jetbrains.ide.model.highlighterRegistration.HighlightSeverityModel
import com.jetbrains.ide.model.popups.RdPopupMenuItemKind
import com.jetbrains.ide.model.popups.RdPopupMenuModelBase
import com.jetbrains.ide.model.popups.RdPopupMenuSessionParameters
import com.jetbrains.ide.model.popups.RdScreenPositionPopupWindowContext
import com.jetbrains.ide.model.uiautomation.BeButton
import com.jetbrains.ide.model.uiautomation.BeContextActionBehavior
import com.jetbrains.ide.model.uiautomation.BeContextIdTimestampModel
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeLink
import com.jetbrains.ide.model.uiautomation.BePoint
import com.jetbrains.ide.model.uiautomation.BeToolWindowIdTimestampModel
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.ide.model.uiautomation.HyperlinkEventModel
import com.jetbrains.ide.model.uiautomation.uIAutomationInteractionModel
import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.framework.SerializationCtx
import com.jetbrains.rd.framework.UnsafeBuffer
import com.jetbrains.rd.ide.model.ActionComponentRequest
import com.jetbrains.rd.ide.model.ActionModelWithId
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.AvatarIconModel
import com.jetbrains.rd.ide.model.BackendDaemonStateEnum
import com.jetbrains.rd.ide.model.BackgroundType
import com.jetbrains.rd.ide.model.BadgeIconModel
import com.jetbrains.rd.ide.model.BeActionMenu
import com.jetbrains.rd.ide.model.BeFileEditorModel
import com.jetbrains.rd.ide.model.BePopupPositionDirectTransferContext
import com.jetbrains.rd.ide.model.BorderType
import com.jetbrains.rd.ide.model.BrowseMode
import com.jetbrains.rd.ide.model.ClickInfo
import com.jetbrains.rd.ide.model.ClickPosition
import com.jetbrains.rd.ide.model.ClipboardContent
import com.jetbrains.rd.ide.model.ClipboardModel
import com.jetbrains.rd.ide.model.CodeFoldingEventsModel
import com.jetbrains.rd.ide.model.CodeVisionAnchorKind
import com.jetbrains.rd.ide.model.CodeVisionExtraActionClickedArguments
import com.jetbrains.rd.ide.model.CodeVisionHighlighterModel
import com.jetbrains.rd.ide.model.CodeVisionProviderClickedArguments
import com.jetbrains.rd.ide.model.CodeVisionSettingsModel
import com.jetbrains.rd.ide.model.ColorIconModel
import com.jetbrains.rd.ide.model.ColorizedIconModel
import com.jetbrains.rd.ide.model.ComponentRect
import com.jetbrains.rd.ide.model.CompositionIconModel
import com.jetbrains.rd.ide.model.ControlTimestampModel
import com.jetbrains.rd.ide.model.CreationSide
import com.jetbrains.rd.ide.model.CropIconModel
import com.jetbrains.rd.ide.model.CustomDataSerialized
import com.jetbrains.rd.ide.model.CustomDataTimestampModel
import com.jetbrains.rd.ide.model.CustomImageIconModel
import com.jetbrains.rd.ide.model.CustomStyleHighlighterModel
import com.jetbrains.rd.ide.model.DeclarativeHintActionInvokedEvent
import com.jetbrains.rd.ide.model.DeclarativeHintEvent
import com.jetbrains.rd.ide.model.DeclarativeHintOpenMenuEvent
import com.jetbrains.rd.ide.model.DeclarativeInlayHintEventsModel
import com.jetbrains.rd.ide.model.DefaultHighlighterModel
import com.jetbrains.rd.ide.model.DeferredCompositeModel
import com.jetbrains.rd.ide.model.DeferredIconModel
import com.jetbrains.rd.ide.model.DiffFoldingDescriptionReply
import com.jetbrains.rd.ide.model.DiffFoldingDescriptionRequest
import com.jetbrains.rd.ide.model.DiffInnerMarkHighlighterModel
import com.jetbrains.rd.ide.model.DiffLineMarkHighlighterModel
import com.jetbrains.rd.ide.model.DiffMarkHighlighterModel
import com.jetbrains.rd.ide.model.DiffSide as RdDiffSide
import com.jetbrains.rd.ide.model.DiffSideBySideChangeMarkHighlighterModel
import com.jetbrains.rd.ide.model.DoProviderActionData
import com.jetbrains.rd.ide.model.DocumentPositionInfo
import com.jetbrains.rd.ide.model.EditorGutterTextAnnotationsModel
import com.jetbrains.rd.ide.model.EmptyIconModel
import com.jetbrains.rd.ide.model.FailedRequestComposite
import com.jetbrains.rd.ide.model.FileEditorCompositeModel
import com.jetbrains.rd.ide.model.FileEditorIdAndModel
import com.jetbrains.rd.ide.model.FileEditorManagerEventModel
import com.jetbrains.rd.ide.model.FileEditorTimestampModel
import com.jetbrains.rd.ide.model.FillingLineMarkerRendererModel
import com.jetbrains.rd.ide.model.FleetRpcModel
import com.jetbrains.rd.ide.model.FoldRegionStateChangeEvent
import com.jetbrains.rd.ide.model.FoldingHighlighterModel
import com.jetbrains.rd.ide.model.GatewayCustomizationModel
import com.jetbrains.rd.ide.model.GutterMarkHighlighterModel
import com.jetbrains.rd.ide.model.GutterMarkHoverModel
import com.jetbrains.rd.ide.model.HeavyProcessTypeModel
import com.jetbrains.rd.ide.model.HiDpiScaledIconModel
import com.jetbrains.rd.ide.model.HighlighterElement
import com.jetbrains.rd.ide.model.HighlightingSettingsModel
import com.jetbrains.rd.ide.model.HostInfoModel
import com.jetbrains.rd.ide.model.HoverEventType
import com.jetbrains.rd.ide.model.HyperlinkHighlighterModel
import com.jetbrains.rd.ide.model.HyperlinkHighlightingArgs
import com.jetbrains.rd.ide.model.HyperlinkHighlightingResult
import com.jetbrains.rd.ide.model.HyperlinkNavigateModel
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.IconWithOverlayModel
import com.jetbrains.rd.ide.model.ImageIconModel
import com.jetbrains.rd.ide.model.IndicatorIconModel
import com.jetbrains.rd.ide.model.KernelAwareTextControlId
import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import com.jetbrains.rd.ide.model.LensPoint
import com.jetbrains.rd.ide.model.LineAnnotationStateModel
import com.jetbrains.rd.ide.model.LineMarkerActionEvent
import com.jetbrains.rd.ide.model.LineMarkerActionModel
import com.jetbrains.rd.ide.model.LineMarkerHighlighterModel
import com.jetbrains.rd.ide.model.LineMarkerPosition
import com.jetbrains.rd.ide.model.LxKeyEvent
import com.jetbrains.rd.ide.model.LxKeyEventType
import com.jetbrains.rd.ide.model.LxMouseEvent
import com.jetbrains.rd.ide.model.LxMouseEventType
import com.jetbrains.rd.ide.model.LxPanel
import com.jetbrains.rd.ide.model.LxPoint
import com.jetbrains.rd.ide.model.LxWindowEvent
import com.jetbrains.rd.ide.model.LxWindowEventType
import com.jetbrains.rd.ide.model.MarkupDocumentExtension
import com.jetbrains.rd.ide.model.MarkupTextControlExtension
import com.jetbrains.rd.ide.model.MouseButtonKind
import com.jetbrains.rd.ide.model.MouseEventModel
import com.jetbrains.rd.ide.model.NavigatablesArrayTimestampModel
import com.jetbrains.rd.ide.model.NotificationTimestampModel
import com.jetbrains.rd.ide.model.OccurrenceHighlighterModel
import com.jetbrains.rd.ide.model.OffsetIconModel
import com.jetbrains.rd.ide.model.OpenModeModel
import com.jetbrains.rd.ide.model.OpenWithFocusRequest
import com.jetbrains.rd.ide.model.OriginKind
import com.jetbrains.rd.ide.model.PatchEngineDocumentModel
import com.jetbrains.rd.ide.model.PopupKindModel
import com.jetbrains.rd.ide.model.ProjectFileIconModel
import com.jetbrains.rd.ide.model.ProjectTimestampModel
import com.jetbrains.rd.ide.model.ProjectViewTimestampModel
import com.jetbrains.rd.ide.model.QuickDocElementInfo
import com.jetbrains.rd.ide.model.QuickDocSession
import com.jetbrains.rd.ide.model.RdActiveToolWindow
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdCodeWithMeProject
import com.jetbrains.rd.ide.model.RdContentTabName
import com.jetbrains.rd.ide.model.RdDaemonModel
import com.jetbrains.rd.ide.model.RdDndActionType
import com.jetbrains.rd.ide.model.RdDndOrderType
import com.jetbrains.rd.ide.model.RdDocumentChangeBase
import com.jetbrains.rd.ide.model.RdDocumentId
import com.jetbrains.rd.ide.model.RdDocumentIdWithFileId
import com.jetbrains.rd.ide.model.RdDocumentVersion
import com.jetbrains.rd.ide.model.RdFileEditorCompositeId
import com.jetbrains.rd.ide.model.RdFileEditorId
import com.jetbrains.rd.ide.model.RdFileId
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.RdFileIdOld
import com.jetbrains.rd.ide.model.RdGutterHoverRequest
import com.jetbrains.rd.ide.model.RdMarkupKey
import com.jetbrains.rd.ide.model.RdMarkupModel
import com.jetbrains.rd.ide.model.RdMergeableUsage
import com.jetbrains.rd.ide.model.RdOpenSolution
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdRequestHolder
import com.jetbrains.rd.ide.model.RdRequests
import com.jetbrains.rd.ide.model.RdResetDocumentChange
import com.jetbrains.rd.ide.model.RdRetryResponse
import com.jetbrains.rd.ide.model.RdRetryTimestamp
import com.jetbrains.rd.ide.model.RdSaveAllRequest
import com.jetbrains.rd.ide.model.RdSelectionChangeBase
import com.jetbrains.rd.ide.model.RdShowUsagesSession
import com.jetbrains.rd.ide.model.RdSuccessResponse
import com.jetbrains.rd.ide.model.RdTextRange
import com.jetbrains.rd.ide.model.RdUsageBase
import com.jetbrains.rd.ide.model.RdUsageNavigationData
import com.jetbrains.rd.ide.model.RectangleModel
import com.jetbrains.rd.ide.model.RequestCompositeQuery
import com.jetbrains.rd.ide.model.RequestResponseModel
import com.jetbrains.rd.ide.model.RichTooltipModel
import com.jetbrains.rd.ide.model.RotatedIconModel
import com.jetbrains.rd.ide.model.RowIconModel
import com.jetbrains.rd.ide.model.ScreenPointMouseEvent
import com.jetbrains.rd.ide.model.SessionRequest
import com.jetbrains.rd.ide.model.SettingsModel
import com.jetbrains.rd.ide.model.Solution
import com.jetbrains.rd.ide.model.StringTooltipModel
import com.jetbrains.rd.ide.model.SuccessfulRequestComposite
import com.jetbrains.rd.ide.model.TextControlId
import com.jetbrains.rd.ide.model.TextControlLocation
import com.jetbrains.rd.ide.model.TextControlModel
import com.jetbrains.rd.ide.model.TextFileEditorModel
import com.jetbrains.rd.ide.model.ToolWindowComponentId
import com.jetbrains.rd.ide.model.ToolbarKindModel
import com.jetbrains.rd.ide.model.TooltipProviderModel
import com.jetbrains.rd.ide.model.UndoParametersDocumentExtension
import com.jetbrains.rd.ide.model.UnifiedDiffState
import com.jetbrains.rd.ide.model.VcsGutterMarkHighlighterModel
import com.jetbrains.rd.ide.model.VcsGutterMarkerId
import com.jetbrains.rd.ide.model.VirtualFileArrayTimestampModel
import com.jetbrains.rd.ide.model.VirtualFileTimestampModel
import com.jetbrains.rd.ide.model.VisibleRange
import com.jetbrains.rd.ide.model.altEnterModel
import com.jetbrains.rd.ide.model.asyncActionsModel
import com.jetbrains.rd.ide.model.clipboardModel
import com.jetbrains.rd.ide.model.codeStructureTreeModel
import com.jetbrains.rd.ide.model.codeVisionModel
import com.jetbrains.rd.ide.model.codeVisionSettingsModel
import com.jetbrains.rd.ide.model.colorChooserModel
import com.jetbrains.rd.ide.model.debuggerConsoleInfoModel
import com.jetbrains.rd.ide.model.diffViewer.DiffBeFileEditorModel
import com.jetbrains.rd.ide.model.diffViewer.diffViewersModel
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.fileEditorsModel
import com.jetbrains.rd.ide.model.fileTransmissionModel
import com.jetbrains.rd.ide.model.findUsagesHost
import com.jetbrains.rd.ide.model.fleetRpcModel
import com.jetbrains.rd.ide.model.gatewayCustomizationModel
import com.jetbrains.rd.ide.model.gitModel
import com.jetbrains.rd.ide.model.hostInfoModel
import com.jetbrains.rd.ide.model.hyperlinkHighlightingModel
import com.jetbrains.rd.ide.model.ideFrameSynchronizerModel
import com.jetbrains.rd.ide.model.luxModel
import com.jetbrains.rd.ide.model.quickDocHostModel
import com.jetbrains.rd.ide.model.rdGutterModel
import com.jetbrains.rd.ide.model.remoteFileDownloadModel
import com.jetbrains.rd.ide.model.requestResponseModel
import com.jetbrains.rd.ide.model.settingsModel
import com.jetbrains.rd.ide.model.solutionModel
import com.jetbrains.rd.ide.model.toolWindowModel
import com.jetbrains.rd.ide.model.vcsModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import com.jetbrains.rd.util.lifetime.SequentialLifetimes
import com.jetbrains.rd.util.lifetime.isAlive
import com.jetbrains.rd.util.reactive.AddRemove
import com.jetbrains.rd.util.reactive.IScheduler
import com.jetbrains.rd.util.reactive.ISource
import com.jetbrains.rd.util.reactive.adviseOnce
import com.jetbrains.rd.util.reactive.adviseUntil
import com.jetbrains.rd.util.reactive.hasTrueValue
import com.jetbrains.rd.util.reactive.viewNotNull
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.connection.ClientCertificate
import io.github.safeuq.ideate.client.connection.JoinLink
import io.github.safeuq.ideate.client.kernel.FindInFilesQuery
import io.github.safeuq.ideate.client.kernel.FindInFilesRow
import io.github.safeuq.ideate.client.kernel.FindInFilesScope
import io.github.safeuq.ideate.client.kernel.JsonWithFlows
import io.github.safeuq.ideate.client.kernel.RemoteTopicsLog
import io.github.safeuq.ideate.client.kernel.SearchKernel
import io.github.safeuq.ideate.client.session.EditorScheme.Companion.toArgb
import io.github.safeuq.ideate.client.session.EditorScheme.Companion.toStyle
import io.github.safeuq.ideate.client.session.buildtree.BuildTrees
import io.github.safeuq.ideate.client.session.changes.ChangesViewClient
import io.github.safeuq.ideate.client.session.changes.TICK_ACTIONS
import io.github.safeuq.ideate.client.session.changes.TickLocks
import io.github.safeuq.ideate.client.session.console.ConsoleDocuments
import io.github.safeuq.ideate.client.session.terminal.OpenShellAction
import io.github.safeuq.ideate.client.session.terminal.TerminalFileUrl
import io.github.safeuq.ideate.client.session.terminal.TerminalSessions
import io.github.safeuq.ideate.client.session.terminal.TerminalStartupBackend
import io.github.safeuq.ideate.client.session.terminal.TerminalTabOrigin
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.session.terminal.TerminalTabsStorage
import io.github.safeuq.ideate.client.session.terminal.TerminalTabsStorageMigration
import io.github.safeuq.ideate.client.session.terminal.TerminateQuestion
import io.github.safeuq.ideate.client.session.terminal.terminalEditorPath
import io.github.safeuq.ideate.client.session.terminal.terminalIdOf
import io.github.safeuq.ideate.client.session.terminal.terminateQuestion
import io.github.safeuq.ideate.client.session.terminal.withTerminals
import io.github.safeuq.ideate.client.ui.DiffFolds
import io.github.safeuq.ideate.client.ui.FileReplacement
import io.github.safeuq.ideate.client.ui.FloatingToolbar
import io.github.safeuq.ideate.client.ui.FocusOwner
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.IconJar
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.OPEN_IN_RIGHT_SPLIT
import io.github.safeuq.ideate.client.ui.ReplaceAll
import io.github.safeuq.ideate.client.ui.SPLIT_ICON
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.TextChange
import io.github.safeuq.ideate.client.ui.ToolWindow
import io.github.safeuq.ideate.client.ui.ToolWindowAction
import io.github.safeuq.ideate.client.ui.caretAfterChange
import io.github.safeuq.ideate.client.ui.joinedRanges
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.allowsKeyboardShortcut
import io.github.safeuq.ideate.client.ui.lux.DialogWidths
import io.github.safeuq.ideate.client.ui.lux.LuxFocus
import io.github.safeuq.ideate.client.ui.lux.luxFactor
import io.github.safeuq.ideate.client.ui.lux.toBackendPixels
import io.github.safeuq.ideate.client.ui.placeInFile
import io.github.safeuq.ideate.client.ui.replacementRefused
import io.github.safeuq.ideate.client.ui.replacementsInFile
import io.github.safeuq.ideate.client.ui.terminal.TerminalSplits
import io.github.safeuq.ideate.client.ui.theme.IdeScale
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.UiTheme
import io.github.safeuq.ideate.client.ui.theme.editorShown
import io.github.safeuq.ideate.client.ui.toolWindowButtons
import io.grpc.StatusRuntimeException
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/**
 * Connects to a backend and keeps the Project tree and the open editors in a [StateFlow], creating
 * only the rd models those need (docs/split-protocol.md, "Our own client"). Plain JVM + rd: no UI
 * types here, so the same class can back an Android screen. All rd model access happens on the rd
 * scheduler thread; UI actions are queued onto it.
 */
class ClientSession(
  private val link: JoinLink,
  private val initialFile: String?,
  /** A stored identity to use [link]'s join token again; null makes a new one. */
  private val identity: ClientCertificate? = null,
  /** Where this project's open editors are kept between connections; null keeps none. */
  private val savedEditors: OpenEditors.Slot? = null,
  /**
   * The project to show, e.g. `/data/data/com.termux/files/home/IdeaProjects/commons`. One backend
   * serves all its projects over one connection, each a solution; the JetBrains Client opens a
   * window per solution, Ideate shows this one. Null: the first solution.
   */
  private val project: String? = null,
  /**
   * After a reconnect, the Project tree rows that were open, by file path: each opens again when
   * its row arrives, so the tree looks as it did. Empty: only the project root opens.
   */
  private val expandedPaths: Set<String> = emptySet(),
  /** After a reconnect, the path of the row that was selected; it is selected again. */
  private val selectedPath: String? = null,
  /** False while the app is in the background; the wire checks nothing then (SplitWire). */
  private val inForeground: () -> Boolean = { true },
  /**
   * Called on the connect thread once the backend has accepted the connection, with the identity it
   * accepted.
   */
  /**
   * The backend asked to show another project, e.g. after a row of the project widget's popup: its
   * host path.
   */
  private val onProjectSwitch: (hostPath: String) -> Unit = {},
  /**
   * Another session's connection to show [project] on, next to that session's project: the backend
   * lists every open project on one connection. Null opens a connection for this session.
   */
  private val sharedConnection: BackendConnection? = null,
  /** The exit answers kept by "Don't ask again" ([ExitChoices]); null keeps none. */
  private val exitChoices: StoredText? = null,
  /** The host as Ideate names it, e.g. `ssh:me@build.example`; null: not known. */
  private val address: () -> String? = { null },
  /** [SearchKernel.start]; a test starts one that it answers itself. */
  private val startKernel:
    (FleetRpcModel, Lifetime, IScheduler, String, String, (String) -> Unit) -> SearchKernel =
    SearchKernel::start,
  private val onAccepted: (ClientCertificate) -> Unit = {},
) {
  /** The connection; one per session until every open project shares one (shared-connection.md). */
  internal val connection =
    sharedConnection ?: BackendConnection(link, identity, inForeground, ::log)
  private val lifetimeDefinition = connection.lifetime.createNested()
  private val lifetime: Lifetime = lifetimeDefinition
  private val mutableState =
    SettledState(
      MutableStateFlow(
        SessionState(
          documentationOptions = savedEditors?.documentationOptions() ?: DocumentationOptions(),
          previewDefaults = savedEditors?.previewDefaults() ?: PreviewDefaults(),
        ),
      ),
      onNewTabs = { tabs, areRenamed ->
        onRd {
          placePreviews(tabs, areRenamed)
          closeTabsOverLimit(tabs.mapTo(mutableSetOf()) { it.path })
        }
      },
    )
  val state: StateFlow<SessionState> = mutableState
  private val mutableLogLines = MutableStateFlow(emptyList<String>())

  /** The last 200 log lines. Not in [state]: each line would compose the whole screen again. */
  val logLines: StateFlow<List<String>> = mutableLogLines

  init {
    LIVE += this
  }

  private val scheduler: IScheduler?
    get() = connection.scheduler

  // Touched only on the rd scheduler thread.
  private val schemes = mutableMapOf<String, ColorsSchemeModel>()
  private val documentPaths = mutableMapOf<Int, String>()

  /**
   * The VFS URL of each tab whose file is not on the local file system, e.g.
   * `jrt:///…/25.0.5!/java.base/java/lang/String.class` for the path `/…/25.0.5!/java.base/…`: the
   * backend's findFile looks a bare path up on the local file system only (row 149).
   */
  private val tabUrls = mutableMapOf<String, String>()
  private val documentTexts = mutableMapOf<RdDocumentId, String>()
  private val documentHighlights = mutableMapOf<RdDocumentId, DocumentMarks>()

  /** Of each markup of a document, the highlighters that wait for its text. */
  private val heldHighlighters = mutableMapOf<RdDocumentId, MutableList<HeldHighlighters>>()
  /** Until then new errors wait, in every document; see [errorsWait]. */
  private var errorsWaitUntilNanos = System.nanoTime()
  private var errorsShownLater: ScheduledFuture<*>? = null
  private val loadedChildren = mutableSetOf<Int>()

  /**
   * The ids of Project rows that went while open or selected, by path and name, and when
   * (`System.nanoTime`): a row that moves (another sort order) goes and comes back with a new id,
   * and stays open and selected. One of several selected rows only within [ROW_MOVES_MS]: a file
   * made later with a deleted one's name isn't selected.
   */
  private val removedRows = mutableMapOf<Pair<String, String>, Pair<Int, Long>>()

  /** The selected Project row that went last, for [restoreSelection]. */
  private var goneRow: TreeNode? = null

  /** The id of a Project row that went, and of the row [restoreSelection] selected for it. */
  private var restoredRow: Pair<Int, Int>? = null

  /**
   * True once the project of a session that joined another session's connection was closed. Such a
   * session is not used again: a project opened again gets a new one ([ConnectController]).
   */
  @Volatile
  var projectClosed = false
    private set

  /**
   * Rows under Expand Selected: a row arriving under one opens too. Cleared when the user opens or
   * closes a row, so later rows (a new file) don't open by themselves.
   */
  private val expandingAll = mutableSetOf<Int>()
  private val unhandledChangeKinds = mutableSetOf<String>()
  /** Documents whose markup changed since the last publish; see [publishMarkupLater]. */
  private val markupChanged = mutableSetOf<RdDocumentId>()
  // Discards what comes after [stop]: the backend goes on sending until the connection ends.
  // Internal for tests, which wait for it: FakeBackend.settleAfter.
  internal val markupTimer =
    ScheduledThreadPoolExecutor(
      1,
      { runnable -> Thread(runnable, "markup-publish").apply { isDaemon = true } },
      ThreadPoolExecutor.DiscardPolicy(),
    )
  // Volatile: also read on the UI thread, so a shortcut with no project passes on at once (row
  // 137).
  @Volatile
  private var projectId: RdProjectId? = null
    set(value) {
      field = value
      // The screen restores the tool window layout once it knows the project.
      updateProject { it.copy(projectId = value?.value) }
    }

  private var solution: Solution? = null
  /** The last project's exit customization while its question is open ([askUserAboutClosing]). */
  private var exitModel: GatewayCustomizationModel? = null

  /** Quits the app once the exit question lets it ([exitApplication]); null: only leaves. */
  private var quit: (() -> Unit)? = null

  /** [exitApplication] is asking, or was answered yes; false again after a Cancel. */
  private var exiting = false

  /** The answer that ended the session also stops the backend ("Close and Stop"). */
  @Volatile
  var stopsBackend = false
    private set

  /** The open project's backend Settings pages (row 157); null with no project. */
  var remoteSettings: RemoteSettings? = null
    private set

  /** The shown solution's lifetime: ends when the backend removes it. */
  private var shownSolutionLifetime: Lifetime? = null
  private var vfs: VfsModel? = null
  /** Whether a file can be changed, by its backend id; rd thread only. */
  private val writable = mutableMapOf<Int, Boolean>()
  private var permissions: UserPermissionModel? = null
  /** `ThinClientWritingRequestManager.pendingRequests`: files already asked for. */
  private val writingRequests = mutableSetOf<RdFileId>()
  private var pane: RdProjectViewAsyncPane? = null
  /** For the Lux components that panes and popups name by id. */
  private var luxProtocol: IProtocol? = null
  /** The backend's `HostIdeInfo` (its `rdMachineId` names stored terminal folders). */
  @Volatile private var hostInfo: HostInfoModel? = null

  /**
   * The backend machine's id: stored terminal folders on it are `/$tcp.ij/rd-<id>-posix<path>`.
   * Null until the backend sent it.
   */
  internal val rdMachineId: String?
    get() = hostInfo?.hostIdeInfo?.valueOrNull?.rdMachineId

  private val projectViews =
    ProjectViewPanes(
      { icon -> iconPaths(icon).firstOrNull() },
      { id -> luxProtocol?.luxModel?.components?.get(id) },
      ::log,
    ) { views ->
      updateProjectViews { it.withPanes(views) }
    }
  private val toolWindows =
    BackendToolWindows({ icon -> iconPaths(icon).firstOrNull() }) { windows ->
      mutableState.update {
        it.copy(
          toolWindowsState =
            it.toolWindowsState.copy(
              toolWindows =
                windows.withDebug(it.debug).withDocumentation(it.documentationWindow != null),
            ),
        )
      }
    }
  /**
   * Toolbars being loaded for backend tool windows: the menu serial and the window, e.g. Gradle.
   */
  private val toolbarSerials = mutableMapOf<Int, String>()
  /** Who waits for the items of a hint's toolbar, by its [menuSerials] number; rd thread only. */
  private val hintToolbars = mutableMapOf<Int, (List<MenuEntry>) -> Unit>()
  /** The menu serial of the Commit window's toolbar being loaded; rd thread only. */
  private var changesToolbarSerial = 0
  /** The changes list's open context menu, by its [menuSerials] number. */
  private var changesMenuSerial = 0
  private val backendViews: BackendToolWindowViews =
    BackendToolWindowViews(
      { icon -> iconPaths(icon).firstOrNull() },
      { actions -> connection.backendActionIds.registerActions(actions) },
      loadToolbar = { windowId, groupId, place, timestamps ->
        val serial = menuSerials.incrementAndGet()
        toolbarSerials[serial] = windowId
        actionMenus?.show(serial, groupId, place, timestamps, once = true)
      },
      publish = { views -> updateToolWindows { it.copy(backendViews = views) } },
      loadHeader = { windowId, kind, actions, timestamps ->
        actionMenus?.listed(actions, kind.place, timestamps) { entries ->
          backendViews.headerLoaded(
            windowId,
            kind,
            afterEach(entries) { refreshHeaderSoon(windowId) },
          )
        }
      },
      showRequested = { windowId, show, focus ->
        if (show) toolWindowAfterMainMenu(windowId)
        updateToolWindows {
          it.copy(
            showRequest =
              ShowRequest(
                windowId,
                (it.showRequest?.serial ?: 0) + 1,
                show,
                focus && !isComingToFront,
              ),
          )
        }
      },
      luxComponent = { id -> luxProtocol?.luxModel?.components?.get(id) },
      log = ::log,
    )
  private var runToolbar: RunToolbar? = null
  /** The selected problem's quick fixes (`ProblemsViewApi`); rd thread only. */
  private var problemQuickFixes: ProblemQuickFixes? = null
  private var projectWidget: ProjectWidget? = null

  private val mutableConnectionDetails = MutableStateFlow<ConnectionDetails?>(null)

  /**
   * The connection widget's popup. Apart from [state]: the backend sends its load and memory all
   * the time, and only the open popup reads them.
   */
  val connectionDetails: StateFlow<ConnectionDetails?> = mutableConnectionDetails
  /** Host path to solution of every open project; rd thread only. */
  private val openSolutions = mutableMapOf<String, Solution>()
  private val statusWidgets =
    StatusBarWidgets({ icon -> iconPaths(icon).firstOrNull() }) { widgets ->
      mutableState.update { it.copy(statusWidgets = widgets) }
    }
  private val breadcrumbs =
    Breadcrumbs(
      { icon -> iconPaths(icon).firstOrNull() },
      publish = { crumbs ->
        // The selection stays while the bar has the keyboard (`NavBarService.contextItems`).
        mutableState.update { state ->
          state.copy(
            breadcrumbs = crumbs,
            crumbBar = state.crumbBar?.takeIf { it.hasKeyboard },
          )
        }
      },
      log = ::log,
    )
  /** Asks for the breadcrumbs again this long after the caret stops moving. */
  private var breadcrumbRefresh: java.util.concurrent.ScheduledFuture<*>? = null
  private var openedFileFollow: java.util.concurrent.ScheduledFuture<*>? = null
  /** The backend's `CodeWithMeExternalSystemNotificationModel.isNotificationVisible`. */
  private var projectRefreshVisible = false
  private var floatingToolbarRequest = 0
  /** The file tab the floating toolbar was last asked for. */
  private var floatingToolbarsAskedFor: String? = null
  private var backgroundTasks: BackgroundTasks? = null
  private var fileDownloads: FileDownloads? = null
  private var fileOffers: FileOffers? = null
  private val compositeIds = mutableMapOf<String, RdFileEditorCompositeId>()

  /**
   * The backend's newest composite for each file, from `backendDeferredComposites`, which comes
   * before the file's text control. Also for a file the backend opened itself whose path is not
   * known yet (Search Everywhere into a new file, row 112: Long.java got composite 3 while the
   * guess from its text control named another, so every action was held).
   */
  private val newestComposites = mutableMapOf<RdFileId, RdFileEditorCompositeId>()
  /** The composites that haven't ended. */
  private val liveComposites = mutableSetOf<RdFileEditorCompositeId>()
  /**
   * The composites of the files open in several windows: [compositeIds] has the one of the current
   * window.
   */
  private val windowComposites = mutableMapOf<EditorTab, RdFileEditorCompositeId>()
  /** The new window of a split, by path, until its composite is known. */
  private val splitRequests = mutableMapOf<String, Int>()
  /** Editors the backend opened itself, by `RdFileIdNew.backendId`, until their path is known. */
  private val unnamedComposites = mutableMapOf<Int, RdFileEditorCompositeId>()
  /**
   * The tabs' order: files in the order they were asked to open, the reopened ones first in their
   * saved order. Tabs appear as their documents arrive, which can be in any order.
   */
  private val tabOrder = mutableListOf<String>()
  /** Saved editors still being reopened; [saveEditors] waits for them so it doesn't drop any. */
  private val reopening = mutableSetOf<String>()
  /**
   * Saved carets of reopened files, put back once each file's edit session is ready: the caret
   * offset and the selection's other end (equal when nothing is selected) in the file's text.
   */
  private val caretsToRestore = mutableMapOf<String, (String) -> Pair<Int, Int>>()
  /** Runs once the file's edit session has its text, and its saved caret if there is one. */
  private val whenEditable = mutableMapOf<String, (EditSession) -> Unit>()
  /** Saved scroll of those files: dp from the view's top to the caret line's top. */
  private val scrollsToRestore = mutableMapOf<String, Int>()
  /** The same for a file's editors in its other windows, by [windowComposites]. */
  private val windowCaretsToRestore = mutableMapOf<EditorTab, WorkspaceTab>()
  /** A restored caret's scroll with the [EditorFile.caretToShow] it belongs to. */
  private val scrollsRestored = mutableMapOf<ShownEditor, Pair<Int, Int>>()
  /** The files whose [caretsToRestore] scrolls only when needed. */
  private val caretsToMakeVisible = mutableSetOf<String>()
  /** The [EditorFile.caretToShow] that did. */
  private val caretsMadeVisible = mutableMapOf<ShownEditor, Int>()
  /** Where each shown editor's caret line is, as the view reported it (dp below its top). */
  private val caretsFromTop = mutableMapOf<EditorTab, Int>()
  /** What each editor last showed, for [SavedScreen]; read on the main thread. */
  internal val viewPlaces = ConcurrentHashMap<EditorTab, ViewPlace>()
  /** How often each file's caret was put back, for [EditorFile.caretToShow]. */
  private val caretsRestored = mutableMapOf<String, Int>()
  /** [caretsRestored] when it was last this editor's: the file's other window doesn't scroll. */
  private val restoredIn = mutableMapOf<ShownEditor, Int>()
  private var saveScheduled = false
  private val editSessions = mutableMapOf<RdDocumentId, EditSession>()
  private val savedTexts = SavedTexts { path, onRead -> readFile(path) { onRead(it?.text) } }
  private val offlineEditNotice =
    OfflineEditNotice(
      later = { delayMillis, action ->
        markupTimer.schedule({ onRd(action) }, delayMillis, TimeUnit.MILLISECONDS)
      },
      show = { paths -> updateConnection { it.copy(editedWhileDisconnected = paths) } },
    )
  /** The backend's analysis state per document (`RdMarkupModel.daemon`). */
  private val daemonStates = mutableMapOf<RdDocumentId, DaemonStatus>()
  /** The colours of each open file's tab; see [followTabColors]. */
  private val tabColors = mutableMapOf<RdDocumentId, TabColors>()
  /** Where [daemonStates] come from, for [setInspectionsLevel]. */
  private val daemonModels = mutableMapOf<RdDocumentId, RdDaemonModel>()
  /** Console documents (Run, Build Output): text from patches only, no edit session. */
  private val consoles = ConsoleDocuments { reason -> log("Console out of step: $reason") }
  /** What follows each console's links, by the console's kernel editor id. */
  private val consoleLinks = mutableMapOf<String, HyperlinkNavigateModel>()
  /**
   * Backend patches for a document that arrived before its editor existed (normally the editor
   * comes first).
   */
  private val earlyPatches = mutableMapOf<RdDocumentId, MutableList<RdPatch>>()
  private val commands
    get() = connection.commands

  /** Documents whose editor is another open project's; their text is that project's session's. */
  private val foreignDocuments = mutableSetOf<RdDocumentId>()

  /**
   * Documents whose text control is not an editor tab, e.g. the Commit window's message box (kind
   * Unknown): the backend draws them in a Lux panel, so they get no tab.
   */
  private val untabbedDocuments = mutableSetOf<RdDocumentId>()

  /**
   * Files whose tab was closed here, until the backend drops their document or opens an editor of
   * them again: what still comes for them, e.g. their colours, would bring the tab back.
   */
  private val closedFiles = mutableSetOf<RdFileId>()

  /** The breakpoint expression editors' documents (issue 444); rd thread only. */
  val expressionEditors = ExpressionEditors {
    requireNotNull(connection.clientId) {
      "No client id: the backend hasn't accepted this client's certificate yet"
    }
  }
  /** Diff viewers' sides and their `kind Diff` text controls, which come in either order. */
  private val diffPairing = DiffPairing()
  /** Each diff tab's editor id (its `DiffBeFileEditorModel`), by the tab's path. */
  private val diffEditorIds = mutableMapOf<String, RdFileEditorId>()
  /** The same for the pictures' tabs. */
  private val pictureEditorIds = mutableMapOf<String, RdFileEditorId>()

  /**
   * Each composite's text editor id as the backend gives it in `FileEditorCompositeModel.editors`
   * (pending row 101). Until the model arrives, [textEditorIdOf] guesses it from the composite.
   */
  private val textEditorIds = mutableMapOf<RdFileEditorCompositeId, RdFileEditorId>()

  private fun textEditorIdOf(compositeId: RdFileEditorCompositeId) =
    textEditorIds[compositeId] ?: EditorIdentity.textEditorId(compositeId)

  /**
   * The painted panels (`BeneluxView`s) of each diff tab and each [PictureFile.Painted] by Lux id,
   * by the tab's path; rd thread only.
   */
  private val diffPanels = mutableMapOf<String, MutableMap<Int, LuxPanelHost>>()

  /** The editors the backend paints whole, e.g. a diagram; a split tab has one for each window. */
  private val paintedEditors = mutableMapOf<RdFileEditorCompositeId, PaintedEditor>()

  /** [panel], what [view] shows, is null until the backend has sent it. */
  private class PaintedEditor(
    var path: String,
    val view: BeneluxView,
    var panel: LuxDialog? = null,
  )

  private val editorStrips =
    EditorStrips(
      { luxId -> luxProtocol?.luxModel?.components?.get(luxId) as? LxPanel },
      ::log,
      ::publishEditorStrips,
    )

  /** By path; a file with two composites shows the newest one's, as its edit session does. */
  private fun publishEditorStrips() {
    val byPath =
      newestComposites.entries
        .mapNotNull { (fileId, compositeId) ->
          val path = (fileId as? RdFileIdNew)?.let { documentPaths[it.backendId] }
          path?.let { it to editorStrips.of(compositeId) }
        }
        .filter { (_, strips) -> strips.isNotEmpty() }
        .toMap()
    val byWindow = windowComposites.mapValues { (_, compositeId) -> editorStrips.of(compositeId) }
    mutableState.update {
      if (it.editorStrips == byPath && it.windowStrips == byWindow) it
      else it.copy(editorStrips = byPath, windowStrips = byWindow)
    }
  }

  /** The untabbed documents with an edit session, by [embeddedEditorKey] of their text control. */
  private val embeddedKeys = mutableMapOf<RdDocumentId, String>()
  /**
   * The [embeddedEditorKey] of the embedded editor that has the focus; null for the main editor.
   */
  private var focusedEmbedded: String? = null
    set(value) {
      if (value != field) {
        // As IntelliJ's LookupImpl: the list closes when its editor loses the focus.
        completion?.cancel()
        field?.let(::embeddedSession)?.selectTab()
      }
      field = value
      selectFocusedSide()
      mutableState.update { it.copy(focusedEmbedded = value) }
    }

  /** Typing goes to the diff side or preview that has the focus, also after its file got a tab. */
  private fun selectFocusedSide() {
    val (documentId, side) = sideOf(focusedEmbedded) ?: return
    editSessions[documentId]?.takeIf { it.hasEditor(side.controlId) }?.select(side.controlId)
  }

  /**
   * An embedded editor (e.g. the commit message box) took or lost the focus: while [key] is set,
   * typing, keys, caret moves and undo go to its edit session instead of the selected tab's.
   */
  fun focusEmbedded(key: String?) = onRd { focusedEmbedded = key }

  /** The embedded editor [key] left the screen (its window hidden): it no longer takes the keys. */
  fun embeddedEditorLeft(key: String) = onRd {
    if (focusedEmbedded == key) focusedEmbedded = null
  }

  private var requestIds
    get() = connection.requestIds
    set(value) {
      connection.requestIds = value
    }

  /** The backend's retry timestamp; it comes with every `RdRetryResponse`. */
  private var retryTimestamp
    get() = connection.retryTimestamp
    set(value) {
      connection.retryTimestamp = value
    }

  private var fleet: FleetRpc? = null

  /** The shown project's kernel id, e.g. "m3nniruk9k7j4qsibjui", which Fleet RPC names it by. */
  private var kernelProjectId: String? = null
  private var completion: Completion? = null
  private val parameterInfo =
    ParameterInfo({ shown -> mutableState.update { it.copy(parameterInfo = shown) } }, ::log)

  /**
   * Opens a terminal tab (a shell on the backend); it shows up in [SessionState.terminals]. A row
   * of New Predefined Session ▾ gives its [shellCommand] and [tabName]; [origin] is the tab it was
   * opened from.
   */
  fun openTerminal(
    shellCommand: List<String>? = null,
    tabName: String? = null,
    origin: TerminalTabOrigin? = null,
  ) = onRd {
    checkNotNull(terminalSessions) { "No project yet" }.open(shellCommand, tabName, origin)
  }

  /**
   * New Predefined Session ▾'s rows: the shells on the backend's machine, none without IJent; null
   * when a stat failed. Soft path, as JetBrains Client's coroutine logs its failure and shows no
   * list: the log says why.
   */
  internal suspend fun detectTerminalShells(): List<OpenShellAction>? {
    val sessions = checkNotNull(terminalSessions) { "No project yet" }
    return try {
      sessions.detectShells()
    } catch (closed: kotlinx.coroutines.CancellationException) {
      throw closed
    } catch (failure: Exception) {
      log("Terminal: the shells weren't found: $failure")
      null
    }
  }

  /**
   * The Terminal window was shown: the first show restores the stored tabs, then a tab opens if
   * there is none ([TerminalSessions.toolWindowShown]). Off the rd thread: the first show can wait
   * up to 2 s for the backend's stored tabs.
   */
  fun terminalToolWindowShown() {
    val terminals = terminalSessions ?: return
    terminalThread("Terminal tabs restore") { terminals.toolWindowShown() }
  }

  /** Android ends the app on an exception no one catches; a terminal's failure must not. */
  private fun terminalThread(name: String, work: () -> Unit) =
    thread(name = name, isDaemon = true) {
      try {
        work()
      } catch (failure: Exception) {
        log("$name failed: ${failure::class.simpleName}")
      }
    }

  /** The Terminal window's tabs are now in the order of [ids]. */
  fun orderTerminals(ids: List<String>) {
    terminalSessions?.order(ids)
  }

  /** Terminal tab [id] became selected; a restored tab starts then. */
  fun selectTerminal(id: String) = onRd { terminalSessions?.select(id) }

  /**
   * [projectId]'s stored terminal tabs in the workspace file JetBrains Client shares, with the
   * one-time move of the backend's tabs; null without a workspace file or project id.
   */
  private fun terminalTabsStorage(projectId: String?, rdMachineId: () -> String?) =
    projectId?.let { id ->
      savedEditors?.let { slot ->
        TerminalTabsStorage(
          read = { slot.readTerminalTabs(id) },
          write = { tabs -> slot.saveTerminalTabs(id, tabs) },
          migration =
            TerminalTabsStorageMigration(
              attempted = {
                slot.readProjectProperty(
                  id,
                  TerminalTabsStorageMigration.MIGRATION_ATTEMPTED_KEY,
                ) == "true"
              },
              markAttempted = {
                slot.saveProjectProperty(
                  id,
                  TerminalTabsStorageMigration.MIGRATION_ATTEMPTED_KEY,
                  "true",
                )
              },
              isConnected = { findKernel != null },
              backendTabs = { checkNotNull(findKernel) { "No kernel" }.terminalStoredTabs() },
              rdMachineId = rdMachineId,
              log = ::log,
            ),
        )
      }
    }

  /**
   * `WelcomeScreenFeatureApi.onClick`: runs a welcome feature, e.g. "Open.File", on the backend, as
   * JetBrains Client's `featureButtonOnClick` does.
   */
  fun welcomeFeatureClick(featureKey: String) = onRd {
    val projectId = checkNotNull(kernelProjectId) { "No kernel project id" }
    checkNotNull(fleet) { "No Fleet RPC" }
      .call(
        WELCOME_FEATURE_API,
        "onClick",
        buildJsonObject {
          put("projectId", buildJsonObject { put("id", projectId) })
          put("featureKey", featureKey)
        },
      )
  }

  private val mutableBackendBalloons = MutableStateFlow<List<BackendBalloon>>(emptyList())

  /** The balloons the backend shows at a place, oldest first. */
  val backendBalloons: StateFlow<List<BackendBalloon>> = mutableBackendBalloons.asStateFlow()

  /** A click on the link to [url]: the backend's listener acts, nothing opens here. */
  fun popupLink(page: PopupHtml, url: String) = onRd {
    page.viewer.linkClicked.fire(HyperlinkEventModel(url, url))
  }

  fun hideBalloon(balloon: BackendBalloon) = onRd { backendPopups?.hideBalloon(balloon) }

  private val mutableBackendHints = MutableStateFlow<List<BackendHint>>(emptyList())

  /** The hints the backend's `HintManager` shows, oldest first. */
  val backendHints: StateFlow<List<BackendHint>> = mutableBackendHints.asStateFlow()

  fun hideHint(hint: BackendHint) = onRd { backendPopups?.hideHint(hint) }

  /**
   * [loaded] gets a hint's toolbar, and again with each link's text: an action that makes its own
   * component (`CustomComponentAction`) has none in its presentation. The link closes the hints as
   * well (`HideCoverageInfoAction`).
   */
  private fun withLinkTexts(
    entries: List<MenuEntry>,
    place: String,
    loaded: (List<MenuEntry>) -> Unit,
  ) {
    loaded(entries)
    val project = projectId ?: return
    val actions = luxProtocol?.asyncActionsModel ?: return
    val shown = entries.toMutableList()
    for ((index, item) in entries.withIndex()) {
      if (item !is MenuItem || item.label.isNotEmpty()) continue
      val request =
        ActionComponentRequest(item.id ?: continue, place, connection.nextFactoryId(), project)
      actions.getComponent.start(lifetime, request).result.advise(lifetime) {
        val answer = runCatching { it.unwrap() }
        val control = answer.getOrNull()
        val link = ((control as? BeContextActionBehavior)?.content ?: control) as? BeLink
        if (link == null) {
          val got = control?.let { it::class.simpleName } ?: answer.exceptionOrNull()?.message
          log("A hint's button without a text, ${item.id}: $got")
          return@advise
        }
        shown[index] =
          item.copy(
            label = link.content,
            iconPath = null,
            onClick = {
              item.onClick()
              backendHints.value.forEach(::hideHint)
            },
          )
        loaded(shown.toList())
      }
    }
  }

  /** The notifications on this project's screen. */
  val balloons = BalloonLayout()

  /** Which panel the backend paints has the focus, across this session's tool windows and pages. */
  val luxFocus = LuxFocus { state.value }

  /** What the Notifications tool window lists. */
  val notifications =
    NotificationsModel(
      balloons,
      onSettings = { group ->
        openSettingsWindow(SettingsOpen(SettingsTree.NOTIFICATIONS, option = group))
      },
    ) {
      val path = state.value.project.shownProject
      address()?.let { host -> path?.let { HostProject(host, it) } }
    }

  /** Shows tool window [windowId], the same request the backend's "activate tool window" makes. */
  fun showToolWindow(windowId: String, focus: Boolean = false) = updateToolWindows {
    it.copy(
      showRequest = ShowRequest(windowId, (it.showRequest?.serial ?: 0) + 1, focus = focus),
    )
  }

  /**
   * Closes the Terminal window's tabs [ids]. Each one whose process still runs asks first, on its
   * own (`TerminalTabCloseListener.closeQuery`).
   */
  fun closeTerminals(ids: List<String>) {
    val sessions = checkNotNull(terminalSessions) { "No project yet" }
    terminalThread("Terminal close check") {
      for (id in ids) {
        val path = terminalEditorPath(id)
        val title = sessions.tab(id)?.currentTitle.takeIf { sessions.shouldConfirmClosing(id) }
        askOrClose(listOf(path), if (title == null) emptyMap() else mapOf(path to title))
      }
    }
  }

  private fun askOrClose(paths: List<String>, running: Map<String, String>) {
    val question = terminateQuestion(paths, running)
    // A terminal can't be disconnected: DISCONNECT terminates it (`TerminateRemoteProcessDialog`).
    if (question == null || processClose() != ProcessClose.ASK)
      return onRd { paths.forEach { closeNow(it) } }
    // Asked to close again while the question waits: still one question.
    mutableState.update {
      if (question in it.terminateQuestions) it
      else it.copy(terminateQuestions = it.terminateQuestions + question)
    }
  }

  /** A test's own [runningTerminals]. */
  internal var runningTerminalsForTest: (() -> List<String>)? = null

  /**
   * Finds the full titles of the terminals, in the window and the editor, whose processes still
   * run; null when there are no terminals.
   */
  private fun runningTerminals(): (() -> List<String>)? {
    runningTerminalsForTest?.let {
      return it
    }
    val terminals =
      mutableState.value.terminals.ifEmpty {
        return null
      }
    val sessions = terminalSessions ?: return null
    val connected = !connection.disconnected.value
    return {
      // Together, as `collectTabTitlesToConfirm`: each check can take seconds.
      terminals
        .parallelStream()
        .filter { sessions.shouldConfirmClosing(it.id, connected) }
        .toList()
        .mapNotNull { sessions.tab(it.id)?.fullTitle }
    }
  }

  /** What waits for the answer to [TerminateQuestion.closesProject]'s question. */
  private var afterTermination: (() -> Unit)? = null
  private var terminationConfirmedNanos: Long? = null

  /**
   * `TerminalProcessesClosingNotifier.canClose`: the shown project or the app is to close. One
   * question names all terminals whose processes still run; [close] runs on the rd thread once the
   * user agrees, or at once when none does. A yes holds for a minute, e.g. when the backend's
   * question is cancelled after it.
   *
   * shortcut: no "Checking Running Terminal Processes" progress; add it if the check is seen to
   * take long (`ps` gives up after 10 s).
   */
  private fun confirmTermination(close: () -> Unit) {
    val confirmed = terminationConfirmedNanos
    if (confirmed != null && System.nanoTime() - confirmed < TERMINATION_CONFIRMED_NANOS)
      return close()
    val find = runningTerminals() ?: return close()
    terminalThread("Terminal close check") {
      val titles =
        try {
          find()
        } catch (failure: Exception) {
          onRd(::cancelExit)
          throw failure
        }
      onRd {
        if (titles.isEmpty() || processClose() != ProcessClose.ASK) return@onRd close()
        afterTermination = close
        val question = TerminateQuestion(titles, emptyList(), emptyList(), closesProject = true)
        // Asked to close again while the question waits: still one question.
        mutableState.update { state ->
          val others = state.terminateQuestions.filterNot { it.closesProject }
          state.copy(terminateQuestions = others + question)
        }
      }
    }
  }

  private fun processClose(): ProcessClose =
    ExitChoices.processClose(exitChoices)
      ?: solution?.projectId?.value?.let { savedEditors?.processClose(it) }
      ?: ProcessClose.ASK

  /**
   * The answer to [question]: Terminate closes the running tabs too. [doNotAsk]: the "Don't ask
   * again" box was ticked; nothing is kept on Cancel (`LEAVE_RUNNING`).
   */
  fun answerTerminate(question: TerminateQuestion, terminate: Boolean, doNotAsk: Boolean) = onRd {
    if (terminate && doNotAsk) ExitChoices.writeProcessClose(exitChoices, ProcessClose.TERMINATE)
    mutableState.update { it.copy(terminateQuestions = it.terminateQuestions - question) }
    if (question.closesProject) {
      val close = afterTermination
      afterTermination = null
      if (terminate) {
        terminationConfirmedNanos = System.nanoTime()
        close?.invoke()
      } else cancelExit()
      return@onRd
    }
    (if (terminate) question.onTerminate else question.onCancel).forEach(::closeNow)
  }

  @Volatile private var debugSessions: DebugSessions? = null
  /** Kept here too: after a reconnect the view shows before [debugSessions] is there. */
  @Volatile private var debugThreadsShown = false
  @Volatile private var inlineValuesShown = false

  private fun startDebugSessions(kernel: SearchKernel, projectId: String, lifetime: Lifetime) {
    kernel.debugSessions { apis, kernelProjectId ->
      val sessions =
        DebugSessions(
          apis,
          kernelProjectId,
          this,
          { showToolWindow(DEBUG_WINDOW) },
          ::log,
          savedEditors?.showLibraryFrames(projectId) == true,
          savedEditors?.readWatches(projectId).orEmpty(),
          { name, watches -> savedEditors?.saveWatches(projectId, name, watches) },
          savedEditors?.readInlineWatches(projectId).orEmpty(),
          { savedEditors?.saveInlineWatches(projectId, it) },
          ::pathOf,
          savedEditors?.memoryAgent(projectId) == true,
          savedEditors?.readPinnedMembers(projectId).orEmpty(),
          { savedEditors?.savePinnedMembers(projectId, it) },
        )
      debugSessions = sessions
      connection.debugSessions[projectId] = sessions
      lifetime.onTermination { connection.debugSessions.remove(projectId, sessions) }
      sessions.watch(debugThreadsShown)
      showsValuesInline = savedEditors?.showValuesInline(projectId) != false
      sessions.showInline(inlineValuesShown && showsValuesInline)
      launch {
        sessions.state.collect { debug ->
          mutableState.update {
            it.copy(
              debug = it.debug.withSessions(debug),
              toolWindowsState =
                it.toolWindowsState.copy(
                  toolWindows = it.toolWindowsState.toolWindows.withDebug(debug),
                ),
            )
          }
        }
      }
      launch { followExecutionPoint(sessions) }
      launch {
        sessions.state
          .map { it.tabs }
          .distinctUntilChangedBy { tabs ->
            tabs.map { Triple(it.id, it.stopped, it.pause?.position) }
          }
          .collect { tabs -> onRd { evaluateDialog.follow(tabs) } }
      }
      launch {
        // After a reconnect the field shows before its session is known again.
        sessions.state.first { debug -> debug.tabs.any { it.pause != null } }
        onRd { if (mutableState.value.debug.evaluateEditor == null) openEvaluateEditor() }
      }
      sessions.follow()
    }
  }

  /** Runs [action] on the rd thread after [millis]. */
  private fun later(millis: Long, action: () -> Unit) {
    kotlinx.coroutines.CoroutineScope(ended + Dispatchers.Default).launch {
      delay(millis)
      onRd(action)
    }
  }

  /** `XDebuggerExecutionPointManager`: the selected session's line, opened and marked. */
  private suspend fun followExecutionPoint(sessions: DebugSessions) {
    try {
      sessions.state
        .map { it.selectedTab?.let { tab -> tab.pause?.let { pause -> tab.id to pause } } }
        .distinctUntilChangedBy { at ->
          at?.let { (id, pause) -> listOf(id, pause.context, pause.position, pause.chosen) }
        }
        .collectLatest { at ->
          val pause = at?.second
          val position = pause?.position
          if (pause == null || position == null) {
            // A step resumes and pauses at once: the band must not flicker (25 ms, as IntelliJ).
            delay(25)
            onRd { showExecutionPoint(null, true) }
          } else onRd { showExecutionPoint(position, pause.isTopFrame) }
        }
    } finally {
      updateDebug { it.copy(executionPoint = null) }
    }
  }

  /** The position being shown, for a file whose path is still asked for; rd thread only. */
  private var executionPosition: DebugPosition? = null

  /** `ExecutionPositionNavigator`: a file that isn't open comes as a preview (`usePreviewTab`). */
  internal fun showExecutionPoint(position: DebugPosition?, isTopFrame: Boolean) {
    executionPosition = position
    if (position == null) return updateDebug { it.copy(executionPoint = null) }
    val fileId =
      fileIdOf(position.fileId) ?: return log("Debug: a frame's file id is of another kind")
    fun show(path: String) {
      updateDebug {
        it.copy(executionPoint = ExecutionPoint(path, position.line, isTopFrame))
      }
      openAt(path, makeVisible = isTopFrame, keepsTab = false) { text ->
        val offset =
          if (position.offset in 0..text.length) position.offset
          else ProblemsView.offsetAt(text, position.line, 0)
        offset to offset
      }
    }
    withFilePath(fileId) { path ->
      if (path != null && executionPosition === position) show(path)
    }
  }

  private suspend fun pathOf(position: DebugPosition): String? {
    val fileId = fileIdOf(position.fileId) ?: return null
    val path = CompletableDeferred<String?>()
    onRdOr({ path.complete(null) }) {
      // Without the backend's files there would be no answer.
      if (vfs == null) path.complete(null) else withFilePath(fileId, path::complete)
    }
    return path.await()
  }

  /** By [DebugTab.consoleId]; rd thread only. */
  private val debugConsoleHosts = mutableMapOf<Int, DebugConsoleHost>()

  private class DebugConsoleHost(val view: BeneluxView, val panel: LuxPanelHost)

  /** `FrontendConsoleViewHost`: the consoles the backend made for debug sessions. */
  private fun followDebugConsoles(solution: Solution, solutionLifetime: Lifetime) {
    solution.debuggerConsoleInfoModel.consoleInfoIdsMapping.view(solutionLifetime) {
      consoleLifetime,
      id,
      console ->
      // shortcut: only a console the backend paints (`BeControlledConsole`: a program's, a JUnit
      // run's); another kind says so in the window.
      val view = console.beModel as? BeneluxView
      val panel = view?.let { luxProtocol?.luxModel?.components?.get(it.luxId) as? LxPanel }
      if (view == null || panel == null)
        return@view log("Debug: no view for a console of kind ${console.executionConsoleKind}")
      val host = LuxPanelHost(panel, consoleLifetime, view.luxId, ::log)
      debugConsoleHosts[id] = DebugConsoleHost(view, host)
      updateDebug { it.copy(debugConsoles = it.debugConsoles + (id to host.surface)) }
      consoleLifetime.onTermination {
        debugConsoleHosts -= id
        updateDebug { it.copy(debugConsoles = it.debugConsoles - id) }
      }
    }
  }

  fun resizeDebugConsole(id: Int, x: Int, y: Int, width: Int, height: Int) = onRd {
    debugConsoleHosts[id]?.panel?.resize(x, y, width, height)
  }

  fun repaintDebugConsole(id: Int) = onRd { debugConsoleHosts[id]?.panel?.repaint() }

  /** The mouse in everything the backend paints (issue 753). */
  private val panelMouse = PanelMouse { connection.disconnected.value }

  fun debugConsoleEvent(id: Int, event: com.jetbrains.rd.ide.model.LxEvent) = onRd {
    panelMouse.toSend(event)?.let { debugConsoleHosts[id]?.panel?.event(it) }
  }

  private fun debugConsoleOf(luxId: Int) =
    debugConsoleHosts.values.firstOrNull { it.panel.surface.id == luxId }

  /** The Debug window's tab [id]: select it, or press one of its buttons. */
  fun selectDebugTab(id: String) = debugSessions?.select(id)

  fun pinDebugTab(id: String, pinned: Boolean) = debugSessions?.pin(id, pinned)

  fun debugRerun(id: String) = debugSessions?.rerun(id)

  fun muteBreakpoints(id: String, muted: Boolean) = debugSessions?.muteBreakpoints(id, muted)

  fun debugResume(id: String) = debugSessions?.resume(id)

  fun debugPause(id: String) = debugSessions?.pause(id)

  fun debugStepOver(id: String) = debugSessions?.stepOver(id)

  fun debugStepInto(id: String) = debugSessions?.stepInto(id)

  fun debugStepOut(id: String) = debugSessions?.stepOut(id)

  /** The Debug window's Threads & Variables view: what shows of it, and its choices. */
  fun watchDebugThreads(shown: Boolean) {
    debugThreadsShown = shown
    debugSessions?.watch(shown)
  }

  /** `XDebuggerDataViewSettings.isShowValuesInline`, as it was when the project opened. */
  @Volatile private var showsValuesInline = true

  /** An editor shows the paused line's file, with the values behind its lines. */
  fun showInlineValues(shown: Boolean) {
    inlineValuesShown = shown
    debugSessions?.showInline(shown && showsValuesInline)
  }

  fun chooseDebugThread(open: Boolean) = debugSessions?.chooseThread(open)

  fun showDebugView(id: String, view: DebugView) = debugSessions?.show(id, view)

  fun selectDebugThread(id: String, thread: DebugThread) = debugSessions?.selectThread(id, thread)

  fun selectDebugFrame(id: String, frame: DebugFrame) = debugSessions?.selectFrame(id, frame.id)

  fun askCanDropDebugFrame(id: String, frame: DebugFrame) = debugSessions?.askCanDrop(id, frame.id)

  fun dropDebugFrame(id: String, frame: DebugFrame) = debugSessions?.dropFrame(id, frame.id)

  /** The thread box's filter, kept for the next start. */
  fun showLibraryFrames(show: Boolean) {
    debugSessions?.showLibraryFrames(show)
    savedEditors?.saveShowLibraryFrames(show)
  }

  /** The frames' part of the Debug window as it was left; null when the divider never moved. */
  fun debugFramesProportion(): Float? =
    savedEditors?.debugFramesProportion(solution?.projectId?.value)

  fun saveDebugFramesProportion(proportion: Float) =
    savedEditors?.saveDebugFramesProportion(proportion)

  /** The variables' rows: a [DebugValue.id] each. */
  fun toggleDebugValue(id: String, row: Int) = debugSessions?.toggleValue(id, row)

  fun selectDebugValue(id: String, row: Int) = debugSessions?.selectValue(id, row)

  fun selectDebugValues(id: String, tree: ProjectTree) = debugSessions?.selectValues(id, tree)

  fun moreDebugValues(id: String, row: Int) = debugSessions?.moreValues(id, row)

  fun debugValueTree(id: String, value: DebugValue) = debugSessions?.valueTree(id, value)

  /** The Evaluate field's session ([DebugTab.id]) and place in the program; rd thread only. */
  private var evaluatedAt: Pair<String, DebugPosition>? = null
  /** What each session's Evaluate field had when it went, `XExpressionDto`; rd thread only. */
  private val evaluatedTexts = mutableMapOf<String, JsonObject>()

  /**
   * Shows the Evaluate field of session [id], at [position]. It gets a new document for each place,
   * as `XDebuggerEditorBase.setSourcePosition` makes one: names complete as they are there.
   */
  fun showEvaluateField(id: String, position: DebugPosition) = onRd {
    keepEvaluatedText()
    evaluatedAt = id to position
    openEvaluateEditor()
  }

  fun hideEvaluateField() = onRd {
    keepEvaluatedText()
    evaluatedAt = null
    mutableState.value.debug.evaluateEditor?.let(::closeExpressionEditor)
    updateDebug { it.copy(evaluateEditor = null) }
  }

  private fun keepEvaluatedText() {
    val id = evaluatedAt?.first ?: return
    evaluatedTexts[id] = evaluateExpression() ?: return
  }

  private fun evaluateExpression() = fieldExpression(mutableState.value.debug.evaluateEditor)

  /** The expression in the field of [key], with the text as it is now; null without a field. */
  private fun fieldExpression(key: String?): JsonObject? {
    val text = mutableState.value.embeddedEditors[key ?: return null]?.text ?: return null
    val latest = expressionEditors.expression(key) ?: return expressionJson(text)
    return JsonObject(latest + ("expression" to JsonPrimitive(text)))
  }

  /** The Evaluate dialog; rd thread only. */
  private val evaluateDialog =
    EvaluateDialog(
      object : EvaluateDialog.Parts {
        override var shown: EvaluateDialogState?
          get() = mutableState.value.debug.evaluateDialog
          set(value) = updateDebug { it.copy(evaluateDialog = value) }

        override var keptMode: EvaluationMode
          get() = savedEditors?.evaluationMode() ?: EvaluationMode.EXPRESSION
          set(value) {
            savedEditors?.saveEvaluationMode(value)
          }

        override fun expression(editor: String) = fieldExpression(editor)

        override fun openEditor(
          id: String,
          position: DebugPosition?,
          expression: JsonObject,
          mode: EvaluationMode,
          onShown: (editor: String) -> Unit,
        ) = openDebugField("the Evaluate dialog", id, position, expression, mode, onShown)

        override fun closeEditor(editor: String) = closeExpressionEditor(editor)

        // Queued: the editor gets its edit session right after it shows.
        override fun selectAll(editor: String) = onRd { selectAllOnceShown(editor) }

        override fun caret(editor: String) = mutableState.value.embeddedEditors[editor]?.caret ?: 0

        override fun moveCaret(editor: String, offset: Int) = onRd {
          selectOnceShown(editor) { text -> minOf(offset, text.length).let { it to it } }
        }

        override fun clearSelection(editor: String) {
          embeddedSession(editor)?.let { it.moveCaret(it.caret, it.caret) }
        }

        override fun addToHistory(expression: JsonObject, mode: EvaluationMode) =
          saveRecentExpression(
            mode.historyId,
            expression.getValue("expression").jsonPrimitive.content,
            expression,
          )

        override fun evaluate(id: String, expression: JsonObject) =
          checkNotNull(debugSessions) { "No debugger to evaluate in" }
            .evaluateInDialog(id, expression)

        override fun dropResult() {
          debugSessions?.dropDialogResult()
        }

        override fun addToWatches(id: String, expression: JsonObject) {
          val text = expression.getValue("expression").jsonPrimitive.content
          debugSessions?.addWatch(id, recentExpression(text, expression))
        }
      },
    )

  internal val focusedValues = FocusedValues()

  /**
   * Evaluate Expression… (`XDebuggerEvaluateActionHandler`): the dialog with the selected text,
   * else the expression at the caret.
   */
  private fun evaluateFromEditor(id: String) = onRd {
    val current = mutableState.value
    val file = current.editors.firstOrNull { it.path == current.selectedEditor }
    fun open(text: String?) = openEvaluateDialog(id, text?.let { RecentExpression(it) })
    if (focusedEmbedded != null || file == null) open(null) else expressionIn(file, id, ::open)
  }

  private fun openEvaluateDialog(id: String, expression: RecentExpression?) {
    val tab = mutableState.value.debug.tabs.firstOrNull { it.id == id }
    evaluateDialog.open(id, tab?.pause?.position, expression)
  }

  /** Evaluate Expression… of a row: the dialog with the value's own expression, if it has one. */
  fun evaluateDebugValue(id: String, row: Int?, tree: ValueTree? = null) = onRd {
    debugSessions?.withExpression(id, row, tree) { onRd { openEvaluateDialog(id, it) } }
  }

  fun evaluateInDialog() = onRd { evaluateDialog.evaluate() }

  fun addDialogToWatches() = onRd { evaluateDialog.addToWatches() }

  fun closeEvaluateDialog() = onRd { evaluateDialog.close() }

  fun switchEvaluationMode() = onRd { evaluateDialog.switchMode() }

  fun recentEvaluations(mode: EvaluationMode) = recentExpressions(mode.historyId)

  /** The field's part of the Evaluate dialog with a code fragment. */
  fun evaluateDialogProportion(): Float? = savedEditors?.evaluateDialogProportion()

  fun saveEvaluateDialogProportion(proportion: Float) =
    savedEditors?.saveEvaluateDialogProportion(proportion)

  private val mutableQuickEvaluations =
    MutableSharedFlow<Pair<String, Int>>(extraBufferCapacity = 1)
  /** A path and its caret whose value is wanted (Quick Evaluate Expression). */
  val quickEvaluations: Flow<Pair<String, Int>> = mutableQuickEvaluations

  /** Show Execution Point was chosen: an upright phone shows the editor for it (D144). */
  internal val shownPoints = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

  private fun quickEvaluate() = onRd {
    val current = mutableState.value
    val file = current.editors.firstOrNull { it.path == current.selectedEditor }
    if (focusedEmbedded == null && file != null)
      mutableQuickEvaluations.tryEmit(file.path to file.caret)
  }

  /**
   * The value of the expression at [offset] of the file at [path] for session [id]; with
   * [sideEffects] that of the selected text when [offset] is in it, else null when it isn't sure
   * that asking changes nothing (`XQuickEvaluateHandler`).
   */
  internal fun quickValue(
    id: String,
    path: String,
    offset: Int,
    sideEffects: Boolean,
    onAnswer: (QuickValue?) -> Unit,
  ) = onRd {
    val file = mutableState.value.editors.firstOrNull { it.path == path }
    val fileId = compositeIds[path]?.fileId as? RdFileIdNew
    val documentId = editSessions.keys.firstOrNull { pathOf(it) == path }
    val protocol = luxProtocol
    if (file == null || fileId == null || documentId == null || protocol == null) {
      log("No edit session of the file; no quick evaluation")
      return@onRd onAnswer(null)
    }
    val at = onIdentifier(file.text, offset)
    debugSessions?.quickValue(
      id,
      documentIdJson(protocol, documentId),
      file.text,
      at,
      (file.selectionStart until file.selectionEnd).takeIf { sideEffects && at in it },
      sideEffects,
      { start ->
        val line = file.text.substring(0, start).count { it == '\n' }
        DebugPosition(virtualFileIdJson(fileId), line, start)
      },
    ) {
      onRd { onAnswer(it) }
    }
  }

  private fun openEvaluateEditor() {
    val at = evaluatedAt ?: return
    val (id, position) = at
    openDebugField("Evaluate", id, position, evaluatedTexts[id] ?: expressionJson("")) { shown ->
      if (evaluatedAt !== at) closeExpressionEditor(shown)
      else {
        mutableState.value.debug.evaluateEditor?.let(::closeExpressionEditor)
        updateDebug { it.copy(evaluateEditor = shown) }
      }
    }
  }

  /** A field with [expression] in it, for the program of session [id] at [position], if paused. */
  private fun openDebugField(
    name: String,
    id: String,
    position: DebugPosition?,
    expression: JsonObject,
    mode: EvaluationMode = EvaluationMode.EXPRESSION,
    onShown: (key: String) -> Unit,
  ) {
    val sessions = debugSessions ?: return
    val fileId = position?.let { fileIdOf(it.fileId) }
    val frontendDocumentId = FleetRpc.newUid()
    showExpressionEditor(
      name,
      frontendDocumentId,
      // Asked at each colouring: the file may open after the field.
      { fileId?.let { documentPaths[it.backendId] } },
      onShown,
    ) { onReply ->
      sessions.createDocument(id, frontendDocumentId, expression, position, mode, onReply)
    }
  }

  /**
   * What the shown watch field is for: the session, the row and the popup of a row's, or an
   * [InlineWatchField]; rd thread only.
   */
  private var watchEditedAt: Any? = null

  /** The field in [row] ([DebugVariables.editing]), of a popup when there is a [tree]. */
  fun showWatchField(id: String, row: Int, tree: ValueTree? = null) = onRd {
    val tab = mutableState.value.debug.tabs.firstOrNull { it.id == id } ?: return@onRd
    val position = tab.pause?.position
    val at = Triple(id, row, tree)
    watchEditedAt = at
    val variables = debugSessions?.variablesIn(id, tree)
    val value = variables?.rows?.get(row) ?: return@onRd
    val expression =
      value.watch?.expression?.let(::expressionJson)
        ?: expressionJson(variables.initialValue.orEmpty())
    val name = if (value.isWatch) "a watch" else "a value"
    openDebugField(name, id, position, expression) { shown ->
      if (watchEditedAt !== at) return@openDebugField closeExpressionEditor(shown)
      updateDebug { it.copy(watchEditor = shown) }
      // Queued: the editor gets its edit session right after this.
      if (!value.isWatch) onRd { selectAllOnceShown(shown) }
    }
  }

  /** Selects the whole text of the new editor [key]. */
  private fun selectAllOnceShown(key: String) = selectOnceShown(key) { it.length to 0 }

  /** Puts the caret and the selection's other end; the text comes a little after the editor. */
  private fun selectOnceShown(key: String, place: (text: String) -> Pair<Int, Int>) {
    val documentId =
      embeddedKeys.entries.firstOrNull { it.value == key }?.key
        ?: return log("No edit session to select the text of $key")
    val path = pathOf(documentId)
    caretsToRestore[path] = place
    editSessions[documentId]?.let { restoreCaret(path, it) }
  }

  /** The editor of [field], once its line shows it. */
  fun showInlineWatchField(field: InlineWatchField) = onRd {
    val pause = mutableState.value.debug.tabs.firstOrNull { it.id == field.id }?.pause
    val position = pause?.position ?: return@onRd
    watchEditedAt = field
    val expression = field.expression?.let(::expressionJson) ?: expressionJson("")
    openDebugField("an inline watch", field.id, position, expression) { shown ->
      if (watchEditedAt !== field) return@openDebugField closeExpressionEditor(shown)
      updateDebug { it.copy(watchEditor = shown) }
    }
  }

  private fun openInlineWatchField(field: InlineWatchField) = updateDebug {
    it.copy(inlineWatchField = field)
  }

  /** Closes [field] and its editor; a watch that was edited stays as it was. */
  fun closeInlineWatchField(field: InlineWatchField) {
    updateDebug {
      if (it.inlineWatchField === field) it.copy(inlineWatchField = null) else it
    }
    onRd { if (watchEditedAt === field) hideWatchField() }
  }

  /** [DebugSessions.finishInlineWatch] with what [field] has. */
  fun finishInlineWatch(field: InlineWatchField, isLeft: Boolean) = onRd {
    if (watchEditedAt !== field) return@onRd
    val expression = fieldExpression(mutableState.value.debug.watchEditor) ?: return@onRd
    val text = expression.getValue("expression").jsonPrimitive.content
    hideWatchField()
    if (text.isNotBlank()) saveRecentExpression(INLINE_WATCH_HISTORY, text, expression)
    debugSessions?.finishInlineWatch(field, recentExpression(text, expression), isLeft)
    closeInlineWatchField(field)
  }

  fun recentInlineWatches() = recentExpressions(INLINE_WATCH_HISTORY)

  /**
   * Add to Watches and Add Inline Watch ([inline]) in the menu of the editor at [path]
   * (`XAddToWatchesFromEditorActionHandler`, `XAddToInlineWatchesFromEditorActionHandler`): the
   * selected text, else the expression at the caret. Without one, an inline watch gets a field.
   */
  fun addWatchFromEditor(path: String, inline: Boolean) = onRd {
    val current = mutableState.value
    val id = current.debug.selectedTab?.takeIf { it.paused }?.id ?: return@onRd
    val file = current.editors.firstOrNull { it.path == path } ?: return@onRd
    val place = WatchPlace(path, file.text.substring(0, file.caret).count { it == '\n' })
    fun add(text: String?) {
      if (inline && text == null) openInlineWatchField(InlineWatchField(id, place))
      else if (inline) debugSessions?.addInlineWatch(id, RecentExpression(text!!), place)
      else text?.let { debugSessions?.addWatch(id, RecentExpression(it)) }
    }
    expressionIn(file, id, ::add)
  }

  /**
   * The selected text of [file], else the expression at its caret, for session [id]
   * (`XAddToWatchesFromEditorActionHandler.getTextToEvaluate`); null for none.
   */
  private fun expressionIn(file: EditorFile, id: String, onAnswer: (String?) -> Unit) {
    if (file.selectionStart != file.selectionEnd)
      return onAnswer(
        file.text.substring(file.selectionStart, file.selectionEnd).ifBlank { null },
      )
    val protocol = luxProtocol ?: return
    val documentId =
      editSessions.keys.firstOrNull { pathOf(it) == file.path }
        ?: return log("No edit session of ${file.path}; no expression at the caret")
    debugSessions?.expressionAt(id, documentIdJson(protocol, documentId), file.text, file.caret) {
      onRd { onAnswer(it) }
    }
  }

  /** `XDebuggerRunToCursorActionHandler`: Run to Cursor in the selected editor. */
  private fun runToCursor(id: String, ignoreBreakpoints: Boolean) =
    runTo(id, ignoreBreakpoints, line = null)

  /** The button at [line] of the selected editor, `XDebuggerUtilImpl.getCaretPosition`. */
  fun debugRunTo(id: String, line: Int) = runTo(id, ignoreBreakpoints = false, line)

  /** To [line], or to the caret without one. */
  private fun runTo(id: String, ignoreBreakpoints: Boolean, line: Int?) = onRd {
    val current = mutableState.value
    val file = current.editors.firstOrNull { it.path == current.selectedEditor }
    // The caret of a field or a console is in no file of the program.
    if (file == null || line == null && focusedEmbedded != null) return@onRd
    val fileId =
      compositeIds[file.path]?.fileId as? RdFileIdNew
        ?: return@onRd log("No file id of the selected editor; no Run to Cursor")
    val position =
      if (line != null)
        DebugPosition.ofLine(virtualFileIdJson(fileId), file.text, line) ?: return@onRd
      else {
        val caretLine = file.text.substring(0, file.caret).count { it == '\n' }
        DebugPosition(virtualFileIdJson(fileId), caretLine, file.caret)
      }
    debugSessions?.runToPosition(id, position, ignoreBreakpoints)
  }

  /**
   * Add as Inline Watch in the popup of [root], a value behind the line of [place], for [value] in
   * it (`XDebuggerTreeInlayPopup.AddInlineWatch`).
   */
  fun addAsInlineWatch(id: String, value: DebugValue, root: DebugValue, place: WatchPlace) = onRd {
    debugSessions?.expressionIn(value, root) {
      openInlineWatchField(InlineWatchField(id, place, it))
    }
  }

  /** Edit Watch Expression in the popup of an inline watch's value. */
  fun editInlineWatch(id: String, watch: DebugWatch) =
    openInlineWatchField(
      InlineWatchField(id, checkNotNull(watch.place), watch.expression, replaced = watch),
    )

  fun hideWatchField() = onRd {
    watchEditedAt = null
    mutableState.value.debug.watchEditor?.let(::closeExpressionEditor)
    updateDebug { it.copy(watchEditor = null) }
  }

  fun newWatch(id: String) = onRd { debugSessions?.newWatch(id) }

  fun editWatch(id: String, row: Int) = onRd { debugSessions?.editWatch(id, row) }

  /** Set Value: a field in [row] for its new value; [finishWatch] and [cancelWatch] end it. */
  fun editDebugValue(id: String, row: Int, tree: ValueTree? = null) = onRd {
    debugSessions?.editValue(id, row, tree)
  }

  fun jumpToDebugSource(id: String, row: Int, type: Boolean, tree: ValueTree? = null) = onRd {
    debugSessions?.jumpToSource(id, row, type, tree)
  }

  fun setRenderer(
    id: String,
    rows: List<Int>,
    renderer: JavaRenderer?,
    tree: ValueTree? = null,
  ) = onRd { debugSessions?.setRenderer(id, rows, renderer, tree) }

  fun createRenderer(id: String, row: Int, tree: ValueTree? = null) = onRd {
    debugSessions?.createRenderer(id, row, tree)
  }

  fun showInstances(id: String, row: Int, tree: ValueTree? = null) = onRd {
    debugSessions?.showInstances(id, row, tree)
  }

  fun calculateRetainedSize(id: String, row: Int, tree: ValueTree? = null) = onRd {
    debugSessions?.calculateRetainedSize(id, row, tree)
  }

  fun muteRenderers(id: String, muted: Boolean) = onRd { debugSessions?.muteRenderers(id, muted) }

  fun markObject(id: String, row: Int, tree: ValueTree? = null) = onRd {
    debugSessions?.markObject(id, row, tree)
  }

  fun viewDebugText(id: String, rows: List<Int>, tree: ValueTree? = null) = onRd {
    debugSessions?.viewText(id, rows, tree)
  }

  /**
   * `XCompareWithClipboardAction`: the value of [rows], as Copy Value copies it, against
   * [clipboard].
   */
  fun compareDebugValue(
    id: String,
    rows: List<Int>,
    clipboard: String,
    tree: ValueTree? = null,
  ) = onRd {
    debugSessions?.withText(id, rows, tree) { compareValueWithClipboard(clipboard, it) }
  }

  /** `DiffRequestFactoryImpl.createClipboardVsValue`. */
  fun compareValueWithClipboard(clipboard: String, value: String) =
    showTextDiff(
      IdeateBundle.message("diff.clipboard.vs.value"),
      IdeateBundle.message("diff.from.clipboard") to clipboard,
      IdeateBundle.message("diff.selected.value") to value,
    )

  private val textDiffs = mutableMapOf<String, TextDiff>()
  private val textDiffNumber = AtomicInteger()

  /**
   * Shows two texts of the client, each with its title, in a diff tab ([TextDiff]). The texts are
   * kept only while the tab is open; they go neither into the log nor into what is saved.
   */
  fun showTextDiff(title: String, left: Pair<String, String>, right: Pair<String, String>) {
    kotlinx.coroutines.CoroutineScope(ended + Dispatchers.Default).launch {
      val diff =
        TextDiff(
          TextDiff.path(textDiffNumber.incrementAndGet()),
          title,
          listOf(left.first, right.first),
          listOf(left.second, right.second).map(TextDiff::textOf),
        )
      onRd {
        textDiffs[diff.path] = diff
        insertAfterSelected(diff.path)
        mutableState.update { it.withTextDiff(diff) }
        showEditor(diff.path)
        focusEditor()
      }
    }
  }

  fun closeValueWindow(window: ValueWindow, text: String? = null) = onRd {
    debugSessions?.closeValueWindow(window, text)
  }

  fun inspect(id: String, row: Int, tree: ValueTree? = null) = onRd {
    debugSessions?.inspect(id, row, tree)
  }

  fun inspectedTree(id: String, row: Int, source: ValueTree) =
    debugSessions?.inspectedTree(id, row, source)

  fun answerMark(label: String?) = onRd { debugSessions?.answerMark(label) }

  fun togglePinned(member: PinnedMember) = onRd { debugSessions?.togglePinned(member) }

  fun customizeDataViews() = onRd { debugSessions?.customizeDataViews() }

  fun setDebugText(id: String, tree: ValueTree, text: String) = onRd {
    debugSessions?.setText(id, tree, text)
  }

  fun closeDebugValueError() = onRd { debugSessions?.closeValueError() }

  fun cancelWatch(id: String, tree: ValueTree? = null) = onRd {
    debugSessions?.cancelWatch(id, tree)
  }

  /** Keeps what is in [row]'s field: a new value, or a watch, where an empty field leaves none. */
  fun finishWatch(id: String, row: Int, tree: ValueTree? = null) = onRd {
    if (watchEditedAt != Triple(id, row, tree)) return@onRd
    val expression = fieldExpression(mutableState.value.debug.watchEditor) ?: return@onRd
    val text = expression.getValue("expression").jsonPrimitive.content
    val isWatch = isWatch(id, row, tree)
    val history = if (isWatch) WATCH_HISTORY else SET_VALUE_HISTORY
    if (text.isNotBlank()) saveRecentExpression(history, text, expression)
    if (!isWatch) return@onRd debugSessions?.finishValue(id, row, expression, tree) ?: Unit
    debugSessions?.finishWatch(
      id,
      row,
      recentExpression(text, expression).takeIf { text.isNotBlank() },
    )
  }

  private fun isWatch(id: String, row: Int, tree: ValueTree?) =
    debugSessions?.variablesIn(id, tree)?.rows?.get(row)?.isWatch == true

  /** The expressions watched before, or the values set, newest first. */
  fun recentInRow(id: String, row: Int, tree: ValueTree? = null) =
    recentExpressions(if (isWatch(id, row, tree)) WATCH_HISTORY else SET_VALUE_HISTORY)

  /** Enter in the Evaluate field; an empty one does nothing. */
  fun evaluate(id: String) = onRd {
    val expression = evaluateExpression() ?: return@onRd
    val text = expression.getValue("expression").jsonPrimitive.content
    if (text.isBlank()) return@onRd
    saveRecentExpression(EVALUATE_HISTORY, text, expression)
    debugSessions?.evaluate(id, expression)
  }

  /** Add to Watches: the Evaluate field's expression, which stays in the field. */
  fun addToWatches(id: String) = onRd {
    val expression = evaluateExpression() ?: return@onRd
    val text = expression.getValue("expression").jsonPrimitive.content
    if (text.isBlank()) return@onRd
    saveRecentExpression(EVALUATE_HISTORY, text, expression)
    debugSessions?.addWatch(id, recentExpression(text, expression))
  }

  fun removeWatches(id: String, rows: List<Int>) = onRd { debugSessions?.removeWatches(id, rows) }

  fun removeAllWatches(id: String) = onRd { debugSessions?.removeAllWatches(id) }

  /** Pause Watch, and Resume Watch for a paused one. */
  fun pauseWatches(id: String, rows: List<Int>) = onRd { debugSessions?.pauseWatches(id, rows) }

  /** The link in a paused watch's row: its value for once. */
  fun evaluatePausedWatch(id: String, row: Int) = onRd {
    debugSessions?.evaluatePausedWatch(id, row)
  }

  fun moveWatch(id: String, row: Int, by: Int) = onRd { debugSessions?.moveWatch(id, row, by) }

  fun duplicateWatches(id: String, rows: List<Int>) = onRd {
    debugSessions?.duplicateWatches(id, rows)
  }

  /** Values of the variables dropped on them. */
  fun watchDebugValues(id: String, rows: List<Int>, tree: ValueTree? = null) = onRd {
    debugSessions?.watchValues(id, rows, tree)
  }

  /** Text dropped on the variables (`XWatchesViewImpl.drop`). */
  fun watchText(id: String, text: String) = onRd {
    if (text.isNotBlank()) debugSessions?.addWatch(id, RecentExpression(text))
  }

  /** Paste, with [text] on the clipboard. */
  fun pasteWatch(id: String, text: String) = onRd { debugSessions?.pasteWatch(id, text) }

  /** The expressions evaluated before, newest first. */
  fun recentEvaluations() = recentExpressions(EVALUATE_HISTORY)

  suspend fun debugValuesToCopy(id: String, rows: List<Int>, tree: ValueTree? = null) =
    debugSessions?.textToCopy(id, rows, tree)

  fun fullDebugValue(value: FullValue) = debugSessions?.fullText(value) ?: emptyFlow()

  /**
   * A debugger action by its shortcut, e.g. F8 for `StepOver`, or from the editor's menu: true when
   * the selected session is paused and took it.
   */
  fun debugAction(actionId: String): Boolean {
    val tab = mutableState.value.pausedTab ?: return false
    when (actionId) {
      "Resume" -> debugResume(tab.id)
      "StepInto" -> debugStepInto(tab.id)
      "ForceStepInto" -> if (tab.canForceStepInto) debugSessions?.forceStepInto(tab.id)
      SMART_STEP_INTO ->
        if (tab.smartStepTitle != null)
          debugSessions?.smartStepInto(tab.id) {
            it != null && it == mutableState.value.selectedTextFile
          }
      "ShowExecutionPoint" -> {
        debugSessions?.showExecutionPoint(tab.id)
        shownPoints.tryEmit(Unit)
      }
      "StepOver" -> if (tab.canStepOver) debugStepOver(tab.id)
      "ForceStepOver" -> debugSessions?.stepOver(tab.id, ignoreBreakpoints = true)
      "StepOut" -> if (tab.canStepOut) debugStepOut(tab.id)
      RESET_FRAME -> tab.pause?.currentFrame?.let { dropDebugFrame(tab.id, it) }
      RUN_TO_CURSOR,
      FORCE_RUN_TO_CURSOR ->
        if (tab.canRunToCursor) runToCursor(tab.id, actionId == FORCE_RUN_TO_CURSOR)
      // A dialog's field may have the keys while a tree keeps the main window's focus. On Rd, after
      // the focus that a click just before the key has changed.
      EVALUATE_EXPRESSION ->
        onRd {
          if (focusedEmbedded != null) evaluateFromEditor(tab.id)
          else focusedValues.evaluateOr { evaluateFromEditor(tab.id) }
        }
      "QuickEvaluateExpression" -> quickEvaluate()
      else -> return false
    }
    return true
  }

  /** Changes the open choice of Smart Step Into in session [id]; null closes it. */
  fun chooseSmartStep(id: String, choose: (SmartStep) -> SmartStep?) =
    debugSessions?.chooseSmartStep(id, choose)

  fun stepIntoTarget(id: String, index: Int) = debugSessions?.stepIntoTarget(id, index)

  /** Turns an [EditorSwitch] of the selected text editor; false for any other action. */
  fun toggleInEditor(actionId: String): Boolean {
    val switch = EditorSwitch.of(actionId) ?: return false
    val path = mutableState.value.selectedTextFile ?: return false
    switchInEditor(path) { it + (switch to !switch.isOn(it)) }
    return true
  }

  private fun switchInEditor(
    path: String,
    change: (Map<EditorSwitch, Boolean>) -> Map<EditorSwitch, Boolean>,
  ) = onRd {
    val documentId =
      tabControls.keys.firstOrNull { pathOf(it.documentId) == path }?.documentId
        ?: return@onRd log("The editor is not there yet; nothing is switched")
    val editor = shownEditor(documentId)
    editorSwitches[editor] = change(editorSwitches[editor].orEmpty())
    publishDocument(documentId)
  }

  /**
   * Turns [switch] for all editors and saves it as [option]. The selected editor follows even if it
   * was switched by itself (`ToggleShowLineNumbersGloballyAction.setSelected`).
   */
  private fun switchEverywhere(switch: EditorSwitch, option: String, on: Boolean) {
    editorShown = switch.everywhere(on)
    savedEditors?.saveEditorShown(option, on)
    val path = mutableState.value.selectedTextFile ?: return
    switchInEditor(path) { if (switch in it) it + (switch to on) else it }
  }

  /**
   * The rows of the gutter menu's Appearance that belong to the client
   * (`EditorGutterPopupMenu.Appearance`), before the backend's Show Sticky Lines.
   */
  private fun gutterAppearanceItems(): List<MenuItem> {
    val shown = editorShown
    fun row(id: String, label: String, checked: Boolean, enabled: Boolean, choose: () -> Unit) =
      MenuItem(label, id = id, checked = checked, enabled = enabled, onClick = choose)
    return listOf(
      row(
        "EditorGutterToggleGlobalLineNumbers",
        IdeateBundle.message("action.EditorGutterToggleGlobalLineNumbers.text"),
        shown.lineNumbers,
        enabled = true,
      ) {
        switchEverywhere(EditorSwitch.LINE_NUMBERS, LINE_NUMBERS_SHOWN, !shown.lineNumbers)
      },
      // ShowBreakpointsOverLineNumbersAction
      row(
        "XDebugger.Show.Breakpoints.Over.Line.Numbers",
        IdeateBundle.message("action.XDebugger.Show.Breakpoints.Over.Line.Numbers.text"),
        shown.breakpointsOverLineNumbers && shown.lineNumbers,
        enabled = shown.lineNumbers,
      ) {
        val on = !shown.breakpointsOverLineNumbers
        editorShown = shown.copy(breakpointsOverLineNumbers = on)
        savedEditors?.saveEditorShown(BREAKPOINTS_OVER_NUMBERS, on)
      },
      row(
        "EditorGutterToggleGlobalIndentLines",
        IdeateBundle.message("action.EditorGutterToggleGlobalIndentLines.text"),
        shown.indentGuides,
        enabled = true,
      ) {
        switchEverywhere(EditorSwitch.INDENT_GUIDES, INDENT_GUIDES_SHOWN, !shown.indentGuides)
      },
    )
  }

  /** Gives [path]'s editor a font size of its own; null: that of all editors again. */
  fun setFontSize(path: String, size: Float?) = onRd {
    val documentId =
      tabControls.keys.firstOrNull { pathOf(it.documentId) == path }?.documentId ?: return@onRd
    val editor = shownEditor(documentId)
    if (size == null) editorFontSizes -= editor else editorFontSizes[editor] = size
    publishDocument(documentId)
  }

  fun debugStop(id: String) = debugSessions?.stop(id)

  fun closeDebugTab(id: String) = debugSessions?.close(id, processClose())

  /** The answer to [DebugState.closing]'s question; null is Cancel. */
  fun answerDebugClose(id: String, close: ProcessClose?, doNotAsk: Boolean) {
    if (close == null) {
      debugSessions?.cancelClose()
      return
    }
    if (doNotAsk) ExitChoices.writeProcessClose(exitChoices, close)
    debugSessions?.close(id, close)
  }

  /**
   * Open as Editor Tab (`ToolWindowEditorTabTransferController.moveContentToEditor`): terminal [id]
   * leaves the window for an editor tab after the selected one; its shell keeps running.
   */
  fun moveTerminalToEditor(id: String) = onRd {
    val sessions = checkNotNull(terminalSessions)
    // A restored tab that was never selected starts now that it shows.
    sessions.select(id)
    insertAfterSelected(terminalEditorPath(id))
    sessions.moveToEditor(id)
  }

  /**
   * Return to Tool Window (`moveContentToToolWindow`): the editor tab closes, and the terminal is
   * the Terminal window's last tab, selected; the window opens when it was hidden.
   */
  fun moveTerminalToToolWindow(id: String) = onRd {
    checkNotNull(terminalSessions).moveToToolWindow(id)
    tabOrder -= terminalEditorPath(id)
    showToolWindow("Terminal")
  }

  /**
   * Edits the terminals and the editor tabs that follow them ([withTerminals]). When that changes
   * the selected editor, the backend is told as for a click on the tab.
   */
  private fun editTerminals(edit: (List<TerminalTabState>) -> List<TerminalTabState>) {
    val before = mutableState.value.selectedEditor
    val selected = mutableState.updateAndGet { it.withTerminals(edit(it.terminals)) }.selectedEditor
    if (selected == null || selected == before) return
    if (terminalIdOf(selected) != null || before?.let(::terminalIdOf) != null)
      selectEditor(selected)
  }

  /** Whether Rename Session works on tab [id] (IJent tabs; see [TerminalSessions.renameTab]). */
  fun canRenameTerminal(id: String) = terminalSessions?.canRename(id) == true

  fun renameTerminal(id: String, name: String) = onRd {
    checkNotNull(terminalSessions).renameTab(id, name)
  }

  /** The terminal's grid is now [columns] × [rows] cells; keys and text can go from any thread. */
  fun resizeTerminal(id: String, columns: Int, rows: Int) {
    terminalSize = TermSize(columns, rows)
    terminalSessions?.resize(id, columns, rows)
  }

  fun terminalKey(id: String, keyCode: Int, modifiers: Int) =
    terminalSessions?.tab(id)?.sendKey(keyCode, modifiers)

  /** A mouse event for terminal [id]'s program ([TerminalTab.mouseReport]); true when sent. */
  fun terminalMouseReport(
    id: String,
    event: MouseEvent,
    column: Int,
    row: Int,
    reporting: Boolean,
  ): Boolean = terminalSessions?.tab(id)?.mouseReport(event, column, row, reporting) ?: false

  fun terminalText(id: String, text: String) = terminalSessions?.tab(id)?.sendText(text)

  fun pasteToTerminal(id: String, text: String) = terminalSessions?.tab(id)?.paste(text)

  fun clearTerminalBuffer(id: String) = terminalSessions?.tab(id)?.clearBuffer()

  /** Forward Port: [onForwarded] gets the port on this device, which can be another one. */
  fun forwardTerminalPort(remotePort: Int, onForwarded: (localPort: Int) -> Unit = {}) {
    findKernel?.forwardTerminalPort(remotePort, onForwarded)
  }

  fun stopTerminalPort(remotePort: Int) {
    findKernel?.stopTerminalPort(remotePort)
  }

  /** Follows the link [linkId] the backend found in terminal [id]'s output. */
  fun followTerminalLink(id: String, linkId: Long) = terminalSessions?.tab(id)?.followLink(linkId)

  /**
   * The mouse is over logical line [line] of terminal [id] (absolute), or over no text when null.
   */
  fun hoverTerminalLine(id: String, line: Long?) = terminalSessions?.tab(id)?.hoverLine(line)

  /**
   * The backend's `Terminal.HyperlinkContextMenu` items for link [linkId] of terminal tab [id],
   * given to [result] (empty without a links session). As JetBrains Client's terminal menu asks for
   * them: at `EditorPopup` (`ContextMenuPopupHandler`), the links session and the link in the
   * context (`TerminalViewImpl.uiDataSnapshot`), e.g. `{"id": 3}` and `{"value": 12}`.
   */
  fun terminalLinkMenu(id: String, linkId: Long, result: (List<MenuEntry>) -> Unit) = onRd {
    val sessionId = terminalSessions?.tab(id)?.linksSessionId
    val project = solution?.projectId
    val menus = actionMenus
    if (sessionId == null || project == null || menus == null) return@onRd result(emptyList())
    menus.expand(
      "Terminal.HyperlinkContextMenu",
      "EditorPopup",
      terminalLinkContext(project, sessionId, linkId),
      result = result,
    )
  }

  /** Search Everywhere, once a project with a kernel id is open. */
  @Volatile
  var searchEverywhere: SearchEverywhere? = null
    private set

  /** The Build trees, once the kernel connection is made (needs the project's kernel id). */
  private var buildTrees: BuildTrees? = null

  /** Starts following the Build tree of the build [uid] (a `BuildTree` split control shows). */
  fun openBuildTree(uid: Int) = buildTrees?.open(uid)

  /** Stops following it. */
  fun closeBuildTree(uid: Int) {
    buildTrees?.close(uid)
    updateToolWindows { it.copy(buildTrees = it.buildTrees - uid) }
  }

  fun selectBuildStep(uid: Int, nodeId: Int) = buildTrees?.select(uid, nodeId)

  fun toggleBuildStep(uid: Int, nodeId: Int) = buildTrees?.toggle(uid, nodeId)

  /** The tool window the focus is in; null: the editor or nothing. */
  val activeToolWindow: String?
    get() = mutableState.value.toolWindowsState.toolWindowFocus?.id

  /** The screen's focus moved, or the tool window with the focus got or lost a tab. */
  fun toolWindowFocused(focus: ToolWindowFocus?) {
    val before = activeToolWindow
    updateToolWindows { it.copy(toolWindowFocus = focus) }
    val window = focus?.id ?: return
    lastFocused = FocusOwner.Window(window)
    // Project's tree tells of itself ([paneFocused]).
    if (window == before || window == PROJECT_TOOL_WINDOW) return
    onRd {
      updateToolWindows { it.copy(focusedPane = FocusedPane.TOOL_WINDOW) }
      refreshMainMenu()
    }
  }

  /**
   * What has the focus in the project's main window, or had it when another project came to the
   * front. JetBrains Client has a frame for each project, and `FocusManagerImpl.getLastFocusedFor`
   * keeps this by frame; here the projects share one window.
   */
  @Volatile internal var lastFocused: FocusOwner = FocusOwner.Editor

  /**
   * The project comes to the front: the view that had the focus gets it back. Not with an editor
   * window of its own as the current one: the request would bring that over the main window.
   */
  internal fun restoreFocus() {
    if (mutableState.value.splitters.activeDock != null) return
    isComingToFront = true
    when (val owner = lastFocused) {
      FocusOwner.Editor -> focusEditor()
      is FocusOwner.Window -> showToolWindow(owner.id, focus = true)
    }
  }

  /**
   * From [restoreFocus], or the project's first opening, until the screen shows this project's own
   * tool windows: a terminal that comes on screen with them doesn't take the focus. As
   * `ToolWindowManagerImpl.registerToolWindow`: "do not activate a tool window that is the part of
   * the project frame".
   */
  @Volatile internal var isComingToFront = false

  /** How the Terminal window is split; kept while another project is in front. */
  internal val terminalSplits = TerminalSplits()

  /**
   * The last [SessionState.editorFocusRequests] and [ShowRequest.serial] the screen has carried
   * out. Not kept by the screen: a phone has a new one each time the project comes back, and the
   * wide layout has one for all projects.
   */
  internal var handledFocusRequests = 0
  internal var handledShowRequest by mutableIntStateOf(0)

  /** Whether the tab row of editor window [window] leaves tabs out. */
  fun tabsHidden(window: Int, isHidden: Boolean) = updateToolWindows {
    it.copy(
      windowsWithHiddenTabs =
        if (isHidden) it.windowsWithHiddenTabs + window else it.windowsWithHiddenTabs - window,
    )
  }

  /**
   * Maximize and Resize ▸ Stretch, the ones that work on the tool window the focus is in, by id:
   * [io.github.safeuq.ideate.client.ui.resizeActions].
   */
  @Volatile internal var resizeActions: Map<String, String?> = emptyMap()

  /** The Commit window's changes list, once the kernel connection is made. */
  var changesView: ChangesViewClient? = null
    private set

  private var requestResponse: RequestResponseModel? = null
  private var actionMenus: ActionMenus? = null

  /**
   * Search Everywhere's Actions tab, searched on the client
   * (docs/plans/search-everywhere-actions.md).
   */
  internal val actionSearch = ActionSearch()

  /** Whether the Actions tab's group walk ([ActionMenus.childrenOf]) has been started. */
  private var groupWalkStarted = false

  /**
   * The Actions tab's and the Keymap page's groups, once per session on the first need, as
   * `buildGroupMappings`; queries before the answer go without group names.
   */
  private fun readActionGroups(menus: ActionMenus, context: ActionTimestampSetModel) {
    if (groupWalkStarted) return
    groupWalkStarted = true
    val started = System.nanoTime()
    menus.childrenOf(
      GROUP_ROOTS.map { it.first } + EDITOR_ACTIONS + BUILD_SYSTEMS_GROUP,
      ACTION_SEARCH_PLACE,
      context,
      actionSearch::isGroup,
    ) { children ->
      actionSearch.groupsRead(children)
      mutableActionGroupsKnown.value = true
      // The rows already shown went without group names.
      searchEverywhere?.refreshActions()
      log(
        "Action search: ${children.size} groups read in " +
          "${(System.nanoTime() - started) / 1_000_000} ms, " +
          "${actionSearch.groupNames?.size} actions named",
      )
    }
  }

  private val mutableActionGroupsKnown = MutableStateFlow(false)

  /** True once [actionSearch] knows the groups; [readActionGroups] asks for them. */
  internal val actionGroupsKnown: StateFlow<Boolean> = mutableActionGroupsKnown

  /** For the Keymap page, which may open before the first search. */
  fun readActionGroups() = onRd {
    val menus = actionMenus ?: return@onRd
    val context = actionContext() ?: return@onRd log("No project is open; no keymap groups")
    readActionGroups(menus, context)
  }

  /** The icon file of [actionId]'s row on the Keymap page, null without one. */
  internal fun actionIconPath(actionId: String): String? =
    actionSearch.iconOf(actionId) { icon -> iconPaths(icon).firstOrNull() }

  private var luxDialogs: LuxDialogs? = null
  private var backendPopups: BackendPopups? = null
  internal var terminalSessions: TerminalSessions? = null
    private set

  /** The view's last terminal grid, also from before the terminals were bound. */
  @Volatile private var terminalSize: TermSize? = null
  private val menuSerials = AtomicInteger()
  private var selectedEditorId: RdFileEditorId? = null

  fun start() {
    kotlinx.coroutines.CoroutineScope(ended + Dispatchers.Default).launch { followClientRows() }
    thread(name = "client-session-connect", isDaemon = true) {
      runCatching { connect() }.onFailure { failure -> fail(failure, connectionLost = true) }
    }
  }

  /**
   * The main menu's own rows follow the state, e.g. Step Over once the debugger pauses: macOS shows
   * the menu as it was last published, and nothing asks for a new one then.
   */
  private suspend fun followClientRows() {
    // Creates these states before snapshotFlow takes its snapshot: one that another thread creates
    // after that can't be read in it, and the exception would end the app on Android.
    listOf(IdeScale.percent, ToolWindowDefaultLayoutManager.state, editorShown)
    combine(
        state,
        snapshotFlow { IdeScale.percent },
        snapshotFlow { ToolWindowDefaultLayoutManager.state },
        snapshotFlow { editorShown },
      ) { current, percent, layouts, _ ->
        listOf(
          MainMenuClientItems.ROWS.map { it.on?.test?.invoke(current) },
          MainMenuClientItems.ROWS.map { it.on?.isChecked?.invoke(current) },
          MainMenuClientItems.changingLabels(current),
          percent,
          layouts,
          current.project.shownProject != null,
        )
      }
      .distinctUntilChanged()
      .collect {
        mutableState.update {
          if (it.mainMenu.isEmpty()) it else it.copy(mainMenu = withClientRows(it.mainMenu, it))
        }
      }
  }

  /** Cancelled by [stop]: what waits on this session ends with it (row 127). */
  private val ended = kotlinx.coroutines.Job()

  /**
   * Runs [action] in [scope] once a start-up step failed ([ConnectionState.startFailure]); the wait
   * ends with [stop], so a session that started fine and later ended is not kept by it (row 127).
   */
  internal fun onStartFailure(
    scope: kotlinx.coroutines.CoroutineScope,
    action: () -> Unit,
  ): kotlinx.coroutines.Job {
    val wait = scope.launch {
      state.first { it.connectionState.startFailure != null }
      action()
    }
    // A child of [scope], so cancelling the scope ends it too, and ended with this session (row
    // 141).
    val stopped = ended.invokeOnCompletion { wait.cancel() }
    wait.invokeOnCompletion { stopped.dispose() }
    return wait
  }

  /**
   * Ends the session. Callers are on the UI thread (Back, a reconnect replacing this session), but
   * ending the lifetime makes rd send each model's last state through the wire
   * (`RdExtBase.sendState` → `SplitWire.send`), and Android refuses network use on the main thread
   * (`NetworkOnMainThreadException`, seen on Back). So it ends on a thread of its own.
   */
  fun stop() {
    LIVE -= this
    inputOrder.stopsDrawing(null)
    saveEditorsNow()
    saveDocks()
    ended.cancel()
    markupTimer.shutdownNow()
    // A session on another session's connection ends alone; the one that opened it ends it.
    if (sharedConnection == null) connection.close()
    else
      thread(name = "client-session-stop", isDaemon = true) {
        connection.finishQueued()
        lifetimeDefinition.terminate()
      }
  }

  // ---- Actions from the UI (any thread) ----

  /** Expands or collapses a tree node; the first expansion asks the backend for the children. */
  fun toggle(nodeId: Int) = onRd {
    expandingAll.clear()
    val tree = mutableState.value.tree
    if (nodeId in tree.expanded) {
      mutableState.update { it.copy(tree = it.tree.withExpanded(it.tree.expanded - nodeId)) }
      tellSelectedRow(tree.selected)
    } else {
      expand(nodeId)
    }
  }

  /**
   * The backend's pane keeps one selected row, or none; told only when it is another than [before]
   * (`ThinClientProjectViewPaneBinding.SelectionListener`).
   */
  private fun tellSelectedRow(before: Int?) {
    val selected = mutableState.value.tree.selected
    if (selected == before) return
    pane?.selection?.set(selected)
    if (focusedPane == FocusedPane.PROJECT) refreshMainMenu()
  }

  /**
   * Selects the row the backend's pane has selected, once it is there, and opens the folders above
   * it (`ThinClientProjectViewPaneBinding`: `selection.advise`). So the row the user sees is always
   * the one the backend has (issue 1137).
   */
  private fun followBackendRow() {
    val id = pane?.selection?.value ?: return
    val tree = mutableState.value.tree
    if (id == tree.selected || id !in tree.nodes) return
    showRow(id)
    if (focusedPane == FocusedPane.PROJECT) refreshMainMenu()
  }

  /** Selects the row [id] and opens the folders above it. */
  private fun showRow(id: Int) {
    val nodes = mutableState.value.tree.nodes
    val parents = generateSequence(nodes[id]?.parentId) { nodes[it]?.parentId }.toList()
    loadedChildren += parents
    updateTree { it.select(id).copy(expanded = it.expanded + parents) }
  }

  /**
   * Selects the Project rows that are selected in [tree], which [ProjectTree.clicked] made. Actions
   * get all of them ([ProjectTree.selectedRows]); the backend's pane has room for one only. Opens
   * no file.
   */
  fun selectRows(tree: ProjectTree) = onRd {
    val before = mutableState.value.tree.selected
    chosenRowOpen?.cancel(false)
    mutableState.update {
      it.copy(
        tree =
          it.tree.copy(
            selected = tree.selected,
            alsoSelected = tree.alsoSelected,
            anchor = tree.anchor,
          ),
      )
    }
    if (tree.selected != before) tellSelectedRow(before)
    else if (focusedPane == FocusedPane.PROJECT) refreshMainMenu()
  }

  /**
   * `ThinClientDnDTarget.execute`: the backend asks where to move or copy the Project rows [rows]
   * dropped on the row [target], in the dialog of its Move or Copy, or does nothing.
   */
  fun dropRows(rows: List<Int>, target: Int, copy: Boolean) = onRd {
    val nodes = mutableState.value.tree.nodes
    val dragged = rows.filter { it in nodes }
    if (dragged.isEmpty() || target !in nodes) return@onRd log("Not dropped: the rows are gone")
    val action = if (copy) RdDndActionType.Copy else RdDndActionType.Move
    drop(DndItemsInsideSelf(dragged, target, action, RdDndOrderType.None)) {}
  }

  /**
   * The Project rows [rows] were dropped outside Ideate: the backend names their files, without the
   * folders, and [SessionState.filesToDownload] asks where to put them.
   */
  fun downloadRows(rows: List<Int>) = onRd {
    if (DownloadFolders.unfinished == null) return@onRd
    val nodes = mutableState.value.tree.nodes
    val dragged = rows.filter { it in nodes }
    if (dragged.isEmpty()) return@onRd log("Not dropped: the rows are gone")
    drop(
      DndFileFromBackendToClientFs(dragged, RdDndActionType.Copy, RdDndOrderType.None),
    ) { result ->
      // Another result: the backend doesn't allow it.
      val files = (result as? DndFileFromBackendToClientFsResult)?.remoteFiles ?: return@drop
      mutableState.update { it.copy(filesToDownload = files) }
    }
  }

  /**
   * [files] of this computer were dropped on the Project row [target]: the backend asks in its Copy
   * dialog, then fetches them, or does nothing when the row is no folder. Folders are left out,
   * with a balloon (D115).
   */
  fun dropFiles(files: List<File>, target: Int) = onRd {
    if (target !in mutableState.value.tree.nodes) return@onRd log("Not dropped: the row is gone")
    val offers = fileOffers ?: return@onRd
    val (folders, others) = files.partition { it.isDirectory }
    if (folders.isNotEmpty())
      balloons.add(
        NotificationBalloon(
          "File upload",
          NotificationBalloon.Type.WARNING,
          title = "",
          content = IdeateBundle.message("remote.files.folders.left.out", folders.size),
        ),
      )
    if (others.isNotEmpty())
      drop(
        DndFileFromClientFsToBackend(
          others.map(offers::offer),
          target,
          RdDndActionType.Copy,
          RdDndOrderType.None,
        ),
      ) {}
  }

  private fun drop(
    action: AbstractRdProjectViewDndAction,
    onDropped: (AbstractRdProjectViewDndResult) -> Unit,
  ) {
    val current = pane ?: return
    current.dnd.start(lifetime, action).result.advise(lifetime) { answer ->
      runCatching { answer.unwrap() }
        .onSuccess(onDropped)
        .onFailure { failure -> log("Rows not dropped: $failure") }
    }
  }

  fun select(nodeId: Int) = onRd {
    mutableState.update { it.copy(tree = it.tree.select(nodeId)) }
    pane?.selection?.set(nodeId)
    if (focusedPane == FocusedPane.PROJECT) refreshMainMenu()
    val opensPreviews = mutableState.value.splitters.options.opensPreviews
    openChosenRowSoon(opensPreviews) {
      val node = mutableState.value.tree.nodes[nodeId]
      node
        ?.path
        ?.takeIf { !node.isDirectory }
        ?.let { openNode(nodeId, it, asPreview = opensPreviews) }
    }
  }

  private var chosenRowOpen: java.util.concurrent.ScheduledFuture<*>? = null

  /**
   * `AutoScrollToSourceHandler`: with Open Files with Single Click on, the row the user chose opens
   * a moment later, by a click or an arrow key, so holding ↓ opens only the last one. The tree
   * keeps the focus. [always]: with that option off too, as Enable Preview Tab does.
   *
   * shortcut: IntelliJ leaves out files over its size limit and those of an unknown type
   * (`isAutoScrollEnabledFor`); a row doesn't say either. When the backend sends it.
   */
  private fun openChosenRowSoon(always: Boolean = false, open: () -> Unit) {
    chosenRowOpen?.cancel(false)
    if (
      !always &&
        ProjectBehavior.OPEN_FILES_WITH_SINGLE_CLICK !in
          mutableState.value.projectViews.projectBehavior
    )
      return
    chosenRowOpen = markupTimer.schedule({ onRd(open) }, FOLLOW_DELAY_MS, TimeUnit.MILLISECONDS)
  }

  /**
   * [pane] has gained the focus. The main menu then uses its context; the last such pane is kept,
   * so the menu's own popup taking the focus changes nothing.
   */
  fun paneFocused(pane: FocusedPane) = onRd {
    if (pane == focusedPane) return@onRd
    updateToolWindows { it.copy(focusedPane = pane) }
    refreshMainMenu()
    // `ide.autoscroll.from.source.on.focus.gained`
    if (pane == FocusedPane.EDITOR) followOpenedFileSoon()
  }

  /**
   * The Project header's Select Opened File: the backend expands its tree down to [file], else the
   * selected editor's file, and answers that row's id (`expandByPath` with the plain path, as
   * JetBrains Client's `ThinClientProjectViewPaneBinding.select` does for a file it has no id for).
   * The rows on the way arrive before the answer; Ideate opens them and selects the file's row. In
   * a pane the backend draws (Packages, Scopes) the backend selects the row itself.
   */
  fun selectOpenedFile(file: String? = null) = onRd {
    val path = file ?: mutableState.value.selectedEditor ?: return@onRd
    if (!projectViews.selectFile(lifetime, path) { selectInProjectPane(path) })
      selectInProjectPane(path)
  }

  /** `ProjectViewState`, the Project window's options; null until the project is there. */
  private var projectViewSettings: SyncedSettings? = null

  private fun bindProjectViewSettings(lifetime: Lifetime, model: SettingsModel, id: RdProjectId) {
    val settings = SyncedSettings(model, id, "ProjectViewState")
    projectViewSettings = settings
    settings.advise(lifetime) { option, json -> projectViewSettingChanged(option, json) }
    // `HostRequestListenerActivity`: the backend sends the project's settings after this.
    model.projectIsReady[id] = true
    lifetime.onTermination {
      model.projectIsReady.remove(id)
      if (projectViewSettings === settings) {
        projectViewSettings = null
        updateProjectViews {
          it.copy(projectBehavior = emptySet(), projectViewGroups = emptyList())
        }
      }
    }
    refreshProjectViewGroupsSoon()
  }

  /** `GitVcsSettings`, the options of the branches popup; null until the project is there. */
  private var gitSettings: SyncedSettings? = null

  private fun bindGitSettings(lifetime: Lifetime, model: SettingsModel, id: RdProjectId) {
    // `GitRemoteSettingsInfoProvider`: the backend's plugin is Git4Idea, but it looks up a client's
    // change under the client's own plugin and ignores any other.
    val settings =
      SyncedSettings(model, id, "Git-Settings", plugin = "com.intellij.jetbrains.client.git")
    gitSettings = settings
    // A join brings no values, so what the backend last said is shown until it says more.
    var off = savedEditors?.branchOptionsOff(id.value).orEmpty()
    updateGit { it.copy(switchedOff = off) }
    settings.advise(lifetime) { setting, json ->
      val option = BranchOption.entries.firstOrNull { it.setting == setting } ?: return@advise
      val changed = if (option.isOn(json)) off - option else off + option
      if (changed == off) return@advise
      off = changed
      updateGit { it.copy(switchedOff = changed) }
      savedEditors?.saveBranchOptionsOff(id.value, changed)
    }
    lifetime.onTermination {
      if (gitSettings === settings) {
        gitSettings = null
        updateGit { it.copy(switchedOff = emptySet()) }
      }
    }
  }

  private fun updateGit(change: (GitState) -> GitState) = updateProject {
    it.copy(git = change(it.git))
  }

  /** A row of the branches popup's gear; the popup changes with the backend's setting. */
  private fun setBranchOption(option: BranchOption, on: Boolean) = onRd {
    when (option) {
      // The setting has the favourites in it too, so the backend changes its part itself.
      BranchOption.BY_DIRECTORY -> findKernel?.setGitUiSetting("setGroupingByPrefix", on)
      // `GitBranchesTreeShowTagsAction` runs on the backend, which loads or hides the tags.
      BranchOption.TAGS -> findKernel?.setGitUiSetting("setShowTags", on)
      // On is the default, which IntelliJ sends as no value.
      BranchOption.RECENT,
      BranchOption.ACTIONS_IN_SEARCH -> gitSettings?.send(option.setting, if (on) null else "false")
    }
  }

  private fun projectViewSettingChanged(option: String, json: String?) {
    refreshProjectViewGroupsSoon()
    val behavior = ProjectBehavior.entries.firstOrNull { it.option == option } ?: return
    updateProjectViews {
      it.copy(
        projectBehavior =
          if (json == "true") it.projectBehavior + behavior else it.projectBehavior - behavior,
      )
    }
    if (behavior == ProjectBehavior.ALWAYS_SELECT_OPENED_FILE) followOpenedFileSoon()
  }

  /**
   * The Editor Tabs page's options; Enable Preview Tab and the pinned tabs' own row to the backend
   * too, as JetBrains Client.
   */
  private fun bindEditorTabsOptions(lifetime: Lifetime, model: SettingsModel, id: RdProjectId) {
    val options = savedEditors?.editorTabsOptions(id.value) ?: EditorTabsOptions()
    mutableState.update { it.copy(splitters = it.splitters.copy(options = options)) }
    val settings = SyncedSettings(model, projectId = null, "UISettings")
    editorTabsSettings = settings
    // Off is IntelliJ's default.
    if (options.opensPreviews) settings.send(PREVIEW_TAB, "true")
    if (options.separatesPinned) settings.send(SEPARATE_PINNED, "true")
    if (options.squeezes) settings.send(SCROLLS_TABS, "false")
    if (options.placement != TabPlacement.TOP)
      settings.send(TAB_PLACEMENT, options.placement.number.toString())
    lifetime.onTermination { if (editorTabsSettings === settings) editorTabsSettings = null }
  }

  private var editorTabsSettings: SyncedSettings? = null

  /** Project's ⋮ > Behavior > Enable Preview Tab; Ideate keeps it itself (D118). */
  fun setPreviewTab(on: Boolean) =
    setEditorTabsOptions(mutableState.value.splitters.options.copy(opensPreviews = on))

  /**
   * The Editor Tabs page's Apply (`FileEditorManagerImpl.uiSettingsChanged`): what differs from now
   * is kept as the user's choice (D118).
   */
  fun setEditorTabsOptions(options: EditorTabsOptions) = onRd {
    val before = mutableState.value.splitters.options
    savedEditors?.saveEditorTabsOptions(options.changedSince(before))
    mutableState.update { it.copy(splitters = it.splitters.copy(options = options)) }
    if (options.opensPreviews != before.opensPreviews)
      editorTabsSettings?.send(PREVIEW_TAB, if (options.opensPreviews) "true" else null)
    if (options.separatesPinned != before.separatesPinned)
      editorTabsSettings?.send(SEPARATE_PINNED, if (options.separatesPinned) "true" else null)
    if (options.squeezes != before.squeezes)
      editorTabsSettings?.send(SCROLLS_TABS, if (options.squeezes) "false" else null)
    if (options.placement != before.placement)
      editorTabsSettings?.send(
        TAB_PLACEMENT,
        options.placement.takeIf { it != TabPlacement.TOP }?.number?.toString(),
      )
    closeTabsOverLimit(
      mutableState.value.splitters.windows.values.mapNotNull { it.selected }.toSet(),
    )
  }

  private var projectViewGroupsRefresh: java.util.concurrent.ScheduledFuture<*>? = null

  /**
   * Asks for Project's ⋮ > Appearance and Sort By again, a moment later, as the options change in
   * groups (all of them when the project opens). These actions run in the backend, which builds the
   * tree again after a change (`ProjectViewImpl.Option.setSelected`); sending the option alone
   * would not. The backend also decides which rows a pane has.
   */
  private fun refreshProjectViewGroupsSoon() {
    projectViewGroupsRefresh?.cancel(false)
    projectViewGroupsRefresh =
      markupTimer.schedule(
        { onRd(::refreshProjectViewGroups) },
        TOOLBAR_REFRESH_MILLIS,
        TimeUnit.MILLISECONDS,
      )
  }

  /**
   * [chosen]: the row that has just run. Its option is then sent as a setting too, with the state
   * the backend confirms. The backend reads all of `ProjectViewState` from its store at each
   * setting that arrives, and an action's change is not in there before the next save: without
   * this, a click in Behavior took back what was chosen in Appearance or Sort By.
   *
   * shortcut: not for the check box in the File Nesting dialog, which no row shows.
   */
  private fun refreshProjectViewGroups(chosen: String? = null) {
    val id = projectId ?: return
    val menus = actionMenus ?: return
    val context =
      ActionTimestampSetModel(
        listOf(ProjectTimestampModel(id), BeToolWindowIdTimestampModel("Project")),
      )
    menus.expand(PROJECT_VIEW_OPTIONS, HeaderActions.GEAR.place, context) { entries ->
      if (projectId != id) return@expand
      val groups = entries.filter { it is SubMenu && it.id in PROJECT_VIEW_GROUPS }
      if (chosen != null)
        groups
          .flatMap { (it as SubMenu).entries }
          .firstOrNull { it is MenuItem && it.id == chosen }
          ?.let { projectViewOption(it as MenuItem) }
          ?.let { (option, json) -> projectViewSettings?.send(option, json) }
      val running = groups.map { group ->
        (group as SubMenu).copy(
          entries =
            group.entries.map { row ->
              val action = (row as? MenuItem)?.id ?: return@map row
              row.copy(onClick = { onRd { runProjectViewRow(action, context) } })
            },
        )
      }
      val editScopes =
        entries
          .filterIsInstance<MenuItem>()
          .filter { it.id == EDIT_SCOPES }
          .map {
            it.copy(iconPath = null)
          }
      updateProjectViews { it.copy(projectViewGroups = running + editScopes) }
    }
  }

  private fun runProjectViewRow(action: String, context: ActionTimestampSetModel) {
    val place = HeaderActions.GEAR.place
    actionMenus?.runAction(action, place, context, done = { refreshProjectViewGroups(action) })
  }

  /** A row of Project's ⋮ > Behavior. */
  fun setProjectBehavior(behavior: ProjectBehavior, on: Boolean) = onRd {
    val settings = projectViewSettings ?: return@onRd log("No project yet; setting not changed")
    // Off is the default, which IntelliJ sends as no value.
    settings.send(behavior.option, if (on) "true" else null)
  }

  /**
   * `ProjectViewImpl.MyAutoScrollFromSourceHandler`: with Always Select Opened File on, Project
   * selects the file of the editor that was just chosen, a moment later, so quick changes ask the
   * backend once. Not while the tree has the focus ([evenIfFocused]: another pane was chosen, where
   * IntelliJ doesn't ask), so it never moves away from the row the user is on.
   *
   * shortcut: IntelliJ waits until a hidden Project window shows; here the row is chosen at once
   * and is there when the window shows. Wait too if the requests ever cost something.
   */
  private fun followOpenedFileSoon(evenIfFocused: Boolean = false) {
    openedFileFollow?.cancel(false)
    openedFileFollow =
      markupTimer.schedule(
        { onRd { if (evenIfFocused || focusedPane != FocusedPane.PROJECT) followOpenedFile() } },
        FOLLOW_DELAY_MS,
        TimeUnit.MILLISECONDS,
      )
  }

  /** Unlike [selectOpenedFile], never changes the pane: a pane without the file stays as it is. */
  private fun followOpenedFile() {
    if (
      ProjectBehavior.ALWAYS_SELECT_OPENED_FILE !in mutableState.value.projectViews.projectBehavior
    )
      return
    val path = mutableState.value.selectedEditor ?: return
    if (terminalIdOf(path) != null) return
    if (!projectViews.selectFile(lifetime, path, inProjectPane = null)) selectInProjectPane(path)
  }

  private fun selectInProjectPane(path: String) {
    val current = pane ?: return
    current.expandByPath.start(lifetime, path).result.advise(lifetime) { answer ->
      val id =
        runCatching { answer.unwrap() }.getOrNull()
          ?: return@advise log("The Project tree has no row for $path")
      showRow(id)
      current.selection.set(id)
    }
  }

  /**
   * The Project header's Expand Selected: the selected row and every folder under it. Rows not
   * loaded yet open as they arrive (see [expandingAll]); the backend may answer an `expand` before
   * it sends the rows, so the answer can't be the cue.
   */
  fun expandSelected() = onRd { mutableState.value.tree.selected?.let(::expandAll) }

  private fun expandAll(nodeId: Int) {
    expandingAll += nodeId
    expand(nodeId)
    mutableState.value.tree.nodes.values
      .filter { it.parentId == nodeId && it.hasChildren }
      .forEach { child -> expandAll(child.id) }
  }

  /** The Project header's Collapse All: every row closes; the backend keeps what it loaded. */
  fun collapseProjectTree() = onRd {
    expandingAll.clear()
    val before = mutableState.value.tree.selected
    mutableState.update { it.copy(tree = it.tree.withExpanded(emptySet())) }
    tellSelectedRow(before)
  }

  /** Shows another pane in the Project tool window, e.g. Packages or the Project Files scope. */
  fun chooseProjectView(option: ProjectViewOption) = onRd {
    projectViews.choose(option)
    followOpenedFileSoon(evenIfFocused = true)
    refreshProjectViewGroupsSoon()
  }

  /** Expands or collapses a row of a pane the backend draws (Packages, Scopes). */
  fun paneToggle(nodeId: Int) = onRd { projectViews.toggle(nodeId) }

  fun paneSelect(nodeId: Int) = onRd {
    projectViews.select(nodeId)
    openChosenRowSoon {
      if (mutableState.value.projectViews.tree.nodes[nodeId]?.hasChildren == false)
        projectViews.open(nodeId)
    }
  }

  /** Opens a Packages or Scopes row's file; the backend opens the editor. */
  fun paneOpen(nodeId: Int) = onRd { projectViews.open(nodeId) }

  /**
   * Runs a run configuration like the run widget's play button, e.g.
   * `runConfiguration("Application.Main")` (the key in
   * `codeWithMeRunConfigurationsModel.runConfigurations`). Only Run: the backend refuses any other
   * executor here ("Must be DefaultRunExecutor.EXECUTOR_ID"); Debug starts with its own action.
   */
  fun runConfiguration(id: String) = onRd {
    val model =
      requireNotNull(solution) { "No project is open; cannot run $id" }
        .codeWithMeRunConfigurationsModel
    // The backend lists its run configurations a few seconds after the project opens.
    startWhenListed(lifetime, model.runConfigurations, id) { configuration ->
      configuration.execute.start(lifetime, CwmRunConfigurationExecuteArgs("Run"))
    }
  }

  /**
   * The backend tool windows on screen, e.g. `{"Gradle"}`: the backend builds their content only
   * while they show.
   */
  fun setBackendToolWindowsShown(ids: Set<String>) = onRd {
    documentationWindowShown = DOCUMENTATION_WINDOW in ids
    backendViews.setShown(ids)
  }

  /**
   * The window gained or lost the focus: `FrontendIdeFrameSynchronizer`'s `windowGainedFocus` and
   * `windowLostFocus`, sent as an [LxWindowEvent] with no opposite window (Ideate has no Lux
   * windows to name). Before the project is here it is kept, and sent with it.
   */
  fun setFrameFocused(focused: Boolean) {
    frameFocused = focused
    // As AWT: the panel loses the focus before its window does, and gets it after the window.
    if (!focused) luxFocus.frameFocused(false)
    onRd {
      sendFrameFocus(focused)
      sendUserFocus()
    }
    if (focused) luxFocus.frameFocused(true)
  }

  /**
   * A painted popup's window closed. In JetBrains Client the frame gains the focus then
   * (`windowGainedFocus`); without that the backend gives the keys to nothing until a click, e.g.
   * in Git's log after its Branch filter's popup.
   */
  private fun returnFocusToFrame() {
    // Without a painted panel in focus the click that closed the popup went elsewhere.
    if (!frameFocused || !luxFocus.isInPanel) return
    sendFrameFocus(true)
    luxFocus.frameFocused(true)
  }

  private fun sendFrameFocus(focused: Boolean) {
    val type = if (focused) LxWindowEventType.GainedFocus else LxWindowEventType.LostFocus
    solution?.ideFrameSynchronizerModel?.transferEvent?.fire(LxWindowEvent(type, null))
  }

  /**
   * The user leaves Ideate: the backend saves its files, as for JetBrains Client's
   * `FrontendSaveAllDocumentsListener` (`SaveAndSyncHandlerImpl.applicationDeactivated`). It does
   * so unless "Save files when switching to a different application" is off or a modal dialog is
   * open.
   */
  fun saveAllDocuments() = onRd { sendSaveAll() }

  // shortcut: not sent again when the backend drops requests for a retry; the next leave saves.
  private fun sendSaveAll() {
    if (requestResponse != null) sendRequest(RdSaveAllRequest())
  }

  @Volatile private var frameFocused = false
  private var focusedToolWindow: RdActiveToolWindow? = null

  /**
   * Where the focus is, as JetBrains Client's `UserFocusManager.updateCurrentFocus` sets
   * `userFocusModel.currentFocus`: the editor area, a tool window, or null once the window lost the
   * focus. The backend's `GuestFileEditorManager` marks the selected editor focused for the editor
   * area only, which `TrailingSpacesStripper` needs to keep the caret line's trailing space (issue
   * 448). Ideate sends the tool window without the client's component path.
   */
  private fun sendUserFocus() {
    val current = solution ?: return
    val toolWindow = focusedToolWindow
    val focus =
      when {
        !frameFocused -> null
        toolWindow == null -> RdEditorAreaFocusLocation()
        else ->
          RdToolWindowFocusLocation(toolWindow.toolWindowId, toolWindow.contentName, emptyList())
      }
    log("User focus: ${toolWindow?.toolWindowId ?: if (focus == null) "none" else "editor area"}")
    current.userFocusModel.currentFocus.set(focus)
  }

  /**
   * The tool window the focus is in, e.g. `Project` with its view's name `Project`, or null when
   * the focus is elsewhere (the editor): `toolWindowModel.active`, as JetBrains Client's
   * `ActiveToolWindowTracker` sets it on every focus change (`RdToolWindowFocusLocation` → id and
   * content tab name, anything else → null). Traced: `RdActiveToolWindow("Commit", null)`, then
   * `RdActiveToolWindow("Project", RdContentTabName("Project"))` (docs/plans/tool-window-layout.md,
   * row 85).
   */
  fun setActiveToolWindow(id: String?, contentName: String?) = onRd {
    val current = solution ?: return@onRd
    log("Active tool window: $id")
    focusedToolWindow = id?.let { RdActiveToolWindow(it, contentName?.let(::RdContentTabName)) }
    current.toolWindowModel.active.set(focusedToolWindow)
    backendViews.setFocused(id)
    sendUserFocus()
  }

  /**
   * A tap on status bar widget [id], e.g. `Encoding`; [bounds]: where it is in the window, dp. Its
   * popup goes right over it (`EditorBasedStatusBarPopup.showPopup`).
   */
  fun clickStatusWidget(id: String, bounds: IntRect) = onRd {
    val popups = backendPopups
    val alwaysOpens = id in POPUP_STATUS_WIDGETS
    if (popups?.clickedPopupButton(id, bounds, above = true, alwaysOpens = alwaysOpens) == false)
      return@onRd
    val place = bounds.toBackendPixels()
    statusWidgets.click(id, RectangleModel(place.left, place.top, place.width, place.height))
  }

  /**
   * `GotoLineAction`. A click on the status bar's Position opens the same dialog, "Go to
   * Line:Column", and the backend has it ready; the action itself isn't registered there.
   */
  fun goToLine() = clickStatusWidget(POSITION_WIDGET, IntRect.Zero)

  /**
   * Jump to Navigation Bar (`NavBarVmImpl.selectTail`): the list of the last crumb but one, with
   * the last one selected in it, e.g. `src` with `Main`.
   */
  fun jumpToNavigationBar() =
    openCrumb((mutableState.value.shownBreadcrumbs.size - 2).coerceAtLeast(0))

  /** Selects crumb [index] and opens the list of its children, if it has any. */
  fun openCrumb(index: Int) = onRd {
    val crumbs = mutableState.value.shownBreadcrumbs
    if (index !in crumbs.indices) return@onRd
    val bar = CrumbBar(crumbs, index)
    mutableState.update { it.copy(crumbBar = bar) }
    if (crumbs[index].nodeId == NO_CRUMB_NODE) return@onRd
    breadcrumbs.children(crumbs[index].nodeId) { items ->
      if (items.isEmpty()) return@children
      val next = crumbs.getOrNull(index + 1)
      val row = items.indexOfFirst { it.text == next?.text && it.inFile == next.inFile }
      replaceCrumbBar(bar, bar.copy(items = items, selectedItem = row.coerceAtLeast(0)))
    }
  }

  /** Selects crumb [index], round at both ends; an open list moves along with the selection. */
  fun selectCrumb(index: Int) {
    val bar = mutableState.value.crumbBar ?: return
    val target = index.mod(bar.crumbs.size)
    if (bar.items != null) openCrumb(target) else replaceCrumbBar(bar, bar.copy(selected = target))
  }

  /** Closes the open list; the crumb stays selected, with the keyboard if [keepKeyboard]. */
  fun closeCrumbList(keepKeyboard: Boolean) = mutableState.update { state ->
    state.copy(crumbBar = state.crumbBar?.copy(items = null, hasKeyboard = keepKeyboard))
  }

  fun closeCrumbBar() = mutableState.update { it.copy(crumbBar = null) }

  /**
   * An item chosen in a breadcrumb's list (`NavBarVmImpl.popupLoop`): a file, class or member opens
   * in the editor, as does an item without children; a folder comes after the selected crumb and
   * opens its own list.
   */
  fun chooseCrumbItem(item: Crumb) = onRd {
    val bar = mutableState.value.crumbBar ?: return@onRd
    if (item.inFile) openCrumbItem(item) else expandCrumbItem(bar, emptyList(), item)
  }

  private fun openCrumbItem(item: Crumb) {
    closeCrumbBar()
    breadcrumbs.navigate(item.nodeId)
  }

  /**
   * `autoExpand`: goes on through folders with a single child, e.g. `com › example`. [passed] are
   * the folders before [item].
   */
  private fun expandCrumbItem(bar: CrumbBar, passed: List<Crumb>, item: Crumb) {
    fun open(folders: List<Crumb>, items: List<Crumb>) {
      val crumbs = bar.crumbs.take(bar.selected + 1) + folders
      replaceCrumbBar(bar, CrumbBar(crumbs, crumbs.lastIndex, items))
    }
    breadcrumbs.children(item.nodeId) { children ->
      when {
        passed.isEmpty() && children.isEmpty() -> openCrumbItem(item)
        children.isEmpty() || (children.size == 1 && item.inFile) -> open(passed, listOf(item))
        children.size == 1 -> expandCrumbItem(bar, passed + item, children.single())
        else -> open(passed + item, children)
      }
    }
  }

  /** [new] in place of [old]; nothing when the bar changed while the backend answered. */
  private fun replaceCrumbBar(old: CrumbBar, new: CrumbBar) = mutableState.update {
    if (it.crumbBar == old) it.copy(crumbBar = new) else it
  }

  fun cancelTask(id: Long) = onRd { backgroundTasks?.cancel(id) }

  fun pauseTask(id: Long) = onRd { backgroundTasks?.pause(id) }

  fun resumeTask(id: Long) = onRd { backgroundTasks?.resume(id) }

  /** Expands or collapses a row of a backend tool window's tree, e.g. Gradle's. */
  fun backendToggle(windowId: String, nodeId: Int) = onRd { backendViews.toggle(windowId, nodeId) }

  fun backendSelect(windowId: String, nodeId: Int) = onRd { backendViews.select(windowId, nodeId) }

  /** Double tap: the backend's default action for the row, e.g. Gradle runs a task. */
  fun backendOpen(windowId: String, nodeId: Int) = onRd { backendViews.open(windowId, nodeId) }

  /** Opens a file of the backend in an editor tab, or switches to its tab if it is already open. */
  fun open(path: String, inRightSplit: Boolean = false, asPreview: Boolean = false) = onRd {
    askForTab(path, asPreview)
    if (inRightSplit) showInRightSplit(path)
    if (mutableState.value.editors.any { it.path == path }) {
      showEditor(path)
    } else {
      openFile(path)
    }
  }

  /** Opens [paths], the last in front. */
  fun openFiles(paths: List<String>) = onRd {
    val isOpen = mutableState.value.editors.mapTo(mutableSetOf()) { it.path }
    placeTabs(paths, window = null)
    paths.dropLast(1).filter { it !in isOpen }.forEach { openFile(it, select = false) }
    paths.lastOrNull()?.let(::open)
  }

  /**
   * Opens [path] with the caret at [line] and [column] (both from 0) and that line centred, as
   * `OpenFileDescriptor(project, file, line, column).navigate` does for a Project Errors row. The
   * caret moves once the editor has its document, through the path a saved caret is put back by.
   */
  fun open(path: String, line: Int, column: Int) =
    openAt(path) { text -> ProblemsView.offsetAt(text, line, column).let { it to it } }

  /** Opens [path] with [length] characters from [offset] selected, the caret at their end. */
  fun openSelected(path: String, offset: Int, length: Int, inRightSplit: Boolean = false) =
    openAt(path, inRightSplit = inRightSplit) { offset + length to offset }

  /**
   * Opens the backend's file a terminal's `file:` link names, at its line and column if it has
   * them, as `UrlFilter.FileUrlHyperlinkInfo.navigate`; a file the backend doesn't have is
   * [SessionState.cannotFindFile]. The path is the backend's (docs/deviations.md D22).
   */
  fun open(target: TerminalFileUrl) {
    val onMissing = { mutableState.update { it.copy(cannotFindFile = target.url) } }
    if (target.line < 0) {
      onRd {
        if (mutableState.value.editors.any { it.path == target.path }) showEditor(target.path)
        else openFile(target.path, onMissing = onMissing)
      }
    } else {
      openAt(target.path, onMissing) { text ->
        ProblemsView.offsetAt(text, target.line, maxOf(target.column, 0)).let { it to it }
      }
    }
  }

  /**
   * Opens [path] at the heading or line a Markdown preview's link names
   * (`MarkdownLinkOpenerImpl.openLink`). A heading that isn't there opens nothing and says so; a
   * fragment another file has no meaning for opens it as it is.
   */
  fun openAtFragment(path: String, fragment: String) = onRd {
    fun openIn(text: String?) {
      val isMarkdown = PreviewKind.of(path) == PreviewKind.MARKDOWN
      when {
        text != null && placeInFile(path, text, fragment) != null ->
          openAt(path) { now -> (placeInFile(path, now, fragment) ?: 0).let { it to it } }
        text != null && isMarkdown ->
          mutableState.update {
            val message = "Cannot find header to navigate to"
            it.copy(notice = Notice(message, (it.notice?.serial ?: 0) + 1))
          }
        else -> open(path)
      }
    }
    val opened = mutableState.value.editors.firstOrNull { it.path == path && it.editable }
    if (opened != null) openIn(opened.text) else readShownFile(path) { openIn(it?.text) }
  }

  /** The answer to [SessionState.filesToDownload]. */
  fun downloadTo(target: DownloadTarget) = onRd {
    val files =
      mutableState.value.filesToDownload.ifEmpty {
        target.close()
        return@onRd
      }
    cancelDownload()
    fileDownloads?.start(files, target) ?: target.close()
  }

  fun cancelDownload() = mutableState.update { it.copy(filesToDownload = emptyList()) }

  /** The "Cannot find file" dialog is closed. */
  fun closeCannotFindFile() = mutableState.update { it.copy(cannotFindFile = null) }

  /** The question about the oldest of [SessionState.urlsToOpen] is answered. */
  fun closeUrlQuestion() = mutableState.update { it.copy(urlsToOpen = it.urlsToOpen.drop(1)) }

  /** Opens [url] in the browser, after the usual question unless its site is trusted. */
  fun openWebPage(url: String) = mutableState.update { it.copy(urlsToOpen = it.urlsToOpen + url) }

  /** Nothing on this device opens [url]. */
  fun urlNotOpened(url: String) = mutableState.update {
    it.copy(notice = Notice("Cannot open $url", (it.notice?.serial ?: 0) + 1))
  }

  private fun openAt(
    path: String,
    onMissing: () -> Unit = {},
    inRightSplit: Boolean = false,
    /** Scrolls only when the caret's line isn't on the screen, instead of centring it. */
    makeVisible: Boolean = false,
    /** False: opens as a preview if the user wants those, and a preview tab stays one. */
    keepsTab: Boolean = true,
    caretAndAnchor: (String) -> Pair<Int, Int>,
  ) = onRd {
    if (keepsTab) askForTab(path, asPreview = false)
    else if (mutableState.value.splitters.options.opensPreviews) askForTab(path, asPreview = true)
    if (inRightSplit) showInRightSplit(path)
    caretsToRestore[path] = caretAndAnchor
    if (makeVisible) caretsToMakeVisible += path else caretsToMakeVisible -= path
    scrollsToRestore.remove(path)
    if (mutableState.value.editors.any { it.path == path }) {
      showEditor(path)
      editSessions.entries
        .firstOrNull { pathOf(it.key) == path }
        ?.value
        ?.let {
          restoreCaret(path, it)
        }
    } else {
      openFile(path, onMissing = onMissing)
    }
  }

  /**
   * A Project tree row's file. A file inside a jar or the JDK image (`…/21.0.6-tem!/java.base/…`)
   * isn't found by path, so the backend opens that row itself, as JetBrains Client's double-click
   * does; Ideate then follows its editor selection.
   *
   * shortcut: such a file never opens [inRightSplit], the backend's request doesn't say so; when
   * Ideate opens files by their url.
   */
  fun openNode(
    nodeId: Int,
    path: String,
    inRightSplit: Boolean = false,
    asPreview: Boolean = false,
  ) = onRd {
    if ("!/" !in path) return@onRd open(path, inRightSplit, asPreview)
    val current = pane ?: return@onRd log("No Project tree; cannot open $path")
    askForTab(path, asPreview)
    log("Backend opens $path")
    current.navigate.start(lifetime, RdProjectViewNavigation(listOf(nodeId), true, false))
  }

  /**
   * `RevealFileInReworkedTerminalAction.actionPerformed`: a new terminal tab in the folder at
   * [path], or in the folder of the file there; the Terminal window opens and gets the keyboard.
   */
  private fun openInTerminal(path: String, isDirectory: Boolean) {
    val folder = if (isDirectory) path else path.substringBeforeLast('/').ifEmpty { "/" }
    checkNotNull(terminalSessions) { "No project yet" }.open(workingDirectory = folder)
    showToolWindow("Terminal", focus = true)
  }

  /** `RevealFileInReworkedTerminalAction`, the last of `RevealGroup`. */
  private fun openInTerminalItem(path: String, isDirectory: Boolean) =
    ClientItem(
      MenuItem(
        IdeateBundle.message("terminal.open.in.terminal"),
        ActionMenus.shortcutText("Terminal.OpenInTerminal"),
        iconPath = ToolWindow.TERMINAL.icon,
        id = "Terminal.OpenInReworkedTerminal",
        onClick = { onRd { openInTerminal(path, isDirectory) } },
      ),
      last = true,
    )

  /** `OpenInRightSplitAction.actionPerformed` from a menu, for the Project tree's [files]. */
  private fun openInRightSplit(files: List<TreeNode>) {
    openNodes(files, inRightSplit = true)
    focusEditor()
  }

  /**
   * Opens [files] of the Project tree, the last in front; [inRightSplit]: all in one split. With
   * [window] in that editor window, which takes the focus, also one that is open elsewhere.
   */
  fun openNodes(files: List<TreeNode>, inRightSplit: Boolean, window: Int? = null) = onRd {
    // Closed during the drag: in the current one.
    val target = window?.takeIf { it in mutableState.value.splitters.windows }
    if (target != null) changeWindows { it.setCurrentWindow(target) }
    // Not a library's file, see [openNode].
    val paths = files.mapNotNull { it.path }.filter { "!/" !in it }
    if (inRightSplit) paths.firstOrNull()?.let(::showInRightSplit)
    placeTabs(paths, target)
    for (file in files) {
      val path = file.path ?: continue
      // Selected only when it is the last: one that loads longer would come to the front later.
      if (file == files.last() || "!/" in path) openNode(file.id, path)
      else if (mutableState.value.editors.none { it.path == path }) openFile(path, select = false)
    }
    if (window != null) focusEditor()
  }

  /** The files asked for as previews whose tab isn't there yet, in the order of the clicks. */
  private val previewsToOpen = mutableListOf<String>()

  /** Previews that a later one overtook: their tab goes as soon as it comes. */
  private val overtakenPreviews = mutableSetOf<String>()

  /**
   * [path] is about to open: as a preview unless it is open already, or as a normal tab, which a
   * preview of it becomes too (`EditorWindow.setComposite`).
   */
  private fun askForTab(path: String, asPreview: Boolean) {
    // Between the backend's answer and the tab a file has its composite only.
    val isComing = path in opening || path in compositeIds
    if (asPreview && (openFileTab(path) != null || isComing && path !in previewsToOpen)) return
    previewsToOpen -= path
    overtakenPreviews -= path
    if (asPreview) previewsToOpen += path else keepTab(path)
  }

  /**
   * `EditorWindow.addComposite` and `doTrimSize`: a tab asked for as a preview is its window's
   * preview now, in the place of the one before; any new tab closes that one, once it has its name:
   * it can be a restored one.
   */
  private fun placePreviews(tabs: List<EditorTab>, areRenamed: Boolean) {
    for ((windowId, paths) in tabs.groupBy({ it.window }, { it.path })) {
      val overtaken = paths.filter(overtakenPreviews::remove)
      overtaken.forEach { closeNow(it, windowId) }
      val arrived = paths.filter { it !in overtaken && !it.startsWith(UNNAMED) }
      val window = mutableState.value.splitters.windows[windowId] ?: continue
      if (arrived.none { it in window.paths }) continue
      val old = window.preview?.takeIf { it !in arrived }
      val new = arrived.lastOrNull { it in previewsToOpen && it in window.unpinned }
      if (new != null) {
        val earlier = previewsToOpen.takeWhile { it != new }
        overtakenPreviews += earlier
        previewsToOpen -= earlier.toSet() + new
        changeWindows { it.withPreview(windowId, new) }
      }
      if (old != null && (new != null || !areRenamed)) closeNow(old, windowId)
    }
  }

  /** The preview of [path] is a normal tab from now on, in [window] or everywhere. */
  fun keepTab(path: String, window: Int? = null) = onRd {
    val before = mutableState.value.splitters
    if (before.kept(path, window) === before) return@onRd
    mutableState.update { it.copy(splitters = it.splitters.kept(path, window)) }
    saveEditorsSoon()
  }

  /** The tabs of [paths] before their files, each after the one before: these come in any order. */
  private fun placeTabs(paths: List<String>, window: Int?) =
    paths.filter(mutableState.value::canSplit).forEach { path ->
      if (path !in tabOrder) insertAfterSelected(path)
      changeWindows { it.open(path, window ?: it.windowToOpen(path).id) }
      requestWindowEditor(path)
    }

  /**
   * Shows [path]'s tab: the one in editor window [window], or in the current one. With
   * [requestFocus] its editor takes the focus (`JBTabsImpl.select`).
   */
  fun selectEditor(path: String, window: Int? = null, requestFocus: Boolean = false) = onRd {
    if (window == null) showEditor(path)
    else if (window in mutableState.value.splitters.windows) changeWindows { it.open(path, window) }
    if (requestFocus) focusEditor()
  }

  /**
   * Closes [path]'s tab the way JetBrains Client does (`FrontendFileEditorHost.removeComposite`):
   * it removes the file's entry from `fileEditorsModel.backendDeferredComposites`, and the backend
   * closes the file and drops its document. The tab goes at once; when it was the selected one, the
   * tab chosen by [tabToSelectAfterClose] becomes selected on both sides.
   */
  fun closeEditor(path: String, window: Int? = null) = closeEditors(listOf(path), window)

  /**
   * Closes the editor tabs [paths] together. Terminals among them whose processes still run are
   * asked about in one question (`ToolWindowEditorTabPreCloseCheck.filterFilesToClose`). Only
   * [window] loses them; null: the current one, or where they are open.
   */
  fun closeEditors(paths: List<String>, window: Int? = null) {
    val terminals = paths.mapNotNull { path -> terminalIdOf(path)?.let { path to it } }
    if (terminals.isEmpty()) return onRd { paths.forEach { closeNow(it, window) } }
    val sessions = checkNotNull(terminalSessions) { "No project yet" }
    terminalThread("Terminal close check") {
      val running =
        terminals
          .filter { (_, id) -> sessions.shouldConfirmClosing(id) }
          .mapNotNull { (path, id) -> sessions.tab(id)?.let { path to it.fullTitle } }
      askOrClose(paths, running.toMap())
    }
  }

  /** Closes a file's tab, or a terminal in the window or the editor. On the rd thread. */
  private fun closeNow(path: String, window: Int? = null) {
    // Shown later, they would bring the tab back.
    showEdits()
    val before = mutableState.value
    // `ToolWindowEditorTabManager`: closing a terminal's editor tab ends the terminal, and the tab
    // goes with it ([withTerminals]). Its shell may have ended while the question was open.
    terminalIdOf(path)?.let { id ->
      if (before.terminals.any { it.id == id }) checkNotNull(terminalSessions).close(id)
      return
    }
    val closing = before.editors.firstOrNull { it.path == path } ?: return
    val splitters = before.splitters
    val closesIn = window?.takeIf { path in splitters.windows[it]?.paths.orEmpty() }
    val withTab = splitters.windowsWith(path)
    val tabWindow =
      closesIn ?: (withTab.firstOrNull { it.id == splitters.currentId } ?: withTab.first()).id
    if (recentFileId(path) != null)
      mutableState.update { it.copy(splitters = it.splitters.rememberClosed(tabWindow, path)) }
    if (withTab.size > 1)
      return changeWindows { it.closeTab(tabWindow, path) }.also { saveEditors() }
    windowComposites -= EditorTab(tabWindow, path)
    if (recentFileId(path) != null) recentPlaces.closed(closing)
    val after = mutableState.updateAndGet { it.withoutEditor(path) }
    val next = after.selectedEditor
    textDiffs -= path
    tabOrder -= path
    val compositeId = compositeIds.remove(path)
    if (compositeId != null) {
      (compositeId.fileId as? RdFileIdNew)?.let { recentFiles?.closed(it) }
      // The next selection must not name the closed editor as the old one.
      if (selectedEditorId?.compositeId == compositeId) selectedEditorId = null
      closedFiles += compositeId.fileId
      // Every composite of the file: one tab shows them all.
      solution?.fileEditorsModel?.backendDeferredComposites?.let { composites ->
        composites.keys.filter { it.fileId == compositeId.fileId }.forEach(composites::remove)
      }
    }
    if (next == null) {
      recentFiles?.nothingShown()
      followGitWidget(null)
    }
    if (next != null && next != before.selectedEditor) showEditor(next) else showComposites()
    saveEditors()
  }

  // Editing the selected file (docs/split-protocol.md, "Typing"). All local first, then confirmed
  // by the backend.

  fun type(character: Char) = onTyping {
    selectedEditSession()?.let { typeIn(it, character) }
  }

  private fun typeIn(session: EditSession, character: Char) {
    errorsWaitForTyping()
    // Its tab isn't shown any more, so no completion.
    if (hiddenInput != null) return session.type(character)
    // Refused there with the hint; no completion for a character that isn't in the text.
    if (!session.isWritable()) return session.type(character)
    val editedFile =
      if (focusedEmbedded == null) mutableState.value.selectedEditor
      else sideOf(focusedEmbedded)?.let { pathOf(it.first) }
    editedFile?.let(::editedSoon)
    // LookupTypedHandler takes no letters in overwrite mode; the change in the text closes the
    // list.
    if (!session.insertMode) {
      completion?.cancel()
      return session.type(character)
    }
    // While the completion popup is open, identifier letters narrow it down.
    if (completion?.typed(session, character) != true) {
      session.type(character)
      // The backend doesn't know of a letter as typed there, so it has no list for it (D59).
      if (!session.editsColumns)
        completionPath()?.let { path -> completion?.afterTyped(path, session, character) }
    }
  }

  fun key(key: EditorKey) = onTyping {
    val session = selectedEditSession() ?: return@onTyping
    when (key) {
      EditorKey.ENTER -> {
        completion?.cancel()
        // `NextTemplateVariable` has Enter too and is registered before `EditorEnter`.
        if (hasTemplate(session))
          runEditorAction(listOf("NextTemplateVariable")) { enabled ->
            if (!enabled) session.enter()
            true
          }
        else session.enter()
      }
      EditorKey.BACKSPACE -> backspaceIn(session)
      EditorKey.DELETE -> {
        completion?.cancel()
        session.delete()
      }
    }
  }

  /** `TemplateManagerImpl.getTemplateState(editor) != null`, seen by the fields' marks. */
  private fun hasTemplate(session: EditSession): Boolean {
    val marks = documentHighlights[session.documentId] ?: return false
    return marks
      .ofEditor(shownEditor(session.documentId), session.text)
      .ofKind(RawKind.TEMPLATE)
      .isNotEmpty()
  }

  /**
   * Moves the caret of the selected file; a selection when [anchor] differs from [offset]. [shown]:
   * the file as drawn when the places were taken from it, here and below.
   */
  fun moveCaret(offset: Int, anchor: Int = offset, shown: EditorFile? = null) = onRdPlaced {
    completion?.cancel()
    selectedEditSession()?.moveCaret(offset, anchor, shown)
  }

  /** The caret is about to go to [offset] by a click, not by a key: Recent Locations keeps it. */
  fun leavesFor(offset: Int) = onRd { selectedFile()?.let { recentPlaces.moves(it, offset) } }

  /** To [offset] of the selected file, from a list beside it. */
  fun jumpTo(offset: Int, shown: EditorFile? = null) {
    leavesFor(offset)
    moveCaret(offset, shown = shown)
  }

  /** Moves every caret of the selected file ([EditSession.moveCarets]). */
  fun moveCarets(moved: List<EditorCaret>, shown: EditorFile) = onRdPlaced {
    completion?.cancel()
    selectedEditSession()?.moveCarets(moved, shown)
  }

  /** Adds or removes carets in the selected file ([EditSession.caretAction]). */
  fun caretAction(actionId: String, offset: Int?, repeated: Boolean, shown: EditorFile) = onRd {
    completion?.cancel()
    val session = selectedEditSession() ?: return@onRd
    val found =
      if (offset == null) session.caretAction(actionId, repeated = repeated)
      else session.caretAction(actionId, offset, repeated, shown)
    mutableState.update { it.copy(notFoundHint = completionPath().takeIf { !found }) }
  }

  fun closeNotFoundHint() = onRd { mutableState.update { it.copy(notFoundHint = null) } }

  /** Delete to Word Start / End, run in the selected file; the completion hides first. */
  fun deleteToWord(actionId: String, toStart: Boolean, camelWords: Boolean) = onRd {
    completion?.cancel()
    selectedEditSession()?.deleteToWord(actionId, toStart, camelWords)
  }

  /** Selected text dragged to another place of the selected file ([EditSession.drop]). */
  fun dropText(drop: TextDrop) = onRd {
    completion?.cancel()
    selectedEditSession()?.drop(drop)
  }

  /** The same from another file: the text is deleted there once the backend has it here. */
  fun dropText(drop: TextDropBetween) = onRd {
    completion?.cancel()
    sessionOf(drop.into.path)?.dropIn(drop) { sessionOf(drop.from.path) }
  }

  /** The find bar's Replace ([EditSession.replace]); the completion hides first. */
  fun replaceText(change: TextChange, caretAfter: Int, shown: EditorFile) = onRd {
    completion?.cancel()
    selectedEditSession()?.replace(change, caretAfter, shown)
  }

  /** The find bar's Replace All in the selected file, and how many it replaced. */
  fun replaceAll(request: ReplaceAll) = onRd {
    completion?.cancel()
    selectedEditSession()?.replaceAll(request, ::showReplaced)
  }

  /** Duplicates the caret's line in the selected file; the completion hides first. */
  fun duplicateLine() = onRd {
    completion?.cancel()
    selectedEditSession()?.duplicateLine()
  }

  /** Deletes the caret's line in the selected file; the completion hides first. */
  fun deleteLine() = onRd {
    completion?.cancel()
    selectedEditSession()?.deleteLine()
  }

  /** Starts a new line after the caret's line; the completion hides first. */
  fun startNewLine() = onRd {
    completion?.cancel()
    selectedEditSession()?.startNewLine()
  }

  /** Splits the caret's line in the selected file; the completion hides first. */
  fun splitLine() = onRd {
    completion?.cancel()
    selectedEditSession()?.splitLine()
  }

  /**
   * Paste, as JetBrains Client does it (FrontendCopyPasteManagerHolder.syncClipboard, then
   * EditorPaste): [text], the system clipboard, goes to `ClipboardModel.content` first, so the
   * backend's paste reads the same text. Line breaks become `\n`, as IntelliJ's paste makes them.
   */
  fun paste(text: String) = paste(text, "EditorPaste")

  /** The find bar's Select All Occurrences ([EditSession.selectRanges]). */
  fun selectRanges(ranges: List<IntRange>, shown: EditorFile) = onRd {
    completion?.cancel()
    selectedEditSession()?.selectRanges(ranges, shown)
  }

  /** A rectangle selected with the mouse ([EditSession.placeCarets]). */
  fun placeCarets(places: List<CaretPlace>, shown: EditorFile) = onRd {
    completion?.cancel()
    selectedEditSession()?.placeCarets(places, shown)
  }

  /** Column selection mode on or off in the selected file ([EditSession.toggleColumnMode]). */
  fun toggleColumnMode(columns: LineColumns) = onRd {
    completion?.cancel()
    selectedEditSession()?.toggleColumnMode(columns)
  }

  /** Insert or overwrite in the selected file ([EditSession.toggleInsertMode]). */
  fun toggleInsertMode() = onRd { selectedEditSession()?.toggleInsertMode() }

  /** More carets above or below, or fewer ([EditSession.cloneCarets]). */
  fun cloneCarets(above: Boolean, times: Int, repeated: Boolean) = onRd {
    completion?.cancel()
    selectedEditSession()?.cloneCarets(above, times, repeated)
  }

  /** Cut at several carets ([EditSession.cut]); the copy came before. */
  fun cut() = onRd {
    completion?.cancel()
    selectedEditSession()?.cut()
  }

  /** Paste as Plain Text: the backend's `EditorPasteSimple`, without its paste processing. */
  fun pasteSimple(text: String) = paste(text, "EditorPasteSimple")

  private fun paste(text: String, actionId: String) = onRd {
    completion?.cancel()
    selectedEditSession()?.paste(sendClipboard(text), actionId)
  }

  /** [text], the system clipboard, for the backend; what it got (`syncClipboard`). */
  private fun sendClipboard(text: String): String {
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    clipboard?.let { model ->
      if (model.content.value?.text != normalized) {
        sentClipboard = normalized
        model.content.set(ClipboardContent(normalized, emptyList(), false))
      }
    }
    return normalized
  }

  /** The system clipboard's text, read only when one of [PASTE_ACTIONS] runs; set by the window. */
  @Volatile var systemClipboard: () -> String? = { null }

  private fun backspaceIn(session: EditSession) {
    if (completion?.backspace(session) != true) session.backspace()
  }

  /**
   * A correction of the soft keyboard ([EditSession.correct]), as one step after the caret moves
   * before it.
   */
  fun correct(typed: String, deleted: Int, text: String) = onTyping {
    val session = selectedEditSession() ?: return@onTyping
    session.correct(typed, deleted, text, { typeIn(session, it) }, { backspaceIn(session) })
  }

  /** A suggestion picked on the soft keyboard ([EditSession.replaceWord]). */
  fun replaceWord(shown: String, start: Int, end: Int, replacement: String) = onTyping {
    completion?.cancel()
    selectedEditSession()?.replaceWord(shown, start, end, replacement)
  }

  /** Text the soft keyboard hands over in one piece ([EditSession.insert]); no paste. */
  fun insert(text: String) = onTyping {
    completion?.cancel()
    selectedEditSession()?.insert(text)
  }

  /** A copy in Ideate, sent to the backend's clipboard as the client's own (`internal`) copy. */
  fun copied(text: String) = onRd {
    val model = clipboard ?: return@onRd
    sentClipboard = text
    model.content.set(ClipboardContent(text, emptyList(), true))
  }

  private var clipboard: ClipboardModel? = null
  /** The last text this client set, so its own echo isn't taken for a backend copy. */
  private var sentClipboard: String? = null
  private var clipboardSerial = 0

  private fun bindClipboard(model: ClipboardModel) {
    clipboard = model
    model.content.advise(lifetime) { content ->
      val text = content?.text ?: return@advise
      if (text == sentClipboard) return@advise
      clipboardSerial++
      mutableState.update { it.copy(backendClipboard = ClipboardText(text, clipboardSerial)) }
    }
  }

  fun undo() = onRd { undoOrRedo(isUndo = true) }

  fun redo() = onRd { undoOrRedo(isUndo = false) }

  /** Undo or Redo in the selected editor, by its [EditSession.undoPath] (row 150). */
  private fun undoOrRedo(isUndo: Boolean) {
    completion?.cancel()
    val session = selectedEditSession() ?: return
    when (session.undoPath) {
      UndoPath.UNDO_REDO_REQUEST -> session.undo(isUndo)
      UndoPath.BACKEND_ACTION ->
        actionMenus?.runAction(
          if (isUndo) UNDO_ACTION else REDO_ACTION,
          KEYBOARD_PLACE,
          session.actionTimestamps(),
          done = ::askUndo,
        )
    }
  }

  /**
   * The keyboard bar shows the editor's Undo: while its undo stacks are unknown, asks the backend's
   * `$Undo` update in that editor's context, as IntelliJ greys its Undo (row 147: enabled on
   * String.java from the JDK's src.zip, where it did nothing).
   */
  fun askUndo() = onRd {
    val session =
      selectedEditSession()?.takeIf { it.undoUnknown && it.backendUndo == null } ?: return@onRd
    val documentId = editSessions.entries.firstOrNull { it.value === session }?.key ?: return@onRd
    actionMenus?.updateAll(listOf(UNDO_ACTION), KEYBOARD_PLACE, session.actionTimestamps()) {
      answers ->
      val enabled = answers[UNDO_ACTION]?.isEnabled ?: return@updateAll
      session.backendUndo = enabled
      publishDocument(documentId)
    }
  }

  /**
   * Runs [actionId] for the project as a main menu entry would, e.g. `CompileDirty` (Build
   * Project).
   */
  fun runProjectAction(actionId: String) = onRd {
    val project = requireNotNull(solution) { "No project is open; cannot run $actionId" }.projectId
    actionMenus?.runAction(
      actionId,
      MAIN_MENU,
      ActionTimestampSetModel(listOf(ProjectTimestampModel(project))),
      disabled = { log("$actionId is disabled") },
    )
  }

  /** `Notification.fire`: a balloon's action, with its notification in the context. */
  private fun runNotificationAction(actionId: String, notificationId: Int) {
    val contexts =
      listOfNotNull(
        solution?.projectId?.let(::ProjectTimestampModel),
        NotificationTimestampModel(notificationId),
      )
    actionMenus?.runAction(
      actionId,
      NOTIFICATION_PLACE,
      ActionTimestampSetModel(contexts),
      disabled = { log("$actionId is disabled") },
    )
  }

  /**
   * Asks the backend for the whole main menu (`MainMenu`, as IntelliJ's `IdeMenuBarHelper` expands
   * it) in the selected editor's context and publishes it as [SessionState.mainMenu]. The top level
   * keeps only the groups (File, Edit, …), as `postProcessVisibleChildren` does.
   *
   * ponytail: no 500 ms timer as IntelliJ has; the tree is asked for again when the project
   * appears, the selected editor changes, a configuration starts or stops, an item ran, the window
   * gains the focus and a menu is about to open. Add a timer if a stale item is ever seen.
   */
  fun refreshMainMenu() = onRd {
    val context = focusedContext() ?: return@onRd
    actionMenus?.expand(
      MAIN_MENU,
      MAIN_MENU,
      context,
      PopupKindModel(true, false),
      maxRequests = MAIN_MENU_MAX_REQUESTS,
      onItem = ::runMainMenuAction,
    ) { entries ->
      val menus = entries.filterIsInstance<SubMenu>().map(::withOwnItems)
      mutableState.update { it.copy(mainMenu = withClientRows(menus, it)) }
    }
  }

  /**
   * [menus] with the rows of [MainMenuClientItems]: one Ideate runs goes through
   * [SessionState.chosenAction], as a row of Find Action does. Window starts with [LayoutsMenu],
   * whose submenus are the user's, so not in the table. Close Project is hidden for the welcome
   * project when it is the only one, as `CloseProjectAction.shouldShow`.
   */
  internal fun withClientRows(
    menus: List<SubMenu>,
    state: SessionState = mutableState.value,
  ): List<SubMenu> {
    // Editor Tabs is all ours: made anew, as some of its rows come and go.
    val withoutTabs = menus.map { menu ->
      if (menu.label != MainMenuClientItems.WINDOW) menu
      else menu.copy(entries = menu.entries.map(::withoutEditorTabs))
    }
    val merged =
      MainMenuClientItems.merge(
          withoutTabs,
          MainMenuClientItems.ROWS.filterNot {
            it.on?.isHiddenWhenOff == true && !it.on.test(state)
          },
        ) { row ->
          val actionId = row.actionId
          val on = row.on
          if (actionId == null || on == null) null
          else
            MenuItem(
              MainMenuClientItems.label(row, state),
              ActionMenus.shortcutText(actionId),
              enabled = on.test(state),
              iconPath = row.icon,
              id = actionId.takeIf { row in MainMenuClientItems.CHANGING_ROWS },
              checked = on.isChecked?.invoke(state),
            ) {
              mutableState.update { it.copy(chosenAction = actionId) }
            }
        }
        .map { menu ->
          if (menu.label != MainMenuClientItems.WINDOW)
            menu.copy(
              entries =
                menu.entries.map {
                  if (it is SubMenu) MainMenuClientItems.withFoldingLines(it) else it
                },
            )
          else {
            val layouts =
              LayoutsMenu.menu(enabled = state.project.shownProject != null) { actionId ->
                mutableState.update { it.copy(chosenAction = actionId) }
              }
            // [menus] may have the submenu and its separator from the last time.
            val isThere = (menu.entries.firstOrNull() as? SubMenu)?.id == LayoutsMenu.ID
            menu.copy(
              entries =
                listOf(layouts, MenuSeparator) +
                  menu.entries.drop(if (isThere) 2 else 0).map {
                    if (it is SubMenu && it.label == MainMenuClientItems.EDITOR_TABS)
                      MainMenuClientItems.withLines(it, state)
                    else it
                  },
            )
          }
        }
    if (!state.onlyWelcomeProject) return merged
    return merged.map { menu ->
      if (menu.id != FILE_MENU) menu
      else
        menu.copy(
          entries = menu.entries.filterNot { it is MenuItem && it.label == CLOSE_PROJECT_LABEL },
        )
    }
  }

  private fun withoutEditorTabs(entry: MenuEntry) =
    if (entry is SubMenu && entry.label == MainMenuClientItems.EDITOR_TABS)
      entry.copy(entries = emptyList())
    else entry

  /**
   * Ideate's own parts of the main menu. Undo and Redo are Ideate's (the backend can't see its undo
   * history and says they are disabled), enabled when an editor is selected. Navigate starts with
   * Search Everywhere, Class…, File… and Symbol…, which JetBrains Client adds from its own actions
   * (the backend's `GoToTargetEx` is empty), when Search Everywhere is there.
   */
  private fun withOwnItems(menu: SubMenu): SubMenu {
    val editor = mutableState.value.selectedEditor != null
    fun local(entries: List<MenuEntry>): List<MenuEntry> = entries.map { entry ->
      when (entry) {
        is MenuItem ->
          when (entry.id) {
            UNDO -> entry.copy(enabled = editor)
            REDO -> entry.copy(enabled = editor)
            else -> entry
          }
        is SubMenu -> entry.copy(entries = local(entry.entries))
        else -> entry
      }
    }
    val search = searchEverywhere
    val navigation =
      if (menu.id != NAVIGATE_MENU || search == null || !mutableState.value.searchAvailable)
        emptyList()
      else
        listOf(
          MenuItem(
            IdeateBundle.message("action.search.everywhere"),
            if (IS_MAC) "Double ⇧" else "Double Shift",
          ) {
            search.open(SearchTab.ALL)
          },
          MenuItem(IdeateBundle.message("menu.navigate.class"), if (IS_MAC) "⌘O" else "Ctrl+N") {
            search.open(SearchTab.CLASSES)
          },
          MenuItem(
            IdeateBundle.message("menu.navigate.file"),
            if (IS_MAC) "⇧⌘O" else "Ctrl+Shift+N",
          ) {
            search.open(SearchTab.FILES)
          },
          MenuItem(
            IdeateBundle.message("menu.navigate.symbol"),
            if (IS_MAC) "⌥⌘O" else "Ctrl+Alt+Shift+N",
          ) {
            search.open(SearchTab.SYMBOLS)
          },
          MenuSeparator,
        )
    return menu.copy(
      entries = navigation + withSettings(menu, local(menu.entries), IS_MAC, ::showSettings),
    )
  }

  /**
   * Opens the Find in Files popup (⇧⌘F, docs/feature-parity-plan.md section 4) with the selected
   * editor's selection, if any, as its query, else with the last search ([lastFindInFiles]);
   * [replace] opens it as Replace in Files (⇧⌘R). A pinned popup that is open gets the new query
   * (`FindUIHelper.setModel`).
   */
  fun openFindInFiles(replace: Boolean = false) = onRd {
    if (findKernel == null) return@onRd log("No project yet; Find in Files not opened")
    val selection =
      editSessions.entries
        .firstOrNull { pathOf(it.key) == mutableState.value.selectedEditor }
        ?.value
        // Always ordered: moveCaret stores minOf/maxOf and the backend's caret state is ordered
        // too.
        ?.let { it.text.substring(it.selectionStart, it.selectionEnd) }
        .orEmpty()
    mutableState.update {
      val asked = (it.findInFiles?.asked ?: 0) + 1
      it.copy(findInFiles = FindInFilesOpen(selection, replace, asked))
    }
  }

  /** The popup's own ⇧⌘F and ⇧⌘R (`FindPopupPanel`): the other mode, with its query. */
  fun setFindInFilesMode(replace: Boolean) = mutableState.update {
    it.copy(findInFiles = it.findInFiles?.copy(replace = replace))
  }

  fun closeFindInFiles() = mutableState.update { it.copy(findInFiles = null) }

  /**
   * Streams at most [maxUsages] of the project's matches of [query] to [onRow] (background thread);
   * cancel to stop.
   */
  fun findInFiles(
    query: FindInFilesQuery,
    maxUsages: Int,
    onRow: (FindInFilesRow) -> Unit,
    onEnd: () -> Unit,
    onNoDirectory: () -> Unit,
  ): kotlinx.coroutines.Job? =
    findKernel?.findInFiles(
      query,
      maxUsages,
      { onRow(FindInFilesRow.decode(it)) },
      onEnd,
      onNoDirectory,
    )

  /** The names of the project's modules to [onNames], on a background thread. */
  fun projectModules(onNames: (List<String>) -> Unit): kotlinx.coroutines.Job? =
    findKernel?.modules(onNames)

  /** Find in Files' scopes to [onScopes], on a background thread, again after each change. */
  fun findScopes(modelId: String, onScopes: (TextScopes) -> Unit): kotlinx.coroutines.Job? =
    findKernel?.findScopes(modelId, onScopes)

  /** See [SearchKernel.editScopes]. */
  suspend fun editScopes(scopeId: String?, modelId: String): String? =
    findKernel?.editScopes(scopeId, modelId)

  /** See [SearchKernel.performScopeSelection]. */
  suspend fun performScopeSelection(scopeId: String) {
    findKernel?.performScopeSelection(scopeId)
  }

  /** See [SearchKernel.chooseDirectory]. */
  suspend fun chooseDirectory(initial: String): String? = findKernel?.chooseDirectory(initial)

  /** The popup's Open in Find Window. */
  fun openInFindWindow(query: FindInFilesQuery, newTab: Boolean) {
    findKernel?.openInFindWindow(query, newTab) ?: log("No project; no Find window")
  }

  /** [row]'s file for the popup's preview when it has no [showPreviewEditor], as [filePreview]. */
  suspend fun findPreview(row: FindInFilesRow): EditorFile? =
    findResultPath(row)?.let { filePreview(it) }

  /**
   * An editor of [row]'s file for the popup's preview, without a tab. JetBrains Client makes it,
   * not the backend (`FrontendTextControlHost.registerTextControl`). [onShown] gets its key in
   * [SessionState.embeddedEditors], or null for a file that can't be read or is too large. It
   * closes when the caller is cancelled.
   */
  suspend fun showPreviewEditor(row: FindInFilesRow, onShown: (key: String?) -> Unit): Nothing {
    val shown = CompletableDeferred<String?>()
    // Both on the rd thread only.
    var close: (() -> Unit)? = null
    var isLeft = false
    onRdOr({ shown.complete(null) }) {
      withResultPath(row) { path ->
        if (path == null) shown.complete(null)
        else
          readFile(path) { file ->
            if (isLeft) return@readFile
            val control = file?.let { addPreviewControl(path, it) }
            close = control?.second
            shown.complete(control?.first)
          }
      }
    }
    try {
      onShown(shown.await())
      awaitCancellation()
    } finally {
      onRd {
        isLeft = true
        close?.invoke()
      }
    }
  }

  /**
   * Adds this client's own Preview text control to [file]'s document: its key and what closes it.
   */
  private fun addPreviewControl(path: String, file: BackendFile): Pair<String, () -> Unit>? {
    val documents = luxProtocol?.documentsOperationModel?.documents ?: return null
    val project = projectId ?: return null
    val clientId = connection.clientId ?: return null
    val documentId = RdDocumentIdWithFileId(file.id)
    // What is typed into it is kept under its path.
    (file.id as? RdFileIdNew)?.let {
      if (filePathOf(documentId) == null) recordPath(it.backendId, path)
    }
    val hadTab = path in compositeIds
    val document = documents[documentId] ?: clientDocument().also { documents[documentId] = it }
    val others = document.textControls.keys.filter { it.kind == TextControlLocation.Preview }
    val controlId =
      KernelAwareTextControlId(
        FleetRpc.newUid(),
        documentId,
        (others.maxOfOrNull { it.tabIndex } ?: 0) + 1,
        TextControlLocation.Preview,
        clientId,
        project,
      )
    document.textControls[controlId] = clientTextControl().also { it.isReadonly.set(false) }
    return embeddedEditorKey(controlId) to
      {
        document.textControls.remove(controlId)
        val drop = { dropPreviewDocument(documentId, path, hadTab) }
        // Not while the backend has yet to take what was typed into it.
        editSessions[documentId]?.afterPendingEdits(drop) ?: drop()
      }
  }

  /** The document the client adds for a preview (`FrontendDocumentHost.bindDocument`). */
  private fun clientDocument() =
    PatchEngineDocumentModel(
      listOf(MarkupDocumentExtension(), UndoParametersDocumentExtension(false)),
      CreationSide.Frontend,
      true,
      FleetRpc.newUid(),
    )

  /** Removes a [clientDocument] no editor uses any more. */
  private fun dropPreviewDocument(documentId: RdDocumentId, path: String, hadTab: Boolean) {
    val documents = luxProtocol?.documentsOperationModel?.documents ?: return
    val document = documents[documentId] ?: return
    if (document.creationSide != CreationSide.Frontend) return
    // A click on the preview can open the file meanwhile: the backend then uses this document for
    // the tab.
    val opens = path in opening || (!hadTab && path in compositeIds)
    if (!opens && document.textControls.isEmpty()) documents.remove(documentId)
  }

  /** The caret of the preview [key] goes to [offset], its line to the middle of the view. */
  fun showInPreview(key: String, offset: Int) = onRd {
    val (documentId, side) = sideOf(key) ?: return@onRd
    editSessions[documentId]
      ?.takeIf { it.hasEditor(side.controlId) }
      ?.run { inEditor(side.controlId) { showCaretAt(offset) } }
    publishDocument(documentId)
  }

  /** Text and caret of the preview [key] with every key so far; [state] can be a step behind. */
  suspend fun typedInPreview(key: String): Pair<String, Int>? {
    val typed = CompletableDeferred<Pair<String, Int>?>()
    onRdOr({ typed.complete(null) }) {
      val (documentId, side) = sideOf(key) ?: return@onRdOr typed.complete(null).let {}
      val editor = editSessions[documentId]?.takeIf { it.hasEditor(side.controlId) }
      if (editor == null) typed.complete(null)
      else editor.inEditor(side.controlId) { typed.complete(editor.text to editor.caret) }
    }
    return typed.await()
  }

  /**
   * The file at [path] for a preview: the open editor's, else its text from the backend, with the
   * syntax colours made here; null when it can't be read or is too large. No editor opens.
   */
  suspend fun filePreview(path: String): EditorFile? {
    mutableState.value.editors
      .firstOrNull { it.path == path && it.editable }
      ?.let {
        return it
      }
    val read = CompletableDeferred<BackendFile?>()
    onRdOr({ read.complete(null) }) { readShownFile(path, read::complete) }
    val text = (withTimeoutOrNull(PREVIEW_MS) { read.await() } ?: return null).text
    val scheme = mutableState.value.scheme ?: return null
    return EditorFile(
      path,
      text,
      syntaxColours(path, text).map { it.toHighlight(scheme) },
      indentGuides = emptyList(),
    )
  }

  internal class BackendFile(val id: RdFileId, val text: String, val isWritable: Boolean)

  /**
   * The file at [path], which needs no tab, to [onRead]; null when it can't be read or is too large
   * (`ThinClientVirtualFileManager`: `findFile`, then `getContent`). The text is the saved one;
   * [readShownFile] has the backend's unsaved changes too. With [fromDisk] the backend looks first
   * whether the file changed on disk.
   */
  internal fun readFile(
    path: String,
    fromDisk: Boolean = false,
    onRead: (BackendFile?) -> Unit,
  ) =
    readBytes(path, fromDisk) { found, bytes ->
      val properties = found?.properties
      if (properties == null || bytes == null) onRead(null)
      // shortcut: always UTF-8; ask for the file's encoding if other ones matter.
      else onRead(BackendFile(found.id, documentText(bytes), properties.isWritable))
    }

  /** [readFile]'s file and bytes: no file when it is gone, no bytes when they can't be read. */
  private fun readBytes(
    path: String,
    fromDisk: Boolean = false,
    onRead: (found: RdFileSnapshot?, bytes: ByteArray?) -> Unit,
  ) {
    val files = vfs ?: return onRead(null, null)
    // A breakpoint in a jar has the file's URL as its path.
    val url = tabUrls[path] ?: path.takeIf { "://" in it }
    files.findFile.start(lifetime, findFileParams(path, url, fromDisk)).result.advise(lifetime) {
      val found = runCatching { it.unwrap() }.getOrNull()
      val length = found?.properties?.length
      if (length == null || length > MAX_PREVIEW_BYTES) onRead(found, null)
      else
        files.getContent.start(lifetime, found.id).result.advise(lifetime) { content ->
          val bytes = runCatching { content.unwrap() }.getOrNull()
          // The backend only logs a file it can't read, and answers no bytes.
          onRead(found, bytes?.takeUnless { it.isEmpty() && length > 0 })
        }
    }
  }

  private fun readPicture(path: String, onRead: (PictureFile) -> Unit) =
    readBytes(path) { found, bytes ->
      val length = found?.properties?.length ?: 0
      onRead(
        when {
          bytes != null -> PictureFile.Loaded(bytes)
          length > MAX_PREVIEW_BYTES -> PictureFile.TooLarge(length)
          else -> PictureFile.Unreadable
        },
      )
    }

  /** [readPicture] for a Markdown preview. */
  fun readPreviewPicture(path: String, onRead: (PictureFile) -> Unit) =
    onRdOr({ onRead(PictureFile.Unreadable) }) { readPicture(path, onRead) }

  /** Who waits for the text of a document [readShownFile] added. */
  private val previewTexts = mutableMapOf<RdDocumentId, (String?) -> Unit>()

  /**
   * [readFile], with the changes the backend hasn't saved. As JetBrains Client for a preview's
   * editor (`FrontendDocumentHost.bindDocument`): the client adds the file's document, and the
   * backend sends its text (`BackendDocumentHost.synchronizeDocument`, `sendInitialTextChange`).
   *
   * shortcut: the document goes when its text is here, so later changes don't show; JetBrains
   * Client keeps it as long as the preview. An edit session would follow them.
   */
  internal fun readShownFile(path: String, onRead: (BackendFile?) -> Unit) =
    readFile(path) { file ->
      val documents = luxProtocol?.documentsOperationModel?.documents
      if (file == null || documents == null) return@readFile onRead(file)
      val documentId = RdDocumentIdWithFileId(file.id)
      val shown = { text: String? ->
        onRead(BackendFile(file.id, text ?: file.text, file.isWritable))
      }
      val waiting = previewTexts[documentId]
      if (waiting != null) {
        previewTexts[documentId] = { text ->
          waiting(text)
          shown(text)
        }
        return@readFile
      }
      if (documentId in documents)
        return@readFile shown(editSessions[documentId]?.takeIf { it.isReady }?.text)
      val hadTab = path in compositeIds
      previewTexts[documentId] = { text ->
        shown(text)
        dropPreviewDocument(documentId, path, hadTab)
      }
      documents[documentId] = clientDocument()
    }

  /**
   * Puts the edits back into the file at [path] that made [result] of [base] ([restoredEdits]).
   * Only a file that needs them is opened, in a tab that isn't selected; an open one keeps its
   * caret. Without an answer the edits are on their way, or the connection is gone.
   */
  internal suspend fun putBack(
    path: String,
    base: String,
    result: String,
    savedHash: String?,
    mayMerge: Boolean,
  ): PutBack {
    val done = CompletableDeferred<PutBack>()
    val underWay = CompletableDeferred<Unit>()
    fun answer(outcome: PutBack) {
      done.complete(outcome)
      underWay.complete(Unit)
    }
    fun putInto(editor: EditSession) {
      if (!done.isActive) return
      underWay.complete(Unit)
      completion?.cancel()
      editor.putBack(base, result, savedHash, mayMerge) { done.complete(it) }
    }
    onRd {
      val files = vfs ?: return@onRd answer(PutBack.Refused)
      files.findFile.start(lifetime, findFileParams(path, tabUrls[path])).result.advise(lifetime) {
        val properties = runCatching { it.unwrap() }.getOrNull()?.properties
        if (properties == null) answer(PutBack.Missing)
        else
          readFile(path) { file ->
            val open = editSessions.entries.firstOrNull { pathOf(it.key) == path }?.value
            when {
              // Asked first: no tab, and no message for a read-only file.
              file != null &&
                restoredEdits(file.text, base, result, savedHash, mayMerge) == Restored.Already ->
                answer(PutBack.Already)
              // The backend answers a patch for it with success and doesn't apply it.
              !properties.isWritable -> answer(PutBack.ReadOnly)
              open != null && open.isReady && path !in caretsToRestore -> putInto(open)
              else -> {
                whenEditable[path] = ::putInto
                openFile(path, select = false, onMissing = { answer(PutBack.Missing) })
              }
            }
          }
      }
    }
    if (withTimeoutOrNull(OPEN_TO_REPLACE_MS) { underWay.await() } == null) answer(PutBack.Refused)
    return done.await()
  }

  /** The file at [path] as it is now, read from the disk; a folder there is no file. */
  internal suspend fun fileNow(path: String): FileNow {
    val now = CompletableDeferred<FileNow>()
    onRd {
      findFile(path) { found ->
        if (found?.properties == null) now.complete(FileNow.Missing)
        else
          readFile(path, fromDisk = true) { file ->
            val open = editSessions.entries.firstOrNull { pathOf(it.key) == path }?.value
            val text = open?.takeIf { it.isReady }?.text
            now.complete(
              if (file == null) FileNow.Unreadable
              else FileNow.Text(text ?: file.text, file.text, file.isWritable),
            )
          }
      }
    }
    val file = now.await()
    // The backend reads a folder as an empty file.
    return if (file is FileNow.Text && file.onDisk.isEmpty() && isFolder(path)) FileNow.Missing
    else file
  }

  /** False too when IJent can't tell. */
  private suspend fun isFolder(path: String) =
    withContext(Dispatchers.IO) {
      try {
        connection.backendMachine.outcome.get(IJENT_SECONDS, TimeUnit.SECONDS)?.isDirectory(path) ==
          true
      } catch (failure: StatusRuntimeException) {
        log("$path can't be looked at: ${failure.status.code}")
        false
      } catch (_: TimeoutException) {
        false
      }
    }

  /**
   * Has the backend ask whether to make the file at [path] writable
   * (`ThinClientWritingRequestManager.requestWriting`), and answers whether it is afterwards.
   */
  internal suspend fun makeWritable(path: String): Boolean {
    val answer = CompletableDeferred<Boolean>()
    onRd {
      findFile(path) { before ->
        val model = permissions
        if (before == null || model == null) answer.complete(false)
        else
          model.requestWriting.start(lifetime, listOf(before.id)).result.advise(lifetime) {
            findFile(path) { after -> answer.complete(after?.properties?.isWritable == true) }
          }
      }
    }
    return answer.await()
  }

  /**
   * Makes an empty file at [path], as the protocol's `VfsModel` has no call for it: over IJent,
   * only where nothing is, and with missing folders only inside [project]. Then waits until the
   * backend knows the file.
   */
  internal suspend fun createFile(path: String, project: String): CreatedFile {
    val created =
      withContext(Dispatchers.IO) {
        try {
          val machine =
            connection.backendMachine.outcome.get(IJENT_SECONDS, TimeUnit.SECONDS)
              ?: return@withContext CreatedFile.FAILED
          when (val inTheWay = machine.createFile(path, path.startsWith("$project/"))) {
            null -> CreatedFile.THERE
            OpenFileErrorType.ErrorTypeCase.ERROR_DOES_NOT_EXIST -> CreatedFile.NO_FOLDER
            OpenFileErrorType.ErrorTypeCase.ERROR_ALREADY_EXISTS,
            OpenFileErrorType.ErrorTypeCase.ERROR_NOT_FILE ->
              // Someone else was faster: the edit finds out what is in it.
              if (machine.fileType(path, followsLink = false) == FileType.REGULAR) CreatedFile.THERE
              else CreatedFile.NAME_TAKEN
            else -> {
              log("$path can't be created: $inTheWay")
              CreatedFile.FAILED
            }
          }
        } catch (failure: StatusRuntimeException) {
          log("$path can't be created: ${failure.status.code}")
          CreatedFile.FAILED
        } catch (_: TimeoutException) {
          log("$path can't be created: no IJent yet")
          CreatedFile.FAILED
        }
      }
    if (created != CreatedFile.THERE) return created
    val isKnown =
      withTimeoutOrNull(OPEN_TO_REPLACE_MS) {
        while (true) {
          val found = CompletableDeferred<Boolean>()
          onRd {
            refreshFolderOf(path) { findFile(path) { found.complete(it?.properties != null) } }
          }
          if (found.await()) break
          delay(FILE_KNOWN_MS)
        }
      }
    return if (isKnown == null) CreatedFile.FAILED else CreatedFile.THERE
  }

  /**
   * Has the backend look for new files in the nearest folder of [path] it knows. Its `findFile`
   * refreshes only what it finds, so a file made outside it stays unknown until its own next look
   * at the disk (13 s in a try).
   */
  private fun refreshFolderOf(path: String, onRefreshed: () -> Unit) {
    val folder = path.substringBeforeLast('/', "")
    if (folder.isEmpty()) return onRefreshed()
    findFile(folder) {
      if (it?.properties == null) refreshFolderOf(folder, onRefreshed) else onRefreshed()
    }
  }

  /** The file at [path], looked up on the disk; null when the backend doesn't answer with one. */
  private fun findFile(path: String, onFound: (RdFileSnapshot?) -> Unit) {
    val files = vfs ?: return onFound(null)
    files.findFile
      .start(lifetime, findFileParams(path, tabUrls[path], forceVfsRefresh = true))
      .result
      .advise(lifetime) { onFound(runCatching { it.unwrap() }.getOrNull()) }
  }

  /** [WRITE_MS]; a test takes less. */
  internal var writeMillis = WRITE_MS

  /** Hears of each save of the file at a path ([awaitSaved]). */
  private val awaitedSaves = mutableMapOf<String, (DocumentSaved) -> Unit>()

  /**
   * Has the backend save the file at [path], and only that one (`SaveDocumentAction`), and waits
   * until the edits that made [result] of [base] are on disk: [PutBack.Already]. Else they are gone
   * from the backend's document too, with the reason.
   *
   * The backend tells of a save before it writes the file in the background
   * (`AsyncableLocalFileSystemImpl`), and loads the old text again when that fails. So only the
   * file itself counts, read a little later, and again at each further save. While it still writes
   * the backend answers with the new text, so that must be there a second time, much later.
   *
   * shortcut: a write that fails later than that counts as done, nothing tells the client of it;
   * worth more only if a disk that slow turns up.
   *
   * [onWritten]: the text is there the first time.
   */
  internal suspend fun awaitSaved(
    path: String,
    base: String,
    result: String,
    savedHash: String?,
    onWritten: () -> Unit = {},
  ): PutBack {
    // Each save with the text it wrote, if that version is known here. The first is no save at all.
    val saves = Channel<Pair<DocumentSaved?, String?>>(Channel.UNLIMITED)
    saves.trySend(null to null)
    fun editor() = editSessions.entries.firstOrNull { pathOf(it.key) == path }?.value
    fun textOf(save: DocumentSaved?) = save?.let {
      editor()?.confirmedText(it.versionValue, it.versionHash)
    }
    onRd {
      awaitedSaves[path] = { save -> saves.trySend(save to textOf(save)) }
      val editor = editor() ?: return@onRd
      actionMenus?.runAction(
        SAVE_DOCUMENT,
        BACKGROUND_TAB_PLACE,
        editor.actionTimestamps(),
        disabled = { log("$SAVE_DOCUMENT is disabled") },
      )
    }
    try {
      for ((save, textThen) in saves) {
        var checksLeft = WRITE_CHECKS
        var wasThere = false
        while (checksLeft-- > 0) {
          delay(if (wasThere) writeMillis * SLOW_WRITE_FACTOR else writeMillis)
          val read = CompletableDeferred<Triple<BackendFile, String?, String?>?>()
          onRd {
            readFile(path, fromDisk = true) { file ->
              // What saving itself changes can arrive after the word of the save.
              val saved = textThen ?: textOf(save)
              read.complete(file?.let { Triple(it, saved, editor()?.confirmedText) })
            }
          }
          val (file, saved, inEditor) = read.await() ?: continue
          if (file.text == saved || hasEdits(file.text, base, result, savedHash)) {
            if (wasThere) return PutBack.Already
            wasThere = true
            onWritten()
            checksLeft = 1
            continue
          }
          // Nothing left to save: the backend has taken the old text again.
          if (file.text == inEditor)
            return if (file.isWritable) PutBack.Refused else PutBack.ReadOnly
        }
      }
      error("The channel is never closed")
    } finally {
      onRd { awaitedSaves.remove(path) }
    }
  }

  /**
   * The Directory scope's folders, newest first: the selected file's, which counts as used from now
   * (`FindInProjectUtil.setScope`), then the ones searched before; the project's when there is
   * none.
   */
  fun findDirectories(): List<String> {
    val file = mutableState.value.selectedEditor?.takeIf { it.startsWith("/") }
    file?.substringBeforeLast('/')?.ifEmpty { "/" }?.let(::keepFindDirectory)
    val recent = projectId?.value?.let { savedEditors?.readRecentDirectories(it) }.orEmpty()
    return recent.ifEmpty { listOfNotNull(findProjectPath) }
  }

  /** Keeps the folder a search was in, for the next Find in Files. */
  fun keepFindDirectory(directory: String) {
    savedEditors?.addRecentDirectory(projectId?.value ?: return, directory)
  }

  /** `FindManagerBase.myFindInProjectModel`; null before this run's first Find in Files closed. */
  private var keptFindInFiles: FindInFilesQuery? = null

  /**
   * What the project's next Find in Files starts with (`FindInProjectManager.findInProject`): all
   * the last one had. The first of a run has the last texts (`FindPopupPanel.initByModel`) and
   * options, and the whole project (`ide.remember.last.search.scope` is off).
   */
  fun lastFindInFiles(): FindInFilesQuery {
    keptFindInFiles?.let {
      return it
    }
    val options = SearchSettings.findOptions
    val project = projectId?.value
    return FindInFilesQuery(
      project?.let { savedEditors?.readLastSearch(it) }.orEmpty(),
      options.matchCase,
      options.words,
      options.regex,
      fileMask = SearchSettings.recentFileMasks?.lastOrNull().orEmpty().takeIf { options.masked },
      replacement = project?.let { savedEditors?.readLastReplacement(it) }.orEmpty(),
    )
  }

  /**
   * `FindPopupPanel.saveSettings`: Find in Files closes with [query] and [newTab]. Only Replace in
   * Files, [replaces], changes the replacement for the next one.
   */
  fun keepFindInFiles(query: FindInFilesQuery, replaces: Boolean, newTab: Boolean) {
    keptFindInFiles =
      if (replaces) query else query.copy(replacement = lastFindInFiles().replacement)
    SearchSettings.findOptions(
      SearchSettings.FindOptions(
        query.matchCase,
        query.wholeWords,
        query.regex,
        masked = query.fileMask != null,
        newTab,
      ),
    )
    (query.scope as? FindInFilesScope.Directory)?.let { keepFindDirectory(it.path) }
    val project = projectId?.value ?: return
    savedEditors?.addRecentSearch(project, query.query)
    if (replaces) savedEditors?.addRecentReplacement(project, query.replacement.orEmpty())
  }

  /** The file masks for the project's languages ([fileMasks]), on a background thread. */
  fun languageFileMasks(onMasks: (List<String>) -> Unit): kotlinx.coroutines.Job? =
    findKernel?.primaryExtensions { extensions ->
      extensions?.let { onMasks(fileMasks(it)) }
    }

  /** Opens a Find in Files match with its text selected. */
  fun openFindResult(row: FindInFilesRow, inRightSplit: Boolean = false) = onRd {
    withResultPath(row) { path ->
      if (path != null) openSelected(path, row.navigationOffset, row.length, inRightSplit)
    }
  }

  /** Where [row]'s file is, as [EditorFile.path]; null when the backend doesn't have it. */
  private suspend fun findResultPath(row: FindInFilesRow): String? {
    val path = CompletableDeferred<String?>()
    onRdOr({ path.complete(null) }) { withResultPath(row, path::complete) }
    return withTimeoutOrNull(PREVIEW_MS) { path.await() }
  }

  /**
   * By the file's id, as JetBrains Client (`FindInFilesResult.fileId.virtualFile()`):
   * `presentablePath` is only for reading, `src/Main.java` for a file in a folder of the project,
   * but `~/demo/README.md` for one directly in the project's folder `/home/me/demo`.
   */
  private fun withResultPath(row: FindInFilesRow, onPath: (String?) -> Unit) {
    val fileId = fileIdOf(row.fileId)
    if (fileId == null) {
      log("Find in Files: a file id of another kind")
      return onPath(null)
    }
    withFilePath(fileId) { path ->
      if (path == null) log("Find in Files: the backend doesn't have the match's file")
      onPath(path)
    }
  }

  /** Replace in Files' Replace All: the backend replaces every match of [query] itself. */
  fun replaceAllInFiles(query: FindInFilesQuery) {
    findKernel?.replaceAllInFiles(query) ?: log("No project; nothing replaced")
  }

  /**
   * Whether the backend may ask before the file at [path] changes. Its own rule
   * (`NonProjectFileWritingAccessProvider`) isn't in the protocol: a library inside the project's
   * folder counts as the project's here.
   */
  private fun isOutsideProject(path: String) =
    findProjectPath?.let { path.startsWith("$it/") } == false

  /**
   * Replace in Files' Replace for the chosen [rows] of one file: all of them or, when one can't be
   * replaced, none. One that is open, in a tab or the popup's preview, keeps its caret, as in
   * JetBrains Client. Any other is opened in a tab that isn't selected, unless there is no other,
   * so Undo there takes it back (docs/deviations.md D48).
   *
   * For a file outside the project the backend asks the user first, as
   * `ReplaceInProjectManager.ensureUsagesWritable` does ([EditSession.replace]).
   */
  suspend fun replaceInFile(rows: List<FindInFilesRow>, query: FindInFilesQuery): FileReplacement {
    val done = CompletableDeferred<FileReplacement>()
    val path = findResultPath(rows.first()) ?: return FileReplacement.NotOpened
    // Made here and not answered in time: it stays, as a typed character does.
    var made: FileReplacement? = null
    // Then the user has all the time they want.
    var isAsked = false
    // A colour alone can be another scope's: the backend doesn't ask then.
    val mayAsk = rows.first().background != null || isOutsideProject(path)
    fun replaceIn(editor: EditSession, isNew: Boolean) {
      // Not when the wait below ended: the text would change with nothing on the screen saying so.
      if (!done.isActive) return
      val replacement = replacementsInFile(editor.text, rows, query)
      val changes = (replacement as? FileReplacement.Changes)?.made.orEmpty()
      val textChanges = changes.mapNotNull { it.second.change }
      if (textChanges.isEmpty()) {
        done.complete(replacement)
        return
      }
      completion?.cancel()
      val first = textChanges.first()
      val caret = if (isNew) first.offset + first.oldText.length else editor.caret
      // From the last to the first, as they are made.
      val caretAfter = textChanges.asReversed().fold(caret, ::caretAfterChange)
      if (mayAsk) isAsked = true else made = replacement
      editor.replace(
        first.offset,
        first.oldText,
        first.newText,
        caretAfter,
        wholeTextReplaced = false,
        later = textChanges.drop(1),
        mayAsk = mayAsk,
      ) { isAllowed ->
        // One command: refused for one is refused for all, and none before the first moves it.
        val (row, change) = changes.first { it.second.change != null }
        val refused = !isAllowed || replacementRefused(editor.text, row, query, change)
        done.complete(if (refused) FileReplacement.Refused else replacement)
      }
    }
    onRd {
      // Asked first: the backend answers a patch for a read-only file with success and doesn't
      // apply it, so the text here would no longer be the file's.
      val files = vfs ?: return@onRd done.complete(FileReplacement.NotOpened).let {}
      files.findFile.start(lifetime, findFileParams(path, tabUrls[path])).result.advise(lifetime) {
        val properties = runCatching { it.unwrap() }.getOrNull()?.properties
        val open = editSessions.entries.firstOrNull { pathOf(it.key) == path }?.value
        when {
          properties == null -> done.complete(FileReplacement.NotOpened)
          !properties.isWritable -> done.complete(FileReplacement.ReadOnly)
          open != null && open.isReady && path !in caretsToRestore -> replaceIn(open, isNew = false)
          else -> {
            val isNew = path !in caretsToRestore
            whenEditable[path] = { replaceIn(it, isNew) }
            openFile(
              path,
              select = mutableState.value.selectedEditor == null,
              onMissing = { done.complete(FileReplacement.NotOpened) },
            )
          }
        }
      }
    }
    try {
      withTimeoutOrNull(OPEN_TO_REPLACE_MS) { done.await() }
        ?.let {
          return it
        }
      if (isAsked) {
        val isAlive = lifetime.onTerminationIfAlive { done.complete(FileReplacement.NoAnswer) }
        return if (isAlive) done.await() else FileReplacement.NoAnswer
      }
      return made ?: FileReplacement.NoAnswer
    } finally {
      done.cancel()
    }
  }

  /** Search Everywhere's kernel, which also carries `FindInFilesApi`, and its project's folder. */
  @Volatile private var findKernel: SearchKernel? = null
  @Volatile private var findProjectPath: String? = null

  /** A main menu item was chosen: run it with the context at the click (decision 2 of the plan). */
  private fun runMainMenuAction(actionId: String) {
    when (actionId) {
      UNDO -> undo()
      REDO -> redo()
      FIND_IN_PATH -> openFindInFiles()
      VIEW_BREAKPOINTS -> viewBreakpoints()
      REPLACE_IN_PATH -> openFindInFiles(replace = true)
      else ->
        onRd {
          val context = focusedContext() ?: return@onRd log("No project is open; $actionId not run")
          mainMenuRun =
            MainMenuRun(actionId, mainMenuLabel(actionId) ?: actionId, System.nanoTime())
          actionMenus?.runAction(
            actionId,
            MAIN_MENU,
            context,
            done = {
              refreshMainMenu()
              runToolbar?.refresh()
            },
            disabled = { log("$actionId is disabled") },
          )
        }
    }
  }

  /**
   * A run widget button, e.g. `Run`, `Debug` or `Stop`: the backend's action in the widget's place,
   * in the selected editor's context ("Cannot run the current file" when there is none).
   * [clientRow]: a row of the client's own under the backend's, when the button opens a list popup.
   */
  fun runToolbarAction(
    actionId: String,
    bounds: IntRect? = null,
    clientRow: PopupRow? = null,
  ) = onRd {
    val context = actionContext() ?: return@onRd log("No project is open; $actionId not run")
    if (actionId == MORE_RUN_ACTIONS && bounds != null)
      if (backendPopups?.clickedPopupButton(actionId, bounds, clientRow) == false) return@onRd
    actionMenus?.runAction(
      actionId,
      RunToolbar.PLACE,
      context,
      disabled = { log("$actionId is disabled") },
      done = {
        runToolbar?.refresh()
        refreshMainMenu()
      },
      inputEvent = bounds?.let(::clickAt),
    )
  }

  /**
   * Project's + button at [bounds] (window, dp): the backend opens its New menu for the selected
   * row under it (`NewElementAction.ProjectViewPopupHandler`).
   */
  fun newProjectElement(bounds: IntRect) = onRd {
    val project = projectId ?: return@onRd log("No project yet; no New menu")
    val selected = mutableState.value.tree.selectedRows
    val context = toolWindowContext(project, PROJECT_TOOL_WINDOW, selected, null) ?: return@onRd
    if (backendPopups?.clickedPopupButton(NEW_ELEMENT, bounds) == false) return@onRd
    actionMenus?.runAction(
      NEW_ELEMENT,
      HeaderActions.TITLE.place,
      context,
      disabled = { log("$NEW_ELEMENT is disabled") },
      inputEvent = clickAt(bounds),
    )
  }

  /** The project widget was pressed; [bounds]: its place in the window, dp. */
  fun projectWidgetClicked(bounds: IntRect) = onRd {
    if (backendPopups?.clickedPopupButton(ProjectWidget.ACTION, bounds) == false) return@onRd
    projectWidget?.click(bounds) ?: log("No project yet; no project popup")
  }

  /**
   * Has the backend open the project folder [hostPath] ([openOnBackend]); it then appears in
   * [ProjectState.openProjects]. [onResult] gets false, on another thread, when that failed.
   */
  internal fun openOnBackend(hostPath: String, onResult: (Boolean) -> Unit) {
    thread(name = "Open project", isDaemon = true) {
      val opened = runCatching {
        val machine = checkNotNull(connection.backendMachine.outcome.get()) { "No IJent" }
        openOnBackend(
          hostPath,
          machine.ijentPid,
          machine.backendPid,
          machine.isMac,
          machine::isDirectory,
          machine::execute,
        )
      }
      opened.onFailure { failure -> log("Open $hostPath on the backend: $failure") }
      onResult(opened.isSuccess)
    }
  }

  /** A project tab was chosen: a new session shows [hostPath], as after the widget's popup. */
  fun showProject(hostPath: String) = onRd {
    if (hostPath == mutableState.value.project.shownProject) return@onRd
    log("Project switch to $hostPath (tab)")
    onProjectSwitch(hostPath)
  }

  /**
   * File | Close Project, Search Everywhere's Close Project and a project tab's close button:
   * JetBrains Client's `ThinClientCloseProject` (docs/plans/close-project.md). With another project
   * open, the backend's own Close Project action runs: it asks about each program that still runs
   * and then removes the project's solution, which closes the tab. The client's signal
   * (`CodeWithMeConnectionExtModel.closeProject`) closes without asking (D70). The last project:
   * [showWelcomeScreenOrExit].
   *
   * A debugged program that still runs in it is ended or left first, one after another, as
   * `BaseContentCloseListener.canClose(project)` does ([ProjectState.projectClosing]).
   */
  fun closeProject(hostPath: String): Unit = onRd {
    val closing = openSolutions[hostPath] ?: return@onRd log("No open project at $hostPath")
    // The terminals are the shown project's. Asked first: IntelliJ adds the terminal's listener
    // when
    // the project starts, before a debug session's.
    if (hostPath == mutableState.value.project.shownProject)
      confirmTermination { closeProjectNow(hostPath, closing) }
    else closeProjectNow(hostPath, closing)
  }

  private fun closeProjectNow(hostPath: String, closing: Solution) {
    if (openSolutions.size == 1) return showWelcomeScreenOrExit(closing)
    if (mutableState.value.project.projectClosing != null) return
    val programs = connection.debugSessions[closing.projectId.value]
    val running = programs?.state?.value?.tabs?.firstOrNull { !it.stopped }
    if (running != null) {
      val close = processClose()
      val question =
        ProjectClosing(hostPath, running.id, running.name, asks = close == ProcessClose.ASK)
      updateProject { it.copy(projectClosing = question) }
      // Also when the program ends by itself while the question shows.
      programs.whenStopped(running.id) {
        onRd {
          val now = mutableState.value.project.projectClosing
          if (now?.copy(asks = question.asks) != question) return@onRd
          updateProject { it.copy(projectClosing = null) }
          openSolutions[hostPath]?.let { closeProjectNow(hostPath, it) }
        }
      }
      if (!question.asks) programs.close(running.id, close)
      return
    }
    log("Close project $hostPath")
    actionMenus?.runAction(
      CLOSE_PROJECT,
      MAIN_MENU,
      ActionTimestampSetModel(listOf(ProjectTimestampModel(closing.projectId))),
      // Not closed some other way then: a program could still run in it.
      disabled = { log("$hostPath stays open: the backend didn't take $CLOSE_PROJECT") },
    )
  }

  /** The answer to [question]; null is Cancel and keeps the project. */
  fun answerProjectClose(question: ProjectClosing, close: ProcessClose?, doNotAsk: Boolean) = onRd {
    if (mutableState.value.project.projectClosing != question) return@onRd
    updateProject { it.copy(projectClosing = close?.let { question.copy(asks = false) }) }
    if (close == null) return@onRd
    if (doNotAsk) ExitChoices.writeProcessClose(exitChoices, close)
    val project = openSolutions[question.hostPath]?.projectId?.value ?: return@onRd
    connection.debugSessions[project]?.close(question.tabId, close)
  }

  /**
   * `ThinClientWelcomeManager.showWelcomeScreenOrExit`: a remote-dev session with no project left
   * exits the client (`Application.exit`), which `UnattendedHostClientApplicationListener` confirms
   * in [askUserAboutClosing]. Ideate is always such a session.
   */
  private fun showWelcomeScreenOrExit(last: Solution) = askUserAboutClosing(last)

  /**
   * `UnattendedHostClientApplicationListener.askUserAboutClosing`: no exit customization from the
   * backend exits at once; otherwise `exitCall` fires and the backend's question is asked
   * ([SessionState.exitQuestion]), unless it is `exitSilently` or its answer was kept ("Don't ask
   * again"); [answerExit] then tells the backend.
   */
  private fun askUserAboutClosing(last: Solution) {
    if (mutableState.value.exitQuestion != null) return
    if (connection.disconnected.value) {
      log("No connection, so nobody to ask; leaving")
      return exit()
    }
    val model = last.gatewayCustomizationModel
    val info = model.exitCustomizationInfo.value
    if (info == null) {
      log("No exit customization; leaving")
      return exit()
    }
    exitModel = model
    model.exitCall.fire(Unit)
    val remembered = ExitChoices.read(exitChoices, info.key)
    when {
      info.exitSilently -> notifyHostAboutClientExit(ExitAnswer.PRIMARY)
      remembered != null -> notifyHostAboutClientExit(remembered)
      else ->
        mutableState.update {
          it.copy(
            exitQuestion =
              ExitQuestion(
                info.key,
                info.title,
                withOwnName(info.text),
                info.primaryActionButtonText,
                info.secondaryActionButtonText,
                info.thirdActionButtonText,
              ),
          )
        }
    }
  }

  /** The exit question was answered; [doNotAsk]: its "Don't ask again" box was ticked. */
  fun answerExit(answer: ExitAnswer, doNotAsk: Boolean) = onRd {
    val question = mutableState.value.exitQuestion ?: return@onRd
    mutableState.update { it.copy(exitQuestion = null) }
    // DoNotAskOption.Adapter: nothing is kept on Cancel (shouldSaveOptionsOnCancel is false).
    if (doNotAsk && answer != ExitAnswer.CANCEL)
      ExitChoices.write(exitChoices, question.key, answer)
    notifyHostAboutClientExit(answer)
  }

  /**
   * `UnattendedHostClientApplicationListener.notifyHostAboutClientExit`: the answer's action fires
   * and Ideate leaves when its `…WillExit` says so. Leaving goes back to the connect screen, not
   * out of the app (docs/deviations.md D15).
   */
  private fun notifyHostAboutClientExit(answer: ExitAnswer) {
    val model = exitModel ?: return cancelExit()
    val info = model.exitCustomizationInfo.value ?: return cancelExit()
    if (answer != ExitAnswer.CANCEL) sendSaveAll()
    val willExit =
      when (answer) {
        ExitAnswer.PRIMARY -> {
          model.exitPrimaryAction.fire(Unit)
          info.primaryActionWillExit.valueOrNull ?: true
        }
        ExitAnswer.SECONDARY -> {
          model.exitSecondaryAction.fire(Unit)
          info.secondaryActionWillExit.value == true
        }
        ExitAnswer.THIRD -> {
          model.exitThirdAction.fire(Unit)
          info.thirdActionWillExit.value == true
        }
        ExitAnswer.CANCEL -> false
      }
    log("Exit answer $answer; leaving: $willExit")
    if (!willExit) return cancelExit()
    stopsBackend = answer == ExitAnswer.PRIMARY && info.key == STOP_OR_KEEP_RUNNING
    exit()
  }

  private fun cancelExit() {
    quit = null
    exiting = false
  }

  /** The backend knows: quits the app when that was asked for, else ends the session (D15). */
  private fun exit() {
    val quitting = quit ?: return mutableState.update { it.copy(exited = true) }
    quit = null
    quitting()
  }

  /**
   * The app is to quit, as `UnattendedHostClientApplicationListener.canExitApplication`: the
   * question about running terminals ([confirmTermination]), the backend's question, then [quit] on
   * the rd thread; Cancel keeps the app. The client asks for each open project until one answer
   * lets it go, so one question for the connection. With no connection there is nobody to ask, and
   * [quit] runs at once. Called again while it asks (Back pressed twice), it asks nothing more.
   */
  fun exitApplication(quit: () -> Unit) =
    onRdOr(dropped = quit) {
      // Answered already, and the session is about to end.
      if (exiting && this.quit == null) return@onRdOr quit()
      this.quit = quit
      if (exiting || mutableState.value.exitQuestion != null) return@onRdOr
      exiting = true
      val asked = solution ?: openSolutions.values.firstOrNull() ?: return@onRdOr exit()
      confirmTermination { askUserAboutClosing(asked) }
    }

  /**
   * Another project is wanted after the project widget's popup was used: a new session shows it.
   * Not before the widget was clicked: the solutions there at connect must not make the session
   * jump.
   */
  private fun switchTo(hostPath: String?) {
    if (projectWidget?.clicked != true || hostPath == null) return
    log("Project switch to $hostPath")
    onProjectSwitch(hostPath)
  }

  /**
   * A left click in the middle of [bounds] (the button's place in the window, dp), as JetBrains
   * Client sends for a button that opens a popup: the backend puts the popup at that point.
   */
  private fun clickAt(bounds: IntRect, button: Int = 1): MouseEventModel {
    val place = bounds.toBackendPixels()
    return ScreenPointMouseEvent(
      MOUSE_CLICKED,
      0,
      place.center.x,
      place.center.y,
      1,
      button,
      ComponentRect(place.left, place.top, place.width, place.height),
      ComponentRect(-1, -1, -1, -1),
      null,
    )
  }

  /**
   * A menu the backend opened itself (BeActionMenu on `UIAutomationInteractionModel.contextMenu`),
   * as JetBrains Client's `ThinClientPopupsHost.showBeMenu` shows it: e.g. a right click on a
   * commit in the Git log gives `Vcs.Log.ContextMenu` with its items already in
   * [BeActionMenu.response]. The property is only read, never set back to null; each new menu
   * replaces the open one.
   */
  private fun showBackendMenu(menu: BeActionMenu) {
    val groupId = (menu.group as? ActionModelWithId)?.actionId
    if (groupId == null) {
      log("Backend menu without a group id: ${menu.group::class.simpleName}")
      return
    }
    val project = solution?.projectId
    if (project == null) {
      log("Backend menu $groupId with no project open")
      return
    }
    log("Backend menu $groupId at ${menu.context}")
    val serial = menuSerials.incrementAndGet()
    // A panel of a shown tool window is placed by that window; any other place by the popup
    // context, as BackendPopups places popups.
    // ponytail: context types anchorOf doesn't know (e.g. TreeOrTableSelectedItem) open in the
    // middle of the window; add them when one shows up in the log below.
    val direct = menu.context as? BePopupPositionDirectTransferContext
    val place = direct?.let { backendViews.panelPlace(it.luxId) }
    val surface = place?.second ?: direct?.let { debugConsoleOf(it.luxId)?.panel?.surface }
    val anchor =
      if (direct != null && surface != null)
        DpOffset(
          ((surface.x + direct.x) * luxFactor).dp,
          ((surface.y + direct.y) * luxFactor).dp,
        )
      else backendPopups?.anchorOf(menu.context)?.let { DpOffset(it.x.dp, it.y.dp) }
    if (anchor == null) {
      log("Backend menu $groupId: no place for ${menu.context?.let { it::class.simpleName }}")
    }
    // As JetBrains Client's timestamp providers for a component in a tool window: the window's id
    // (BeToolWindowIdTimestampModelProvider) and the window as a control
    // (ControlsIdTimestampProvider
    // with ToolWindowComponentIdOwner). The backend reads the second as the selected tab's
    // component, so an action sees that panel's data, e.g. the Git log's selected commits for Copy
    // Revision Number. Without it the action ran and copied "". A menu placed in a Lux panel also
    // gets the panel's control with the click point (`BeContextIdTimestampModel`), so the backend
    // reads the data of the component under it: the branches tree's selected branch for New Branch
    // from 'master'… and Rename…, which otherwise ran without a branch and showed no dialog.
    // The same for a diagram's menu.
    val timestamps =
      ActionTimestampSetModel(
        listOf(ProjectTimestampModel(project)) +
          place
            ?.first
            ?.let { windowId ->
              listOf(
                BeToolWindowIdTimestampModel(windowId),
                ControlTimestampModel(ToolWindowComponentId(project, windowId)),
              )
            }
            .orEmpty() +
          listOfNotNull(
            direct?.let { position ->
              (backendViews.panelContextId(position.luxId)
                  ?: debugConsoleOf(position.luxId)?.view?.dataId?.valueOrNull
                  ?: paintedEditors.values
                    .firstOrNull { it.view.luxId == position.luxId }
                    ?.view
                    ?.dataId
                    ?.valueOrNull)
                ?.let { contextId ->
                  BeContextIdTimestampModel(contextId, BePoint(position.x, position.y))
                }
            },
          ),
      )
    mutableState.update {
      it.copy(contextMenu = BackendMenu(serial, null, sentByBackend = true, anchor = anchor))
    }
    actionMenus?.showSent(serial, groupId, menu.place, timestamps, menu.response)
  }

  /** Closes the menu the backend opened ([showBackendMenu]); Ideate's own menus stay. */
  fun closeBackendMenu() = mutableState.update {
    if (it.contextMenu?.sentByBackend == true) it.copy(contextMenu = null) else it
  }

  /** The run configuration selector's click: its popup as [SessionState.contextMenu]. */
  fun runConfigurationsMenu() {
    val serial = startMenu()
    onRd {
      val id = projectId ?: return@onRd log("No project yet; no menu")
      actionMenus?.show(
        serial,
        "composite:RunConfigurationsActionGroup",
        "popup@RunToolbarPopup",
        ActionTimestampSetModel(listOf(ProjectTimestampModel(id))),
      )
    }
  }

  /**
   * The main menu's and Find Action's context: that of the pane that had the focus last, before the
   * menu or the popup took it, as `ActionMenu.getDataContext` and `GotoActionAction` take the
   * focused component's. The editor's is [actionContext].
   *
   * shortcut: a window without a context of its own in [toolWindowContext] has the project alone;
   * JetBrains Client also offers the file's actions for a row of Problems (issue 1141).
   */
  private fun focusedContext(): ActionTimestampSetModel? {
    val project = projectId ?: return actionContext()
    return when (focusedPane) {
      FocusedPane.EDITOR -> actionContext()
      FocusedPane.PROJECT -> windowContext(project, PROJECT_TOOL_WINDOW)
      FocusedPane.TOOL_WINDOW -> windowContext(project, (lastFocused as? FocusOwner.Window)?.id)
    }
  }

  /** The context of the tool window [windowId]; the project alone when it has none of its own. */
  private fun windowContext(project: RdProjectId, windowId: String?): ActionTimestampSetModel {
    val rows = mutableState.value.tree.selectedRows
    return toolWindowContext(project, windowId, rows, changesView?.selectionJson())
      ?: ActionTimestampSetModel(listOf(ProjectTimestampModel(project)))
  }

  /**
   * Asks for the Commit window's toolbar (`ChangesViewToolbar.Shared`, the group JetBrains Client's
   * `ChangesViewPanel` shows above the changes list) in the context of the list's selection, sent
   * as the custom data `CHANGES_VIEW_SELECTION` as JetBrains Client does: Rollback, Shelve and Show
   * Diff are enabled for a selected file and act on it.
   */
  fun refreshChangesToolbar() = onRd {
    val context = changesContext() ?: return@onRd
    changesToolbarSerial = menuSerials.incrementAndGet()
    actionMenus?.show(
      changesToolbarSerial,
      CHANGES_TOOLBAR_GROUP,
      CHANGES_TOOLBAR_PLACE,
      context,
      once = true,
    )
  }

  /**
   * A right click or long press on a row of the Commit window's changes list, after it is selected:
   * the backend's `ChangesViewPopupMenuShared` (Commit File…, Rollback…, Show Diff, Move to Another
   * Changelist…, Jump to Source, Shelve Changes…, …) in [SessionState.contextMenu], in the same
   * selection context as the toolbar, as `CommitChangesViewWithToolbarPanel` installs it.
   */
  fun changesMenu() {
    val serial = startMenu()
    onRd {
      changesMenuSerial = serial
      val context = changesContext() ?: return@onRd log("No changes list; no menu")
      actionMenus?.show(serial, CHANGES_POPUP_GROUP, CHANGES_POPUP_PLACE, context)
    }
  }

  /**
   * A double click, Enter or Show Diff on a file of the changes list: the list's one diff preview,
   * by `ChangesViewDiffApi.performDiffAction` as JetBrains Client's
   * `FrontendCommitChangesViewWithToolbarPanel`.
   */
  fun changesShowDiff() = onRd {
    changesView?.showDiff() ?: log("No changes list; no diff")
  }

  /**
   * The context JetBrains Client sends for the changes list: the project, the Commit window and the
   * list's selection as `CHANGES_VIEW_SELECTION` ([ChangesViewClient.selectionJson]).
   */
  private fun changesContext(): ActionTimestampSetModel? {
    val project = projectId ?: return null
    val selection = changesView?.selectionJson() ?: return null
    return toolWindowContext(project, COMMIT_TOOL_WINDOW, emptyList(), selection)
  }

  /**
   * The backend's items, then Expand All and Collapse All on the client's own tree, as IntelliJ's
   * `TreeExpander` does on JetBrains Client's. The backend hides its `ExpandAll`, `CollapseAll` and
   * `ChangesView.SelectFile` here (it has no tree for them), so they are added; Select File is left
   * out.
   */
  private fun changesToolbarEntries(entries: List<MenuEntry>): List<MenuEntry> =
    entries.filterNot { (it as? MenuItem)?.id in setOf("ExpandAll", "CollapseAll") } +
      listOf(
        MenuItem(
          IdeateBundle.message("tree.expand.all"),
          iconPath = "expui/general/expandAll.svg",
          onClick = { changesView?.expandAll() },
        ),
        MenuItem(
          IdeateBundle.message("tree.collapse.all"),
          iconPath = "expui/general/collapseAll.svg",
          onClick = { changesView?.collapseAll() },
        ),
      )

  /**
   * The quick fixes of the problem at highlight [highlightId] in [path], as JetBrains Client loads
   * them when a problem is selected, into [ProblemsState.problemFixes].
   */
  fun loadProblemQuickFixes(path: String, highlightId: Long) = onRd {
    val fixes = problemQuickFixes ?: return@onRd
    val fileId =
      compositeIds[path]?.fileId as? RdFileIdNew
        ?: return@onRd log("No backend file id for $path; no quick fixes")
    updateProblems { it.copy(problemFixes = null) }
    fixes.load(fileId, highlightId) { loaded ->
      updateProblems { it.copy(problemFixes = ProblemFixes(highlightId, loaded)) }
    }
  }

  /** Runs quick fix [intentionId] of the loaded problem, with the caret on the problem. */
  fun runProblemQuickFix(offset: Int, intentionId: String) {
    moveCaret(offset)
    onRd {
      problemQuickFixes?.execute(intentionId)
      updateProblems { it.copy(problemFixes = null) }
    }
  }

  /**
   * The Problems view's View Options changed; kept in JetBrains Client's workspace file as
   * `ProblemsViewState` (read back in [reopenEditors]).
   */
  fun setProblemsOptions(options: ProblemsOptions) {
    updateProblems { it.copy(problemsOptions = options) }
    projectId?.value?.let { id -> savedEditors?.saveProblemsOptions(id, options) }
  }

  /**
   * A Structure tab was chosen; kept in JetBrains Client's workspace file as `StructureViewState`
   * (read back in [reopenEditors]), as `StructureViewWrapperImpl` keeps `selectedTab`.
   */
  fun setStructureTab(tab: String) {
    mutableState.update { it.copy(structureTab = tab) }
    projectId?.value?.let { id -> savedEditors?.saveStructureTab(id, tab) }
  }

  /** A main menu item that ran: its id, its label and when it started. */
  private class MainMenuRun(val actionId: String, val label: String, val started: Long)

  /** The last main menu item that ran; rd thread only. */
  private var mainMenuRun: MainMenuRun? = null

  /** The pane that had the focus last; set on the rd thread only. */
  private val focusedPane: FocusedPane
    get() = mutableState.value.toolWindowsState.focusedPane

  /**
   * The main menu item that ran in the last few seconds, which what the backend opens now belongs
   * to. ponytail: a time window, not the action's own id; a popup opened by something else within
   * it would be put on that item.
   */
  private fun recentMainMenuRun(): MainMenuRun? = mainMenuRun?.takeIf {
    System.nanoTime() - it.started < MAIN_MENU_REACTION_NANOS
  }

  /** The label of main menu item [actionId], e.g. "Type Hierarchy"; null when it isn't there. */
  private fun mainMenuLabel(actionId: String): String? {
    fun find(entries: List<MenuEntry>): String? = entries.firstNotNullOfOrNull { entry ->
      when (entry) {
        is MenuItem -> entry.label.takeIf { entry.id == actionId }
        is SubMenu -> find(entry.entries)
        else -> null
      }
    }
    return find(mutableState.value.mainMenu)
  }

  /** A main menu item opened something Ideate can't show: say so, and log its action id. */
  private fun notSupported(run: MainMenuRun, what: String) {
    log("${run.actionId} opened $what, which Ideate doesn't show")
    mainMenuRun = null
    mutableState.update {
      it.copy(
        notice =
          Notice("${run.label} is not supported in Ideate yet", (it.notice?.serial ?: 0) + 1),
      )
    }
  }

  /** A backend popup with content Ideate can't draw: after a main menu item, it is cancelled. */
  private fun popupAfterMainMenu(popup: BackendPopup) {
    val run = recentMainMenuRun() ?: return
    backendPopups?.cancel(popup)
    notSupported(run, "popup ${popup.id}")
  }

  /**
   * The backend shows tool window [windowId]: after a main menu item, said when Ideate has no
   * button for it.
   */
  private fun toolWindowAfterMainMenu(windowId: String) {
    val run = recentMainMenuRun() ?: return
    val buttons = toolWindowButtons(mutableState.value.toolWindowsState.toolWindows)
    if (buttons.all.any { it.id == windowId }) return
    notSupported(run, "tool window $windowId")
    backendViews.hideOnBackend(windowId)
  }

  /** The selected editor's action context (which has the project), else just the project's. */
  private fun actionContext(): ActionTimestampSetModel? =
    selectedEditSession()?.actionTimestamps()
      ?: projectId?.let { ActionTimestampSetModel(listOf(ProjectTimestampModel(it))) }

  /**
   * Search Everywhere's Actions tab for [pattern]: the best [UPDATED_MATCHES] matches, updated by
   * the backend in the place `GoToAction` and [focusedContext], then matched and ordered again with
   * that state. [answer] runs on the rd thread; twice when the options of the Settings pages have
   * to be asked for first ([withOptions], else they are used only when they are there).
   */
  internal fun searchActions(
    pattern: String,
    includeDisabled: Boolean,
    withOptions: Boolean,
    isCurrent: () -> Boolean = { true },
    answer: (ActionResults) -> Unit,
  ) = onRd {
    if (!isCurrent()) return@onRd
    val context = focusedContext() ?: return@onRd log("No project is open; no action search")
    val menus = actionMenus ?: return@onRd
    readActionGroups(menus, context)
    val candidates = actionSearch.candidates(pattern)
    val backendCandidates = candidates.filterNot(actionSearch::isClientAction)
    // The groups on their paths too, in the same round: a row shows the first path whose groups
    // are all visible (`GroupMapping.updateBeforeShowSuspend`).
    val groupIds = actionSearch.pathGroupIds(backendCandidates) - backendCandidates.toSet()
    menus.updateAll(backendCandidates + groupIds, ACTION_SEARCH_PLACE, context, isCurrent) { answers
      ->
      if (!isCurrent()) return@updateAll
      val presentations =
        answers.filterKeys { it in candidates } +
          actionSearch
            .clientPresentations(
              resizeActions + MainMenuClientItems.changingLabels(mutableState.value),
              EditorSwitch.entries.associate { it.actionId to it.isOn(mutableState.value) },
            ) {
              IdeScale.isOn(it) &&
                MainMenuClientItems.isOn(it, mutableState.value) &&
                (ToolWindowAction.of(it)?.needsWindow != true || it in resizeActions)
            }
            .filterKeys { it in candidates }
      fun answerWith(options: SearchableOptions?, isLoading: Boolean) =
        answer(
          actionSearch.results(
            pattern,
            includeDisabled,
            presentations,
            groupPresentations = answers,
            shortcutOf = { ActionMenus.shortcutText(it) },
            iconPath = { icon -> iconPaths(icon).firstOrNull() },
            settings = remoteSettings?.takeIf { it.isReady() }?.pages()?.roots.orEmpty(),
            options = options,
            isLoading = isLoading,
          ),
        )
      val loader = connection.searchableOptions
      val protocol = luxProtocol
      val asks = withOptions && pattern.isNotBlank() && !actionSearch.disconnected
      if (!asks || loader.options != null || protocol == null)
        return@updateAll answerWith(loader.options, isLoading = false)
      answerWith(null, isLoading = true)
      loader.load(protocol.remoteSearchableOptions) { options ->
        if (isCurrent()) answerWith(options, isLoading = false)
      }
    }
  }

  /**
   * The options on all Settings pages, for the Settings window's search field: asked for with its
   * first text. [done] gets null when there are none; it runs on the rd thread.
   */
  fun loadSearchableOptions(done: (SearchableOptions?) -> Unit) =
    onRdOr({ done(null) }) {
      val protocol = luxProtocol ?: return@onRdOr done(null)
      connection.searchableOptions.load(protocol.remoteSearchableOptions, done)
    }

  /** Opens the dialog for a new keyboard shortcut of [actionId]. */
  fun assignShortcut(actionId: String) {
    if (allowsKeyboardShortcut(actionId)) mutableState.update { it.copy(assignShortcut = actionId) }
  }

  /** The dialog for [SessionState.assignShortcut] has closed. */
  fun assignShortcutClosed() = mutableState.update { it.copy(assignShortcut = null) }

  /** Runs [actionId] on the screen, as a row of Find Action does. */
  fun chooseAction(actionId: String) = mutableState.update { it.copy(chosenAction = actionId) }

  /** The screen has taken [SessionState.chosenAction]. */
  fun foundActionTaken() = mutableState.update { it.copy(chosenAction = null) }

  /**
   * A row of the Actions tab was chosen and no Ideate handler took it: runs [actionId] in the place
   * `GoToAction` and [focusedContext], as `GotoActionAction.openOptionOrPerformAction`.
   */
  fun runFoundAction(actionId: String) = onRd {
    // JetBrains Client's ThinClientCloseProject runs, also when the backend registers its own.
    if (actionId == CLOSE_PROJECT) {
      mutableState.value.project.shownProject?.let(::closeProject)
      return@onRd
    }
    if (actionId == OPEN_IN_RIGHT_SPLIT) {
      openInRightSplit(mutableState.value.tree.selectedFiles)
      return@onRd
    }
    // A frontend-only row (greyed): JetBrains Client runs it on its side; Ideate has no handler.
    // The status bar says so, in the words the main menu's unsupported items use.
    if (actionId.startsWith(FRONTEND_ONLY_ID_PREFIX)) {
      // From the row's text, not the id: a label can hold "/" ("Data Source from File/Folder").
      val label =
        actionSearch.clientPresentations()[actionId]?.let(ActionMenus::label)
          ?: actionId.removePrefix(FRONTEND_ONLY_ID_PREFIX)
      log("${actionId.removePrefix(FRONTEND_ONLY_ID_PREFIX)} is a frontend-only action; not run")
      mutableState.update {
        it.copy(
          notice = Notice("$label is not supported in Ideate yet", (it.notice?.serial ?: 0) + 1),
        )
      }
      return@onRd
    }
    val context = focusedContext() ?: return@onRd log("No project is open; $actionId not run")
    actionMenus?.runAction(
      actionId,
      ACTION_SEARCH_PLACE,
      context,
      disabled = { log("$actionId is disabled") },
      done = {
        refreshMainMenu()
        runToolbar?.refresh()
      },
    )
  }

  /**
   * A shortcut no view took (the window root's keymap dispatcher): runs the first enabled one of
   * [actionIds] on the backend in the project's context, without the editor's, so an editor action
   * is disabled there as in IntelliJ with the focus elsewhere. [answered] gets whether one is on.
   */
  fun runWindowAction(actionIds: List<String>, answered: (enabled: Boolean) -> Boolean) {
    val disabled = { answered(false).let {} }
    // Nothing to ask without a project: the key goes on at once, not after the dispatcher's wait.
    if (projectId == null) return disabled()
    onRdOr(disabled) {
      val project = projectId ?: return@onRdOr disabled()
      val menus = actionMenus ?: return@onRdOr disabled()
      // The focused tool window's context, as its right-click menu has it (row 146): Show Diff on
      // the Commit list's selected file.
      val context = windowContext(project, activeToolWindow)
      menus.runFirstEnabled(
        actionIds,
        KEYBOARD_PLACE,
        context,
        disabled = disabled,
        enabled = { answered(true) },
        again = { _ -> context },
      )
    }
  }

  /**
   * A shortcut in the editor, e.g. ⌘B: runs the first enabled one of [actionIds] on the backend at
   * the selected editor's caret; [answered] tells whether one is on there. Where it navigates
   * arrives as a caret move (same file) or as a backend editor selection
   * ([followBackendSelection]). When [answered] gives false, nobody waits for the action any more
   * and it doesn't run.
   */
  fun runEditorAction(
    actionIds: List<String>,
    answered: (enabled: Boolean) -> Boolean = { true },
  ) {
    val disabled = { answered(false).let {} }
    onRdOr(disabled) {
      // `ShowParameterInfoAction.isValidForLookup`: the parameters show beside the list.
      if (PARAMETER_INFO !in actionIds) completion?.cancel()
      val session =
        selectedEditSession()
          ?: return@onRdOr disabled().also { log("No editor; $actionIds not run") }
      val indent = indentOf(mutableState.value.statusWidgets)
      if ("EditorTab" in actionIds && indent != null && session.tabInColumns(indent)) {
        answered(true)
        return@onRdOr
      }
      // Known here, so the backend isn't asked: none of them runs with the list open.
      val candidates = actionIds.filterNot {
        it in CHOOSE_LOOKUP_ITEM ||
          it == "EditorIndentSelection" && session.carets.none { caret -> caret.hasSelection }
      }
      val menus = actionMenus ?: return@onRdOr disabled()
      log("${candidates.joinToString()} at offset ${session.caret}")
      menus.runFirstEnabled(
        candidates,
        KEYBOARD_PLACE,
        session.actionTimestamps(),
        disabled = disabled,
        enabled = { answered(true) },
        again = session::actionTimestamps,
      )
    }
  }

  /**
   * The fix the hover popup offers for the problem at [offset], as JetBrains Client's
   * `ThinClientTooltipActionProvider` asks (docs/plans/problems-view.md, step C):
   * `calcHoverTooltip` with `SessionRequest(editor, offset, forInlineDocumentation = false, "",
   * "")`; [found] gets null when the backend has none.
   */
  fun hoverFix(path: String, offset: Int, found: (HoverFix?) -> Unit) = onRd {
    val session = sessionOf(path) ?: return@onRd found(null)
    val model = solution?.quickDocHostModel ?: return@onRd found(null)
    model.calcHoverTooltip
      .start(lifetime, SessionRequest(session.editorId, offset, false, "", ""))
      .result
      .advise(lifetime) { result ->
        val tooltip = runCatching { result.unwrap() }.getOrNull()
        log("Hover fix at $offset: ${tooltip?.text} (action ${tooltip?.actionId})")
        found(tooltip?.let { HoverFix(it.text, it.actionId) })
      }
  }

  /**
   * What answers one shown documentation, in the popup or the tool window: its requests end with
   * [lifetime], and the backend's [session] has the pages of its links. The page itself is in
   * [SessionState]. Moving it to the window hands this over, as
   * `DocumentationToolWindowManager.showInToolWindow(ui)` does.
   */
  private class DocumentationBrowser(
    val lifetime: LifetimeDefinition,
    val isHover: Boolean = false,
    /** The suggestion it is about: the ids of the completion list and of the item. */
    val suggestion: Pair<String, String>? = null,
  ) {
    var session: QuickDocSession? = null
  }

  private var documentationPopup: DocumentationBrowser? = null

  /** The suggestion the tool window was last asked for, also if it has no page. */
  private var documentationWindowSuggestion: Pair<String, String>? = null
  private var documentationWindow: DocumentationBrowser? = null
  /** Asked for, for the window, which keeps its page until the answer. */
  private var documentationNext: DocumentationBrowser? = null
  private var documentationWindowShown = false
  /** When F1 last put a page into the window; F1 again soon after that focuses it. */
  private var documentationShownAt: Long? = null

  /**
   * Quick Documentation (F1) of the symbol at the caret of the selected file, as
   * `DocumentationManager.actionPerformed`: the tool window on screen takes the focus, as it
   * follows the caret anyway, or without Auto-Update gets the page. Else the popup opens, or the
   * tool window without Show Documentation Popup First.
   */
  fun openQuickDocumentation() = onRd {
    if (selectedEditSession() == null) return@onRd
    val options = mutableState.value.documentationOptions
    if (selectedSuggestion() != null) {
      // DocumentationManager.actionPerformed: again, it focuses the popup beside the list.
      if (documentationPopup?.suggestion != null)
        mutableState.update {
          it.copy(quickDocumentation = it.quickDocumentation?.copy(isFocused = true))
        }
      else if (!documentationWindowShown || !options.autoUpdate) openDocumentationPopup()
      return@onRd
    }
    val isSecond =
      documentationShownAt?.let { System.nanoTime() - it < DOCUMENTATION_FOCUS_NANOS } == true
    if (documentationWindowShown && (options.autoUpdate || isSecond)) {
      documentationShownAt = null
      showToolWindow(DOCUMENTATION_WINDOW, focus = true)
    } else if (documentationWindowShown || !options.popupFirst) {
      loadDocumentationWindow(isAsked = true)
    } else {
      openDocumentationPopup()
    }
  }

  /**
   * The popup opens with the page, or after [DOCUMENTATION_WAIT_MS] without one
   * (`showDocumentationPopup`).
   */
  private fun openDocumentationPopup() {
    val path = mutableState.value.selectedEditor ?: return
    documentationPopup?.lifetime?.terminate()
    val suggestion = selectedSuggestion()
    val browser = DocumentationBrowser(lifetime.createNested(), suggestion = suggestion)
    documentationPopup = browser
    mutableState.update { it.copy(quickDocumentation = null) }
    val empty = QuickDocumentation(path, isFocused = suggestion == null)
    val showLoading = {
      if (browser.lifetime.isAlive) changeDocumentation(browser) { it ?: empty }
    }
    markupTimer.schedule({ onRd(showLoading) }, DOCUMENTATION_WAIT_MS, TimeUnit.MILLISECONDS)
    loadDocumentation(browser, path, offset = null) { page ->
      // Without a symbol there's no session: "No documentation found.", an empty page.
      changeDocumentation(browser) { empty.opened(page ?: DocumentationPage("")) }
    }
  }

  /** A character was typed: new errors wait [ERRORS_AFTER_TYPING_MS] from now. */
  private fun errorsWaitForTyping() {
    errorsWaitUntilNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ERRORS_AFTER_TYPING_MS)
    errorsShownLater?.cancel(false)
    errorsShownLater =
      markupTimer.schedule(
        { onRd(::showHeldHighlighters) },
        ERRORS_AFTER_TYPING_MS,
        TimeUnit.MILLISECONDS,
      )
  }

  /**
   * As in JetBrains Client, an error doesn't flash up in a half-typed word: it waits while the user
   * types, in any document, and while this one's completion list is open. Those already shown stay.
   */
  private fun errorsWait(documentId: RdDocumentId) =
    System.nanoTime() - errorsWaitUntilNanos < 0 ||
      mutableState.value.lookup?.let { it.path == pathOf(documentId) } == true

  private fun showHeldHighlighters() =
    heldHighlighters.values.flatten().forEach(HeldHighlighters::flush)

  /** The ids of the completion list in the selected editor and of its selected item. */
  private fun selectedSuggestion(): Pair<String, String>? {
    val state = mutableState.value
    val lookup = state.lookup?.takeIf { it.path == state.selectedEditor } ?: return null
    return lookup.items.getOrNull(lookup.selected)?.let { lookup.requestId to it.id }
  }

  /**
   * The completion list as it is now, null once it is closed. Its documentation closes with it and
   * follows its selected item, keeping the page until the next one is there (`LookupPopupContext`).
   */
  internal fun showLookup(lookup: Lookup?) {
    val shown = documentationPopup?.takeIf { it.suggestion != null }
    val wasOpen = mutableState.value.lookup != null
    if (lookup == null && shown != null) {
      shown.lifetime.terminate()
      documentationPopup = null
      // In one step: without the list the documentation would show at the caret for a moment.
      mutableState.update { it.copy(quickDocumentation = null, lookup = null) }
    }
    mutableState.update { it.copy(lookup = lookup) }
    if (wasOpen && lookup == null) showHeldHighlighters()
    val suggestion = selectedSuggestion()
    if (
      documentationWindowShown &&
        mutableState.value.documentationOptions.autoUpdate &&
        suggestion != documentationWindowSuggestion
    )
      loadDocumentationWindow(isAsked = false)
    val path = lookup?.path
    if (shown == null || path == null || suggestion == null || suggestion == shown.suggestion)
      return
    shown.lifetime.terminate()
    val browser = DocumentationBrowser(lifetime.createNested(), suggestion = suggestion)
    documentationPopup = browser
    loadDocumentation(browser, path, offset = null) { page ->
      changeDocumentation(browser) { before ->
        QuickDocumentation(path, isFocused = before?.isFocused == true)
          .opened(page ?: DocumentationPage(""))
      }
    }
  }

  /**
   * The mouse rests on the symbol at [offset] of [path]: its page for the hover popup, or in the
   * tool window on screen that follows the source, as `calcTargetDocumentationInfo`. Nothing shows
   * without a page. Null: the hover popup is closed.
   */
  fun hoverDocumentation(path: String, offset: Int?) = onRd {
    // Not over F1's popup (`isAnotherPopupFocused`).
    if (documentationPopup?.isHover == false) return@onRd
    endDocumentationPopup()
    val options = mutableState.value.documentationOptions
    if (offset == null || !options.onHover) return@onRd
    if (documentationWindowShown && documentationWindow != null && options.autoUpdate) {
      loadDocumentationWindow(isAsked = false, path, offset)
      return@onRd
    }
    val browser = DocumentationBrowser(lifetime.createNested(), isHover = true)
    documentationPopup = browser
    loadDocumentation(browser, path, offset) { page ->
      if (!page?.html.isNullOrEmpty())
        changeDocumentation(browser) { QuickDocumentation(path, isHover = true).opened(page!!) }
    }
  }

  /**
   * The symbol at [offset] of [path], or at the caret, as JetBrains Client's `AsyncTarget` asks for
   * it; null without one.
   */
  private fun loadDocumentation(
    browser: DocumentationBrowser,
    path: String,
    offset: Int?,
    answered: (DocumentationPage?) -> Unit,
  ) {
    val editor = (if (offset == null) selectedEditSession() else sessionOf(path)) ?: return
    val model = solution?.quickDocHostModel ?: return
    val (list, item) = browser.suggestion ?: ("" to "")
    model.startQuickDocSession
      .start(
        browser.lifetime,
        SessionRequest(editor.editorId, offset ?: editor.caret, false, list, item),
      )
      .result
      .advise(browser.lifetime) { result ->
        browser.session = runCatching { result.unwrap() }.getOrNull()
        answered(browser.session?.let { documentationPage(it.initialInfo) })
      }
  }

  /** Changes what [browser] shows, wherever that is by now; nothing once it is closed. */
  private fun changeDocumentation(
    browser: DocumentationBrowser,
    change: (QuickDocumentation?) -> QuickDocumentation?,
  ) = mutableState.update {
    when (browser) {
      documentationPopup -> it.copy(quickDocumentation = change(it.quickDocumentation))
      documentationWindow -> it.copy(documentationWindow = change(it.documentationWindow))
      else -> it
    }
  }

  /**
   * Puts the page of the symbol at the caret into the tool window. [isAsked]: by F1, which opens
   * the window and also says that there is no page; else the window follows the caret
   * (`DocumentationToolWindowUpdater`), or the mouse at [offset] of [file], and keeps its page
   * where there is no symbol, or the same.
   */
  private fun loadDocumentationWindow(
    isAsked: Boolean,
    file: String? = null,
    offset: Int? = null,
  ) {
    val path = file ?: mutableState.value.selectedEditor ?: return
    documentationNext?.lifetime?.terminate()
    val suggestion = if (offset == null) selectedSuggestion() else null
    documentationWindowSuggestion = suggestion
    val browser = DocumentationBrowser(lifetime.createNested(), suggestion = suggestion)
    documentationNext = browser
    loadDocumentation(browser, path, offset) { page ->
      documentationNext = null
      val shown = mutableState.value.documentationWindow?.page
      if (!isAsked && (page == null || page.html == shown?.html)) browser.lifetime.terminate()
      else
        setDocumentationWindow(
          browser,
          QuickDocumentation(path).opened(page ?: DocumentationPage("")),
          isAsked,
        )
    }
  }

  private fun setDocumentationWindow(
    browser: DocumentationBrowser,
    documentation: QuickDocumentation,
    show: Boolean,
  ) {
    documentationWindow?.lifetime?.terminate()
    documentationWindow = browser
    mutableState.update {
      it.copy(
        documentationWindow = documentation,
        toolWindowsState =
          it.toolWindowsState.copy(
            toolWindows = it.toolWindowsState.toolWindows.withDocumentation(true),
          ),
      )
    }
    if (!show) return
    documentationShownAt = System.nanoTime()
    showToolWindow(DOCUMENTATION_WINDOW)
  }

  /** The caret moved while the tool window is on screen. */
  fun updateDocumentationWindow() = onRd {
    if (documentationWindow != null && mutableState.value.documentationOptions.autoUpdate)
      loadDocumentationWindow(isAsked = false)
  }

  /** Open in Documentation Tool Window, and F1 in the popup: its page and history move there. */
  fun moveDocumentationToWindow() = onRd {
    val browser = documentationPopup ?: return@onRd
    val documentation = mutableState.value.quickDocumentation ?: return@onRd
    documentationNext?.lifetime?.terminate()
    documentationNext = null
    documentationPopup = null
    mutableState.update { it.copy(quickDocumentation = null) }
    setDocumentationWindow(
      browser,
      documentation.copy(isHover = false, isFocused = true),
      show = true,
    )
  }

  /** Close Tab: without its page the window goes away. */
  fun closeDocumentationWindow() = onRd {
    documentationNext?.lifetime?.terminate()
    documentationNext = null
    documentationWindow?.lifetime?.terminate()
    documentationWindow = null
    mutableState.update {
      it.copy(
        documentationWindow = null,
        toolWindowsState =
          it.toolWindowsState.copy(
            toolWindows = it.toolWindowsState.toolWindows.withDocumentation(false),
          ),
      )
    }
  }

  fun setDocumentationOptions(options: DocumentationOptions) {
    savedEditors?.saveDocumentationOptions(options)
    mutableState.update { it.copy(documentationOptions = options) }
  }

  /**
   * A click on a link in the popup, or [inWindow] in the tool window, as
   * `DocumentationBrowser.handleLinkRequest`: a `psi_element://` link is the next page, a web
   * address opens in the browser after the usual question.
   */
  fun openDocumentationLink(url: String, inWindow: Boolean = false) = onRd {
    if (QuickDocumentation.isWebLink(url)) {
      // The popup is a window of its own and would cover the question.
      if (!inWindow) closeQuickDocumentation()
      mutableState.update { it.copy(urlsToOpen = it.urlsToOpen + url) }
      return@onRd
    }
    if (!QuickDocumentation.isBackendLink(url)) return@onRd
    val browser = (if (inWindow) documentationWindow else documentationPopup) ?: return@onRd
    val from =
      mutableState.value
        .let { if (inWindow) it.documentationWindow else it.quickDocumentation }
        ?.page ?: return@onRd
    val request = browser.lifetime
    browser.session?.fetchInfoByLink?.start(request, url)?.result?.advise(request) { result ->
      // The backend has no page for the link: the shown one stays, as there.
      val info = runCatching { result.unwrap() }.getOrNull() ?: return@advise
      changeDocumentation(browser) { shown ->
        if (shown?.page !== from) shown else shown.opened(documentationPage(info))
      }
    }
  }

  /** Back and Forward in the popup. */
  fun changeDocumentation(change: (QuickDocumentation) -> QuickDocumentation) =
    mutableState.update {
      it.copy(quickDocumentation = it.quickDocumentation?.let(change))
    }

  /** Back and Forward in the tool window. */
  fun changeDocumentationWindow(change: (QuickDocumentation) -> QuickDocumentation) =
    mutableState.update {
      it.copy(documentationWindow = it.documentationWindow?.let(change))
    }

  fun closeQuickDocumentation() = onRd { endDocumentationPopup() }

  private fun endDocumentationPopup() {
    documentationPopup?.lifetime?.terminate()
    documentationPopup = null
    mutableState.update { it.copy(quickDocumentation = null) }
  }

  private fun documentationPage(info: QuickDocElementInfo) =
    DocumentationPage(
      info.descriptionHtml?.parts.orEmpty().joinToString("") { it.text },
      info.locationText,
      info.locationIcon?.let(::iconPaths).orEmpty(),
    )

  /**
   * The symbol at [offset] that a ⌘-click (Ctrl-click) would go to, for the underline while the
   * pointer is over it, as JetBrains Client's `FrontendCtrlClickHost` asks; [found] gets null for
   * none or while the backend is indexing.
   */
  fun linkAt(path: String, offset: Int, found: (IntRange?) -> Unit) = onRd {
    val session = sessionOf(path) ?: return@onRd found(null)
    val model = solution?.hyperlinkHighlightingModel ?: return@onRd found(null)
    model.getElementRange
      .start(lifetime, HyperlinkHighlightingArgs(session.editorId, offset, BrowseMode.Declaration))
      .result
      .advise(lifetime) { result ->
        val range =
          (runCatching { result.unwrap() }.getOrNull() as? HyperlinkHighlightingResult)
            ?.textRange
            ?.takeIf { it.endOffset > it.startOffset }
        found(range?.let { it.startOffset until it.endOffset })
      }
  }

  /** [EditorFile.tabSize], as the backend sent it for a document's editors. */
  private val tabSizes = mutableMapOf<RdDocumentId, Int>()
  private val indentGuides = mutableMapOf<RdDocumentId, IndentGuides.Made>()
  /** The text controls of the editors in tabs, e.g. for their `altEnterModel`. */
  private val tabControls = mutableMapOf<ShownEditor, TextControlModel>()

  /** The backend's editor of an SVG; [panel] holds its text and picture there. */
  private class SvgEditor(var path: String, val panel: LxPanel?)

  private val svgEditors = mutableMapOf<RdFileEditorCompositeId, SvgEditor>()
  /** The last bulb request; a new one ends it, as each caret stop asks again. */
  private val bulbRequests = SequentialLifetimes(lifetime)

  /**
   * The light bulb for the caret at [offset] in the selected file, as JetBrains Client asks for it
   * after each caret stop (docs/plans/intention-popup.md, addendum 09:11): `altEnterPopup(offset)`,
   * and a bulb when the list has items. [found] gets IntelliJ's icon (`LightBulbUtil.getIcon`: the
   * red quick-fix bulb when an error fix is listed, else the intention bulb) or null for none.
   */
  fun bulbAt(offset: Int, found: (String?) -> Unit) = onRd {
    val session = selectedEditSession() ?: return@onRd found(null)
    val control =
      tabControls[shownEditor(session.documentId)]
        ?: return@onRd found(null).also { log("Bulb at $offset: no tab control") }
    val request = bulbRequests.next()
    control.altEnterModel.altEnterPopup
      .start(request, RdPopupMenuSessionParameters(offset))
      .result
      .advise(request) { result ->
        val answer = runCatching { result.unwrap() }
        val model = answer.getOrNull() as? RdPopupMenuModelBase
        if (model == null) {
          log("Bulb at $offset: no list (${answer.exceptionOrNull() ?: answer.getOrNull()})")
          request.terminate()
          return@advise found(null)
        }
        model.items.adviseOnce(request) { items ->
          val rows = items.value.filterNot { it.isSeparator }
          log("Bulb at $offset: ${rows.size} rows, kinds ${rows.map { it.kind }.distinct()}")
          found(bulbIcon(rows.map { it.kind }))
          // ponytail: the list is asked again on Alt+Enter; this session only gives the bulb.
          request.terminate()
        }
      }
  }

  private fun intentionPreviews(listLifetime: Lifetime): IntentionPreviews? {
    val session = selectedEditSession() ?: return null
    val control = tabControls[shownEditor(session.documentId)] ?: return null
    return IntentionPreviews(
      listLifetime,
      control.altEnterModel,
      session.caret,
      pathOf(session.documentId),
      isOn = savedEditors?.showsIntentionPreview() != false,
      saveIsOn = { savedEditors?.saveShowsIntentionPreview(it) },
      ::log,
      later = { millis, action ->
        markupTimer.schedule({ onRd(action) }, millis, TimeUnit.MILLISECONDS)
      },
    )
  }

  /** [row] of Alt+Enter's list is the selected one: its preview comes beside the list. */
  internal fun previewIntention(popup: BackendPopup, list: PopupList, row: PopupRow) = onRd {
    popup.previews?.select(list.rows, row)
  }

  internal fun toggleIntentionPreview(popup: BackendPopup) = onRd { popup.previews?.toggle() }

  /** Ctrl+Space: basic completion at the caret of the selected file. */
  fun complete() = onRd {
    val path = completionPath() ?: return@onRd
    val session = selectedEditSession() ?: return@onRd
    completion?.complete(path, session) ?: log("Completion is not connected yet")
  }

  fun lookupKey(key: LookupKey) = onRd { completion?.key(key) }

  /** Escape: closes the Parameter Info popup. */
  fun closeParameterInfo() = onRd { parameterInfo.close() }

  /** The image cache backend dialogs share (docs/lux-protocol.md); null before connecting. */
  val luxImages: io.github.safeuq.ideate.client.ui.lux.LuxImages?
    get() = luxDialogs?.images

  /** Input for backend dialog [dialogId]: mouse, keys, focus, closing. */
  /** The Project window's content area for a pane the backend paints; see [ProjectViewPanes]. */
  fun resizeProjectPanel(x: Int, y: Int, width: Int, height: Int) = onRd {
    projectViews.resizePanel(x, y, width, height)
  }

  /** The pane's panel lost what it had painted (a new size): the backend paints it all again. */
  fun repaintProjectPanel() = onRd { projectViews.repaintPanel() }

  fun projectPanelEvent(event: com.jetbrains.rd.ide.model.LxEvent) = onRd {
    panelMouse.toSend(event)?.let { projectViews.panelEvent(it) }
  }

  /** Run, Build: tab [index] of backend window [windowId] was picked. */
  fun selectBackendTab(windowId: String, index: Int) = onRd {
    backendViews.selectTab(windowId, index)
  }

  fun pinBackendTab(windowId: String, index: Int, pinned: Boolean) = onRd {
    backendViews.pinTab(windowId, index, pinned)
  }

  fun closeBackendTabs(windowId: String, indices: List<Int>, selected: Int?) = onRd {
    backendViews.closeTabs(windowId, indices, selected)
  }

  fun resizeBackendPanel(windowId: String, x: Int, y: Int, width: Int, height: Int) = onRd {
    backendViews.resizePanel(windowId, x, y, width, height)
  }

  fun repaintBackendPanel(windowId: String) = onRd { backendViews.repaintPanel(windowId) }

  fun backendPanelEvent(windowId: String, event: com.jetbrains.rd.ide.model.LxEvent) {
    val send = {
      onRd { panelMouse.toSend(event)?.let { backendViews.panelEvent(windowId, it) } }
    }
    fun panel() = mutableState.value.toolWindowsState.backendViews[windowId]?.panel
    val showsChanges = panel()?.locals.orEmpty().any { it is PanelChangesView }
    val key = event as? LxKeyEvent
    val waits =
      showsChanges &&
        changesView?.hold(
          send,
          starts =
            key?.type == LxKeyEventType.Pressed ||
              (event as? LxMouseEvent)?.type == LxMouseEventType.Pressed,
          cancels =
            key?.type == LxKeyEventType.Pressed && key.keyCode == java.awt.event.KeyEvent.VK_ESCAPE,
          place = { panel()?.let { listOf(it.id, it.width, it.height, it.locals) } },
        ) == true
    if (!waits) send()
  }

  /** The Settings window's lifetime (row 157): its open pages live until it closes. */
  private var settingsWindow: LifetimeDefinition? = null
  private val settingsPages = HashMap<String, OpenPage>()

  /**
   * The window's modified pages, in the order they became modified (OptionsEditorContext.modified,
   * a CopyOnWriteArraySet): SettingsEditor.checkModified adds and removes them.
   */
  private val settingsModified = LinkedHashSet<String>()

  /** The page the window shows (ConfigurableEditor.configurable); null for a node without body. */
  private var settingsCurrent: String? = null

  /** Apply and "Revert changes" for the Settings window; Compose-observable. */
  val settingsStatus = SettingsStatus()

  /**
   * The Settings window opened: [loaded] gets the page tree, only the client's own pages when the
   * project has no ready settings session
   * (ThinClientRemoteSettingsManager.isRemoteSessionReadyForUse false). Fires `show` once.
   * [navigate] gets the session's `navigate` page ids while the window is open
   * (RemoteSettings.bind). [defaultProject]: the backend's settings session of the default project
   * (key without a project id), as "Settings for New Projects…" asks for.
   */
  fun openSettings(
    navigate: (id: String) -> Unit = {},
    defaultProject: Boolean = false,
    loaded: (SettingsTreeResult) -> Unit,
  ) = onRd {
    val settings = if (defaultProject) defaultProjectSettings() else remoteSettings
    windowSettings = settings
    val solutionLifetime = shownSolutionLifetime
    if (settings == null || solutionLifetime == null || !settings.isReady()) {
      log("Settings window opened: 0 tree nodes (no settings session)")
      loaded(SettingsTreeResult(SettingsTree.CLIENT_PAGES, emptyList()))
      return@onRd
    }
    endSettingsWindow()
    settingsWindow = solutionLifetime.createNested()
    settingsNavigate = navigate
    settings.show()
    val tree = settings.pages()
    fun count(nodes: List<SettingsNode>): Int = nodes.sumOf { 1 + count(it.children) }
    log("Settings window opened: ${count(tree.roots)} tree nodes")
    loaded(tree)
  }

  /**
   * Settings page [id] was selected: opened once per window, its content asked for again, then
   * checked (ConfigurableEditor.select → updateCurrent → SettingsEditor.checkModified).
   */
  fun showSettingsPage(id: String, shown: (OpenPage) -> Unit) = onRd {
    val settings = windowSettings ?: return@onRd
    val window = settingsWindow ?: return@onRd
    val page =
      settingsPages.getOrPut(id) {
        // ExternalUpdateRequest → updateCurrent(page) → checkModified(page), at once.
        settings.open(id, window) { changed -> checkSettingsPage(changed) }
      }
    settings.shown(id)
    settingsCurrent = id
    checkSettingsPage(id)
    shown(page)
  }

  /**
   * The Settings window's search [text], to be shown on the page: RemoteSettings.showFoundOption.
   */
  fun showFoundOption(text: String) = onRd {
    if (settingsWindow != null) windowSettings?.showFoundOption(text)
  }

  /** Settings page [id] was left for another (or for a node without a body). */
  fun leaveSettingsPage(id: String) = onRd {
    if (id !in settingsPages) return@onRd
    windowSettings?.leave(id)
    if (settingsCurrent == id) settingsCurrent = null
    updateSettingsStatus()
  }

  /**
   * ConfigurableEditor's debounced re-check (`updateIfCurrent`, after input on the page): [id] is
   * the page the input went to, checked only if it is still the one shown.
   */
  fun recheckSettingsPage(id: String) = onRd { if (settingsCurrent == id) checkSettingsPage(id) }

  /**
   * SettingsEditor.checkModifiedForItem: a page with content asks the backend (`isModified`) and
   * joins or leaves the modified set; then updateStatus.
   */
  private fun checkSettingsPage(id: String) {
    val settings = windowSettings ?: return
    if (id in settingsPages) {
      if (settings.isModified(id)) settingsModified += id else settingsModified -= id
    }
    updateSettingsStatus()
  }

  /**
   * SettingsEditor.updateStatus: Apply while any page is modified, "Revert changes" while the shown
   * one is (isResetActionEnabled).
   */
  private fun updateSettingsStatus() {
    settingsStatus.applyEnabled = settingsModified.isNotEmpty()
    settingsStatus.revertEnabled = settingsCurrent?.let { it in settingsModified } == true
  }

  /**
   * SettingsEditor's `editor.apply()` (SettingsEditor.java:280-320), for Apply and OK: the shown
   * page is checked, then every modified page applies and leaves the set if it is no longer
   * modified.
   */
  private fun applyModifiedSettingsPages() {
    val settings = windowSettings ?: return
    settingsCurrent?.let(::checkSettingsPage)
    for (id in settingsModified.toList()) {
      settings.applyPage(id)
      if (!settings.isModified(id)) settingsModified -= id
    }
    updateSettingsStatus()
  }

  /** The Apply button (ConfigurableEditor.myApplyAction → apply). */
  fun applySettingsPages() = onRd { applyModifiedSettingsPages() }

  /**
   * The banner's "Revert changes" link (ConfigurableEditor.reset): the shown page resets, leaves
   * the set (fireReset) and is checked again (updateCurrent with reset).
   */
  fun revertSettingsPage() = onRd {
    val id = settingsCurrent ?: return@onRd
    windowSettings?.reset(id)
    settingsModified -= id
    checkSettingsPage(id)
  }

  /**
   * The Settings window closed. OK (SettingsDialog.applyAndClose): the modified pages apply, the
   * window closes (its pages' models go), then `session.apply`. Cancel, Escape, or the window
   * leaving without either (SettingsDialog.doCancelAction): the window closes, then
   * `session.cancel`; ThinClientRemoteConfigurable has no `cancel`, so the pages send nothing.
   */
  fun closeSettings(ok: Boolean) = onRd {
    val settings = windowSettings?.takeIf { it.session() != null }
    if (ok) applyModifiedSettingsPages()
    endSettingsWindow()
    if (ok) settings?.applySession() else settings?.cancel()
  }

  /**
   * The settings session the open Settings window shows: the project's or the default project's.
   */
  private var windowSettings: RemoteSettings? = null

  /** The default project's settings session (its key has no project id). */
  private fun defaultProjectSettings(): RemoteSettings? = luxProtocol?.let {
    RemoteSettings(it, null, ::log)
  }

  /** The open Settings window's [openSettings] `navigate`; null while none is open. */
  private var settingsNavigate: ((String) -> Unit)? = null

  /**
   * Opens the Settings window, as ⌘, does: through [SessionState.chosenAction], so the main menu's
   * Settings… and macOS's app menu reach the screen's one `ShowSettings` handler.
   */
  fun showSettings() = mutableState.update { it.copy(chosenAction = SHOW_SETTINGS) }

  /** Opens the Settings window with [open], unless it is open already. */
  fun openSettingsWindow(open: SettingsOpen) = mutableState.update {
    if (it.settings != null) it else it.copy(settings = open)
  }

  /** The Settings window has closed. */
  fun settingsWindowClosed() = mutableState.update { it.copy(settings = null) }

  /** The backend saved a document of this connection (`FrontendDocumentSaveListener`). */
  internal fun documentSaved(saved: DocumentSaved) {
    val path = saved.fileId?.let { documentPaths[it.backendId] } ?: return
    val editSession = editSessions.entries.firstOrNull { filePathOf(it.key) == path }?.value
    savedTexts.saved(path, editSession?.confirmedText(saved.versionValue, saved.versionHash))
    awaitedSaves[path]?.invoke(saved)
  }

  /**
   * Makes this session's project kernel hold the connection's one `RemoteTopicApi` subscription (an
   * application topic: one per connection, as JetBrains Client's RemoteTopicSubscribersManager).
   * When the project closes, the next session on the connection with a kernel takes it over.
   */
  private fun takeRemoteTopics(kernel: SearchKernel, solutionLifetime: Lifetime) {
    connection.remoteTopicsOwner = this
    val topics =
      RemoteTopicsLog(
        ::log,
        showSettings = { request -> onRd { routeShowSettings(request) } },
        documentSaved = { event ->
          val saved = DocumentSaved(event)
          onRd { LIVE.filter { it.connection === connection }.forEach { it.documentSaved(saved) } }
        },
        credentialsRequest = connection.savedPasswords::request,
      )
    connection.savedPasswords.connect(kernel::callCredentialStore)
    val subscription = kernel.remoteTopicEvents(topics::event)
    solutionLifetime.onTermination {
      subscription.cancel()
      if (connection.remoteTopicsOwner !== this) return@onTermination
      connection.remoteTopicsOwner = null
      LIVE.firstOrNull { it !== this && it.connection === connection && it.findKernel != null }
        ?.let { next ->
          val nextKernel = next.findKernel ?: return@let
          val nextLifetime = next.shownSolutionLifetime ?: return@let
          next.takeRemoteTopics(nextKernel, nextLifetime)
        }
    }
  }

  /**
   * JetBrains Client's ShowSettingsRemoteTopicListener.handleEvent for a `ShowSettingsRequest`
   * (`{"projectId": …, "isDefaultProject": false, "configurableId": "preferences.sourceCode",
   * "filter": null, "groupDisplayNames": []}`), on the rd thread: nothing while any Settings window
   * is open; else the request's project window opens Settings.
   */
  private fun routeShowSettings(request: JsonObject) {
    if (LIVE.any { it.mutableState.value.settings != null })
      return log("Settings request: a Settings window is open already")
    if (request["isDefaultProject"]?.jsonPrimitive?.booleanOrNull == true) {
      // The backend has a settings session for the default project (key without a project id), as
      // for JetBrains Client: a window on this connection shows it.
      val keys = luxProtocol?.let(RemoteSettings::sessionProjectIds)
      log("Settings request for the default project; settings sessions $keys")
      val host =
        LIVE.firstOrNull { it.connection === connection && it.shownSolutionLifetime != null }
          ?: return log("Settings request: no project window on this connection")
      return host.openRequestedSettings(request, defaultProject = true)
    }
    val wanted = request["projectId"]?.let(::kernelProjectIdOf)
    val target =
      LIVE.firstOrNull { it.connection === connection && it.kernelProjectId == wanted }
        ?: return log("Settings request for project $wanted: no window has it")
    target.openRequestedSettings(request)
  }

  private fun openRequestedSettings(request: JsonObject, defaultProject: Boolean = false) {
    val settings =
      (if (defaultProject) defaultProjectSettings() else remoteSettings)?.takeIf { it.isReady() }
        ?: return log("Settings request: no settings session")
    val roots = settings.pages().roots
    val groups = request["groupDisplayNames"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    val configurableId = request["configurableId"]?.jsonPrimitive?.contentOrNull
    val open =
      if (groups.isEmpty()) {
        // ConfigurableVisitor.find null → the client returns.
        if (configurableId == null || SettingsTree.find(roots, configurableId) == null)
          return log("Settings request: page $configurableId is not in the tree")
        SettingsOpen(
          configurableId,
          request["filter"]?.jsonPrimitive?.contentOrNull,
          defaultProject = defaultProject,
        )
      } else {
        if (SettingsTree.forGroups(roots, groups).isEmpty())
          return log("Settings request: groups $groups are not in the tree")
        // showSettingsDialog(project, groups): no page to select, no filter.
        SettingsOpen(groupNames = groups, defaultProject = defaultProject)
      }
    openSettingsWindow(open)
  }

  private fun endSettingsWindow() {
    settingsWindow?.terminate()
    settingsWindow = null
    settingsNavigate = null
    settingsPages.clear()
    settingsModified.clear()
    settingsCurrent = null
    updateSettingsStatus()
  }

  fun resizeSettingsPanel(page: OpenPage, x: Int, y: Int, width: Int, height: Int) = onRd {
    page.host?.resize(x, y, width, height)
  }

  fun repaintSettingsPanel(page: OpenPage) = onRd { page.host?.repaint() }

  fun settingsPanelEvent(page: OpenPage, event: com.jetbrains.rd.ide.model.LxEvent) = onRd {
    panelMouse.toSend(event)?.let { page.host?.event(it) }
  }

  /** The place and size of the diff tab [path]'s painted panel [id]; see [LuxPanelHost.resize]. */
  fun resizeDiffPanel(path: String, id: Int, x: Int, y: Int, width: Int, height: Int) = onRd {
    diffPanels[path]?.get(id)?.resize(x, y, width, height)
  }

  fun repaintDiffPanel(path: String, id: Int) = onRd { diffPanels[path]?.get(id)?.repaint() }

  fun diffPanelEvent(path: String, id: Int, event: com.jetbrains.rd.ide.model.LxEvent) = onRd {
    panelMouse.toSend(event)?.let { diffPanels[path]?.get(id)?.event(it) }
  }

  /** The place and size of the strip [id] over or under a text; see [LuxPanelHost.resize]. */
  fun resizeEditorStrip(id: Int, x: Int, y: Int, width: Int, height: Int) = onRd {
    editorStrips.host(id)?.resize(x, y, width, height)
  }

  fun repaintEditorStrip(id: Int) = onRd { editorStrips.host(id)?.repaint() }

  fun editorStripEvent(id: Int, event: com.jetbrains.rd.ide.model.LxEvent) = onRd {
    panelMouse.toSend(event)?.let { editorStrips.event(id, it) }
  }

  fun luxEvent(dialogId: Int, event: com.jetbrains.rd.ide.model.LxEvent) = onRd {
    panelMouse.toSend(event)?.let { luxDialogs?.send(dialogId, it) }
  }

  /** The backend's popup window [popup] can be [height] high at most, in backend pixels. */
  internal fun luxPopupRoom(popup: LuxDialog, height: Int) = onRd { popup.room.set(height) }

  /** The window's room for [dialog]; the backend lays it out again when it can't be drawn whole. */
  internal fun luxDialogRoom(dialog: LuxDialog, widths: DialogWidths) = onRd {
    dialog.widths.set(widths)
  }

  /** The pointer in a backend popup's painted [panel]. */
  internal fun popupEvent(panel: PopupLux, event: com.jetbrains.rd.ide.model.LxEvent) = onRd {
    panelMouse.toSend(event)?.let { panel.event(it) }
  }

  /** A backend popup's painted [panel] is at ([x], [y]) in the window, in backend pixels. */
  internal fun popupMoved(panel: PopupLux, x: Int, y: Int) = onRd { panel.moved(x, y) }

  /**
   * A backend popup's painted [panel] is [width] wide at least and [height] high at most, in
   * backend pixels.
   */
  internal fun popupRoom(panel: PopupLux, width: Int, height: Int) = onRd {
    panel.giveRoom(width, height)
  }

  /** The user typed [text] into a backend popup's [field]. */
  fun popupType(field: PopupTextField, text: String) {
    field.text = text // at once, so the text field doesn't lag behind the keyboard
    onRd { backendPopups?.type(field, text) }
  }

  /** [tab] shows in the connection widget's popup: the backend fills it now, if it was empty. */
  fun selectPanelTab(tab: PanelTab) = onRd { tab.control?.selectedIndex?.set(tab.index) }

  /** A click on [button] in the connection widget's popup, e.g. Save. */
  fun clickPanelButton(button: PanelButton) = onRd {
    // shortcut: any button there lets a denied port ask again, not only the Ports tab's Apply. It
    // still needs a yes; tell them apart if a backend asks by itself after a Save.
    connection.portForwarding.userAsksForPorts()
    button.button.action.click.fire(Unit)
  }

  /** A click on [link] there: the backend sends the address to open. */
  fun clickPanelLink(link: PanelLink) = onRd { link.link.action.click.fire(Unit) }

  /** [row] of [table] there becomes the only selected one, as Delete needs it. */
  fun selectPanelRow(table: PanelTable, row: PanelTableRow) = onRd {
    table.rows.forEach { if (it !== row) it.line.isSelected.set(false) }
    row.line.isSelected.set(true)
  }

  /**
   * A click on a toolbar's [button] there: a button of its own gets the click; for a group, [show]
   * gets its items, e.g. Add's "Forward Remote → Local".
   */
  fun panelMenu(button: PanelToolbarButton, show: (List<MenuEntry>) -> Unit) = onRd {
    button.button?.let {
      return@onRd it.action.click.fire(Unit)
    }
    val groupId = button.groupId ?: return@onRd
    val project = projectId ?: return@onRd log("No project yet; no menu")
    val context = ActionTimestampSetModel(listOf(ProjectTimestampModel(project)))
    actionMenus?.expand(groupId, CONNECTION_POPUP_PLACE, context) { entries ->
      show(entries)
    }
  }

  /** A tap on [row] of [list] in a backend popup; [onlySelect] as in [BackendPopups.select]. */
  fun popupSelect(list: PopupList, row: PopupRow, onlySelect: Boolean = false) {
    val onChoose = row.onChoose ?: return onRd { backendPopups?.select(list, row, onlySelect) }
    // The client's own row: the backend only learns that its popup was closed.
    state.value.backendPopups.firstOrNull { list in it.items }?.let(::popupCancel)
    onChoose()
  }

  /** The ▸ of a list popup's row: its submenu. */
  fun popupExpand(list: PopupList, row: PopupRow) = onRd { backendPopups?.expand(list, row) }

  /** Left or Escape in a list popup's submenu: only the submenu closes. */
  fun popupCloseSubmenu(popup: BackendPopup) = onRd { backendPopups?.closeSubmenu(popup) }

  /**
   * Up or Down ([keystroke] `pressed UP` / `pressed DOWN`) in backend popup [popup], for its list.
   * True when the popup listens for it (the backend then moves the list's selection).
   */
  fun popupKey(popup: BackendPopup, keystroke: String): Boolean {
    if (keystroke !in popup.shortcuts) return false
    onRd { backendPopups?.key(popup, keystroke) }
    return true
  }

  /** The definition popup's action [actionId], e.g. Edit Source on F4. */
  fun popupAction(code: PopupCode, actionId: String) = onRd {
    val project = projectId ?: return@onRd
    val context =
      ActionTimestampSetModel(
        listOfNotNull(
          ProjectTimestampModel(project),
          code.contextId?.let { BeContextIdTimestampModel(it, null) },
        ),
      )
    actionMenus?.runFirstEnabled(listOf(actionId), KEYBOARD_PLACE, context)
  }

  fun popupChooseResult(code: PopupCode, index: Int) = onRd {
    backendPopups?.chooseResult(code, index)
  }

  /** Enter in backend popup [popup]. */
  fun popupEnter(popup: BackendPopup) = onRd { backendPopups?.enter(popup) }

  /** Escape, Back or a tap outside backend popup [popup]. */
  fun popupCancel(popup: BackendPopup, byKey: Boolean = false) = onRd {
    backendPopups?.cancel(popup, byKey)
  }

  /**
   * A right click on Project view node [nodeId], or below the rows without a selection (null): the
   * backend's `ProjectViewPopupMenu` for it, or for all selected rows when it is one of them, in
   * [SessionState.contextMenu]. The backend finds the node's file or folder from the node id. Open
   * in Right Split, which it doesn't send, leads `SplitRevealGroup` for one file; Open in Terminal
   * is the last of `RevealGroup` for one file or folder ([MenuTree] names it "Terminal" in Open
   * In).
   */
  fun projectMenu(nodeId: Int?) {
    val serial = startMenu()
    onRd {
      val id = projectId ?: return@onRd log("No project yet; no menu")
      val tree = mutableState.value.tree
      val rows = tree.selectedRows.takeIf { nodeId in it } ?: listOfNotNull(nodeId)
      if (rows.isEmpty()) {
        // No menu: the backend would answer for its own selection, the project's folder, which no
        // row shows here, and Delete is in it.
        mutableState.update {
          if (it.contextMenu?.serial != serial) it
          else it.copy(contextMenu = it.contextMenu.copy(entries = emptyList()))
        }
        return@onRd
      }
      val context = toolWindowContext(id, PROJECT_TOOL_WINDOW, rows, null) ?: return@onRd
      val openInRightSplit =
        rows
          .mapNotNull(tree::file)
          .ifEmpty { null }
          ?.let { files ->
            MenuItem(
              IdeateBundle.message("editor.open.in.right.split"),
              ActionMenus.shortcutText(OPEN_IN_RIGHT_SPLIT),
              iconPath = SPLIT_ICON,
              id = OPEN_IN_RIGHT_SPLIT,
              onClick = { onRd { openInRightSplit(files) } },
            )
          }
      val node = rows.singleOrNull()?.let(tree.nodes::get)
      val openInTerminal = node?.path?.let { openInTerminalItem(it, node.isDirectory) }
      actionMenus?.show(
        serial,
        "ProjectViewPopupMenu",
        "ProjectViewPopup",
        context,
        clientItems =
          buildMap {
            openInRightSplit?.let { put("SplitRevealGroup", ClientItem(it)) }
            openInTerminal?.let { put("RevealGroup", it) }
          },
      )
    }
  }

  /**
   * A right click on a Structure node, after the caret moved to it: the backend's
   * `StructureViewPopupMenu` in the editor's context. JetBrains Client sends no context for a
   * Structure node either (docs/action-protocol.md), so the backend's actions see the element at
   * the caret.
   */
  fun structureMenu() {
    val serial = startMenu()
    onRd {
      val session = selectedEditSession() ?: return@onRd log("No editor; no menu")
      actionMenus?.show(
        serial,
        "StructureViewPopupMenu",
        "StructureViewPopup",
        session.actionTimestamps(),
      )
    }
  }

  /**
   * A right click or long press in the editor, after the caret moved there: the backend's
   * `EditorPopupMenu` in the editor's context, as JetBrains Client asks for it. Open in Terminal
   * and Go To's Navigation Bar (`ShowNavBarAction`) are the client's own.
   */
  fun editorMenu() {
    val serial = startMenu(isEditorPopup = true)
    onRd {
      val session = selectedEditSession() ?: return@onRd log("No editor; no menu")
      // CLIENT_EDITOR_MENU_GROUP: a debug aid, another group in the editor's place, e.g.
      // `CodeMenu` (Comment with Line Comment, Reformat Code) to try actions that edit the
      // document.
      val group = System.getenv("CLIENT_EDITOR_MENU_GROUP") ?: "EditorPopupMenu"
      // As its `isAvailable`: not with a selection. A file inside an archive has no folder to open.
      val path = editSessions.entries.firstOrNull { it.value === session }?.let { pathOf(it.key) }
      val openInTerminal =
        path
          ?.takeIf { session.selectionStart == session.selectionEnd && "!/" !in it }
          ?.let { mapOf("RevealGroup" to openInTerminalItem(it, isDirectory = false)) }
      // An editor's own window has no bar.
      val navigationBar =
        if (mutableState.value.splitters.activeDock != null) emptyMap()
        else
          mapOf(
            "EditorPopupMenu.GoTo" to
              ClientItem(
                MenuItem(
                  IdeateBundle.message("editor.menu.navigation.bar"),
                  ActionMenus.shortcutText(SHOW_NAV_BAR),
                  onClick = ::jumpToNavigationBar,
                ),
              ),
          )
      actionMenus?.show(
        serial,
        group,
        "EditorPopup",
        session.actionTimestamps(),
        clientItems = openInTerminal.orEmpty() + navigationBar,
      )
    }
  }

  /**
   * The backend's rows of `EditorTabPopupMenu` for the tab of [path] in [window], in
   * [SessionState.contextMenu]; Ideate's own rows (closing, splitting, pinning) stand between them.
   * The context is the tab's own, not the selected editor's
   * (`EditorCompositePanel.uiDataSnapshot`).
   */
  fun editorTabMenu(path: String, window: Int) {
    val serial = startMenu()
    onRd {
      val project = projectId
      val composite = windowComposites[EditorTab(window, path)] ?: compositeIds[path]
      val actionMenus = actionMenus
      if (project == null || composite == null || actionMenus == null) {
        // A tab without a file of the backend's: Ideate's own rows are the whole menu.
        mutableState.update {
          if (it.contextMenu?.serial != serial) it
          else it.copy(contextMenu = it.contextMenu.copy(entries = emptyList()))
        }
        return@onRd
      }
      val file = composite.fileId
      actionMenus.show(
        serial,
        "EditorTabPopupMenu",
        "EditorTabPopup",
        ActionTimestampSetModel(
          listOf(
            ProjectTimestampModel(project),
            FileEditorTimestampModel(textEditorIdOf(composite)),
            VirtualFileTimestampModel(file),
            VirtualFileArrayTimestampModel(listOf(file)),
          ),
        ),
        clientItems =
          if ("!/" in path) emptyMap()
          else mapOf("RevealGroup" to openInTerminalItem(path, isDirectory = false)),
      )
    }
  }

  /**
   * A click on a gutter icon: its backend action (`editor:LINE_MARKERS_AREA:gi=…:kd=…`) in the
   * gutter's place and the editor's context, as JetBrains Client's `BackendAction`. The caret stays
   * where it is, as in the client. What it opens (the Run/Debug list) comes as a backend popup.
   */
  fun gutterAction(actionId: String, point: IntOffset) = onRd {
    val session = selectedEditSession() ?: return@onRd log("No editor; $actionId not run")
    runGutterAction(actionId, point, session.actionTimestamps())
  }

  /**
   * [gutterAction] in the diff side [key], whose highlighters only that side's editor has: the
   * arrow that copies a change to the other side, a change's tick box.
   */
  fun diffGutterAction(key: String, actionId: String, point: IntOffset) =
    whileTickOpen { answered ->
      val (documentId, sides) =
        sideClaims.entries.firstOrNull { key in it.value }
          ?: return@whileTickOpen answered().also { log("No side $key; $actionId not run") }
      val session =
        editSessions[documentId]
          ?: return@whileTickOpen answered().also { log("No text for $key; $actionId not run") }
      runGutterAction(
        actionId,
        point,
        if (embeddedKeys[documentId] == key) session.actionTimestamps()
        else session.actionTimestampsOf(sides.getValue(key).controlId),
        answered,
      )
    }

  /**
   * Runs [tick], a click in a diff that may change what is committed; a commit waits until it calls
   * its parameter ([ChangesViewClient.openTick]). While a commit waits, nothing happens.
   */
  private fun whileTickOpen(tick: (answered: () -> Unit) -> Unit) {
    val changes = changesView ?: return onRd { tick {} }
    val answered = changes.openTick() ?: return log("A commit waits; the click in the diff is off")
    onRdOr(answered) { tick(answered) }
  }

  private fun runGutterAction(
    actionId: String,
    point: IntOffset,
    timestamps: ActionTimestampSetModel,
    answered: () -> Unit = {},
  ) {
    log("Gutter click: $actionId at $point")
    actionMenus?.runAction(
      actionId,
      GUTTER_PLACE,
      timestamps,
      // Without an input event NavigateAction fails ("parameter 'e' of navigateToImplementations
      // must not be null") and a two-target icon shows no list; with it the backend places the
      // list at the click (BePopupPositionScreenPointContext).
      clickAt(IntRect(point.x, point.y, point.x + 1, point.y + 1)),
      done = {
        log("Gutter click: $actionId answered")
        answered()
      },
      disabled = {
        log("Gutter click: $actionId disabled or unknown")
        answered()
      },
      enabled = {
        log("Gutter click: $actionId enabled")
        true
      },
    )
  }

  /**
   * A click on link [linkId] ([Highlight.id]) of a console: the backend opens its target, as
   * JetBrains Client's `FrontendHyperlinkHighlighterModelHandler`.
   */
  fun followConsoleLink(kernelEditorId: String, linkId: Long) = onRd {
    val links =
      consoleLinks[kernelEditorId]
        ?: return@onRd log("Console $kernelEditorId is gone; link $linkId not followed")
    log("Console link $linkId followed")
    links.navigate.fire(linkId)
  }

  /**
   * A right click on a gutter icon with a popup group: that group ([GutterIcons.POPUP_GROUP]'s
   * action id) as the menu, in the editor's context, as JetBrains Client's `BackendActionGroup`.
   */
  fun gutterMenu(groupId: String) {
    val serial = startMenu()
    onRd {
      val session = selectedEditSession() ?: return@onRd log("No editor; no gutter menu")
      actionMenus?.show(
        serial,
        groupId,
        GUTTER_PLACE,
        session.actionTimestamps(),
        clientItems = gutterClientItems(),
      )
    }
  }

  /**
   * `GutterIconsConfigurable.ShowSettingsAction`, the last row of its two groups.
   *
   * shortcut: without Configure Soft Wraps…, whose page (Editor | General) has no content in
   * Ideate; add it with that page.
   */
  private fun gutterClientItems(): Map<String, ClientItem> {
    val settings =
      MenuItem(
        IdeateBundle.message("action.ShowGutterIconsSettings.text"),
        id = "ShowGutterIconsSettings",
        onClick = { openSettingsWindow(SettingsOpen(SettingsTree.GUTTER_ICONS)) },
      )
    return mapOf(
      "EditorGutterPopupMenu" to ClientItem(settings, last = true, separated = true),
      "EditorGutterPopupMenu.Appearance" to ClientItem(gutterAppearanceItems()),
      "DocCommentGutterIconContextMenu" to ClientItem(settings, last = true),
    )
  }

  /**
   * A right click on the gutter off any icon (line numbers, the empty icon area, folding):
   * IntelliJ's gutter menu `EditorGutterPopupMenu` (IdeActions.GROUP_EDITOR_GUTTER) at
   * ActionPlaces.EDITOR_GUTTER_POPUP, as EditorGutterComponentImpl.invokePopup. The caret stays. On
   * the line numbers of a line that takes a breakpoint, JetBrains Client's frontend breakpoint rows
   * go on top ([Breakpoints.lineNumberMenuRows]); the backend never sends them.
   */
  fun gutterAreaMenu(area: GutterArea, line: Int) {
    val serial = startMenu()
    onRd {
      val session = selectedEditSession() ?: return@onRd log("No editor; no gutter menu")
      val menus = actionMenus ?: return@onRd
      val kernel = findKernel
      val fileId =
        mutableState.value.selectedEditor?.let { compositeIds[it]?.fileId as? RdFileIdNew }
      if (area != GutterArea.LINE_NUMBERS || line < 0 || kernel == null || fileId == null) {
        menus.show(
          serial,
          "EditorGutterPopupMenu",
          EDITOR_GUTTER_POPUP_PLACE,
          session.actionTimestamps(),
          clientItems = gutterClientItems(),
        )
        return@onRd
      }
      // Both answers are needed; whichever comes last shows the menu. A failed info call never
      // calls back, so its job's end stands in for it (with no info: no breakpoint rows).
      var info: JsonElement? = null
      var infoDone = false
      var backendEntries: List<MenuEntry>? = null
      fun showIfDone() {
        val entries = backendEntries ?: return
        if (!infoDone) return
        val rows =
          Breakpoints.lineNumberMenuRows(area, line, info) { add ->
            breakpointClick(BreakpointClick.Install(line, add))
          }
        mutableState.update {
          if (it.contextMenu?.serial == serial)
            it.copy(contextMenu = it.contextMenu.copy(entries = rows + entries))
          else it
        }
      }
      kernel
        .breakpointsInfo(virtualFileIdJson(fileId), line, line) { answer -> info = answer }
        .invokeOnCompletion {
          onRd {
            infoDone = true
            showIfDone()
          }
        }
      menus.expand(
        "EditorGutterPopupMenu",
        EDITOR_GUTTER_POPUP_PLACE,
        session.actionTimestamps(),
        clientItems = gutterClientItems(),
      ) {
        backendEntries = it
        showIfDone()
      }
    }
  }

  /**
   * Each file tab's text annotations model (Git blame), as ThinClientEditorGutterManager makes it.
   */
  private val textAnnotationModels = mutableMapOf<RdDocumentId, EditorGutterTextAnnotationsModel>()
  /** The backend's annotation lines per document and provider id. */
  private val textAnnotationLines =
    mutableMapOf<RdDocumentId, MutableMap<Int, List<LineAnnotationStateModel>>>()

  /**
   * Row 155 group E: like JetBrains Client's ThinClientEditorGutterManager, the client makes the
   * tab's `EditorGutterTextAnnotationsModel` and puts it in `textControl.rdGutterModel
   * .textAnnotationsModel`. "Annotate with Git Blame" then fires `onProviderAdded(id)`; the client
   * asks `getLinesAnnotations` for the lines' text, colours and tooltips. `onProviderRemoved`
   * (Close Annotations) drops the column.
   */
  private fun attachTextAnnotations(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    control: TextControlModel,
  ) {
    val model = EditorGutterTextAnnotationsModel()
    model.onProviderAdded.advise(controlLifetime) { providerId ->
      log("Text annotations of ${pathOf(documentId)}: provider $providerId added")
      loadTextAnnotations(controlLifetime, documentId, model, providerId)
    }
    model.onProviderRemoved.advise(controlLifetime) { providerId ->
      log("Text annotations of ${pathOf(documentId)}: provider $providerId removed")
      textAnnotationLines[documentId]?.remove(providerId)
      publishDocument(documentId)
    }
    model.customLineNumbers.advise(controlLifetime) {
      log("Text annotations of ${pathOf(documentId)}: custom line numbers $it")
    }
    control.rdGutterModel.textAnnotationsModel.set(model)
    textAnnotationModels[documentId] = model
    controlLifetime.onTermination {
      textAnnotationModels.remove(documentId, model)
      textAnnotationLines.remove(documentId)
    }
  }

  /** The whole document's lines of [providerId] (the client asks per visible range). */
  private fun loadTextAnnotations(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    model: EditorGutterTextAnnotationsModel,
    providerId: Int,
  ) {
    val session = editSessions[documentId] ?: return log("Text annotations: no edit session")
    val range = RdTextRange(0, session.text.length)
    model.getLinesAnnotations
      .start(controlLifetime, DocumentPositionInfo(session.backendDocumentVersion, range))
      .result
      .advise(controlLifetime) { result ->
        val answer = runCatching { result.unwrap() }
        val lines =
          answer.getOrNull()?.lineList.orEmpty().filterIsInstance<LineAnnotationStateModel>()
        log(
          "Text annotations of ${pathOf(documentId)}, provider $providerId: ${lines.size} lines" +
            (answer.exceptionOrNull()?.let { " (failed: $it)" } ?: "") +
            ", with tooltip ${lines.count { it.providerId == providerId && it.annotationPersistence.tooltip != null }}" +
            lines
              .filter { it.providerId == providerId }
              .take(2)
              .joinToString("") {
                "\n  ${it.startOffset}..${it.endOffset} ${it.annotationPersistence}"
              },
        )
        textAnnotationLines.getOrPut(documentId) { mutableMapOf() }[providerId] = lines.filter {
          it.providerId == providerId
        }
        publishDocument(documentId)
      }
  }

  private fun resolveAnnotations(
    documentId: RdDocumentId,
    text: String,
    scheme: EditorScheme?,
  ): List<LineAnnotation> {
    val byProvider = textAnnotationLines[documentId] ?: return emptyList()
    val starts = TextAnnotations.lineStarts(text)
    return byProvider.values.flatten().map { state ->
      val persistence = state.annotationPersistence
      LineAnnotation(
        providerId = state.providerId,
        line = TextAnnotations.lineOf(starts, state.startOffset.coerceIn(0, text.length)),
        text = persistence.annotationText.orEmpty(),
        tooltip = persistence.tooltip,
        color =
          persistence.colorKey?.let { key ->
            scheme?.color(key.externalName) ?: key.defaultColor?.toArgb(scheme?.isDark)
          },
        background = persistence.backgroundColor?.toArgb(scheme?.isDark),
      )
    }
  }

  /**
   * A click on line [line]'s annotation: `doProviderAction(DoProviderActionData(providerId, the
   * line's range))`, as ThinClientEditorGutterManager.doProviderAction. For Git blame the backend
   * shows the commit (the Git log's details).
   */
  fun annotationAction(providerId: Int, line: Int) = onRd {
    val session = selectedEditSession() ?: return@onRd
    val documentId = editSessions.entries.firstOrNull { it.value === session }?.key ?: return@onRd
    val model = textAnnotationModels[documentId] ?: return@onRd log("No annotations model")
    val starts = TextAnnotations.lineStarts(session.text)
    val start = starts.getOrElse(line) { session.text.length }
    val end = (starts.getOrElse(line + 1) { session.text.length + 1 } - 1).coerceAtLeast(start)
    log("Annotation click: provider $providerId line $line ($start..$end)")
    model.doProviderAction.fire(
      DoProviderActionData(
        providerId,
        DocumentPositionInfo(session.backendDocumentVersion, RdTextRange(start, end)),
      ),
    )
  }

  /**
   * Loads the project's breakpoints and follows them: the initial set, the events (added, removed,
   * presentation updated) and each breakpoint's state flow, into [BreakpointsState].
   */
  private fun startBreakpoints(kernel: SearchKernel) {
    kernel.breakpointTypes { list ->
      val types = Breakpoints.interLineTypes(list)
      log("Breakpoint types between lines: $types")
      interLineTypes = types
      updateBreakpoints { state ->
        state.copy(
          breakpointTypes = ProjectBreakpoints.types(list),
          breakpoints =
            state.breakpoints.mapValues { (_, breakpoint) ->
              breakpoint.copy(supportsInterLinePlacement = breakpoint.typeId in types)
            },
        )
      }
      // Known only now whether each type may sit between lines: start every observer again.
      refreshLogpointBoxes(kernel, mutableState.value.breakpoints.breakpoints.keys)
    }
    followBreakpointDependencies(kernel)
    kernel.breakpoints { set ->
      val initial = set.json.jsonObject.getValue("initialBreakpoints").jsonArray
      log("Breakpoints: ${initial.size} at start ${withoutExpressions(set.json)}")
      // A new initial set (after a reconnect) replaces the old one: a breakpoint removed in between
      // must not stay drawn.
      updateBreakpoints { it.copy(breakpoints = emptyMap(), projectBreakpoints = emptyMap()) }
      initial.forEach { followBreakpoint(kernel, it.jsonObject, set) }
      val events =
        set.flow(set.json.jsonObject["breakpointEvents"])
          ?: return@breakpoints log("Breakpoints: no event stream")
      kernel.collect(events) { event ->
        val json = event.json.jsonObject
        val type = json["type"]?.jsonPrimitive?.content.orEmpty()
        log("Breakpoint event ${withoutExpressions(json)}")
        when {
          type.endsWith("BreakpointAdded") ->
            followBreakpoint(kernel, json.getValue("breakpointDto").jsonObject, event)
          type.endsWith("BreakpointRemoved") -> {
            val key = json.getValue("breakpointId").toString()
            // As the frontend's proxy scope ends: stop following its state.
            breakpointStates.remove(key)?.cancel()
            breakpointMoves.forget(key)
            updateBreakpoints {
              it.copy(
                breakpoints = it.breakpoints - key,
                projectBreakpoints = it.projectBreakpoints - key,
                breakpointEditor = it.breakpointEditor?.takeIf { editor -> editor.key != key },
              )
            }
            refreshLogpointBoxes(kernel, emptySet())
          }
          type.endsWith("BreakpointPresentationUpdated") -> {
            val key = json.getValue("breakpointId").toString()
            val icon = customIcon(json["customPresentation"])
            val sessionIcon = customIcon(json["currentSessionCustomPresentation"])
            updateBreakpoints { state ->
              val project = state.projectBreakpoints[key] ?: return@updateBreakpoints state
              val fields = project.fields.copy(customIcon = icon, sessionIcon = sessionIcon)
              val changed =
                state.breakpoints[key]?.copy(customIcon = icon, sessionIcon = sessionIcon)
              state.copy(
                breakpoints = Breakpoints.withState(state.breakpoints, key, changed),
                projectBreakpoints =
                  state.projectBreakpoints + (key to project.copy(fields = fields)),
              )
            }
          }
        }
      }
    }
  }

  /** The default group, and which breakpoint waits for which, now and as it changes. */
  private fun followBreakpointDependencies(kernel: SearchKernel) {
    kernel.defaultBreakpointGroup { group ->
      updateBreakpoints { it.copy(defaultBreakpointGroup = group) }
    }
    kernel.breakpointDependencies { set ->
      val initial = set.json.jsonObject.getValue("initialDependencies").jsonArray
      updateBreakpoints { state ->
        state.copy(
          masterBreakpoints = initial.associate { ProjectBreakpoints.dependency(it.jsonObject) },
        )
      }
      val events =
        set.flow(set.json.jsonObject["dependencyEvents"])
          ?: return@breakpointDependencies log("Breakpoint dependencies: no event stream")
      kernel.collect(events) { event ->
        val json = event.json.jsonObject
        val added = json["dependency"]?.let { ProjectBreakpoints.dependency(it.jsonObject) }
        updateBreakpoints { state ->
          state.copy(
            masterBreakpoints =
              if (added != null) state.masterBreakpoints + added
              else state.masterBreakpoints - json.getValue("child").toString(),
          )
        }
      }
    }
  }

  /**
   * Opens and closes logpoint boxes after the breakpoints changed ([Breakpoints.logpointBoxes];
   * [initial] are the breakpoints seen for the first time), and sends `setPlacement` for each box
   * that opened or closed, as `XLogpointPromptObserver.showPrompt` / `hidePrompt`.
   */
  private fun refreshLogpointBoxes(kernel: SearchKernel, initial: Set<String>) {
    var before = emptySet<String>()
    var after = emptySet<String>()
    updateBreakpoints { state ->
      before = state.logpointBoxes
      after = Breakpoints.logpointBoxes(state.logpointBoxes, state.breakpoints, initial)
      state.copy(
        logpointBoxes = after,
        addedLogpointBox = AddedLogpointBox.next(state.addedLogpointBox, before, after),
      )
    }
    Breakpoints.placementChanges(before, after, mutableState.value.breakpoints.breakpoints)
      .forEach { (breakpoint, placement) ->
        log("Logpoint ${breakpoint.id}: setPlacement $placement")
        kernel.setBreakpoint(
          "setPlacement",
          breakpoint.id,
          ++breakpointRequestId,
          JsonPrimitive(placement),
        )
      }
  }

  /**
   * The logpoint box's typed [text] for breakpoint [key] ([Breakpoints.logpointExpressionChanges]).
   * [editorKey] is the box's backend document editor ([openExpressionEditor]), whose latest
   * expression is saved; null for the plain field.
   */
  fun saveLogpointExpression(key: String, text: String, editorKey: String? = null) = onRd {
    val breakpoint = mutableState.value.breakpoints.breakpoints[key] ?: return@onRd
    val kernel = findKernel ?: return@onRd log("No project kernel; logpoint not saved")
    val documentExpression = editorKey?.let(expressionEditors::expression)
    Breakpoints.logpointExpressionChanges(breakpoint, text, documentExpression).forEach { change ->
      kernel.setBreakpoint(change.method, breakpoint.id, ++breakpointRequestId, change.value)
    }
  }

  /**
   * Opens a backend document for breakpoint [key]'s [field] (issue 444), as JetBrains Client's
   * `FrontendXDebuggerEditorsProvider`: `createDocument`, then the client's own text control on the
   * document ([ExpressionEditors]). [onShown] gets the editor's `embeddedEditors` key.
   */
  fun openExpressionEditor(key: String, field: ExpressionField, onShown: (String) -> Unit) = onRd {
    val path =
      mutableState.value.breakpoints.breakpoints[key]?.path ?: return@onRd log("No breakpoint $key")
    val tabFileId = compositeIds[path]?.fileId
    if (tabFileId != null)
      whenTextIsThere(path) { text -> openExpressionEditor(key, field, tabFileId, text, onShown) }
    else
      readShownFile(path) { file ->
        if (file == null) log("Can't read $path; no expression editor")
        else openExpressionEditor(key, field, file.id, file.text, onShown)
      }
  }

  /** Actions for a file whose text the backend hasn't sent yet, by its path. */
  private val waitingForText = mutableMapOf<String, MutableList<(String) -> Unit>>()

  /**
   * Runs [action] with the backend's text of the file at [path]: at once, or when it comes. A
   * reopened file shows its saved text before that (issue 528).
   */
  internal fun whenTextIsThere(path: String, action: (String) -> Unit) {
    waitingForText.getOrPut(path, ::mutableListOf) += action
    textMayBeThere(path)
  }

  private fun textMayBeThere(path: String) {
    val session =
      editSessions.entries.firstOrNull { it.value.isReady && pathOf(it.key) == path } ?: return
    waitingForText.remove(path)?.forEach { it(session.value.text) }
  }

  private fun openExpressionEditor(
    key: String,
    field: ExpressionField,
    file: RdFileId,
    text: String,
    onShown: (String) -> Unit,
  ) {
    val breakpoint =
      mutableState.value.breakpoints.breakpoints[key] ?: return log("No breakpoint $key")
    val kernel = findKernel ?: return log("No project kernel; no expression editor")
    val fileId =
      file as? RdFileIdNew
        ?: return log("No backend file id for ${breakpoint.path}; no expression editor")
    val frontendDocumentId = FleetRpc.newUid()
    val args =
      ExpressionDocuments.createDocumentArgs(
        frontendDocumentId,
        breakpoint,
        field,
        ExpressionDocuments.firstNonSpaceOffset(text, breakpoint.line),
        virtualFileIdJson(fileId),
      )
    showExpressionEditor(key, frontendDocumentId, { breakpoint.path }, onShown) { onReply ->
      kernel.createExpressionDocument(args, onReply)
    }
  }

  /**
   * [create] asks for the document; its editor is coloured as the file at [path] is. [name] is for
   * the log.
   */
  private fun showExpressionEditor(
    name: String,
    frontendDocumentId: String,
    path: () -> String?,
    onShown: (String) -> Unit,
    create: (onReply: (JsonWithFlows?) -> Unit) -> Unit,
  ) {
    val kernel = findKernel ?: return log("No project kernel; no expression editor")
    expressionEditors.expect(frontendDocumentId) { shown ->
      expressionColours[shown] = { text ->
        syntaxColours(path(), text)
      }
      onShown(shown)
    }
    create { reply ->
      val expressionFlow = reply?.flow(reply.json.jsonObject["expressionFlow"])
      if (expressionFlow == null)
        return@create onRd {
          expressionEditors.forget(frontendDocumentId)
          log("createDocument for $name: no editors provider")
        }
      // The expression the backend makes of the document's text after each change, saved as is.
      val job =
        kernel.collect(expressionFlow) { expression ->
          onRd {
            expressionEditors.expressionChanged(frontendDocumentId, expression.json.jsonObject)
          }
        }
      onRd { expressionEditors.following(frontendDocumentId, job) }
    }
  }

  /** Closes the expression editor shown under [key] ([openExpressionEditor]). */
  fun closeExpressionEditor(key: String) = onRd {
    expressionColours -= key
    expressionEditors.close(key)
  }

  /** The recent expressions of a breakpoint's [field], newest first. */
  fun recentExpressions(field: ExpressionField): List<String> = recentExpressions(field.historyId)

  private fun recentExpressions(historyId: String): List<String> =
    projectId?.value?.let { savedEditors?.readRecentExpressions(it, historyId) }.orEmpty()

  /** Puts a recent expression's [text] into the expression editor shown under [key]. */
  fun replaceExpression(key: String, text: String) = onRd {
    val session = embeddedSession(key) ?: return@onRd log("No expression editor $key")
    if (session.text != text)
      session.replace(0, session.text, text, text.length, wholeTextReplaced = true)
  }

  /** The panels' saveTextInHistory, on every close; [document] is the text's own expression. */
  private fun saveRecentExpression(historyId: String, text: String, document: JsonObject?) {
    val project = projectId?.value ?: return
    savedEditors?.addRecentExpression(project, historyId, recentExpression(text, document))
  }

  /** What colours an expression field's text, by the field's embedded editor key. */
  private val expressionColours = mutableMapOf<String, (String) -> List<RawHighlight>>()

  /** `getBreakpointTypeList`'s types that may sit between lines ([Breakpoints.interLineTypes]). */
  @Volatile private var interLineTypes: Set<String> = emptySet()

  /** Adds an `XBreakpointDto` and follows its `state` flow (found in [flows]). */
  private fun followBreakpoint(kernel: SearchKernel, dto: JsonObject, flows: JsonWithFlows) {
    val id = dto.getValue("id")
    val key = id.toString()
    var icon = customIcon(dto["initialCustomPresentation"])
    var sessionIcon = customIcon(dto["initialCurrentSessionCustomPresentation"])
    val typeId = dto["typeId"].toString()
    val expressions = dto["editorsProviderDto"].let { it != null && it !is JsonNull }
    fun projectBreakpoint(state: JsonObject) =
      ProjectBreakpoints.fromState(id, state, icon, typeId, expressions)
    val initial = projectBreakpoint(dto.getValue("initialState").jsonObject)
    updateBreakpoints {
      it.copy(projectBreakpoints = it.projectBreakpoints + (key to initial))
    }
    Breakpoints.fromState(id, dto.getValue("initialState").jsonObject, icon, typeId, interLineTypes)
      ?.copy(sessionIcon = sessionIcon)
      ?.let { breakpoint ->
        updateBreakpoints { it.copy(breakpoints = it.breakpoints + (key to breakpoint)) }
      }
    refreshLogpointBoxes(kernel, setOf(key))
    val stateFlow = flows.flow(dto["state"]) ?: return log("Breakpoint $key: no state stream")
    breakpointStates[key] =
      kernel.collect(stateFlow) { state ->
        log("Breakpoint $key state ${withoutExpressions(state.json)}")
        mutableState.value.breakpoints.projectBreakpoints[key]?.fields?.let {
          icon = it.customIcon ?: icon
          sessionIcon = it.sessionIcon
        }
        val requestId = state.json.jsonObject["requestId"]?.jsonPrimitive?.long ?: 0
        val breakpoint =
          Breakpoints.fromState(id, state.json.jsonObject, icon, typeId, interLineTypes)
            ?.copy(sessionIcon = sessionIcon)
        updateBreakpoints { shown ->
          // Asked in here: a move meanwhile runs this again.
          val line =
            shown.breakpoints[key]?.line.takeIf { !breakpointMoves.takesLine(key, requestId) }
          shown.copy(
            breakpoints =
              Breakpoints.withState(
                shown.breakpoints,
                key,
                breakpoint?.run { copy(line = line ?: this.line) },
              ),
            // One removed meanwhile stays out.
            projectBreakpoints =
              if (key in shown.projectBreakpoints)
                shown.projectBreakpoints + (key to projectBreakpoint(state.json.jsonObject))
              else shown.projectBreakpoints,
          )
        }
        refreshLogpointBoxes(kernel, emptySet())
      }
  }

  private val breakpointMoves =
    BreakpointMoves({ ++breakpointRequestId }) { key, move, answer ->
      onRdOr({ answer(null) }) {
        val breakpoint = mutableState.value.breakpoints.breakpoints[key]
        val kernel = findKernel
        if (breakpoint == null || kernel == null) return@onRdOr answer(null)
        // Our text's version, edits the backend hasn't confirmed included: it refuses the line
        // until
        // it has them. A closed file has none; its edits have gone out before.
        val version =
          editSessions.entries
            .firstOrNull { pathOf(it.key) == breakpoint.path }
            ?.value
            ?.backendDocumentVersion
        kernel.moveBreakpoint(
          breakpoint.id,
          move.requestId,
          move.line,
          version?.let(Breakpoints::patchVersion) ?: JsonNull,
          move.refusals,
          answer,
        )
      }
    }

  /** Takes the paused program's line and the values behind the lines along with [edits]. */
  private fun movedExecutionPoint(
    documentId: RdDocumentId,
    oldText: String,
    newText: String,
    edits: List<EditSession.TextEdit>,
  ): (SessionState) -> SessionState {
    val point =
      mutableState.value.debug.executionPoint?.takeIf { it.path == pathOf(documentId) }
        ?: return {
          it
        }
    // HighlightManager.HIDE_BY_TEXT_CHANGE.
    mutableState.value.pausedTab?.let { tab -> chooseSmartStep(tab.id) { null } }
    debugSessions?.moveInlineValues { Breakpoints.movedLineEnd(it, oldText, newText, edits) }
    val moved =
      point.copy(line = Breakpoints.movedLineStart(point.line, oldText, newText, edits) ?: -1)
    return {
      if (it.debug.executionPoint == point) it.copy(debug = it.debug.copy(executionPoint = moved))
      else it
    }
  }

  /** `XDebuggerWatchesManagerImpl.MyDocumentListener`. */
  private fun moveInlineWatches(
    documentId: RdDocumentId,
    oldText: String,
    newText: String,
    edits: List<EditSession.TextEdit>,
  ) {
    val path = pathOf(documentId)
    val sessions = debugSessions?.takeIf { it.hasInlineWatches(path) } ?: return
    sessions.moveInlineWatches(path) { Breakpoints.movedLineEnd(it, oldText, newText, edits) }
  }

  /**
   * Takes the breakpoints of [documentId] along with [edits] that were just made, whoever made them
   * (FrontendXLineBreakpointVisualizationManager.MyDocumentListener).
   */
  private fun movedBreakpoints(
    documentId: RdDocumentId,
    oldText: String,
    newText: String,
    edits: List<EditSession.TextEdit>,
  ): (SessionState) -> SessionState {
    val path = pathOf(documentId)
    val here = mutableState.value.breakpoints.breakpoints.filterValues { it.path == path }
    if (here.isEmpty()) return { it }
    val lines = mutableMapOf<String, Int>()
    Breakpoints.moved(here, oldText, newText, edits).forEach { (key, line) ->
      val breakpoint = here.getValue(key)
      if (line == null) {
        log("Breakpoint $key: its line is gone or taken; removed")
        return@forEach findKernel?.let { removeBreakpoint(it, breakpoint.id) } ?: Unit
      }
      breakpointMoves.moved(key, line.takeIf { it != breakpoint.line })
      if (line != breakpoint.line) lines[key] = line
    }
    return { state ->
      val moved =
        lines.entries.fold(state.breakpoints.breakpoints) { breakpoints, (key, line) ->
          Breakpoints.withState(breakpoints, key, breakpoints[key]?.copy(line = line))
        }
      state.copy(breakpoints = state.breakpoints.copy(breakpoints = moved))
    }
  }

  private fun customIcon(presentation: JsonElement?): String? =
    (presentation as? JsonObject)?.get("icon")?.let(::iconPath)

  /**
   * A gutter click on [line] (0-based) of the selected editor that [Breakpoints.click] turned into
   * [click]: remove the breakpoint there, or ask the backend for the line's breakpoint types
   * (`getBreakpointsInfo`, as FrontendEditorLinesBreakpointsInfoManager) and toggle one
   * (`toggleLineBreakpoint`), as XBreakpointUIUtil.toggleLineBreakpoint.
   */
  /**
   * [line]'s breakpoint types in [path]'s editor, for the hover ghost: the backend's
   * `getBreakpointsInfo`, as XDebuggerLineChangeHandler asks it. A failed call never answers.
   */
  fun lineTakesBreakpoint(
    path: String,
    line: Int,
    answer: (LineBreakpointTypes) -> Unit,
  ) = onRd {
    val kernel = findKernel
    val fileId = compositeIds[path]?.fileId as? RdFileIdNew
    if (kernel == null || fileId == null) return@onRd answer(LineBreakpointTypes(false, false))
    kernel.breakpointsInfo(virtualFileIdJson(fileId), line, line) { info ->
      answer(Breakpoints.lineTypes(info, interLineTypes))
    }
  }

  /** Whether the paused program can run to [line] of the selected editor. */
  fun canRunTo(line: Int, answer: (Boolean) -> Unit) = onRd {
    val fileId = mutableState.value.selectedEditor?.let { compositeIds[it]?.fileId as? RdFileIdNew }
    if (fileId == null) return@onRd answer(false)
    findKernel?.breakpointsInfo(virtualFileIdJson(fileId), line, line) { info ->
      answer(Breakpoints.canRunTo(info, mutableState.value.breakpoints.breakpointTypes))
    }
  }

  /**
   * The last `XBreakpointApi` request id; each setter takes the next (BreakpointRequestCounter).
   */
  private var breakpointRequestId = 0L

  /** Each followed breakpoint's state stream, cancelled when the breakpoint is removed. */
  private val breakpointStates = ConcurrentHashMap<String, Job>()

  /** Opens the editor balloon on a breakpoint, as a right click on its icon. */
  fun editBreakpoint(key: String) = updateBreakpoints {
    it.copy(breakpointEditor = BreakpointEditorRequest(key))
  }

  /** The balloon's Enabled checkbox, sent at once as XLightBreakpointPropertiesPanel does. */
  fun setBreakpointEnabled(key: String, enabled: Boolean) = onRd {
    val breakpoint = mutableState.value.breakpoints.projectBreakpoints[key]?.fields ?: return@onRd
    val kernel = findKernel ?: return@onRd
    kernel.setBreakpoint("setEnabled", breakpoint.id, ++breakpointRequestId, JsonPrimitive(enabled))
  }

  /**
   * Closes the editor balloon and sends [settings]' changes ([Breakpoints.changes]), as the panel's
   * saveProperties on close; null closes without saving (the breakpoint went away).
   */
  fun closeBreakpointEditor(settings: BreakpointSettings?) = onRd {
    val request = mutableState.value.breakpoints.breakpointEditor ?: return@onRd
    // Before the balloon goes: that closes the documents the texts are read from.
    settings?.let { saveBreakpoint(request.key, it) }
    updateBreakpoints { it.copy(breakpointEditor = null) }
  }

  /**
   * Opens the Breakpoints dialog, on [key]'s breakpoint if given: `ViewBreakpointsAction`, or the
   * balloon's More, which saves the balloon's fields first. One that is open comes to the front
   * (`BreakpointsDialogFactory.selectInDialogShowing`).
   */
  fun viewBreakpoints(key: String? = null) = updateBreakpoints {
    val dialog = it.breakpointsDialog
    it.copy(
      breakpointsDialog = dialog.copy(open = true, initial = key, asked = dialog.asked + 1),
    )
  }

  fun closeBreakpointsDialog() = updateBreakpoints {
    it.copy(breakpointsDialog = it.breakpointsDialog.copy(open = false))
  }

  fun groupBreakpointsByFile(on: Boolean) = updateBreakpoints {
    it.copy(breakpointsDialog = it.breakpointsDialog.copy(groupByFile = on))
  }

  /** Adds a breakpoint of type [typeId]; the backend asks for its details. */
  fun addBreakpoint(typeId: String, onAdded: (key: String) -> Unit) = onRd {
    val kernel = findKernel ?: return@onRd log("No project kernel; no breakpoint added")
    log("Breakpoints: add $typeId")
    kernel.addBreakpoint(Json.parseToJsonElement(typeId)) { onAdded(it.toString()) }
  }

  /** Moves the breakpoints [keys] to the user's group [group]; null: out of any. */
  fun moveBreakpoints(keys: List<String>, group: String?) =
    setInBreakpoints(keys, "setGroup", group)

  fun describeBreakpoint(key: String, description: String) =
    setInBreakpoints(listOf(key), "setUserDescription", description)

  private fun setInBreakpoints(keys: List<String>, method: String, value: String?) = onRd {
    val kernel = findKernel ?: return@onRd log("No project kernel; breakpoints not changed")
    // Without the value: it can hold private text.
    log("Breakpoints: $method for ${keys.size}")
    keys.mapNotNull(mutableState.value.breakpoints.projectBreakpoints::get).forEach {
      kernel.setBreakpoint(method, it.fields.id, ++breakpointRequestId, JsonPrimitive(value))
    }
  }

  fun setDefaultBreakpointGroup(group: String?) = onRd {
    val kernel = findKernel ?: return@onRd log("No project kernel; default group not changed")
    updateBreakpoints { it.copy(defaultBreakpointGroup = group) }
    kernel.setDefaultBreakpointGroup(group)
  }

  /** [key] waits for the breakpoint [master] to be hit; null: for none. */
  fun setMasterBreakpoint(key: String, master: MasterBreakpoint?) = onRd {
    val state = mutableState.value.breakpoints
    val breakpoint = state.projectBreakpoints[key] ?: return@onRd
    if (state.masterBreakpoints[key] == master) return@onRd
    val kernel = findKernel ?: return@onRd log("No project kernel; dependency not changed")
    // It may have been removed since it was chosen.
    val masterId = master?.let { state.projectBreakpoints[it.key]?.fields?.id ?: return@onRd }
    updateBreakpoints {
      it.copy(
        masterBreakpoints =
          if (master == null) it.masterBreakpoints - key
          else it.masterBreakpoints + (key to master),
      )
    }
    kernel.setMasterBreakpoint(breakpoint.fields.id, masterId, master?.leaveEnabled == true)
  }

  /** Removes the breakpoints [keys], but none that are always there (`allowedToRemove`). */
  fun removeBreakpoints(keys: List<String>) = onRd {
    val kernel = findKernel ?: return@onRd log("No project kernel; no breakpoint removed")
    val removed =
      keys.mapNotNull(mutableState.value.breakpoints.projectBreakpoints::get).filter {
        !it.isDefault
      }
    log("Breakpoints: remove ${removed.size}")
    removed.forEach { removeBreakpoint(kernel, it.fields.id) }
  }

  /** FrontendXBreakpointManager.removeBreakpoint removes it locally first. */
  private fun removeBreakpoint(kernel: SearchKernel, id: JsonElement) {
    val key = id.toString()
    breakpointMoves.forget(key)
    updateBreakpoints {
      it.copy(
        breakpoints = it.breakpoints - key,
        projectBreakpoints = it.projectBreakpoints - key,
      )
    }
    kernel.removeBreakpoint(id)
  }

  /** Sends what [settings] change in breakpoint [key] (the panels' `saveProperties`). */
  fun saveBreakpoint(key: String, settings: BreakpointSettings) = onRd {
    val breakpoint = mutableState.value.breakpoints.projectBreakpoints[key]?.fields ?: return@onRd
    val kernel = findKernel ?: return@onRd log("No project kernel; breakpoint not saved")
    // The documents' own text: the last keys may not have reached the balloon's fields yet.
    val editors = mutableState.value.embeddedEditors
    val saved =
      settings.copy(
        condition = settings.conditionEditor?.let(editors::get)?.text ?: settings.condition,
        logExpression =
          settings.logExpressionEditor?.let(editors::get)?.text ?: settings.logExpression,
      )
    val condition = settings.conditionEditor?.let(expressionEditors::expression)
    val logExpression = settings.logExpressionEditor?.let(expressionEditors::expression)
    saveRecentExpression(ExpressionField.CONDITION.historyId, saved.condition, condition)
    saveRecentExpression(ExpressionField.LOG.historyId, saved.logExpression, logExpression)
    Breakpoints.changes(breakpoint, saved, condition, logExpression).forEach { change ->
      // Without the value: an expression can hold private text.
      log("Breakpoint $key: ${change.method}")
      kernel.setBreakpoint(change.method, breakpoint.id, ++breakpointRequestId, change.value)
    }
  }

  /** [shown]: the file as drawn when the line was taken from it ([EditSession.lineNow]). */
  fun breakpointClick(click: BreakpointClick, shown: EditorFile? = null) = onRd {
    val kernel = findKernel ?: return@onRd log("No project kernel; no breakpoints")
    when (click) {
      BreakpointClick.None -> Unit
      is BreakpointClick.Remove -> {
        log("Breakpoint: remove ${click.breakpoint.id}")
        removeBreakpoint(kernel, click.breakpoint.id)
      }
      is BreakpointClick.Install -> {
        val path = mutableState.value.selectedEditor ?: return@onRd
        val session = selectedEditSession() ?: return@onRd
        val fileId =
          compositeIds[path]?.fileId as? RdFileIdNew
            ?: return@onRd log("No backend file id for $path; no breakpoint")
        val line = if (shown == null) click.line else session.lineNow(click.line, shown)
        val lineStart =
          TextAnnotations.lineStarts(session.text).getOrElse(line) {
            return@onRd
          }
        val fileJson = virtualFileIdJson(fileId)
        kernel.breakpointsInfo(fileJson, line, line) { info ->
          log("Breakpoints info line $line: $info")
          val types =
            (info as? JsonArray)?.firstOrNull()?.jsonObject?.get("availableTypes") as? JsonArray
          if (types.isNullOrEmpty()) return@breakpointsInfo log("No breakpoint possible here")
          // getActualPlacement: between the lines only when a type may sit there, else on it.
          val interLine = click.interLine && Breakpoints.lineTypes(info, interLineTypes).interLine
          // Add Logpoint: no fallback onto the line (its isEnabled is false there).
          if (click.interLine && !interLine && !click.onLineFallback)
            return@breakpointsInfo log("No logpoint possible above line $line")
          val request =
            Breakpoints.installationRequest(
              types,
              line,
              lineStart,
              fileJson,
              interLine,
              click.logExpression,
              click.temporary,
            )
          log("Toggle breakpoint: $request")
          kernel.toggleLineBreakpoint(request) { response ->
            log("Toggle breakpoint answered ${response?.json}")
            // XLineBreakpointInstalledResponse; the breakpoint itself comes by its added event.
            val id = (response?.json as? JsonObject)?.get("breakpointId")
            if (id != null && click.add != BreakpointAdd.PLAIN) {
              val editor =
                BreakpointEditorRequest(id.toString(), click.add == BreakpointAdd.LOGGING)
              updateBreakpoints { it.copy(breakpointEditor = editor) }
            }
          }
        }
      }
    }
  }

  /**
   * A right click on the annotation column: JetBrains Client's
   * TextAnnotationPopupExpansionInterceptor runs the backend action
   * [TextAnnotations.POPUP_ACTION_ID] at [TextAnnotations.POPUP_PLACE] with the click; the backend
   * shows the provider's menu (Close Annotations, view options) as a backend popup.
   */
  fun annotationMenu(point: IntOffset) = onRd {
    val session = selectedEditSession() ?: return@onRd
    log("Annotation menu at $point")
    actionMenus?.runAction(
      TextAnnotations.POPUP_ACTION_ID,
      TextAnnotations.POPUP_PLACE,
      session.actionTimestamps(),
      clickAt(IntRect(point.x, point.y, point.x + 1, point.y + 1)),
      done = { log("Annotation menu answered") },
      disabled = { log("Annotation menu disabled or unknown") },
    )
  }

  /** VCS change markers already logged by [attachMarkup], by highlighter id. */
  private val loggedVcsMarkers = mutableMapOf<RdDocumentId, MutableSet<Long>>()

  /**
   * The old text of the selected editor's change marker [id], as JetBrains Client's
   * `FrontendVcsGutterMarkRenderer.loadBaseContent`: `VcsModel.getVcsGutterMarkerOldContent(
   * VcsGutterMarkerId(id, documentId))`. [found] gets null when it failed.
   */
  fun changeMarkerOldContent(id: Long, found: (String?) -> Unit) =
    onRdOr({ found(null) }) {
      val session = selectedEditSession() ?: return@onRdOr found(null)
      val documentId =
        editSessions.entries.firstOrNull { it.value === session }?.key ?: return@onRdOr found(null)
      val vcs = solution?.vcsModel ?: return@onRdOr found(null)
      vcs.getVcsGutterMarkerOldContent
        .start(lifetime, VcsGutterMarkerId(id, documentId))
        .result
        .advise(lifetime) { result ->
          val text = runCatching { result.unwrap() }
          log(
            "Change marker $id old content: ${text.map { it?.let { "${it.length} chars: $it" } }}",
          )
          found(text.getOrNull())
        }
    }

  /**
   * What the fold over lines [first] to [last] of a diff side ends in, e.g. "ChangedC > method2()",
   * as JetBrains Client's `MyfFoldingBuilder.getDescription`: `VcsModel.getFoldingDescription`.
   */
  suspend fun diffFoldLabel(editorId: TextControlId, first: Int, last: Int): String? {
    suspend fun descriptionOf(line: Int): DiffFolds.Description? {
      val answer = CompletableDeferred<DiffFoldingDescriptionReply?>()
      onRdOr({ answer.complete(null) }) {
        val vcs = solution?.vcsModel
        if (vcs == null) answer.complete(null)
        else
          vcs.getFoldingDescription
            .start(lifetime, DiffFoldingDescriptionRequest(editorId, line))
            .result
            .advise(lifetime) { result ->
              answer.complete(
                runCatching { result.unwrap() }
                  .onFailure { log("No fold description for line $line: $it") }
                  .getOrNull(),
              )
            }
      }
      return answer.await()?.let { DiffFolds.Description(it.description, it.anchorLine) }
    }
    return DiffFolds.label(first, descriptionOf(first), descriptionOf(last))
  }

  /**
   * Whether each of [actionIds] (the change popup's backend actions) is enabled at the caret, in
   * the popup toolbar's place (ActionPlaces.TOOLBAR), as `LineStatusActionBase.update` decides it.
   */
  fun changeMarkerActionsEnabled(actionIds: List<String>, found: (Set<String>) -> Unit) = onRd {
    val session = selectedEditSession() ?: return@onRd found(emptySet())
    val menus = actionMenus ?: return@onRd found(emptySet())
    menus.updateAll(actionIds, CHANGE_POPUP_PLACE, session.actionTimestamps()) { answers ->
      found(answers.filterValues { it.isEnabled }.keys)
    }
  }

  /**
   * A change popup button that runs on the backend (Rollback, Show Diff) at the caret, which the
   * popup put in the range: `LineStatusActionBase` takes the range at the caret's lines.
   */
  fun changeMarkerAction(actionId: String) = onRd {
    val session = selectedEditSession() ?: return@onRd log("No editor; $actionId not run")
    actionMenus?.runAction(
      actionId,
      CHANGE_POPUP_PLACE,
      session.actionTimestamps(),
      disabled = { log("$actionId is disabled at the caret") },
    )
  }

  /** Each document's `CodeFoldingEventsModel`, from the markup its fold regions came in. */
  private val foldEvents = mutableMapOf<ShownEditor, CodeFoldingEventsModel>()

  /**
   * One editor of a document. A file open in two parts of the window has two, with the composites'
   * indexes; each has its own markup, folds and soft wrap. [tabIndex] is null outside the tabs,
   * e.g. for the commit message or a console.
   */
  private data class ShownEditor(val documentId: RdDocumentId, val tabIndex: Int?) {
    constructor(
      documentId: RdDocumentId,
      controlId: TextControlId?,
    ) : this(
      documentId,
      (controlId as? KernelAwareTextControlId)
        ?.takeIf { it.kind == TextControlLocation.EditorTab }
        ?.tabIndex,
    )

    /** What [attachMarkup] calls this editor's markup. */
    val source = if (tabIndex == null) EDITOR_SOURCE else "$EDITOR_SOURCE#$tabIndex"
  }

  /**
   * The editor of [documentId] the user works in; the tab's while only a diff side has a session.
   */
  private fun shownEditor(documentId: RdDocumentId) =
    ShownEditor(documentId, editSessions[documentId]?.editorId).takeIf { it.tabIndex != null }
      ?: tabControls.keys.firstOrNull { it.documentId == documentId }
      ?: ShownEditor(documentId, null as Int?)

  /** "Soft-Wrap" of an editor, once the user has changed it there. */
  private val softWrapChoices = mutableMapOf<ShownEditor, Boolean>()
  /** What the user switched in an editor with [toggleInEditor]. */
  private val editorSwitches = mutableMapOf<ShownEditor, Map<EditorSwitch, Boolean>>()
  /** The editors with a font size of their own ([setFontSize]). */
  private val editorFontSizes = mutableMapOf<ShownEditor, Float>()
  /** Fold regions the user expanded or collapsed here, by editor and highlighter id. */
  private val foldStates = mutableMapOf<ShownEditor, MutableMap<Long, Boolean>>()
  private val loggedFolds = mutableMapOf<RdDocumentId, MutableSet<Long>>()
  private val loggedHintsNotDrawn = mutableSetOf<String>()

  /**
   * The user folded or unfolded regions of [path]'s editor (highlighter id to expanded). Kept here,
   * and told to the backend as JetBrains Client's `FrontendCodeFoldingModelSupport`
   * `MyFoldingListener`: one `foldRegionsStatesChanged` with every change, not while the backend's
   * `foldInitializationInProgress` is true.
   */
  fun setFoldsExpanded(path: String, changes: Map<Long, Boolean>) = onRd {
    if (changes.isEmpty()) return@onRd
    val session = sessionOf(path) ?: return@onRd
    val documentId = editSessions.entries.firstOrNull { it.value === session }?.key ?: return@onRd
    val editor = shownEditor(documentId)
    foldStates.getOrPut(editor) { mutableMapOf() }.putAll(changes)
    publishDocument(documentId)
    val events = foldEvents[editor] ?: return@onRd log("No folding model for ${pathOf(documentId)}")
    if (events.foldInitializationInProgress.valueOrNull == true) {
      return@onRd log("Folding still initializing; $changes not sent")
    }
    events.foldRegionsStatesChanged.fire(
      changes.map { FoldRegionStateChangeEvent(it.key, it.value) },
    )
    log("Fold states sent for ${pathOf(documentId)}: $changes")
  }

  /**
   * The markup model the highlighter of each gutter mark, inline hint and line marker came in, by
   * [GutterIcon.markupKey], [InlineHint.markupKey] and [GutterFill.markupKey].
   */
  private val markupsById = GutterMarkups<RdMarkupModel>()

  /**
   * Where the pointer is in the window, in dp: where a popup the backend places "at the mouse" goes
   * ([BackendPopups.mousePoint]).
   */
  fun pointerAt(x: Double, y: Double) {
    backendPopups?.mousePoint = LxPoint(x, y)
  }

  /**
   * The pointer entered ([start]) or left the gutter icon of highlighter [id], as JetBrains
   * Client's `HoverEditorGutterListener` → `FrontendGutterIconRenderer.onHover`:
   * `GutterMarkHoverModel.hover(RdGutterHoverRequest(id, Start/End))`.
   */
  fun gutterHover(icon: GutterIcon, start: Boolean) = onRd {
    val id = icon.id
    val hover =
      markupsById[icon.markupKey]
        ?.extensions
        ?.filterIsInstance<GutterMarkHoverModel>()
        ?.firstOrNull() ?: return@onRd
    hover.hover.fire(
      RdGutterHoverRequest(id, if (start) HoverEventType.Start else HoverEventType.End),
    )
  }

  /**
   * How much of the file at [path] the backend analyses, chosen under "Highlight:" in the counter's
   * popup. As JetBrains Client's `FrontendDaemonHost.MyListener` it sets the document's own setting
   * and says so with `stateChanged`; the backend then analyses the file again
   * (`HighlightLevelUtil.forceRootHighlighting`).
   */
  fun setInspectionsLevel(path: String, level: InspectionsLevel) = onRd {
    val daemon =
      daemonModels.entries.firstOrNull { pathOf(it.key) == path }?.value
        ?: return@onRd log("No analysis for $path; its level not sent")
    if (daemon.settings.valueOrNull?.state == level.state) return@onRd
    daemon.settings.set(HighlightingSettingsModel(level.state))
    daemon.stateChanged.fire(level.state)
  }

  /**
   * A click on the line marker [mark], e.g. a line's coverage (`ActiveGutterRenderer.doAction`):
   * the backend opens what belongs to it, a hint for the coverage.
   */
  fun lineMarkerClicked(mark: GutterFill) = onRd {
    val events =
      markupsById[mark.markupKey]
        ?.extensions
        ?.filterIsInstance<LineMarkerActionModel>()
        ?.firstOrNull() ?: return@onRd log("Line marker ${mark.id} is gone; its click not sent")
    events.click.fire(LineMarkerActionEvent(mark.id, MouseButtonKind.BUTTON1))
  }

  /**
   * The tooltip of the gutter icon of highlighter [id], as `FrontendStringTooltipCalculator`:
   * `TooltipProviderModel.getTooltip(id)` of the markup's `GUTTER_MARK_TOOLTIPS_KEY` provider, a
   * `StringTooltipModel`'s text (HTML) or a `RichTooltipModel`'s plain text. [found] gets null for
   * none.
   */
  fun gutterTooltip(icon: GutterIcon, found: (String?) -> Unit) = onRd {
    requestTooltip(icon.markupKey, "GUTTER_MARK_TOOLTIPS_KEY", icon.id, found)
  }

  /**
   * The tooltip of the plain hint of highlighter [id], as
   * `FrontendInlayModelAdapter.createRenderer`'s `onHover`; [found] as for [gutterTooltip].
   */
  fun hintTooltip(hint: InlineHint, id: Long, found: (String?) -> Unit) = onRd {
    requestTooltip(
      hint.markupKey,
      "HINT_INLAY_HIGHLIGHTER_TOOLTIP_PROVIDER_MODEL_KEY",
      id,
      found,
    )
  }

  /**
   * A click on [action] of hint [id] at [point] in window dp
   * (`FrontendDeclarativeInlayInteractionHandler`): the backend runs it.
   */
  fun hintClicked(hint: InlineHint, id: Long, action: Int, point: IntOffset) =
    sendHintEvent(hint, id, "action") {
      DeclarativeHintActionInvokedEvent(action.toByte(), clickAt(pointRect(point)), id, 0)
    }

  /**
   * The menu of hint [id], which the backend opens as a popup. With [action], that of the part a
   * finger pressed, it starts with an entry that runs it; the payload doesn't tell what the action
   * does, so the name is a general one.
   */
  fun hintMenu(hint: InlineHint, id: Long, action: Int?, point: IntOffset) =
    sendHintEvent(hint, id, "menu") {
      backendPopups?.nextEditorPopupStartsWith(
        action?.let {
          PopupRow(null, IdeateBundle.message("editor.hint.go.to.declaration")) {
            hintClicked(hint, id, it, point)
          }
        },
      )
      DeclarativeHintOpenMenuEvent(clickAt(pointRect(point), button = 3), id, 0)
    }

  private fun pointRect(point: IntOffset) = IntRect(point.x, point.y, point.x + 1, point.y + 1)

  /** One hint per highlighter, so an event is always for its first (InlineHints.of). */
  private fun sendHintEvent(
    hint: InlineHint,
    id: Long,
    asked: String,
    event: () -> DeclarativeHintEvent,
  ) = onRd {
    val events =
      markupsById[hint.markupKey]
        ?.extensions
        ?.filterIsInstance<DeclarativeInlayHintEventsModel>()
        ?.firstOrNull() ?: return@onRd log("Hint $id is gone; its click not sent")
    log("Hint $id: $asked asked for")
    events.sendEvent.fire(event())
  }

  /**
   * A click on the Code Vision entry [entry], or with [actionId] on that row of its menu, as
   * `FrontendCodeVisionHandler.handleLensClick` and `handleLensExtraAction`. [point] is where in
   * the editor's content the click was.
   */
  fun codeVisionClicked(highlight: Highlight, point: IntOffset, actionId: String?) = onRd {
    val entry = highlight.codeVision ?: return@onRd
    // shortcut: opens the page without selecting the provider's row, until a page can be told to.
    if (actionId == CodeVisionEntry.SETTINGS)
      return@onRd openSettingsWindow(SettingsOpen("inlay.hints"))
    val path = mutableState.value.selectedEditor
    val (documentId, control) =
      editSessions.keys
        .firstOrNull { pathOf(it) == path }
        ?.let { id -> tabControls[shownEditor(id)]?.let { id to it } }
        ?: return@onRd log("Code Vision: no editor for the click")
    val provider = codeVisionSettings?.providers?.get(entry.providerId)
    if (provider == null) return@onRd log("Code Vision: no provider ${entry.providerId}")
    log("Code Vision ${entry.providerId}: ${actionId ?: "click"}")
    val range = RdTextRange(highlight.start, highlight.end)
    when {
      provider.useClickInfoEvents ->
        control.codeVisionModel.clicked.fire(
          ClickInfo(entry.providerId, range, LensPoint(point.x, point.y), actionId),
        )
      actionId != null ->
        provider.extraActionClicked.fire(
          CodeVisionExtraActionClickedArguments(documentId, range, actionId),
        )
      else -> {
        // Comes back as the place of the popup the click opens, e.g. RdShowUsagesSession's.
        val position =
          editSessions[documentId]?.let { ClickPosition(point.x, point.y, it.editorId) }
        provider.clicked.fire(CodeVisionProviderClickedArguments(documentId, range, position))
      }
    }
  }

  /** Null until the connection is up. */
  private var codeVisionSettings: CodeVisionSettingsModel? = null

  /** Keeps [SessionState.codeVision] as the backend's settings and providers are. */
  private fun bindCodeVision(settings: CodeVisionSettingsModel) {
    codeVisionSettings = settings
    fun publish() {
      val layout =
        CodeVisionLayout.of(
          settings.providers.toMap(),
          settings.codeVisionGroupToPosition.toMap(),
          settings.defaultPosition.valueOrNull ?: CodeVisionAnchorKind.Top,
          settings.visibleMetricsAboveDeclarationCount.valueOrNull ?: 5,
          settings.visibleMetricsNextToDeclarationCount.valueOrNull ?: 5,
        )
      mutableState.update { it.copy(codeVision = layout) }
    }
    settings.providers.advise(lifetime) { publish() }
    settings.codeVisionGroupToPosition.advise(lifetime) { publish() }
    settings.defaultPosition.advise(lifetime) { publish() }
    settings.visibleMetricsAboveDeclarationCount.advise(lifetime) { publish() }
    settings.visibleMetricsNextToDeclarationCount.advise(lifetime) { publish() }
  }

  private fun requestTooltip(
    markupKey: String,
    providerKey: String,
    id: Long,
    found: (String?) -> Unit,
  ) {
    val provider =
      markupsById[markupKey]?.extensions?.filterIsInstance<TooltipProviderModel>()?.firstOrNull {
        it.key == providerKey
      } ?: return found(null)
    // One lifetime per call, ended once answered: the session's lifetime kept every hover's
    // handler.
    adviseOnce(lifetime, { call -> provider.getTooltip.start(call, id).result }) { result ->
      val text =
        when (val model = runCatching { result.unwrap() }.getOrNull()) {
          is StringTooltipModel -> model.text
          is RichTooltipModel -> model.richText.parts.joinToString("") { it.text }
          else -> null
        }
      found(text?.takeIf { it.isNotBlank() })
    }
  }

  /** Clears the last menu at once, so the new one waits (a spinner) until the backend answers. */
  private fun startMenu(isEditorPopup: Boolean = false): Int {
    val serial = menuSerials.incrementAndGet()
    mutableState.update {
      it.copy(contextMenu = BackendMenu(serial, null, isEditorPopup = isEditorPopup))
    }
    return serial
  }

  /** A tap or click on a completion popup row. */
  fun chooseLookupItem(itemId: String) = onRd { completion?.choose(itemId) }

  /**
   * The breadcrumbs for the selected editor's caret, with the project and that editor's action
   * context. Always the selected file tab, even while an embedded box (the commit message) has the
   * focus, as IntelliJ's nav bar ignores editors outside a file.
   */
  private fun refreshBreadcrumbs() {
    val project = projectId ?: return
    val path = mutableState.value.selectedEditor
    val fileSession = editSessions.entries.firstOrNull { pathOf(it.key) == path }?.value
    val editor =
      fileSession?.actionTimestamps()?.models
        ?: (pictureEditorIds[path]
            ?: compositeIds[path]?.takeIf { it in paintedEditors }?.let(::textEditorIdOf))
          ?.let { id ->
            // The backend finds no file from the `images` editor alone and answers with nothing.
            val fileId = id.compositeId.fileId
            listOf(
              FileEditorTimestampModel(id),
              VirtualFileTimestampModel(fileId),
              VirtualFileArrayTimestampModel(listOf(fileId)),
            )
          }
          .orEmpty()
    breadcrumbs.refresh(ActionTimestampSetModel(listOf(ProjectTimestampModel(project)) + editor))
  }

  /**
   * The selected file tab's floating toolbar boxes ([FloatingToolbarProvider]): each group asked
   * for in the editor's context at `ContextToolbar`, as `AbstractFloatingToolbarComponent` updates
   * its actions. A group with no item has no box (`hasVisibleActions`).
   */
  private fun refreshFloatingToolbars() {
    val project = projectId ?: return
    val menus = actionMenus ?: return
    val path = mutableState.value.selectedEditor ?: return
    val fileSession = editSessions.entries.firstOrNull { pathOf(it.key) == path }?.value ?: return
    floatingToolbarsAskedFor = path
    val number = ++floatingToolbarRequest
    val context =
      ActionTimestampSetModel(
        listOf(ProjectTimestampModel(project)) + fileSession.actionTimestamps().models,
      )
    val providers =
      FloatingToolbarProvider.entries.filter {
        it != FloatingToolbarProvider.PROJECT_REFRESH || projectRefreshVisible
      }
    val boxes = arrayOfNulls<FloatingToolbar>(providers.size)
    var pending = providers.size
    providers.forEachIndexed { index, provider ->
      menus.expand(
        provider.groupId,
        CONTEXT_TOOLBAR_PLACE,
        context,
        uiKind = ToolbarKindModel(true),
      ) { entries ->
        if (number != floatingToolbarRequest) return@expand
        val items = entries.filterIsInstance<MenuItem>()
        if (items.isNotEmpty()) boxes[index] = FloatingToolbar(path, provider.autoHide, items)
        if (--pending == 0) {
          mutableState.update { it.copy(floatingToolbars = boxes.filterNotNull()) }
        }
      }
    }
  }

  /** [refreshBreadcrumbs] once the caret has rested for [BREADCRUMB_DELAY_MS]. */
  private fun refreshBreadcrumbsSoon() {
    breadcrumbRefresh?.cancel(false)
    breadcrumbRefresh =
      markupTimer.schedule(
        { onRd { refreshBreadcrumbs() } },
        BREADCRUMB_DELAY_MS,
        TimeUnit.MILLISECONDS,
      )
  }

  /**
   * The editor with the id [kernelEditorId] that has the typing, and the key its popup is shown
   * for: a diff side shares its edit session with the file's tab, so its own key comes first.
   */
  internal fun completionEditor(kernelEditorId: String): Pair<String, EditSession>? =
    editSessions.entries
      .firstOrNull { it.value.kernelEditorId == kernelEditorId }
      ?.let { (documentId, session) ->
        val side = "kernel:$kernelEditorId".takeIf { sideOf(it) != null }
        (side ?: embeddedKeys[documentId] ?: pathOf(documentId)) to session
      }

  /** The [Lookup.path] for the focused editor: an embedded editor's key, else the selected file. */
  private fun completionPath(): String? = focusedEmbedded ?: mutableState.value.selectedEditor

  private fun documentFile(documentId: RdDocumentId) =
    (documentId as? RdDocumentIdWithFileId)?.fileId as? RdFileIdNew

  /** The read-only flag of a file whose update came before this client listened, or never. */
  private fun fetchWritable(documentId: RdDocumentId) {
    val fileId = documentFile(documentId) ?: return
    if (fileId.backendId in writable) return
    vfs?.findFile?.start(lifetime, RdFindFileParams(fileId, null, false, false))?.result?.advise(
      lifetime,
    ) { found ->
      val properties = runCatching { found.unwrap() }.getOrNull()?.properties ?: return@advise
      if (writable.putIfAbsent(fileId.backendId, properties.isWritable) == null)
        publishDocument(documentId)
    }
  }

  /**
   * An edit in a read-only file, as in JetBrains Client: the hint at the caret, and
   * `ThinClientWritingRequestManager.requestWriting`, on which the backend asks whether to make the
   * file writable (its Clear Read-Only Status dialog).
   */
  private fun editRefused(documentId: RdDocumentId) {
    mutableState.update { it.copy(readOnlyHint = pathOf(documentId)) }
    val fileId = documentFile(documentId) ?: return
    if (!writingRequests.add(fileId)) return
    val model = permissions ?: return
    model.requestWriting.start(lifetime, listOf(fileId)).result.advise(lifetime) {
      writingRequests -= fileId
    }
  }

  /**
   * Files only: nothing tells a password field from the commit message box, both text controls of
   * kind Unknown without a file.
   */
  private fun unconfirmedOf(session: EditSession): UnconfirmedFile? =
    (filePathOf(session.documentId) ?: comparedPathOf(session))?.let {
      session.unconfirmed(it, savedTexts[it], state.value.project.shownProject)
    }

  /** The backend didn't take an edit; its text comes back ([recoverEditors]). */
  private fun editLost(documentId: RdDocumentId) {
    val name = pathOf(documentId).substringAfterLast('/')
    showNotice(IdeateBundle.message("editor.edit.lost", name))
  }

  /**
   * `ReplaceInProjectManager.reportNumberReplacedOccurrences`, after the find bar's Replace All.
   */
  private fun showReplaced(count: Int) = showNotice(IdeateBundle.message("find.replaced", count))

  internal fun showNotice(text: String) = mutableState.update {
    it.copy(notice = Notice(text, (it.notice?.serial ?: 0) + 1))
  }

  fun closeReadOnlyHint() = onRd { mutableState.update { it.copy(readOnlyHint = null) } }

  private fun embeddedSession(key: String): EditSession? =
    (embeddedKeys.entries.firstOrNull { it.value == key }?.key ?: sideOf(key)?.first)?.let {
      editSessions[it]
    }

  /** The document of the diff side or preview [key], and its text control. */
  private fun sideOf(key: String?): Pair<RdDocumentId, SideClaim>? =
    sideClaims.firstNotNullOfOrNull { (documentId, sides) ->
      sides[key]?.let { documentId to it }
    }

  /** The document of input whose view is gone ([InputOrder]), until that input selects another. */
  private var hiddenInput: String? = null
    get() = field?.takeIf { selectedAtHide == mutableState.value.selectedEditor to focusedEmbedded }

  private var selectedAtHide: Pair<String?, String?>? = null

  val inputOrder =
    InputOrder(
      queue = { dropped, action -> scheduler?.queueOrDrop(::log, ::fail, dropped, action) },
      failed = ::fail,
      isOnRd = { scheduler?.isActive == true },
      showEdits = ::showEdits,
      changesOf = { path -> filesAt(path).minOfOrNull { it.changes } ?: 0 },
      fileOf = { path ->
        val shown = filesAt(path).firstOrNull()
        sessionOf(path)?.let { shown?.withCarets(it) }
      },
      inputGoesTo = { path ->
        selectedAtHide = mutableState.value.selectedEditor to focusedEmbedded
        hiddenInput = path
      },
    )

  /** A file can be in a tab, in other windows and in a diff at once, each with its own carets. */
  private fun filesAt(path: String): List<EditorFile> =
    mutableState.value
      .run { editors + windowEditors.values + embeddedEditors.values }
      .filter { it.path == path }

  private fun selectedEditSession(): EditSession? {
    hiddenInput?.let {
      return sessionOf(it)
    }
    focusedEmbedded?.let { key ->
      return embeddedSession(key)
    }
    val path = mutableState.value.selectedEditor ?: return null
    return editSessions.entries.firstOrNull { pathOf(it.key) == path }?.value
  }

  // ---- Connection and models ----

  private fun connect() {
    val lost = { failure: Throwable ->
      // The session that takes over reads them before this one is stopped.
      saveDocks()
      fail(failure, connectionLost = true)
    }
    if (sharedConnection != null)
      return sharedConnection.attach(lifetime, lost) { protocol ->
        runStartStep("createModels") {
          createModels(protocol)
          log("Joined the open connection for $project, models created")
        }
      }
    connection.open(onAccepted, lost) { protocol ->
      runStartStep("createModels") {
        createModels(protocol)
        log("rd protocol up, models created")
      }
    }
  }

  /**
   * One start-up step on the rd thread, e.g. [createModels] when the connection opens or a second
   * project joins it (row 118). It runs before [onRd] can catch anything, so a throw used to escape
   * into rd and leave a blank project. Here it is logged with its stack trace (the app log,
   * row 115) and [ConnectionState.startFailure] is set; ConnectController.projectFailed then closes
   * the project and tells the user.
   */
  internal fun runStartStep(name: String, step: () -> Unit) {
    try {
      step()
    } catch (failure: Exception) {
      log("FAILED to start ($name): $failure")
      failure.printStackTrace()
      updateConnection { it.copy(startFailure = "$name: $failure") }
    }
  }

  private fun onRd(action: () -> Unit) = onRdOr({}, action)

  /** [onRd] for a caret move that comes with its place ([InputOrder.post]). */
  private fun onRdPlaced(action: () -> Unit) = onRdOr({}, action, isPlaced = true)

  /** As [onRd], for a letter or a word: the screen shows those that wait together ([showSoon]). */
  private fun onTyping(action: () -> Unit) {
    if (scheduler == null) return log("Not connected yet")
    inputOrder.post { if (collectingChanges(action).isNotEmpty()) showSoon() }
  }

  /**
   * One round trip to the backend in ms, as `ProtocolPingTracker.doPing` measures `pingDirect`.
   * While the connection is down it waits for the answer.
   */
  suspend fun pingBackend(): Long {
    val answered = CompletableDeferred<Long>()
    onRd {
      val protocol = luxProtocol ?: return@onRd
      val started = System.nanoTime()
      protocol.codeWithMeDiagnosticsModel.pingDirect.start(protocol.lifetime, Unit).result.advise(
        protocol.lifetime,
      ) {
        answered.complete(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started))
      }
    }
    return answered.await()
  }

  /**
   * Runs [action] on the rd thread; [dropped] instead when there is none (not connected, or
   * stopped). [state] has every letter typed before.
   */
  private fun onRdOr(dropped: () -> Unit, action: () -> Unit) = onRdOr(dropped, action, false)

  private fun onRdOr(dropped: () -> Unit, action: () -> Unit, isPlaced: Boolean) {
    if (scheduler == null) return log("Not connected yet").also { dropped() }
    inputOrder.post(isPlaced, dropped) {
      showEdits()
      action()
    }
  }

  private fun createModels(protocol: IProtocol) {
    luxProtocol = protocol
    BackendNotifications(
        connection,
        balloons,
        notifications,
        isShownProject = { it == null || it == projectId },
        iconPath = { icon -> iconPaths(icon).firstOrNull() },
        registerActions = connection.backendActionIds::registerActions,
        runAction = ::runNotificationAction,
        onRd = ::onRd,
        log = ::log,
      )
      .bind(lifetime, protocol.newNotificationsModel)
    connection.disconnected.advise(lifetime) { disconnected ->
      updateConnection { it.copy(disconnected = disconnected) }
      offlineEditNotice.connectionChanged(disconnected)
      actionSearch.disconnected = disconnected
    }
    connection.unconfirmedEdits(lifetime) {
      editSessions.values.mapNotNull(::unconfirmedOf)
    }
    // An rd extension: it exists from its first access, and the backend fills it after that. Made
    // here, as `FrontendRdEelInitializer` reads it on connect; a first read when a tab starts
    // found it empty.
    hostInfo = protocol.hostInfoModel
    luxDialogs =
      LuxDialogs(
          lifetime,
          protocol,
          ::log,
          ::onRd,
          openUrl = { url -> mutableState.update { it.copy(urlsToOpen = it.urlsToOpen + url) } },
          onFocusReturned = ::returnFocusToFrame,
          editorScheme = { theme -> EditorScheme.toModel(theme.editorSchemeId, schemes) },
        ) { dialogs ->
          mutableState.update { it.copy(luxDialogs = dialogs) }
        }
        .also { it.bind() }
    backendPopups =
      BackendPopups(
          lifetime,
          protocol,
          ::log,
          { icon -> iconPaths(icon).firstOrNull() },
          onUnknownContent = ::popupAfterMainMenu,
          editorPath = { place ->
            (place.editorId as? KernelAwareTextControlId)
              ?.takeIf { it.kind == TextControlLocation.EditorTab }
              ?.let { pathOf(it.documentId) }
          },
          activeDock = { state.value.splitters.activeDock },
          isInEditor = { activeToolWindow == null && state.value.selectedTextFile != null },
          registerActions = connection.backendActionIds::registerActions,
          isActionRunning = { id -> actionMenus?.isRunning(id) == true },
          previewsOf = ::intentionPreviews,
          later = ::later,
          publishBalloons = { mutableBackendBalloons.value = it },
          publishHints = { mutableBackendHints.value = it },
          loadToolbar = loadToolbar@{ groupId, place, loaded ->
              // The editor is the toolbar's target (`CoverageLineMarkerRenderer`). For the toolbar
              // itself the backend runs nothing, as it never shows there.
              val context = actionContext() ?: return@loadToolbar
              val serial = menuSerials.incrementAndGet()
              hintToolbars[serial] = { withLinkTexts(it, place, loaded) }
              actionMenus?.show(serial, groupId, place, context, once = true)
            },
        ) { popups ->
          mutableState.update { it.copy(backendPopups = popups) }
        }
        .also { it.bind() }
    // On a joined connection the project is open already: its id is needed before the documents
    // below arrive, for their markup and to leave the other projects' editors alone.
    if (sharedConnection != null && project != null)
      projectId =
        protocol.solutionModel.solutions.values
          .firstOrNull { open ->
            val opened = (open.solutionOpenStrategy as? RdOpenSolution)?.description
            (opened as? RdCodeWithMeProject)?.hostProjectBasePath?.trimEnd('/') ==
              project.trimEnd('/')
          }
          ?.projectId
    RemoteSettings.bind(lifetime, protocol, { projectId }, ::log) { id ->
      settingsNavigate?.invoke(id)
    }
    val registry = connection.registry(protocol)
    // A session that joins later has missed the schemes the backend sent once.
    schemes.putAll(connection.schemes)
    if (schemes.isNotEmpty()) applyEditorScheme(LafManager.currentTheme)
    // The backend sends every installed scheme (Default, Darcula, Islands Dark, …), each with only
    // its own entries.
    registry.colorsScheme.advise(lifetime) { scheme ->
      schemes[scheme.name] = scheme
      applyEditorScheme(LafManager.currentTheme)
      luxDialogs?.editorSchemesChanged()
    }
    // A session that joins later has missed the severities too.
    publishSeverities(connection.severities)
    registry.severities.advise(lifetime, ::publishSeverities)
    // A theme brings its editor scheme along (the theme JSON's `editorScheme`), as IntelliJ's
    // LafManager does when the theme changes. On the rd thread, with the schemes.
    lifetime.onTermination(LafManager.addListener { theme -> onRd { applyEditorScheme(theme) } })

    val documentsModel = protocol.documentsOperationModel
    controlKinds = { documentId ->
      documentsModel.documents[documentId]?.textControls?.keys?.map { it.kind }.orEmpty()
    }
    val requestResponseModel = documentsModel.requestResponseModel
    requestResponse = requestResponseModel
    requestResponseModel.backendPatches.advise(lifetime) { patchWithMetadata ->
      val patch = patchWithMetadata.patch
      consoles.apply(patch).forEach(::publishDocument)
      val handled = editSessions.values.filter { it.concerns(patch) }
      showOnce { handled.forEach { it.backendPatch(patch) } }
      // Kept for a document whose edit session doesn't exist yet, and replayed into it
      // (createEditSession). That includes a caret-only patch: a new diff's sides get their caret
      // on the first change before their sessions exist (row 106).
      for (documentId in patchDocuments(patch)) {
        if (documentId in consoles || documentId in foreignDocuments) continue
        if (editSessions[documentId] != null) continue
        earlyPatches.getOrPut(documentId) { mutableListOf() } += patch
      }
      for (change in patch.changes) {
        if (change !is RdResetDocumentChange) continue
        val documentId = change.documentId
        if (documentId in consoles || documentId in foreignDocuments) continue
        if (editSessions[documentId] == null) {
          documentTexts[documentId] = change.text
          publishDocument(documentId)
        }
        previewTexts.remove(documentId)?.invoke(change.text)
      }
    }
    // Every backend action with its shortcuts per keymap, for the actions the client's keymap files
    // don't cover (FrontendActionsRegistrationHost.registerKeymapShortcuts).
    adviseActionRegistrations(protocol.asyncActionsModel.registerActions, lifetime, actionSearch)
    // A new ActionMenus (new protocol): the Actions tab's group names are read again through it.
    groupWalkStarted = false
    actionMenus =
      ActionMenus(
        lifetime,
        protocol.asyncActionsModel,
        { request ->
          if (request is RdCallActionRequest && request.actionId in ActionMenus.PASTE_ACTIONS)
            systemClipboard()?.let(::sendClipboard)
          sendRequest(request)
        },
        ::onRd,
        { icon -> iconPaths(icon).firstOrNull() },
        connection.backendActionIds::registerActions,
        ::log,
        publish = publish@{ serial, entries ->
            if (serial == changesToolbarSerial) {
              val toolbar =
                changesToolbarEntries(
                  afterEach(withDiffPreview(entries, ::changesShowDiff)) {
                    refreshChangesToolbar()
                  },
                )
              mutableState.update { it.copy(changesToolbar = toolbar) }
              return@publish
            }
            hintToolbars.remove(serial)?.let { loaded ->
              loaded(entries)
              return@publish
            }
            toolbarSerials.remove(serial)?.let { windowId ->
              backendViews.toolbarLoaded(
                windowId,
                afterEach(entries) { refreshToolbarSoon(windowId) },
              )
              return@publish
            }
            mutableState.update {
              if (it.contextMenu?.serial == serial) {
                val shown =
                  if (serial == changesMenuSerial) withDiffPreview(entries, ::changesShowDiff)
                  else entries
                it.copy(contextMenu = it.contextMenu.copy(entries = shown))
              } else it
            }
          },
        applyPatch = { patch ->
          showOnce {
            editSessions.values.filter { it.concerns(patch) }.forEach { it.backendPatch(patch) }
          }
        },
        hold = { actionId, run ->
          actionId in TICK_ACTIONS && changesView?.hold({ onRd(run) }) == true
        },
        current = ::withPresentRows,
      )
    protocol.uIAutomationInteractionModel.contextMenu.viewNotNull(lifetime) { _, menu ->
      showBackendMenu(menu)
    }
    requestResponseModel.responsesWithTime.advise(lifetime) { responses ->
      for (response in responses.responses) {
        // The backend ignores requests sent with an older retry timestamp than its own.
        if (response is RdRetryResponse) retryTimestamp = response.retryTimestamp
        if (response is RdRetryResponse && actionMenus?.isRunning(response.requestId) == true) {
          resendInOrder(response.requestId)
          continue
        }
        if (actionMenus?.response(response) == true) continue
        val session =
          editSessions.values.firstOrNull { it.hasPending(response.requestId) } ?: continue
        showOnce {
          when (response) {
            is RdSuccessResponse ->
              editSessions.values.toList().answered(session, response.requestId, response.patch)
            is RdRetryResponse -> {
              log("Request ${response.requestId} to be sent again: ${response.message}")
              var resent = false
              session.retry(response.requestId, response.message) {
                resent = true
                resendInOrder(response.requestId)
              }
              // Given up: the session sent its other edits again itself.
              if (!resent) resendInOrder(response.requestId, sentAlready = session)
            }
            else -> {
              log("Request ${response.requestId} not applied: $response")
              session.failure(response.requestId)
            }
          }
        }
      }
    }
    documentsModel.documents.view(lifetime) { documentLifetime, documentId, document ->
      // A preview's ([readShownFile]), whichever session added it: no tab until an editor comes.
      if (document.creationSide == CreationSide.Frontend) untabbedDocuments += documentId
      // Like JetBrains Client: the client adds the document's markup models, one without a project
      // and one per
      // project. The backend fills the per-project one with code analysis results (errors,
      // warnings, unused).
      document.extensions.filterIsInstance<MarkupDocumentExtension>().firstOrNull()?.markups?.let {
        markups ->
        // Once per document, whichever session sees it first.
        if (RdMarkupKey(null) !in markups)
          markups[RdMarkupKey(null)] = MarkupExtensions.documentMarkup()
        projectId?.let { id ->
          val projectMarkup = MarkupExtensions.documentMarkup()
          markups[RdMarkupKey(id)] = projectMarkup
          attachMarkup(documentLifetime, documentId, projectMarkup, DiffMarks.DOCUMENT_SOURCE)
        }
      }
      expressionEditors.documentAdded(documentsModel.documents, documentId, document, projectId)
      document.textControls.view(documentLifetime) { controlLifetime, controlId, control ->
        textControlAdded(controlLifetime, documentId, document, controlId, control)
      }
      documentLifetime.onTermination { documentRemoved(documentId) }
    }

    // Fleet RPC rides on this rd model; completion uses it (docs/split-protocol.md, "Code
    // completion").
    val rdScheduler = requireNotNull(scheduler) { "rd scheduler not set" }
    val rpc = connection.fleet(protocol)
    fleet = rpc
    backgroundTasks =
      BackgroundTasks(rpc, { tasks -> mutableState.update { it.copy(tasks = tasks) } }, ::log)
        .also { it.start() }
    fileDownloads =
      FileDownloads(
        lifetime,
        protocol.fileTransmissionModel,
        rdScheduler,
        ::onRd,
        { id, task, cancel -> backgroundTasks?.showOwn(id, task, cancel) },
        ::log,
      )

    fileOffers = FileOffers(lifetime, protocol.fileTransmissionModel, ::onRd, ::log)
    refuseUnsupportedQuestions(protocol)

    // Every colour question is answered as Cancel does until there is a chooser (issue 1004). The
    // backend's event thread waits for `closed`, also after the connection has ended (issue 1048).
    protocol.colorChooserModel.colorChooserSessions.view(lifetime) { _, _, chooser ->
      chooser.closed.fire(null)
    }

    vfs = protocol.vfsModel
    permissions = protocol.userPermissionModel
    writable.clear()
    writingRequests.clear()
    // The backend sends one for every file it has named, whenever its read-only flag or its path
    // changes (`ThinClientVirtualFile.updateProperties`).
    protocol.vfsModel.updates.advise(lifetime) { snapshot ->
      val fileId = snapshot.id as? RdFileIdNew ?: return@advise
      val properties = snapshot.properties ?: return@advise
      if (writable.put(fileId.backendId, properties.isWritable) != properties.isWritable)
        editSessions.keys.filter { documentFile(it) == fileId }.forEach(::publishDocument)
      if (properties.isValid) followPath(fileId, properties)
    }
    bindClipboard(protocol.clipboardModel)
    bindCodeVision(protocol.codeVisionSettingsModel)
    protocol.solutionModel.solutions.view(lifetime) { solutionLifetime, solutionKey, newSolution ->
      // The backend asks the client to close a project (e.g. the welcome project after This
      // Window): the client removes it from the map, as JetBrains Client's
      // ThinClientRdProjectViewSession.closeSolution does; the entry's lifetime then ends.
      newSolution.closeRequested.adviseOn(solutionLifetime, rdScheduler) {
        log("Backend closed project ${newSolution.projectId.value}")
        protocol.solutionModel.solutions.remove(solutionKey)
      }
      // The exit question's model, made at once as UnattendedHostClientApplicationListener's
      // ModelRegistrationListener does: what the backend sets before is lost otherwise.
      newSolution.gatewayCustomizationModel
      val description =
        (newSolution.solutionOpenStrategy as? RdOpenSolution)?.description as? RdCodeWithMeProject
      val hostPath = description?.hostProjectBasePath
      if (hostPath != null) {
        openSolutions[hostPath] = newSolution
        val opened = OpenProject(hostPath.trimEnd('/').substringAfterLast('/'), hostPath)
        updateProject { it.copy(openProjects = it.openProjects + opened) }
        solutionLifetime.onTermination {
          openSolutions.remove(hostPath)
          updateProject { project ->
            project.copy(openProjects = project.openProjects.filterNot { it.hostPath == hostPath })
          }
        }
      }
      newSolution.projectViewModel.focusProjectWindow.advise(solutionLifetime) {
        if (solution !== newSolution) switchTo(hostPath)
      }
      if (isShownProject(project, hostPath, showing = solution != null)) {
        return@view bindSolution(
          protocol,
          rdScheduler,
          rpc,
          solutionLifetime,
          newSolution,
          description,
          hostPath,
        )
      }
      // A project opened from the welcome project in This Window: the backend adds it first, then
      // closes the welcome project (closeRequested). JetBrains Client moves its window over to it;
      // Ideate shows it as soon as the welcome project is gone.
      val welcomeLifetime = shownSolutionLifetime
      if (project == null && welcomeLifetime != null && isWelcomeProject(solution)) {
        log(
          "Project ${newSolution.projectId.value} ($hostPath) added; shown once the welcome project closes",
        )
        welcomeLifetime.onTermination {
          if (solutionLifetime.isAlive)
            bindSolution(
              protocol,
              rdScheduler,
              rpc,
              solutionLifetime,
              newSolution,
              description,
              hostPath,
            )
        }
        return@view
      }
      log("Project ${newSolution.projectId.value} ($hostPath) added; showing $project")
      switchTo(hostPath)
    }
  }

  /** The backend added an editor ([control]) for [document]: a tab, a console, a diff side, … */
  private fun textControlAdded(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    document: PatchEngineDocumentModel,
    controlId: TextControlId,
    control: TextControlModel,
  ) {
    // Another open project's editor belongs to that project's session.
    val shownId = projectId
    if (shownId != null && controlId.projectId != shownId) {
      // Its first text may have come before the editor did: take that back.
      foreignDocuments += documentId
      earlyPatches.remove(documentId)
      documentTexts.remove(documentId)
      val path = pathOf(documentId)
      mutableState.update { state ->
        state.copy(editors = state.editors.filterNot { it.path == path })
      }
      return
    }
    log("Text control for document $documentId: kind ${controlId.kind}")
    val editor = ShownEditor(documentId, controlId)
    if (controlId.kind == TextControlLocation.Diff || controlId.kind == TextControlLocation.Preview)
      sideArrived(controlLifetime, documentId, controlId, control)
    control.tabSize.advise(controlLifetime) { size ->
      if (size > 0 && tabSizes.put(documentId, size) != size) publishMarkupLater(documentId)
    }
    when (controlId.kind) {
      TextControlLocation.Console -> registerConsole(documentId, controlId)
      // JetBrains Client opens an editor tab only for an EditorTab control (a file, e.g.
      // Main.java). Others get no tab: the Commit window's message box comes as Unknown, with
      // an in-memory document (RdFileIdInMem), seen 2026-12-01.
      TextControlLocation.EditorTab -> editorTabAdded(controlLifetime, documentId, controlId)
      TextControlLocation.Preview -> {
        previewArrived(controlLifetime, documentId, controlId, control)
        return
      }
      else ->
        if (!untabbedControlAdded(controlLifetime, documentId, document, controlId, control)) return
    }
    if (controlId.kind == TextControlLocation.EditorTab) {
      parameterInfo.attach(controlLifetime, { pathOf(documentId) }, control)
      tabControls[editor] = control
      svgTextArrived(pathOf(documentId))
      controlLifetime.onTermination { tabControls.remove(editor, control) }
      attachTextAnnotations(controlLifetime, documentId, control)
    }
    if (controlId.kind == TextControlLocation.EditorTab || documentId in consoles) {
      // Only a change is sent, not the value from the file masks (docs/plans/soft-wraps.md).
      control.editorSettings.properties.view(controlLifetime) { _, name, value ->
        if (name == "myUseSoftWraps") {
          softWrapChoices[editor] = value.toBoolean()
          publishDocument(documentId)
        }
      }
    }
    val markupExtension =
      control.extensions.filterIsInstance<MarkupTextControlExtension>().firstOrNull()
        ?: return log("Editor has no markup extension; no highlighting")
    // The client creates the editor's markup model; the backend then fills it with syntax
    // highlighters.
    val markup = MarkupExtensions.editorMarkup()
    markupExtension.markup.set(markup)
    attachMarkup(controlLifetime, documentId, markup, editor.source, editor)
    consoles.kernelEditorId(documentId)?.let { id ->
      consoleLinks[id] = markup.extensions.filterIsInstance<HyperlinkNavigateModel>().single()
    }
    // The backend runs code analysis (unused, method declarations, fields, errors) only for
    // visible
    // editors, and for their visible range. ponytail: reports the whole document as visible.
    whenBackendReady(controlLifetime, control) {
      control.visibleChangedFromFrontend.fire(true)
      control.focusChangedFromFrontend.fire(true)
    }
    control.visibleRange.set(
      VisibleRange(0, documentTexts[documentId]?.length ?: Int.MAX_VALUE, emptyList()),
    )
  }

  private fun editorTabAdded(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    controlId: TextControlId,
  ) {
    // A diff control may have come first, for a file that wasn't open (Compare with Same
    // Repository Version on a closed file), and marked the document tabless. Now the file
    // is opened in a tab, so undo those marks before the tab gets its edit session.
    val diffCameFirst = untabbedDocuments.remove(documentId)
    // A side goes on beside the tab, with its focus.
    embeddedKeys.remove(documentId)?.let { key ->
      if (key in sideClaims[documentId].orEmpty()) return@let
      if (focusedEmbedded == key) focusedEmbedded = null
      mutableState.update { it.copy(embeddedEditors = it.embeddedEditors - key) }
    }
    // The Find window or a diff may still show the file when its tab closes. Registered
    // before the
    // tab's edit session, so it runs after that one is gone.
    controlLifetime.onTermination { claimForSide(documentId) }
    createEditSession(controlLifetime, documentId, controlId)
    // The backend sends a document's full text once, when the document opens. If the diff
    // opened it first and that text came before Ideate kept it, the tab's session has no
    // text and version and can't edit: ask the backend for this one editor's state, once,
    // as recoverEditors does for all of them.
    if (diffCameFirst) {
      log("Editor tab for $documentId after a diff: taking its state from the backend")
      takeStateIfMissed(controlLifetime, documentId)
    }
    // A Unified diff has no control for the file itself, and the backend sends no text either.
    markupTimer.schedule(
      {
        onRd {
          if (controlLifetime.isAlive) takeStateIfMissed(controlLifetime, documentId, isTab = true)
        }
      },
      TEXT_WAIT_MS,
      TimeUnit.MILLISECONDS,
    )
  }

  /** An editor without a tab, e.g. a diff side; false when its diff viewer takes care of it. */
  private fun untabbedControlAdded(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    document: PatchEngineDocumentModel,
    controlId: TextControlId,
    control: TextControlModel,
  ): Boolean {
    // A file with an editor tab (e.g. Main.java under Compare with Same Repository
    // Version) gets a second control from the diff viewer. JetBrains Client never lets a
    // diff side replace a file's tab, so this control gets no edit session and no
    // visible range, only its own markup for the change marks (attachDiffMarkup) from a
    // pane Ideate doesn't show. The diff viewer
    // (row 69, docs/plans/diff-viewer.md) will give such a control its own pane.
    if (document.textControls.keys.any { it.kind == TextControlLocation.EditorTab }) {
      log(
        "Text control ${controlId.kind} for document $documentId left alone: " +
          "the file has an editor tab",
      )
      // editSessions is keyed by document, so the diff pane shows the tab's own text.
      if (controlId.kind == TextControlLocation.Diff) {
        val key = embeddedEditorKey(controlId)
        attachDiffMarkup(controlLifetime, documentId, control, key)
        diffPairing.controlArrived(key) {
          addSideClaim(controlLifetime, documentId, controlId, key)
          publishDocument(documentId)
        }
        controlLifetime.onTermination { diffPairing.controlGone(key) }
      }
      return false
    }
    // A diff side of a file that isn't open (Compare on a closed file, Show Diff): no
    // tab and no edit session either. Its text keeps collecting in earlyPatches, so the
    // file's tab, if the user opens it later, starts from the backend's first full text.
    // A diff viewer that shows it gives it an edit session ([claimDiffControl]), which
    // takes the collected patches.
    if (controlId.kind == TextControlLocation.Diff) {
      untabbedDocuments += documentId
      log("Diff text control for document $documentId: waits for its diff viewer")
      val key = embeddedEditorKey(controlId)
      diffSideDocuments += documentId
      // Another diff may show the same file.
      controlLifetime.onTermination {
        if (documentId !in sideClaims) diffSideDocuments -= documentId
      }
      attachDiffMarkup(controlLifetime, documentId, control, key)
      diffPairing.controlArrived(key) {
        addSideClaim(controlLifetime, documentId, controlId, key)
        claimDiffControl(controlLifetime, documentId, controlId)
      }
      controlLifetime.onTermination { diffPairing.controlGone(key) }
      return false
    }
    untabbedDocuments += documentId
    // The commit message box: documentId RdDocumentIdWithFileId(RdFileIdInMem), controlId
    // KernelAwareTextControlId(kind Unknown). It gets an edit session but no tab.
    log("Untabbed text control: document $documentId, control $controlId")
    embeddedKeys[documentId] = embeddedEditorKey(controlId)
    createEditSession(controlLifetime, documentId, controlId)
    earlyPatches.remove(documentId)
    val path = pathOf(documentId)
    mutableState.update { state ->
      val editors = state.editors.filterNot { it.path == path }
      state.copy(
        editors = editors,
        selectedEditor = state.selectedEditor.takeIf { it != path } ?: editors.firstOrNull()?.path,
      )
    }
    return true
  }

  private fun documentRemoved(documentId: RdDocumentId) {
    editSessions.remove(documentId)
    foldEvents.keys.removeAll { it.documentId == documentId }
    foldStates.keys.removeAll { it.documentId == documentId }
    typedAt.remove(documentId)
    softWrapChoices.keys.removeAll { it.documentId == documentId }
    editorSwitches.keys.removeAll { it.documentId == documentId }
    editorFontSizes.keys.removeAll { it.documentId == documentId }
    restoredIn.keys.removeAll { it.documentId == documentId }
    scrollsRestored.keys.removeAll { it.documentId == documentId }
    caretsMadeVisible.keys.removeAll { it.documentId == documentId }
    loggedFolds.remove(documentId)
    loggedVcsMarkers.remove(documentId)
    foreignDocuments.remove(documentId)
    val hadTab = !untabbedDocuments.remove(documentId)
    (documentId as? RdDocumentIdWithFileId)?.let { closedFiles -= it.fileId }
    // The backend takes a document away whose file it doesn't find.
    previewTexts.remove(documentId)?.invoke(null)
    embeddedKeys.remove(documentId)?.let { key ->
      // The box ends while it has the focus (Commit hidden, a new commit panel): typing goes
      // back to the main editor at once instead of waiting for a focus event.
      if (focusedEmbedded == key) focusedEmbedded = null
      mutableState.update { it.copy(embeddedEditors = it.embeddedEditors - key) }
    }
    earlyPatches.remove(documentId)
    documentTexts.remove(documentId)
    consoles.kernelEditorId(documentId)?.let { id ->
      consoles.remove(documentId)
      consoleLinks.remove(id)
      mutableState.update { it.copy(consoles = it.consoles - id) }
    }
    documentHighlights.remove(documentId)
    indentGuides.remove(documentId)
    tabSizes.remove(documentId)
    daemonStates.remove(documentId)
    daemonModels.remove(documentId)
    val path = pathOf(documentId)
    // A tab of the same file that waits for its own document stays.
    if (hadTab)
      dropTab { state ->
        // The project or the connection closing takes every tab away: the selected one is kept.
        if (shownSolutionLifetime?.isAlive == true) state.withoutEditor(path)
        else state.copy(editors = state.editors.filterNot { it.path == path })
      }
  }

  /**
   * The backend took a tab away, e.g. its file was deleted: the tab now in front becomes the
   * selected one on both sides, as after [closeNow].
   */
  private fun dropTab(without: (SessionState) -> SessionState) {
    val before = mutableState.value.selectedEditor
    val next = mutableState.updateAndGet(without).selectedEditor
    if (next == before || shownSolutionLifetime?.isAlive != true) return
    // The next selection must not name the closed editor as the old one.
    if (selectedEditorId?.compositeId !in liveComposites) selectedEditorId = null
    if (next != null) return showEditor(next)
    recentFiles?.nothingShown()
    followGitWidget(null)
    refreshBreadcrumbsSoon()
  }

  /** Shows the project [newSolution]: everything of the session that hangs off it. */
  private fun bindSolution(
    protocol: IProtocol,
    rdScheduler: IScheduler,
    rpc: FleetRpc,
    solutionLifetime: Lifetime,
    newSolution: Solution,
    description: RdCodeWithMeProject?,
    hostPath: String?,
  ) {
    log("Project ${newSolution.projectId.value} ($hostPath) added")
    projectId = newSolution.projectId
    solution = newSolution
    remoteSettings = luxProtocol?.let { protocol ->
      RemoteSettings(protocol, newSolution.projectId, ::log)
    }
    shownSolutionLifetime = solutionLifetime
    // Before the project is ready there: its settings come then.
    bindGitSettings(solutionLifetime, protocol.settingsModel, newSolution.projectId)
    bindProjectViewSettings(solutionLifetime, protocol.settingsModel, newSolution.projectId)
    bindEditorTabsOptions(solutionLifetime, protocol.settingsModel, newSolution.projectId)
    updateProject { it.copy(shownProject = hostPath) }
    updateProject { it.copy(welcomeProject = isWelcomeProject(newSolution)) }
    kernelProjectId = description?.kernelProjectId
    // JetBrains Client sends its frame's place on screen and size as soon as the project's frame
    // is there. Ideate's window has no place the backend could use, so (0, 0).
    // Deviation D1 (docs/deviations.md): no frameSize; the backend keeps pixel widths on a
    // resize, so saved tool window widths shrink on every restart (row 72).
    newSolution.ideFrameSynchronizerModel.frameLocation.set(LxPoint(0.0, 0.0))
    // The screen tells the focus on its first frame, before the project's model is here.
    if (frameFocused) sendFrameFocus(true)
    sendUserFocus()
    // Its Project tree names it (the root row): IdeaHome, then smoke after This Window.
    updateProject { it.copy(projectName = null) }
    solutionLifetime.onTermination {
      // Not when another project has taken over already (the welcome project's hand-over).
      if (solution === newSolution) {
        // While the project is known: its text goes to the recent expressions.
        evaluateDialog.close()
        projectId = null
        solution = null
        remoteSettings = null
        shownSolutionLifetime = null
        kernelProjectId = null
        // `BreakpointsDialogFactory.projectClosingBeforeSave` closes the dialog too.
        mutableState.update {
          it.copy(
            project = it.project.copy(welcomeProject = false),
            breakpoints =
              it.breakpoints.copy(
                breakpointsDialog = it.breakpoints.breakpointsDialog.copy(open = false),
              ),
          )
        }
        // The tree's rows went with the project. A project opened again gets new rows, whose
        // ids can repeat the old ones: with the old sets kept, `expand` was never sent for them.
        pane = null
        loadedChildren.clear()
        removedRows.clear()
        mutableState.update { it.copy(tree = ProjectTree()) }
        if (sharedConnection != null) projectClosed = true
        // The shown project was closed: show another one still open, if any.
        val remaining =
          projectAfterShownClosed(
            connection.lifetime.isAlive && lifetime.isAlive,
            openSolutions.keys,
            hostPath,
          )
        if (remaining != null) {
          log("Shown project closed; switching to $remaining")
          onProjectSwitch(remaining)
        }
      }
    }
    newSolution.solutionLifecycle.readyForExtsRegistration.set(true)
    // Fleet RPC names projects by the kernel id, e.g. "m3nniruk9k7j4qsibjui", not by the rd
    // project id.
    val kernelProjectId = description?.kernelProjectId
    if (kernelProjectId == null) {
      log("Project has no kernel id; no completion")
      connection.backendMachine.unavailable("the project has no kernel id")
    } else {
      completion =
        Completion(
          rpc,
          { handler -> connection.completionResponses(solutionLifetime, handler) },
          connection.completionCommands,
          kernelProjectId,
          editSessionFor = ::completionEditor,
          publish = ::showLookup,
          log = ::log,
          whenIconReady = { id, use ->
            backendPopups?.whenIconReady(id) { icon -> iconPaths(icon).firstOrNull()?.let(use) }
          },
        )
      solutionLifetime.onTermination { completion = null }
      problemQuickFixes = ProblemQuickFixes(rpc, kernelProjectId, ::log)
      solutionLifetime.onTermination { problemQuickFixes = null }
      ProjectErrors(
          rpc,
          kernelProjectId,
          { problems -> updateProblems { it.copy(projectErrors = problems) } },
          ::log,
        )
        .start()
      // Search Everywhere: JetBrains' Fleet RPC client and Rhizome database next to FleetRpc.
      val kernel =
        startKernel(
          protocol.fleetRpcModel,
          solutionLifetime,
          rdScheduler,
          kernelProjectId,
          dataContextBlob(protocol, newSolution.projectId),
          ::log,
        )
      findKernel = kernel
      connection.backendMachine.deploy(kernel)
      startBreakpoints(kernel)
      startDebugSessions(kernel, newSolution.projectId.value, solutionLifetime)
      followDebugConsoles(newSolution, solutionLifetime)
      if (connection.remoteTopicsOwner == null) takeRemoteTopics(kernel, solutionLifetime)
      findProjectPath = hostPath
      solutionLifetime.onTermination { findKernel = null }
      recentFiles =
        RecentFiles(
          send = { kernel.updateRecentFiles(it) },
          publish = { lists -> mutableState.update { it.copy(recentFiles = lists) } },
        )
      for (kind in RecentFileKind.entries) {
        kernel.recentFileEvents(kind.name) { event ->
          onRd { if (findKernel === kernel) recentFiles?.onEvent(kind, event) }
        }
      }
      solutionLifetime.onTermination { recentFiles = null }
      startGitBranches(kernel, solutionLifetime)
      buildTrees =
        BuildTrees(
          kernel,
          publish = { uid, tree ->
            updateToolWindows { it.copy(buildTrees = it.buildTrees + (uid to tree)) }
          },
        )
      solutionLifetime.onTermination { buildTrees = null }
      changesView =
        ChangesViewClient(
          kernel,
          publish = { view -> mutableState.update { it.copy(changesView = view) } },
          ::log,
          selectionChanged = {
            refreshChangesToolbar()
            if (focusedPane == FocusedPane.TOOL_WINDOW) refreshMainMenu()
          },
          later = { delayMillis, action ->
            markupTimer.schedule(action, delayMillis, TimeUnit.MILLISECONDS)
          },
        )
      solutionLifetime.onTermination { changesView = null }
      searchEverywhere =
        SearchEverywhere(
          kernel,
          ::log,
          object : ActionSearchBackend {
            override fun search(
              pattern: String,
              includeDisabled: Boolean,
              withOptions: Boolean,
              isCurrent: () -> Boolean,
              answer: (ActionResults) -> Unit,
            ) = searchActions(pattern, includeDisabled, withOptions, isCurrent, answer)

            // To the screen: Ideate's own handler for the id first, as a shortcut
            // (KeymapDispatcher.run); runFoundAction when none takes it.
            override fun run(actionId: String) = mutableState.update {
              it.copy(chosenAction = actionId)
            }

            override fun assignShortcut(actionId: String) =
              this@ClientSession.assignShortcut(actionId)

            override fun openSettings(pageId: String, filter: String) =
              openSettingsWindow(SettingsOpen(pageId, filter))
          },
        ) { change ->
          mutableState.update { it.copy(search = change(it.search)) }
        }
      mutableState.update { it.copy(searchAvailable = true) }
      solutionLifetime.onTermination {
        searchEverywhere = null
        closeFileStructure()
        closeQuickDocumentation()
        closeDocumentationWindow()
        mutableState.update { it.copy(search = null, searchAvailable = false) }
      }
    }
    followTabColors(newSolution.editorTabsModel, solutionLifetime)
    // Creates the diff viewers' extension, which registers its serializers
    // (intellij.platform.vcs.protocol.split.generated.jar) before a composite whose editor is a
    // DiffBeFileEditorModel arrives; without them that composite's model can't be read.
    newSolution.diffViewersModel
    // The same for the diff tab's BeControls (BeSideBySideDiffViewer, BeDiffSplitter, …):
    // VcsModel
    // registers their serializers. Without it they arrive as BeControl_Unknown (seen live).
    newSolution.vcsModel
    // And the branches popup's contexts ([GitMenus]).
    newSolution.gitModel
    // The backend lists each open file's editor here; the client marks the one it shows as
    // visible.
    newSolution.fileEditorsModel.backendDeferredComposites.view(solutionLifetime) {
      compositeLifetime,
      compositeId,
      deferred ->
      closedFiles -= compositeId.fileId
      // The backend asks to show a file it opened for navigation (Go to Declaration into
      // another file): `selectAsCurrent` true. Files Ideate opens itself come with false.
      followOpenRequest(compositeId, deferred.openRequest)
      log(
        "Deferred composite $compositeId: initialization required " +
          "${deferred.isInitializationRequired}",
      )
      // What these two do at the composite's end runs after what [recordComposite] adds, so the
      // file's other composite is known then.
      editorStrips.follow(compositeId, compositeLifetime)
      compositeLifetime.onTermination {
        if (solutionLifetime.isAlive) {
          compositeClosed(compositeId)
          selectOtherComposite(compositeId)
        }
      }
      // The backend can make a second composite for a file it already has one for (row 112:
      // composite 24 at connect, then 29 when the file was opened again after a diff). Its text
      // control comes before the composite's model, so record the newest composite now: the edit
      // session built for that control must name it, or its file editor id is refused.
      newestComposites.recordComposite(
        compositeId.fileId,
        compositeId,
        compositeLifetime,
        liveComposites,
      )
      (compositeId.fileId as? RdFileIdNew)
        ?.let { documentPaths[it.backendId] }
        ?.let { path ->
          compositeIds.recordComposite(path, compositeId, compositeLifetime, liveComposites)
        }
      deferred.model.advise(compositeLifetime) { composite ->
        log(
          "Composite $compositeId model: editors " +
            composite.editors.map {
              "${it.id.providerId}#${it.id.index} ${it.model::class.simpleName}"
            },
        )
        val diffEditor = composite.editors.firstOrNull { it.model is DiffBeFileEditorModel }
        if (diffEditor != null)
          openDiff(compositeLifetime, compositeId, deferred, composite, diffEditor)
        // The same for an editor that is already open, e.g. the changes list's one diff preview
        // (`EditorTabDiffPreview.previewFile`) when another change is double-clicked.
        composite.openWithFocus.advise(compositeLifetime) { request ->
          followOpenRequest(compositeId, request)
        }
        if (diffEditor != null) return@advise
        // A file the backend opened itself (e.g. from the Packages pane): ask the VFS for its
        // path.
        (composite.fileId as? RdFileIdNew)?.let { fileId ->
          val known = documentPaths[fileId.backendId]
          if (known != null) {
            compositeIds.recordComposite(known, compositeId, compositeLifetime, liveComposites)
            fetchTabIcon(compositeLifetime, fileId, known)
            openPicture(compositeLifetime, composite, known)
          } else {
            unnamedComposites[fileId.backendId] = compositeId
            val unnamed = "document-${fileId.backendId}"
            insertAfterSelected(unnamed)
            vfs
              ?.findFile
              ?.start(compositeLifetime, RdFindFileParams(fileId, null, false, false))
              ?.result
              ?.advise(compositeLifetime) { found ->
                found.unwrap()?.properties?.let { properties ->
                  val path = properties.path
                  vfsUrl(properties.protocol, path)?.let { tabUrls[path] = it }
                  nameDocument(fileId.backendId, path)
                  fetchTabIcon(compositeLifetime, fileId, path)
                  openPicture(compositeLifetime, composite, path)
                }
              }
          }
        }
        // The backend's id for the text editor; its index is not always the composite's
        // (row 101: Main.java's select with index 1 was refused for minutes, so Structure
        // stayed on "Loading…").
        val guessed = EditorIdentity.textEditorId(compositeId)
        val textEditor =
          composite.editors.firstOrNull {
            it.id.providerId == EditorIdentity.TEXT_EDITOR_PROVIDER
          }
        // An SVG's text belongs to its picture editor, e.g. `images#5`: with the guess the
        // backend refuses every editor action, e.g. Backspace.
        val pictureEditor = composite.editors.firstOrNull { it.id.providerId == "images" }
        val painted = if (pictureEditor == null) paintedEditorOf(composite) else null
        val editorId = textEditor?.id ?: pictureEditor?.id ?: painted?.first
        // Neither in the model: nothing better than the guess, so sessions held for it go on.
        if (editorId == null) editSessions.values.forEach { it.fileEditorArrived(guessed) }
        textEditor?.model?.topBottomComponentsUpdates?.advise(compositeLifetime) {
          editorStrips.update(compositeId, compositeLifetime, it)
        }
        editorId?.let { real ->
          if (real != guessed)
            log("Composite $compositeId: text editor index ${real.index}, not ${guessed.index}")
          textEditorIds[compositeId] = real
          compositeLifetime.onTermination { textEditorIds.remove(compositeId) }
          if (selectedEditorId == guessed) selectedEditorId = real
          editSessions.values.forEach { it.fileEditorArrived(real) }
        }
        painted?.let { (id, view) -> openPainted(compositeLifetime, composite, id, view) }
        selectOtherComposite(selectedEditorId?.compositeId)
        val selected = selectedEditorId?.takeIf { it.compositeId == compositeId }
        composite.visible.set(selected != null || compositeId in visibleComposites())
        // The selection sent when the file opened can come before the backend made this editor,
        // and is then
        // refused ("Attempt to select already gone editor", ~0.2 s early on the Mac backend); the
        // backend then
        // has no selected editor, which the Structure tool window needs. Now the editor exists:
        // send it again. The run widget's "Current File" comes from the backend's selected files
        // (IntelliJ's `ExecutorAction.getRunCurrentFileActionStatus` reads
        // `FileEditorManager.getSelectedFiles()`), so it is asked again now; its earlier answer
        // said "the editor is not in focus".
        if (selected != null) {
          newSolution.fileEditorsModel.selectionChanged.fire(
            FileEditorManagerEventModel(OriginKind.Frontend, null, selected),
          )
          runToolbar?.refresh()
        }
      }
    }
    newSolution.fileEditorsModel.selectionChanged.advise(solutionLifetime) { event ->
      if (event.origin == OriginKind.Backend) followBackendSelection(event.newEditorId)
    }
    createProjectView(solutionLifetime, newSolution)
    projectViews.bind(solutionLifetime, newSolution.projectViewModel)
    newSolution.remoteFileDownloadModel.chooseTargetDirectoryAndDownloadFile.advise(
      solutionLifetime,
    ) { files ->
      if (DownloadFolders.unfinished != null)
        mutableState.update { it.copy(filesToDownload = files) }
    }
    toolWindows.bind(solutionLifetime, newSolution)
    backendViews.bind(solutionLifetime, newSolution)
    statusWidgets.bind(solutionLifetime, newSolution)
    runToolbar =
      RunToolbar(
          protocol.asyncActionsModel,
          connection.backendActionIds::registerActions,
          { icon -> iconPaths(icon).firstOrNull() },
          ::actionContext,
          { buttons -> mutableState.update { it.copy(runButtons = buttons) } },
          { selector -> mutableState.update { it.copy(runSelector = selector) } },
          ::log,
          { delayMillis, action ->
            markupTimer.schedule({ onRd(action) }, delayMillis, TimeUnit.MILLISECONDS)
          },
        )
        .also { it.bind(solutionLifetime, newSolution.codeWithMeRunConfigurationsModel) }
    // The main menu follows the run state (Build, Run), as the run widget does.
    newSolution.codeWithMeRunConfigurationsModel.executingConfigurations.advise(
      solutionLifetime,
    ) {
      refreshMainMenu()
    }
    // The project is there: the first main menu.
    refreshMainMenu()
    projectWidget =
      ProjectWidget(
          protocol.asyncActionsModel,
          newSolution.projectId,
          connection.nextFactoryId(),
          ::log,
          { icon -> iconPaths(icon).firstOrNull() },
          { id, use -> backendPopups?.whenIconReady(id, use) },
          { look -> updateProject { it.copy(projectWidget = look) } },
        )
        .also {
          it.bind(solutionLifetime)
        }
    solutionLifetime.onTermination { projectWidget = null }
    ConnectionWidget(
        link.remoteId ?: link.host,
        { icon -> iconPaths(icon).firstOrNull() },
        { look -> mutableState.update { it.copy(connectionWidget = look) } },
        { mutableConnectionDetails.value = it },
        connection.backendActionIds::registerActions,
      )
      .bind(solutionLifetime, newSolution.gatewayCustomizationModel)
    breadcrumbs.bind(solutionLifetime, newSolution.navigationBarModel, ::refreshBreadcrumbs)
    // FrontendExternalSystemNotificationAwareHost: the Load Maven/Gradle Changes box.
    newSolution.codeWithMeExternalSystemNotificationModel.isNotificationVisible.advise(
      solutionLifetime,
    ) { visible ->
      projectRefreshVisible = visible
      refreshFloatingToolbars()
    }
    solutionLifetime.onTermination {
      projectRefreshVisible = false
      mutableState.update { it.copy(floatingToolbars = emptyList()) }
    }
    bindStructure(solutionLifetime, newSolution)
    bindUsages(solutionLifetime, newSolution)
    bindTerminals(solutionLifetime, newSolution, rdScheduler)
    newSolution.isLoaded.advise(solutionLifetime) { loaded ->
      if (!loaded) return@advise
      reopenEditors()
      if (initialFile != null) openFile(initialFile)
      solutionLoaded = true
      markLoaded()
    }
  }

  private fun bindTerminals(
    solutionLifetime: Lifetime,
    newSolution: Solution,
    rdScheduler: IScheduler,
  ) {
    val terminals =
      TerminalSessions(
        rdScheduler,
        ::editTerminals,
        ::log,
        terminalSize,
        linksSession = { input, clicks, hovers, onOutput, onSession ->
          findKernel?.terminalHyperlinks(input, clicks, hovers, onOutput, onSession)
        },
        ijentMachine = { connection.backendMachine.outcome },
        tabsStorage = terminalTabsStorage(newSolution.projectId.value) { rdMachineId },
        rdMachineId = { rdMachineId },
        editorTabsChanged = { onRd { saveEditorsSoon() } },
        startupBackend =
          TerminalStartupBackend(
            projectOptions = { findKernel?.let { runBlocking { it.terminalProjectOptions() } } },
            customizeExecOptions = { request ->
              findKernel?.let { runBlocking { it.customizeTerminalExecOptions(request) } }
            },
            projectBasePath = {
              ((newSolution.solutionOpenStrategy as? RdOpenSolution)?.description
                  as? RdCodeWithMeProject)
                ?.hostProjectBasePath
            },
          ),
      )
    terminals.bind(solutionLifetime, newSolution)
    terminalSessions = terminals
    findKernel?.terminalPortEvents(terminals.ports::onEvent)
    mutableState.update { it.copy(terminalsReady = true) }
    solutionLifetime.onTermination {
      if (terminalSessions === terminals) {
        terminalSessions = null
        mutableState.update { it.copy(terminalsReady = false) }
      }
    }
  }

  /**
   * A toolbar's items asked for again a moment after one ran, so a toggle or an enabled state the
   * action changed shows (e.g. Gradle's offline mode).
   */
  private fun refreshToolbarSoon(windowId: String) {
    markupTimer.schedule(
      { onRd { backendViews.refreshToolbar(windowId) } },
      TOOLBAR_REFRESH_MILLIS,
      TimeUnit.MILLISECONDS,
    )
  }

  private fun refreshHeaderSoon(windowId: String) {
    markupTimer.schedule(
      { onRd { backendViews.refreshHeader(windowId) } },
      TOOLBAR_REFRESH_MILLIS,
      TimeUnit.MILLISECONDS,
    )
  }

  /** Whether the Structure tool window is showing; the backend builds the tree only while it is. */
  private var structureVisible = false

  /** When Structure last became visible (System.nanoTime), until its tree arrives. */
  private var structureShownAt: Long? = null

  /**
   * The Physical structure model of [physicalStructurePath] (`StructureTreeApi`, model id
   * [physicalStructureId]), open while Structure shows that file, and its latest tree.
   */
  private var physicalStructureJob: Job? = null
  private var physicalStructurePath: String? = null
  private var physicalStructureId = 0

  /**
   * The ids of [physicalStructureId] and [fileStructureId] share one count, as both name models.
   */
  private var structureModelCount = 0

  /** The open File Structure popup's model, its id at the backend and its flow. */
  private var fileStructure: FileStructureModel? = null
  private var fileStructureId = 0
  private var fileStructureJob: Job? = null
  private var physicalStructure: StructureTree? = null

  fun setStructureVisible(visible: Boolean) = onRd {
    if (visible && !structureVisible) structureShownAt = System.nanoTime()
    structureVisible = visible
    if (!visible) closePhysicalStructure()
    val current = solution ?: return@onRd
    current.codeStructureTreeModel.toolWindowVisible.set(visible)
  }

  /** The Show Usages session the popup shows, by its key in `FindUsagesModel.sessions`. */
  private var usagesSession: Pair<Int, RdShowUsagesSession>? = null

  /**
   * IntelliJ's Show Usages (docs/feature-parity-plan.md, section 2): ⌘B on a declaration makes the
   * backend add an `RdShowUsagesSession` and stream its usages into it. As JetBrains Client does,
   * nothing shows when the backend handled it itself, a single usage is gone to at once, and the
   * popup lists the rest; closing it removes the session.
   */
  private fun bindUsages(solutionLifetime: Lifetime, solution: Solution) {
    solution.findUsagesHost.sessions.view(solutionLifetime) { sessionLifetime, id, session ->
      if (session !is RdShowUsagesSession) return@view
      val path = mutableState.value.selectedEditor ?: return@view
      val title = plainText(session.title)
      val rows = mutableListOf<UsageRow>()
      var complete = false
      fun refresh() {
        if (session.handledOnBackend.hasTrueValue) return
        if (complete && rows.size == 1 && session.navigateToSingleUsageImmediately) {
          goToUsage(id, session, rows.single().index)
          return
        }
        // Wait for a second row or the end, so a single usage doesn't flash a popup first.
        if (!complete && rows.size < 2) return
        usagesSession = id to session
        mutableState.update {
          it.copy(
            usages =
              UsagesPopup(
                path,
                title,
                session.scopeName.orEmpty(),
                rows.toList(),
                complete,
                it.usages?.selected ?: 0,
                (session.popupWindowContext as? RdScreenPositionPopupWindowContext)?.let { at ->
                  IntOffset(at.x, at.y)
                },
              ),
          )
        }
      }
      log("Usages of $title in ${session.scopeName}")
      session.usages.items.adviseAddRemove(sessionLifetime) { kind, _, batch ->
        if (kind == AddRemove.Add) {
          rows += batch.map(::usageRow)
          refresh()
        }
      }
      session.isSearchComplete.advise(sessionLifetime) {
        complete = it
        if (it) log("${rows.size} usages of $title")
        refresh()
      }
      sessionLifetime.onTermination {
        if (usagesSession?.first == id) {
          usagesSession = null
          mutableState.update { it.copy(usages = null) }
        }
      }
    }
  }

  /** Up, Down, Enter and Escape while the usages popup is open. */
  fun usagesKey(key: LookupKey) = onRd {
    val popup = mutableState.value.usages ?: return@onRd
    when (key) {
      LookupKey.UP,
      LookupKey.DOWN -> {
        if (popup.rows.isEmpty()) return@onRd
        val step = if (key == LookupKey.UP) -1 else 1
        val selected = (popup.selected + step).mod(popup.rows.size)
        mutableState.update { it.copy(usages = it.usages?.copy(selected = selected)) }
      }
      LookupKey.ACCEPT -> popup.rows.getOrNull(popup.selected)?.let { chooseUsageRow(it.index) }
      LookupKey.CANCEL -> closeUsages()
    }
  }

  /** Typing found the usage in this row of the popup. */
  fun selectUsage(row: Int) = onRd {
    mutableState.update { it.copy(usages = it.usages?.copy(selected = row)) }
  }

  /** A click on a usage row: go there, as the backend's navigation does. */
  fun chooseUsage(index: Int) = onRd { chooseUsageRow(index) }

  fun closeUsages() = onRd {
    val (id, _) = usagesSession ?: return@onRd
    solution?.findUsagesHost?.sessions?.remove(id)
  }

  private fun chooseUsageRow(index: Int) {
    val (id, session) = usagesSession ?: return
    goToUsage(id, session, index)
  }

  private fun goToUsage(id: Int, session: RdShowUsagesSession, index: Int) {
    log("Going to usage $index")
    mutableState.update { it.copy(usages = null) }
    // The session is removed once the backend answers: removing it first could drop the call.
    session.usages.navigateTo.start(lifetime, RdUsageNavigationData(index, true)).result.advise(
      lifetime,
    ) {
      solution?.findUsagesHost?.sessions?.remove(id)
    }
  }

  /**
   * The Structure tool window's model (docs/structure-protocol.md): the backend builds the tree for
   * the editor it sees as selected, sends it whole, and sends it again after every change to the
   * file.
   */
  private fun bindStructure(solutionLifetime: Lifetime, solution: Solution) {
    val model = solution.codeStructureTreeModel
    model.treeNodes.advise(solutionLifetime) { list ->
      val nodes =
        list.treeNodes
          .filterNot { it.isFromRelatedFile }
          .map { node ->
            StructureNode(
              node.id,
              node.shortName.ifBlank { node.name },
              node.icon?.let(::iconPaths).orEmpty(),
              node.offset.takeIf { node.navigable } ?: -1,
              node.children,
            )
          }
      val path = list.documentTimestamp?.documentId?.takeIf { nodes.isNotEmpty() }?.let(::pathOf)
      structureShownAt
        ?.takeIf { nodes.isNotEmpty() }
        ?.let { shownAt ->
          val waited = (System.nanoTime() - shownAt) / 1_000_000
          log("Structure tree: ${nodes.size} nodes for $path, $waited ms after showing")
          structureShownAt = null
        }
      mutableState.update { it.copy(structure = StructureTree(path, nodes)) }
      path?.let(::followPhysicalStructure)
      showStructureViews()
    }
    model.toolWindowVisible.set(structureVisible)
  }

  /**
   * Opens the Physical structure model for [path] unless it's open already, as
   * `StructureUiModelSession` does for a file (one model per file, closed when another opens).
   */
  private fun followPhysicalStructure(path: String) {
    if (path == physicalStructurePath) return
    closePhysicalStructure()
    val fileId = compositeIds[path]?.fileId as? RdFileIdNew ?: return
    val kernel = findKernel ?: return
    val id = ++structureModelCount
    physicalStructureId = id
    physicalStructurePath = path
    // createStructureViewModel's rootNodeShown; the nodes flow comes after the model.
    var rootShown = false
    physicalStructureJob =
      kernel.structureViewModel(
        id,
        virtualFileIdJson(fileId),
        onModel = { model ->
          if (model == null) log("Structure: no Physical model for $path")
          rootShown = StructureViews.rootNodeShown(model)
        },
        onNodes = { treeNodes ->
          val tree =
            StructureViews.physicalTree(path, treeNodes, rootShown) ?: return@structureViewModel
          onRd {
            if (id != physicalStructureId) return@onRd
            physicalStructure = tree
            showStructureViews()
          }
        },
      )
  }

  private fun closePhysicalStructure() {
    physicalStructureJob?.cancel()
    physicalStructureJob = null
    physicalStructurePath = null
    physicalStructure = null
    physicalStructureId = 0
    mutableState.update { it.copy(structurePhysical = null) }
  }

  /** The Physical tab when the rd tree is the file's other (Logical) view. */
  private fun showStructureViews() {
    val physical = physicalStructure
    mutableState.update {
      val other = physical?.takeIf { tree ->
        tree.path == it.structure.path && StructureViews.differ(it.structure, tree)
      }
      if (other == it.structurePhysical) it else it.copy(structurePhysical = other)
    }
  }

  /** A click on a Physical tab row: the backend's `navigateToElement` moves the caret there. */
  fun navigateToPhysicalElement(elementId: Int) = onRd {
    if (physicalStructureJob == null) return@onRd
    findKernel?.navigateToStructureElement(physicalStructureId, elementId)
  }

  /**
   * An `IconId` or `ShortcutId` as JetBrains Client reads it: `{"serializedValue": "<base64>"}`
   * holds the model in rd's polymorphic form. Null for a model this client doesn't know.
   */
  private inline fun <reified T : Any> readModel(id: JsonElement): T? {
    val protocol = luxProtocol ?: return null
    val blob = ((id as? JsonObject)?.get("serializedValue") as? JsonPrimitive)?.contentOrNull
    return runCatching {
      protocol.serializers.readPolymorphic<Any>(
        SerializationCtx(protocol.serializers, protocol.identity),
        UnsafeBuffer(Base64.getDecoder().decode(blob ?: return null)),
      ) as? T
    }
      .onFailure { log("Unreadable ${T::class.simpleName}: ${it.message}") }
      .getOrNull()
  }

  /**
   * Opens IntelliJ's File Structure popup for the selected file (`FileStructurePopup`), with a
   * model of its own at the backend as `StructureUiModelSession` makes one.
   */
  fun openFileStructure() = onRd {
    if (fileStructure != null) return@onRd
    val path = mutableState.value.selectedEditor ?: return@onRd
    val fileId = compositeIds[path]?.fileId as? RdFileIdNew ?: return@onRd
    val kernel = findKernel ?: return@onRd
    val id = ++structureModelCount
    fileStructureId = id
    val model =
      FileStructureModel(
        FileStructurePopupState.isNarrowDown,
        iconPaths = { json ->
          val icon = readModel<IconModel>(json)
          if (icon is DeferredIconModel)
            backendPopups?.whenIconReady(icon.id) { ready ->
              if (id == fileStructureId)
                changeFileStructure { it.setComputedIcon(icon.id, iconPaths(ready)) }
            }
          icon?.let(::iconPaths).orEmpty()
        },
        keyStroke = { readModel<KeyboardShortcutModel>(it)?.firstKeyStroke },
      ) { name, isEnabled, isAutoClicked ->
        kernel.setStructureActionState(id, name, isEnabled, isAutoClicked)
      }
    fileStructure = model
    fun update(change: (FileStructureModel) -> Unit) = onRd {
      if (id == fileStructureId) changeFileStructure(change)
    }
    changeFileStructure {}
    fileStructureJob =
      kernel.structureViewModel(
        id,
        virtualFileIdJson(fileId),
        onModel = { answer ->
          if (answer is JsonObject) update { it.setModel(answer) }
          else log("File Structure: no model for $path")
        },
        onNodes = { nodes -> update { it.setNodes(nodes) } },
        onDeferredNodes = { nodes -> update { it.setDeferredNodes(nodes) } },
      )
  }

  /** The popup's keys and clicks, e.g. `changeFileStructure { it.search("na") }`. */
  fun onFileStructure(change: (FileStructureModel) -> Unit) = onRd { changeFileStructure(change) }

  private fun changeFileStructure(change: (FileStructureModel) -> Unit) {
    val model = fileStructure ?: return
    change(model)
    mutableState.update { it.copy(fileStructure = model.state()) }
  }

  /** Enter or a click on a row: the backend moves the caret there and the popup closes. */
  fun navigateFromFileStructure(elementId: Int) = onRd {
    val id = fileStructureId
    findKernel?.navigateToStructureElement(id, elementId) {
      onRd { if (id == fileStructureId) closeFileStructure() }
    }
  }

  fun closeFileStructure() = onRd {
    fileStructureJob?.cancel()
    fileStructureJob = null
    fileStructure = null
    fileStructureId = 0
    mutableState.update { it.copy(fileStructure = null) }
  }

  private fun createProjectView(solutionLifetime: Lifetime, solution: Solution) {
    val projectView = solution.projectViewModel
    projectView.panes.view(solutionLifetime) { paneLifetime, _, candidate ->
      // "ProjectPane" is the Project view; others are Packages, Project Files, Scopes, ….
      if (candidate !is RdProjectViewAsyncPane || candidate.id != PROJECT_PANE) return@view
      pane = candidate
      updateProjectViews { it.copy(projectRowsDrag = candidate.dndEnabled) }
      followOpenedFileSoon()
      // Unless the backend's default pane (e.g. the welcome project's) is already showing.
      if ((projectView.currentPane.value as String?) == null)
        projectView.currentPane.set(PROJECT_PANE)
      candidate.selection.advise(paneLifetime) { followBackendRow() }
      candidate.items.view(paneLifetime) { itemLifetime, id, item ->
        val node = item.toNode(id)
        val name = node.fragments.firstOrNull()?.text.orEmpty()
        if (node.parentId == null) nameProject(node.fragments.firstOrNull()?.text)
        updateTree { it.copy(nodes = it.nodes + (id to node)) }
        val former = node.path?.let { removedRows.remove(it to name) }
        if (former != null) {
          val (formerId, since) = former
          val tree = mutableState.value.tree
          val moved = System.nanoTime() - since < ROW_MOVES_MS * 1_000_000
          if (tree.alsoSelected.isEmpty() || moved) updateTree { it.replaced(formerId, id) }
          if (moved && restoredRow == formerId to tree.selected && tree.alsoSelected.isEmpty())
            updateTree { it.select(id) }
          tellSelectedRow(tree.selected)
          if (formerId in tree.expanded && node.hasChildren) expand(id)
        }
        if (node.parentId in expandingAll && node.hasChildren) expandAll(id)
        if (node.path != null && node.path in expandedPaths && node.hasChildren) expand(id)
        val follows =
          ProjectBehavior.ALWAYS_SELECT_OPENED_FILE in
            mutableState.value.projectViews.projectBehavior
        if (node.path != null && node.path == selectedPath && !follows) {
          val before = mutableState.value.tree.selected
          updateTree { it.select(id) }
          tellSelectedRow(before)
        }
        if (id == candidate.selection.value) followBackendRow()
        if (node.parentId == null) selectFirstRowSoon()
        // IntelliJ opens with the project root expanded.
        if (
          node.parentId == null &&
            node.hasChildren &&
            node.isDirectory &&
            mutableState.value.tree.expanded.isEmpty()
        )
          expand(id)
        itemLifetime.onTermination {
          val tree = mutableState.value.tree
          val selected = id == tree.selected || id in tree.alsoSelected
          if (node.path != null && (selected || id in tree.expanded))
            removedRows[node.path to name] = id to System.nanoTime()
          loadedChildren -= id
          updateTree { it.copy(nodes = it.nodes - id) }
          if (id == tree.selected) goneRow = node
          if (selected) restoreSelectionSoon()
        }
      }
    }
  }

  /** As [updateTree]. */
  private fun updateToolWindows(change: (ToolWindowsState) -> ToolWindowsState) =
    mutableState.update {
      it.copy(toolWindowsState = change(it.toolWindowsState))
    }

  /** As [updateTree]. */
  private fun updateConnection(change: (ConnectionState) -> ConnectionState) = mutableState.update {
    it.copy(connectionState = change(it.connectionState))
  }

  /** As [updateTree]. */
  private fun updateProject(change: (ProjectState) -> ProjectState) = mutableState.update {
    it.copy(project = change(it.project))
  }

  /** As [updateTree]. */
  private fun updateProblems(change: (ProblemsState) -> ProblemsState) = mutableState.update {
    it.copy(problems = change(it.problems))
  }

  /** As [updateTree]. */
  private fun updateProjectViews(change: (ProjectViews) -> ProjectViews) = mutableState.update {
    it.copy(projectViews = change(it.projectViews))
  }

  /** As [updateTree]. */
  private fun updateBreakpoints(change: (BreakpointsState) -> BreakpointsState) =
    mutableState.update {
      it.copy(breakpoints = change(it.breakpoints))
    }

  /** As [updateTree]. */
  private fun updateDebug(change: (DebugState) -> DebugState) = mutableState.update {
    it.copy(debug = change(it.debug))
  }

  /** The project is called as its root, unless it has a name already. */
  private fun nameProject(name: String?) = updateProject {
    it.copy(projectName = it.projectName ?: name)
  }

  /**
   * A function of its own, as each copy of [SessionState] written out in a method takes over 200 of
   * the 255 registers a method may have on Android.
   */
  private fun updateTree(change: (ProjectTree) -> ProjectTree) = mutableState.update {
    it.copy(tree = change(it.tree))
  }

  /**
   * `ProjectViewImpl` selects the first row when the Project window is first shown
   * (`TreeUtil.promiseSelectFirst`). Without a row of ours an action is about the backend's own
   * selection, the project's folder, which the user doesn't see marked (issue 1137).
   *
   * Not at once: a row the backend has selected already goes first ([followBackendRow]), and both
   * its id and the row itself can arrive after the first row.
   */
  private fun selectFirstRow() {
    val tree = mutableState.value.tree
    if (tree.selectedRows.isNotEmpty()) return
    if (tree.selected != null) return restoreSelection()
    val first = tree.visibleRows().firstOrNull()?.first?.id ?: return
    updateTree { it.select(first) }
    tellSelectedRow(null)
  }

  private fun selectFirstRowSoon() {
    markupTimer.schedule({ onRd { selectFirstRow() } }, ROW_GONE_MS, TimeUnit.MILLISECONDS)
  }

  private fun restoreSelectionSoon() {
    markupTimer.schedule({ onRd { restoreSelection() } }, ROW_GONE_MS, TimeUnit.MILLISECONDS)
  }

  /**
   * `RestoreSelectionListener`: the selected rows went, e.g. by Delete. Not at once, because a row
   * that moves goes before it comes back.
   */
  private fun restoreSelection() {
    val before = mutableState.value.tree
    val gone = goneRow ?: return
    val restored = before.withSelectionRestored(gone)
    val selected = restored.selected
    if (restored === before || selected == null) return
    restoredRow = gone.id to selected
    mutableState.update { it.copy(tree = it.tree.withSelectionRestored(gone)) }
    tellSelectedRow(before.selected)
  }

  private fun expand(nodeId: Int) {
    val currentPane = pane ?: return
    mutableState.update { it.copy(tree = it.tree.copy(expanded = it.tree.expanded + nodeId)) }
    // The backend adds the children to `items` (with parentId = nodeId) before it answers.
    if (loadedChildren.add(nodeId)) currentPane.expand.start(lifetime, nodeId)
  }

  /**
   * The shown project's tool window layout from JetBrains Client's workspace file
   * ([JetBrainsWorkspace.readLayout]); null while no project is shown, when none was saved, or
   * without [savedEditors].
   */
  fun savedLayout(): SavedLayout? {
    val id = projectId?.value ?: return null
    return savedEditors?.readLayout(id)
  }

  /**
   * IntelliJ's "Remember size for each tool window"
   * ([JetBrainsWorkspace.rememberSizeForEachToolWindow]); false while no project is shown.
   */
  fun rememberSizeForEachToolWindow(): Boolean {
    val id = projectId?.value ?: return false
    return savedEditors?.rememberSizeForEachToolWindow(id) ?: false
  }

  /** The names under the tool windows' icons; none while no project is shown. */
  fun stripeNames(): StripeNames {
    val id = projectId?.value ?: return StripeNames()
    return savedEditors?.stripeNames(id) ?: StripeNames()
  }

  /** Keeps the choice for all projects; [stripeNames] gives it from then on. */
  fun saveStripeNames(names: StripeNames) {
    savedEditors?.saveStripeNames(names)
  }

  /**
   * IntelliJ's "Enable ligatures" ([JetBrainsWorkspace.ligatures]); off while no project is shown.
   */
  fun ligatures(): Ligatures {
    val id = projectId?.value ?: return Ligatures()
    return savedEditors?.ligatures(id) ?: Ligatures()
  }

  /**
   * The editor's font size and line spacing ([JetBrainsWorkspace.editorFont]); IntelliJ's defaults
   * while no project is shown.
   */
  fun editorFont(): EditorFont {
    val id = projectId?.value ?: return EditorFont()
    return savedEditors?.editorFont(id) ?: EditorFont()
  }

  /**
   * Keeps the size chosen for all editors; [editorFont] gives it from then on. Null removes it, so
   * that the size of the JetBrains folder, or IntelliJ's default, applies again.
   */
  fun saveEditorFontSize(size: Float?) {
    savedEditors?.saveEditorFontSize(size)
  }

  /**
   * The console's font size and line spacing ([JetBrainsWorkspace.consoleFont]); IntelliJ's
   * defaults while no project is shown.
   */
  fun consoleFont(): EditorFont {
    val id = projectId?.value ?: return EditorFont()
    return savedEditors?.consoleFont(id) ?: EditorFont()
  }

  /**
   * The line-number size delta ([JetBrainsWorkspace.lineNumberFontSizeDelta]); IntelliJ's default
   * while no project is shown.
   */
  fun lineNumberFontSizeDelta(): Int {
    val id = projectId?.value ?: return -1
    return savedEditors?.lineNumberFontSizeDelta(id) ?: -1
  }

  /**
   * The UI font size ([JetBrainsWorkspace.uiFontSize]); macOS's default 13 while no project is
   * shown.
   */
  fun uiFontSize(): Float {
    val id = projectId?.value ?: return 13f
    return savedEditors?.uiFontSize(id) ?: 13f
  }

  /**
   * The terminal's options ([JetBrainsWorkspace.terminalOptions]); IntelliJ's defaults while no
   * project is shown.
   */
  fun terminalOptions(): TerminalOptions {
    val id = projectId?.value ?: return TerminalOptions()
    return savedEditors?.terminalOptions(id) ?: TerminalOptions()
  }

  /**
   * The caret's blinking ([JetBrainsWorkspace.caretBlinking]); IntelliJ's defaults while no project
   * is shown.
   */
  fun caretBlinking(): CaretBlinking {
    val id = projectId?.value ?: return CaretBlinking()
    return savedEditors?.caretBlinking(id) ?: CaretBlinking()
  }

  /** Scroll to Results During Typing in the find bar; on while no project is shown. */
  fun scrollToResults(): Boolean {
    val id = projectId?.value ?: return true
    return savedEditors?.scrollToResults(id) != false
  }

  fun saveScrollToResults(scroll: Boolean) {
    savedEditors?.saveScrollToResults(scroll)
  }

  /** What editors show ([JetBrainsWorkspace.editorShown]); both shown while no project is shown. */
  fun editorShown(): EditorShown {
    val id = projectId?.value ?: return EditorShown()
    return savedEditors?.editorShown(id) ?: EditorShown()
  }

  /**
   * The terminal's font size and line spacing ([JetBrainsWorkspace.terminalFont]); IntelliJ's
   * defaults while no project is shown.
   */
  fun terminalFont(): EditorFont {
    val id = projectId?.value ?: return EditorFont(lineSpacing = 1f)
    return savedEditors?.terminalFont(id) ?: EditorFont(lineSpacing = 1f)
  }

  /** Writes [layout] for the shown project; nothing while no project is shown. */
  fun saveLayout(layout: SavedLayout) {
    val id = projectId?.value ?: return
    savedEditors?.saveLayout(id, layout)
  }

  /**
   * This project's tool window pane sizes as saved by name (`ui/PaneWeights.kt`), e.g. `{"left":
   * 0.28}`. Empty when none were saved, and when this session keeps nothing ([savedEditors] null:
   * snapshots and tests), which shows the defaults.
   */
  fun savedPanes(): Map<String, Float> = savedEditors?.readPanes().orEmpty()

  /** Keeps the pane sizes for this project's next connection; nothing without [savedEditors]. */
  fun savePanes(panes: Map<String, Float>) {
    savedEditors?.savePanes(panes)
  }

  /**
   * Reopens the editors open when this project was last left, in their tab order, and selects the
   * one that was selected, as JetBrains Client does on connecting (the tabs are in JetBrains
   * Client's own workspace file, see [JetBrainsWorkspace]). A file that is gone is skipped and
   * dropped from the saved tabs. A project with no tabs saved there yet gets the ones an older
   * version kept in JSON. [initialFile], when given, opens on top. The parts of a split are there
   * at once (`EditorsSplitters.UiBuilder.process`), each file's text comes to its place. So are the
   * windows with only editors (`DockManagerImpl.readState`).
   */
  private fun reopenEditors() {
    val id = projectId?.value ?: return
    val slot = savedEditors ?: return
    val splitSettings = slot.splitSettings(id)
    mutableState.update { it.copy(splitters = it.splitters.copy(settings = splitSettings)) }
    val alwaysShowsHeaderIcons = slot.alwaysShowsHeaderIcons(id)
    updateToolWindows { it.copy(alwaysShowsHeaderIcons = alwaysShowsHeaderIcons) }
    slot.readProblemsOptions(id)?.let { options ->
      updateProblems { it.copy(problemsOptions = options) }
    }
    slot.readStructureTab(id)?.let { tab -> mutableState.update { it.copy(structureTab = tab) } }
    var nextId = 0
    val savedDocks = slot.readDocks(id)
    val noTabs = SplitTree.Part(WorkspaceWindow(emptyList()))
    val limit = mutableState.value.splitters.options.limit
    val windows =
      (slot.readTabs(id) ?: noTabs.takeIf { savedDocks.isNotEmpty() })?.map {
        nextId++ to it.trimmed(limit)
      }
    val docks = savedDocks.map { dock -> dock.tabs.map { nextId++ to it.trimmed(limit) } }
    val parts = (listOfNotNull(windows) + docks).flatMap { it.parts() }
    // With no tab in the main window it is the first dock's, as the one with the focus.
    val current =
      windows?.parts()?.let { all ->
        val withTabs = parts.filter { it.second.tabs.isNotEmpty() }
        withTabs.firstOrNull { it.second.isCurrent } ?: withTabs.firstOrNull() ?: all[0]
      }
    // A file open in two parts: the current one's tab, the others get their editors later.
    val tabs = current?.let {
      (parts - it).fold(it.second.tabs) { all, (window, other) ->
        val known = all.map { tab -> tab.path }.toSet()
        for (tab in other.tabs) if (tab.path in known)
          windowCaretsToRestore[EditorTab(window, tab.path)] = tab
        all + other.tabs.filter { tab -> tab.path !in known }
      }
    }
    val older = if (tabs == null) slot.readSavedEditors(id) else null
    val terminals = tabs.orEmpty().filter { it.terminal != null }
    // [initialFile] keeps its saved place, caret and scroll; it is opened after this, on top.
    val saved = tabs?.map { it.path } ?: older?.files.orEmpty()
    val files = saved.filter { it != initialFile } - terminals.map { it.path }.toSet()
    val selected = current?.second?.tabs?.firstOrNull { it.current }?.path ?: older?.selected
    if (files.isNotEmpty()) log("Reopening ${files.size} editors: ${files.joinToString()}")
    reopening += files
    tabOrder += saved
    for ((stored, dock) in savedDocks zip docks) {
      val window = dock.parts()[0].first
      dockNames[window] = checkNotNull(stored.id)
      stored.place?.let { place -> dockPlaces[window] = { place } }
    }
    if (windows != null && saved.isNotEmpty())
      mutableState.update { state ->
        fun shown(tree: SplitTree<Pair<Int, WorkspaceWindow>>) = tree.map { (window, part) ->
          val shownTab = part.tabs.firstOrNull { it.current } ?: part.tabs.firstOrNull()
          val pinned = part.tabs.filter { it.pinned }.map { it.path }.toSet()
          val preview = part.tabs.firstOrNull { it.preview && !it.pinned }?.path
          EditorWindow(
            window,
            part.tabs.map { it.path },
            shownTab?.path,
            pinned = pinned,
            preview = preview?.takeIf { state.splitters.options.opensPreviews },
          )
        }
        val restored =
          EditorsSplitters.of(shown(windows), checkNotNull(current).first, docks.map(::shown))
            .copy(settings = splitSettings, options = state.splitters.options)
        state.copy(
          awaited = saved.toSet(),
          splitters = restored,
          previewLayouts =
            parts
              .flatMap { (window, part) ->
                part.tabs.mapNotNull { tab ->
                  tab.previewLayout?.let { EditorTab(window, tab.path) to it }
                }
              }
              .toMap(),
        )
      }
    for (tab in tabs.orEmpty()) tab.url?.let { tabUrls[tab.path] = it }
    for (tab in tabs.orEmpty()) {
      val caret = tab.caret
      // A caret already asked for, e.g. by a debugger's pause, stays.
      if (caret != null && tab.path in saved && tab.path !in caretsToRestore) {
        caretsToRestore[tab.path] = { text -> caret.offsetsIn(text) }
        tab.relativeCaretPosition?.let { scrollsToRestore[tab.path] = it }
      }
    }
    for ((path, offset) in older?.carets.orEmpty()) {
      if (path in saved) caretsToRestore[path] = { offset to offset }
    }
    for (tab in terminals) {
      val (title, terminal) = checkNotNull(tab.terminal)
      val terminalId = checkNotNull(terminalIdOf(tab.path))
      checkNotNull(terminalSessions).restoreInEditor(terminalId, title, terminal)
      if (tab.path == selected && initialFile == null) showEditor(tab.path)
    }
    mutableState.update { state ->
      state.copy(editors = state.editors.sortedBy { tabIndex(it.path) })
    }
    for (path in files) openFile(path, select = path == selected && initialFile == null)
  }

  /**
   * Keeps the open tabs and the selected one for the next connection: the tabs on screen in their
   * order, which include the ones the backend opened itself once [nameDocument] has named them.
   * Nothing before [reopenEditors] has read the saved ones, as `FileEditorManagerImpl` loads its
   * state before it ever writes it: Android's resumed connection still shows the saved screen's
   * editor while the project loads, its view reported the caret line, and the save that followed
   * wrote no tabs over the saved ones (issue 451).
   */
  private fun saveEditors() {
    val slot = savedEditors ?: return
    val id = projectId?.value ?: return
    if (!solutionLoaded || reopening.isNotEmpty()) return
    // The project closing ends its terminals; their tabs stay stored.
    if (shownSolutionLifetime?.isAlive != true) return
    val shown = mutableState.value.withoutTextDiffs()
    val state = shown.inMainWindow()
    val splitters = state.splitters
    val windows =
      splitters.root.map { windowId ->
        val window = splitters.window(windowId)
        val isCurrent = windowId == splitters.currentId
        val selected = if (isCurrent) state.selectedEditor else window.selected
        val paths = if (shown.splitters.hasOneWindow) tabOrder else window.paths
        WorkspaceWindow(tabsToSave(windowId, paths, selected), isCurrent)
      }
    slot.saveTabs(id, windows)
  }

  private fun tabsToSave(windowId: Int, paths: List<String>, selected: String?) =
    paths.mapNotNull { path ->
      val tab = EditorTab(windowId, path)
      val state = mutableState.value
      val terminal =
        terminalIdOf(path)?.let { terminalId ->
          val record = terminalSessions?.editorTabs()?.get(terminalId) ?: return@mapNotNull null
          val shown = state.terminals.firstOrNull { it.id == terminalId }
          WorkspaceTerminal(shown?.title ?: return@mapNotNull null, record)
        }
      if (terminal == null && path !in compositeIds) return@mapNotNull null
      WorkspaceTab(
        path,
        current = path == selected,
        pinned = path in state.splitters.windows[windowId]?.pinned.orEmpty(),
        preview = path == state.splitters.windows[windowId]?.preview,
        caret = caretOf(tab),
        relativeCaretPosition = caretsFromTop[tab],
        url = tabUrls[path],
        terminal = terminal,
        previewLayout = state.previewLayouts[tab],
      )
    }

  /**
   * Where each dock's window is now, asked when the session ends; after a restart where it was. The
   * screen that draws the window sets it.
   */
  val dockPlaces = ConcurrentHashMap<Int, () -> DockPlace>()

  /** The docks that came from the workspace file, by its names for them ([WorkspaceDock.id]). */
  private val dockNames = mutableMapOf<Int, String>()

  /**
   * Keeps the docks for the next start. Only when the session ends: as in JetBrains Client, an app
   * that was killed leaves the ones of its last clean end.
   */
  private fun saveDocks() {
    val places = mutableState.value.splitters.docked.keys.associateWith { dockPlaces[it]?.invoke() }
    scheduler?.queueUnlessStopped(::log) {
      val slot = savedEditors ?: return@queueUnlessStopped
      val id = projectId?.value ?: return@queueUnlessStopped
      if (!solutionLoaded || reopening.isNotEmpty()) return@queueUnlessStopped
      val splitters = mutableState.value.withoutTextDiffs().splitters
      slot.saveDocks(
        id,
        splitters.docked.map { (dock, tree) ->
          val tabs = tree.map { windowId ->
            val window = splitters.window(windowId)
            WorkspaceWindow(tabsToSave(windowId, window.paths, window.selected))
          }
          WorkspaceDock(dockNames[dock], tabs, places[dock])
        },
      )
    }
  }

  /**
   * [tab]'s caret and selection in its edit session, once the backend has sent it; null while it is
   * not known or not put back yet, which keeps the stored one.
   */
  private fun caretOf(tab: EditorTab): WorkspaceCaret? {
    val path = tab.path
    if (tab in windowCaretsToRestore) return null
    val session =
      editSessions.entries
        .firstOrNull { (documentId, _) -> pathOf(documentId) == path }
        ?.value
        ?.takeIf { it.isReady } ?: return null
    // ponytail: a tab counts as one column, IntelliJ counts it as several.
    fun caret() =
      WorkspaceCaret(
        positionOf(session.text, session.caret),
        positionOf(session.text, session.selectionStart),
        positionOf(session.text, session.selectionEnd),
      )
    val compositeId = windowComposites[tab]
    if (compositeId != null && compositeId != compositeIds[path])
      return session.inEditor(compositeId, ::caret)
    return if (path in caretsToRestore) null else caret()
  }

  /**
   * What [saveEditorsSoon] still waits with: the window closes or the app goes to the background.
   */
  fun saveEditorsNow() {
    scheduler?.queueUnlessStopped(::log) { if (saveScheduled) saveEditors() }
  }

  /**
   * Saves the editors a second after the last edit or caret move, so a caret that moved since the
   * last tab change is kept without a write per key stroke.
   */
  private fun saveEditorsSoon() {
    if (saveScheduled || savedEditors == null) return
    val rdScheduler = scheduler ?: return
    saveScheduled = true
    markupTimer.schedule(
      {
        rdScheduler.queueUnlessStopped(::log) {
          saveScheduled = false
          saveEditors()
        }
      },
      SAVE_DELAY_MS,
      TimeUnit.MILLISECONDS,
    )
  }

  /**
   * Puts [path]'s caret back where it was last time, once [session] has the document and the
   * editor's caret version: a move sent with the document alone was refused ("not matched expected
   * versions").
   */
  private fun restoreCaret(path: String, session: EditSession) {
    if (!session.isReady) return
    putWindowCarets(path, session)
    if (session.caretModelVersion < 0) return
    // Find in Files' preview has an editor of the file before the tab comes, with its own caret.
    if (session.hasTab && !isInOtherWindow(path, session)) putSavedCaret(path, session)
    whenEditable.remove(path)?.invoke(session)
  }

  /** The current window's own editor of [path] is on the way; [session] is in another window's. */
  private fun isInOtherWindow(path: String, session: EditSession): Boolean {
    val tab = EditorTab(mutableState.value.splitters.currentId, path)
    if (path !in splitRequests && tab !in windowComposites) return false
    return windowComposites.any { (other, compositeId) ->
      other.path == path && other != tab && compositeId == session.compositeId
    }
  }

  private fun putSavedCaret(path: String, session: EditSession) {
    val offsetIn = caretsToRestore.remove(path) ?: return
    val makeVisible = caretsToMakeVisible.remove(path)
    putCaret(path, session, offsetIn, scrollsToRestore.remove(path), makeVisible)
  }

  /** The saved carets of [path]'s editors in its other windows, each once its editor is there. */
  private fun putWindowCarets(path: String, session: EditSession) {
    for ((tab, saved) in windowCaretsToRestore.filterKeys { it.path == path }) {
      val compositeId = windowComposites[tab] ?: continue
      session.inEditor(compositeId) {
        if (session.caretModelVersion < 0) return@inEditor
        windowCaretsToRestore -= tab
        val caret = saved.caret ?: return@inEditor
        putCaret(path, session, { caret.offsetsIn(it) }, saved.relativeCaretPosition, false)
      }
    }
  }

  private fun WorkspaceCaret.offsetsIn(text: String) =
    offsetOf(text, position) to offsetOf(text, anchorPosition())

  /**
   * Moves the caret of the editor [session] is in now, and tells the view how to scroll to it. Both
   * wait for the editor's id: told before the caret moved, the view scrolled to the old caret, line
   * 1, and was done (issue 971).
   */
  private fun putCaret(
    path: String,
    session: EditSession,
    offsetIn: (String) -> Pair<Int, Int>,
    fromTop: Int?,
    makeVisible: Boolean,
  ) {
    val editor = shownEditor(session.documentId)
    session.whenEditorKnown {
      val restored = (caretsRestored[path] ?: 0) + 1
      caretsRestored[path] = restored
      restoredIn[editor] = restored
      val caretToShow = restored + session.backendCaretMoves
      if (fromTop != null) scrollsRestored[editor] = caretToShow to fromTop
      if (makeVisible) caretsMadeVisible[editor] = caretToShow
      val (caretOffset, anchorOffset) = offsetIn(session.text)
      session.moveCaret(caretOffset, anchorOffset)
      // A caret that is there already moves nothing, and the view still has to scroll to it.
      publishDocument(session.documentId)
    }
  }

  /**
   * [path] is now known for the file [backendId]: a saved caret that waited for it is put back if
   * the editor is already there. The backend can send an editor it kept from the last session
   * before the VFS names its file; [restoreCaret] then ran under `document-<id>` and the caret, the
   * scroll and every later save of them waited for good (issue 301). JetBrains Client has no such
   * wait: it saves the file id with the tab (`file-id` in workspace.xml) and reopens by it.
   */
  private fun restoreCaretOnceNamed(backendId: Int, path: String) {
    if (path !in caretsToRestore) return
    val session =
      editSessions.entries
        .firstOrNull { (documentId, _) ->
          ((documentId as? RdDocumentIdWithFileId)?.fileId as? RdFileIdNew)?.backendId == backendId
        }
        ?.value ?: return
    restoreCaret(path, session)
  }

  /**
   * The view's report of where [path]'s caret line is in editor window [window], [fromTop] dp below
   * its top, and that its first row starts at the offset [top]. [fromTop] isn't kept while the
   * saved caret is still being put back: the view is not at the saved place yet.
   */
  fun caretFromTop(path: String, fromTop: Int, top: Int, window: Int) {
    val tab = EditorTab(window, path)
    viewPlaces[tab] = ViewPlace(fromTop, top)
    onRd {
      if (path in caretsToRestore || tab in windowCaretsToRestore || caretsFromTop[tab] == fromTop)
        return@onRd
      caretsFromTop[tab] = fromTop
      saveEditorsSoon()
    }
  }

  /** A reopened file that doesn't open leaves its windows (`computeFileEntry` skips it). */
  private fun dropAwaited(path: String) = mutableState.update { state ->
    if (path !in state.awaited) return@update state
    val left =
      state.splitters.windowsWith(path).fold(state.splitters) { splitters, window ->
        splitters.closeTab(window.id, path)
      }
    state.copy(awaited = state.awaited - path, splitters = left)
  }

  /** [path]'s open request ended, opened or not. */
  private fun finishedOpening(path: String) {
    if (path !in compositeIds) previewsToOpen -= path
    val isReopened = path in reopening
    reopening -= path
    if (isReopened) selectFirstTabWithoutSelection()
    saveEditors()
    markLoaded()
  }

  /**
   * `EditorWindow.trimToSize`: closes the tabs an editor window has over the limit, but not
   * [opened], the ones that just came. A tab with letters the backend hasn't confirmed stays.
   *
   * shortcut: "Close non-modified files first" (off by default) is ignored; when Ideate knows which
   * files aren't saved yet.
   */
  private fun closeTabsOverLimit(opened: Set<String>) {
    val state = mutableState.value
    val limit = state.splitters.options.limit
    val windows = state.splitters.windows.values
    if (windows.none { it.paths.size > limit }) return
    val used = state.recentFiles.byKind[RecentFileKind.RECENTLY_OPENED].orEmpty().map { it.id }
    val open = state.editors.map { it.path }.toSet()
    val recent =
      open
        .associateBy { used.indexOf(recentFileId(it)?.backendId) }
        .filterKeys { it >= 0 }
        .toSortedMap()
        .values
        .toList()
    for (window in windows) {
      val closing =
        window.tabsOverLimit(
          limit,
          recent,
          // `TerminalViewEditorAutoClosingHandler`
          isCounted = { terminalIdOf(it) == null },
          canClose = { it !in opened && it in open && sessionOf(it)?.hasPending != true },
        )
      if (closing.isNotEmpty()) log("Tab limit $limit: closing ${closing.size} tabs")
      for (path in closing) closeNow(path, window.id)
    }
  }

  /**
   * The remembered selected tab can be of a file that is gone: the first tab takes its place, as in
   * `FileEditorManagerImpl.openTabsOnStartup`. Without it the screen shows a tab the backend takes
   * for hidden: it doesn't analyse the file and does none of its editor's actions, e.g. Debug.
   */
  private fun selectFirstTabWithoutSelection() {
    if (reopening.isNotEmpty() || opening.containsValue(true) || selectedEditorId != null) return
    if (mutableState.value.selectedEditor?.let(::terminalIdOf) != null) return
    val splitters = mutableState.value.splitters
    (if (splitters.hasOneWindow) tabOrder else splitters.currentWindow.paths)
      .firstOrNull { it in compositeIds }
      ?.let(::showEditor)
  }

  private var solutionLoaded = false

  /** [SessionState.loaded] once the project has loaded and every reopened editor is settled. */
  private fun markLoaded() {
    if (!solutionLoaded || reopening.isNotEmpty()) return
    val wasLoaded = mutableState.value.loaded
    mutableState.update { it.copy(loaded = true) }
    if (wasLoaded) return
    val shown = listOfNotNull(mutableState.value.selectedEditor)
    recentFiles?.fetch((shown + (tabOrder - shown.toSet())).mapNotNull(::recentFileId))
  }

  /** Recent Files (⌘E) and the Switcher (⌃Tab); null without a project. */
  private var recentFiles: RecentFiles? = null

  /** Recent Locations (⇧⌘E). */
  private val recentPlaces = RecentPlaces()

  /** The header's branch button and the branches of its popup; null without a project. */
  private var gitBranches: GitBranches? = null

  /** The open file's `GitWidgetApi.getWidgetState`. */
  private var gitWidgetStates: Job? = null

  /** What the branches popup asks the backend for. */
  val gitMenus = GitMenus(::onRd, { projectId }, { actionMenus }, ::setBranchOption)

  private fun startGitBranches(kernel: SearchKernel, lifetime: Lifetime) {
    val branches =
      GitBranches(
        sync = { kernel.syncGitRepositories() },
        publish = { git -> updateGit { git.copy(switchedOff = it.switchedOff) } },
      )
    gitBranches = branches
    kernel.gitRepositoryEvents { onRd { branches.onRepositories(it) } }
    kernel.gitIncomingOutgoing { onRd { branches.onIncomingOutgoing(it) } }
    followGitWidget(mutableState.value.selectedEditor)
    lifetime.onTermination {
      gitBranches = null
      gitWidgetStates = null
    }
  }

  /** `GitWidgetStateHolder`: the button shows the repository of the file at [path]. */
  private fun followGitWidget(path: String?) {
    val branches = gitBranches ?: return
    val file = path?.let(::recentFileId)?.let(::virtualFileIdJson) ?: JsonNull
    gitWidgetStates?.cancel()
    gitWidgetStates =
      findKernel?.gitWidgetStates(file) {
        onRd { if (gitBranches === branches) branches.onWidget(it) }
      }
  }

  private fun openFileTab(path: String) = mutableState.value.editors.firstOrNull { it.path == path }

  /** The selected tab's file; null for a terminal, a diff or none. */
  private fun selectedFile() =
    mutableState.value.selectedEditor?.takeIf { recentFileId(it) != null }?.let(::openFileTab)

  /**
   * The places for the popup, first those known here, then without the files the backend no longer
   * has.
   */
  fun recentPlaces(onlyEdited: Boolean, found: (List<ShownPlace>) -> Unit) = onRd {
    found(recentPlaces.shown(onlyEdited, ::openFileTab))
    for (path in recentPlaces.closedPaths(::openFileTab)) vfs
      ?.findFile
      ?.start(lifetime, findFileParams(path, tabUrls[path]))
      ?.result
      ?.advise(
        lifetime,
      ) { answer ->
        if (runCatching { answer.unwrap() }.getOrNull() != null) return@advise
        recentPlaces.deleted(path)
        found(recentPlaces.shown(onlyEdited, ::openFileTab))
      }
  }

  fun openRecentPlace(place: ShownPlace) {
    if (mutableState.value.selectedEditor == place.path) leavesFor(place.offset)
    openAt(place.path, onMissing = { recentPlaces.deleted(place.path) }) { text ->
      place.offset.coerceAtMost(text.length).let { it to it }
    }
  }

  fun removeRecentPlace(place: ShownPlace) = onRd { recentPlaces.remove(place, ::openFileTab) }

  /** [path]'s file for the recent files; null for a terminal or a diff (they aren't files). */
  private fun recentFileId(path: String): RdFileIdNew? =
    if (path in diffEditorIds) null else compositeIds[path]?.fileId as? RdFileIdNew

  /** The file typed in last; the recently edited files get it once the typing pauses. */
  private var editedPath: String? = null
  private var editedPause: ScheduledFuture<*>? = null

  /** `RecentFilesEditorTypingListener`: `debounce(3000)`. On the rd thread. */
  private fun editedSoon(path: String) {
    editedPath = path
    editedPause?.cancel(false)
    editedPause =
      markupTimer.schedule(
        {
          onRd {
            val edited = editedPath ?: return@onRd
            recentFileId(edited)?.let { recentFiles?.edited(it, edited.substringAfterLast('/')) }
          }
        },
        EDITED_PAUSE_MS,
        TimeUnit.MILLISECONDS,
      )
  }

  /** The Recent Files popup opened. */
  fun recentFilesOpened() = onRd { findKernel?.updateRecentFiles(RecentFiles.REHIGHLIGHT) }

  /** Opens a row of Recent Files or the Switcher; a file deleted meanwhile leaves the lists. */
  fun openRecentFile(file: RecentFile, inRightSplit: Boolean = false) =
    withRecentPath(file) { path ->
      askForTab(path, asPreview = false)
      if (inRightSplit) showInRightSplit(path)
      openFile(path, onMissing = { recentFiles?.forget(file.fileId) })
    }

  fun openRecentFileInNewWindow(file: RecentFile) = withRecentPath(file, ::openInNewWindow)

  private fun withRecentPath(file: RecentFile, action: (path: String) -> Unit) = onRd {
    withFilePath(file.fileId) { path ->
      if (path == null) {
        log("Backend has no file ${file.name}")
        recentFiles?.forget(file.fileId)
      } else action(path)
    }
  }

  /** The path of [fileId]'s file to [onPath], null when the backend has none; rd thread only. */
  private fun withFilePath(fileId: RdFileIdNew, onPath: (String?) -> Unit) {
    documentPaths[fileId.backendId]?.let {
      return onPath(it)
    }
    vfs?.findFile?.start(lifetime, RdFindFileParams(fileId, null, false, false))?.result?.advise(
      lifetime,
    ) { found ->
      val properties = found.unwrap()?.properties ?: return@advise onPath(null)
      vfsUrl(properties.protocol, properties.path)?.let { tabUrls[properties.path] = it }
      onPath(properties.path)
    }
  }

  /** `closeTabOrToolWindow`: Delete on a file closes its tab and takes it out of [kind]'s list. */
  fun closeRecentFile(kind: RecentFileKind, file: RecentFile) = onRd {
    documentPaths[file.id]
      ?.takeIf { path -> mutableState.value.editors.any { it.path == path } }
      ?.let { closeNow(it) }
    recentFiles?.hide(kind, file.fileId)
  }

  /** The files whose open request has no answer yet, and whether their tab is to be selected. */
  private val opening = mutableMapOf<String, Boolean>()

  /**
   * Opens [path] in a tab; [select] makes it the selected tab. [onMissing] runs when the backend
   * has no such file.
   *
   * A file already being opened isn't asked for again, nor one whose editor the backend has made
   * but not sent yet: the backend would make a second editor for it, and with two it cancels every
   * action update from then on. A debugger's pause does that after a reconnect, while the tabs are
   * still being reopened.
   */
  private fun openFile(path: String, select: Boolean = true, onMissing: () -> Unit = {}) {
    val currentSolution = solution ?: return log("No project yet; cannot open $path")
    val fileSystem = vfs ?: return
    opening[path]?.let { selecting ->
      opening[path] = selecting || select
      if (select) mutableState.update { it.copy(selectedEditor = path) }
      return
    }
    if (path in compositeIds) {
      if (select) {
        showEditor(path)
        // A tab of its own when the file was open only in another window of the system.
        requestWindowEditor(path)
      }
      editSessions.entries
        .firstOrNull { pathOf(it.key) == path }
        ?.let { restoreCaret(path, it.value) }
      return finishedOpening(path)
    }
    opening[path] = select
    if (path !in tabOrder) insertAfterSelected(path)
    fileSystem.findFile.start(lifetime, findFileParams(path, tabUrls[path])).result.advise(
      lifetime,
    ) { found ->
      val snapshot = runCatching { found.unwrap() }.onFailure { opening -= path }.getOrThrow()
      if (snapshot == null) {
        opening -= path
        log("Backend has no file $path")
        caretsToRestore.remove(path)
        onMissing()
        tabOrder -= path
        dropAwaited(path)
        return@advise finishedOpening(path)
      }
      // The backend may already have sent this file's editor, kept from the last session, under
      // `document-<id>`: name it as for a file the backend opened itself.
      (snapshot.id as? RdFileIdNew)?.let { nameDocument(it.backendId, path) }
      if (opening[path] == true) mutableState.update { it.copy(selectedEditor = path) }
      currentSolution.fileEditorsModel.requestComposite
        .start(lifetime, RequestCompositeQuery(snapshot.id, tabUrls[path] ?: "file://$path"))
        .result
        .advise(lifetime) { response ->
          val selecting = opening.remove(path) == true
          when (val composite = response.unwrap()) {
            is SuccessfulRequestComposite -> {
              compositeIds[path] = composite.compositeId
              if (selecting) showEditor(path) else showComposites()
            }
            is FailedRequestComposite -> log("Backend could not open $path: $composite")
            else -> log("Unexpected answer opening $path: $composite")
          }
          if (path !in compositeIds) dropAwaited(path)
          finishedOpening(path)
        }
    }
  }

  /**
   * Makes [path]'s editor the selected one, on both sides. The backend runs code analysis only for
   * the selected, visible editor (recorded session: `fileEditorsModel.selectionChanged` and
   * `backendDeferredComposites[…].model.visible`).
   */
  private fun showEditor(path: String) {
    val splitters = mutableState.value.splitters
    if (
      !splitters.settings.prefersOpenTab &&
        path !in splitters.currentWindow.paths &&
        splitters.windowsWith(path).isNotEmpty()
    ) {
      // The current window gets a tab too, and an editor of its own.
      changeWindows { it.open(path) }
      return requestWindowEditor(path)
    }
    mutableState.update { it.copy(selectedEditor = path) }
    useWindowEditor(path)
    refreshBreadcrumbsSoon()
    followOpenedFileSoon()
    onRd {
      runToolbar?.refresh()
      refreshFloatingToolbars()
    }
    refreshMainMenu()
    val fileId = recentFileId(path)
    if (fileId != null) recentPlaces.tabShown(path, ::openFileTab)
    if (fileId == null) recentFiles?.nothingShown()
    else recentFiles?.shown(fileId, path.substringAfterLast('/'))
    followGitWidget(path)
    terminalIdOf(path)?.let { terminalId ->
      // A restored terminal starts when it is first shown (`getOrRestoreSession`).
      terminalSessions?.select(terminalId)
      return saveEditorsSoon()
    }
    val fileEditors = solution?.fileEditorsModel ?: return
    val compositeId = compositeIds[path] ?: return
    val editorId = diffEditorIds[path] ?: pictureEditorIds[path] ?: textEditorIdOf(compositeId)
    if (editorId == selectedEditorId) return
    fileEditors.selectionChanged.fire(
      FileEditorManagerEventModel(OriginKind.Frontend, selectedEditorId, editorId),
    )
    selectedEditorId = editorId
    countAsActivity()
    showComposites()
    saveEditors()
  }

  /**
   * The backend's Structure window follows the selected file only once `ActivityTracker` counted
   * something (`StructureViewWrapperImpl`'s timer). A tab that comes to the front is highlighted
   * then, which counts; the file of another window was on screen already, so nothing does (issue
   * 822). A window event goes through the backend's `IdeEventQueue`, which counts it, and says only
   * what is so: Ideate's window has the focus. Without the focus, its return sends the event.
   */
  private fun countAsActivity() {
    if (!frameFocused || mutableState.value.splitters.orderedWindows.size < 2) return
    sendFrameFocus(true)
  }

  /**
   * The selected tab of each window; the current window's first. Also an SVG without its text: the
   * backend makes that only while the editor is seen, so a tab that comes back unselected would be
   * missing (issue 773).
   */
  private fun visibleComposites(): Set<RdFileEditorCompositeId> {
    val splitters = mutableState.value.splitters
    return setOfNotNull(selectedEditorId?.compositeId) +
      (splitters.orderedWindows - splitters.currentWindow).mapNotNull { window ->
        window.selected?.let { windowComposites[EditorTab(window.id, it)] ?: compositeIds[it] }
      } +
      svgEditors.filterValues { missesText(it.path) }.keys
  }

  private fun showComposites() {
    val visible = visibleComposites()
    val composites = solution?.fileEditorsModel?.backendDeferredComposites ?: return
    for ((id, deferred) in composites) deferred.model.valueOrNull?.visible?.set(id in visible)
  }

  // ---- Editor windows (docs/plans/editor-splits.md) ----

  /** The user works in [window] from now on, e.g. it got the focus. */
  fun selectWindow(window: Int) = onRd {
    val splitters = mutableState.value.splitters
    if (window != splitters.currentId && window in splitters.windows)
      changeWindows { it.setCurrentWindow(window) }
  }

  /** Next or Previous Splitter. */
  fun moveToSplitter(forward: Boolean) = onRd { changeWindows { it.moveToSplitter(forward) } }

  /** A divider was dragged. */
  fun moveSplitDivider(divider: Pair<Int, Int>, proportion: Float) {
    splitsAnimation?.cancel()
    mutableState.update {
      it.copy(splitters = it.splitters.withProportion(divider, proportion))
    }
    onRd { saveEditorsSoon() }
  }

  /**
   * How long both parts of a split are along it, in dp, by the editor windows in it: each window of
   * the system sets it for its own.
   */
  internal val splitLengths = ConcurrentHashMap<Int, (SplitTree.Split<Int>) -> Float>()

  @Volatile private var splitsAnimation: Job? = null

  /** `MaximizeEditorInSplitAction.setProportion`: the dividers glide to their [goals]. */
  private fun animateSplits(goals: Map<SplitTree.Split<Int>, Float>) {
    splitsAnimation?.cancel()
    splitsAnimation =
      kotlinx.coroutines.CoroutineScope(ended + Dispatchers.Default).launch {
        val start = TimeSource.Monotonic.markNow()
        do {
          delay(16)
          val share = (start.elapsedNow() / SPLITS_ANIMATION).toFloat().coerceAtMost(1f)
          mutableState.update { state ->
            state.copy(
              splitters =
                goals.entries.fold(state.splitters) { splitters, (split, goal) ->
                  val moved = (goal - split.proportion) * CSS_EASE.transform(share)
                  splitters.withProportion(
                    split.divider,
                    if (share == 1f) goal else split.proportion + moved,
                  )
                },
            )
          }
        } while (share < 1f)
        onRd { saveEditorsSoon() }
      }
  }

  /** A button of the text and preview switch. */
  fun choosePreviewLayout(tab: EditorTab, layout: PreviewLayout, isNarrow: Boolean) {
    mutableState.update { it.withPreviewLayout(tab, layout, isNarrow) }
    savePreviewDefaults()
    onRd { saveEditorsSoon() }
  }

  /** The divider between text and preview was dragged; [savePreviewDefaults] once it rests. */
  fun movePreviewDivider(proportion: Float) = mutableState.update {
    it.copy(previewDefaults = it.previewDefaults.copy(proportion = proportion))
  }

  fun savePreviewDefaults() = savedEditors?.savePreviewDefaults(mutableState.value.previewDefaults)

  fun unsplit(window: Int) = onRd { changeWindows { it.unsplit(window) } }

  fun unsplitAll(window: Int) = onRd { changeWindows { it.unsplitAll(window) } }

  /** Split and Move Right or Down ([stacked]): [path] leaves [window] for a new one. */
  fun splitAndMove(window: Int, path: String, stacked: Boolean) = onRd {
    if (mutableState.value.splitters.windows[window].let { it != null && it.paths.size > 1 })
      changeWindows { it.splitAndMove(window, path, stacked) }
  }

  /**
   * Split Right or Down ([stacked]), `EditorWindow.split`: [path] also in a new window, with an
   * editor of its own. Until the backend has made that, both show the same one, so typing never
   * waits.
   */
  fun splitEditor(window: Int, path: String, stacked: Boolean) = onRd {
    if (!mutableState.value.canSplit(path) || path in splitRequests) return@onRd
    if (path !in mutableState.value.splitters.windows[window]?.paths.orEmpty()) return@onRd
    if (path !in compositeIds) return@onRd log("Can't split $path: no composite")
    // The new editor starts at the caret of the one that is split.
    if (
      window != mutableState.value.splitters.currentId || path != mutableState.value.selectedEditor
    )
      changeWindows { it.open(path, window) }
    changeWindows { it.split(window, path, stacked) }
    requestWindowEditor(path)
  }

  /**
   * A dragged tab was let go over [target]. With [copy] (⌘ on a Mac, Ctrl elsewhere) it stays in
   * window [from] too; a terminal or a diff moves all the same (deviation D97). Nothing happens
   * when the tab or the window is gone by now.
   */
  fun dropTab(from: Int, path: String, target: TabDrop, copy: Boolean) = onRd {
    val state = mutableState.value
    val windows = state.splitters.windows
    if (path !in windows[from]?.paths.orEmpty() || target.window !in windows) return@onRd
    changeWindows { it.drop(from, path, target, copy && state.canSplit(path)) }
    requestWindowEditor(path)
    focusEditor()
    stopSorting()
  }

  /** `DragHelper.disableSortingIfNeed`: the tab dragged by hand stays where it was put. */
  private fun stopSorting() {
    val options = mutableState.value.splitters.options
    if (!options.sortsAlphabetically || options.alwaysSorts) return
    setEditorTabsOptions(options.withSorting(false))
    lateinit var balloon: NotificationBalloon
    fun action(text: String, isAlways: Boolean) =
      NotificationBalloon.Action(text) {
        val now = mutableState.value.splitters.options
        setEditorTabsOptions(now.copy(sortsAlphabetically = true, alwaysSorts = isAlways))
        notifications.expire(balloon)
      }
    balloon =
      NotificationBalloon(
        "System Messages",
        NotificationBalloon.Type.INFORMATION,
        IdeateBundle.message("alphabetical.mode.is.on.notification"),
        content = "",
        actions =
          listOf(
            action(IdeateBundle.message("editor.tabs.enable.sorting"), isAlways = false),
            action(IdeateBundle.message("editor.tabs.always.keep.sorting"), isAlways = true),
          ),
      )
    notifications.notify(balloon)
  }

  /**
   * As [dropTab], outside every window with editors: the tab gets a window of its own at [place].
   */
  fun dropTabOutside(from: Int, path: String, place: DockPlace, copy: Boolean) = onRd {
    val state = mutableState.value
    if (!canOpenInNewWindow || path !in state.splitters.windows[from]?.paths.orEmpty()) return@onRd
    changeWindows { splitters ->
      splitters.dropInDock(from, path, copy && state.canSplit(path)).also {
        // Before the screen draws the window, which asks for its place once.
        dockPlaces[checkNotNull(it.activeDock)] = { place }
      }
    }
    requestWindowEditor(path)
    focusEditor()
  }

  private fun openInOpposite(window: Int, path: String, closeSource: Boolean) = onRd {
    val opposite = mutableState.value.splitters.siblings(window).singleOrNull() ?: return@onRd
    if (path !in mutableState.value.splitters.window(window).paths) return@onRd
    changeWindows { if (closeSource) it.moveToOpposite(window, path) else it.open(path, opposite) }
    requestWindowEditor(path)
  }

  /**
   * Open in Right Split (`EditorsSplitters.openInRightSplit`): [path]'s tab is in the window on the
   * right, the current one now, and what opens the file next finds it there. Without an open file
   * there is nothing to split. On the rd thread.
   */
  private fun showInRightSplit(path: String) {
    val state = mutableState.value
    if (!state.canSplit(path) || state.splitters.currentWindow.paths.isEmpty()) return
    changeWindows { it.openInRightSplit(path) }
    requestWindowEditor(path)
  }

  /**
   * Open Tab in New Window (`FileEditorManagerImpl.openFileInNewWindow`): [path]'s tab, already
   * open or not, in a window of the system with only editors; where it was open it stays. A
   * terminal and a diff are one component and don't go yet (issue 738).
   */
  fun openInNewWindow(path: String) = onRd {
    if (!canOpenInNewWindow || !mutableState.value.canSplit(path)) return@onRd
    showInNewWindow(path)
    openFile(path)
    focusEditor()
  }

  /** False on Android (deviation D96). */
  val canOpenInNewWindow = savedEditors?.opensWindows == true

  private fun showInNewWindow(path: String) {
    changeWindows { it.openInDock(path) }
    requestWindowEditor(path)
  }

  /**
   * The X of the dock [id]: its tabs close as their own X closes them, so typed text is sent and
   * kept as there, and a running terminal asks first.
   */
  fun closeDock(id: Int) {
    val splitters = mutableState.value.splitters
    for (window in splitters.docked[id]?.parts().orEmpty()) closeEditors(
      splitters.window(window).paths,
      window,
    )
  }

  /**
   * Asks the backend for the editors of [path]'s windows that have none of their own yet, one after
   * the other. The first editor is the current window's.
   */
  private fun requestWindowEditor(path: String) {
    val windows = mutableState.value.splitters.windowsWith(path).map { EditorTab(it.id, path) }
    val compositeId = compositeIds[path] ?: return
    val fileEditors = solution?.fileEditorsModel ?: return
    if (windows.size < 2 || path in splitRequests) return
    if (windows.none { it in windowComposites }) {
      val current = mutableState.value.splitters.currentId
      windowComposites[windows.firstOrNull { it.window == current } ?: windows[0]] = compositeId
    }
    val added = windows.firstOrNull { it !in windowComposites } ?: return
    splitRequests[path] = added.window
    fileEditors.requestComposite
      .start(lifetime, RequestCompositeQuery(compositeId.fileId, tabUrls[path] ?: "file://$path"))
      .result
      .advise(lifetime) { response ->
        splitRequests -= path
        val composite = runCatching { response.unwrap() }.getOrNull()
        if (composite !is SuccessfulRequestComposite) {
          log("Backend gave no second editor for $path: $composite")
          sessionOf(path)?.let { restoreCaret(path, it) }
          return@advise
        }
        if (path !in mutableState.value.splitters.windows[added.window]?.paths.orEmpty()) {
          // The window was closed while its editor was on the way.
          fileEditors.backendDeferredComposites.remove(composite.compositeId)
          return@advise requestWindowEditor(path)
        }
        windowComposites[added] = composite.compositeId
        changeWindows { it }
        sessionOf(path)?.let { restoreCaret(path, it) }
        publishFile(path)
        requestWindowEditor(path)
      }
  }

  /**
   * One of [SplitActions] for [path] in editor window [window], the current one's selected file
   * when not given. False for any other action, and for one that is off.
   */
  fun runSplitAction(actionId: String, window: Int? = null, path: String? = null): Boolean {
    val action = SplitActions.entries.firstOrNull { it.id == actionId } ?: return false
    val state = mutableState.value
    val from = state.splitters.windows[window ?: state.splitters.currentId] ?: return false
    val file = path ?: from.selected
    if (!action.isOn(state, from, file)) return false
    when (action) {
      SplitActions.SPLIT_RIGHT -> splitEditor(from.id, checkNotNull(file), stacked = false)
      SplitActions.SPLIT_DOWN -> splitEditor(from.id, checkNotNull(file), stacked = true)
      SplitActions.MOVE_RIGHT -> splitAndMove(from.id, checkNotNull(file), stacked = false)
      SplitActions.MOVE_DOWN -> splitAndMove(from.id, checkNotNull(file), stacked = true)
      SplitActions.MOVE_OPPOSITE -> openInOpposite(from.id, checkNotNull(file), closeSource = true)
      SplitActions.OPEN_OPPOSITE -> openInOpposite(from.id, checkNotNull(file), closeSource = false)
      SplitActions.CHANGE_ORIENTATION -> onRd { changeWindows { it.changeOrientation(from.id) } }
      SplitActions.STRETCH_TOP,
      SplitActions.STRETCH_LEFT,
      SplitActions.STRETCH_BOTTOM,
      SplitActions.STRETCH_RIGHT ->
        splitLengths[from.id]?.let { lengthOf ->
          state.splitters.stretched(from.id, checkNotNull(action.stretch), lengthOf).forEach {
            (split, proportion) ->
            moveSplitDivider(split.divider, proportion)
          }
        }
      SplitActions.MAXIMIZE -> animateSplits(state.splitters.maximizedOrEven(from.id))
      SplitActions.UNSPLIT -> unsplit(from.id)
      SplitActions.UNSPLIT_ALL -> unsplitAll(from.id)
      SplitActions.NEXT -> moveToSplitter(forward = true)
      SplitActions.PREVIOUS -> moveToSplitter(forward = false)
    }
    // `EditorWindow.setAsCurrentWindow(requestFocus = true)`, also from a menu.
    focusEditor()
    return true
  }

  /**
   * One of [EditorTabActions] in the editor. False for any other action, for one that is off, and
   * for those the screen does: Close Tab, Show Hidden Tabs and a tool window's next tab.
   */
  fun runTabAction(actionId: String): Boolean {
    val action = EditorTabActions.entries.firstOrNull { it.id == actionId } ?: return false
    val state = mutableState.value
    val isInEditor = state.toolWindowsState.toolWindowFocus == null
    if (!action.isOn(state)) return false
    when (action) {
      EditorTabActions.CLOSE,
      EditorTabActions.SHOW_HIDDEN -> return false
      EditorTabActions.NEXT,
      EditorTabActions.PREVIOUS -> {
        if (!isInEditor) return false
        val window = state.splitters.currentWindow
        val step = if (action == EditorTabActions.NEXT) 1 else -1
        val next = (window.tabs.indexOf(window.selected) + step).mod(window.tabs.size)
        selectEditor(window.tabs[next], window.id)
      }
      EditorTabActions.PIN -> {
        val window = state.splitters.currentWindow
        pinTab(window.id, checkNotNull(window.selected), !window.isSelectedPinned)
      }
      EditorTabActions.KEEP_OPEN -> {
        val window = state.splitters.currentWindow
        keepTab(checkNotNull(window.selected), window.id)
      }
      EditorTabActions.REOPEN -> reopenClosedTab()
      else -> {
        // One question for all terminals; each is in one window only.
        val (terminals, files) =
          action.tabsToClose(state).partition { terminalIdOf(it.path) != null }
        files.groupBy({ it.window }, { it.path }).forEach { (id, paths) ->
          closeEditors(paths, id)
        }
        if (terminals.isNotEmpty()) closeEditors(terminals.map { it.path })
      }
    }
    if (isInEditor || action == EditorTabActions.REOPEN) focusEditor()
    return true
  }

  /** `EditorWindow.setFilePinned`, for the tab's menu and its pin; nothing if the tab is gone. */
  fun pinTab(window: Int, path: String, isPinned: Boolean) = onRd {
    if (path !in mutableState.value.splitters.windows[window]?.paths.orEmpty()) return@onRd
    changeWindows { it.withPin(window, path, isPinned) }
    saveEditors()
  }

  /**
   * `ReopenClosedTabAction`: the last closed tab of [from] (null: the current window), else the
   * last opened file.
   */
  fun reopenClosedTab(from: Int? = null) = onRd {
    if (from != null) changeWindows { it.setCurrentWindow(from) }
    val state = mutableState.value
    val window = state.splitters.currentWindow
    val tab = window.closed.lastOrNull()
    if (tab == null) {
      EditorTabActions.lastOpenedFile(state)?.let(::openRecentFile)
      return@onRd
    }
    if (tab.path in compositeIds) {
      changeWindows { it.reopenClosed(window.id, select = true) }
      return@onRd requestWindowEditor(tab.path)
    }
    if (state.splitters.hasOneWindow && tab.path !in tabOrder)
      tabOrder.add(tab.index.coerceIn(0, tabOrder.size), tab.path)
    // Its tab keeps the place until the text is here; the file may be gone by now.
    mutableState.update {
      it.copy(
        splitters = it.splitters.reopenClosed(window.id, select = false),
        awaited = it.awaited + tab.path,
      )
    }
    openFile(tab.path)
  }

  /** Changes the windows, and gives the composites and the edit session to the ones left. */
  private fun changeWindows(change: (EditorsSplitters) -> EditorsSplitters) {
    val before = mutableState.value.splitters
    val after = mutableState.updateAndGet {
      val changed = it.withSplitters(change(it.splitters))
      // The same tab as before: a file still loading stays the selected one.
      if (
        changed.splitters.currentId == it.splitters.currentId &&
          changed.selectedEditor == it.splitters.currentWindow.selected
      )
        changed.copy(selectedEditor = it.selectedEditor)
      else changed
    }
    val splitters = after.splitters
    if (splitters.hasOneWindow)
      tabOrder.sortBy { path ->
        splitters.currentWindow.paths.indexOf(path).let { if (it < 0) Int.MAX_VALUE else it }
      }
    // A file's editor stays the one of the window it was in.
    for ((path, compositeId) in compositeIds.toMap()) {
      val home = before.windowsWith(path).singleOrNull() ?: continue
      if (splitters.windowsWith(path).size > 1)
        windowComposites.getOrPut(EditorTab(home.id, path)) { compositeId }
    }
    for ((tab, compositeId) in windowComposites.toMap()) {
      if (tab.path in splitters.windows[tab.window]?.paths.orEmpty()) continue
      windowComposites -= tab
      val windows = splitters.windowsWith(tab.path)
      val home = windows.firstOrNull { EditorTab(it.id, tab.path) !in windowComposites }
      if (home != null) windowComposites[EditorTab(home.id, tab.path)] = compositeId
      else if (windows.isNotEmpty())
        solution?.fileEditorsModel?.backendDeferredComposites?.remove(compositeId)
    }
    // In one window again: like any other file.
    val inOneWindow =
      windowComposites.filterKeys { splitters.windowsWith(it.path).size == 1 }.keys.toList()
    for (tab in inOneWindow) {
      val compositeId = windowComposites.remove(tab) ?: continue
      compositeIds[tab.path] = compositeId
      sessionOf(tab.path)?.select(compositeId)
    }
    mutableState.update { state ->
      state.copy(windowEditors = state.windowEditors.filterKeys { it in windowComposites })
    }
    publishEditorStrips()
    paintedEditors.values.map { it.path }.distinct().forEach(::publishPainted)
    val path = after.selectedEditor
    if (path != null) showEditor(path)
    showComposites()
    for (changed in inOneWindow.map { it.path } + listOfNotNull(path)) publishFile(changed)
    saveEditorsSoon()
  }

  /** The current window's editor of [path] is the one its composite and carets are asked of. */
  private fun useWindowEditor(path: String) {
    val tab = EditorTab(mutableState.value.splitters.currentId, path)
    val compositeId = windowComposites[tab] ?: return
    compositeIds[path] = compositeId
    sessionOf(path)?.select(compositeId)
  }

  private fun sessionOf(path: String) =
    editSessions.entries.firstOrNull { pathOf(it.key) == path }?.value

  private fun publishFile(path: String) {
    editSessions.keys.firstOrNull { pathOf(it) == path }?.let(::publishDocument)
  }

  /** The backend closed [compositeId]: only its own window loses the tab. */
  private fun compositeClosed(compositeId: RdFileEditorCompositeId) {
    val tab = windowComposites.entries.firstOrNull { it.value == compositeId }?.key ?: return
    windowComposites -= tab
    if (mutableState.value.splitters.windowsWith(tab.path).size > 1)
      changeWindows { it.closeTab(tab.window, tab.path) }
  }

  /**
   * The shown tab's file has another composite than the selected one, [from]: a second one came or
   * the second one ended. The edit session has gone over to it, and the backend runs actions, e.g.
   * Backspace, only in the selected composite's editor (traced, docs/plans/editor-splits.md).
   */
  private fun selectOtherComposite(from: RdFileEditorCompositeId?) {
    if (from == null || selectedEditorId?.compositeId != from) return
    val path = mutableState.value.selectedEditor ?: return
    val other = compositeIds[path] ?: return
    if (other != from && other.fileId == from.fileId) showEditor(path)
  }

  /**
   * `FrontendFileEditorHost`: opens the composite's file with the request's `requestFocus` and
   * `selectAsCurrent`. A click in the Structure window the backend paints sends `requestFocus`
   * false, a double click true (traced). The tabs restored at connect have it true with
   * `selectAsCurrent` false: they stay in the background. JetBrains Client doesn't look at what
   * caused the request (`focusEditorOnComposite`: only whether that editor is still the shown one).
   */
  private fun followOpenRequest(
    compositeId: RdFileEditorCompositeId,
    request: OpenWithFocusRequest,
  ) {
    if (!request.selectAsCurrent) return
    val editorId = textEditorIdOf(compositeId)
    if (request.requestFocus) backendFocusEditor = editorId
    val isInNewWindow = canOpenInNewWindow && request.openMode == OpenModeModel.NEW_WINDOW
    if (isInNewWindow || request.openMode == OpenModeModel.RIGHT_SPLIT)
      backendPlace = BackendPlace(compositeId, newestComposites[compositeId.fileId], isInNewWindow)
    followBackendSelection(editorId)
  }

  /** Where the backend opened [compositeId]: the window on the right, or a new dock. */
  private class BackendPlace(
    val compositeId: RdFileEditorCompositeId,
    /** The file's composite before that; null: the file was not open. */
    val before: RdFileEditorCompositeId?,
    val isInNewWindow: Boolean,
  )

  /**
   * The backend opened [path] for the window on the right or for one of its own. The file is in the
   * current window by now, where it stays only if it was open before, with that composite. For an
   * open file the backend may also send the request on the composite it has: the other window then
   * asks for one of its own.
   */
  private fun followPlace(path: String, place: BackendPlace) {
    val before = place.before
    if (before == place.compositeId)
      return if (place.isInNewWindow) showInNewWindow(path) else showInRightSplit(path)
    val state = mutableState.value
    val from = state.splitters.currentWindow
    val isNew = before == null
    val hasNothingBeside = isNew && (from.paths - path).isEmpty()
    if (!state.canSplit(path) || hasNothingBeside && !place.isInNewWindow) return
    if (before != null) {
      val home = state.splitters.windowsWith(path).first().id
      windowComposites.getOrPut(EditorTab(home, path)) { before }
    }
    changeWindows { splitters ->
      val placed =
        if (place.isInNewWindow) splitters.openInDock(path) else splitters.openInRightSplit(path)
      if (isNew && path in from.paths && placed.currentId != from.id) placed.closeTab(from.id, path)
      else placed
    }
    if (!isNew) {
      windowComposites.putIfAbsent(
        EditorTab(mutableState.value.splitters.currentId, path),
        place.compositeId,
      )
      changeWindows { it }
    }
  }

  internal fun focusEditor() = mutableState.update {
    it.copy(editorFocusRequests = it.editorFocusRequests + 1)
  }

  /**
   * The backend asked to show an editor (Go to Declaration into another file: an `openRequest` or
   * `openWithFocus` with `selectAsCurrent`, or a backend `selectionChanged`): show that tab and
   * tell the backend it is the selected, visible one, as [showEditor] does. A file the backend just
   * opened may not have its tab or path yet; [pendingBackendSelection] keeps it until
   * [nameDocument] names it.
   */
  private fun followBackendSelection(editorId: RdFileEditorId?) {
    val compositeId = editorId?.compositeId ?: return
    // A file open in two parts has an editor for each.
    val path =
      compositeIds.entries.firstOrNull { it.value == compositeId }?.key
        ?: windowComposites.entries.firstOrNull { it.value == compositeId }?.key?.path
    if (path == null || mutableState.value.editors.none { it.path == path }) {
      pendingBackendSelection = editorId
      return
    }
    pendingBackendSelection = null
    log("Backend showed $path")
    backendPlace?.let { place ->
      backendPlace = null
      if (place.compositeId == compositeId) followPlace(path, place)
    }
    showEditor(path)
    requestWindowEditor(path)
    // Only now: the editor of a file just opened wasn't there to take the focus before.
    if (backendFocusEditor?.compositeId == compositeId) focusEditor()
    backendFocusEditor = null
  }

  /**
   * Asks the backend for [path]'s tab icon, as JetBrains Client does (`VfsModel.getFileIcon`):
   * IntelliJ's tabs use `IconUtil.computeFileIcon(file, ICON_FLAG_READ_STATUS, project)`
   * (EditorsSplitters), e.g. the class icon for `Main.java`, which the file type alone can't tell.
   */
  private fun fetchTabIcon(
    compositeLifetime: Lifetime,
    fileId: RdFileId,
    path: String,
    flags: Int = ICON_FLAG_READ_STATUS,
  ) {
    val project = projectId ?: return
    val fileSystem = vfs ?: return
    fileSystem.getFileIcon
      .start(compositeLifetime, RdFileIconParams(project, fileId, flags))
      .result
      .advise(compositeLifetime) { result ->
        val icon = runCatching { result.unwrap() }.getOrNull() ?: return@advise
        val iconPath = iconPaths(icon).firstOrNull() ?: return@advise
        mutableState.update { it.copy(tabIcons = it.tabIcons + (path to iconPath)) }
        // The backend sends the class icon as a DeferredIconModel (its base icon until it has
        // computed the ready one); JetBrains Client replaces the tab's icon with the ready one. The
        // base icon is already shown above; swap in the ready icon when it arrives, if the tab
        // still lives.
        if (icon is DeferredIconModel)
          backendPopups?.whenIconReady(icon.id) { ready ->
            val readyPath = iconPaths(ready).firstOrNull() ?: return@whenIconReady
            if (compositeLifetime.isAlive && mutableState.value.tabIcons[path] != readyPath)
              mutableState.update { it.copy(tabIcons = it.tabIcons + (path to readyPath)) }
          }
      }
  }

  /**
   * Asks for the icon of the local file at [path], which needs no tab, as JetBrains Client's
   * `ProtocolVirtualFileIconProvider` does when a row of the changes list is painted
   * (`VcsUtil.getIcon`, no flags). The backend has none for a deleted file.
   */
  fun fetchFileIcon(path: String) = onRd {
    if (path !in mutableState.value.tabIcons)
      fetchTabIcon(lifetime, RdFileIdOld("file", path), path, flags = 0)
  }

  /**
   * The backend keeps an SVG's text and picture together in a panel (`LuxHostPanelDialog`) and runs
   * no editor action, e.g. Backspace, in a text that isn't showing. Ideate draws both itself, so
   * the panel gets no size and nothing is painted for it.
   */
  private fun addSvgEditor(
    compositeLifetime: Lifetime,
    editor: FileEditorIdAndModel,
    path: String,
  ) {
    val view = (editor.model as? BeFileEditorModel)?.content as? BeneluxView
    val panel = view?.let { luxProtocol?.luxModel?.components?.get(it.luxId) as? LxPanel }
    if (panel == null) log("SVG: no panel for its editor, so its keys may do nothing")
    val compositeId = editor.id.compositeId
    svgEditors[compositeId] = SvgEditor(path, panel)
    compositeLifetime.onTermination { svgEditors.remove(compositeId) }
    svgTextArrived(path)
  }

  /** Shows the panels of the SVG at [path] once all its editors have their text. */
  private fun svgTextArrived(path: String) = onRd {
    val editors = svgEditors.values.filter { it.path == path }
    if (editors.isEmpty()) return@onRd
    showComposites()
    if (!missesText(path)) editors.forEach { it.panel?.visible?.set(true) }
  }

  /** Each editor window that shows the SVG has an editor and a text of its own. */
  private fun missesText(path: String): Boolean =
    tabControls.keys.count { pathOf(it.documentId) == path } <
      svgEditors.values.count { it.path == path }

  /**
   * The editor of a [composite] without text that the backend paints whole, and its panel, e.g. a
   * diagram's (`UmlEditorProvider`). Null for any other.
   */
  private fun paintedEditorOf(
    composite: FileEditorCompositeModel,
  ): Pair<RdFileEditorId, BeneluxView>? {
    val hasText =
      composite.editors.any {
        it.model is TextFileEditorModel || it.id.providerId == EditorIdentity.TEXT_EDITOR_PROVIDER
      }
    if (hasText) return null
    for (editor in composite.editors) {
      val content = (editor.model as? BeFileEditorModel)?.content ?: continue
      if (content is BeneluxView) return editor.id to content
      log("No tab for ${editor.id.providerId}: its content is a ${content::class.simpleName}")
    }
    return null
  }

  /**
   * The tab of an editor the backend paints whole, toolbar included: JetBrains Client fills the
   * editor area with the panel [view] names, for any such editor (docs/lux-protocol.md).
   */
  private fun openPainted(
    compositeLifetime: Lifetime,
    composite: FileEditorCompositeModel,
    editorId: RdFileEditorId,
    view: BeneluxView,
  ) {
    val compositeId = editorId.compositeId
    val path =
      when (val fileId = composite.fileId) {
        is RdFileIdNew -> documentPaths[fileId.backendId]
        is RdFileIdOld -> {
          // A diagram has no file of the VFS, only a URL, e.g. `uml://JAVA/Circle`.
          vfsUrl(fileId.protocol, fileId.path)?.let { tabUrls[fileId.path] = it }
          compositeIds.recordComposite(fileId.path, compositeId, compositeLifetime, liveComposites)
          fetchTabIcon(compositeLifetime, fileId, fileId.path)
          fileId.path
        }
        else -> null
      } ?: return log("No tab for ${editorId.providerId}: its file has no path yet")
    if (path !in tabOrder) insertAfterSelected(path)
    val editor = PaintedEditor(path, view)
    paintedEditors[compositeId] = editor
    mutableState.update { if (path in it.pictures) it else it.withPicture(path, ::tabIndex) }
    composite.tabPresentation.advise(compositeLifetime) { presentation ->
      val title = presentation?.title?.takeIf { it.isNotBlank() } ?: return@advise
      mutableState.update { state ->
        state.copy(
          editors =
            state.editors.map { if (it.path == editor.path) it.copy(title = title) else it },
        )
      }
    }
    compositeLifetime.onTermination {
      paintedEditors.remove(compositeId)
      diffPanels[editor.path]?.remove(view.luxId)
      if (paintedEditors.values.any { it.path == editor.path }) {
        publishPainted(editor.path)
        return@onTermination
      }
      diffPanels.remove(editor.path)
      if (selectedEditorId == editorId) selectedEditorId = null
      dropTab { it.withoutEditor(editor.path).copy(pictures = it.pictures - editor.path) }
    }
    luxProtocol?.luxModel?.components?.view(compositeLifetime) { panelLifetime, luxId, component ->
      if (luxId != view.luxId || component !is LxPanel) return@view
      val host = LuxPanelHost(component, panelLifetime, luxId, ::log)
      diffPanels.getOrPut(editor.path) { mutableMapOf() }[luxId] = host
      host.surface.scrollsByWheelOnly = editorId.providerId == DIAGRAM_EDITOR_PROVIDER
      editor.panel = host.surface
      publishPainted(editor.path)
    }
    pendingBackendSelection?.let(::followBackendSelection)
    // Its other windows of a layout brought back at connect.
    requestWindowEditor(path)
  }

  /** Gives the painted tab [path] the panel of each window that shows it. */
  private fun publishPainted(path: String) {
    val byWindow =
      windowComposites
        .filterKeys { it.path == path }
        .mapNotNull { (tab, id) -> paintedEditors[id]?.panel?.let { tab.window to it } }
        .toMap()
    val panel = paintedEditors[compositeIds[path]]?.panel ?: byWindow.values.firstOrNull() ?: return
    mutableState.update {
      if (path !in it.pictures) it
      else it.copy(pictures = it.pictures + (path to PictureFile.Painted(panel, byWindow)))
    }
  }

  /**
   * The tab of a picture (`ImageFileEditorProvider`): the backend sends an editor without content
   * and no text control, so the client reads the file and paints it itself. An SVG has a text
   * control and opens as text.
   *
   * shortcut: a picture that changes on disk shows its new content when its tab opens again; follow
   * the VFS's changes if that matters.
   */
  private fun openPicture(
    compositeLifetime: Lifetime,
    composite: FileEditorCompositeModel,
    path: String,
  ) {
    val editor = composite.editors.singleOrNull { it.id.providerId == "images" } ?: return
    if (PreviewKind.of(path) == PreviewKind.SVG) {
      addSvgEditor(compositeLifetime, editor, path)
      return
    }
    val compositeId = editor.id.compositeId
    pictureEditorIds[path] = editor.id
    val shown = mutableState.updateAndGet { it.withPicture(path, ::tabIndex) }.selectedEditor
    if (selectedEditorId?.compositeId == compositeId) {
      // [showEditor] came first and named a text editor, which this file doesn't have.
      selectedEditorId = null
      if (shown == path) showEditor(path)
    }
    compositeLifetime.onTermination {
      // The backend may have made a newer composite for the same file. A renamed file has another
      // path by now.
      val closed = pictureEditorIds.entries.firstOrNull { it.value == editor.id }?.key
      if (closed == null) return@onTermination
      pictureEditorIds.remove(closed)
      if (selectedEditorId == editor.id) selectedEditorId = null
      dropTab { it.withoutEditor(closed).copy(pictures = it.pictures - closed) }
    }
    readPicture(path) { picture ->
      mutableState.update {
        if (path in it.pictures) it.copy(pictures = it.pictures + (path to picture)) else it
      }
    }
    pendingBackendSelection?.let(::followBackendSelection)
  }

  /**
   * A Show Diff composite (docs/plans/diff-viewer.md, 04:40 addendum): a diff tab in the files' tab
   * strip, with the panes [DiffViewerTree] finds in the editor's BeControl content, read-only.
   * Closing the tab removes the composite from `backendDeferredComposites` as for a file
   * ([closeEditor]).
   */
  private fun openDiff(
    compositeLifetime: Lifetime,
    compositeId: RdFileEditorCompositeId,
    deferred: DeferredCompositeModel,
    composite: FileEditorCompositeModel,
    editor: FileEditorIdAndModel,
  ) {
    val path = "diff:${compositeId.index}:${compositeId.fileId}"
    val model = editor.model as DiffBeFileEditorModel
    log("Diff tab $path for composite $compositeId")
    compositeIds[path] = compositeId
    diffEditorIds[path] = editor.id
    // The tab follows whichever of tabTitle and tabPresentation changed last.
    var latestTitle: String? = null
    fun title() = latestTitle ?: IdeateBundle.message("diff.tab.title")
    var sideKeys = emptyList<String>()
    mutableState.update { state ->
      state.copy(
        editors = state.editors + EditorFile(path, "", emptyList(), emptyList(), title = title()),
        diffs = state.diffs + (path to DiffTab()),
        selectedEditor = state.selectedEditor ?: path,
      )
    }
    // The tree is read again each time a dynamic container fills (about 100 times for one Show
    // Diff), so each log line is written once per tab.
    val logged = mutableSetOf<String>()
    fun logOnce(line: String) {
      if (logged.add(line)) log("Diff tab $path: $line")
    }
    // Reads the viewer again whenever a dynamic container in the tree gets its controls.
    fun refresh() {
      val diff = DiffViewerTree.read(model.content, { iconPaths(it).firstOrNull() }, ::logOnce)
      val panels = diffPanels.getOrPut(path) { mutableMapOf() }
      val views = DiffViewerTree.luxViews(model.content)
      views.forEach { view ->
        if (view.luxId in panels) return@forEach
        val panel = luxProtocol?.luxModel?.components?.get(view.luxId) as? LxPanel
        if (panel == null) return@forEach logOnce("no Lux panel ${view.luxId}")
        logOnce(
          "Lux panel ${view.luxId}: layoutSource ${panel.layoutSource}, preferred " +
            "${panel.preferredSize.valueOrNull}",
        )
        panels[view.luxId] = LuxPanelHost(panel, compositeLifetime, view.luxId, ::log)
      }
      logOnce("panes ${diff.sides.map { it.title to it.key }}")
      diffPairing.viewerGone(sideKeys)
      sideKeys = diff.sides.map { it.key }
      mutableState.update { state ->
        if (path !in state.diffs) return@update state
        val toolbar = views.firstOrNull()?.let { panels[it.luxId]?.surface }
        val painted = views.getOrNull(1)?.let { panels[it.luxId]?.surface }
        // The backend takes the mapping away on every edit, until it has compared the texts again.
        val before = state.diffs.getValue(path)
        val awaitsComparison =
          DiffViewerTree.sideBySideViewers(model.content).any { it.mapping.value == null }
        val changes =
          if (awaitsComparison && before.sides.map { it.key } == diff.sides.map { it.key })
            before.changes
          else diff.changes
        val now = diff.copy(changes = changes, toolbar = toolbar, paintedViewer = painted)
        state.copy(diffs = state.diffs + (path to now))
      }
      diffPairing.viewerArrived(sideKeys)
    }
    fun watch(control: BeControl) {
      for (viewer in DiffViewerTree.sideBySideViewers(control)) {
        viewer.mapping.advise(compositeLifetime) { refresh() }
        val sides = mapOf(viewer.editorId1 to RdDiffSide.LEFT, viewer.editorId2 to RdDiffSide.RIGHT)
        for ((editorId, side) in sides) {
          val key = embeddedEditorKey(editorId)
          activateDiffSide[key] = { viewer.activeSide.set(side) }
          compositeLifetime.onTermination { activateDiffSide -= key }
        }
        viewer.foldingSettings.advise(compositeLifetime) { refresh() }
      }
      for ((key, tick) in DiffViewerTree.titleTicks(control)) {
        if (diffTitleTicks.put(key, tick) === tick) continue
        tick.content.icon.advise(compositeLifetime) {
          diffTickLocks.unlock(key)
          refresh()
        }
        tick.visible.advise(compositeLifetime) { refresh() }
        compositeLifetime.onTermination {
          diffTitleTicks -= key
          diffTickLocks.unlock(key)
        }
      }
      for (viewer in DiffViewerTree.unifiedViewers(control)) {
        viewer.foldingSettings.advise(compositeLifetime) { refresh() }
        (viewer.rightDocumentId as? RdDocumentIdWithFileId)?.let {
          comparedFiles[viewer.editorId] = it
          namePathOf(it)
        }
        compositeLifetime.onTermination {
          comparisons -= viewer.editorId
          comparedFiles -= viewer.editorId
        }
        viewer.state.advise(compositeLifetime) { state ->
          val unified = state ?: return@advise
          logOnce(
            "Unified diff state: masterSide ${unified.masterSide}" +
              " leftSegments ${unified.leftSegments.size} ${unified.leftSegments.map { "${it.start1}-${it.end1}/${it.start2}-${it.end2}" }}" +
              " rightSegments ${unified.rightSegments.size} ${unified.rightSegments.map { "${it.start1}-${it.end1}/${it.start2}-${it.end2}" }}",
          )
          comparisons[viewer.editorId] = unified
          passComparison(viewer.editorId)
          refresh()
        }
      }
      for (container in DiffViewerTree.dynamicContainers(control)) {
        container.content.advise(compositeLifetime) { inner ->
          watch(inner)
          refresh()
        }
      }
      for (grid in DiffViewerTree.grids(control)) {
        grid.items.change.advise(compositeLifetime) { elements ->
          for (element in elements) watch(element.content)
          refresh()
        }
      }
    }
    val loggedTitles = mutableSetOf<String>()
    fun retitle(source: String, value: String?) {
      if (loggedTitles.add("$source=$value")) log("Diff tab $path: $source \"$value\"")
      latestTitle = value?.takeIf { it.isNotBlank() } ?: return
      mutableState.update { state ->
        state.copy(
          editors = state.editors.map { if (it.path == path) it.copy(title = title()) else it },
        )
      }
    }
    // tabPresentation first, so on opening tabTitle wins as before.
    composite.tabPresentation.advise(compositeLifetime) {
      retitle("tabPresentation.title", it?.title)
    }
    model.tabTitle.advise(compositeLifetime) { retitle("tabTitle", it) }
    refresh()
    watch(model.content)
    composite.visible.set(selectedEditorId?.compositeId == compositeId)
    if (deferred.openRequest.selectAsCurrent) {
      pendingBackendSelection = null
      showEditor(path)
      if (deferred.openRequest.requestFocus) focusEditor()
    }
    compositeLifetime.onTermination {
      log("Diff tab $path closed")
      diffPairing.viewerGone(sideKeys)
      compositeIds.remove(path)
      diffEditorIds.remove(path)
      diffPanels.remove(path)
      if (selectedEditorId?.compositeId == compositeId) selectedEditorId = null
      dropTab { state ->
        val editors = state.editors.filterNot { it.path == path }
        state.copy(
          editors = editors,
          diffs = state.diffs - path,
          selectedEditor =
            state.selectedEditor.takeIf { it != path } ?: editors.firstOrNull()?.path,
        )
      }
    }
  }

  /**
   * A diff side whose document has no editor tab: an edit session without a tab, like the commit
   * message box, shown in the diff pane through [SessionState.embeddedEditors]. [createEditSession]
   * replays and drops the patches collected in [earlyPatches].
   */
  private fun claimDiffControl(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    controlId: TextControlId,
  ) {
    val key = embeddedEditorKey(controlId)
    if (editSessions[documentId] != null) {
      val first = embeddedKeys.getOrPut(documentId) { key }
      log("Diff side $key: document $documentId has an edit session, shown first in $first")
      return publishDocument(documentId)
    }
    log("Diff side $key: edit session for document $documentId")
    embeddedKeys[documentId] = key
    createEditSession(controlLifetime, documentId, controlId)
    publishDocument(documentId)
    // An in-memory side's full text can come before its control (Compare with Same Repository
    // Version, seen live: no early patches), as for a file's tab after a diff.
    takeStateIfMissed(controlLifetime, documentId)
  }

  /**
   * The usage previews and the diff sides of each file by key, with what gives the document an edit
   * session when it has no tab. A document has one edit session with all its editors, each with its
   * own carets.
   */
  private val sideClaims = mutableMapOf<RdDocumentId, MutableMap<String, SideClaim>>()

  private class SideClaim(val controlId: TextControlId, val claim: () -> Unit)

  /** The text controls of all diff sides and previews, from when they come, by document. */
  private val sideControls = mutableMapOf<RdDocumentId, MutableMap<TextControlId, Lifetime>>()

  /** The sides a user may type in: `isReadonly` of their text control is false. */
  private val editableSides = mutableSetOf<String>()

  /**
   * A diff side or preview is one more editor of its document. It joins the edit session at once,
   * as the backend sends the editor's carets only when it opens.
   */
  private fun sideArrived(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    controlId: TextControlId,
    control: TextControlModel,
  ) {
    val key = embeddedEditorKey(controlId)
    sideControls.getOrPut(documentId) { mutableMapOf() }[controlId] = controlLifetime
    controlLifetime.onTermination {
      val left = sideControls.getValue(documentId).also { it.remove(controlId) }
      if (left.isEmpty()) sideControls.remove(documentId)
      editableSides -= key
    }
    if (editSessions[documentId] != null) createEditSession(controlLifetime, documentId, controlId)
    control.isReadonly.advise(controlLifetime) { isReadonly ->
      // A Unified diff's one editor has a made-up document of both files; the backend sorts each
      // edit into the file (UnifiedDiffViewer.MyOnesideDocumentListener).
      if (isReadonly) editableSides -= key
      else {
        editableSides += key
        if (documentId is RdDocumentIdWithFileId) namePathOf(documentId)
      }
      if (key in sideClaims[documentId].orEmpty()) publishDocument(documentId)
    }
  }

  /** A file without a tab has no path yet: what is typed into it is kept under its path. */
  private fun namePathOf(documentId: RdDocumentIdWithFileId) {
    val fileId = documentId.fileId as? RdFileIdNew ?: return
    if (filePathOf(documentId) != null) return
    withFilePath(fileId) { path -> if (path != null) recordPath(fileId.backendId, path) }
  }

  /** What makes a diff side the viewer's active one, by side key. */
  private val activateDiffSide = mutableMapOf<String, () -> Unit>()

  /**
   * The diff side [key] took the focus
   * (`SideBySideHighlightingTracker.MyActiveEditorSideListener`): the toolbar's actions then use
   * that side's caret.
   */
  fun diffSideFocused(key: String) = onRd { activateDiffSide[key]?.invoke() }

  /** The tick boxes over the diff sides, by side key ([DiffViewerTree.titleTicks]). */
  private val diffTitleTicks = mutableMapOf<String, BeButton>()

  /** A click on the tick box over the diff side [key]. */
  fun clickDiffTick(key: String) = whileTickOpen { answered ->
    val tick = diffTitleTicks[key] ?: return@whileTickOpen answered()
    diffTickLocks.click(key, answered) {
      tick.action.click.fire(Unit)
      markupTimer.schedule(
        { onRd { diffTickLocks.unlock(key, answered) } },
        ChangesViewClient.TICK_WAIT_MS,
        TimeUnit.MILLISECONDS,
      )
    }
  }

  private val diffTickLocks = TickLocks()

  /**
   * The user moved the caret in the diff side [key]: the toolbar's next difference starts there.
   */
  fun moveDiffCaret(key: String, offset: Int, anchor: Int, shown: EditorFile?) = onRd {
    if (focusedEmbedded == key) completion?.cancel()
    val (documentId, side) = sideOf(key) ?: return@onRd
    editSessions[documentId]
      ?.takeIf { it.hasEditor(side.controlId) }
      ?.run { inEditor(side.controlId) { moveCaret(offset, anchor, shown) } }
  }

  /** Gives a preview or diff side of [documentId] its own edit session, if the file has no tab. */
  private fun claimForSide(documentId: RdDocumentId) {
    if (shownEditor(documentId) !in tabControls)
      sideClaims[documentId]?.values?.firstOrNull()?.claim?.invoke()
  }

  /** The path may come after the preview: `document-92651` first, then `/p/src/Three.java`. */
  private fun publishPreviews(documentId: RdDocumentId) {
    val files = sideClaims[documentId]?.keys.orEmpty().associateWith { pathOf(documentId) }
    if (files.isEmpty()) return
    mutableState.update { it.copy(previewFiles = it.previewFiles + files) }
  }

  /**
   * The Find window's preview (`UsagePreviewPanel`): a second editor of a file, like a diff side.
   * It is typed into with its own caret; without a tab the file gets an edit session for it. The
   * marked usage comes with its own markup.
   */
  private fun previewArrived(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    controlId: TextControlId,
    control: TextControlModel,
  ) {
    val key = embeddedEditorKey(controlId)
    addSideClaim(controlLifetime, documentId, controlId, key)
    attachDiffMarkup(controlLifetime, documentId, control, key)
    publishPreviews(documentId)
    claimForSide(documentId)
  }

  /** Puts the preview or diff side [key] into [sideClaims] until its control closes. */
  private fun addSideClaim(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    controlId: TextControlId,
    key: String,
  ) {
    sideClaims.getOrPut(documentId) { mutableMapOf() }[key] =
      SideClaim(controlId) {
        untabbedDocuments += documentId
        claimDiffControl(controlLifetime, documentId, controlId)
      }
    diffSideDocuments += documentId
    controlLifetime.onTermination {
      val left = sideClaims.getValue(documentId).also { it.remove(key) }
      if (left.isEmpty()) {
        sideClaims.remove(documentId)
        diffSideDocuments -= documentId
      }
      if (focusedEmbedded == key) focusedEmbedded = null
      val hadSession = embeddedKeys.remove(documentId, key)
      mutableState.update {
        it.copy(
          previewFiles = it.previewFiles - key,
          embeddedEditors = it.embeddedEditors - key,
        )
      }
      // Another Find tab or diff shows the same file.
      if (hadSession) claimForSide(documentId)
    }
  }

  /**
   * The backend sends a document's full text once, when the document opens. If that came before
   * Ideate kept it, [documentId]'s new session has no text and version: ask the backend for this
   * one editor's state, once, as recoverEditors does for all of them. A tab whose text came by
   * itself meanwhile is in step, and the answer can be older than its edits; a diff's side still
   * needs the answer for a caret move it missed.
   */
  private fun takeStateIfMissed(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    isTab: Boolean = false,
  ) {
    val session = editSessions[documentId]?.takeIf { !it.isReady } ?: return
    requestResponse
      ?.getEditorStates
      ?.start(controlLifetime, listOf(session.editorId))
      ?.result
      ?.advise(controlLifetime) { result ->
        if (isTab && session.isReady) return@advise
        session.recovered(runCatching { result.unwrap() }.getOrNull())
      }
  }

  /** A backend selection whose file has no tab or path yet. */
  private var pendingBackendSelection: RdFileEditorId? = null
  /** The editor the backend asked the focus for, until its tab shows. */
  private var backendFocusEditor: RdFileEditorId? = null
  /** The editor the backend asked to open in the right split, and the one the file had before. */
  private var backendPlace: BackendPlace? = null

  private fun createEditSession(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    controlId: TextControlId,
  ) {
    val identity =
      EditorIdentity.of(
        documentId,
        controlId,
        (documentId as? RdDocumentIdWithFileId)?.fileId?.let(newestComposites::get)
          ?: compositeIds[pathOf(documentId)],
      ) ?: return log("Cannot edit $controlId: unknown editor id type")
    // The composite's model may have come before this text control: take its id now.
    identity.fileEditorId?.compositeId?.let(textEditorIds::get)?.let(identity::fileEditorArrived)
    // The file is open in another editor already. The backend sends the text once per document, so
    // a session of its own would never get it, and every action update sent from there would come
    // back cancelled (issue 508). The newest editor is the one used ([newestComposites]).
    // A diff side or a preview of the file is such an editor as well.
    val open = editSessions[documentId]
    if (open != null) {
      open.addEditor(identity)
      val compositeId = identity.fileEditorId?.compositeId
      val splitWindow =
        windowComposites.entries.firstOrNull { it.value == compositeId }?.key?.window
          ?: splitRequests[pathOf(documentId)]
      if (controlId.kind != TextControlLocation.EditorTab) Unit
      else if (splitWindow == null) open.select(controlId)
      else if (EditorTab(splitWindow, pathOf(documentId)) in windowCaretsToRestore)
        restoreCaret(pathOf(documentId), open)
      else if (splitWindow == mutableState.value.splitters.currentId) {
        // `EditorWindow.split`: the new editor starts at the same caret, unless a place in the file
        // was opened there.
        if (pathOf(documentId) !in caretsToRestore) {
          val (offset, anchor) = open.caret to open.primary.anchor
          caretsToRestore[pathOf(documentId)] = { offset to anchor }
          caretsToMakeVisible += pathOf(documentId)
        }
        open.select(controlId)
      }
      selectFocusedSide()
      return controlLifetime.onTermination { editorClosed(documentId, open, controlId) }
    }
    // The patches collected before the session (earlyPatches) built the text the backend's
    // highlights already refer to. Replaying them must not move those highlights: a diff side's
    // marks came before its session, and the replayed full-text insert at 0 pushed every mark past
    // the end of the text, so none was drawn (Show Diff from the Git log, row 69 step 4).
    var replayingEarlyPatches = true
    var backendCaretMoves = 0
    val session =
      EditSession(
        identity,
        commands,
        ::sendRequest,
        changed = { edits ->
          // A tab opened over a preview takes the text the highlights refer to already.
          val textBefore = documentTexts[documentId]
          val open = editSessions[documentId]
          val waiting = editsToShow.getOrPut(documentId) { EditsToShow(textBefore) }
          waiting.edits += edits
          if (!replayingEarlyPatches && edits.isNotEmpty() && open?.text != textBefore) {
            waiting.moving += edits
            shiftHighlights(documentId, edits)
            // At once, not when the backend has the text: the next preview would close this tab. A
            // restored file's first text is no edit.
            if (textBefore != null) keepTab(pathOf(documentId))
            // The backend can't be the one who edits then.
            offlineEditNotice.edited(open?.let(::comparedPathOf) ?: pathOf(documentId))
            filePathOf(documentId)?.let(savedTexts::edited)
          }
          if (open?.isReady == true) documentTexts[documentId] = open.text
          if (edits.isNotEmpty() && open != null)
            inputOrder.edited(pathOf(documentId), open.changeCount)
          caretsTyped(documentId, edits)
          heldHighlighters[documentId]?.forEach(HeldHighlighters::flush)
          val movedByBackend = open?.backendCaretMoves ?: 0
          if (movedByBackend > backendCaretMoves) waiting.movedByBackend = true
          backendCaretMoves = movedByBackend
          changedTogether?.add(documentId) ?: showEdits(documentId)
        },
        isShownLater = { changedTogether != null },
        outOfStep = { reason ->
          log("Out of step with the backend ($reason)")
          recoverEditors()
        },
        log = ::log,
        isWritable = { documentFile(documentId)?.let { writable[it.backendId] } ?: true },
        mayAsk = { filePathOf(documentId)?.let(::isOutsideProject) == true },
        refused = { editRefused(documentId) },
        editLost = { editLost(documentId) },
        heldEditsLost = {
          editLost(documentId)
          editSessions[documentId]?.let(::unconfirmedOf)?.let(connection.editsRefused)
        },
        tooManyCarets = { showNotice(IdeateBundle.message("editor.max.carets.hint", MAX_CARETS)) },
        indentsWithTabs = { indentsWithTabs(mutableState.value.statusWidgets) },
        tabSize = { tabSizes[documentId] ?: IndentGuides.TAB_SIZE },
        later = ::later,
      )
    editSessions[documentId] = session
    // Before the patches: they have the carets of all the editors.
    sideControls[documentId]
      ?.filterKeys { it != controlId }
      ?.forEach { (side, lifetime) -> createEditSession(lifetime, documentId, side) }
    fetchWritable(documentId)
    earlyPatches.remove(documentId)?.forEach(session::backendPatch)
    replayingEarlyPatches = false
    passComparison(controlId)
    controlLifetime.onTermination { editorClosed(documentId, session, controlId) }
  }

  /** The last comparison of each Unified diff, by its editor. */
  private val comparisons = mutableMapOf<TextControlId, UnifiedDiffState>()

  /** The file each Unified diff shows on its right, by its editor. */
  private val comparedFiles = mutableMapOf<TextControlId, RdDocumentIdWithFileId>()

  /** The file a Unified diff's text is edited in; null for any other editor and an old revision. */
  private fun comparedPathOf(session: EditSession): String? =
    comparedFiles.entries
      .firstOrNull { (editorId, _) ->
        session.hasEditor(editorId) && comparisons[editorId]?.masterSide != RdDiffSide.LEFT
      }
      ?.let { filePathOf(it.value) }

  /**
   * Tells the editor which lines are the file's (`UnifiedDiffViewer.apply` guards the others). The
   * comparison comes with the diff's window, the edit session with its text.
   */
  private fun passComparison(editorId: TextControlId) {
    val compared = comparisons[editorId] ?: return
    val session = editSessions.values.firstOrNull { it.hasEditor(editorId) } ?: return
    val fileLines =
      if (compared.masterSide == RdDiffSide.LEFT) compared.leftSegments else compared.rightSegments
    session.compared(
      compared.unifiedDocumentVersion,
      fileLines.map { DiffChange(it.start1, it.end1, it.start2, it.end2) },
    )
  }

  /** The document's session ends with its last editor, once the backend has every letter. */
  private fun editorClosed(
    documentId: RdDocumentId,
    session: EditSession,
    controlId: TextControlId,
  ) {
    // The other editor's own markup and folds are shown now.
    if (session.removeEditor(controlId)) return publishDocument(documentId)
    session.afterPendingEdits {
      // Another editor of the document may have come meanwhile.
      if (session.removeEditor(controlId)) publishDocument(documentId)
      else if (editSessions[documentId] === session) editSessions.remove(documentId)
    }
  }

  /**
   * A console text control (`kind == Console`) has no file, so [EditorIdentity.of] has nothing to
   * work with; its text only comes from the backend's patches ([ConsoleDocuments]).
   */
  private fun registerConsole(documentId: RdDocumentId, controlId: TextControlId) {
    val kernelEditorId =
      requireNotNull((controlId as? KernelAwareTextControlId)?.kernelEditorId) {
        "Console text control without a kernel editor id: $controlId"
      }
    consoles.register(documentId, kernelEditorId)
    earlyPatches.remove(documentId)?.forEach { consoles.apply(it) }
    documentTexts.remove(documentId)
    publishDocument(documentId)
  }

  private var recovering = false

  /**
   * Like JetBrains Client's `TrustBackendRecoveringStrategy`: drop every queued request on the
   * backend, then take its text, caret and versions of every open editor. `dropAllRequests` moves
   * the backend's retry timestamp to (0, generation + 1).
   */
  private fun recoverEditors() {
    val model = requestResponse ?: return
    if (recovering) return
    recovering = true
    log("Taking the backend's editor state")
    editSessions.values.forEach { it.dropPending() }
    model.dropAllRequests.start(lifetime, Unit).result.advise(lifetime) {
      retryTimestamp = RdRetryTimestamp(0, retryTimestamp.generation + 1)
      val sessions = editSessions.values.toList()
      model.getEditorStates.start(lifetime, sessions.flatMap { it.editorIds }).result.advise(
        lifetime,
      ) { result ->
        val state = runCatching {
          result.unwrap()
        }
          .onFailure { failure -> log("No editor state from the backend: $failure") }
          .getOrNull()
        sessions.forEach { it.recovered(state) }
        recovering = false
      }
    }
  }

  /**
   * The backend asked for request [refused] again and now drops every request sent with the older
   * retry timestamp, other editors' too: the pending edits and the actions not run yet go again, in
   * the order of the first time. The edits of [sentAlready] went before.
   */
  private fun resendInOrder(refused: Long, sentAlready: EditSession? = null) {
    val edits = editSessions.values.filter { it !== sentAlready }.flatMap { it.resends() }
    val actions = actionMenus?.repeats(refused, inPlace = sentAlready == null).orEmpty()
    (edits + actions).sortedBy { (requestId, _) -> requestId }.forEach { (_, send) -> send() }
  }

  private fun sendRequest(request: RdRequest): Long {
    val requestId = ++requestIds
    val model = requestResponse ?: error("requestResponseModel not ready")
    // RdRequests.timestamp: wall clock in epoch nanoseconds, like JetBrains Client.
    val now = java.time.Instant.now()
    model.requestsWithTime.fire(
      RdRequests(
        listOf(RdRequestHolder(requestId, request, retryTimestamp, null)),
        now.epochSecond * 1_000_000_000 + now.nano,
      ),
    )
    return requestId
  }

  /** [EditorFile.typedAt] of each document. */
  private val typedAt = mutableMapOf<RdDocumentId, Set<Int>>()

  private fun caretsTyped(documentId: RdDocumentId, edits: List<EditSession.TextEdit>) {
    val ends = edits.filter { it.insertedLength > 0 }.map { it.offset + it.insertedLength }
    // A caret that has left the place counts no more.
    typedAt[documentId] =
      editSessions[documentId]?.carets.orEmpty().map { it.offset }.toSet() intersect
        (typedAt[documentId].orEmpty() + ends)
  }

  /** Keeps highlighter ranges in place over local edits until the backend sends fresh ones. */
  private fun shiftHighlights(documentId: RdDocumentId, edits: List<EditSession.TextEdit>) {
    documentHighlights[documentId]?.move(edits)
  }

  /**
   * Keeps a diff's changed lines in place until the backend has compared the texts again
   * (`SimpleDiffModel.handleBeforeDocumentChange`).
   */
  private fun movedDiffChanges(
    documentId: RdDocumentId,
    old: String,
    new: String,
    edits: List<EditSession.TextEdit>,
  ): (SessionState) -> SessionState {
    val sides =
      mutableState.value.diffs.mapValues { (_, diff) ->
        diff.sides.indexOfFirst { it.editorId?.documentId == documentId }
      }
    if (sides.values.all { it < 0 }) return { it }
    // shortcut: edits at several carets count as one, from the first to the last; only for the
    // moment until the new comparison is here.
    val start = edits.minOf { it.offset }.coerceAtMost(minOf(old.length, new.length))
    var after = 0
    while (
      after < minOf(old.length, new.length) - start &&
        old[old.length - 1 - after] == new[new.length - 1 - after]
    ) after++
    fun lineBreaks(text: String, from: Int, to: Int) = (from until to).count { text[it] == '\n' }
    val removed = lineBreaks(old, start, old.length - after)
    val shift = lineBreaks(new, start, new.length - after) - removed
    if (shift == 0) return { it }
    val first = lineBreaks(old, 0, start)
    return { state ->
      state.copy(
        diffs =
          state.diffs.mapValues { (path, diff) ->
            val side = sides[path] ?: -1
            if (side < 0) diff
            else
              diff.copy(
                changes = diff.changes.map { it.movedBy(side, first, first + removed + 1, shift) },
              )
          },
      )
    }
  }

  /**
   * [element] as it is in the text now, moved by the changes made since the document version it is
   * for: an edit can overtake it on the way (`HighlighterRangeRepairer.repair`).
   */
  private fun arrived(
    documentId: RdDocumentId,
    element: HighlighterElement,
    source: String,
  ): RawHighlight {
    val version = element.highlighter.documentVersion as? RdDocumentVersion
    val edits = version?.let { editSessions[documentId]?.editsSince(it) }.orEmpty()
    return element.toRaw(source).shifted(edits)
  }

  /**
   * Like JetBrains Client, a diff side's editor gets its own markup model; the backend fills it
   * with the change marks (and the side's syntax colours). Kept under [DiffMarks.source], so the
   * file's own tab never shows them.
   */
  private fun attachDiffMarkup(
    controlLifetime: Lifetime,
    documentId: RdDocumentId,
    control: TextControlModel,
    key: String,
  ) {
    val markupExtension =
      control.extensions.filterIsInstance<MarkupTextControlExtension>().firstOrNull()
        ?: return log("Diff side $key has no markup extension; no change colours")
    val markup = MarkupExtensions.editorMarkup()
    markupExtension.markup.set(markup)
    log("Diff side $key: markup attached for document $documentId")
    attachMarkup(controlLifetime, documentId, markup, DiffMarks.source(key))
    // As for a file's editor: the backend fills only a visible editor's markup. No focus: the
    // pane is read-only.
    whenBackendReady(controlLifetime, control) { control.visibleChangedFromFrontend.fire(true) }
    control.visibleRange.set(
      VisibleRange(0, documentTexts[documentId]?.length ?: Int.MAX_VALUE, emptyList()),
    )
  }

  /**
   * Runs [send] once the backend has made its editor for [control], as JetBrains Client does
   * (`EditorSynchronizerBase.EventSignalBucket`). A signal keeps no value: one that comes before
   * that is lost, the backend takes the editor for hidden and never analyses it.
   */
  private fun whenBackendReady(
    controlLifetime: Lifetime,
    control: TextControlModel,
    send: () -> Unit,
  ) {
    control.backendReadyForEvents.adviseUntil(controlLifetime) { ready ->
      if (ready) send()
      ready
    }
  }

  /** Documents shown only by a diff side: its markup and the document's are all there is. */
  private val diffSideDocuments = mutableSetOf<RdDocumentId>()
  /** Debug lines already written by [publishDocument] for diff sides, each once. */
  private val loggedDiffPublishes = mutableSetOf<String>()

  /** The diff sides each document last gave marks to, so marks that went away are cleared. */
  private val diffMarkSides = mutableMapOf<RdDocumentId, Set<String>>()
  private val diffIconSides = mutableMapOf<RdDocumentId, Set<String>>()

  private fun attachMarkup(
    markupLifetime: Lifetime,
    documentId: RdDocumentId,
    markup: RdMarkupModel,
    source: String,
    editor: ShownEditor = ShownEditor(documentId, null as Int?),
  ) {
    val highlights = documentHighlights.getOrPut(documentId) { DocumentMarks() }.markup(source)
    // The analysis state is read from the document's markup, as FrontendDaemonHost.documentBound.
    if (source == DiffMarks.DOCUMENT_SOURCE) {
      val daemon = markup.daemon
      daemonModels[documentId] = daemon
      fun publishDaemon() {
        val status =
          daemonStatus(
              daemon.state.valueOrNull,
              daemon.message.value,
              daemon.heavyProcessType.value,
            )
            .copy(
              level =
                daemon.settings.valueOrNull?.let { sent ->
                  InspectionsLevel.entries.first { it.state == sent.state }
                },
            )
        if (daemonStates.put(documentId, status) == status) return
        log("Analysis of ${pathOf(documentId)}: $status")
        publishMarkupLater(documentId)
      }
      daemon.state.advise(markupLifetime) { publishDaemon() }
      daemon.message.advise(markupLifetime) { publishDaemon() }
      daemon.heavyProcessType.advise(markupLifetime) { publishDaemon() }
      daemon.settings.advise(markupLifetime) { publishDaemon() }
    }
    // The Code Vision entries of the last removal. Every other letter or so the backend removes
    // them
    // all and adds them again with new ids. As JetBrains Client's
    // `RecyclingHighlighterStorage.recycle`, one that comes back unchanged stays what it was: it
    // keeps its first id in the published state, so nothing is composed again. The key has the new
    // id, by which the backend changes and removes it.
    var removedVisions = emptyList<RawHighlight>()
    fun add(elements: List<HighlighterElement>) {
      elements.forEach {
        val added = arrived(documentId, it, source)
        val same = removedVisions.firstOrNull { old -> old == added.copy(id = old.id) }
        if (same != null) removedVisions -= same
        highlights[it.highlighter.id] = same ?: added
      }
      elements.forEach {
        if (
          it.highlighter is GutterMarkHighlighterModel ||
            it.highlighter is LineMarkerHighlighterModel ||
            InlineHints.isHint(it.highlighter)
        )
          markupsById.put(source, it.highlighter.id, markup)
        // Row 155 group C: every field the VCS change marker carries, once per highlighter.
        val vcs = it.highlighter as? VcsGutterMarkHighlighterModel
        if (vcs != null && loggedVcsMarkers.getOrPut(documentId) { mutableSetOf() }.add(vcs.id)) {
          log("VCS marker for ${pathOf(documentId)} ($source): $vcs")
        }
        // Row 155 group D: the markup whose CodeFoldingEventsModel hears this document's folds.
        val fold = it.highlighter as? FoldingHighlighterModel
        if (fold != null) {
          markup.extensions.filterIsInstance<CodeFoldingEventsModel>().firstOrNull()?.let { events
            ->
            foldEvents[editor] = events
          }
          if (loggedFolds.getOrPut(documentId) { mutableSetOf() }.add(fold.id)) {
            log(
              "Fold region for ${pathOf(documentId)} ($source): id ${fold.id} ${fold.start}..${fold.end} " +
                "'${fold.placeholderText}' collapsedByDefault ${fold.collapsedByDefault} " +
                "group ${fold.groupId} neverExpands ${fold.neverExpands}",
            )
          }
        }
      }
      elements
        .filter { InlineHints.isHint(it.highlighter) && InlineHints.of(it.highlighter) == null }
        .map { it.highlighter.javaClass.simpleName }
        .filter(loggedHintsNotDrawn::add)
        .forEach { log("A hint is not drawn: $it") }
      val diffMarks = elements.count { it.highlighter is DiffMarkHighlighterModel }
      if (diffMarks > 0) log("Diff marks for ${pathOf(documentId)} ($source): $diffMarks added")
      publishMarkupLater(documentId)
    }
    fun update(elements: List<HighlighterElement>) {
      elements.forEach {
        val id = it.highlighter.id
        val changed = arrived(documentId, it, source)
        highlights[id] = changed.copy(id = highlights[id]?.id ?: changed.id)
      }
      publishMarkupLater(documentId)
    }
    val held =
      HeldHighlighters(
        waits = { element ->
          val version = element.highlighter.documentVersion as? RdDocumentVersion
          val known = editSessions[documentId]?.documentVersionValue
          val isEarly = version != null && known != null && known in 0..<version.value
          isEarly || (element.isError && errorsWait(documentId))
        },
        ::add,
        ::update,
      )
    val heldOfDocument = heldHighlighters.getOrPut(documentId) { mutableListOf() }
    heldOfDocument += held
    markup.highlightersAdded.advise(markupLifetime) { held.add(it.elements) }
    markup.highlightersUpdated.advise(markupLifetime) { held.update(it.elements) }
    markup.highlightersRemoved.advise(markupLifetime) { removed ->
      held.remove(removed.elements)
      val gone = removed.elements.mapNotNull { highlights.remove(it) }
      removedVisions = gone.filter { it.codeVision != null }
      removed.elements.forEach { markupsById.remove(source, it) }
      publishMarkupLater(documentId)
    }
    markup.highlightersCleared.advise(markupLifetime) {
      held.clear()
      highlights.clear()
      markupsById.removeMarkup(markup)
      publishMarkupLater(documentId)
    }
    markupLifetime.onTermination {
      heldOfDocument -= held
      highlights.clear()
      markupsById.removeMarkup(markup)
    }
  }

  /**
   * The backend sends a large file's highlighters in many small batches, for a 4,500-line file one
   * at a time over more than a minute. Publishing each one rebuilt the editor's state and redrew
   * every visible line about 15 times a second, which made scrolling stutter. Like Swing's
   * RepaintManager for IntelliJ's markup, changes are collected and published once per
   * [MARKUP_DELAY_MS]. Edits and caret moves still publish at once.
   */
  private fun publishMarkupLater(documentId: RdDocumentId) {
    if (!markupChanged.add(documentId) || markupChanged.size > 1) return
    val rdScheduler = scheduler ?: return publishDocument(documentId)
    markupTimer.schedule(
      {
        rdScheduler.queueUnlessStopped(::log) {
          val documents = markupChanged.toList()
          markupChanged.clear()
          documents.forEach(::publishDocument)
        }
      },
      MARKUP_DELAY_MS,
      TimeUnit.MILLISECONDS,
    )
  }

  /** The kinds of [documentId]'s text controls, e.g. `[EditorTab, Diff]`. */
  private var controlKinds: (RdDocumentId) -> List<TextControlLocation> = { emptyList() }

  /** The highlights [editor] shows: its document's and its own, not those of the other editors. */
  private fun DocumentMarks.ofEditor(editor: ShownEditor, text: String) =
    shown(text.length) { source ->
      DiffMarks.sideKeyOf(source) == null &&
        (source == editor.source || !source.startsWith("$EDITOR_SOURCE#"))
    }

  /**
   * What belongs to the editor [session] is in now: carets, folds, soft wrap, what it scrolls to.
   */
  private fun EditorFile.inEditor(
    documentId: RdDocumentId,
    session: EditSession?,
    raw: ShownMarks,
  ): EditorFile {
    val editor = shownEditor(documentId)
    val restored = restoredIn.getOrPut(editor) { caretsRestored[path] ?: 0 }
    val caretToShow = restored + (session?.backendCaretMoves ?: 0)
    return copy(
        foldRegions =
          raw.ofKind(RawKind.FOLD).mapNotNull { highlight ->
            highlight.fold?.let {
              val userState = foldStates[editor]?.get(highlight.id)
              it.copy(
                start = highlight.start,
                end = highlight.end,
                expanded = userState ?: it.expanded,
              )
            }
          },
        softWrap = softWrapChoices[editor],
        switches = editorSwitches[editor].orEmpty(),
        fontSize = editorFontSizes[editor],
        caretToShow = caretToShow,
        caretFromTop = scrollsRestored[editor]?.takeIf { it.first == caretToShow }?.second,
        caretMakeVisible = caretsMadeVisible[editor] == caretToShow,
        changes = session?.changeCount ?: 0,
      )
      .withCarets(session)
  }

  /** The carets of the editor [session] is in now. */
  private fun EditorFile.withCarets(session: EditSession?) =
    copy(
      caret = session?.caret ?: 0,
      selectionStart = session?.selectionStart ?: 0,
      selectionEnd = session?.selectionEnd ?: 0,
      caretId = session?.primary?.id ?: FIRST_CARET,
      caretPast = session?.primary?.past ?: 0,
      anchorPast = session?.primary?.anchorPast ?: 0,
      columnMode = session?.columnMode == true,
      insertMode = session?.insertMode != false,
      otherCarets = session?.run { carets - primary }.orEmpty(),
    )

  /**
   * Edits of a document that [state] doesn't have yet, each in the text the one before left. The
   * first was made in [textBefore].
   */
  private class EditsToShow(val textBefore: String?) {
    val edits = mutableListOf<EditSession.TextEdit>()

    /** Those of [edits] that take breakpoints and the like along. */
    val moving = mutableListOf<EditSession.TextEdit>()
    var movedByBackend = false
  }

  private val editsToShow = LinkedHashMap<RdDocumentId, EditsToShow>()
  private var isShowQueued = false

  /** Set while [collectingChanges] runs: the documents that changed. */
  private var changedTogether: MutableSet<RdDocumentId>? = null

  /** Runs [action] and shows nothing of it; the documents it changed. */
  private fun collectingChanges(action: () -> Unit): Set<RdDocumentId> {
    // The outer one shows them.
    if (changedTogether != null) return emptySet<RdDocumentId>().also { action() }
    val changed = mutableSetOf<RdDocumentId>()
    changedTogether = changed
    try {
      action()
    } finally {
      changedTogether = null
    }
    return changed
  }

  /**
   * An edit or an answer of the backend takes back the letters it doesn't have yet and makes them
   * again after it: shown once, or they would be gone for a moment.
   */
  private fun showOnce(action: () -> Unit) = collectingChanges(action).forEach(::showEdits)

  /**
   * Shows the letters that wait on the rd thread together, once they are all in the text. Making
   * the state takes up to a second for a file with 80,000 highlights, and each letter waited for
   * those before it (issue 927). As IntelliJ: a letter changes the document at once, and
   * `RepaintManager` collects what is to be painted.
   */
  private fun showSoon() {
    if (isShowQueued) return
    val rdScheduler = scheduler ?: return showEdits()
    isShowQueued = true
    rdScheduler.queueOrDrop(::log, ::fail, dropped = {}) {
      isShowQueued = false
      showEdits()
    }
  }

  private fun showEdits() {
    for (documentId in editsToShow.keys.toList())
    // Without its session the editor is closed.
    if (documentId in editSessions) showEdits(documentId) else editsToShow -= documentId
  }

  private fun showEdits(documentId: RdDocumentId) {
    val waiting = editsToShow.remove(documentId) ?: return
    val before = selectedFile()?.takeIf { it.path == pathOf(documentId) && it.editable }
    if (!waiting.textBefore.isNullOrEmpty() && waiting.moving.isNotEmpty())
      recentPlaces.textChanged(pathOf(documentId), waiting.moving)
    marksToMove = waiting
    publishDocument(documentId)
    // The document has no editor to show.
    if (marksToMove != null) mutableState.update(movedMarks(documentId))
    val after = selectedFile()?.takeIf { it.path == before?.path }
    if (before != null && after != null)
      when {
        waiting.edits.isEmpty() ->
          if (waiting.movedByBackend) recentPlaces.moves(before, after.caret)
        waiting.edits.none { it.wholeText } -> recentPlaces.changed(after, after.caret)
      }
    editSessions[documentId]?.let { restoreCaret(pathOf(documentId), it) }
    textMayBeThere(pathOf(documentId))
    saveEditorsSoon()
  }

  private var marksToMove: EditsToShow? = null

  /** What stands at a line of the text goes along with the edits, in the state that shows them. */
  private fun movedMarks(documentId: RdDocumentId): (SessionState) -> SessionState {
    val waiting = marksToMove ?: return { it }
    marksToMove = null
    val edits = waiting.moving
    val oldText = waiting.textBefore ?: return { it }
    val newText = editSessions[documentId]?.text ?: return { it }
    if (edits.isEmpty()) return { it }
    val diffs = movedDiffChanges(documentId, oldText, newText, edits)
    val breakpoints = movedBreakpoints(documentId, oldText, newText, edits)
    // Before the watches: they find their values in the new line then.
    val executionPoint = movedExecutionPoint(documentId, oldText, newText, edits)
    moveInlineWatches(documentId, oldText, newText, edits)
    return { executionPoint(breakpoints(diffs(it))) }
  }

  /** As the file's tab shows it, or the diff side that stands for it, wherever the user works. */
  private fun publishDocument(documentId: RdDocumentId) {
    if (documentId in editsToShow) return showEdits(documentId)
    val session = editSessions[documentId] ?: return publishInEditor(documentId)
    val side = sideOf(embeddedKeys[documentId])?.second?.controlId?.takeIf(session::hasEditor)
    session.inEditor(side ?: session.tabEditorId) { publishInEditor(documentId) }
  }

  private fun publishInEditor(documentId: RdDocumentId) {
    if (documentId in consoles) return publishConsole(documentId)
    publishPreviews(documentId)
    if (documentId in untabbedDocuments && documentId !in embeddedKeys) return
    val session = editSessions[documentId]?.takeIf { it.isReady }
    val text = session?.text ?: documentTexts[documentId] ?: return
    documentTexts[documentId] = text
    val scheme = mutableState.value.scheme
    val marks = documentHighlights[documentId] ?: DocumentMarks()
    marks.scheme = scheme
    val sides = marks.bySide(text.length)
    val marksOfSides = DiffMarks.marksBySide(sides)
    fun ofSide(key: String) =
      marks.shown(text.length) { DiffMarks.isOfSide(it, key) }.withoutCodeVision()
    val sideKey = embeddedKeys[documentId]
    val raw =
      if (sideKey != null && documentId in diffSideDocuments) ofSide(sideKey)
      else
        marks.ofEditor(shownEditor(documentId), text) +
          // The backend sends no highlighters for a field's document; the client lexes it.
          expressionColours[sideKey]?.invoke(text).orEmpty()
    val highlights = raw.highlights(scheme)
    if (documentId in diffSideDocuments) {
      val line =
        "Diff document $documentId published as side $sideKey: " +
          "${raw.ofKind(RawKind.DIFF).size} marks of " +
          "${marksOfSides.mapValues { it.value.size }}, text length " +
          "${text.length}, ready ${session != null}"
      if (loggedDiffPublishes.add(line)) log(line)
    }
    publishDiffIcons(documentId, DiffMarks.iconsBySide(sides))
    // Find's preview over a file tab adds its own marks to the tab's highlights.
    if (
      scheme != null &&
        (sideKey == null || documentId !in diffSideDocuments || documentId in sideClaims)
    )
      publishDiffMarks(documentId, marksOfSides, scheme)
    // Comment tokens from the backend's syntax highlighting: comment lines neither open nor close
    // blocks, like blank lines (IndentGuideCalculator).
    fun tokens(kind: RawKind) = joinedRanges(raw.ofKind(kind).map { it.start until it.end })
    val comments = tokens(RawKind.COMMENT)
    val guides =
      IndentGuides.after(
        indentGuides[documentId],
        text,
        comments,
        session?.change,
        tabSizes[documentId] ?: IndentGuides.TAB_SIZE,
      )
    indentGuides[documentId] = guides
    val gutterIcons =
      GutterIcons.ordered(raw.ofKind(RawKind.GUTTER_ICON).mapNotNull { it.gutterIcon }).sortedBy {
        it.offset
      }
    val file =
      EditorFile(
          pathOf(documentId),
          text,
          highlights,
          guides.guides,
          comments,
          tokens(RawKind.STRING),
          gutterIcons,
          raw.stickyRanges(),
          changeMarkers =
            raw.ofKind(RawKind.CHANGE).mapNotNull { highlight ->
              highlight.changeType?.let {
                ChangeMarker(highlight.id, highlight.start, highlight.end, it)
              }
            },
          editable = session != null && (sideOf(sideKey) == null || sideKey in editableSides),
          daemon = daemonStates[documentId] ?: DaemonStatus(),
          tabColors = tabColors[documentId] ?: TabColors(),
          canUndo = session?.canUndo == true,
          canRedo = session?.canRedo == true,
          annotations = resolveAnnotations(documentId, text, scheme),
          typedAt = typedAt[documentId].orEmpty(),
          change = session?.change,
          version = session?.backendDocumentVersion,
          tabSize = tabSizes[documentId] ?: IndentGuides.TAB_SIZE,
          readOnly = documentFile(documentId)?.let { writable[it.backendId] } == false,
        )
        .inEditor(documentId, session, raw)
    // Debug aid: CLIENT_HIGHLIGHT_DUMP=<file> writes every highlight with its keys and covered
    // text.
    System.getenv("CLIENT_HIGHLIGHT_DUMP")?.let { dump ->
      java.io
        .File(dump)
        .writeText(
          marks.markupNames
            .flatMap { name -> marks.inOrder(text.length) { it == name }.map { name to it } }
            .sortedBy { it.second.start }
            .joinToString("\n") { (name, raw) ->
              "$name:${raw.id} ${raw.start}-${raw.end} layer=${raw.layer} model=${raw.modelName} keys=${raw.keyChains.map { it.first() }} '${text.substring(raw.start, raw.end).take(30)}'"
            },
        )
    }
    // The file's other previews and diff sides: the same text, each with its own markup and carets.
    // Over a tab, a side has the tab's colours under its marks.
    val others =
      sideClaims[documentId]
        .orEmpty()
        .filterKeys { it != sideKey }
        .mapValues { (other, side) ->
          val own =
            if (sideKey == null) raw.withoutCodeVision() + marksOfSides[other].orEmpty()
            else ofSide(other)
          val joined = session?.hasEditor(side.controlId) == true
          var shown =
            file.copy(
              highlights = own.highlights(scheme),
              editable = joined && other in editableSides,
            )
          if (joined)
            session.inEditor(side.controlId) { shown = shown.inEditor(documentId, session, own) }
          shown
        }
    val embedded = if (sideKey == null) others else others + (sideKey to file)
    session?.shown()
    // In one state with the text, or a mark would stand for a moment on a line the text lacks.
    fun show(change: (SessionState) -> SessionState = { it }) {
      val moved = movedMarks(documentId)
      mutableState.update {
        val state = moved(it)
        change(
          if (embedded.isEmpty()) state
          else state.copy(embeddedEditors = state.embeddedEditors + embedded),
        )
      }
    }
    if (sideKey != null) return show()
    // The file's other windows: the same text with their own carets and marks.
    val inWindows =
      windowComposites
        .filterKeys { it.path == file.path }
        .mapNotNull { (tab, compositeId) ->
          session
            ?.inEditor(compositeId) {
              val own = marks.ofEditor(shownEditor(documentId), text)
              file.copy(highlights = own.highlights(scheme)).inEditor(documentId, session, own)
            }
            ?.let { tab to it }
        }
        .toMap()
    val hasTab = mutableState.value.editors.any { it.path == file.path }
    val wasAwaited = file.path in mutableState.value.awaited
    if (!hasTab && !opensFileTab(controlKinds(documentId))) {
      show()
      return log("Document $documentId has no EditorTab control: no file tab")
    }
    if (!hasTab && (documentId as? RdDocumentIdWithFileId)?.fileId in closedFiles) return show()
    show { state ->
      val editors =
        if (state.editors.any { it.path == file.path })
          state.editors.map { if (it.path == file.path) file else it }
        else (state.editors + file).sortedBy { tabIndex(it.path) }
      state.copy(
        editors = editors,
        selectedEditor = state.selectedEditor ?: file.path,
        windowEditors = state.windowEditors.filterKeys { it.path != file.path } + inWindows,
      )
    }
    if (wasAwaited) requestWindowEditor(file.path)
    // After the tab, as the first text also selects it. The caret may have moved into another class
    // or method.
    if (session != null && pathOf(documentId) == mutableState.value.selectedEditor) {
      refreshBreadcrumbsSoon()
      if (floatingToolbarsAskedFor != pathOf(documentId)) refreshFloatingToolbars()
    }
    // A backend selection that came before this file's tab.
    pendingBackendSelection?.let(::followBackendSelection)
  }

  /** Usages and authors show only in main editors: `CodeVisionHost.isEditorApplicable`. */
  private fun ShownMarks.withoutCodeVision() = without(RawKind.CODE_VISION)

  private fun publishDiffIcons(documentId: RdDocumentId, icons: Map<String, List<GutterIcon>>) {
    val gone = diffIconSides[documentId].orEmpty() - icons.keys
    if (icons.isEmpty() && gone.isEmpty()) return
    diffIconSides[documentId] = icons.keys
    mutableState.update { it.copy(diffIcons = it.diffIcons - gone + icons) }
  }

  private fun publishDiffMarks(
    documentId: RdDocumentId,
    marks: Map<String, List<RawHighlight>>,
    scheme: EditorScheme,
  ) {
    val gone = diffMarkSides[documentId].orEmpty() - marks.keys
    if (marks.isEmpty() && gone.isEmpty()) return
    diffMarkSides[documentId] = marks.keys
    mutableState.update { state ->
      state.copy(
        diffMarks =
          state.diffMarks - gone + marks.mapValues { DiffMarks.toHighlights(it.value, scheme) },
      )
    }
  }

  private fun publishConsole(documentId: RdDocumentId) {
    val text = consoles.text(documentId) ?: return
    val id = requireNotNull(consoles.kernelEditorId(documentId))
    val scheme = mutableState.value.scheme
    val highlights =
      if (scheme == null) emptyList()
      else
        documentHighlights[documentId]
          ?.inOrder(text.length) { true }
          .orEmpty()
          .map { it.toHighlight(scheme) }
          .sortedWith(Highlight.DRAWING_ORDER)
    val console =
      ConsoleText(
        text,
        highlights,
        softWrapChoices[shownEditor(documentId)],
        tabSizes[documentId] ?: IndentGuides.TAB_SIZE,
      )
    mutableState.update { it.copy(consoles = it.consoles + (id to console)) }
  }

  /** Where [path]'s tab goes; a file opened some other way goes last. */
  private fun tabIndex(path: String): Int =
    tabOrder.indexOf(path).let { if (it < 0) Int.MAX_VALUE else it }

  /**
   * `EditorWindow.addComposite`: [path] goes into [tabOrder] right after the selected editor, or at
   * the end with [EditorTabsOptions.opensAtTheEnd] or without a selected one.
   */
  private fun insertAfterSelected(path: String) {
    val state = mutableState.value
    val selected = state.selectedEditor.takeIf { !state.splitters.options.opensAtTheEnd }
    tabOrder -= path
    tabOrder.add(indexForNewTab(tabOrder, selected), path)
  }

  private fun recordPath(backendId: Int, path: String) {
    documentPaths[backendId] = path
    publishEditorStrips()
    sideClaims.keys.forEach(::publishPreviews)
    mutableState.update { state ->
      val editors =
        state.embeddedEditors.mapValues { (_, file) ->
          if (file.path == "document-$backendId") file.copy(path = path) else file
        }
      state.copy(embeddedEditors = editors)
    }
  }

  /**
   * Gives the editor of a file the backend opened itself its [path], e.g. `document-938` becomes
   * `/…/smoke/src/demo/Other.java`.
   */
  private fun nameDocument(backendId: Int, path: String) {
    recordPath(backendId, path)
    unnamedComposites.remove(backendId)?.let { compositeIds[path] = it }
    // The placeholder's tab keeps its position.
    val unnamed = "document-$backendId"
    if (unnamed !in tabOrder && path !in tabOrder) insertAfterSelected(path)
    renameTab(unnamed, path)
    // A restored file goes to its saved place, which its placeholder didn't know.
    mutableState.update { state ->
      state.copy(editors = state.editors.sortedBy { tabIndex(it.path) })
    }
    // After the rename: the restored caret is published under the path, onto the renamed editor.
    restoreCaretOnceNamed(backendId, path)
    textMayBeThere(path)
    pendingBackendSelection?.let(::followBackendSelection)
  }

  /**
   * The file got another name or folder: its tab, caret and scroll place stay, as IntelliJ's belong
   * to the `VirtualFile`. What is typed goes to the backend's document either way.
   */
  private fun followPath(fileId: RdFileIdNew, properties: RdFileProperties) {
    val old = documentPaths[fileId.backendId] ?: return
    val path = properties.path
    // An open request can name a file by its URL.
    if (path == old || "://" in old) return
    // shortcut: a file that took an open file's place waits for its next update; order the updates
    // if two open files ever swap names.
    if (path in tabOrder) return log("Renamed to a path that is open: file ${fileId.backendId}")
    log("File ${fileId.backendId} has another path")
    tabUrls.remove(old)
    vfsUrl(properties.protocol, path)?.let { tabUrls[path] = it }
    renameTab(old, path)
    recentPlaces.renamed(old, path)
    if (editedPath == old) editedPath = path
    if (physicalStructurePath == old) physicalStructurePath = path
    recordPath(fileId.backendId, path)
    savedTexts.renamed(old, path)
    if (path !in tabOrder) return
    refreshBreadcrumbsSoon()
    // Another ending can mean another type.
    fetchTabIcon(lifetime, fileId, path)
    saveEditorsSoon()
  }

  /** The open file [old] is [new] from now on, in everything that finds a tab by its path. */
  private fun renameTab(old: String, new: String) {
    if (new in tabOrder) tabOrder -= old else tabOrder.replaceAll { if (it == old) new else it }
    compositeIds.rename(old, new)
    pictureEditorIds.rename(old, new)
    caretsToRestore.rename(old, new)
    whenEditable.rename(old, new)
    scrollsToRestore.rename(old, new)
    caretsRestored.rename(old, new)
    if (caretsToMakeVisible.remove(old)) caretsToMakeVisible += new
    windowComposites.renameTabs(old, new)
    windowCaretsToRestore.renameTabs(old, new)
    caretsFromTop.renameTabs(old, new)
    svgEditors.values.forEach { if (it.path == old) it.path = new }
    paintedEditors.values.forEach { if (it.path == old) it.path = new }
    diffPanels.rename(old, new)
    mutableState.update { it.withRenamedFile(old, new) }
  }

  /**
   * The colours of each open file's tab (`ThinClientEditorTabColorProvider`): the name's from the
   * version control, the background's from the file's scope (Settings | Appearance | File Colors).
   * The backend sends them again when they change.
   */
  private fun followTabColors(model: EditorTabsModel, solutionLifetime: Lifetime) {
    model.activeTabsColorInfo.view(solutionLifetime) { colorLifetime, documentId, info ->
      info.foregroundColor.advise(colorLifetime) {
        setTabColors(
          documentId,
          TabColors(
            it?.externalName,
            info.scope?.color?.let { color -> color.toLong() and 0xFFFFFFFFL },
            info.scope?.colorName,
          ),
        )
      }
      colorLifetime.onTermination { setTabColors(documentId, TabColors()) }
    }
  }

  private fun setTabColors(documentId: RdDocumentId, colors: TabColors) {
    if (colors == TabColors()) tabColors.remove(documentId) else tabColors[documentId] = colors
    val path = filePathOf(documentId) ?: return
    mutableState.update { state ->
      if (state.editors.none { it.path == path && it.tabColors != colors }) state
      else
        state.copy(
          editors = state.editors.map { if (it.path == path) it.copy(tabColors = colors) else it },
        )
    }
  }

  private fun pathOf(documentId: RdDocumentId): String {
    val fileId = (documentId as? RdDocumentIdWithFileId)?.fileId as? RdFileIdNew
    return filePathOf(documentId) ?: "$UNNAMED${fileId?.backendId ?: documentId.hashCode()}"
  }

  /** The path of [documentId]'s file; null when it has none or the backend hasn't named it yet. */
  private fun filePathOf(documentId: RdDocumentId): String? {
    val fileId = (documentId as? RdDocumentIdWithFileId)?.fileId as? RdFileIdNew
    return fileId?.let { documentPaths[it.backendId] }
  }

  internal fun log(message: String) {
    val line = "${LocalTime.now().format(TIME)} $message"
    println(line)
    mutableLogLines.update { (it + line).takeLast(200) }
  }

  internal fun fail(failure: Throwable, connectionLost: Boolean = false) {
    // Without its lifetime the connection was closed on purpose.
    if (connectionLost && !connection.lifetime.isAlive) log("Connection closed")
    else {
      log("FAILED: $failure")
      failure.printStackTrace()
    }
    updateConnection {
      it.copy(
        failure = failure.toString(),
        connectionLost = if (connectionLost) failure.toString() else it.connectionLost,
      )
    }
  }

  /** A highlighter before style resolution, so a scheme change can restyle it. */
  internal data class RawHighlight(
    val id: Long,
    val start: Int,
    val end: Int,
    val layer: Int,
    val keyChains: List<List<String>>,
    val gutterIconPaths: List<String>,
    val info: HighlightInfo?,
    val thinErrorStripeMark: Boolean,
    /** The rd model's class, e.g. `SyntaxHighlighterModel`; for [RawKind.TEMPLATE] and the dump. */
    val modelName: String,
    /**
     * A `CustomStyleHighlighterModel`'s own styles, e.g. the colours of ANSI console output. Like
     * JetBrains Client (`FrontendCustomStyleHighlighterModelHandler`), they replace the key lookup.
     */
    val lightStyle: TextStyle? = null,
    val darkStyle: TextStyle? = null,
    /** A diff change mark; [DiffMarks.toHighlights] gives it its colour. */
    val diffMark: DiffMark? = null,
    /** The gutter mark's icon and click actions, when it has an icon. */
    val gutterIcon: GutterIcon? = null,
    /** A VCS change marker's `type` ([ChangeMarkers.MODIFIED], …); null for other highlighters. */
    val changeType: Byte? = null,
    /** A fold region (id, range, expanded = !collapsedByDefault); null for other highlighters. */
    val fold: FoldRegion? = null,
    /** From the editor's own markup ([ShownEditor.source]); see [Highlight.editorMarkup]. */
    val editorMarkup: Boolean = false,
    /** See [Highlight.link]. */
    val link: Boolean = false,
    /** See [Highlight.hint]. */
    val hint: InlineHint? = null,
    /** See [Highlight.codeVision]. */
    val codeVision: CodeVisionEntry? = null,
    /** The colour's key chain and the width of a [Highlight.gutterFill]. */
    val gutterFill: Pair<List<String>, Int>? = null,
    /** [GutterFill.markupKey]. */
    val fillMarkupKey: String = "",
    /** See [Highlight.visibleIfFolded]. */
    val visibleIfFolded: Boolean = false,
  ) {
    fun toHighlight(scheme: EditorScheme): Highlight {
      val style = (if (scheme.isDark) darkStyle else lightStyle) ?: scheme.style(keyChains)
      return Highlight(
        id,
        start,
        end,
        layer,
        style,
        info,
        // FrontendDefaultHighlighterModelHandler.initialize: a problem's mark has its severity's
        // stripe color, e.g. a "never used" the warnings' orange, not its own key's yellow.
        changeType?.let { type ->
          ChangeMarkers.stripeKey(type)?.let { scheme.style(listOf(listOf(it))).errorStripeColor }
        }
          ?: SEVERITY_ATTRIBUTES[info?.severityId]?.let {
            scheme.style(listOf(listOf(it))).errorStripeColor
          }
          ?: style.errorStripeColor,
        thinErrorStripeMark,
        editorMarkup = editorMarkup,
        link = link,
        visibleIfFolded = visibleIfFolded,
        hint = hint,
        codeVision = codeVision,
        gutterFill =
          gutterFill?.let { (keys, maxWidth) ->
            val fill = scheme.style(listOf(keys))
            (fill.background ?: fill.foreground)?.let {
              GutterFill(it, maxWidth, id, fillMarkupKey)
            }
          },
      )
    }

    fun movedBy(shift: Int): RawHighlight =
      if (shift == 0) this
      else
        copy(
          start = start + shift,
          end = end + shift,
          gutterIcon = gutterIcon?.copy(offset = start + shift),
        )

    /** Where it is after [edits]. */
    fun shifted(edits: List<EditSession.TextEdit>): RawHighlight {
      if (edits.isEmpty()) return this
      // FrontendInlayModelAdapter turns InlayModel.setConsiderCaretPositionOnDocumentUpdates off:
      // at
      // a hint, text goes behind `e1:` and before `: int`, whatever the caret's side. Blank text
      // goes
      // to the other side (FrontendInlayDocumentWatcher.documentChanged).
      // Every edit for every highlight, e.g. 3000 x 12000: no object per step.
      var newStart = start
      var newEnd = end
      for (edit in edits) {
        if (
          hint != null &&
            newStart == edit.offset &&
            (hint.relatesToPrecedingText || hint.atLineEnd) == edit.blank
        )
          continue
        val shiftedStart = edit.shiftedStart(newStart, newEnd)
        newEnd = edit.shiftedEnd(newStart, newEnd, shiftedStart)
        newStart = shiftedStart
      }
      if (newStart == start && newEnd == end) return this
      // As in IntelliJ, the icon belongs to its highlighter (RangeHighlighterImpl).
      return copy(
        start = newStart,
        end = newEnd,
        gutterIcon = gutterIcon?.copy(offset = newStart),
      )
    }
  }

  private fun publishSeverities(sent: List<HighlightSeverityModel>) {
    if (sent.isEmpty()) return
    val severities =
      sent
        .map {
          HighlightSeverity(
            it.id,
            it.value,
            it.icon?.let(::iconPaths).orEmpty(),
            it.displayName,
            it.countMessageTemplate,
          )
        }
        .sortedByDescending { it.value }
    updateProblems { it.copy(severities = severities) }
  }

  /** The scheme [theme] brings along, once the backend has sent it. */
  private fun applyEditorScheme(theme: UiTheme) {
    val resolved = EditorScheme.resolve(theme.editorSchemeId, schemes) ?: return
    if (mutableState.value.scheme?.name != resolved.name) log("Color scheme ${resolved.name} ready")
    mutableState.update { it.copy(scheme = resolved) }
    documentTexts.keys.forEach(::publishDocument)
    for (diff in textDiffs.values) {
      val editors = diff.editors(resolved)
      mutableState.update { it.copy(embeddedEditors = it.embeddedEditors + editors) }
    }
  }

  /**
   * [context] with only the Project rows that are still in the tree; null when it had rows and all
   * are gone.
   */
  private fun withPresentRows(context: ActionTimestampSetModel): ActionTimestampSetModel? {
    val rows = mutableState.value.tree.nodes
    return ActionTimestampSetModel(
      context.models.map { model ->
        if (model !is ProjectViewTimestampModel || model.paneId != PROJECT_PANE) return@map model
        val present = model.selectedNodeIds.filter { it in rows }
        if (present.isEmpty() && model.selectedNodeIds.isNotEmpty()) return null
        ProjectViewTimestampModel(model.paneId, present)
      },
    )
  }

  internal companion object {
    /** How long a Project row that moves is away at most. */
    private const val ROW_MOVES_MS = 2_000L

    /** How long the selection waits for a row that went, before its folder is selected. */
    private const val ROW_GONE_MS = 300L

    /**
     * The context JetBrains Client sends for tool window [windowId]'s focused view; null for one
     * with no context of its own (the project's then). The Project tree: the selected rows
     * [treeSelected] and the window; null without a row, as the backend would take its own Project
     * window's selection for the window's name alone, and delete what no row shows (issue 1137).
     * The Commit window's changes list: its selection as `CHANGES_VIEW_SELECTION`
     * ([ChangesViewClient.selectionJson]), null without one.
     */
    fun toolWindowContext(
      project: RdProjectId,
      windowId: String?,
      treeSelected: List<Int>,
      changesSelection: String?,
    ): ActionTimestampSetModel? =
      when (windowId) {
        PROJECT_TOOL_WINDOW ->
          if (treeSelected.isEmpty()) null
          else
            ActionTimestampSetModel(
              listOf(
                ProjectTimestampModel(project),
                NavigatablesArrayTimestampModel(emptyList()),
                ProjectViewTimestampModel(PROJECT_PANE, treeSelected),
                ControlTimestampModel(ToolWindowComponentId(project, PROJECT_TOOL_WINDOW)),
                CustomDataTimestampModel(
                  listOf(CustomDataSerialized("TOOL_WINDOW_ID", "\"$PROJECT_TOOL_WINDOW\"")),
                ),
              ),
            )
        COMMIT_TOOL_WINDOW ->
          changesSelection?.let {
            ActionTimestampSetModel(
              listOf(
                ProjectTimestampModel(project),
                CustomDataTimestampModel(
                  listOf(
                    CustomDataSerialized("TOOL_WINDOW_ID", "\"$COMMIT_TOOL_WINDOW\""),
                    CustomDataSerialized(CHANGES_VIEW_SELECTION_KEY, it),
                  ),
                ),
              ),
            )
          }
        else -> null
      }

    /** The context of [terminalLinkMenu]: the project, the links session and the link. */
    fun terminalLinkContext(project: RdProjectId, sessionId: JsonElement, linkId: Long) =
      ActionTimestampSetModel(
        listOf(
          ProjectTimestampModel(project),
          CustomDataTimestampModel(
            listOf(
              CustomDataSerialized("TerminalHyperlinksSessionId", sessionId.toString()),
              CustomDataSerialized("TerminalHyperlinkId", """{"value":$linkId}"""),
            ),
          ),
        ),
      )

    val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    const val PROJECT_PANE = "ProjectPane"

    /** `ActionPlaces.KEYBOARD_SHORTCUT`: where an action run by its shortcut comes from. */
    /** AWT's `MouseEvent.MOUSE_CLICKED`. */
    const val MOUSE_CLICKED = 500

    const val KEYBOARD_PLACE = "keyboard shortcut"
    private const val SAVE_DOCUMENT = "SaveDocument"

    /**
     * `ActionPlaces.TOUCHBAR_GENERAL`, the one place where `ActionManagerImpl` runs an action whose
     * editor isn't showing: a file that gets its edits back may be in a tab that isn't selected.
     */
    private const val BACKGROUND_TAB_PLACE = "TouchBarGeneral"

    /** How long the backend gets to write a file after it told of the save ([awaitSaved]). */
    private const val WRITE_MS = 1_000L
    private const val WRITE_CHECKS = 3
    private const val SLOW_WRITE_FACTOR = 10

    /** `ActionPlaces.EDITOR_GUTTER`, where gutter icon actions run. */
    const val GUTTER_PLACE = "ICON_NAVIGATION"

    /**
     * ActionPlaces.TOOLBAR: the change popup's toolbar (`LineStatusMarkerPopupPanel.buildToolbar`).
     */
    const val CHANGE_POPUP_PLACE = "Toolbar"
    /** ActionPlaces.EDITOR_GUTTER_POPUP. */
    const val EDITOR_GUTTER_POPUP_PLACE = "ICON_NAVIGATION_SECONDARY_BUTTON"

    /** IntelliJ's `IdeActions.ACTION_UNDO`. */
    const val UNDO_ACTION = "\$Undo"
    const val REDO_ACTION = "\$Redo"

    /** IntelliJ's `IdeActions.GROUP_MAIN_MENU`, also its place (`ActionPlaces.MAIN_MENU`). */
    const val MAIN_MENU = "MainMenu"

    /**
     * The whole main menu, inline groups included, took 110 requests on 263.7307.200
     * (docs/action-protocol.md, main menu addendum).
     */
    const val MAIN_MENU_MAX_REQUESTS = 200
    /** The Project tool window's id, e.g. in `ToolWindowComponentId`. */
    const val PROJECT_TOOL_WINDOW = "Project"
    /** The Commit tool window's id. */
    const val COMMIT_TOOL_WINDOW = "Commit"
    /** The Commit window's toolbar group, as `ChangesViewPanel` creates its toolbar. */
    const val CHANGES_TOOLBAR_GROUP = "ChangesViewToolbar.Shared"
    /** `ActionPlaces.CHANGES_VIEW_TOOLBAR`. */
    const val CHANGES_TOOLBAR_PLACE = "ChangesViewToolbar"
    /** The changes list's context menu group (`CommitChangesViewWithToolbarPanel.initPanel`). */
    const val CHANGES_POPUP_GROUP = "ChangesViewPopupMenuShared"
    /** `ActionPlaces.CHANGES_VIEW_POPUP`. */
    const val CHANGES_POPUP_PLACE = "ChangesViewPopup"

    /** Ideate's own name for the connection widget's popup; the actions there don't read it. */
    const val CONNECTION_POPUP_PLACE = "BackendControlCenter"
    /** `VcsTransferableDataKeys.CHANGES_VIEW_SELECTION`'s name, the custom data key. */
    const val CHANGES_VIEW_SELECTION_KEY = "VcsTransferableDataKeys.CHANGES_VIEW_SELECTION"
    /** How long after a main menu item ran a popup or tool window is put on it: 5 s. */
    const val MAIN_MENU_REACTION_NANOS = 5_000_000_000L
    const val NAVIGATE_MENU = "GoToMenu"
    /** The sessions of this app, for the backend's application-wide requests. */
    private val LIVE = java.util.concurrent.CopyOnWriteArraySet<ClientSession>()

    /** A `ProjectId` as JSON (`{"id": "…"}` or the bare id) → the kernel project id. */
    private fun kernelProjectIdOf(json: kotlinx.serialization.json.JsonElement): String? =
      when (json) {
        is JsonObject -> json["id"]?.jsonPrimitive?.contentOrNull
        is kotlinx.serialization.json.JsonPrimitive -> json.contentOrNull
        else -> null
      }

    /**
     * File's Settings… before Project Structure…, off macOS: ShowSettingsAction hides it only in
     * the Mac system menu (ShowSettingsAction.update, `isMacSystemMenuAction`), where the app menu
     * has it.
     */
    internal fun withSettings(
      menu: SubMenu,
      entries: List<MenuEntry>,
      isMac: Boolean,
      onClick: () -> Unit,
    ): List<MenuEntry> {
      if (isMac || menu.id != FILE_MENU) return entries
      val at = entries.indexOfFirst { it is MenuItem && it.id == SHOW_PROJECT_STRUCTURE }
      if (at < 0) return entries
      val item =
        MenuItem(
          IdeateBundle.message("menu.file.settings"),
          ActionMenus.shortcutText(SHOW_SETTINGS),
          onClick = onClick,
        )
      return entries.take(at) + item + entries.drop(at)
    }

    /** `TerminalProcessesClosingNotifier.canClose`: a minute. */
    const val TERMINATION_CONFIRMED_NANOS = 60_000_000_000
    const val FILE_MENU = "FileMenu"
    // The label of MainMenuClientItems' row and of the backend's CloseProject action.
    const val CLOSE_PROJECT_LABEL = "Close Project"
    const val CLOSE_PROJECT = "CloseProject"
    const val SHOW_NAV_BAR = "ShowNavBar"
    const val SHOW_SETTINGS = "ShowSettings"
    /** File's Project Structure…, which Settings… goes before (`FileMainSettingsGroup`). */
    const val SHOW_PROJECT_STRUCTURE = "ShowProjectStructureSettings"
    const val UNDO = "\$Undo"
    const val REDO = "\$Redo"
    /** Find in Files, which Ideate draws itself (row 28). */
    const val FIND_IN_PATH = "FindInPath"
    /** The Breakpoints dialog, which is the client's own too (`ViewBreakpointsAction`). */
    const val CONFIGURE_EDITOR_TABS = "ConfigureEditorTabs"
    const val VIEW_BREAKPOINTS = "ViewBreakpoints"
    /** Parameter Info (⌘P). */
    const val PARAMETER_INFO = "ParameterInfo"
    /** Go to Line:Column (⌘L). */
    const val GOTO_LINE = "GotoLine"
    /** File Structure (⌘F12), and its row in the Navigate menu. */
    const val FILE_STRUCTURE = "FileStructurePopup"
    const val FILE_STRUCTURE_LABEL = "File Structure"
    /** Quick Documentation (F1), and its row in the View menu. */
    const val QUICK_DOCUMENTATION = "QuickJavaDoc"
    const val QUICK_DOCUMENTATION_LABEL = "Quick Documentation"
    /** Recent Files (⌘E), and its rows in the View menu. */
    const val RECENT_FILES = "RecentFiles"
    const val RECENT_FILES_LABEL = "Recent Files"
    const val RECENT_CHANGED_FILES = "RecentChangedFiles"
    const val RECENT_LOCATIONS = "RecentLocations"
    const val RECENT_CHANGED_FILES_LABEL = "Recently Changed Files"
    /** The Switcher (⌃Tab, ⌃⇧Tab). */
    const val SWITCHER = "Switcher"
    /** `switcher.typing.debounce.interval.ms`. */
    private const val EDITED_PAUSE_MS = 3_000L
    /** `DEFAULT_UI_RESPONSE_TIMEOUT`: how long the popup waits for its first page. */
    private const val DOCUMENTATION_WAIT_MS = 300L
    /** `documentation.v2.tw.focus.invocation.timeout`, 500 ms. */
    private const val DOCUMENTATION_FOCUS_NANOS = 500_000_000L
    const val REPLACE_IN_PATH = "ReplaceInPath"

    /** How long Replace in Files waits for a file to open. */
    private const val OPEN_TO_REPLACE_MS = 15_000L

    /** How long a new file may wait for IJent, whose handshake has 30 s itself. */
    private const val IJENT_SECONDS = 30L

    /** Between two looks whether the backend knows a new file. */
    private const val FILE_KNOWN_MS = 200L

    /** How long a tab waits for its text, which else comes within some milliseconds. */
    private const val TEXT_WAIT_MS = 300L

    /** How long after a typed character a new error waits, as in JetBrains Client. */
    const val ERRORS_AFTER_TYPING_MS = 500L

    private val HighlighterElement.isError
      get() = (highlighter as? DefaultHighlighterModel)?.info?.type?.severityId == "ERROR"

    /** About two frames at 60 Hz. */
    const val MARKUP_DELAY_MS = 32L
    /** `MaximizeEditorInSplitAction`'s duration and `JBAnimator`'s easing (`CubicBezierEasing`). */
    val SPLITS_ANIMATION = 350.milliseconds
    val CSS_EASE = CubicBezierEasing(.25f, .1f, .25f, 1f)
    /** How long after an edit or caret move the open editors and carets are saved. */
    const val SAVE_DELAY_MS = 1_000L
    /** Breadcrumbs follow the caret once it rests this long, so typing doesn't ask each key. */
    const val BREADCRUMB_DELAY_MS = 300L
    /** `ide.autoscroll.from.source.delay`. */
    const val FOLLOW_DELAY_MS = 100L

    /** IntelliJ's groups behind Project's ⋮ (intellij.platform.projectView.xml). */
    const val PROJECT_VIEW_OPTIONS = "ProjectView.ToolWindow.SecondaryActions"
    val PROJECT_VIEW_GROUPS =
      setOf("ProjectView.ToolWindow.Appearance.Actions", "ProjectView.ToolWindow.Sort.Actions")
    /** `EditScopesAction`: the backend asks for the page Scopes in Settings. */
    const val EDIT_SCOPES = "ScopeView.EditScopes"
    /** How long after a toolbar action its toolbar is asked for again. */
    const val TOOLBAR_REFRESH_MILLIS = 500L

    /** `Iconable.ICON_FLAG_READ_STATUS`: the file icon with a lock when the file is read-only. */
    const val ICON_FLAG_READ_STATUS = 2

    /** The default comment keys every language's comment colors fall back to. */
    val COMMENT_KEYS = setOf("DEFAULT_LINE_COMMENT", "DEFAULT_BLOCK_COMMENT", "DEFAULT_DOC_COMMENT")
    val STRING_KEYS =
      setOf("DEFAULT_STRING", "DEFAULT_VALID_STRING_ESCAPE", "DEFAULT_INVALID_STRING_ESCAPE")

    /**
     * Severity id to the `CodeInsightColors` key whose stripe color marks it on the scrollbar
     * (ERRORS_ATTRIBUTES, WARNINGS_ATTRIBUTES, WEAK_WARNING_ATTRIBUTES and INFO_ATTRIBUTES,
     * GENERIC_SERVER_ERROR_OR_WARNING), by external name.
     */
    val SEVERITY_ATTRIBUTES =
      mapOf(
        "ERROR" to "ERRORS_ATTRIBUTES",
        "WARNING" to "WARNING_ATTRIBUTES",
        "WEAK WARNING" to "INFO_ATTRIBUTES",
        "INFO" to "INFO_ATTRIBUTES",
        "SERVER PROBLEM" to "GENERIC_SERVER_ERROR_OR_WARNING",
      )

    /** The keys of `HighlightInfoType.ELEMENT_UNDER_CARET_READ` and `ELEMENT_UNDER_CARET_WRITE`. */
    private val USAGES_AT_CARET =
      setOf("IDENTIFIER_UNDER_CARET_ATTRIBUTES", "WRITE_IDENTIFIER_UNDER_CARET_ATTRIBUTES")

    /** Text attributes key of the backend's sticky line scopes (`StickyLinesModelImpl`). */
    const val STICKY_LINE_MARKER = "STICKY_LINE_MARKER"

    private val CHOOSE_LOOKUP_ITEM =
      setOf("EditorChooseLookupItem", "EditorChooseLookupItemReplace")

    /** [toRaw] with its gutter icon's [GutterIcon.markupKey], `"$source:id"` as `highlights`. */
    fun HighlighterElement.toRaw(source: String): RawHighlight =
      toRaw().let { raw ->
        raw.copy(
          gutterIcon = raw.gutterIcon?.copy(markupKey = "$source:${highlighter.id}"),
          hint = raw.hint?.copy(markupKey = "$source:${highlighter.id}"),
          fillMarkupKey = if (raw.gutterFill != null) "$source:${highlighter.id}" else "",
          editorMarkup = source.substringBefore('#') == EDITOR_SOURCE,
        )
      }

    fun HighlighterElement.toRaw(): RawHighlight {
      val model = highlighter
      val sentHint = InlineHints.of(model)
      val keys =
        (model as? SyntaxHighlighterModel)?.textAttributesKeys
          ?: listOfNotNull(model.textAttributesKey)
      val renderer = (model as? GutterMarkHighlighterModel)?.gutterMarkRenderer
      val gutterIcon = renderer?.icon?.let(::iconPaths).orEmpty()
      return RawHighlight(
        model.id,
        model.start,
        if (sentHint == null) model.end else model.start,
        model.layer,
        sentHint?.let { listOf(it.keys) } ?: keys.map(EditorScheme::keyChain),
        gutterIcon,
        (model as? DefaultHighlighterModel)?.info?.let { info ->
          HighlightInfo(
            severityId = info.type.severityId,
            severity = info.type.severityVal ?: 0,
            description = info.description,
            toolTip = info.tooltip,
            toolId = info.toolId,
            inspectionId = info.inspectionId,
            hasQuickFixes = info.hasQuickFixes,
            suppressOnErrorStripe = info.suppressOnErrorStripe,
          )
        },
        model.isThinErrorStripeMark,
        model.javaClass.simpleName,
        (model as? CustomStyleHighlighterModel)?.lightAttributes?.toStyle(dark = false),
        (model as? CustomStyleHighlighterModel)?.darkAttributes?.toStyle(dark = true),
        when (model) {
          is DiffSideBySideChangeMarkHighlighterModel ->
            DiffMark(
              model.type,
              block = true,
              emptyRange = model.isEmptyRange,
              // PaintMode.EXCLUDED_GUTTER: a change that isn't ticked for the commit.
              gutterBackground =
                if (model.isExcluded) BackgroundType.IGNORED else BackgroundType.DEFAULT,
              hasGutterBorder = model.isExcluded,
            )
          is DiffInnerMarkHighlighterModel -> DiffMark(model.type, block = false)
          is DiffLineMarkHighlighterModel ->
            DiffMark(
              model.type,
              block = true,
              emptyRange = model.isEmptyRange,
              background = model.editorMode.backgroundType,
              gutterBackground = model.gutterMode.backgroundType,
              hasGutterBorder = model.gutterMode.borderType != BorderType.NONE,
            )
          else -> null
        },
        renderer
          ?.takeIf { gutterIcon.isNotEmpty() }
          ?.let {
            GutterIcon(
              model.start,
              gutterIcon,
              model.id,
              // shortcut: a colour's square takes no click until there is a chooser (issue 1004)
              hasLeftAction = it.leftAction != null && it.icon !is ColorIconModel,
              hasRightAction = it.rightAction != null,
              hasPopupGroup = it.popupGroup != null,
              kindWeight = GutterIcons.kindWeight(it.kind.name),
              priority = it.priority,
              hasMiddleAction = it.middleAction != null,
              isNavigatable = it.isNavigatable,
              alignment = it.alignment.name,
            )
          },
        (model as? VcsGutterMarkHighlighterModel)?.type,
        (model as? FoldingHighlighterModel)?.let {
          FoldRegion(
            it.id,
            it.start,
            it.end,
            it.placeholderText,
            expanded = !it.collapsedByDefault,
            groupId = it.groupId,
            neverExpands = it.neverExpands,
          )
        },
        link = model is HyperlinkHighlighterModel,
        // The backend sends false for the caret's usages, but IntelliJ shows them
        // (HighlightInfoType.VISIBLE_IF_FOLDED).
        visibleIfFolded =
          model.properties.isVisibleIfFolded ||
            model is OccurrenceHighlighterModel ||
            keys.any { EditorScheme.keyChain(it).first() in USAGES_AT_CARET },
        hint = sentHint?.hint,
        codeVision =
          (model as? CodeVisionHighlighterModel)?.let { CodeVisionEntry.of(it, ::iconPaths) },
        gutterFill =
          (model as? LineMarkerHighlighterModel)
            ?.takeIf { it.position == LineMarkerPosition.LEFT }
            ?.let { it.renderer as? FillingLineMarkerRendererModel }
            ?.let { fill ->
              EditorScheme.keyChain(fill.rendererTextAttributesKey) to
                (fill.maxWidth ?: Int.MAX_VALUE)
            },
      )
    }

    fun RdProjectViewItem.toNode(id: Int) =
      TreeNode(
        id = id,
        parentId = parentId,
        fragments =
          descriptor.presentation.map { fragment ->
            TextFragment(
              fragment.text,
              fragment.attributes.style,
              fragment.attributes.fgColor?.let { it.toLong() and 0xFFFFFFFFL },
            )
          },
        iconPaths = descriptor.icon?.let(::iconPaths).orEmpty(),
        hasChildren = descriptor.hasChildren,
        isDirectory = descriptor.isDirectory,
        path = descriptor.path,
        sortKey = descriptor.sortKey,
        fileStatus = descriptor.fileStatus,
        background = descriptor.scope?.color?.let { it.toLong() and 0xFFFFFFFFL },
        backgroundName = descriptor.scope?.colorName,
      )

    private val unhandledIconTypes = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun iconPaths(icon: IconModel): List<String> =
      when (icon) {
        is ImageIconModel -> {
          // A plugin's icon comes with its SVG (the client's icons jar has only the platform's).
          icon.imageSources?.let { sent ->
            IconJar.remember(
              icon.id.path,
              sent.sources.mapNotNull { source -> source.body?.let { source.path to it } }.toMap(),
            )
          }
          listOf(icon.id.path)
        }
        is RowIconModel -> icon.subNodes.flatMap(::iconPaths)
        // Layered icon (e.g. the module file): the layers paint on top of each other at the same
        // origin, as IntelliJ's LayeredIcon does. One stacked path, so every caller (tab, tree,
        // Problems, Structure) gets the whole icon without knowing about layers.
        is CompositionIconModel -> {
          val layers = icon.subNodes.mapNotNull { iconPaths(it).firstOrNull() }
          if (layers.isEmpty()) emptyList() else listOf(IconJar.layeredPath(layers))
        }
        // A project's own icon (`.idea/icon.svg`), sent as the file's bytes inside a 20 px box in
        // the project widget's popup: kept under a path of its own, e.g. `projectIcon/466.svg`.
        // ponytail: SVG only; a PNG project icon shows nothing until the icon jar takes bitmaps.
        is ProjectFileIconModel -> {
          val data = icon.data
          if (data != null && data.isSvg) {
            val path = "${IconJar.PROJECT_ICON_PREFIX}${data.identity}.svg"
            IconJar.remember(path, mapOf(path to data.data))
            listOf(path)
          } else emptyList()
        }
        // A picture, e.g. the IDE's own icon in the connection widget's popup: a 32×32 PNG for
        // 16×16.
        is HiDpiScaledIconModel ->
          listOf(IconJar.rememberImage(icon.wrapper.identity, icon.wrapper.body))
        // Shown until the real icon is computed; the backend sends the final one as an item update.
        is DeferredIconModel -> icon.baseIcon?.let(::iconPaths).orEmpty()
        // A blank slot, e.g. the visibility place in a Structure row's icon.
        is EmptyIconModel -> emptyList()
        // A project's avatar is drawn, not loaded from the icon jar (BackendPopups' avatarProject).
        is AvatarIconModel -> emptyList()
        // An icon with something on or around it (a badge dot, an overlay, an offset): the icon
        // itself, without the extra. E.g. a tool window button with a badge. A tint is kept.
        is BadgeIconModel -> iconPaths(icon.icon)
        is IconWithOverlayModel -> iconPaths(icon.mainIcon)
        is IndicatorIconModel -> icon.base?.let(::iconPaths).orEmpty()
        is ColorizedIconModel -> tinted(icon.color, iconPaths(icon.base))
        is OffsetIconModel -> iconPaths(icon.icon)
        is CropIconModel -> iconPaths(icon.base)
        is RotatedIconModel -> iconPaths(icon.staticNode)
        is CustomImageIconModel -> iconPaths(icon.model)
        // The colour of a line's code, in the gutter.
        is ColorIconModel ->
          listOfNotNull(icon.color.toArgb(dark = false)?.let(IconJar::colourSquare))
        else -> {
          if (unhandledIconTypes.add(icon::class.simpleName.orEmpty()))
            println("Icon type not handled yet: $icon")
          emptyList()
        }
      }
  }
}

/**
 * EditorWindow.addComposite: a new tab goes at selectedIndex + 1; no selection, or the selected one
 * not in [order], → the end.
 */
internal fun indexForNewTab(order: List<String>, selected: String?): Int {
  val selectedIndex = order.indexOf(selected ?: return order.size)
  if (selectedIndex < 0) return order.size
  return selectedIndex + 1
}

/**
 * The client's marshallers: the IDE root models, then the split-mode models (both resolve ids from
 * resource lists).
 */
/**
 * A data context naming only the project, as a Fleet RPC `DataContextId` carries it: JetBrains
 * Client's `FrontendDataContextRpcSerializer` writes an [ActionTimestampSetModel] with rd's
 * marshaller and sends the bytes as base64, e.g. `AQAAAA…`.
 */
private fun dataContextBlob(protocol: IProtocol, projectId: RdProjectId): String {
  val buffer = UnsafeBuffer(ByteArray(64))
  // A context without the connection's intern table: through it the project id would go out as
  // a number only this connection knows (`02000000`), not as text.
  ActionTimestampSetModel.write(
    SerializationCtx(protocol.serializers, protocol.identity),
    buffer,
    ActionTimestampSetModel(listOf(ProjectTimestampModel(projectId))),
  )
  return Base64.getEncoder().encodeToString(buffer.getArray().copyOf(buffer.position))
}

/**
 * An open document's `DocumentId` JSON as JetBrains Client sends it
 * (`FrontendDocumentRpcSerializer`): its [id] by rd's polymorphic writer, as base64.
 */
private fun documentIdJson(protocol: IProtocol, id: RdDocumentId): JsonObject {
  val buffer = UnsafeBuffer(ByteArray(64))
  protocol.serializers.writePolymorphic(
    SerializationCtx(protocol.serializers, protocol.identity),
    buffer,
    id,
  )
  val bytes = buffer.getArray().copyOf(buffer.position)
  return buildJsonObject { put("serializedValue", Base64.getEncoder().encodeToString(bytes)) }
}

/**
 * The VFS URL of a file the backend named [protocol] and [path], e.g. `jrt` and `/jdk!/java.base/
 * java/lang/String.class` give `jrt:///jdk!/java.base/java/lang/String.class`; null for a local
 * file, which is found by its path.
 */
internal fun vfsUrl(protocol: String, path: String): String? =
  if (protocol == "file") null else "$protocol://$path"

/**
 * The findFile request for a tab: by [url] when it has one (the backend's `RdFileIdOld` lookup goes
 * through the URL's file system, so a JDK class or a file in a jar is found), else by [path], which
 * the backend looks up on the local file system only.
 */
internal fun findFileParams(
  path: String,
  url: String?,
  forceVfsRefresh: Boolean = false,
): RdFindFileParams {
  val protocol = url?.substringBefore("://", "")?.takeIf { it.isNotEmpty() }
  return if (protocol == null) RdFindFileParams(null, path, false, forceVfsRefresh)
  else
    RdFindFileParams(RdFileIdOld(protocol, url.substringAfter("://")), null, false, forceVfsRefresh)
}

/** The bytes of a file as its document has them: no byte order mark, lines end with `\n`. */
internal fun documentText(content: ByteArray): String =
  content.decodeToString().removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')

/** The editor of the Diagrams plugin. */
private const val DIAGRAM_EDITOR_PROVIDER = "UmlEditorProvider"

/** `idea.max.intellisense.filesize`: larger files have no colours in IntelliJ either. */
internal const val MAX_PREVIEW_BYTES = 2_500_000L
private const val PREVIEW_MS = 10_000L

/** With a tab for the picture at [path], still loading, at its place among the tabs. */
internal fun SessionState.withPicture(path: String, tabIndex: (String) -> Int): SessionState {
  val tab = EditorFile(path, "", emptyList(), emptyList())
  return copy(
    editors = (editors.filterNot { it.path == path } + tab).sortedBy { tabIndex(it.path) },
    pictures = pictures + (path to PictureFile.Loading),
    selectedEditor = selectedEditor ?: path,
  )
}

/**
 * This state without [path]'s editor tab; when it was the selected one, the tab chosen by
 * [tabToSelectAfterClose] is.
 */
internal fun SessionState.withoutEditor(path: String): SessionState {
  if (editors.none { it.path == path }) return this
  val before = settled()
  val windows = before.splitters.windowsWith(path)
  val closed =
    before.withSplitters(
      windows.fold(before.splitters) { splitters, window -> splitters.closeTab(window.id, path) },
    )
  // Another file is selected, e.g. one whose text hasn't come yet.
  val selected = if (selectedEditor == path) closed else closed.withSelected(selectedEditor)
  return selected.withoutTexts(path)
}

private fun SessionState.withSelected(path: String?) = copy(selectedEditor = path)

/**
 * `EditorWindow.computeIndexToSelect`: the tab that is selected after the selected one at
 * [closedIndex] in [paths] closes, by the [rule]. Without the one it names it is the left
 * neighbour, or for the first tab the next one. Null when it was the only tab.
 */
internal fun tabToSelectAfterClose(
  paths: List<String>,
  closedIndex: Int,
  rule: TabAfterClosing = TabAfterClosing.LEFT,
  lastUsed: List<String> = emptyList(),
): String? {
  val left = paths.getOrNull(closedIndex - 1)
  val right = paths.getOrNull(closedIndex + 1)
  val named =
    when (rule) {
      TabAfterClosing.LEFT -> left
      TabAfterClosing.RIGHT -> right
      TabAfterClosing.LAST_USED -> lastUsed.lastOrNull { it in paths && it != paths[closedIndex] }
    }
  return named ?: left ?: right
}

/**
 * A usage as a popup row: its line trimmed, the usage's place in it. [RdMergeableUsage] carries the
 * line and column (0-based); a plain [RdUsageBase] doesn't, and its row then has no match.
 */
internal fun usageRow(usage: RdUsageBase): UsageRow {
  val fileName =
    usage.groups.lastOrNull { it.groupingRuleId.endsWith(".FileGroupingRule") }?.text.orEmpty()
  val text = usage.text.trim()
  val position =
    (usage as? RdMergeableUsage)?.position ?: return UsageRow(usage.index, fileName, 0, text, 0, 0)
  val column = position.column - (usage.text.length - usage.text.trimStart().length)
  val end = column + usage.endOffset - usage.startOffset
  return if (column >= 0 && end <= text.length) {
    UsageRow(usage.index, fileName, position.line + 1, text, column, end)
  } else {
    UsageRow(usage.index, fileName, position.line + 1, text, 0, 0)
  }
}

/** The backend's HTML title ("<b>Method</b>&nbsp;<b>twice(int)</b>…") as plain text. */
internal fun plainText(html: String): String =
  html
    .replace(Regex("<[^>]*>"), "")
    .replace("&nbsp;", " ")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&amp;", "&")

/**
 * [registered] (the connection's `registerActions`) to the app-wide keymap and to this session's
 * [actionSearch]. Every project's session on one connection advises the same signal, and rd refuses
 * a handler equal to one it already has ("Duplicate handler"). `KeymapShortcuts::backendRegistered`
 * is equal in every session, so the second project's session failed in createModels and its window
 * stayed blank (row 114); the keymap gets a new handler each time.
 */
internal fun adviseActionRegistrations(
  registered: ISource<List<ActionRegistrationModel>>,
  lifetime: Lifetime,
  actionSearch: ActionSearch,
) {
  // The lambda must capture something: a lambda that captures nothing is one shared instance and
  // as much a duplicate as the function reference.
  registered.advise(lifetime) { actions ->
    if (lifetime.isAlive) KeymapShortcuts.backendRegistered(actions)
  }
  registered.advise(lifetime, actionSearch::backendRegistered)
}

/**
 * Whether a solution the backend added is the one Ideate shows: the [wanted] project's (paths
 * compared without a trailing `/`), or with none wanted the first one, while none is [showing].
 */
internal fun isShownProject(wanted: String?, hostPath: String?, showing: Boolean): Boolean =
  !showing && (wanted == null || hostPath?.trimEnd('/') == wanted.trimEnd('/'))

/** [entries] with [after] run after each item's own click, also inside submenus. */
internal fun afterEach(entries: List<MenuEntry>, after: () -> Unit): List<MenuEntry> =
  entries.map { entry ->
    when (entry) {
      is MenuItem ->
        entry.copy(
          onClick = {
            entry.onClick()
            after()
          },
        )
      is SubMenu -> entry.copy(entries = afterEach(entry.entries, after))
      else -> entry
    }
  }

/** The Fleet RPC service behind the welcome project's editor buttons (`featureButtonOnClick`). */
private const val WELCOME_FEATURE_API =
  "com.intellij.platform.ide.nonModalWelcomeScreen.rightTab.WelcomeScreenFeatureApi"

/** IntelliJ's welcome project (IdeaHome), which the backend opens when no project was given. */
internal fun isWelcomeProject(solution: Solution?): Boolean =
  solution?.welcomeScreenProject?.valueOrNull != null

/**
 * Queues [action] on the rd thread unless the session has stopped. After [ClientSession.stop] the
 * screen stays up while Ideate reconnects, and the rd thread is gone (`SingleThreadScheduler` ends
 * with the session's lifetime). A tap then has nothing to reach, so it is dropped and logged rather
 * than thrown into the UI as "Task … rejected from … [Terminated …]".
 */
internal fun IScheduler.queueUnlessStopped(log: (String) -> Unit, action: () -> Unit): Boolean =
  try {
    queue(action)
    true
  } catch (stopped: RejectedExecutionException) {
    log("Session stopped; dropped an action")
    false
  }

/**
 * Queues [action]; [dropped] runs when the scheduler has stopped or [action] throws ([fail] gets
 * the failure), so a shortcut waiting for its answer always gets one (rows 137, 151).
 */
internal fun IScheduler.queueOrDrop(
  log: (String) -> Unit,
  fail: (Throwable) -> Unit,
  dropped: () -> Unit,
  action: () -> Unit,
) {
  val queued =
    queueUnlessStopped(log) {
      runCatching(action).onFailure { failure ->
        fail(failure)
        dropped()
      }
    }
  if (!queued) dropped()
}

/**
 * [entries] with the changes list's Show Diff running [showDiff]. JetBrains Client's action finds
 * the list's preview (`ShowEditorDiffPreviewActionProvider`); the backend, asked by id, doesn't,
 * and opens a "Diff" tab per file.
 */
internal fun withDiffPreview(entries: List<MenuEntry>, showDiff: () -> Unit): List<MenuEntry> =
  entries.map { entry ->
    if (entry is MenuItem && entry.id == "Diff.ShowDiff") entry.copy(onClick = showDiff) else entry
  }

/**
 * Whether a document whose text controls are of [kinds] gets a file tab. As in JetBrains Client,
 * only an EditorTab control makes one. A new diff side's document gets its full text from the
 * backend before its `kind Diff` control arrives (a viewer switch or a reopened diff tab, seen live
 * in row 96); publishing that text must not make a `document-NNNN` tab.
 */
internal fun opensFileTab(kinds: Collection<TextControlLocation>): Boolean =
  TextControlLocation.EditorTab in kinds

/**
 * The documents [patch] changes: by a text change, or by a caret or selection change of one of the
 * document's text controls (its `KernelAwareTextControlId.documentId`), e.g. a diff side's caret
 * that the backend puts on the first change. Each document once, in order.
 */
internal fun patchDocuments(patch: RdPatch): Set<RdDocumentId> =
  patch.changes
    .mapNotNull { change ->
      when (change) {
        is RdDocumentChangeBase -> change.documentId
        is RdSelectionChangeBase -> (change.editorId as? KernelAwareTextControlId)?.documentId
        else -> null
      }
    }
    .toCollection(LinkedHashSet())

/**
 * IntelliJ's `LightBulbUtil.getIcon` for a list with these kinds (separators left out): the red
 * quick-fix bulb when an error fix is listed, else the intention bulb; null for an empty list.
 */
internal fun bulbIcon(kinds: List<RdPopupMenuItemKind>): String? =
  when {
    kinds.isEmpty() -> null
    RdPopupMenuItemKind.ErrorFix in kinds -> "expui/codeInsight/quickfixBulb.svg"
    else -> "expui/codeInsight/intentionBulb.svg"
  }

/**
 * Records [compositeId] as [path]'s composite. The backend's newest composite for a file wins (row
 * 112: it made composite 29 for Main.java while 24 was still recorded); when it ends, the newest of
 * the file's others in [live] takes its place.
 */
internal fun <K> MutableMap<K, RdFileEditorCompositeId>.recordComposite(
  path: K,
  compositeId: RdFileEditorCompositeId,
  compositeLifetime: Lifetime,
  live: MutableSet<RdFileEditorCompositeId>,
) {
  live += compositeId
  this[path] = compositeId
  compositeLifetime.onTermination {
    live -= compositeId
    // A renamed file has another path by now.
    val key = entries.firstOrNull { it.value == compositeId }?.key ?: return@onTermination
    // A file open in two parts of the window: the other part's composite still shows it.
    val other = live.lastOrNull { it.fileId == compositeId.fileId }
    if (other == null) remove(key) else this[key] = other
  }
}

/**
 * `FrontendTrafficLightRenderer.fillDaemonCodeAnalyzerErrorsStatus`: the backend's daemon model of
 * a document as the counter shows it. No state yet is "Loading solution components";
 * `IN_PROGRESS_GLOBAL` counts as finished and `INVALIDATED` as running, as the client maps them.
 */
internal fun daemonStatus(
  state: BackendDaemonStateEnum?,
  message: String?,
  heavyProcess: HeavyProcessTypeModel?,
): DaemonStatus =
  when (state) {
    null -> DaemonStatus()
    BackendDaemonStateEnum.INVALIDATED,
    BackendDaemonStateEnum.IN_PROGRESS_LOCAL -> DaemonStatus(AnalysisState.RUNNING, "")
    BackendDaemonStateEnum.HIDDEN,
    BackendDaemonStateEnum.IN_PROGRESS_GLOBAL,
    BackendDaemonStateEnum.UP_TO_DATE -> DaemonStatus(AnalysisState.FINISHED, "")
    BackendDaemonStateEnum.UNSUPPORTED ->
      DaemonStatus(AnalysisState.OFF, IdeateBundle.message("problems.daemon.unsupported"))
    BackendDaemonStateEnum.DISABLED -> DaemonStatus(AnalysisState.OFF, message.orEmpty().trimEnd())
    BackendDaemonStateEnum.SUSPENDED ->
      DaemonStatus(
        AnalysisState.PAUSED,
        message ?: IdeateBundle.message("problems.daemon.suspended"),
        // HeavyProcessLatch.Type.toString (heavyProcess.type.* in DaemonBundle)
        when (heavyProcess) {
          null -> null
          HeavyProcessTypeModel.INDEXING -> IdeateBundle.message("problems.daemon.heavy.indexing")
          HeavyProcessTypeModel.SYNCING -> IdeateBundle.message("problems.daemon.heavy.syncing")
          HeavyProcessTypeModel.PROCESSING ->
            IdeateBundle.message("problems.daemon.heavy.processing")
        },
      )
  }

/**
 * The open project to show after the shown one at [closedPath] was closed, or null for none.
 *
 * When the connection dies every project's lifetime ends too, which looks like a user closing the
 * shown project; switching then built a session on the dead connection (row 144). The connection's
 * lifetime is the protocol's, the parent of every solution lifetime, and rd marks a parent not
 * alive before it ends its children, so [sessionAlive] is already false in their termination. The
 * session's own lifetime covers [ClientSession.stop] of a session on a shared connection.
 */
internal fun projectAfterShownClosed(
  sessionAlive: Boolean,
  openPaths: Collection<String>,
  closedPath: String?,
): String? = if (sessionAlive) openPaths.firstOrNull { it != closedPath } else null

/** The Evaluate field's history (`XWatchesViewImpl`). */
/** What the highlights of an editor's own markup are kept under, see `ShownEditor.source`. */
private const val EDITOR_SOURCE = "editor"

internal const val RUN_TO_CURSOR = "RunToCursor"
internal const val FORCE_RUN_TO_CURSOR = "ForceRunToCursor"
internal const val EVALUATE_EXPRESSION = "EvaluateExpression"
internal const val SMART_STEP_INTO = "SmartStepInto"
internal const val RESET_FRAME = "Debugger.PopFrame"

/** `TargetElementUtilBase.adjustOffset`: right behind a name still means the name. */
internal fun onIdentifier(text: String, offset: Int): Int {
  fun isIdentifier(at: Int) = text.getOrNull(at)?.let { it.isLetterOrDigit() || it in "_$" } == true
  return if (!isIdentifier(offset) && isIdentifier(offset - 1)) offset - 1 else offset
}

private val EVALUATE_HISTORY = EvaluationMode.EXPRESSION.historyId

/** The history of the field in a watch's row (`WatchInplaceEditor`). */
private const val WATCH_HISTORY = "watch"

/** The same for `InlineWatchInplaceEditor`. */
private const val INLINE_WATCH_HISTORY = "inlineWatch"

/** The history of the field for a new value (`SetValueInplaceEditor`). */
private const val SET_VALUE_HISTORY = "setValue"
