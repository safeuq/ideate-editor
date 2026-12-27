package io.github.safeuq.ideate.client.session

import androidx.compose.ui.graphics.toArgb
import com.intellij.psi.codeStyle.MinusculeMatcher
import com.intellij.psi.codeStyle.NameUtil
import com.intellij.util.text.matching.MatchingMode
import java.util.Base64
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Result of classifying a typed character during completion lookup. Port of
 * `DefaultCharFilter.acceptChar`
 * (platform/lang-impl/src/com/intellij/codeInsight/completion/DefaultCharFilter.java:16-27).
 */
internal enum class CharFilterResult {
  /** Add the character to the completion prefix. */
  ADD_TO_PREFIX,

  /**
   * Finish the lookup with the current item and this character; the item's insert handler decides
   * whether the character is added. Only when the lookup is focused and has a current item
   * (LookupTypedHandler.java:103-140), else the lookup hides.
   */
  SELECT_ITEM_AND_FINISH_LOOKUP,

  /** Close the lookup; the character is typed as usual. */
  HIDE_LOOKUP,
}

/**
 * Classifies [character] for completion lookup, porting `DefaultCharFilter.acceptChar`
 * (platform/lang-impl/src/com/intellij/codeInsight/completion/DefaultCharFilter.java:16-27).
 *
 * @param minusMatches True if adding `-` to the prefix still matches some item; only used for `-`.
 */
internal fun charFilterResult(
  character: Char,
  minusMatches: () -> Boolean = { false },
): CharFilterResult {
  return when {
    Character.isJavaIdentifierPart(character) -> CharFilterResult.ADD_TO_PREFIX
    character == '.' ||
      character == ',' ||
      character == ';' ||
      character == '=' ||
      character == ' ' ||
      character == ':' ||
      character == '(' -> CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP
    character == '-' ->
      if (minusMatches()) CharFilterResult.ADD_TO_PREFIX else CharFilterResult.HIDE_LOOKUP
    else -> CharFilterResult.HIDE_LOOKUP
  }
}

/** What a character typed while the popup is open does to it; see [typedInLookup]. */
internal enum class TypedInLookup {
  /** The character narrows the popup. */
  ADD_TO_PREFIX,

  /** Ideate drops its popup without telling the backend; the backend finishes its lookup. */
  LEAVE_TO_BACKEND,

  /** The popup closes (Cancel), then the character is typed as usual. */
  CANCEL,
}

/**
 * What Ideate does with its popup when [result] comes back for a typed character. JetBrains Client
 * sends every typed character to the backend as `RdTypeKeyRequest` (docs/edit-protocol-client.md,
 * 1.2), and the backend's own `LookupTypedHandler` (LookupTypedHandler.java:103-140) finishes its
 * lookup with that character when the lookup is focused and has a current item. The item's insert
 * handler then sees the real character. So for SELECT_ITEM_AND_FINISH_LOOKUP on a focused popup
 * with a selected item, Ideate only drops its own popup and lets the character go the same way.
 *
 * Example: `System.out.printl` with `println()` selected in a focused popup, then `(`: the result
 * is `System.out.println()` with the caret inside, as in JetBrains Client. Sending ItemSelected
 * first and then typing `(` gave `System.out.println(())` (checked live, 2026-12-06).
 */
internal fun typedInLookup(
  result: CharFilterResult,
  focused: Boolean,
  hasSelection: Boolean,
): TypedInLookup =
  when {
    result == CharFilterResult.ADD_TO_PREFIX -> TypedInLookup.ADD_TO_PREFIX
    result == CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP && focused && hasSelection ->
      TypedInLookup.LEAVE_TO_BACKEND
    else -> TypedInLookup.CANCEL
  }

internal const val COMPLETION_SERVICE =
  "com.intellij.platform.completion.common.split.RpcCompletionService"
private const val SERVICE = "com.intellij.platform.completion.common.split.RpcCompletionService"
private const val PROTOCOL = "com.intellij.platform.completion.common.protocol"

/**
 * Code completion over Fleet RPC (`RpcCompletionService`), the way JetBrains Client 263.7307.200
 * does it (docs/split-protocol.md, "Code completion"). One popup at a time. Runs on the rd
 * scheduler thread.
 *
 * - The backend asks for the autopopup after a typed letter (`autopopupRequests`); Ctrl+Space asks
 *   directly.
 * - A popup is a session: `OpenSession`, `StartRequest`, then items and their order arrive on
 *   `responseFlow`.
 * - Typing more sends `PrefixChanged`; the backend answers with a new order (`NewArrangement`).
 * - Choosing an item sends `ItemSelected` and inserts it as an rd edit (`EditorChooseLookupItem`).
 */
class Completion(
  private val fleet: FleetRpc,
  /**
   * Hands every element of the service's `responseFlow` to the handler. The backend keeps one such
   * flow per client and ends the earlier one with "Reconnection" when it is asked again, so the
   * connection subscribes once for all its projects ([BackendConnection.completionResponses]).
   */
  subscribeResponses: ((JsonObject) -> Unit) -> Unit,
  /** The connection's one `commandFlow` ([BackendConnection.completionCommands]). */
  private val commands: FleetRpc.OutgoingStream,
  /** `RdCodeWithMeProject.kernelProjectId`, e.g. `m3nniruk9k7j4qsibjui`. */
  private val kernelProjectId: String,
  private val editSessionFor: (kernelEditorId: String) -> Pair<String, EditSession>?,
  private val publish: (Lookup?) -> Unit,
  private val log: (String) -> Unit,
  /**
   * Runs the action with the path of `DeferredIconModel` [id]'s icon, now if the backend has sent
   * it on `ShellModel.deferredIconReady`, or when it does ([BackendPopups.whenIconReady]).
   */
  private val whenIconReady: (id: Long, use: (String) -> Unit) -> Unit = { _, _ -> },
) {
  private var popup: Popup? = null

  /** The popup that opens once the backend has answered the edits before it; [cancel] drops it. */
  private var opening: Opening? = null

  private class Opening(val edit: EditSession)

  /** True while [onResponse] runs: an icon ready then needs no [show] of its own. */
  private var handlingResponse = false

  /**
   * True once the backend has closed `autopopupRequests`; then [afterTyped] asks for the autopopup
   * itself.
   */
  private var autopopupLost = false

  init {
    subscribeResponses(::onResponse)
    // The backend reads its autopopup channel with consumeAsFlow
    // (BackendAutopopupScheduler.getRequestFlow), so a
    // client id gets it once: when a connection ends, the channel is closed for that client id. A
    // client that
    // reconnects with a stored identity (docs/connections.md) has the stream closed at once, every
    // time.
    fleet.subscribe(
      SERVICE,
      "autopopupRequests",
      buildJsonObject { put("projectId", id(kernelProjectId)) },
      onClosed = {
        autopopupLost = true
        log(
          "Autopopup requests closed by the backend; the client asks for the autopopup after typed letters itself",
        )
      },
    ) {
      onAutopopupRequest(it.jsonObject)
    }
  }

  /**
   * After [character] went into the document outside the popup: without the backend's autopopup
   * requests, a letter or '.' asks for the autopopup (invocation count 0), as the backend's typed
   * handler would have.
   */
  fun afterTyped(path: String, edit: EditSession, character: Char) {
    if (!autopopupLost || popup != null || opening?.edit === edit) return
    // ponytail: the backend's typed handler also skips strings and comments; here only the
    // backend's empty answer does.
    if (!Character.isJavaIdentifierStart(character) && character != '.') return
    openWhenAnswered(path, edit, invocationCount = 0)
  }

  private fun openWhenAnswered(path: String, edit: EditSession, invocationCount: Int) {
    val next = Opening(edit)
    opening = next
    edit.afterPendingEdits { if (opening === next) open(path, edit, invocationCount) }
  }

  private inner class Popup(
    val sessionId: String,
    val path: String,
    val edit: EditSession,
    var requestId: String,
    var prefix: String,
    val explicit: Boolean,
  ) {
    val items = LinkedHashMap<String, LookupItem>()

    /**
     * The request [items] are from, as `FrontendCompletionLookupMirror.requestId`. After
     * `RestartingAfterWriteAction` it stays the old one until the new request's first entries come:
     * the backend's lookup changes over with the first `LookupStateChanged` for them.
     */
    var itemsRequestId = requestId
    var weights = emptyMap<String, Int>()
    var nonMatched = emptySet<String>()
    var selectedId: String? = null
    var itemsFinished = false
    var focused = explicit
    var advertisement: String? = null
    /** Characters typed while the popup was open (IntelliJ's `LookupOffsets.additionalPrefix`). */
    var typedSinceOpen = 0

    /**
     * Items to show, in the backend's order (ascending weight). The backend's matched set wins: it
     * also matches in the middle of a name ("gre" → `Color.green`). Items it hasn't ranked yet are
     * checked here.
     */
    fun visible(): List<LookupItem> =
      items.values
        .filter {
          it.id !in nonMatched && (it.id in weights || matchesPrefix(prefix, it.lookupString))
        }
        // Grouped items ("Commands") come after the others, each group under its header.
        .sortedWith(
          compareBy<LookupItem>(
            { it.group != null },
            { it.groupOrder },
            { weights[it.id] ?: Int.MAX_VALUE },
          ),
        )
  }

  val isOpen
    get() = popup != null

  /** Ctrl+Space: a new popup, or more results (invocation 2) when one is open. */
  fun complete(path: String, edit: EditSession) {
    val current = popup
    if (current != null && current.edit === edit) {
      current.requestId = FleetRpc.newUid()
      sendStartRequest(current, invocationCount = 2)
    } else {
      openWhenAnswered(path, edit, invocationCount = 1)
    }
  }

  /**
   * A character typed into the editor of [edit]; returns false when the caller should type it as
   * usual.
   */
  fun typed(edit: EditSession, character: Char): Boolean {
    val current = popup?.takeIf { it.edit === edit }
    if (current == null) {
      if (charFilterResult(character) != CharFilterResult.ADD_TO_PREFIX) opening = null
      return false
    }
    // ponytail: Ideate has no client-side matcher for the `-` case; `minusMatches` always returns
    // false, so `-` always hides the lookup. The backend's matcher is unaffected.
    val action =
      typedInLookup(charFilterResult(character), current.focused, current.selectedId != null)
    when (action) {
      TypedInLookup.ADD_TO_PREFIX -> {
        edit.type(character)
        current.prefix += character
        current.typedSinceOpen++
        command("PrefixChanged") {
          put("requestId", id(current.requestId))
          put(
            "update",
            buildJsonObject {
              put("type", "$PROTOCOL.RpcPrefixUpdate.Append")
              put("char", character.toString())
            },
          )
        }
        show(current)
        return true
      }
      TypedInLookup.LEAVE_TO_BACKEND -> {
        // No CloseSession and no ItemSelected: the backend's lookup finishes itself.
        popup = null
        publish(null)
        return false
      }
      TypedInLookup.CANCEL -> {
        cancel()
        return false
      }
    }
  }

  /**
   * Backspace in the editor of [edit] while a popup is open; returns false when the caller should
   * handle it.
   */
  fun backspace(edit: EditSession): Boolean {
    val current = popup?.takeIf { it.edit === edit }
    if (current == null) {
      // The popup that is still to open hides by the same rule as an open one.
      if (
        opening?.edit !== edit ||
          backspaceInLookup(prefixBefore(edit).length, 0) == BackspaceInLookup.HIDE
      )
        opening = null
      return false
    }
    when (backspaceInLookup(current.prefix.length, current.typedSinceOpen)) {
      BackspaceInLookup.HIDE -> {
        cancel()
        return false
      }
      BackspaceInLookup.RESTART -> {
        // ponytail: a new popup rather than IntelliJ's restart in place; it may flicker once.
        cancel()
        edit.backspace()
        openWhenAnswered(current.path, edit, if (current.explicit) 1 else 0)
        return true
      }
      BackspaceInLookup.TRUNCATE -> Unit
    }
    edit.backspace()
    current.prefix = current.prefix.dropLast(1)
    current.typedSinceOpen--
    command("PrefixChanged") {
      put("requestId", id(current.requestId))
      put("update", buildJsonObject { put("type", "$PROTOCOL.RpcPrefixUpdate.Truncate") })
    }
    show(current)
    return true
  }

  fun key(key: LookupKey) {
    val current = popup ?: return
    val visible = current.visible()
    when (key) {
      LookupKey.UP,
      LookupKey.DOWN -> {
        if (visible.isEmpty()) return
        val index = visible.indexOfFirst { it.id == current.selectedId }.coerceAtLeast(0)
        val next = (index + if (key == LookupKey.UP) -1 else 1).mod(visible.size)
        current.focused = true
        select(current, visible[next].id)
      }
      LookupKey.ACCEPT ->
        visible.firstOrNull { it.id == current.selectedId }?.let(::accept)
          ?: visible.firstOrNull()?.let(::accept)
          ?: cancel()
      LookupKey.CANCEL -> cancel()
    }
  }

  /** A tap or click on a row. */
  fun choose(itemId: String) {
    popup?.items?.get(itemId)?.let(::accept)
  }

  /** Closes the popup without inserting anything (Esc, a click elsewhere, undo, …). */
  fun cancel() {
    opening = null
    val current = popup ?: return
    // The backend ignores a Cancel for another request than its lookup's, and an open lookup keeps
    // every later list from coming by itself. While a request starts again it can be either one.
    for (request in setOf(current.itemsRequestId, current.requestId)) command("LookupEvent") {
      put(
        "event",
        buildJsonObject {
          put("type", "$PROTOCOL.RpcLookupElementEvent.Cancel")
          put("projectId", id(kernelProjectId))
          put("requestId", id(request))
        },
      )
    }
    close(current)
  }

  private fun accept(item: LookupItem) {
    val current = popup ?: return
    // Same order as JetBrains Client: the session ends, the backend learns the chosen item, then
    // the text edit goes
    // out over rd. The backend runs the item's insert handler (parentheses, imports) and sends
    // those edits back.
    close(current)
    command("LookupEvent") {
      put(
        "event",
        buildJsonObject {
          put("type", "$PROTOCOL.RpcLookupElementEvent.ItemSelected")
          put("projectId", id(kernelProjectId))
          put("requestId", id(current.itemsRequestId))
          put("selectedItemId", id(item.id))
          put("itemPattern", current.prefix)
        },
      )
    }
    current.edit.chooseLookupItem(current.prefix, item.lookupString)
  }

  private fun onAutopopupRequest(request: JsonObject) {
    // {"editorId":{"id":"70vmfjiscs4p4bgvtqfk"},"completionType":"BASIC","caretModelVersion":57,"documentVersion":211}
    val editorId = request["editorId"]!!.jsonObject.string("id")
    val (path, edit) = editSessionFor(editorId) ?: return
    // Like JetBrains Client: a request for an editor state that has changed since is stale.
    if (
      request["caretModelVersion"]!!.jsonPrimitive.int != edit.caretModelVersion ||
        request["documentVersion"]!!.jsonPrimitive.int != edit.documentVersionValue
    )
      return
    if (popup?.edit === edit || opening?.edit === edit) return
    open(path, edit, invocationCount = 0)
  }

  private fun prefixBefore(edit: EditSession) =
    edit.text.substring(0, edit.caret).takeLastWhile(Character::isJavaIdentifierPart)

  private fun open(path: String, edit: EditSession, invocationCount: Int) {
    cancel()
    val prefix = prefixBefore(edit)
    val current =
      Popup(
        FleetRpc.newUid(),
        path,
        edit,
        FleetRpc.newUid(),
        prefix,
        explicit = invocationCount > 0,
      )
    popup = current
    command("OpenSession") {
      put("sessionId", id(current.sessionId))
      put("editorId", id(edit.kernelEditorId!!))
      put("projectId", id(kernelProjectId))
    }
    sendStartRequest(current, invocationCount)
  }

  private fun sendStartRequest(current: Popup, invocationCount: Int) {
    command("StartRequest") {
      put(
        "request",
        buildJsonObject {
          put("id", id(current.requestId))
          put("sessionId", id(current.sessionId))
          put("editorId", id(current.edit.kernelEditorId!!))
          put("projectId", id(kernelProjectId))
          put("startingEditorVersion", current.edit.caretModelVersion)
          put("startingDocumentVersion", current.edit.documentVersionValue)
          put("completionType", "BASIC")
          put("invocationCount", invocationCount)
          put("isWriteActionRestart", false)
        },
      )
    }
  }

  private fun onResponse(element: JsonObject) {
    val current = popup ?: return
    if (element["sessionId"]?.jsonObject?.string("id") != current.sessionId) return
    val event = element["event"]!!.jsonObject
    if (event["requestId"]?.jsonObject?.string("id") != current.requestId) return
    when (event.string("type").removePrefix("$PROTOCOL.RpcCompletionResponseEvent.")) {
      "NewItems" -> {
        if (current.itemsRequestId != current.requestId) {
          current.items.clear()
          current.selectedId = null
          current.itemsRequestId = current.requestId
        }
        handlingResponse = true
        try {
          event["newItems"]!!.jsonArray.forEach { json -> addItem(current, json.jsonObject) }
        } finally {
          handlingResponse = false
        }
        arrange(current, event["completionArrangement"]!!.jsonObject)
      }
      "NewArrangement" -> arrange(current, event["completionArrangement"]!!.jsonObject)
      "Advertisement" -> current.advertisement = event.string("message")
      "CompletionItemsFinished" -> {
        current.itemsFinished = true
        // The request that started again found nothing: the old entries don't count any more.
        if (current.itemsRequestId != current.requestId) current.items.clear()
        // IntelliJ shows no autopopup without items.
        if (current.visible().isEmpty()) {
          if (current.explicit) log("No suggestions")
          cancel()
          return
        }
      }
      "CompletionFinished" -> {
        // The backend restarted the request after a write action: follow the new request id.
        val reason = event["reason"]!!.jsonObject
        if (reason.string("type").endsWith("RestartingAfterWriteAction")) {
          current.requestId = reason["request"]!!.jsonObject["id"]!!.jsonObject.string("id")
          current.itemsFinished = false
        }
      }
      // BackendSettings, AddWatchedPrefix, Advertisement, ExpensivePresentations,
      // ModCommandResults: not used yet.
      else -> return
    }
    show(current)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/243
   *
   * An item's icon can be a `DeferredIconModel`: its base icon (the file type's, e.g.
   * `expui/fileTypes/java.svg` for a local variable of `Main.java`) stands in until the backend
   * sends the real one, `expui/nodes/variable.svg`, on `ShellModel.deferredIconReady` under the
   * same id. JetBrains Client 263.7307.200 shows the real icon (protocol trace in
   * docs/plans/search-everywhere-actions.md); so does this.
   */
  private fun addItem(current: Popup, json: JsonObject) {
    val item = toLookupItem(json)
    current.items[item.id] = item
    val iconId = deferredIconId(json["presentation"]?.jsonObject?.get("icon")) ?: return
    whenIconReady(iconId) { path ->
      val shown = current.items[item.id] ?: return@whenIconReady
      current.items[item.id] = shown.copy(iconPath = path)
      if (!handlingResponse) show(current)
    }
  }

  private fun arrange(current: Popup, arrangement: JsonObject) {
    // {"weightsOfMatchedItems":[{"id":{"id":"i1"},"weight":0}],"nonMatchedItems":[{"id":"i9"}],"startMatches":[…]}
    current.weights =
      arrangement["weightsOfMatchedItems"]?.jsonArray.orEmpty().associate {
        it.jsonObject["id"]!!.jsonObject.string("id") to it.jsonObject["weight"]!!.jsonPrimitive.int
      }
    current.nonMatched =
      arrangement["nonMatchedItems"]?.jsonArray.orEmpty().map { it.jsonObject.string("id") }.toSet()
  }

  private fun show(current: Popup) {
    if (popup !== current) return
    val visible = current.visible()
    // The backend analyses nothing while its lookup is open, so an empty one must not stay.
    if (
      !current.explicit &&
        !current.focused &&
        current.itemsFinished &&
        autopopupIsMeaningless(visible, current.edit.text, current.edit.caret, current.prefix)
    )
      return cancel()
    if (visible.none { it.id == current.selectedId })
      visible.firstOrNull()?.let { select(current, it.id, publishNow = false) }
    publish(
      Lookup(
        current.path,
        visible,
        visible.indexOfFirst { it.id == current.selectedId }.coerceAtLeast(0),
        current.prefix,
        current.focused,
        current.advertisement,
        current.itemsRequestId,
      ),
    )
  }

  private fun select(current: Popup, itemId: String, publishNow: Boolean = true) {
    current.selectedId = itemId
    command("LookupEvent") {
      put(
        "event",
        buildJsonObject {
          put("type", "$PROTOCOL.RpcLookupElementEvent.LookupStateChanged")
          put("requestId", id(current.itemsRequestId))
          put("selectedItemId", buildJsonObject { put("value", id(itemId)) })
          // Recorded: SEMI_FOCUSED for the autopopup (Enter still inserts); explicit completion is
          // FOCUSED.
          put("focusDegree", if (current.focused) "FOCUSED" else "SEMI_FOCUSED")
          put("sortedItemIds", buildJsonArray { current.visible().forEach { add(id(it.id)) } })
        },
      )
    }
    if (publishNow) show(current)
  }

  private fun close(current: Popup) {
    command("CloseSession") { put("sessionId", id(current.sessionId)) }
    if (popup === current) popup = null
    publish(null)
  }

  private fun command(type: String, fields: JsonObjectBuilder.() -> Unit) =
    commands.send(
      buildJsonObject {
        put("type", "$PROTOCOL.RpcCompletionCommand.$type")
        fields()
      },
    )

  private fun id(value: String) = buildJsonObject { put("id", value) }
}

internal enum class BackspaceInLookup {
  /** Drop the last character typed while the popup was open (`RpcPrefixUpdate.Truncate`). */
  TRUNCATE,
  /** Complete again for the shorter prefix. */
  RESTART,
  /** Close the popup; the caller deletes the character. */
  HIDE,
}

/**
 * What Backspace does to an open popup, as IntelliJ's lookup `BackspaceHandler` and
 * `BaseCompletionLookupArranger.prefixTruncated` decide; JetBrains Client runs the same lookup. A
 * character typed while the popup was open is truncated. Past those, completion restarts while the
 * caret stays after the prefix's start, and the popup hides when it reaches it.
 *
 * Example: `psvm` with the popup opened after `p` (`svm` typed into it): three Backspaces truncate,
 * the fourth deletes `p` and hides the popup. Ctrl+Space after `psvm`: Backspace restarts for
 * `psv`, `ps` and `p`, then hides.
 */
internal fun backspaceInLookup(prefixLength: Int, typedSinceOpen: Int): BackspaceInLookup =
  when {
    typedSinceOpen > 0 -> BackspaceInLookup.TRUNCATE
    prefixLength > 1 -> BackspaceInLookup.RESTART
    else -> BackspaceInLookup.HIDE
  }

/**
 * Whether an autopopup with [items] has nothing to offer: none is left, or the [text] has each
 * already where the [prefix] before the [caret] starts, e.g. only `total` after "total" was typed
 * (`CompletionProgressIndicator.hideAutopopupIfMeaningless`).
 */
internal fun autopopupIsMeaningless(
  items: List<LookupItem>,
  text: String,
  caret: Int,
  prefix: String,
): Boolean = items.all {
  !it.worthShowing && text.startsWith(it.lookupString, caret - prefix.length)
}

private fun toLookupItem(item: JsonObject): LookupItem {
  val presentation = item["presentation"]!!.jsonObject
  fun flag(name: String) = presentation[name]?.jsonPrimitive?.boolean ?: false
  return LookupItem(
    id = item["id"]!!.jsonObject.string("id"),
    lookupString = item.string("lookupString"),
    itemText =
      presentation["itemText"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() }
        ?: item.string("lookupString"),
    tail =
      presentation["tail"]?.jsonArray.orEmpty().joinToString("") { it.jsonObject.string("text") },
    typeText = presentation["typeText"]?.jsonPrimitive?.content.orEmpty(),
    iconPath = iconPath(presentation["icon"]),
    bold = flag("itemTextBold"),
    strikeout = flag("strikeout"),
    // {"order":1,"displayName":"Commands"}
    group = (item["completionGroup"] as? JsonObject)?.string("displayName"),
    groupOrder = (item["completionGroup"] as? JsonObject)?.get("order")?.jsonPrimitive?.int ?: 0,
    worthShowing = item["isWorthShowingInAutoPopup"]?.jsonPrimitive?.boolean ?: false,
  )
}

/**
 * The path inside an `IconId`. Its `serializedValue` is a binary blob in base 64 holding the path
 * and plugin id as UTF-16LE strings, e.g. `expui/nodes/variable.svg` and `com.intellij`. The first
 * string ending in `.svg` is the path.
 */
internal fun iconPath(icon: JsonElement?): String? {
  val blob =
    (icon as? JsonObject)?.get("serializedValue")?.takeIf { it != JsonNull }?.jsonPrimitive?.content
      ?: return null
  val bytes = Base64.getDecoder().decode(blob)
  val text = StringBuilder()
  val strings = mutableListOf<String>()
  var index = 0
  while (index + 1 < bytes.size) {
    val low = bytes[index].toInt() and 0xFF
    val isCharacter = bytes[index + 1].toInt() == 0 && low in 0x20..0x7E
    if (isCharacter) {
      text.append(low.toChar())
      index += 2
    } else {
      if (text.length >= 4) strings += text.toString()
      text.clear()
      index += 1
    }
  }
  if (text.length >= 4) strings += text.toString()
  val path = strings.firstOrNull { it.endsWith(".svg") } ?: return null
  return colorizeColor(bytes)?.let { "$COLORIZE_PREFIX$it/$path" } ?: path
}

/** `DeferredIconModel`'s RdId as its 8 bytes on the wire. */
private val DEFERRED_ICON_MODEL_ID =
  byteArrayOf(
    0x3E,
    0x3D,
    0x5D,
    0xDE.toByte(),
    0xB1.toByte(),
    0xE4.toByte(),
    0xF6.toByte(),
    0xAD.toByte(),
  )

/**
 * The id of a `DeferredIconModel` blob, or null for any other icon. rd's polymorphic form: type id
 * (8 bytes), length (4), then the model's `id`, a little-endian long, e.g. 82; its base icon
 * follows.
 */
internal fun deferredIconId(icon: JsonElement?): Long? {
  val blob =
    (icon as? JsonObject)?.get("serializedValue")?.takeIf { it != JsonNull }?.jsonPrimitive?.content
      ?: return null
  val bytes = Base64.getDecoder().decode(blob)
  if (bytes.size < 20 || !bytes.copyOf(8).contentEquals(DEFERRED_ICON_MODEL_ID)) return null
  return (0..7).fold(0L) { value, index ->
    value or ((bytes[12 + index].toLong() and 0xFF) shl 8 * index)
  }
}

/** `ColorizedIconModel`'s RdId, -702882555496617616, as its 8 bytes on the wire. */
private val COLORIZED_ICON_MODEL_ID =
  byteArrayOf(0x70, 0x29, 0xCE.toByte(), 0x30, 0x0A, 0xDC.toByte(), 0x3E, 0xF6.toByte())

/**
 * The tint of a `ColorizedIconModel` blob as `RRGGBB`, or null for any other icon. The blob is rd's
 * polymorphic form: id (8 bytes), length (4), then `color` and `base`, each again id, length, body.
 * The colour's body is four ints, e.g. 214, 77, 91, 255 for the red of
 * `HighlightDisplayLevel.ERROR` (a white `inspectionsError.svg` tinted by `ColorizeProxyIcon`).
 *
 * ponytail: reads only an outermost `ColorizedIconModel` with a 16 byte colour; decode the blob
 * with rd's serializers into `IconModel` when other wrappers matter.
 */
internal fun colorizeColor(bytes: ByteArray): String? {
  if (bytes.size < 40 || !bytes.copyOf(8).contentEquals(COLORIZED_ICON_MODEL_ID)) return null
  fun int(offset: Int) =
    (0..3).fold(0) { value, index ->
      value or ((bytes[offset + index].toInt() and 0xFF) shl 8 * index)
    }
  if (int(20) != 16) return null
  val channels = listOf(int(24), int(28), int(32))
  if (channels.any { it !in 0..255 }) return null
  return channels.joinToString("") { "%02X".format(it) }
}

/**
 * Prefix of a tinted icon's path, e.g.
 * `colorize/D64D5B/expui/general/inspections/inspectionsError.svg`.
 */
const val COLORIZE_PREFIX = "colorize/"

/**
 * A `ColorizedIconModel`'s icons with its tint kept, e.g. `RgbaColor(214, 77, 91, 255)` and
 * `expui/general/inspections/inspectionsError.svg` →
 * `colorize/D64D5B/expui/general/inspections/inspectionsError.svg`. A tint that doesn't resolve (a
 * name the theme lacks) leaves the paths as they are.
 */
internal fun tinted(
  color: com.jetbrains.rd.ide.model.AbstractColor,
  paths: List<String>,
): List<String> {
  val tint =
    io.github.safeuq.ideate.client.ui.lux.resolveLuxColor(color)?.let {
      "%06X".format(it.toArgb() and 0xFFFFFF)
    } ?: return paths
  return paths.map { "$COLORIZE_PREFIX$tint/$it" }
}

/**
 * IntelliJ's completion matcher (`CamelHumpMatcher`, as `BaseCompletionService.createMatcher`
 * builds it): `NameUtil.buildMatcher` over `"*" + prefix` (middle matching,
 * `ide.completion.middle.matching` is on by default; a `.` becomes `". "`), the first letter's case
 * counting (`CodeInsightSettings.COMPLETION_CASE_SENSITIVE` defaults to `FIRST_LETTER`). The
 * protocol doesn't say whether an item is case-sensitive, so every item gets
 * `prefixMatchersInternal`'s second try for case-insensitive items: the same pattern ignoring case.
 * Returns the matched positions (painted blue in the popup), or null. Examples: "gre" in "greeting"
 * → {0, 1, 2}; "gre" in "getRegistry" → {0, 3, 4}; "re" in "greeting" → {1, 2}; "gre" in "Greeting"
 * → {0, 1, 2}; "gx" in "greeting" → null.
 */
internal fun matchedIndices(prefix: String, name: String): Set<Int>? {
  if (prefix.isEmpty()) return emptySet()
  val fragments = matchersFor(prefix).firstNotNullOfOrNull { it.match(name) }
  return fragments?.flatMapTo(mutableSetOf()) { it.startOffset until it.endOffset }
}

/** The last prefix's two matchers, so a 500-item lookup builds them once per typed letter. */
@Volatile private var lastMatchers: Pair<String, List<MinusculeMatcher>>? = null

private fun matchersFor(prefix: String): List<MinusculeMatcher> {
  lastMatchers?.let { (cached, matchers) -> if (cached == prefix) return matchers }
  val pattern = "*" + prefix.replace(".", ". ").trim()
  val matchers =
    listOf(MatchingMode.FIRST_LETTER, MatchingMode.IGNORE_CASE).map {
      NameUtil.buildMatcher(pattern).withMatchingMode(it).build()
    }
  lastMatchers = prefix to matchers
  return matchers
}

internal fun matchesPrefix(prefix: String, name: String) = matchedIndices(prefix, name) != null
