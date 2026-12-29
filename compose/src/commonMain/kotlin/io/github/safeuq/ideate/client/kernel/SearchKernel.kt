package io.github.safeuq.ideate.client.kernel

import com.jetbrains.rd.ide.model.FleetRpcModel
import com.jetbrains.rd.ide.model.FleetTransportMessage
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.reactive.IScheduler
import com.jetbrains.rhizomedb.DbContext
import com.jetbrains.rhizomedb.EID
import com.jetbrains.rhizomedb.Entity
import fleet.kernel.DurableEntityType
import fleet.kernel.DurableRef
import fleet.kernel.FrontendPart
import fleet.kernel.change
import fleet.kernel.db
import fleet.kernel.rebase.DefaultInstructionSet
import fleet.kernel.rebase.FollowerTransactorMiddleware
import fleet.kernel.rebase.RemoteKernel
import fleet.kernel.rebase.clientClock
import fleet.kernel.rebase.shared
import fleet.kernel.rebase.withRebaseLoop
import fleet.kernel.ref
import fleet.kernel.rete.withRete
import fleet.kernel.withTransactor
import fleet.rpc.ParameterDescriptor
import fleet.rpc.RemoteApi
import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import fleet.rpc.RpcSignature
import fleet.rpc.client.RpcInterceptor
import fleet.rpc.client.proxy.ServiceProxy
import fleet.rpc.client.proxy.serviceProxy
import fleet.rpc.client.rpcClient
import fleet.rpc.core.InstanceId
import fleet.rpc.core.RpcMessage
import fleet.rpc.core.Transport
import fleet.rpc.core.TransportMessage
import fleet.util.CompressedVectorClock
import fleet.util.UID
import fleet.util.WithoutCausalityContextElement
import io.github.safeuq.ideate.client.session.FleetRpc
import io.github.safeuq.ideate.client.session.TextScopes
import io.github.safeuq.ideate.client.session.queueUnlessStopped
import io.github.safeuq.ideate.client.session.terminal.TerminalHyperlinksDocument
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Search Everywhere's backend (docs/feature-parity-plan.md, section 5): JetBrains' own Fleet RPC
 * client over Ideate's rd connection, next to Ideate's hand-written
 * [io.github.safeuq.ideate.client.session.FleetRpc], and a local Rhizome database kept in step with
 * the backend's, as JetBrains Client's `FrontendKernelService` does. A search needs a session
 * entity in that shared database; the backend looks it up for every item.
 *
 * Callbacks come on a background thread.
 */
class SearchKernel
private constructor(
  private val kernelProjectId: String,
  private val dataContext: String,
  private val log: (String) -> Unit,
) :
  io.github.safeuq.ideate.client.session.SearchBackend,
  io.github.safeuq.ideate.client.session.changes.ChangesBackend {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  /** The database's coroutine context (without its job) and the services, once connected. */
  private val ready = CompletableDeferred<Connected>()

  private class Connected(
    val context: CoroutineContext,
    val search: SearchApi,
    val buildTree: BuildTreeApi,
    val changeLists: ChangeListsApi,
    val changesView: ChangesViewApi,
    val changesDiff: ChangesViewDiffApi,
    val inclusion: ChangesViewInclusionModelApi,
    val partialChanges: PartialChangesApi,
    val languages: LanguageCustomizationApi,
    val findInFiles: FindInFilesApi,
    val modules: DebuggerJsonApi,
    val scopes: DebuggerJsonApi,
    val fileChooser: DebuggerJsonApi,
    val debugger: DebuggerJsonApi,
    val breakpointTypes: DebuggerJsonApi,
    val breakpointApi: DebuggerJsonApi,
    val dependentBreakpoints: DebuggerJsonApi,
    val structureTree: DebuggerJsonApi,
    val recentFiles: DebuggerJsonApi,
    val gitWidget: DebuggerJsonApi,
    val gitRepositories: DebuggerJsonApi,
    val gitUiSettings: DebuggerJsonApi,
    val gitIncomingOutgoing: DebuggerJsonApi,
    val remoteTopics: RemoteTopicApi,
    val credentialStore: DebuggerJsonApi,
    val terminalHyperlinks: DebuggerJsonApi,
    val terminalHyperlinksSession: DebuggerJsonApi,
    val ijentDeploy: DebuggerJsonApi,
    val terminalProjectOptions: DebuggerJsonApi,
    val terminalExecOptions: DebuggerJsonApi,
    val terminalTabsStorage: DebuggerJsonApi,
    val terminalPorts: DebuggerJsonApi,
    val debugSessions: DebugApis,
  )

  /** The popup's session, created with its first search and deleted when the popup closes. */
  private val session = SessionSlot<DurableRef<SearchSessionEntity>>()
  private val sessionLock = kotlinx.coroutines.sync.Mutex()

  /**
   * The backend's `SeSortedProviderIds` JSON, asked once per session (see [availableProviderIds]).
   */
  @Volatile private var sortedProviderIds: JsonElement? = null

  /**
   * Streams the items of [providerIds] for [query], as `SeItemData` JSON, as `SeRemoteApi.getItems`
   * (shared/src/impl/SeRemoteApi.kt); [isAllTab] for the All tab, [filter] the tab's
   * `SeFilterState` JSON. Cancel the job to stop it, e.g. when the query changes. [onEnd] comes
   * when every provider has finished.
   */
  override fun search(
    providerIds: List<String>,
    isAllTab: Boolean,
    filter: JsonObject,
    query: String,
    onItem: (JsonObject) -> Unit,
    onProvider: (providerId: String, ended: Boolean) -> Unit,
    onEnd: () -> Unit,
  ): Job = inKernel { search ->
    // SeFrontendItemDataProvidersFacade: 50 items, then 50 more each time those arrived.
    val requestedCount = Channel<Int>(Channel.UNLIMITED)
    requestedCount.send(CHUNK)
    var pending = CHUNK
    search
      .getItems(
        projectId(),
        sessionJson(),
        buildJsonArray { providerIds.forEach { id -> addJsonObject { put("value", id) } } },
        isAllTab = isAllTab,
        params =
          buildJsonObject {
            put("inputQuery", query)
            put("filter", filter)
          },
        dataContextId = buildJsonObject { put("serializedValue", dataContext) },
        requestedCountChannel = requestedCount,
      )
      .collect { event ->
        if (--pending == 0) {
          pending = CHUNK
          requestedCount.send(CHUNK)
        }
        val providerId = {
          event.jsonObject["providerId"]?.jsonObject?.get("value")?.jsonPrimitive?.content ?: ""
        }
        when (event.jsonObject["type"]?.jsonPrimitive?.content) {
          "$SEARCH_PACKAGE.SeTransferItem" ->
            onItem(event.jsonObject.getValue("itemData").jsonObject)
          "$SEARCH_PACKAGE.SeTransferEnd" -> onProvider(providerId(), true)
          "$SEARCH_PACKAGE.SeTransferSkippedItem" -> onProvider(providerId(), false)
        }
      }
    onEnd()
  }

  /**
   * Opens [item] (`SeItemData` JSON from [search]) as a click on its row does; the backend opens
   * the file or runs the action. [onDone] gets whether the popup should close.
   */
  override fun choose(
    item: JsonObject,
    modifiers: Int,
    query: String,
    isAllTab: Boolean,
    onDone: (Boolean) -> Unit,
  ): Job = inKernel { search ->
    onDone(search.itemSelected(projectId(), sessionJson(), item, modifiers, query, isAllTab))
  }

  /**
   * The backend's providers as `SeSortedProviderIds` JSON (`SeRemoteApi.getAvailableProviderIds`),
   * asked once per popup session as `SeTabDelegate.initializeProviders` does, then kept.
   */
  override fun availableProviderIds(onResult: (JsonElement?) -> Unit): Job = inKernel { search ->
    val known =
      sortedProviderIds
        ?: try {
          search
            .getAvailableProviderIds(
              projectId(),
              sessionJson(),
              buildJsonObject { put("serializedValue", dataContext) },
            )
            ?.also { sortedProviderIds = it }
        } catch (failure: Exception) {
          // Soft path: the caller falls back to the tabs' own provider ids, so a failed call
          // doesn't leave the popup searching forever.
          if (failure is kotlinx.coroutines.CancellationException) throw failure
          log("Search Everywhere: getAvailableProviderIds: $failure")
          null
        }
    onResult(known)
  }

  /**
   * `SeRemoteApi.getSearchScopesInfoForProviders`, as `SeTabDelegate.getSearchScopesInfos` asks it
   * for the Text tab's filter editor. Example: `[{"value": "TextSearchContributor"}, {"scopes":
   * [{"scopeId": "…", "name": "Project Files", …}], "selectedScopeId": "…", …}]`.
   */
  override fun searchScopes(providerIds: List<String>, onResult: (JsonElement?) -> Unit): Job =
    inKernel { search ->
      val json =
        answerOrNull("scopes") {
          search.getSearchScopesInfoForProviders(
            projectId(),
            sessionJson(),
            buildJsonObject { put("serializedValue", dataContext) },
            buildJsonArray { providerIds.forEach { id -> addJsonObject { put("value", id) } } },
            isAllTab = false,
          )
        }
      if (loggedScopes.add(Unit)) log("Search Everywhere: scopes $json")
      onResult(json)
    }

  private val loggedScopes = java.util.concurrent.ConcurrentHashMap.newKeySet<Unit>()

  /**
   * `SeRemoteApi.getTypeVisibilityStatesForProviders` with `SeTypeFilterKeys.DEFAULT`, as
   * `SeTabDelegate.getTypeVisibilityStates` asks it for a target tab's type filter. Example:
   * `[{"name": "Java", "iconId": {…}, "isEnabled": true}, …]`.
   */
  override fun typeStates(providerIds: List<String>, onResult: (JsonElement?) -> Unit): Job =
    inKernel { search ->
      val json =
        answerOrNull("types") {
          search.getTypeVisibilityStatesForProviders(
            "default",
            projectId(),
            sessionJson(),
            buildJsonObject { put("serializedValue", dataContext) },
            buildJsonArray { providerIds.forEach { id -> addJsonObject { put("value", id) } } },
            isAllTab = false,
          )
        }
      if (loggedTypes.add(providerIds)) log("Search Everywhere: types $providerIds $json")
      onResult(json)
    }

  private val loggedTypes = java.util.concurrent.ConcurrentHashMap.newKeySet<List<String>>()

  /**
   * `SeRemoteApi.getDisplayNameForProviders`, as `SeTabDelegate` asks it for the All tab's
   * providers (their names in `SeAllFilterEditor`'s provider filter). Example: `[{"value":
   * "FileSearchEverywhereContributor"}, "Files", …]` or `{"FileSearchEverywhereContributor":
   * "Files"}`.
   */
  override fun providerNames(providerIds: List<String>, onResult: (JsonElement?) -> Unit): Job =
    inKernel { search ->
      val json =
        answerOrNull("provider names") {
          search.getDisplayNameForProviders(
            projectId(),
            sessionJson(),
            buildJsonObject { put("serializedValue", dataContext) },
            buildJsonArray { providerIds.forEach { id -> addJsonObject { put("value", id) } } },
          )
        }
      if (loggedNames.add(Unit)) log("Search Everywhere: provider names $json")
      onResult(json)
    }

  private val loggedNames = java.util.concurrent.ConcurrentHashMap.newKeySet<Unit>()

  /**
   * A failed scopes, types or provider names call answers null instead of nothing: the Files,
   * Classes and Symbols searches wait for the scopes and types, so a call that never answers would
   * leave them waiting forever; the All tab then shows no provider filter.
   */
  private suspend fun answerOrNull(what: String, call: suspend () -> JsonElement): JsonElement? =
    try {
      call()
    } catch (failure: Exception) {
      if (failure is kotlinx.coroutines.CancellationException) throw failure
      log("Search Everywhere: $what failed: $failure")
      null
    }

  /**
   * `IdeLanguageCustomizationApi.getPrimaryIdeLanguagesExtensions`, which `LangFindSettingsImpl`
   * asks for the type filter's masks. Asked once, then kept, as the client's settings keep them.
   */
  override fun primaryExtensions(onResult: (List<String>?) -> Unit): Job =
    inKernel("Search Everywhere") { connected ->
      val known =
        extensions
          ?: connected.languages.getPrimaryIdeLanguagesExtensions().toList().also {
            log("Search Everywhere: primary extensions $it")
            extensions = it
          }
      onResult(known)
    }

  @Volatile private var extensions: List<String>? = null

  /** Deletes the popup's session, as `SeFrontendService` does when the popup closes. */
  override fun endSession() {
    val ended = session.end() ?: return
    sortedProviderIds = null
    inKernel { _ ->
      withContext(NonCancellable) { change { shared { ended.derefOrNull()?.delete() } } }
    }
  }

  /**
   * Streams the events of the Build tree of the build with model id [uid] (`BuildTreeEvent` JSON,
   * spec 9.3) until the job is cancelled.
   */
  fun buildTreeEvents(uid: Int, onEvent: (JsonObject) -> Unit): Job =
    inKernel("Build tree") { connected ->
      connected.buildTree.getTreeEventsFlow(buildViewId(uid)).collect {
        onEvent(it.jsonObject)
      }
    }

  /** Streams `RemoteTopicApi.subscribe()`'s `RemoteTopicEventDto` JSON to [onEvent]. */
  fun remoteTopicEvents(onEvent: (JsonElement) -> Unit): Job =
    inKernel("Remote topics") { it.remoteTopics.subscribe().collect(onEvent) }

  /** Calls `CredentialStoreCallbackApi`. A failure goes to the caller: its text isn't for a log. */
  internal suspend fun callCredentialStore(method: String, arguments: List<Any?>): Any? {
    val connected = ready.await()
    return withContext(connected.context) {
      connected.credentialStore.call(method, *arguments.toTypedArray())
    }
  }

  /** The client's selection in the Build tree; the backend shows that step's output. */
  fun selectBuildNode(uid: Int, nodeId: Int?): Job =
    inKernel("Build tree") { it.buildTree.onSelectionChange(buildViewId(uid), nodeId) }

  /**
   * Streams the project's change lists (`List<ChangeListDto>` JSON) to [onLists] until the job is
   * cancelled.
   */
  override fun changeLists(onLists: (JsonElement) -> Unit): Job =
    inKernel("Changes") { it.changeLists.getChangeLists(projectId()).collect(onLists) }

  /** Streams the unversioned files (`List<FilePathDto>` JSON) to [onFiles]. */
  override fun unversionedFiles(onFiles: (JsonElement) -> Unit): Job =
    inKernel("Changes") { it.changeLists.getUnversionedFiles(projectId()).collect(onFiles) }

  /** Streams `BackendChangesViewEvent` JSON to [onEvent]. */
  override fun changesViewEvents(onEvent: (JsonElement) -> Unit): Job =
    inKernel("Changes") { it.changesView.getBackendChangesViewEvents(projectId()).collect(onEvent) }

  /** The answer to `RefreshRequested(refreshCounter)`. */
  override fun notifyRefreshPerformed(refreshCounter: Int): Job =
    inKernel("Changes") { it.changesView.notifyRefreshPerformed(projectId(), refreshCounter) }

  /** Gives the backend's commit its change lists; without them it drops the ticks of a diff. */
  override fun synchronizeInclusion(): Job =
    inKernel("Changes") { it.changesView.synchronizeInclusion(projectId()) }

  /** Streams `PartialChangesEvent` JSON, the ticks of each file's changes, to [onEvent]. */
  override fun partialChanges(onEvent: (JsonElement) -> Unit): Job =
    inKernel("Changes") { it.partialChanges.partialChanges(projectId()).collect(onEvent) }

  /**
   * Tells the backend each of [selections] (`ChangesViewDiffableSelection` JSON, or JSON null): the
   * file its diff preview shows. One that is overtaken by the next is dropped, as JetBrains Client
   * does.
   */
  override fun changesDiffSelections(selections: Flow<JsonElement>): Job =
    inKernel("Changes") { connected ->
      selections.collectLatest {
        connected.changesDiff.notifySelectionUpdated(projectId(), it)
      }
    }

  /**
   * Shows the changes list's diff preview. [selection] goes first: without one the backend opens
   * nothing, and the one from [changesDiffSelections] may still be on its way.
   */
  override fun performChangesDiff(selection: JsonElement): Job =
    inKernel("Changes") {
      it.changesDiff.notifySelectionUpdated(projectId(), selection)
      it.changesDiff.performDiffAction(projectId())
    }

  /** Checks ([included]) or unchecks [items] (`InclusionDto` JSON) for the commit. */
  override fun setIncluded(items: JsonElement, included: Boolean): Job =
    inKernel("Changes") {
      if (included) it.inclusion.add(projectId(), items)
      else it.inclusion.remove(projectId(), items)
    }

  /** The answer to `InclusionChanged`. */
  override fun notifyInclusionUpdateApplied(): Job =
    inKernel("Changes") { it.inclusion.notifyInclusionUpdateApplied(projectId()) }

  /**
   * Streams the matches of [query] in the project (`FindInFilesApi.findByModel`, at most
   * [maxUsagesCount]) as `FindInFilesResult` JSON; [onEnd] when the backend has finished. Cancel
   * the job to stop the search. In a directory that isn't there nothing is searched and
   * [onNoDirectory] is told, because the backend would search every file instead.
   */
  fun findInFiles(
    query: FindInFilesQuery,
    maxUsagesCount: Int,
    onResult: (JsonObject) -> Unit,
    onEnd: () -> Unit,
    onNoDirectory: () -> Unit,
  ): Job =
    inKernel("Find in Files") {
      val directory = query.scope is FindInFilesScope.Directory
      if (directory && !it.findInFiles.checkDirectoryExists(query.toFindModel())) {
        onNoDirectory()
        return@inKernel onEnd()
      }
      it.findInFiles
        .findByModel(query.toFindModel(), projectId(), buildJsonArray {}, maxUsagesCount)
        .collect { result -> onResult(result.jsonObject) }
      onEnd()
    }

  /** Shows every match of [query] in the backend's Find window (`FindAndReplaceServiceImpl`). */
  fun openInFindWindow(query: FindInFilesQuery, newTab: Boolean): Job =
    inKernel("Open in Find Window") {
      val file = query.scope as? FindInFilesScope.File
      val asked =
        if (file == null) query
        else query.copy(scope = file.copy(currentFileId = currentFileScope(it)))
      it.findInFiles.performFindAllOrReplaceAll(
        asked.toFindModel(inFindWindow = true),
        newTab,
        projectId(),
      )
    }

  /**
   * The scopes Find in Files offers, as `FrontendScopeChooserImpl` gets them; the backend forgets
   * their model [modelId] when the job is cancelled.
   */
  fun findScopes(modelId: String, onScopes: (TextScopes) -> Unit): Job =
    inKernel("Scopes") { findScopes(it, modelId)?.collect(onScopes) }

  private suspend fun findScopes(connected: Connected, modelId: String): Flow<TextScopes>? {
    @Suppress("UNCHECKED_CAST")
    val updates =
      connected.scopes.call(
        "createModelAndSubscribe",
        projectId(),
        modelId,
        JsonPrimitive("FIND"),
        JsonNull,
      ) as Flow<JsonElement>?
    return updates?.mapNotNull { TextScopes.from(it) }
  }

  /**
   * The backend's Scopes dialog at [scopeId]; the id of the scope chosen there, null when it was
   * cancelled. A new scope has no id yet: it comes as the next [TextScopes.selectedId] of the model
   * [modelId].
   */
  suspend fun editScopes(scopeId: String?, modelId: String): String? =
    ask("Edit Scopes") {
      it.scopes.call("openEditScopesDialog", projectId(), scopeId, modelId)
    }
      as String?

  /** Returns when the backend has asked for what [scopeId] needs, e.g. the class of a hierarchy. */
  suspend fun performScopeSelection(scopeId: String) {
    ask("Scope") { it.scopes.call("performScopeSelection", scopeId, projectId()) }
  }

  /** The backend's folder dialog at [initial]; null when it was cancelled. */
  suspend fun chooseDirectory(initial: String): String? =
    ask("Select Directory") { it.fileChooser.call("chooseDirectory", projectId(), initial) }
      as String?

  /** What the user answers in the dialog [call] opens; null, too, when the call failed. */
  private suspend fun ask(name: String, call: suspend (Connected) -> Any?): Any? {
    val connected = ready.await()
    return try {
      withContext(connected.context) { (call(connected) as Deferred<*>).await() }
    } catch (failure: Exception) {
      // The backend cancels the answer with its project; only a caller that is gone stops here.
      currentCoroutineContext().ensureActive()
      log("$name: $failure")
      null
    }
  }

  /**
   * The id of the backend's selected file as a scope. It is that file at the time of the list, so
   * the list is asked for each time.
   */
  // shortcut: known by its English name; with another language in the backend it isn't found, and
  // the file is searched as its folder with a mask.
  private suspend fun currentFileScope(connected: Connected): String? =
    withTimeoutOrNull(SCOPES_WAIT_MS) {
      findScopes(connected, FleetRpc.newUid())
        ?.first()
        ?.scopes
        ?.firstOrNull { it.name == "Current File" }
        ?.id
    }

  /** Replaces every match of [query], in the backend (`FindAndReplaceServiceImpl`). */
  fun replaceAllInFiles(query: FindInFilesQuery): Job {
    requireNotNull(query.replacement) { "Not a replace query" }
    return inKernel("Replace in Files") {
      it.findInFiles.performFindAllOrReplaceAll(query.toFindModel(), false, projectId())
    }
  }

  /** The project's modules, for the Module scope of Find in Files (`ModulesStateService`). */
  fun modules(onNames: (List<String>) -> Unit): Job =
    inKernel("Modules") {
      @Suppress("UNCHECKED_CAST")
      val events = it.modules.call("getModulesUpdateEvents", projectId()) as Flow<JsonElement>
      onNames(moduleNames(events.first().jsonObject))
    }

  /**
   * The project's breakpoints, as JetBrains Client's debugger frontend loads them:
   * `XDebuggerManagerApi.initialize` (FrontendXDebuggerManager.initCapabilities), then
   * `getBreakpoints` (FrontendXBreakpointManager). [onSet] gets the `XBreakpointsSetDto` with its
   * flows; collect them through [collect].
   */
  fun breakpoints(onSet: (JsonWithFlows) -> Unit): Job =
    inKernel("Breakpoints") {
      it.debugger.call(
        "initialize",
        projectId(),
        buildJsonObject { put("canShowImages", false) },
      )
      onSet(it.debugger.call("getBreakpoints", projectId()) as JsonWithFlows)
    }

  /**
   * Runs [block] with the debug session services and the project's id, until the connection ends. A
   * failure's message can quote the program's values, so only its type is logged.
   */
  internal fun debugSessions(
    block: suspend CoroutineScope.(DebugApis, projectId: JsonElement) -> Unit,
  ): Job =
    inKernel("Debug sessions") {
      try {
        coroutineScope { block(it.debugSessions, projectId()) }
      } catch (failure: Exception) {
        if (failure is kotlinx.coroutines.CancellationException) throw failure
        log("Debug sessions: ${failure::class.simpleName}")
      }
    }

  /** `FileSwitcherApi.getRecentFileEvents`: a kind's `RecentFilesEvent`s, until the end. */
  internal fun recentFileEvents(kind: String, onEvent: (JsonObject) -> Unit): Job =
    inKernel("Recent files") {
      @Suppress("UNCHECKED_CAST")
      val events =
        it.recentFiles.call("getRecentFileEvents", JsonPrimitive(kind), projectId())
          as Flow<JsonElement>
      events.collect { event -> onEvent(event.jsonObject) }
    }

  /** Every `GitWidgetState` for the header's branch button, for the open [file] (its JSON). */
  internal fun gitWidgetStates(file: JsonElement, onState: (JsonObject) -> Unit): Job =
    gitFlow(onState) { it.gitWidget.call("getWidgetState", projectId(), file) }

  /** Every `GitRepositoryEvent` of the project. */
  internal fun gitRepositoryEvents(onEvent: (JsonObject) -> Unit): Job =
    gitFlow(onEvent) { it.gitRepositories.call("getRepositoriesEvents", projectId()) }

  /** Every `GitInOutProjectState` of the project. */
  internal fun gitIncomingOutgoing(onState: (JsonObject) -> Unit): Job =
    gitFlow(onState) { it.gitIncomingOutgoing.call("syncState", projectId()) }

  /** Asks for all repositories again; they come through [gitRepositoryEvents]. */
  internal fun syncGitRepositories(): Job =
    inKernel("Git") { it.gitRepositories.call("forceSync", projectId()) }

  /**
   * [method] of `GitUiSettingsApi`: `setGroupingByPrefix` or `setShowTags`; the new setting comes
   * with the synced settings.
   */
  internal fun setGitUiSetting(method: String, on: Boolean): Job =
    inKernel("Git") { it.gitUiSettings.call(method, projectId(), JsonPrimitive(on)) }

  private fun gitFlow(onEach: (JsonObject) -> Unit, start: suspend (Connected) -> Any?): Job =
    inKernel("Git") { connected ->
      @Suppress("UNCHECKED_CAST")
      (start(connected) as Flow<JsonElement>).collect { onEach(it.jsonObject) }
    }

  /** `updateRecentFilesBackendState` with a `RecentFilesBackendRequest`, for this project. */
  internal fun updateRecentFiles(request: JsonObject): Job =
    inKernel("Recent files") {
      it.recentFiles.call(
        "updateRecentFilesBackendState",
        JsonObject(request + ("projectId" to projectId())),
      )
    }

  /** Collects a flow of the debugger API (a breakpoint's `state`, the events) until it ends. */
  fun <T> collect(flow: Flow<T>, onElement: (T) -> Unit): Job =
    inKernel("Breakpoints") { flow.collect(onElement) }

  /**
   * `XBreakpointTypeApi.getBreakpointTypeList` (FrontendXBreakpointTypesManager): the project's
   * breakpoint types, as `XBreakpointTypeList` JSON.
   */
  fun breakpointTypes(onList: (JsonElement) -> Unit): Job =
    inKernel("Breakpoints") {
      onList(it.breakpointTypes.call("getBreakpointTypeList", projectId()) as JsonElement)
    }

  /**
   * `XBreakpointTypeApi.getBreakpointsInfo` for lines [start]..[endInclusive] (0-based) of the file
   * [fileId] (`VirtualFileId` JSON): one `XBreakpointsLineInfo` per line, null when the backend
   * cancelled.
   */
  fun breakpointsInfo(
    fileId: JsonElement,
    start: Int,
    endInclusive: Int,
    onInfo: (JsonElement?) -> Unit,
  ): Job =
    inKernel("Breakpoints") {
      onInfo(
        it.breakpointTypes.call("getBreakpointsInfo", projectId(), fileId, start, endInclusive)
          as JsonElement?,
      )
    }

  /** `toggleLineBreakpoint` with an `XLineBreakpointInstallationRequest` JSON. */
  fun toggleLineBreakpoint(request: JsonElement, onResponse: (JsonWithFlows?) -> Unit): Job =
    inKernel("Breakpoints") {
      onResponse(
        it.breakpointTypes.call("toggleLineBreakpoint", projectId(), request) as JsonWithFlows?,
      )
    }

  /**
   * The backend's Physical structure of the selected editor's file [fileId] (`VirtualFileId` JSON),
   * as `StructureUiModelSession` asks for it: `createStructureViewModel` with a new model [id],
   * then every `TreeNodesDto` of its `nodes` flow to [onNodes] (the model DTO first to [onModel];
   * null when the backend has no editor for the file). Cancel the job to close the model:
   * `structureViewModelDisposed` follows, as `StructureTreeApi.callDisposeModel`.
   */
  fun structureViewModel(
    id: Int,
    fileId: JsonElement,
    onModel: (JsonElement?) -> Unit,
    onNodes: (JsonElement) -> Unit,
    onDeferredNodes: (JsonElement?) -> Unit = {},
  ): Job =
    inKernel("Structure") {
      val modelId = buildJsonObject { put("id", id) }
      try {
        val model =
          it.structureTree.call(
            "createStructureViewModel",
            projectId(),
            modelId,
            buildJsonObject {},
            fileId,
          ) as JsonWithFlows?
        onModel(model?.json)
        model?.flow(model.json.jsonObject["nodes"])?.collect { nodes ->
          onNodes(nodes.json)
          // A `Deferred` is a stream of one element on the wire, as in DebugSessionKernel.
          val deferred =
            nodes.flow((nodes.json as? JsonObject)?.get("deferredProviderNodes")) ?: return@collect
          onDeferredNodes(deferred.firstOrNull()?.json)
        }
      } finally {
        withContext(NonCancellable) {
          it.structureTree.call("structureViewModelDisposed", projectId(), modelId)
        }
      }
    }

  /**
   * A terminal tab's links session, as JetBrains Client's `createHyperlinksSession`:
   * `createNewSession`, then every event of [input] into `getInputEventsSink`, every event of
   * `getHyperlinkUpdatesChannel` to [onOutput] and every link id of [clicks] to
   * `handleHyperlinkClick`. Every request of [hovers] goes to `findInvisibleHyperlinks`, a newer
   * one cancelling the one before (`collectLatest`, as `installInvisibleHyperlinksOnHover`); its
   * reply goes to [onOutput] as [TerminalHyperlinksDocument.INVISIBLE_HYPERLINKS_FOUND]. Cancel the
   * job to close the session (`closeSession`).
   */
  fun terminalHyperlinks(
    input: ReceiveChannel<JsonElement>,
    clicks: ReceiveChannel<Long>,
    hovers: ReceiveChannel<JsonObject>,
    onOutput: (JsonElement) -> Unit,
    onSession: (JsonElement) -> Unit,
  ): Job =
    inKernel("Terminal links") {
      val sessionId =
        it.terminalHyperlinks.call(
          "createNewSession",
          buildJsonObject { put("projectId", projectId()) },
        ) as JsonElement
      onSession(sessionId)
      try {
        @Suppress("UNCHECKED_CAST")
        val sink =
          it.terminalHyperlinksSession.call("getInputEventsSink", projectId(), sessionId)
            as SendChannel<JsonElement>
        @Suppress("UNCHECKED_CAST")
        val updates =
          it.terminalHyperlinksSession.call("getHyperlinkUpdatesChannel", projectId(), sessionId)
            as ReceiveChannel<JsonElement>
        coroutineScope {
          launch { for (event in input) sink.send(event) }
          launch {
            for (id in clicks) it.terminalHyperlinksSession.call(
              "handleHyperlinkClick",
              projectId(),
              sessionId,
              TerminalHyperlinksDocument.clickedEvent(id),
            )
          }
          launch {
            hovers.consumeAsFlow().collectLatest { request ->
              val found =
                try {
                  it.terminalHyperlinksSession.call(
                    "findInvisibleHyperlinks",
                    projectId(),
                    sessionId,
                    request,
                  ) as JsonElement
                } catch (failure: Exception) {
                  if (failure is CancellationException) throw failure
                  log("Terminal links: findInvisibleHyperlinks failed: $failure")
                  return@collectLatest
                }
              onOutput(
                buildJsonObject {
                  put("type", TerminalHyperlinksDocument.INVISIBLE_HYPERLINKS_FOUND)
                  put("requestId", request.getValue("id"))
                  put("hyperlinks", found)
                },
              )
            }
          }
          for (event in updates) onOutput(event)
        }
      } finally {
        withContext(NonCancellable) {
          it.terminalHyperlinks.call("closeSession", projectId(), sessionId)
        }
      }
    }

  /**
   * `IjentDeployRemoteApi.deployIjent`, as JetBrains Client's `RdIjentDeployingStrategy.deploy`:
   * the backend starts IJent for [tlsServerBootstrap] and forwards its port; then [onResult] with
   * where it is, or [onFailure] with why not.
   */
  internal fun deployIjent(
    tlsServerBootstrap: IjentTlsServerBootstrap,
    onFailure: (Exception) -> Unit,
    onResult: (IjentConnectionResult) -> Unit,
  ): Job = scope.launch {
    val connected = ready.await()
    val result =
      try {
        withContext(connected.context) {
          connected.ijentDeploy.call("deployIjent", tlsServerBootstrap) as IjentConnectionResult
        }
      } catch (failure: Exception) {
        if (failure is kotlinx.coroutines.CancellationException) throw failure
        return@launch onFailure(failure)
      }
    onResult(result)
  }

  /** `TerminalPortForwardingApi.events`, for as long as the project is open. */
  fun terminalPortEvents(onEvent: (JsonElement) -> Unit): Job =
    inKernel("Terminal ports") {
      @Suppress("UNCHECKED_CAST")
      (it.terminalPorts.call("events") as Flow<JsonElement>).collect(onEvent)
    }

  /**
   * Forward Port (`TerminalPortForwardingManager.forwardPort`): [onForwarded] gets the port on this
   * device. The backend forwards the port again when the project is next opened (`persistPort`).
   */
  fun forwardTerminalPort(remotePort: Int, onForwarded: (localPort: Int) -> Unit): Job =
    inKernel("Terminal ports") {
      val port = JsonPrimitive(remotePort)
      val localPort = it.terminalPorts.call("forwardPort", port) as JsonElement?
      if (localPort == null || localPort is JsonNull) {
        log("Terminal ports: the backend couldn't forward port $remotePort")
        return@inKernel
      }
      it.terminalPorts.call("persistPort", projectId(), port)
      onForwarded(localPort.jsonPrimitive.int)
    }

  /** Stop Forwarding: also when the project is next opened. */
  fun stopTerminalPort(remotePort: Int): Job =
    inKernel("Terminal ports") {
      val port = JsonPrimitive(remotePort)
      it.terminalPorts.call("deletePersistedPort", projectId(), port)
      it.terminalPorts.call("stopForwarding", port)
    }

  /**
   * `TerminalTabsStorageRemoteApi.getStoredTabs` for this project: the terminal tabs an older
   * backend stored, as `TerminalSessionPersistedTabDto` JSON. Waits for the connection.
   */
  suspend fun terminalStoredTabs(): JsonElement {
    val connected = ready.await()
    return withContext(connected.context) {
      connected.terminalTabsStorage.call("getStoredTabs", projectId()) as JsonElement
    }
  }

  /**
   * `TerminalProjectOptionsRemoteApi.getProjectOptions` for this project: the terminal options
   * saved on the backend, as `TerminalProjectOptionsDto` JSON. Waits for the connection.
   */
  suspend fun terminalProjectOptions(): JsonElement {
    val connected = ready.await()
    return withContext(connected.context) {
      connected.terminalProjectOptions.call("getProjectOptions", projectId()) as JsonElement
    }
  }

  /**
   * `TerminalExecOptionsCustomizationRemoteApi.customizeExecOptions` with [request], a
   * `TerminalExecOptionsCustomizationRequest` without its project id, which this adds; answers
   * `{shellCommand, envVariables}`. Waits for the connection.
   */
  suspend fun customizeTerminalExecOptions(request: JsonObject): JsonElement {
    val connected = ready.await()
    val withProject = JsonObject(mapOf("projectId" to projectId()) + request)
    return withContext(connected.context) {
      connected.terminalExecOptions.call("customizeExecOptions", withProject) as JsonElement
    }
  }

  /** `setTreeActionState` on model [id], e.g. `("INHERITED", isEnabled = true)`. */
  fun setStructureActionState(id: Int, action: String, isEnabled: Boolean, autoClicked: Boolean) =
    inKernel("Structure") {
      it.structureTree.call(
        "setTreeActionState",
        projectId(),
        buildJsonObject { put("id", id) },
        action,
        isEnabled,
        autoClicked,
      )
    }

  /** `navigateToElement` on model [id]: the backend moves the caret to the element [elementId]. */
  fun navigateToStructureElement(id: Int, elementId: Int, onNavigated: () -> Unit = {}): Job =
    inKernel("Structure") {
      val succeeded =
        it.structureTree.call(
          "navigateToElement",
          projectId(),
          buildJsonObject { put("id", id) },
          elementId,
        )
      if (succeeded == true) onNavigated()
    }

  /** `removeBreakpoint(XBreakpointId)`. */
  fun removeBreakpoint(breakpointId: JsonElement): Job =
    inKernel("Breakpoints") { it.breakpointTypes.call("removeBreakpoint", breakpointId) }

  /**
   * An `XBreakpointApi` setter ([BREAKPOINT_SETTERS]), e.g. `setEnabled(breakpointId, 7, false)`;
   * [requestId] goes up with every call, as BreakpointRequestCounter.
   */
  fun setBreakpoint(
    method: String,
    breakpointId: JsonElement,
    requestId: Long,
    value: JsonElement,
  ): Job = inKernel("Breakpoints") { it.breakpointApi.call(method, breakpointId, requestId, value) }

  /**
   * `setLine`, or without a [line] `updatePosition`. [version] is the text the place is in, a
   * `DocumentPatchVersion`, e.g. `{"version":12,"hash":-8127346123}`; null: the backend takes the
   * place as it is. shortcut: no `highlightRange`, which only a breakpoint type that keeps its own
   * range in the text reads (`highlightRangeMoved`); send it once Ideate supports such a type.
   * [refusals]: how often the backend has refused this move.
   */
  fun moveBreakpoint(
    breakpointId: JsonElement,
    requestId: Long,
    line: Int?,
    version: JsonElement,
    refusals: Int,
    answer: (Boolean?) -> Unit,
  ): Job =
    inKernel("Breakpoints") {
      var taken: Boolean? = null
      try {
        // JetBrains Client asks again at once; this leaves the backend time to get our edits.
        delay((refusals * MOVE_RETRY_MS).coerceAtMost(MAX_MOVE_RETRY_MS))
        taken =
          if (line == null)
            it.breakpointApi.call("updatePosition", breakpointId, requestId, version, JsonNull)
              as Boolean
          else
            it.breakpointApi.call("setLine", breakpointId, requestId, line, version, JsonNull)
              as Boolean
      } finally {
        answer(taken)
      }
    }

  /**
   * `addBreakpointThroughLux`: the backend asks for what the type needs, e.g. an exception's class,
   * and [onAdded] gets the new breakpoint's id; not called when the user cancelled.
   */
  fun addBreakpoint(typeId: JsonElement, onAdded: (JsonElement) -> Unit): Job =
    inKernel("Breakpoints") {
      val added = it.breakpointTypes.call("addBreakpointThroughLux", projectId(), typeId)
      (added as Deferred<*>).await()?.let { id -> onAdded(id as JsonElement) }
    }

  /** The group new breakpoints go to, or null. */
  fun defaultBreakpointGroup(onGroup: (String?) -> Unit): Job =
    inKernel("Breakpoints") {
      onGroup(it.breakpointApi.call("getDefaultGroup", projectId()) as String?)
    }

  fun setDefaultBreakpointGroup(group: String?): Job =
    inKernel("Breakpoints") { it.breakpointApi.call("setDefaultGroup", projectId(), group) }

  /** `XBreakpointDependenciesDto` with its flow of changes; collect it through [collect]. */
  fun breakpointDependencies(onSet: (JsonWithFlows) -> Unit): Job =
    inKernel("Breakpoints") {
      onSet(it.dependentBreakpoints.call("breakpointDependencies", projectId()) as JsonWithFlows)
    }

  /** [breakpointId] waits for [masterId] to be hit; null: for none. */
  fun setMasterBreakpoint(
    breakpointId: JsonElement,
    masterId: JsonElement?,
    leaveEnabled: Boolean,
  ): Job =
    inKernel("Breakpoints") {
      if (masterId == null) it.dependentBreakpoints.call("clearMasterBreakpoint", breakpointId)
      else it.dependentBreakpoints.call("setMasterDependency", breakpointId, masterId, leaveEnabled)
    }

  /**
   * `XBreakpointApi.createDocument` with [args] by name (ExpressionDocuments.createDocumentArgs);
   * [onResponse] gets the `XExpressionDocumentDto`, or null when the breakpoint type has no editors
   * provider.
   */
  fun createExpressionDocument(args: JsonObject, onResponse: (JsonWithFlows?) -> Unit): Job =
    inKernel("Breakpoints") { connected ->
      val values = CREATE_DOCUMENT_PARAMETERS.map { name ->
        requireNotNull(args[name]) { "createDocument needs $name" }
      }
      onResponse(
        connected.breakpointApi.call("createDocument", *values.toTypedArray()) as JsonWithFlows?,
      )
    }

  private fun buildViewId(uid: Int) = buildJsonObject {
    put("uid", uid)
    put("modelIsOnClient", false)
  }

  private fun inKernel(block: suspend (SearchApi) -> Unit): Job =
    inKernel("Search Everywhere") { block(it.search) }

  private fun inKernel(name: String, block: suspend (Connected) -> Unit): Job = scope.launch {
    val connected = ready.await()
    try {
      withContext(connected.context) { block(connected) }
    } catch (failure: Exception) {
      if (failure is kotlinx.coroutines.CancellationException) throw failure
      log("$name: $failure")
    }
  }

  private fun projectId() = buildJsonObject { put("id", kernelProjectId) }

  /** `SeSessionImpl`, e.g. `{"type": "…SeSessionImpl", "ref": {"uid": "lu5lflrsb7pt7o8n5kgf"}}`. */
  private suspend fun sessionJson(): JsonElement {
    // One session for the calls a popup starts together (the scopes and the first search): the
    // backend's providers, and the scope ids they hand out, belong to the session.
    val started = session.closes
    val current = sessionLock.withLock {
      session.current
        ?: change { shared { SearchSessionEntity.new {} } }
          .ref()
          .also { created ->
            // A late call of a popup that closed meanwhile: its session is not kept for the next
            // one.
            if (!session.keep(started, created)) {
              withContext(NonCancellable) { change { shared { created.derefOrNull()?.delete() } } }
              throw kotlinx.coroutines.CancellationException("Search Everywhere closed")
            }
          }
    }
    return buildJsonObject {
      put("type", "$SEARCH_PACKAGE.SeSessionImpl")
      putJsonObject("ref") { put("uid", current.uid.toString()) }
    }
  }

  private fun connected(context: CoroutineContext, proxy: ServiceProxy): Connected {
    fun <A : RemoteApi<*>> api(descriptor: RemoteApiDescriptor<A>): A =
      proxy.proxy(descriptor, BACKEND_ROUTE, InstanceId(descriptor.getApiFqn()))
    return Connected(
      context,
      api(SearchApiDescriptor),
      api(BuildTreeApiDescriptor),
      api(ChangeListsApiDescriptor),
      api(ChangesViewApiDescriptor),
      api(ChangesViewDiffApiDescriptor),
      api(ChangesViewInclusionModelApiDescriptor),
      api(PartialChangesApiDescriptor),
      api(LanguageCustomizationApiDescriptor),
      api(FindInFilesApiDescriptor),
      api(ModuleStateApiDescriptor),
      api(ScopeModelApiDescriptor),
      api(OpenFileChooserApiDescriptor),
      api(XDebuggerManagerApiDescriptor),
      api(XBreakpointTypeApiDescriptor),
      api(XBreakpointApiDescriptor),
      api(DependentBreakpointsApiDescriptor),
      api(StructureTreeApiDescriptor),
      api(FileSwitcherApiDescriptor),
      api(GitWidgetApiDescriptor),
      api(GitRepositoryApiDescriptor),
      api(GitUiSettingsApiDescriptor),
      api(GitIncomingOutgoingStateApiDescriptor),
      api(RemoteTopicApiDescriptor),
      api(CredentialStoreCallbackApiDescriptor),
      api(TerminalHyperlinksApiDescriptor),
      api(TerminalHyperlinksSessionApiDescriptor),
      api(IjentDeployRemoteApiDescriptor),
      api(TerminalProjectOptionsApiDescriptor),
      api(TerminalExecOptionsCustomizationApiDescriptor),
      api(TerminalTabsStorageApiDescriptor),
      api(TerminalPortForwardingApiDescriptor),
      DebugApis(
        api(DebugSessionsApiDescriptor),
        api(DebugSessionApiDescriptor),
        api(ExecutionStackApiDescriptor),
        api(ValueApiDescriptor),
        api(DebugSessionTabApiDescriptor),
        api(ProcessHandlerApiDescriptor),
        api(DebuggerEvaluatorApiDescriptor),
        api(DebuggerValueModifierApiDescriptor),
        api(DebuggerNavigationApiDescriptor),
        api(JavaDebuggerActionsApiDescriptor),
        api(JavaDebuggerSessionApiDescriptor),
        api(DebuggerValueMarkupApiDescriptor),
      ),
    )
  }

  private fun connect(model: FleetRpcModel, lifetime: Lifetime, scheduler: IScheduler) {
    lifetime.onTermination { scope.cancel() }
    val origin = UID.random()
    val incoming = Channel<TransportMessage>(Channel.UNLIMITED)
    val outgoing = Channel<TransportMessage>(Channel.UNLIMITED)
    // Ideate's FleetRpc reads the same signal: take only what is addressed to this client, and the
    // broadcasts about routes.
    model.incoming.advise(lifetime) { message ->
      val parsed = runCatching { TransportMessage.deserialize(message.message) }.getOrNull()
      if (parsed !is TransportMessage.Envelope || parsed.destination == origin)
        parsed?.let(incoming::trySend)
    }
    scope.launch {
      // The session can stop between two messages: its rd thread is gone then.
      for (message in outgoing) {
        val queued =
          scheduler.queueUnlessStopped(log) {
            model.outgoing.fire(FleetTransportMessage(message.serialize()))
          }
        if (!queued) break
      }
    }
    scope.launch {
      rpcClient(
          Transport(outgoing, incoming),
          origin,
          CausalityInterceptor,
          abortOnError = false,
        )
        .use { client ->
          val proxy = serviceProxy(client)
          val kernelApi = RemoteKernel._generated_RemoteApiDescriptor
          val kernel = proxy.proxy(kernelApi, BACKEND_ROUTE, InstanceId(kernelApi.getApiFqn()))
          // IntelliJ's startClientKernel (platform-impl/bootstrap/kernel/kernel.kt): a follower of
          // the backend's database, local entities in the frontend partition.
          withTransactor(
            middleware = FollowerTransactorMiddleware(DefaultInstructionSet.encoder()),
            registerEntityTypeOnEntityCreation = false,
            defaultPart = FrontendPart,
          ) { _ ->
            withRete {
              withRebaseLoop(
                CompletableDeferred(kernel),
                DefaultInstructionSet,
                reconnectWhenBroken = false,
              ) {
                change { register(SearchSessionEntity) }
                log("Search Everywhere: database connected")
                ready.complete(connected(currentCoroutineContext().minusKey(Job), proxy))
                awaitCancellation()
              }
            }
          }
        }
    }
  }

  companion object {
    /** The route JetBrains Client sends backend calls to; Ideate's FleetRpc uses the same. */
    private val BACKEND_ROUTE = UID.fromString("fleet")
    private const val CHUNK = 50
    private const val SCOPES_WAIT_MS = 2000L
    private const val MOVE_RETRY_MS = 100L
    private const val MAX_MOVE_RETRY_MS = 2000L

    /**
     * Connects for the project with kernel id [kernelProjectId] (e.g. `m3nniruk9k7j4qsibjui`);
     * [dataContext] is the project's data context as `DataContextId` carries it.
     */
    fun start(
      model: FleetRpcModel,
      lifetime: Lifetime,
      scheduler: IScheduler,
      kernelProjectId: String,
      dataContext: String,
      log: (String) -> Unit,
    ): SearchKernel =
      SearchKernel(kernelProjectId, dataContext, log).also {
        it.connect(model, lifetime, scheduler)
      }

    /** For tests: [proxy] answers the calls. There is no database, so no search either. */
    internal fun answeredBy(
      proxy: ServiceProxy,
      kernelProjectId: String,
      log: (String) -> Unit,
    ): SearchKernel =
      SearchKernel(kernelProjectId, "", log).also {
        it.ready.complete(it.connected(EmptyCoroutineContext, proxy))
      }
  }
}

private const val SEARCH_PACKAGE = "com.intellij.platform.searchEverywhere"
private const val SEARCH_API = "$SEARCH_PACKAGE.impl.SeRemoteApi"
private val KERNEL_API = RemoteKernel._generated_RemoteApiDescriptor.getApiFqn()

/**
 * IntelliJ's `SeRemoteApi` (platform/searchEverywhere/shared/src/impl/SeRemoteApi.kt), the three
 * calls Ideate makes, with arguments and items as JSON so Ideate needs no IntelliJ platform jars.
 * JetBrains' RPC plugin generates this class for IntelliJ; here it is written by hand.
 */
class SearchApi(private val proxy: suspend (String, Array<Any?>) -> Any?) : RemoteApi<Unit> {
  @Suppress("UNCHECKED_CAST")
  suspend fun getItems(
    projectId: JsonElement,
    session: JsonElement,
    providerIds: JsonElement,
    isAllTab: Boolean,
    params: JsonElement,
    dataContextId: JsonElement?,
    requestedCountChannel: ReceiveChannel<Int>,
  ): Flow<JsonElement> =
    proxy(
      "getItems",
      arrayOf(
        projectId,
        session,
        providerIds,
        isAllTab,
        params,
        dataContextId,
        requestedCountChannel,
      ),
    )
      as Flow<JsonElement>

  suspend fun itemSelected(
    projectId: JsonElement,
    session: JsonElement,
    itemData: JsonElement,
    modifiers: Int,
    searchText: String,
    isAllTab: Boolean,
  ): Boolean =
    proxy("itemSelected", arrayOf(projectId, session, itemData, modifiers, searchText, isAllTab))
      as Boolean

  suspend fun getAvailableProviderIds(
    projectId: JsonElement,
    session: JsonElement,
    dataContextId: JsonElement,
  ): JsonElement? =
    proxy("getAvailableProviderIds", arrayOf(projectId, session, dataContextId)) as JsonElement?

  suspend fun getSearchScopesInfoForProviders(
    projectId: JsonElement,
    session: JsonElement,
    dataContextId: JsonElement,
    providerIds: JsonElement,
    isAllTab: Boolean,
  ): JsonElement =
    proxy(
      "getSearchScopesInfoForProviders",
      arrayOf(projectId, session, dataContextId, providerIds, isAllTab),
    )
      as JsonElement

  suspend fun getTypeVisibilityStatesForProviders(
    key: String,
    projectId: JsonElement,
    session: JsonElement,
    dataContextId: JsonElement,
    providerIds: JsonElement,
    isAllTab: Boolean,
  ): JsonElement =
    proxy(
      "getTypeVisibilityStatesForProviders",
      arrayOf(key, projectId, session, dataContextId, providerIds, isAllTab),
    )
      as JsonElement

  suspend fun getDisplayNameForProviders(
    projectId: JsonElement,
    session: JsonElement,
    dataContextId: JsonElement,
    providerIds: JsonElement,
  ): JsonElement =
    proxy("getDisplayNameForProviders", arrayOf(projectId, session, dataContextId, providerIds))
      as JsonElement
}

/**
 * IntelliJ's `IdeLanguageCustomizationApi`
 * (platform/lang-impl/src/com/intellij/find/impl/IdeLanguageCustomizationApi.kt).
 */
class LanguageCustomizationApi(private val proxy: suspend (String, Array<Any?>) -> Any?) :
  RemoteApi<Unit> {
  @Suppress("UNCHECKED_CAST")
  suspend fun getPrimaryIdeLanguagesExtensions(): Set<String> =
    proxy("getPrimaryIdeLanguagesExtensions", arrayOf()) as Set<String>
}

private object LanguageCustomizationApiDescriptor : RemoteApiDescriptor<LanguageCustomizationApi> {
  override fun getSignature(methodName: String): RpcSignature =
    when (methodName) {
      "getPrimaryIdeLanguagesExtensions" ->
        RpcSignature(
          methodName,
          arrayOf(),
          RemoteKind.Data(kotlinx.serialization.builtins.SetSerializer(String.serializer())),
        )
      else -> error("IdeLanguageCustomizationApi has no $methodName")
    }

  override fun clientStub(proxy: suspend (String, Array<Any?>) -> Any?) =
    LanguageCustomizationApi(proxy)

  override fun getApiFqn() = "com.intellij.find.impl.IdeLanguageCustomizationApi"

  override suspend fun call(
    impl: LanguageCustomizationApi,
    methodName: String,
    args: Array<Any?>,
  ): Any? = error("IdeLanguageCustomizationApi is a client only")
}

private object SearchApiDescriptor : RemoteApiDescriptor<SearchApi> {
  private val json = RemoteKind.Data(JsonElement.serializer())
  private val boolean = RemoteKind.Data(Boolean.serializer())

  override fun getSignature(methodName: String): RpcSignature =
    when (methodName) {
      "getItems" ->
        RpcSignature(
          methodName,
          arrayOf(
            ParameterDescriptor("projectId", json),
            ParameterDescriptor("session", json),
            ParameterDescriptor("providerIds", json),
            ParameterDescriptor("isAllTab", boolean),
            ParameterDescriptor("params", json),
            ParameterDescriptor(
              "dataContextId",
              RemoteKind.Data(JsonElement.serializer().nullable),
            ),
            ParameterDescriptor(
              "requestedCountChannel",
              RemoteKind.ReceiveChannel(RemoteKind.Data(Int.serializer()), nullable = false),
            ),
          ),
          RemoteKind.Flow(json, nullable = false),
        )
      "itemSelected" ->
        RpcSignature(
          methodName,
          arrayOf(
            ParameterDescriptor("projectId", json),
            ParameterDescriptor("session", json),
            ParameterDescriptor("itemData", json),
            ParameterDescriptor("modifiers", RemoteKind.Data(Int.serializer())),
            ParameterDescriptor("searchText", RemoteKind.Data(String.serializer())),
            ParameterDescriptor("isAllTab", boolean),
          ),
          boolean,
        )
      "getAvailableProviderIds" ->
        RpcSignature(
          methodName,
          arrayOf(
            ParameterDescriptor("projectId", json),
            ParameterDescriptor("session", json),
            ParameterDescriptor("dataContextId", json),
          ),
          RemoteKind.Data(JsonElement.serializer().nullable),
        )
      "getSearchScopesInfoForProviders" ->
        RpcSignature(
          methodName,
          arrayOf(
            ParameterDescriptor("projectId", json),
            ParameterDescriptor("session", json),
            ParameterDescriptor("dataContextId", json),
            ParameterDescriptor("providerIds", json),
            ParameterDescriptor("isAllTab", boolean),
          ),
          json,
        )
      "getTypeVisibilityStatesForProviders" ->
        RpcSignature(
          methodName,
          arrayOf(
            ParameterDescriptor("key", RemoteKind.Data(String.serializer())),
            ParameterDescriptor("projectId", json),
            ParameterDescriptor("session", json),
            ParameterDescriptor("dataContextId", json),
            ParameterDescriptor("providerIds", json),
            ParameterDescriptor("isAllTab", boolean),
          ),
          json,
        )
      "getDisplayNameForProviders" ->
        RpcSignature(
          methodName,
          arrayOf(
            ParameterDescriptor("projectId", json),
            ParameterDescriptor("session", json),
            ParameterDescriptor("dataContextId", json),
            ParameterDescriptor("providerIds", json),
          ),
          json,
        )
      else -> error("SearchApi has no $methodName")
    }

  override fun clientStub(proxy: suspend (String, Array<Any?>) -> Any?) = SearchApi(proxy)

  override fun getApiFqn() = SEARCH_API

  override suspend fun call(impl: SearchApi, methodName: String, args: Array<Any?>): Any? =
    error("SearchApi is a client only")
}

/**
 * IntelliJ's `BuildTreeApi`
 * (platform/buildView/src/com/intellij/platform/buildView/BuildTreeApi.kt), the two calls Ideate
 * makes, as JSON like [SearchApi]. `buildViewId` is `{"uid": 5, "modelIsOnClient": false}`.
 */
class BuildTreeApi(private val proxy: suspend (String, Array<Any?>) -> Any?) : RemoteApi<Unit> {
  @Suppress("UNCHECKED_CAST")
  suspend fun getTreeEventsFlow(buildViewId: JsonElement): Flow<JsonElement> =
    proxy("getTreeEventsFlow", arrayOf(buildViewId)) as Flow<JsonElement>

  suspend fun onSelectionChange(buildViewId: JsonElement, selectedNodeId: Int?) {
    proxy("onSelectionChange", arrayOf(buildViewId, selectedNodeId))
  }
}

private object BuildTreeApiDescriptor : RemoteApiDescriptor<BuildTreeApi> {
  private val json = RemoteKind.Data(JsonElement.serializer())

  override fun getSignature(methodName: String): RpcSignature =
    when (methodName) {
      "getTreeEventsFlow" ->
        RpcSignature(
          methodName,
          arrayOf(ParameterDescriptor("buildViewId", json)),
          RemoteKind.Flow(json, nullable = false),
        )
      "onSelectionChange" ->
        RpcSignature(
          methodName,
          arrayOf(
            ParameterDescriptor("buildViewId", json),
            ParameterDescriptor("selectedNodeId", RemoteKind.Data(Int.serializer().nullable)),
          ),
          RemoteKind.Data(Unit.serializer()),
        )
      else -> error("BuildTreeApi has no $methodName")
    }

  override fun clientStub(proxy: suspend (String, Array<Any?>) -> Any?) = BuildTreeApi(proxy)

  override fun getApiFqn() = "com.intellij.platform.buildView.BuildTreeApi"

  override suspend fun call(impl: BuildTreeApi, methodName: String, args: Array<Any?>): Any? =
    error("BuildTreeApi is a client only")
}

/**
 * JetBrains Client's `ClientCausalityRequestInterceptor` (remdev-plugin,
 * intellij.platform.kernel.base.frontend.split.jar), request half: a call made inside the database
 * carries the client's vector clock under `CompressedVectorClock`, so the backend waits until it
 * has seen the client's changes (the session) before it runs the call.
 *
 * ponytail: the answer's clock is not awaited; add it when a call reads entities the backend wrote.
 */
private object CausalityInterceptor : RpcInterceptor {
  override suspend fun interceptCallRequest(
    request: RpcMessage.CallRequest,
  ): RpcMessage.CallRequest {
    // The rebase loop's own `RemoteKernel.transact` carries the very changes the clock counts: the
    // backend would wait for itself ("Timed out waiting for clock … sentTxs=1").
    if (!DbContext.isBound() || request.service.id == KERNEL_API) return request
    if (currentCoroutineContext()[WithoutCausalityContextElement] != null) return request
    val clock = db().clientClock?.compressed() ?: return request
    return request.copy(
      meta =
        request.meta +
          ("CompressedVectorClock" to
            Json.encodeToJsonElement(CompressedVectorClock.serializer(), clock)),
    )
  }
}

/**
 * IntelliJ's `SeSessionEntity` (platform/searchEverywhere/shared): an entity type is known by its
 * name alone, so this one is the same type on both sides without IntelliJ's platform jars.
 */
class SearchSessionEntity(override val eid: EID) : Entity {
  companion object :
    DurableEntityType<SearchSessionEntity>(
      "$SEARCH_PACKAGE.SeSessionEntity",
      "<unknown>",
      ::SearchSessionEntity,
    )
}

private const val VCS_RPC_PACKAGE = "com.intellij.platform.vcs.impl.shared.rpc"

/**
 * The Commit window's APIs as JSON: a call by method name, `projectId` first (`{"id": "…"}`), the
 * other parameters as JSON or Int. Each API lists its methods' signatures in [signatures].
 */
private abstract class VcsJsonApiDescriptor<Api : RemoteApi<Unit>>(
  private val apiName: String,
  private val stub: (suspend (String, Array<Any?>) -> Any?) -> Api,
  private val signatures: Map<String, RpcSignature>,
) : RemoteApiDescriptor<Api> {
  override fun getSignature(methodName: String): RpcSignature =
    signatures[methodName] ?: error("$apiName has no $methodName")

  override fun clientStub(proxy: suspend (String, Array<Any?>) -> Any?) = stub(proxy)

  override fun getApiFqn() = "$VCS_RPC_PACKAGE.$apiName"

  override suspend fun call(impl: Api, methodName: String, args: Array<Any?>): Any? =
    error("$apiName is a client only")
}

private val vcsJson = RemoteKind.Data(JsonElement.serializer())
private val vcsUnit = RemoteKind.Data(Unit.serializer())

private fun vcsSignature(
  methodName: String,
  returns: RemoteKind,
  vararg parameters: Pair<String, RemoteKind>,
) =
  methodName to
    RpcSignature(
      methodName,
      arrayOf(ParameterDescriptor("projectId", vcsJson)) +
        parameters.map { ParameterDescriptor(it.first, it.second) },
      returns,
    )

/**
 * IntelliJ's `ChangeListsApi` (platform/vcs-impl/shared/.../rpc/ChangeListsApi.kt), the two flows
 * Ideate reads: `getChangeLists` (`List<ChangeListDto>`) and `getUnversionedFiles`
 * (`List<FilePathDto>`).
 */
class ChangeListsApi(private val proxy: suspend (String, Array<Any?>) -> Any?) : RemoteApi<Unit> {
  @Suppress("UNCHECKED_CAST")
  suspend fun getChangeLists(projectId: JsonElement): Flow<JsonElement> =
    proxy("getChangeLists", arrayOf(projectId)) as Flow<JsonElement>

  @Suppress("UNCHECKED_CAST")
  suspend fun getUnversionedFiles(projectId: JsonElement): Flow<JsonElement> =
    proxy("getUnversionedFiles", arrayOf(projectId)) as Flow<JsonElement>
}

private object ChangeListsApiDescriptor :
  VcsJsonApiDescriptor<ChangeListsApi>(
    "ChangeListsApi",
    ::ChangeListsApi,
    mapOf(
      vcsSignature("getChangeLists", RemoteKind.Flow(vcsJson, nullable = false)),
      vcsSignature("getUnversionedFiles", RemoteKind.Flow(vcsJson, nullable = false)),
    ),
  )

/**
 * IntelliJ's `ChangesViewApi` (platform/vcs-impl/shared/.../rpc/ChangesViewApi.kt):
 * `getBackendChangesViewEvents`, the answer to a refresh, `notifyRefreshPerformed`, and
 * `synchronizeInclusion`.
 */
class ChangesViewApi(private val proxy: suspend (String, Array<Any?>) -> Any?) : RemoteApi<Unit> {
  @Suppress("UNCHECKED_CAST")
  suspend fun getBackendChangesViewEvents(projectId: JsonElement): Flow<JsonElement> =
    proxy("getBackendChangesViewEvents", arrayOf(projectId)) as Flow<JsonElement>

  suspend fun notifyRefreshPerformed(projectId: JsonElement, refreshCounter: Int) {
    proxy("notifyRefreshPerformed", arrayOf(projectId, refreshCounter))
  }

  suspend fun synchronizeInclusion(projectId: JsonElement) {
    proxy("synchronizeInclusion", arrayOf(projectId))
  }
}

private object ChangesViewApiDescriptor :
  VcsJsonApiDescriptor<ChangesViewApi>(
    "ChangesViewApi",
    ::ChangesViewApi,
    mapOf(
      vcsSignature("getBackendChangesViewEvents", RemoteKind.Flow(vcsJson, nullable = false)),
      vcsSignature(
        "notifyRefreshPerformed",
        vcsUnit,
        "refreshCounter" to RemoteKind.Data(Int.serializer()),
      ),
      vcsSignature("synchronizeInclusion", vcsUnit),
    ),
  )

/** IntelliJ's `PartialChangesApi` (platform/vcs-impl/shared/.../rpc/PartialChangesApi.kt). */
class PartialChangesApi(private val proxy: suspend (String, Array<Any?>) -> Any?) :
  RemoteApi<Unit> {
  @Suppress("UNCHECKED_CAST")
  suspend fun partialChanges(projectId: JsonElement): Flow<JsonElement> =
    proxy("partialChanges", arrayOf(projectId)) as Flow<JsonElement>
}

private object PartialChangesApiDescriptor :
  VcsJsonApiDescriptor<PartialChangesApi>(
    "PartialChangesApi",
    ::PartialChangesApi,
    mapOf(vcsSignature("partialChanges", RemoteKind.Flow(vcsJson, nullable = false))),
  )

/** IntelliJ's `ChangesViewDiffApi` (platform/vcs-impl/shared/.../rpc/ChangesViewDiffApi.kt). */
class ChangesViewDiffApi(private val proxy: suspend (String, Array<Any?>) -> Any?) :
  RemoteApi<Unit> {
  suspend fun performDiffAction(projectId: JsonElement) {
    proxy("performDiffAction", arrayOf(projectId))
  }

  suspend fun notifySelectionUpdated(projectId: JsonElement, selection: JsonElement) {
    proxy("notifySelectionUpdated", arrayOf(projectId, selection))
  }
}

private object ChangesViewDiffApiDescriptor :
  VcsJsonApiDescriptor<ChangesViewDiffApi>(
    "ChangesViewDiffApi",
    ::ChangesViewDiffApi,
    mapOf(
      vcsSignature("performDiffAction", vcsUnit),
      vcsSignature("notifySelectionUpdated", vcsUnit, "selection" to vcsJson),
    ),
  )

/**
 * IntelliJ's `ChangesViewInclusionModelApi`
 * (platform/vcs-impl/shared/.../rpc/ChangesViewInclusionModelApi.kt): `add` / `remove` take a
 * `List<InclusionDto>` JSON array; `notifyInclusionUpdateApplied` answers `InclusionChanged`.
 */
class ChangesViewInclusionModelApi(private val proxy: suspend (String, Array<Any?>) -> Any?) :
  RemoteApi<Unit> {
  suspend fun add(projectId: JsonElement, items: JsonElement) {
    proxy("add", arrayOf(projectId, items))
  }

  suspend fun remove(projectId: JsonElement, items: JsonElement) {
    proxy("remove", arrayOf(projectId, items))
  }

  suspend fun notifyInclusionUpdateApplied(projectId: JsonElement) {
    proxy("notifyInclusionUpdateApplied", arrayOf(projectId))
  }
}

private object ChangesViewInclusionModelApiDescriptor :
  VcsJsonApiDescriptor<ChangesViewInclusionModelApi>(
    "ChangesViewInclusionModelApi",
    ::ChangesViewInclusionModelApi,
    mapOf(
      vcsSignature("add", vcsUnit, "items" to vcsJson),
      vcsSignature("remove", vcsUnit, "items" to vcsJson),
      vcsSignature("notifyInclusionUpdateApplied", vcsUnit),
    ),
  )

/**
 * The popup's search session, and how many times the popup closed, so a session made by a call that
 * started before a close is not kept for the next popup (row 136). Example: the scopes call of a
 * popup starts (closes 3), the popup closes (closes 4, nothing to delete yet), then the call makes
 * its session: [keep] says false and the caller deletes it.
 */
internal class SessionSlot<T : Any> {
  @Volatile
  var closes = 0
    private set

  @Volatile
  var current: T? = null
    private set

  /** Keeps [created] unless the popup closed since [started]; false: the caller deletes it. */
  @Synchronized
  fun keep(started: Int, created: T): Boolean =
    (closes == started).also { if (it) current = created }

  /** The popup closed: the session to delete, if one was made. */
  @Synchronized
  fun end(): T? {
    closes++
    return current.also { current = null }
  }
}
