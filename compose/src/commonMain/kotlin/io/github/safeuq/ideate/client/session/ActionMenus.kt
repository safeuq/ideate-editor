package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.ActionBaseModel
import com.jetbrains.rd.ide.model.ActionIdAndPresentationModel
import com.jetbrains.rd.ide.model.ActionModelWithId
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.ActionStubModel
import com.jetbrains.rd.ide.model.ActionTimestampSetModel
import com.jetbrains.rd.ide.model.ActionUiKindModel
import com.jetbrains.rd.ide.model.AsyncActionGroupExpandResponse
import com.jetbrains.rd.ide.model.AsyncActionUpdateRequest
import com.jetbrains.rd.ide.model.AsyncActionsModel
import com.jetbrains.rd.ide.model.GroupIdAndChildrenModel
import com.jetbrains.rd.ide.model.GroupModel
import com.jetbrains.rd.ide.model.IconModel
import com.jetbrains.rd.ide.model.InputEventModel
import com.jetbrains.rd.ide.model.KeyStrokeModel
import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import com.jetbrains.rd.ide.model.NameBooleanValue
import com.jetbrains.rd.ide.model.NameStringValue
import com.jetbrains.rd.ide.model.PopupKindModel
import com.jetbrains.rd.ide.model.PresentationModel
import com.jetbrains.rd.ide.model.RdCallActionRequest
import com.jetbrains.rd.ide.model.RdPatch
import com.jetbrains.rd.ide.model.RdRequest
import com.jetbrains.rd.ide.model.RdResponse
import com.jetbrains.rd.ide.model.RdSuccessResponse
import com.jetbrains.rd.ide.model.SeparatorModel
import com.jetbrains.rd.ide.model.ToggleActionModel
import com.jetbrains.rd.util.lifetime.Lifetime
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuHeading
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SubMenu
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts

/**
 * Context menus the backend builds, as JetBrains Client gets them (docs/action-protocol.md): the
 * client names an action group, e.g. `ProjectViewPopupMenu`, and the context as timestamps (the
 * selected Project view node, or the editor and its caret). The backend runs each action's update
 * in that context and answers with the visible items, their text and whether they are enabled. A
 * chosen item goes back as `RdCallActionRequest` and runs on the backend.
 *
 * Touched only on the rd scheduler thread, except the items' click handlers, which [onRd] moves
 * there.
 */
internal class ActionMenus(
  private val lifetime: Lifetime,
  private val model: AsyncActionsModel,
  private val sendRequest: (RdRequest) -> Long,
  private val onRd: (() -> Unit) -> Unit,
  private val iconPath: (IconModel) -> String?,
  /** Keeps the backend's made-up ids alive ([BackendActionIds.registerActions]). */
  private val registerActions: (List<ActionRegistrationModel>) -> Unit,
  private val log: (String) -> Unit,
  /** The finished menu, for the menu opened as number [serial]. */
  private val publish: (serial: Int, entries: List<MenuEntry>) -> Unit,
  /**
   * The document changes an action made (Comment with Line Comment, Reformat Code): they come only
   * in the success response's patch, not on `backendPatches` (seen 2026-11-17), so the edit
   * sessions apply them.
   */
  private val applyPatch: (RdPatch) -> Unit,
  /** Keeps an action's run for later, or gives false: `ChangesViewClient.hold`. */
  private val hold: (actionId: String, run: () -> Unit) -> Boolean = { _, _ -> false },
  /**
   * The context as it is when the action is sent, which can be long after its menu opened; null:
   * what it was for is gone, and the action doesn't run.
   */
  private val current: (ActionTimestampSetModel) -> ActionTimestampSetModel? = { it },
) {
  /** Requests of chosen items, to log the backend's answer and then call [Running.done]. */
  private val running = mutableMapOf<Long, Running>()

  /**
   * [again] gives what sends the action once more, as it was before the later request it is given
   * (null: as it is now); null when it isn't to be repeated.
   */
  private class Running(
    val actionId: String,
    val done: () -> Unit,
    val again: ((beforeRequest: Long?) -> () -> Unit)?,
  )

  /**
   * Asks for [groupId]'s items in [place] and publishes them as menu number [serial]. The backend
   * fills a submenu (or an inline group of one) only when asked for that group, as JetBrains Client
   * asks when the submenu opens; Ideate's menu needs them up front, so each visible submenu is
   * asked for too, and the menu is published when the last answer is in. States asked for by id
   * come after that and change the open menu's rows; [once]: publish only with them, for a toolbar.
   * [clientItems]: an item of Ideate's own, by the id of the group it is in.
   */
  fun show(
    serial: Int,
    groupId: String,
    place: String,
    timestamps: ActionTimestampSetModel,
    once: Boolean = false,
    clientItems: Map<String, ClientItem> = emptyMap(),
  ) {
    // An item of KEEP_POPUP_ACTIONS leaves the menu open: once it ran, the same menu is asked for
    // again and published under the same serial, so its rows change in place.
    expand(
      groupId,
      place,
      timestamps,
      reshow = { show(serial, groupId, place, timestamps, once = true, clientItems) },
      clientItems = clientItems,
      beforeRest = { entries: List<MenuEntry> -> publish(serial, entries) }.takeUnless { once },
    ) {
      publish(serial, it)
    }
  }

  /**
   * [groupId]'s items in [place], every visible submenu filled, given to [result] when the last
   * answer is in. [uiKind] goes into every request (the main menu's is `PopupKindModel(true,
   * false)`). [onItem]: when set, a chosen item calls it with its action id instead of running the
   * presentation the menu showed (the main menu runs it with the context at the click).
   * [shownActions]: items of [UNSHOWN_ACTIONS] left enabled here ([MAIN_MENU_SHOWN_ACTIONS]).
   * [firstAnswer]: [groupId]'s items when the backend already sent them, so only submenus are asked
   * for. [beforeRest]: gets the items before the missing states are asked for by id, so that a menu
   * doesn't wait for them; without missing states only [result] is called.
   */
  fun expand(
    groupId: String,
    place: String,
    timestamps: ActionTimestampSetModel,
    uiKind: ActionUiKindModel = PopupKindModel(false, false),
    maxRequests: Int = MAX_REQUESTS,
    onItem: ((actionId: String) -> Unit)? = null,
    shownActions: Set<String> = emptySet(),
    reshow: (() -> Unit)? = null,
    firstAnswer: AsyncActionGroupExpandResponse? = null,
    clientItems: Map<String, ClientItem> = emptyMap(),
    beforeRest: ((List<MenuEntry>) -> Unit)? = null,
    result: (List<MenuEntry>) -> Unit,
  ) {
    val menu =
      MenuTree(place, timestamps, iconPath, log, shownActions, clientItems) { actionId, presentation
        ->
        if (onItem != null) onItem(actionId)
        else {
          val done = reshow?.takeIf { actionId in KEEP_POPUP_ACTIONS } ?: {}
          onRd { send(actionId, presentation, place, timestamps, done) }
        }
      }
    val started = System.nanoTime()
    val requested = mutableSetOf<String>()
    var pending = 0
    var askedForRest = false
    fun entries() = tidy(menu.entries(groupId.removePrefix(COMPOSITE), inUnshownGroup = false))
    fun finishIfDone() {
      if (pending != 0) return
      val rest = menu.unanswered(groupId.removePrefix(COMPOSITE)).distinct()
      if (rest.isNotEmpty() && !askedForRest) {
        askedForRest = true
        beforeRest?.invoke(entries())
        return updateAll(rest, place, timestamps, uiKind = uiKind) { answers ->
          menu.presentations += answers
          finishIfDone()
        }
      }
      val milliseconds = (System.nanoTime() - started) / 1_000_000
      log("Menu $groupId: ${requested.size} requests, $milliseconds ms")
      // Debug aid: CLIENT_MENU_DUMP=1 logs each item's action id, text and flags.
      if (System.getenv("CLIENT_MENU_DUMP") != null) menu.dump()
      result(entries())
    }
    lateinit var expand: (String) -> Unit
    fun received(response: AsyncActionGroupExpandResponse) {
      registerActions(response.children.flatMap { it.children })
      menu.add(response)
      val submenus =
        response.children
          .flatMap { it.children }
          .filterIsInstance<GroupModel>()
          .filter { group ->
            val presentation = menu.presentationOf(group)
            // An inline group the answer left unfilled is asked for too: the backend sent
            // Build's `Java.BuildMenu` (Build Project, Rebuild, …) without its children.
            presentation.isVisible && group.actionId !in menu.children
          }
      if (requested.size < maxRequests) submenus.forEach { expand(it.actionId) }
    }
    expand = expand@{ id ->
      if (!requested.add(id)) return@expand
      pending++
      val request = AsyncActionUpdateRequest(id, timestamps, place, uiKind, null)
      model.expandGroup.start(lifetime, request).result.advise(lifetime) { answer ->
        pending--
        runCatching { answer.unwrap() }
          .onFailure { failure -> log("Menu $id not built: ${failure.message}") }
          .getOrNull()
          ?.let(::received)
        finishIfDone()
      }
    }
    if (firstAnswer == null) expand(groupId)
    else {
      // The backend already sent the top group's items (BeActionMenu.response): no request.
      requested += groupId
      received(firstAnswer)
      finishIfDone()
    }
  }

  /**
   * [actions] the backend sent as a list, not as a group, e.g. a tool window's gear actions
   * (`BeIdeaToolWindow.additionalGearActions`, Bookmarks' 8): their state in [place] and
   * [timestamps] (as [updateAll]), then a menu of them as [expand] builds one, submenus filled.
   * JetBrains Client wraps each one with `ActionsKt.fromModel` (BackendIdeActionViewControlKt).
   */
  fun listed(
    actions: List<ActionRegistrationModel>,
    place: String,
    timestamps: ActionTimestampSetModel,
    result: (List<MenuEntry>) -> Unit,
  ) {
    val ids = actions.filterIsInstance<ActionModelWithId>().map { it.actionId }
    updateAll(ids, place, timestamps) { presentations ->
      val answer =
        AsyncActionGroupExpandResponse(
          presentations.map { (id, presentation) ->
            ActionIdAndPresentationModel(id, presentation)
          },
          listOf(GroupIdAndChildrenModel(LISTED_GROUP, actions)),
          emptyList(),
        )
      expand(LISTED_GROUP, place, timestamps, firstAnswer = answer, result = result)
    }
  }

  /**
   * The backend's own menu (BeActionMenu), as JetBrains Client's `ThinClientPopupsHost.showBeMenu`
   * builds it: the top level is [response] as sent, e.g. the Git log's `Vcs.Log.ContextMenu`;
   * submenus are asked for as in [show]. Published as menu number [serial].
   */
  fun showSent(
    serial: Int,
    groupId: String,
    place: String,
    timestamps: ActionTimestampSetModel,
    response: AsyncActionGroupExpandResponse,
  ) {
    val publish = { entries: List<MenuEntry> -> publish(serial, entries) }
    expand(
      groupId,
      place,
      timestamps,
      firstAnswer = response,
      beforeRest = publish,
      result = publish,
    )
  }

  /** The backend's answer to a chosen item; false when it isn't one. */
  fun response(response: RdResponse): Boolean {
    val run = running.remove(response.requestId) ?: return false
    if (response is RdSuccessResponse) {
      // Not "ran": the backend answers the same when it refuses to run the action (issue 734).
      log("${run.actionId} answered")
      response.patch?.takeIf { it.changes.isNotEmpty() }?.let(applyPatch)
    } else log("${run.actionId} did not run: $response")
    run.done()
    return true
  }

  /** Whether [requestId] is a chosen item's or a shortcut's run that has no answer yet. */
  fun isRunning(requestId: Long) = requestId in running

  /** Whether a run of [actionId] has no answer yet. */
  fun isRunning(actionId: String) = running.values.any { it.actionId == actionId }

  /**
   * The backend asked for request [requestId] again (`RdRetryResponse`, e.g. "Caret position was
   * changed") and drops every later request sent with the older retry timestamp without an answer
   * (docs/edit-protocol-backend.md 2.5). So the runs from [requestId] on didn't happen: a
   * shortcut's is sent again. Earlier ones were processed, and repeating them would run them twice.
   *
   * What sends each one again, by request id: the caller puts them between the pending edits, in
   * the order of the first time (`FrontendAsyncRequestExecutorNew.resendPendingRequests`). With
   * [inPlace] an action gets the carets it had there, else, when the edits were sent already, those
   * of now.
   */
  fun repeats(requestId: Long, inPlace: Boolean): List<Pair<Long, () -> Unit>> =
    running.keys
      .filter { it >= requestId }
      .sorted()
      .map { id ->
        val run = running.getValue(id)
        running -= id
        log("${run.actionId} did not run: the backend asked for request $requestId again")
        id to (run.again?.invoke(id.takeIf { inPlace }) ?: run.done)
      }

  /**
   * The children of [roots] and of every group under them (`AsyncActionsModel.getChildren`, the
   * group's static children as `ActionGroup.getChildren` gives them), by group id. [isGroup] says
   * which children to walk into. At most [UPDATES_AT_ONCE] requests out at once; [done] gets the
   * lists once every request is settled, and a group whose request failed has none.
   */
  fun childrenOf(
    roots: List<String>,
    place: String,
    timestamps: ActionTimestampSetModel,
    isGroup: (ActionRegistrationModel) -> Boolean,
    done: (Map<String, List<ActionRegistrationModel>>) -> Unit,
  ) {
    val answers = mutableMapOf<String, List<ActionRegistrationModel>>()
    val requested = roots.toMutableSet()
    val queue = ArrayDeque(roots)
    var inFlight = 0
    if (queue.isEmpty()) return done(answers)
    fun received(groupId: String, children: List<ActionRegistrationModel>) {
      answers[groupId] = children
      registerActions(children)
      for (child in children) {
        val childId = (child as? ActionModelWithId)?.actionId ?: continue
        if (isGroup(child) && requested.add(childId)) queue += childId
      }
    }
    lateinit var fill: () -> Unit
    fun settled() {
      inFlight--
      if (inFlight == 0 && queue.isEmpty()) done(answers) else fill()
    }
    fill = {
      while (inFlight < UPDATES_AT_ONCE && queue.isNotEmpty()) {
        val groupId = queue.removeFirst()
        // Already listed by an expandGroup answer of the group above it.
        if (groupId in answers) continue
        inFlight++
        val request =
          AsyncActionUpdateRequest(groupId, timestamps, place, PopupKindModel(false, false), null)
        model.getChildren.start(lifetime, request).result.advise(lifetime) { result ->
          val children = runCatching {
            result.unwrap()
          }
            .onFailure { failure -> log("$groupId children not read: ${failure.message}") }
            .getOrNull()
            .orEmpty()
          if (children.isNotEmpty()) {
            received(groupId, children)
            return@advise settled()
          }
          // Seen 2026-12-01 (263.7307.200): getChildren answers CodeMenu, GoToMenu, BuildMenu,
          // WindowMenu and HelpMenu with nothing, while expandGroup (the main menu's call) lists
          // them, with each inline group's children under its own id.
          model.expandGroup.start(lifetime, request).result.advise(lifetime) { expanded ->
            runCatching { expanded.unwrap() }
              .onFailure { failure -> log("$groupId not expanded: ${failure.message}") }
              .getOrNull()
              ?.children
              ?.forEach { group -> received(group.id, group.children) }
            if (groupId !in answers) answers[groupId] = emptyList()
            settled()
          }
        }
      }
    }
    fill()
  }

  /**
   * The backend's presentation of each of [actionIds] in [place] and the context [timestamps], at
   * most [UPDATES_AT_ONCE] asked at a time (the client limits its own updates too,
   * `ActionAsyncProvider.kt:259`). [done] gets the answers once every request is settled; an action
   * whose update failed is missing from them. Once [isCurrent] is false, no more requests go out
   * and [done] isn't called.
   */
  fun updateAll(
    actionIds: List<String>,
    place: String,
    timestamps: ActionTimestampSetModel,
    isCurrent: () -> Boolean = { true },
    uiKind: ActionUiKindModel = PopupKindModel(false, false),
    done: (Map<String, PresentationModel>) -> Unit,
  ) {
    val answers = mutableMapOf<String, PresentationModel>()
    val queue = ArrayDeque(actionIds)
    var unsettled = actionIds.size
    if (unsettled == 0) return done(answers)
    fun next() {
      // A newer query replaced this one: send nothing more; done is never called.
      if (!isCurrent()) return
      val actionId = queue.removeFirstOrNull() ?: return
      val request = AsyncActionUpdateRequest(actionId, timestamps, place, uiKind, null)
      model.update.start(lifetime, request).result.advise(lifetime) { result ->
        runCatching { result.unwrap() }
          .onSuccess { presentation -> presentation?.let { answers[actionId] = it } }
          .onFailure { failure -> log("$actionId not updated: ${failure.message}") }
        unsettled--
        if (unsettled == 0) done(answers) else next()
      }
    }
    repeat(minOf(UPDATES_AT_ONCE, actionIds.size)) { next() }
  }

  /** [runFirstEnabled] with one action. */
  fun runAction(
    actionId: String,
    place: String,
    timestamps: ActionTimestampSetModel,
    inputEvent: InputEventModel? = null,
    done: () -> Unit = {},
    disabled: () -> Unit = {},
    enabled: () -> Boolean = { true },
    again: ((beforeRequest: Long?) -> ActionTimestampSetModel)? = null,
  ) =
    runFirstEnabled(
      listOf(actionId),
      place,
      timestamps,
      inputEvent,
      done,
      disabled,
      enabled,
      again,
    )

  /**
   * Runs the first enabled one of [actionIds] in [place] and the context [timestamps] without a
   * menu, as a shortcut does: the backend's `update` gives the presentation for that context (e.g.
   * `GotoDeclaration` is enabled with the caret on a reference), and the action runs after
   * [enabled]; [disabled] is called when none is. [done] is called when the backend has answered
   * the run.
   *
   * All are asked at once, so a key with five actions takes one round trip, as in JetBrains Client
   * (`FrontendActionUpdateInterceptor.runUpdateSessionForInputEvent`, one `rearrange`). An action
   * waits only for the answers of those before it.
   *
   * With [again], a failed `update` is asked for again, in the context [again] gives, up to
   * [UPDATE_TRIES] times in all. Right after typing the backend can't place a request's caret any
   * more when it gets to it late (`PatchEngineRetryException`: "The offset was changed beyond
   * recovering"), and answers Cancelled (issue 520). `update` runs nothing, so asking twice is
   * safe. The action doesn't run when [enabled] gives false: nobody waits for it any more.
   *
   * A refused run is sent again too, for at most [REPEAT_MS], without a new `update`: that would
   * let letters typed meanwhile go first (issue 526). [again] gets the refused request's id then.
   */
  fun runFirstEnabled(
    actionIds: List<String>,
    place: String,
    timestamps: ActionTimestampSetModel,
    inputEvent: InputEventModel? = null,
    done: () -> Unit = {},
    disabled: () -> Unit = {},
    enabled: () -> Boolean = { true },
    again: ((beforeRequest: Long?) -> ActionTimestampSetModel)? = null,
    triesLeft: Int = UPDATE_TRIES - 1,
  ) {
    val answers = mutableMapOf<String, Result<PresentationModel?>>()
    var isSettled = false
    fun settle() {
      if (isSettled) return
      for (actionId in actionIds) {
        val answer = answers[actionId] ?: return
        if (answer.isFailure && again != null && triesLeft > 0) {
          isSettled = true
          return runFirstEnabled(
            actionIds,
            place,
            again(null),
            inputEvent,
            done,
            disabled,
            enabled,
            again,
            triesLeft - 1,
          )
        }
        // A failed update is not an enabled action: the key goes on (row 137).
        val presentation = answer.getOrNull()?.takeIf { it.isEnabled } ?: continue
        isSettled = true
        if (!enabled()) return log("$actionId not run: its answer came too late")
        return run(actionId, presentation, place, timestamps, inputEvent, done, again, triesLeft)
      }
      isSettled = true
      log("${actionIds.joinToString()} disabled here")
      disabled()
    }
    for (actionId in actionIds) {
      val request =
        AsyncActionUpdateRequest(actionId, timestamps, place, PopupKindModel(false, false), null)
      model.update.start(lifetime, request).result.advise(lifetime) { result ->
        answers[actionId] =
          runCatching { result.unwrap() }
            .onFailure { failure -> log("$actionId not updated: ${failure.message}") }
        settle()
      }
    }
    if (actionIds.isEmpty()) settle()
  }

  /** Sends the run of [actionId], and again when it is refused ([runFirstEnabled]). */
  private fun run(
    actionId: String,
    presentation: PresentationModel,
    place: String,
    timestamps: ActionTimestampSetModel,
    inputEvent: InputEventModel?,
    done: () -> Unit,
    again: ((beforeRequest: Long?) -> ActionTimestampSetModel)?,
    triesLeft: Int,
  ) {
    val since = System.nanoTime()
    fun run(timestamps: ActionTimestampSetModel, triesLeft: Int) {
      val repeat =
        again
          ?.takeIf { triesLeft > 0 }
          ?.let { again ->
            { beforeRequest: Long? ->
              val then = again(beforeRequest)
              val sendAgain = {
                if (System.nanoTime() - since < REPEAT_MS * 1_000_000) run(then, triesLeft - 1)
                else done()
              }
              sendAgain
            }
          }
      send(actionId, presentation, place, timestamps, done, inputEvent, repeat)
    }
    run(timestamps, triesLeft)
  }

  private fun send(
    actionId: String,
    presentation: PresentationModel,
    place: String,
    timestamps: ActionTimestampSetModel,
    done: () -> Unit = {},
    inputEvent: InputEventModel? = null,
    again: ((beforeRequest: Long?) -> () -> Unit)? = null,
  ) {
    val run = { sendNow(actionId, presentation, place, timestamps, done, inputEvent, again) }
    if (!hold(actionId, run)) run()
  }

  private fun sendNow(
    actionId: String,
    presentation: PresentationModel,
    place: String,
    timestamps: ActionTimestampSetModel,
    done: () -> Unit,
    inputEvent: InputEventModel?,
    again: ((beforeRequest: Long?) -> () -> Unit)?,
  ) {
    val context = current(timestamps)
    if (context == null) {
      log("$actionId not run: its rows are gone")
      return done()
    }
    // The backend runs only an action whose presentation, as sent back, is enabled: the one the
    // menu showed, or the one `update` returned.
    val requestId =
      sendRequest(
        RdCallActionRequest(context, actionId, place, presentation, inputEvent, false, null),
      )
    running[requestId] = Running(actionId, done, again)
    log("Running $actionId")
  }

  internal companion object {
    /** At most this many `update` requests out at once, from [updateAll]. */
    const val UPDATES_AT_ONCE = 8

    /** How often [runAction] asks for an action's `update` at most. */
    const val UPDATE_TRIES = 5

    /**
     * How long after a run was sent it may still be repeated, so that no key runs long after it.
     */
    const val REPEAT_MS = 3_000L

    /**
     * A group id that asks as JetBrains Client does, e.g. `composite:RunConfigurationsActionGroup`:
     * the answer's children are listed under the plain id, `RunConfigurationsActionGroup`.
     */
    const val COMPOSITE = "composite:"

    /**
     * Actions whose click keeps the popup open (IntelliJ's `KeepPopupOnPerform.Always`), which the
     * backend doesn't send: the run popup's "All Configurations" row (RunToolbarPopup.kt).
     */
    val KEEP_POPUP_ACTIONS = setOf(ALL_CONFIGURATIONS_TOGGLE)

    /** Bounds the submenu requests for one menu. */
    const val MAX_REQUESTS = 40

    /** Download File to Local Machine; greyed where Ideate can't save a file. */
    const val DOWNLOAD_FILE = "DownloadBackendFileToClient"

    /** Groups whose items open what Ideate doesn't show yet, as tried for issue 870. */
    val UNSHOWN_GROUPS =
      setOf(
        // Inspect Code's result doesn't show. Dependencies and Data Flow from Here do work.
        "AnalyzeMenu",
        // The folds of the editor don't change.
        "FoldingGroup",
      )

    /**
     * Actions whose result Ideate doesn't show yet (dialogs and most tool windows it does). Each
     * was tried for issue 870, unless its comment says otherwise.
     */
    val UNSHOWN_ACTIONS =
      setOf(
        // Not tried: it reads the clipboard.
        "CompareClipboardWithSelection",
        // Not tried: a data or DDL editor, the grid's Row dialog and the Database tool window.
        "Jdbc.OpenEditor.Data",
        "Jdbc.OpenEditor.DDL",
        "GotoRow",
        "sql.SelectInDatabaseView",
        // The popup has only a label, no source.
        "QuickImplementations",
        // Not tried again since 2026-11-26, when nothing was seen.
        "QuickTypeDefinition",
        // The popup of QuickImplementations (ShowSiblingsAction).
        "ShowSiblings",
        "BytecodeViewer",
        // It opens a backend editor Ideate shows no tab for.
        "ShowUmlDiagram",
        // Its hint is a piece of the editor (issue 972).
        "EditorContextInfo",
      )

    /**
     * Items of [UNSHOWN_ACTIONS] the main menu leaves enabled: what they open reaches Ideate (a
     * popup it can't draw, a tool window it doesn't show), so ClientSession cancels it or says "…
     * is not supported in Ideate yet". Context menus keep them greyed.
     */
    val MAIN_MENU_SHOWN_ACTIONS =
      setOf(
        "QuickImplementations",
        "QuickTypeDefinition",
      )

    /**
     * Without the mnemonic mark: `Rena_me...` is `Rename...`; `__` is a real underscore, and `&&` a
     * real `&` (`Emoji && Symbols` in Edit).
     */
    fun label(presentation: PresentationModel): String =
      presentation.text
        .orEmpty()
        .replace("__", "\u0000")
        .replace("_", "")
        .replace("\u0000", "_")
        .replace("&&", "&")

    /** No separator first, last or twice in a row, and no heading without items. */
    fun tidy(entries: List<MenuEntry>): List<MenuEntry> {
      val result = mutableListOf<MenuEntry>()
      fun dropDivider() {
        while (result.lastOrNull().let { it == MenuSeparator || it is MenuHeading }) result
          .removeAt(result.lastIndex)
      }
      for (entry in entries) {
        if (entry == MenuSeparator || entry is MenuHeading) dropDivider()
        if (entry != MenuSeparator || result.isNotEmpty()) result += entry
      }
      dropDivider()
      return result
    }

    /** The first keyboard shortcut of the active keymap ([KeymapManager.activeKeymap]). */
    fun shortcutOf(action: ActionBaseModel): String? = shortcutText(action.actionId)

    /** [actionId]'s first keyboard shortcut as a menu shows it, e.g. `⌘C` or `Ctrl+C`. */
    fun shortcutText(actionId: String): String? {
      val shortcut = firstShortcut(actionId) ?: return null
      val first = KeyStrokes.text(shortcut.firstKeyStroke, IS_MAC) ?: return null
      val second = shortcut.secondKeyStroke ?: return first
      return KeyStrokes.text(second, IS_MAC)?.let { "$first, $it" }
    }

    /**
     * The key stroke of [shortcutOf]'s shortcut, for a menu bar accelerator: null when that
     * shortcut has a second stroke, or is Enter (`MacNativeActionMenuItem.isEnterKeyStroke`).
     */
    fun keyStrokeOf(action: ActionBaseModel): KeyStrokeModel? {
      val shortcut = firstShortcut(action.actionId) ?: return null
      if (shortcut.secondKeyStroke != null) return null
      return shortcut.firstKeyStroke.takeIf { it.keyCode != ENTER }
    }

    /**
     * The client's own keymap files decide, as in JetBrains Client: Emacs Copy's first shortcut is
     * `control INSERT`, which the backend's entry leaves out. The backend's entry only fills in
     * actions the files don't cover ([KeymapShortcuts]).
     */
    private fun firstShortcut(actionId: String): KeyboardShortcutModel? =
      KeymapShortcuts.shortcutsOf(actionId).firstOrNull()

    private const val ENTER = 0x0A

    /** The stand-in group id [listed] gives its list of actions. */
    private const val LISTED_GROUP = "ideate.listedActions"
  }
}

/**
 * One menu's answers as they come in: the presentations by action id and each group's children,
 * turned into [MenuEntry]s. [onItem] runs a chosen item (or a performed group) with the
 * presentation the menu showed.
 */
/** An item of Ideate's own, first or [last] in its group (`<add-to-group anchor="…">`). */
internal class ClientItem(val item: MenuItem, val last: Boolean = false)

internal class MenuTree(
  val place: String,
  val timestamps: ActionTimestampSetModel,
  private val iconPath: (IconModel) -> String?,
  private val log: (String) -> Unit,
  /** Items of [ActionMenus.UNSHOWN_ACTIONS] left enabled in this menu. */
  private val shownActions: Set<String> = emptySet(),
  /** Actions the backend doesn't send (`ActionRemoteBehavior.Frontend`), by their group. */
  private val clientItems: Map<String, ClientItem> = emptyMap(),
  private val onItem: (actionId: String, presentation: PresentationModel) -> Unit,
) {
  val presentations = mutableMapOf<String, PresentationModel>()
  val children = mutableMapOf<String, List<ActionRegistrationModel>>()

  fun add(response: AsyncActionGroupExpandResponse) {
    response.presentations.forEach { presentations[it.id] = it.presentation }
    response.children.forEach { children[it.id] = it.children }
  }

  /**
   * The items shown under [groupId] whose state no answer had. The backend's answer for a group can
   * leave some out: Run | Debugging Actions came without `Debugger.ThrowException`, whose
   * registered state is enabled.
   */
  fun unanswered(groupId: String): List<String> =
    children[groupId].orEmpty().filterIsInstance<ActionBaseModel>().flatMap { item ->
      when {
        item is GroupModel ->
          if (presentationOf(item).isVisible) unanswered(item.actionId) else emptyList()
        item.actionId in presentations -> emptyList()
        else -> listOf(item.actionId)
      }
    }

  /** The state the backend computed in this context; the registered one when it sent none. */
  fun presentationOf(action: ActionBaseModel) = presentationOf(action, presentations)

  fun dump() {
    for ((group, items) in children) {
      for (item in items.filterIsInstance<ActionBaseModel>()) {
        val presentation = presentationOf(item)
        log(
          "  $group > ${item.actionId} '${presentation.text}' flags=0x${presentation.flags.toString(16)}",
        )
      }
    }
  }

  fun entries(groupId: String, inUnshownGroup: Boolean): List<MenuEntry> =
    children[groupId]
      .orEmpty()
      .filter { child ->
        child !is ActionBaseModel || isShown(searchTagOf(presentationOf(child)))
      }
      .flatMap { child -> entry(child, inUnshownGroup) }
      .let { sent ->
        val own = clientItems[groupId] ?: return sent
        if (own.last) sent + own.item else listOf(own.item) + sent
      }

  /**
   * The run popup's rows by their [SEARCH_TAG], as `RunConfigurationsActionGroupPopup
   * .shouldBeShowing` (platform/execution-impl/.../ui/RunToolbarPopup.kt): with the popup's "All
   * Configurations" toggle open, all but hidden rows; closed, untagged, pinned and recent rows and
   * the regular rows IntelliJ shows anyway. A menu without the toggle shows all but hidden rows.
   * ponytail: no type-to-filter branch (tag != regular-dupe); Ideate's menus have no speed search.
   */
  private fun isShown(tag: String?): Boolean {
    if (tag == TAG_REGULAR_SHOW) return true
    val expanded = allConfigurationsExpanded() ?: true
    return if (expanded) tag != TAG_HIDDEN
    else tag == null || tag == TAG_PINNED || tag == TAG_RECENT
  }

  /** The `selected` state of this menu's "All Configurations" toggle; null when it has none. */
  private fun allConfigurationsExpanded(): Boolean? =
    children.values
      .flatten()
      .filterIsInstance<ActionBaseModel>()
      .firstOrNull { it.actionId == ALL_CONFIGURATIONS_TOGGLE }
      ?.let { selectedOf(presentationOf(it)) }

  private fun searchTagOf(presentation: PresentationModel): String? =
    presentation.clientProperties
      .orEmpty()
      .filterIsInstance<NameStringValue>()
      .firstOrNull { it.name == SEARCH_TAG }
      ?.value

  private fun entry(child: ActionRegistrationModel, inUnshownGroup: Boolean): List<MenuEntry> =
    when (child) {
      is SeparatorModel ->
        listOf(child.text?.takeIf { it.isNotBlank() }?.let(::MenuHeading) ?: MenuSeparator)
      // Blocked for clients, or an action Ideate has no part of.
      is ActionStubModel -> emptyList()
      is GroupModel -> {
        val presentation = presentationOf(child)
        val unshown = inUnshownGroup || child.actionId in ActionMenus.UNSHOWN_GROUPS
        when {
          !presentation.isVisible -> emptyList()
          // A group that can be performed is chosen like an item, e.g. a run configuration's row
          // in the run widget's popup; its submenu (Run with Coverage…) is the inline part.
          presentation.isPerformGroup ->
            listOf(
              MenuItem(
                label = ActionMenus.label(presentation),
                enabled = presentation.isEnabled && !unshown,
                iconPath = presentation.icon?.icon?.let(iconPath),
                id = child.actionId,
                onClick = { onItem(child.actionId, presentation) },
              ),
            )
          // A group that isn't a submenu shows its items in place.
          !presentation.isPopup && !isOpenInSubmenu(child.actionId) ->
            entries(child.actionId, unshown)
          else -> {
            val items =
              ActionMenus.tidy(entries(child.actionId, unshown)).let { shown ->
                if (child.actionId == REVEAL_GROUP && shown.size > REVEAL_GROUP_INLINE)
                  shown.map(::inOpenIn)
                else shown
              }
            // As ActionUpdater.expandGroupChild; a group that was never answered isn't empty.
            if (items.isEmpty() && presentation.isHideIfEmpty && child.actionId in children)
              return emptyList()
            listOf(
              SubMenu(
                ActionMenus.label(presentation),
                items,
                presentation.isEnabled && items.isNotEmpty(),
                presentation.icon?.icon?.let(iconPath),
                child.actionId,
              ),
            )
          }
        }
      }
      is ActionBaseModel -> {
        val presentation = presentationOf(child)
        if (!presentation.isVisible) emptyList()
        else {
          val text = ActionMenus.label(presentation)
          // Items whose result Ideate doesn't show yet stay greyed out.
          val unshown =
            inUnshownGroup ||
              (child.actionId in ActionMenus.UNSHOWN_ACTIONS && child.actionId !in shownActions) ||
              (child.actionId == ActionMenus.DOWNLOAD_FILE && DownloadFolders.unfinished == null)
          listOf(
            MenuItem(
              label = text,
              shortcut = ActionMenus.shortcutOf(child),
              checked = checkedOf(child, presentation),
              keyStroke = ActionMenus.keyStrokeOf(child),
              enabled = presentation.isEnabled && !unshown,
              iconPath = presentation.icon?.icon?.let(iconPath),
              id = child.actionId,
              keepOpen = child.actionId in ActionMenus.KEEP_POPUP_ACTIONS,
              onClick = { onItem(child.actionId, presentation) },
            ),
          )
        }
      }
      // ActionReferenceModel: the group's own lists name the action; nothing to show alone.
      is ActionModelWithId -> {
        log("Menu item ${child.actionId} (${child::class.simpleName}) not shown")
        emptyList()
      }
      else -> emptyList()
    }

  /**
   * `SmartPopupActionGroup.update`: Open In is a submenu from three visible items on. The backend
   * decides that without the client's own item, so it is counted here again. A submenu that is left
   * out as empty counts too, as IntelliJ counts before it drops those.
   */
  private fun isOpenInSubmenu(groupId: String): Boolean =
    groupId == REVEAL_GROUP && visibleCount(groupId) > REVEAL_GROUP_INLINE

  private fun visibleCount(groupId: String): Int =
    children[groupId].orEmpty().filterIsInstance<ActionBaseModel>().sumOf { child ->
      val presentation = presentationOf(child)
      when {
        !presentation.isVisible -> 0
        child is GroupModel && !presentation.isPopup && !presentation.isPerformGroup ->
          visibleCount(child.actionId)
        else -> 1
      }
    } + if (groupId in clientItems) 1 else 0

  /**
   * `RevealGroup.postProcessVisibleChildren`: the names of `<override-text place="RevealInPopup">`.
   */
  private fun inOpenIn(entry: MenuEntry): MenuEntry =
    when {
      entry is MenuItem && entry.id == "Terminal.OpenInReworkedTerminal" ->
        entry.copy(label = IdeateBundle.message("open.in.terminal"))
      entry is SubMenu && entry.id == "OpenInBrowserGroup" ->
        entry.copy(label = IdeateBundle.message("open.in.browser"))
      else -> entry
    }

  /** A toggle's state (`Toggleable`): the backend puts it in the presentation as `selected`. */
  private fun checkedOf(action: ActionBaseModel, presentation: PresentationModel): Boolean? =
    if (action !is ToggleActionModel) null else selectedOf(presentation)

  private fun selectedOf(presentation: PresentationModel): Boolean =
    presentation.clientProperties
      .orEmpty()
      .filterIsInstance<NameBooleanValue>()
      .firstOrNull { it.name == SELECTED }
      ?.value ?: false

  private companion object {
    const val SELECTED = "selected"

    /** Open In. Up to [REVEAL_GROUP_INLINE] items stand in the menu itself. */
    const val REVEAL_GROUP = "RevealGroup"
    const val REVEAL_GROUP_INLINE = 2

    // The run popup's row tags, named as in IntelliJ's RunToolbarPopup.kt.
    const val SEARCH_TAG = "SEARCH_TAG"
    const val TAG_PINNED = "pinned"
    const val TAG_RECENT = "recent"
    const val TAG_REGULAR_HIDE = "regular-hide"
    const val TAG_REGULAR_SHOW = "regular-show"
    const val TAG_REGULAR_DUPE = "regular-dupe"
    const val TAG_HIDDEN = "hidden"
  }
}

/** The run popup's "All Configurations" row (RunToolbarPopup.kt). */
internal const val ALL_CONFIGURATIONS_TOGGLE = "AllRunConfigurationsToggle"

// PresentationModel.flags: IntelliJ's `Presentation.myFlags` as they are (ActionsKt in
// intellij.rd.platform.jar), so the bits are Presentation's IS_ENABLED, IS_VISIBLE, IS_POPUP_GROUP,
// IS_PERFORM_GROUP and IS_HIDE_GROUP_IF_EMPTY. A run configuration's row in the run widget's popup
// is 0x8b3: a popup group
// that is also performed when chosen.
private const val ENABLED = 0x1
private const val VISIBLE = 0x2
private const val POPUP_GROUP = 0x10
private const val PERFORM_GROUP = 0x20
private const val HIDE_GROUP_IF_EMPTY = 0x40

internal val PresentationModel.isEnabled
  get() = flags and ENABLED != 0

internal val PresentationModel.isVisible
  get() = flags and VISIBLE != 0

internal val PresentationModel.isPopup
  get() = flags and POPUP_GROUP != 0

private val PresentationModel.isPerformGroup
  get() = flags and PERFORM_GROUP != 0

private val PresentationModel.isHideIfEmpty
  get() = flags and HIDE_GROUP_IF_EMPTY != 0

/**
 * [action]'s state in the context the backend answered for: [updated] by action id, merged over the
 * action's registered (template) presentation. The update leaves out (null) what is the same as the
 * template, e.g. Cut's text. The registered presentation when the backend sent none.
 */
internal fun presentationOf(
  action: ActionBaseModel,
  updated: Map<String, PresentationModel>,
): PresentationModel {
  val template = action.presentation
  val presentation = updated[action.actionId] ?: return template
  return PresentationModel(
    presentation.flags,
    presentation.text ?: template.text,
    presentation.icon ?: template.icon,
    presentation.description ?: template.description,
    presentation.clientProperties,
    presentation.shouldCache,
  )
}

/**
 * A key stroke as IntelliJ's menus show it (`KeymapUtil.getKeystrokeText`): `⇧⌘C` on a Mac,
 * `Ctrl+Shift+C` elsewhere. Codes are Java AWT's (`KeyEvent.VK_*`, `InputEvent.*_DOWN_MASK`).
 */
internal object KeyStrokes {
  /**
   * `KeymapTextContext.getKeystrokeText` (KeymapTextContext.java lines 155-169): on a Mac,
   * `MacKeymapUtil.getKeyStrokeText` (MacKeymapUtil.java lines 108-121), else the modifier names
   * then the key. Fixed choices: `isNativeShortcutSymbolsDisabled()` is false, `MacKeymapUtil.get`
   * returns the symbol, `isSimplifiedMacShortcuts` is false. Null for a key code IntelliJ has no
   * text for, as the hand-written table this replaces gave.
   */
  fun text(stroke: KeyStrokeModel, mac: Boolean): String? {
    val key = keyText(stroke.keyCode, mac) ?: return null
    val modifiers = stroke.modifiers
    fun has(newMask: Int, oldMask: Int) = modifiers and (newMask or oldMask) != 0
    return if (mac) {
      // MacKeymapUtil.getModifiersText (lines 50-61) then the key, no delimiter.
      buildString {
        if (has(0x80, 0x2)) append('\u2303') // CTRL: CONTROL
        if (has(0x200, 0x8)) append('\u2325') // ALT: OPTION
        if (has(0x40, 0x1)) append('\u21E7') // SHIFT: SHIFT
        if (has(0x100, 0x4)) append('\u2318') // META: COMMAND
        append(key)
      }
    } else {
      // getModifiersText(modifiers, true) (lines 201-225): KeyEvent.getKeyModifiersText, whose
      // AWT strings (awt.properties defaults) list Meta+Ctrl+Alt+Shift with "+"; plus after.
      listOfNotNull(
          "Meta".takeIf { has(0x100, 0x4) },
          "Ctrl".takeIf { has(0x80, 0x2) },
          "Alt".takeIf { has(0x200, 0x8) },
          "Shift".takeIf { has(0x40, 0x1) },
          key,
        )
        .joinToString("+")
    }
  }

  /**
   * `KeymapTextContext.getKeyText` (lines 171-190): ten literal keys, everything else the platform
   * default — `MacKeymapUtil.getKeyText` on a Mac, AWT's `KeyEvent.getKeyText` off it.
   */
  private fun keyText(code: Int, mac: Boolean): String? =
    when (code) {
      0xC0 -> "`" // VK_BACK_QUOTE
      0x6C -> "," // VK_SEPARATOR
      0x6E -> "." // VK_DECIMAL
      0x2F -> "/" // VK_SLASH
      0x5C -> "\\" // VK_BACK_SLASH
      0x2E -> "." // VK_PERIOD
      0x3B -> ";" // VK_SEMICOLON
      0x5D -> "]" // VK_CLOSE_BRACKET
      0x5B -> "[" // VK_OPEN_BRACKET
      0x3D -> "=" // VK_EQUALS
      else -> if (mac) macKeyText(code) ?: macAwtKeyText(code) else awtKeyText(code)
    }

  /** `MacKeymapUtil.NUM_PAD`. */
  private const val NUMPAD = "\u2328"

  /** `MacKeymapUtil.getKeyText` (MacKeymapUtil.java lines 67-106) with symbols enabled. */
  private fun macKeyText(code: Int): String? =
    when (code) {
      0x08 -> "\u232B" // VK_BACK_SPACE: BACKSPACE
      0x1B -> "\u238B" // VK_ESCAPE: ESCAPE
      0x09 -> "\u21E5" // VK_TAB: TAB
      0x20 -> "Space" // VK_SPACE
      0x7F -> "\u2326" // VK_DELETE: DELETE
      0x24 -> "\u2196" // VK_HOME: HOME
      0x23 -> "\u2198" // VK_END: END
      0x21 -> "\u21DE" // VK_PAGE_UP: PAGE_UP
      0x22 -> "\u21DF" // VK_PAGE_DOWN: PAGE_DOWN
      0x26 -> "\u2191" // VK_UP: UP
      0x28 -> "\u2193" // VK_DOWN: DOWN
      0x25 -> "\u2190" // VK_LEFT: LEFT
      0x27 -> "\u2192" // VK_RIGHT: RIGHT
      0x6D,
      0x2D -> "-" // VK_SUBTRACT, VK_MINUS
      0x0A -> "\u23CE" // VK_ENTER: RETURN
      0x0208 -> NUMPAD // VK_NUMBER_SIGN
      0x6A -> "$NUMPAD *" // VK_MULTIPLY
      0x6B,
      0x0209 -> "+" // VK_ADD, VK_PLUS
      0x6F -> "$NUMPAD/" // VK_DIVIDE
      in 0x60..0x69 -> "$NUMPAD${code - 0x60}" // VK_NUMPAD0 to VK_NUMPAD9
      else -> null // default: KeyEvent.getKeyText(code)
    }

  /**
   * AWT's `KeyEvent.getKeyText` (awt.properties defaults) for the codes Ideate's table had; AWT's
   * "Unknown keyCode: 0x…" stays null, as the table's `else -> null` was. Checked with the
   * JetBrains JBR's non-Mac toolkit.
   */
  private fun awtKeyText(code: Int): String? =
    when (code) {
      in 0x30..0x39,
      in 0x41..0x5A -> code.toChar().toString()
      in 0x70..0x7B -> "F${code - 0x6F}"
      0x08 -> "Backspace" // VK_BACK_SPACE
      0x09 -> "Tab" // VK_TAB
      0x0A -> "Enter" // VK_ENTER
      0x1B -> "Escape" // VK_ESCAPE
      0x20 -> "Space" // VK_SPACE
      0x21 -> "Page Up" // VK_PAGE_UP
      0x22 -> "Page Down" // VK_PAGE_DOWN
      0x23 -> "End" // VK_END
      0x24 -> "Home" // VK_HOME
      0x25 -> "Left" // VK_LEFT
      0x26 -> "Up" // VK_UP
      0x27 -> "Right" // VK_RIGHT
      0x28 -> "Down" // VK_DOWN
      0x2C -> "Comma" // VK_COMMA: not in getKeyText's switch, so AWT writes it
      0x2D -> "Minus" // VK_MINUS
      in 0x60..0x69 -> "NumPad-${code - 0x60}" // VK_NUMPAD0 to VK_NUMPAD9
      0x6A -> "NumPad *" // VK_MULTIPLY
      0x6B -> "NumPad +" // VK_ADD
      0x6D -> "NumPad -" // VK_SUBTRACT
      0x6F -> "NumPad /" // VK_DIVIDE
      0x0208 -> "Number Sign" // VK_NUMBER_SIGN
      0x0209 -> "Plus" // VK_PLUS
      0x7F -> "Delete" // VK_DELETE
      0x9B -> "Insert" // VK_INSERT
      0xDE -> "Quote" // VK_QUOTE
      else -> null
    }

  /**
   * AWT's `KeyEvent.getKeyText` on macOS (the LWCToolkit's awtosx.properties overrides), for the
   * Mac codes that fall through `macKeyText`: there the toolkit writes the punctuation as typed.
   */
  private fun macAwtKeyText(code: Int): String? =
    when (code) {
      0x2C -> "," // VK_COMMA
      0xDE -> "'" // VK_QUOTE
      else -> awtKeyText(code)
    }
}
