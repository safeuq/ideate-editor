package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.kernel.DEBUGGER_RPC_PACKAGE
import io.github.safeuq.ideate.client.kernel.JsonWithFlows
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What a piece of a value's text is; the theme and the editor's scheme give the colours. */
enum class ValueStyle {
  PLAIN,
  NAME,
  CHANGED_NAME,
  TYPE,
  STRING,
  NUMBER,
  KEYWORD,
  ESCAPE,
  COMMENT,
  ERROR,
  LOADING,
  /** Set Value was sent. */
  MODIFYING,
}

data class ValueText(val text: String, val style: ValueStyle)

/** `XValueMarkerDto`: the label of a marked object, e.g. "first"; [color] is ARGB. */
data class ValueMark(val label: String, val color: Long?)

/**
 * `XFullValueEvaluatorDto`: the backend has more than the row shows, e.g. a text of 5,000
 * characters. [link] is the link after the value, e.g. "View"; without [popup] the full value isn't
 * for reading, e.g. a click on it only loads something.
 */
data class FullValue(val id: JsonElement, val link: String, val popup: Boolean)

/** The answer to a [FullValue], or the backend's words for why there is none. */
data class FullText(val text: String, val failed: Boolean = false)

/**
 * `PinnedItemInfo`: the member [name] of every value of type [parentTag] shows first, e.g. `size`
 * of `java.util.ArrayList`.
 */
data class PinnedMember(val parentTag: String, val name: String)

/** `XPinToTopData`: whether a value can be pinned, and what it is called for that. */
data class PinData(
  val canBePinned: Boolean,
  /** The value's type, for the members in it. */
  val tag: String?,
  /** Not null: the debugger itself says whether the value is pinned. */
  val pinned: Boolean?,
  /** In place of the row's name. */
  val memberName: String?,
  /** In place of the parent's [tag]. */
  val parentTag: String?,
)

/** A row of the variables tree: a value, a group of values, or a message. */
data class DebugValue(
  val id: Int,
  /** The row it is a child of; null at the top. */
  val parent: Int?,
  val place: Place,
  val name: String,
  val text: List<ValueText>,
  /** The `XValueId` or `XValueGroupId`, with its type; null for a message. */
  val container: JsonElement? = null,
  val iconPath: String? = null,
  val hasChildren: Boolean = false,
  /** Something is still being worked out for this row. */
  val waiting: Boolean = false,
  /** Asks for the next children; set for the "more items" row. */
  val more: (() -> Unit)? = null,
  /** What Copy Value copies: the value without quotes and escapes; null until it is there. */
  val raw: String? = null,
  val fullValue: FullValue? = null,
  /** The watch whose row this is. */
  val watch: DebugWatch? = null,
  /** The order among the watches: even, so that a new one fits between two. */
  val order: Int = 0,
  /** The value alone, or its type when it is empty (`LinePainter.createPresentation`). */
  val value: String = "",
  /** Where the editor shows it: the variable's declaration, and lines that use it. */
  val inlineAt: List<DebugPosition> = emptyList(),
  /** `XValueDto.textProvider`: [text] of a value that is a text, e.g. a String. */
  val textProvider: Flow<JsonWithFlows>? = null,
  /** The whole text, or its start when there is a [fullValue]; null for a value that is no text. */
  val plainText: String? = null,
  /** `XValueDto.canBeModified`: Set Value can change it. */
  val canBeModified: Boolean = false,
  /** `XDescriptor.kind`: the debugger it comes from, e.g. "JavaValue", also for Kotlin. */
  val kind: String? = null,
  /** `JavaValueDescriptor.isString`. */
  val isString: Boolean = false,
  /** `JavaValueDescriptorState.lastRenderer`: the one that made [text]; only of a Java value. */
  val renderer: JavaRenderer? = null,
  /** `JavaValueDescriptorState.applicableRenderers`: those that fit the value. */
  val renderers: List<JavaRenderer> = emptyList(),
  /** `JavaValueDescriptor.objectReferenceInfo`; null for what is no Java object, e.g. an int. */
  val javaObject: JavaObject? = null,
  /** Goes up when the children have to be asked for again. */
  val renewed: Int = 0,
  /** `XValueDto.canNavigateToSource`: Jump To Source opens where it is declared. */
  val hasSource: Boolean = false,
  /** `XValueDto.canNavigateToTypeSource`: Jump To Type Source opens its class. */
  val hasTypeSource: Boolean = false,
  /** `XValueDto.pinToTopData`; null when its debugger pins nothing. */
  val pin: PinData? = null,
  /** `XValueDto.canMarkValue`: an object, not e.g. an int. */
  val canBeMarked: Boolean = false,
  /** `XValueDto.valueMark`: every row with the same object has it. */
  val mark: ValueMark? = null,
) {
  val isWatch: Boolean
    get() = place == Place.WATCH

  /** An `XValueNodeImpl`, no group or message. */
  val canBeWatched: Boolean
    get() = watch != null || container?.jsonObject?.let(::typeOf) == "XValueId"

  /** A paused watch without a value: a link evaluates it once (`WatchNodeImpl.EvaluateLink`). */
  val canEvaluateOnce: Boolean
    get() = watch?.paused == true && !waiting && raw == null

  /** An `XValueId` as such, without the type an `XContainerId` needs. */
  val valueId: JsonObject
    get() = JsonObject(checkNotNull(container) { "The row has no value" }.jsonObject - "type")

  val isJava
    get() = kind == "JavaValue"

  /**
   * The expression that gives this text the value [text]; null when it is no text, or its debugger
   * has no `XValueTextModificationPreparator`, which only Java's has.
   */
  fun textExpression(text: String): String? =
    if (plainText == null || !canBeModified || !isJava) null else javaStringLiteral(text)

  /** The start of [text] that stays while the value is being changed, e.g. `total = `. */
  val nameAndSeparator: List<ValueText>
    get() =
      text.take(
        if (text.firstOrNull()?.style in setOf(ValueStyle.NAME, ValueStyle.CHANGED_NAME)) 2 else 1,
      )

  /** `WatchNodeImpl.shouldUpdateInlineDebuggerData`: a watch and a result don't show there. */
  val canBeInline: Boolean
    get() =
      !waiting &&
        place != Place.WATCH &&
        place != Place.RESULT &&
        container?.jsonObject?.let(::typeOf) == "XValueId"

  /** The order among the rows of one parent (`XValueContainerNode.getChildren`). */
  enum class Place {
    /** "Inline Watches", with those watches as its children (`InlineWatchesRootNode`). */
    INLINE_WATCHES,
    /** What the Evaluate field's expression gave. */
    RESULT,
    /** The Evaluate dialog's only row (`EvaluatingExpressionRootNode`). */
    DIALOG_RESULT,
    WATCH,
    MESSAGE,
    TOP,
    VALUE,
    BOTTOM,
    /** "Collecting data…" and "more items": gone when the children are all there. */
    TEMPORARY,
  }
}

/**
 * What the user did with a frame's variables, and the values seen, by the rows' names from the top:
 * the next pause in the same method opens the same rows (`XDebuggerTreeState`).
 */
data class VariablesMemory(
  val expanded: Set<List<String>> = emptySet(),
  val selected: Set<List<String>> = emptySet(),
  val values: Map<List<String>, String> = emptyMap(),
  /** The values the editor showed, by name and line (`InlineDebugRenderer.LinePainter.CACHE`). */
  val inline: Map<Pair<String, Int>, InlineText> = emptyMap(),
)

/**
 * The variables of [frame], as IntelliJ's `XDebuggerTree` holds them. The functions take the
 * backend's `XValueComputeChildrenEvent`s and the user's choices.
 */
data class DebugVariables(
  /** The [DebugFrame.id] they belong to. */
  val frame: JsonElement,
  val memory: VariablesMemory = VariablesMemory(),
  val rows: Map<Int, DebugValue> = emptyMap(),
  val expanded: Set<Int> = emptySet(),
  val selected: Int? = null,
  /** The other selected rows, and where Shift's range starts, as in [ProjectTree]. */
  val alsoSelected: Set<Int> = emptySet(),
  val anchor: Int? = null,
  /**
   * The row with a field in it: a watch's for its expression, where a row without a [DebugWatch] is
   * a new one's, any other for its value.
   */
  val editing: Int? = null,
  /** What the field for a value starts with (`XValueModifier.calculateInitialValueEditorText`). */
  val initialValue: String? = null,
  /** [memory] as it was at the pause before: what a value has changed from. */
  private val before: VariablesMemory? = null,
  private val nextId: Int = 0,
) {
  private val selectedRows
    get() = setOfNotNull(selected) + alsoSelected

  /** While the program runs, and after it: a watch then shows without a value. */
  private val isWithoutFrame
    get() = frame == JsonNull

  /** `XRemoveAllWatchesAction.isEnabled`: any row is enough, it needs no watch. */
  val canRemoveAllWatches: Boolean
    get() = rows.isNotEmpty()

  /** Whether the top rows are all there with their values. */
  val settled: Boolean
    get() = rows.isNotEmpty() && rows.values.none { it.parent == null && it.waiting }

  /** `getPinInfo`: what pinning [row] pins; null when it can't be pinned, e.g. in a group. */
  fun pinnedMember(row: DebugValue): PinnedMember? {
    val pin = row.pin?.takeIf { it.canBePinned } ?: return null
    val tag = pin.parentTag ?: rows[row.parent]?.pin?.tag ?: return null
    return PinnedMember(tag, pin.memberName ?: row.name)
  }

  /** `XValueNodeImpl.isPinned`, with the project's [pinned] members. */
  fun isPinned(row: DebugValue, pinned: Set<PinnedMember>): Boolean =
    row.pin?.pinned ?: (pinnedMember(row)?.let(pinned::contains) == true)

  /** The editor shows row [id]'s value at [position]. */
  fun shownAt(id: Int, position: DebugPosition): DebugVariables {
    val row = rows[id] ?: return this
    if (row.inlineAt.any { it.line == position.line }) return this
    val placed = row.copy(inlineAt = row.inlineAt + position)
    return copy(rows = rows + (id to placed)).rememberingInline(placed)
  }

  /** With the [text] of row [id], an `XValueTextProviderDto`. */
  fun withPlainText(id: Int, text: JsonObject): DebugVariables {
    val row = rows[id] ?: return this
    val shown =
      text["textValue"]?.jsonPrimitive?.contentOrNull.orEmpty().takeIf {
        text.getValue("shouldShowTextValue").jsonPrimitive.boolean
      }
    return copy(rows = rows + (id to row.copy(plainText = shown)))
  }

  /** With the text of the evaluated expression's value, an `XValueTextProviderDto`. */
  fun resultText(text: JsonElement): DebugVariables {
    val row = rows.values.firstOrNull { it.place == DebugValue.Place.RESULT } ?: return this
    return withPlainText(row.id, text.jsonObject)
  }

  private fun rememberingInline(row: DebugValue) =
    copy(
      memory =
        memory.copy(
          inline =
            memory.inline +
              row.inlineAt.map {
                val at = row.name to it.line
                at to (memory.inline[at]?.then(row.value) ?: InlineText(row.value))
              },
        ),
    )

  /**
   * The text moved: [lineOf] tells where the values behind a line are now; null takes them away.
   */
  fun withInlineMoved(lineOf: (Int) -> Int?): DebugVariables {
    fun DebugPosition.moved() = lineOf(line)?.let { copy(line = it) }
    return copy(
      rows =
        rows.mapValues { (_, row) ->
          if (row.inlineAt.isEmpty()) row
          else row.copy(inlineAt = row.inlineAt.mapNotNull { it.moved() })
        },
      memory =
        memory.copy(
          inline =
            memory.inline.entries
              .mapNotNull { (at, text) -> lineOf(at.second)?.let { (at.first to it) to text } }
              .toMap(),
        ),
    )
  }

  /** `InlineWatchNodeImpl`: with [watch]'s value behind its line of the file [fileId]. */
  fun showingInline(watch: DebugWatch, fileId: JsonElement): DebugVariables {
    val place = watch.place ?: return this
    val row = rows.values.firstOrNull { it.watch === watch && !it.waiting } ?: return this
    // It is the leftmost value there (`XDebuggerInlayUtil`).
    return shownAt(row.id, DebugPosition(fileId, place.line, -1))
  }

  /** The values behind the lines of the frame's file, from the left (`XDebuggerInlayUtil`). */
  fun inlineValues(): Map<Int, List<InlineValue>> =
    rows.values
      .flatMap { row -> row.inlineAt.map { it to row } }
      .sortedBy { (position, _) -> position.offset }
      .groupBy({ (position, _) -> position.line }) { (position, row) ->
        val text = memory.inline.getValue(row.name to position.line)
        // XDebuggerUIConstants.ERROR_MESSAGE_ICON, by its old or its new path.
        val isError = row.iconPath?.endsWith("/error.svg") == true
        InlineValue(row.name, if (isError) emptyList() else text.pieces(), row.id, row.isWatch)
      }

  /** The names from the top down to [row]. */
  internal fun path(row: DebugValue): List<String> =
    row.parent?.let(rows::get)?.let(::path).orEmpty() +
      // Not the path of a variable called "result", or of the variable that is watched.
      when (row.place) {
        DebugValue.Place.RESULT -> "= ${row.name}"
        DebugValue.Place.WATCH -> "= watch ${row.name}"
        else -> row.name
      }

  private fun adding(added: List<DebugValue>) =
    copy(
      rows =
        rows + added.mapIndexed { index, row -> (nextId + index) to row.copy(id = nextId + index) },
      nextId = nextId + added.size,
    )

  private fun without(parent: Int?, vararg places: DebugValue.Place) =
    copy(rows = rows.filterValues { it.parent != parent || it.place !in places })

  /** The children of [parent] are asked for: "Collecting data…" stands in for them. */
  fun loading(parent: Int?) =
    without(parent, DebugValue.Place.TEMPORARY)
      .adding(
        listOf(
          DebugValue(
            0,
            parent,
            DebugValue.Place.TEMPORARY,
            "",
            listOf(ValueText(IdeateBundle.message("debug.collecting.data"), ValueStyle.LOADING)),
            waiting = true,
          ),
        ),
      )

  /** `WatchesRootNode.addResultNode`: the row for a new result, in place of the older one. */
  fun evaluating(name: String = IdeateBundle.message("debug.result")): DebugVariables {
    val before = without(null, DebugValue.Place.RESULT)
    val row =
      DebugValue(
        before.nextId,
        null,
        DebugValue.Place.RESULT,
        name,
        collecting(name),
        waiting = true,
      )
    return before.copy(rows = before.rows + (row.id to row), nextId = row.id + 1).selecting(row.id)
  }

  /** `EvaluatingExpressionRootNode`: the only row while the dialog's expression is evaluated. */
  fun evaluatingInDialog(): DebugVariables {
    val row =
      DebugValue(
        ROOT,
        null,
        DebugValue.Place.DIALOG_RESULT,
        IdeateBundle.message("debug.result"),
        listOf(ValueText(IdeateBundle.message("debug.evaluating"), ValueStyle.LOADING)),
        waiting = true,
      )
    return copy(rows = mapOf(ROOT to row), nextId = ROOT + 1, expanded = setOf(ROOT))
      .selecting(ROOT)
  }

  private val inlineWatches: DebugValue?
    get() = rows.values.firstOrNull { it.place == DebugValue.Place.INLINE_WATCHES }

  /** With the row "Inline Watches" while there are any. */
  private fun withInlineWatches(any: Boolean): DebugVariables {
    if (!any) return without(null, DebugValue.Place.INLINE_WATCHES)
    if (inlineWatches != null) return this
    val name = IdeateBundle.message("debug.inline.watches")
    val row =
      DebugValue(
        nextId,
        null,
        DebugValue.Place.INLINE_WATCHES,
        name,
        listOf(ValueText(name, ValueStyle.PLAIN)),
        hasChildren = true,
      )
    return adding(listOf(row)).restoring(row)
  }

  /** The rows of [watches]: a new one is added, one that is gone goes, the others stay. */
  fun watching(watches: List<DebugWatch>): DebugVariables {
    fun orderOf(watch: DebugWatch) = 2 * watches.indexOf(watch)
    val left =
      rows
        .filterValues { it.watch == null || it.watch in watches }
        .mapValues { (_, row) -> row.watch?.let { row.copy(order = orderOf(it)) } ?: row }
    val known = left.values.mapNotNull { it.watch }.toSet()
    fun isEvaluated(watch: DebugWatch) = !watch.paused && !isWithoutFrame
    val grouped = copy(rows = left).withInlineWatches(watches.any { it.place != null })
    val group = grouped.inlineWatches?.id
    val all =
      grouped.adding(
        (watches - known).map { watch ->
          val name = watch.expression.text
          val text =
            if (watch.paused)
              nameText(name, false) +
                ValueText(
                  " ${IdeateBundle.message("debug.watch.paused")}",
                  ValueStyle.COMMENT,
                )
            else if (isWithoutFrame) nameText(name, false) else collecting(name)
          DebugValue(
            0,
            group.takeIf { watch.place != null },
            DebugValue.Place.WATCH,
            name,
            text,
            iconPath = if (watch.paused) PAUSED_ICON else WATCH_ICON,
            waiting = isEvaluated(watch),
            watch = watch,
            order = orderOf(watch),
          )
        },
      )
    // A paused one gets no value that would restore it (`showPausedPresentation`).
    return (grouped.nextId until all.nextId)
      .map(all.rows::getValue)
      .filter { it.watch?.paused == true }
      .fold(all) { variables, row -> variables.restoring(row) }
  }

  /** [watch] now is at another line: its row keeps the value until it is evaluated again. */
  fun moved(watch: DebugWatch, to: DebugWatch): DebugVariables {
    val place = checkNotNull(to.place) { "Not an inline watch" }
    val row = rows.values.firstOrNull { it.watch === watch } ?: return this
    val at = row.inlineAt.map { it.copy(line = place.line) }
    return with(row.copy(watch = to, inlineAt = at)).rememberingInline(row.copy(inlineAt = at))
  }

  /** `XInlineWatchValue.EMPTY_PRESENTATION`: the program stands in another file than [watch]. */
  fun elsewhere(watch: DebugWatch) =
    changing(watch) { it.copy(text = nameText(it.name, false), waiting = false) }

  /** `XPauseWatchAction.perform`: only the icon changes, the value [row] shows stays. */
  fun pausing(row: Int, watch: DebugWatch) =
    rows[row]?.let { with(it.copy(watch = watch, iconPath = PAUSED_ICON)) } ?: this

  /** [watch] is evaluated once though it is paused. */
  fun evaluatingOnce(watch: DebugWatch) =
    changing(watch) { it.copy(text = collecting(it.name), iconPath = WATCH_ICON, waiting = true) }

  /**
   * `WatchesRootNode.editWatch(null)`: an empty row below the first selected watch, else below them
   * all, for the new one's expression.
   */
  fun addingWatch(): DebugVariables {
    val now = notEditing()
    val watches = now.rows.values.filter { it.watch != null && it.watch.place == null }
    val above = watches.filter { it.id in now.selectedRows }.minByOrNull { it.order }
    val last = watches.maxOfOrNull { it.order } ?: 0
    val row =
      DebugValue(
        now.nextId,
        null,
        DebugValue.Place.WATCH,
        "",
        emptyList(),
        iconPath = WATCH_ICON,
        order = (above?.order ?: last) + 1,
      )
    return now.copy(
      rows = now.rows + (row.id to row),
      selected = null,
      alsoSelected = emptySet(),
      anchor = null,
      editing = row.id,
      nextId = row.id + 1,
    )
  }

  fun editingWatch(id: Int) =
    if (rows[id]?.watch == null) this else notEditing().selecting(id).copy(editing = id)

  /** `SetValueInplaceEditor.show`: [initialValue] in a field after the name. */
  fun editingValue(id: Int, initialValue: String?) =
    if (rows[id]?.canBeModified != true) this
    else notEditing().selecting(id).copy(editing = id, initialValue = initialValue)

  /** `XValueNodeImpl.setValueModificationStarted`. */
  fun modifying(id: Int): DebugVariables {
    val row = rows[id] ?: return this
    val message = ValueText(IdeateBundle.message("debug.modifying.value"), ValueStyle.MODIFYING)
    return with(row.copy(text = row.nameAndSeparator + message, raw = null, hasChildren = false))
  }

  /**
   * The result [before] was set, and nothing newer has come for it: it isn't asked for again, as
   * the others are.
   */
  fun modified(before: DebugValue): DebugVariables {
    val row = rows[before.id]?.takeIf { it.place in RESULTS } ?: return this
    return if (row.text.lastOrNull()?.style == ValueStyle.MODIFYING) with(before) else this
  }

  /** With [row] in place of the one with its id, if there still is one. */
  fun with(row: DebugValue) = if (row.id in rows) copy(rows = rows + (row.id to row)) else this

  /** With what the backend tells later about the value [id] (`XValueId`). */
  fun with(id: JsonElement, change: (DebugValue) -> DebugValue): DebugVariables {
    val container = containerId("XValueId", id)
    val row = rows.values.firstOrNull { it.container == container } ?: return this
    return with(change(row))
  }

  fun notEditing(): DebugVariables {
    val row = editing?.let(rows::get)
    return copy(
      rows = if (row != null && row.isWatch && row.watch == null) rows - row.id else rows,
      editing = null,
      initialValue = null,
    )
  }

  /** [watch]'s row is selected, in an open "Inline Watches" when it is one of them. */
  fun selecting(watch: DebugWatch?): DebugVariables {
    val row =
      rows.values.firstOrNull { watch != null && it.watch === watch }
        ?: return copy(selected = null, alsoSelected = emptySet(), anchor = null)
    val opened = if (row.parent == null || row.parent in expanded) this else toggled(row.parent)
    return opened.selecting(row.id)
  }

  /**
   * The result, or [watch]'s value, is the value [id] (`XValueId`); its text comes with
   * [presented].
   */
  fun evaluated(watch: DebugWatch?, id: JsonElement) =
    changing(watch) {
      it.copy(container = containerId("XValueId", id))
    }

  /** `WatchNodeImpl.GrayedPresentation`: all of the row is grey, its name too. */
  fun invalidWatch(watch: DebugWatch, error: String) =
    changing(watch) {
      it.copy(
        text =
          (nameText(it.name, false) +
              ValueText(" = ", ValueStyle.PLAIN) +
              ValueText(error, ValueStyle.PLAIN))
            .map { piece -> piece.copy(style = ValueStyle.COMMENT) },
        waiting = false,
        raw = error,
      )
    }

  /** The expression can't be evaluated: the backend's words for why. */
  fun evaluationFailed(watch: DebugWatch?, error: String) =
    changing(watch) {
      // The dialog shows a message node, which has no name.
      val name =
        if (it.place == DebugValue.Place.DIALOG_RESULT) emptyList()
        else nameText(it.name, false) + ValueText(" = ", ValueStyle.PLAIN)
      it.copy(
        text = name + ValueText(error, ValueStyle.ERROR),
        iconPath = "expui/status/error.svg",
        waiting = false,
        raw = error,
      )
    }

  /** With [watch]'s row changed, or without one the result's. */
  private fun changing(
    watch: DebugWatch?,
    change: (DebugValue) -> DebugValue,
  ): DebugVariables {
    val row =
      rows.values.firstOrNull {
        if (watch == null) it.place in RESULTS else it.watch === watch
      } ?: return this
    return copy(rows = rows + (row.id to change(row)))
  }

  /**
   * An evaluated value's `XValuePresentationDataDto.presentation`: as a child's event, without its
   * id.
   */
  fun presented(id: JsonElement, presentation: JsonElement) =
    withPresentation(JsonObject(mapOf("xValueId" to id, "presentation" to presentation)))

  /** An evaluated value's `XValuePresentationDataDto.fullValueEvaluator`. */
  fun withFullValue(id: JsonElement, evaluator: JsonElement) =
    withFullValue(JsonObject(mapOf("xValueId" to id, "fullValueEvaluator" to evaluator)))

  /**
   * [old]'s result here too (`WatchesRootNode.copyEvaluationResultFromOldRoot`): the rows are asked
   * for again, the result isn't.
   */
  fun keepingResult(old: DebugVariables?, evenWaiting: Boolean): DebugVariables {
    val result = old?.rows?.values?.firstOrNull { it.place == DebugValue.Place.RESULT }
    if (result == null || result.waiting && !evenWaiting) return this
    val id = nextId
    return copy(
      rows = rows + (id to result.copy(id = id)),
      expanded = if (result.id in old.expanded) expanded + id else expanded,
      selected = if (result.id in old.selectedRows) id else selected,
      nextId = nextId + 1,
    )
  }

  /** The children of [parent] can't be had: nothing stands in for them any more. */
  fun failed(parent: Int?) = without(parent, DebugValue.Place.TEMPORARY)

  fun toggled(id: Int): DebugVariables {
    val row = rows[id] ?: return this
    val open = id !in expanded
    val path = path(row)
    // JTree.setExpandedState: a closed row takes the place of the selected ones in it.
    val closed =
      if (open || alsoSelected.isEmpty()) this
      else
        replacingSelected(id) { selected ->
          generateSequence(rows[selected]) { it.parent?.let(rows::get) }.drop(1).any { it.id == id }
        }
    return closed.copy(
      expanded = if (open) expanded + id else expanded - id,
      memory =
        closed.memory.copy(
          expanded =
            if (open) memory.expanded + listOf(path) else memory.expanded - listOf(path).toSet(),
        ),
    )
  }

  /** `XValueNodeImpl.clearChildren`: what is under the value [container] is asked for again. */
  fun renewing(container: JsonElement?): DebugVariables {
    val row = rows.values.firstOrNull { it.container == container } ?: return this
    val gone = mutableSetOf(row.id)
    while (gone.addAll(rows.values.filter { it.parent in gone }.map { it.id })) Unit
    gone -= row.id
    return replacingSelected(row.id) { it in gone }
      .copy(
        rows = rows - gone + (row.id to row.copy(renewed = row.renewed + 1)),
        expanded = expanded - gone,
      )
  }

  /**
   * `EvaluatingExpressionRootNode.rebuild`: the dialog's result stays, what is in it is asked for
   * again, and what was open or selected is so again.
   */
  fun rebuilt(): DebugVariables {
    val container = rows[ROOT]?.container ?: return this
    return renewing(container)
      .copy(
        memory = memory,
        selected = ROOT.takeIf { it in selectedRows },
        alsoSelected = emptySet(),
        anchor = null,
      )
  }

  fun hasLoaded(id: Int) = rows.values.any { it.parent == id && !it.isPlaceholder }

  private val DebugValue.isPlaceholder
    get() = place == DebugValue.Place.TEMPORARY && waiting

  /** What is still waited for doesn't come any more: such rows are closed. */
  fun withoutWaiting() =
    copy(
      rows = rows.filterValues { !it.isPlaceholder },
      expanded = expanded.filterTo(mutableSetOf(), ::hasLoaded),
    )

  /** All of it in grey. */
  fun grey() =
    copy(
      rows =
        rows.mapValues { (_, row) ->
          row.copy(text = row.text.map { it.copy(style = ValueStyle.COMMENT) }, fullValue = null)
        },
    )

  /** Whether [row] is what an expression someone typed gave, a watch's too, or is in it. */
  fun isOfTyped(row: DebugValue) =
    generateSequence(row) { it.parent?.let(rows::get) }
      .any { it.place in RESULTS || it.watch != null }

  /** [DebugValue.renewed] of a row that can be open; null for one without children. */
  fun childrenToLoad(id: Int): Int? = rows[id]?.takeIf { it.hasChildren }?.renewed

  fun selecting(id: Int): DebugVariables = if (id in rows) selecting(id, emptySet(), null) else this

  /** Several rows are selected, [selected] is the one the arrow keys go on from. */
  fun selecting(selected: Int?, alsoSelected: Set<Int>, anchor: Int?): DebugVariables {
    val now = copy(selected = selected, alsoSelected = alsoSelected, anchor = anchor)
    val paths = now.selectedRows.mapNotNull(rows::get).map(::path).toSet()
    return now.copy(memory = memory.copy(selected = paths))
  }

  /** Row [id] is selected in place of the selected ones that [isGone]. */
  private fun replacingSelected(id: Int, isGone: (Int) -> Boolean): DebugVariables {
    if (selectedRows.none(isGone)) return this
    fun left(row: Int) = if (isGone(row)) id else row
    val lead = selected?.let(::left)
    return selecting(
      lead,
      alsoSelected.map(::left).toSet() - setOfNotNull(lead),
      anchor?.let(::left),
    )
  }

  /** With an event about the children of [parent]; null for an event Ideate doesn't know. */
  fun with(parent: Int?, message: JsonWithFlows): DebugVariables? {
    val event = message.json.jsonObject
    return when (typeOf(event)) {
      "AddChildren" -> withChildren(parent, message)
      "XValuePresentationEvent" -> withPresentation(event)
      "SetErrorMessage" ->
        without(parent, DebugValue.Place.MESSAGE, DebugValue.Place.TEMPORARY)
          .withMessage(parent, event, "expui/status/error.svg", ValueStyle.ERROR)
      "SetMessage" ->
        without(parent, DebugValue.Place.MESSAGE)
          .withMessage(parent, event, iconPath(event["icon"]), ValueStyle.PLAIN)
      "TooManyChildren" -> {
        val next = message.signal(event["addNextChildren"])
        val remaining = event.getValue("remaining").jsonPrimitive.int
        val text =
          if (remaining < 0) IdeateBundle.message("debug.more.items.unknown")
          else IdeateBundle.message("debug.more.items", remaining)
        without(parent, DebugValue.Place.TEMPORARY)
          .adding(
            listOf(
              DebugValue(
                0,
                parent,
                DebugValue.Place.TEMPORARY,
                "",
                listOf(ValueText(text, ValueStyle.COMMENT)),
                more = next?.let { { it.trySend(Unit) } },
              ),
            ),
          )
      }
      "XValueFullValueEvaluatorEvent" -> withFullValue(event)
      // shortcut: a value's other links (toString on demand) don't show, until they can be
      // answered (issue 532).
      "XValueAdditionalLinkEvent",
      "SetAlreadySorted" -> this
      else -> null
    }
  }

  /** `XVariablesView.addEmptyMessage`: [message] in place of the one below the watches. */
  fun saying(message: String?): DebugVariables {
    val before = without(null, DebugValue.Place.MESSAGE)
    if (message == null) return before
    val text = listOf(ValueText(message, ValueStyle.PLAIN))
    return before.adding(
      listOf(DebugValue(0, null, DebugValue.Place.MESSAGE, "", text, iconPath = INFORMATION_ICON)),
    )
  }

  private fun withMessage(parent: Int?, event: JsonObject, icon: String?, style: ValueStyle) =
    adding(
      event.getValue("message").jsonPrimitive.content.lines().map {
        DebugValue(
          0,
          parent,
          DebugValue.Place.MESSAGE,
          "",
          listOf(ValueText(it, style)),
          iconPath = icon,
        )
      },
    )

  private fun withChildren(parent: Int?, message: JsonWithFlows): DebugVariables {
    val event = message.json.jsonObject
    fun value(place: DebugValue.Place, dto: JsonObject, name: String?) =
      DebugValue(
        0,
        parent,
        place,
        name.orEmpty(),
        collecting(name),
        containerId("XValueId", dto.getValue("id")),
        waiting = true,
        textProvider = message.flow(dto["textProvider"]),
      )
    fun group(place: DebugValue.Place, dto: JsonObject): DebugValue {
      val name = dto.getValue("groupName").jsonPrimitive.content
      val comment = dto["comment"]?.jsonPrimitive?.contentOrNull
      return DebugValue(
        0,
        parent,
        place,
        name,
        listOf(ValueText(name, ValueStyle.PLAIN)) +
          if (comment == null) emptyList()
          else
            listOf(
              ValueText(dto.getValue("separator").jsonPrimitive.content, ValueStyle.PLAIN),
              ValueText(comment, ValueStyle.COMMENT),
            ),
        containerId("XValueGroupId", dto.getValue("id")),
        iconPath(dto["icon"]),
        hasChildren = true,
      )
    }
    fun dtos(name: String) = event.getValue(name).jsonArray.map { it.jsonObject }
    val names = event.getValue("names").jsonArray.map { it.jsonPrimitive.content }
    val topGroups = dtos("topGroups")
    val bottomGroups = dtos("bottomGroups")
    val added =
      dtos("topValues").map {
        value(DebugValue.Place.TOP, it, it["name"]?.jsonPrimitive?.contentOrNull)
      } +
        topGroups.map { group(DebugValue.Place.TOP, it) } +
        names.zip(dtos("children")) { name, dto -> value(DebugValue.Place.VALUE, dto, name) } +
        bottomGroups.map { group(DebugValue.Place.BOTTOM, it) }
    val open =
      (topGroups + bottomGroups)
        .filter { it["isAutoExpand"]?.jsonPrimitive?.boolean == true }
        .map { containerId("XValueGroupId", it.getValue("id")) }
        .toSet()
    val left =
      if (event.getValue("isLast").jsonPrimitive.boolean) {
        without(parent, DebugValue.Place.TEMPORARY)
      } else this
    val with = left.adding(added)
    return (nextId until with.nextId).fold(with) { variables, id ->
      val row = variables.rows.getValue(id)
      when {
        !row.hasChildren -> variables
        row.container in open -> variables.copy(expanded = variables.expanded + id)
        else -> variables.restoring(row)
      }
    }
  }

  private fun valueRow(event: JsonObject): DebugValue? {
    val id = containerId("XValueId", event.getValue("xValueId"))
    return rows.values.firstOrNull { it.container == id }
  }

  // shortcut: `isEnabledFlow` isn't read, so a link the backend turns off stays; read it once a
  // value does that.
  private fun withFullValue(event: JsonObject): DebugVariables {
    val row = valueRow(event) ?: return this
    val full =
      (event["fullValueEvaluator"] as? JsonObject)?.let {
        FullValue(
          it.getValue("id"),
          it.getValue("linkText").jsonPrimitive.content,
          it.getValue("isShowValuePopup").jsonPrimitive.boolean,
        )
      }
    return copy(rows = rows + (row.id to row.copy(fullValue = full)))
  }

  private fun withPresentation(event: JsonObject): DebugVariables {
    val row = valueRow(event) ?: return this
    val sent = event.getValue("presentation").jsonObject
    val isExtended = typeOf(sent) == "ExtendedPresentation"
    val shown = if (isExtended) sent.getValue("presentation").jsonObject else sent
    val value = valueText(shown)
    val raw = value.joinToString("") { it.text }
    val path = path(row)
    val changed =
      if (isExtended) sent["isModified"]?.jsonPrimitive?.boolean == true
      else
        before != null &&
          row.place != DebugValue.Place.RESULT &&
          row.watch?.paused != true &&
          (row.parent == null || path.dropLast(1) in before.expanded) &&
          before.values[path] != raw
    val named = shown["isShownName"]?.jsonPrimitive?.boolean != false
    val separator = shown["separator"]?.jsonPrimitive?.content ?: " = "
    val type = shown["presentationType"]?.jsonPrimitive?.contentOrNull
    val next =
      row.copy(
        text =
          (if (named) nameText(row.name, changed) else emptyList()) +
            ValueText(separator, ValueStyle.PLAIN) +
            listOfNotNull(type?.let { ValueText("{$it} ", ValueStyle.TYPE) }) +
            value,
        iconPath =
          when (row.place) {
            DebugValue.Place.RESULT -> "expui/run/evaluateExpression.svg"
            DebugValue.Place.WATCH -> WATCH_ICON
            else -> iconPath(shown["icon"])
          },
        hasChildren = shown.getValue("hasChildren").jsonPrimitive.boolean,
        waiting = false,
        raw = rawText(shown),
        value = raw.ifEmpty { type.orEmpty() },
      )
    return copy(
        rows = rows + (row.id to next),
        memory = memory.copy(values = memory.values + (path to raw)),
      )
      .rememberingInline(next)
      .restoring(next)
  }

  /** [row] opened and selected as it was at the pause before (`XDebuggerTreeRestorer`). */
  private fun restoring(row: DebugValue): DebugVariables {
    val path = path(row)
    // Of several rows with one name only the first is selected again.
    val again = path in memory.selected && selectedRows.none { rows[it]?.let(::path) == path }
    return copy(
      expanded = if (row.hasChildren && path in memory.expanded) expanded + row.id else expanded,
      selected = if (again) selected ?: row.id else selected,
      alsoSelected = if (again && selected != null) alsoSelected + row.id else alsoSelected,
    )
  }

  /**
   * [ofValue]'s variables with [row] as the value. When it was asked for again, what was open is
   * opened again (`XDebuggerTree.rebuildAndRestore`).
   */
  fun withRoot(row: DebugValue): DebugVariables {
    val old = rows.getValue(ROOT)
    // Its text comes after the row; a popup that shows it as a text goes on doing so.
    val new =
      row.copy(parent = null, inlineAt = emptyList(), plainText = row.plainText ?: old.plainText)
    if (new.container == old.container) {
      val now = with(new.copy(id = ROOT))
      // Only the second presentation can say that it has children, e.g. a list's with its size.
      return if (new.hasChildren && !old.hasChildren) now.restoring(now.rows.getValue(ROOT))
      else now
    }
    if (new.waiting) return this
    val opened = ofValue(frame, new)
    val path = opened.path(new)
    return opened.copy(
      memory =
        if (ROOT in expanded) memory.copy(expanded = memory.expanded + listOf(path)) else memory,
      selected = ROOT.takeIf { it in selectedRows },
      expanded = if (ROOT in expanded) opened.expanded else emptySet(),
    )
  }

  companion object {
    /** `XVariablesView.clear`: the tree while there is no frame. */
    val withoutFrame = DebugVariables(JsonNull)

    fun of(frame: JsonElement, memory: VariablesMemory?) =
      DebugVariables(frame, memory ?: VariablesMemory(), before = memory).loading(null)

    /** `XDebuggerTreeCreator.createTree`: [value] is the only top row, selected and open. */
    fun ofValue(frame: JsonElement, value: DebugValue) =
      DebugVariables(frame)
        .adding(listOf(value.copy(parent = null, inlineAt = emptyList())))
        .copy(selected = ROOT, expanded = if (value.hasChildren) setOf(ROOT) else emptySet())

    /** [value] as the only row, while its expression is evaluated again. */
    fun evaluatingAgain(frame: JsonElement, value: DebugValue) =
      DebugVariables(frame)
        .adding(
          listOf(
            DebugValue(
              ROOT,
              null,
              DebugValue.Place.RESULT,
              value.name,
              collecting(value.name),
              waiting = true,
            ),
          ),
        )

    /** The only top row of [ofValue]. */
    const val ROOT = 0

    private val RESULTS = setOf(DebugValue.Place.RESULT, DebugValue.Place.DIALOG_RESULT)
  }
}

/**
 * The tree in the popup of a value (`XDebuggerTreeInlayPopup`). What is opened or selected in it
 * changes nothing in the variables' own tree.
 */
class ValueTree
internal constructor(
  value: DebugVariables,
  /** The value's row in the variables, which are asked for again when one of them was changed. */
  private val root: Flow<DebugValue> = emptyFlow(),
  /** Keeps the tree up to date in another way, until it is cancelled. */
  private val renew: suspend (ValueTree) -> Unit = {},
  /** The value is in what a typed expression gave ([DebugVariables.isOfTyped]). */
  internal val isOfTyped: Boolean = false,
  private val loadOpened:
    suspend (Flow<DebugVariables?>, ((DebugVariables) -> DebugVariables) -> Unit) -> Unit,
) {
  private val mutableVariables = MutableStateFlow(value)
  val variables: StateFlow<DebugVariables> = mutableVariables
  private val mutablePast = MutableStateFlow(false)
  /** The program went on and the value can't be had any more: this is how it was. */
  val past: StateFlow<Boolean> = mutablePast

  internal fun setPast(past: Boolean) {
    if (past) change(DebugVariables::withoutWaiting)
    mutablePast.value = past
  }

  internal fun change(change: (DebugVariables) -> DebugVariables) = mutableVariables.update(change)

  /** Loads the children of what is open, until it is cancelled: the values can change. */
  suspend fun load() = coroutineScope {
    launch { root.collect { row -> change { it.withRoot(row) } } }
    launch { renew(this@ValueTree) }
    variables
      .map { it.rows.getValue(DebugVariables.ROOT).container }
      .distinctUntilChanged()
      .collectLatest { container ->
        loadOpened(variables) { change ->
          // An answer about the value before the last change comes too late.
          change { if (it.rows[DebugVariables.ROOT]?.container == container) change(it) else it }
        }
      }
  }

  fun toggle(row: Int) = change {
    // The backend has forgotten what wasn't loaded.
    if (past.value && !it.hasLoaded(row)) it else it.toggled(row)
  }

  fun select(row: Int) = change { it.selecting(row) }

  fun selectRows(tree: ProjectTree) = change {
    it.selecting(tree.selected, tree.alsoSelected, tree.anchor)
  }

  /** A double click on "more items". */
  fun more(row: Int) {
    val value = variables.value.rows[row] ?: return
    val more = value.more?.takeUnless { past.value } ?: return
    change { it.loading(value.parent) }
    more()
  }
}

/** `JavaValueObjectReferenceInfo`: [typeName] is e.g. "java.lang.String". */
data class JavaObject(val typeName: String, val canGetInstances: Boolean)

/** `NodeRendererDto`: a way to show a Java value, e.g. "toString()"; [id] is a `NodeRendererId`. */
data class JavaRenderer(val id: JsonElement, val name: String)

/**
 * The value of an expression in an editor's text (`XValueHint`): what [range] of the text covers.
 * Nothing is evaluated before [evaluate], which goes on until it is cancelled: the value is asked
 * for again when a variable was changed.
 */
class QuickValue
internal constructor(
  val range: IntRange,
  val tree: ValueTree,
  private val rows: Flow<DebugValue>,
) {
  suspend fun evaluate() = rows.collect { row -> tree.change { it.withRoot(row) } }
}

/** An `XContainerId`: it is sealed, so the backend reads the type first. */
internal fun containerId(type: String, id: JsonElement) =
  JsonObject(mapOf("type" to JsonPrimitive("$DEBUGGER_RPC_PACKAGE.$type")) + id.jsonObject)

/** `AllIcons.Debugger.Db_watch`. */
/** `XDebuggerUIConstants.INFORMATION_MESSAGE_ICON`. */
private const val INFORMATION_ICON = "expui/status/info.svg"

private const val PAUSED_ICON = "expui/run/pause.svg"
internal const val WATCH_ICON = "expui/debugger/watch.svg"

/** `XValueNodeImpl.MAX_NAME_LENGTH`. */
private const val MAX_NAME_LENGTH = 100

/** `XValuePresentationUtil.renderName`: on one line, and not too long. */
private fun nameText(name: String?, changed: Boolean): List<ValueText> {
  val line = name.orEmpty().split(' ', '\n', '\r', '\t', '\b', '\u000C').filter { it.isNotEmpty() }
  if (line.isEmpty()) return emptyList()
  return listOf(
    ValueText(
      line.joinToString(" ").take(MAX_NAME_LENGTH),
      if (changed) ValueStyle.CHANGED_NAME else ValueStyle.NAME,
    ),
  )
}

/** A row whose value isn't there yet. */
private fun collecting(name: String?) =
  nameText(name, false) +
    ValueText(" = ", ValueStyle.PLAIN) +
    ValueText(IdeateBundle.message("debug.collecting.data"), ValueStyle.LOADING)

/** `XValuePresentationUtil.computeValueText`. */
private fun rawText(presentation: JsonObject): String =
  presentation["parts"]?.jsonArray?.joinToString("") {
    it.jsonObject.getValue("text").jsonPrimitive.content
  } ?: presentation.getValue("value").jsonPrimitive.content

/** The value of a simple or an advanced presentation (`XValueTextRendererImpl`). */
private fun valueText(presentation: JsonObject): List<ValueText> {
  val parts =
    presentation["parts"]?.jsonArray
      ?: return escaped(presentation.getValue("value").jsonPrimitive.content, ValueStyle.PLAIN)
  return parts.flatMap { part ->
    val fields = part.jsonObject
    val text = fields.getValue("text").jsonPrimitive.content
    when (typeOf(fields)) {
      "StringValue",
      "StringValueWithHighlighting" -> {
        val quote = ValueText("\"", ValueStyle.STRING)
        val most = fields["maxLength"]?.jsonPrimitive?.int ?: -1
        val special = fields["additionalSpecialCharsToHighlight"]?.jsonPrimitive?.contentOrNull
        val shown = if (most < 0) text else text.take(most)
        listOf(quote) + escaped(shown, ValueStyle.STRING, special.orEmpty()) + quote
      }
      "Value" -> escaped(text, ValueStyle.PLAIN)
      "NumericValue" -> listOf(ValueText(text, ValueStyle.NUMBER))
      "KeywordValue" -> listOf(ValueText(text, ValueStyle.KEYWORD))
      "Comment" -> listOf(ValueText(text, ValueStyle.COMMENT))
      "Error" -> listOf(ValueText(text, ValueStyle.ERROR))
      // Special symbols, and values whose colour isn't sent (IJPL-160146).
      else -> listOf(ValueText(text, ValueStyle.PLAIN))
    }
  }
}

private val ESCAPES =
  mapOf(
    '\n' to 'n',
    '\r' to 'r',
    '\t' to 't',
    '\b' to 'b',
    '\u000C' to 'f',
    '\u0007' to 'a',
    '\u000B' to 'v',
  )

/** `XValuePresentationUtil.renderValue`: a line break shows as `\n`, in the escapes' colour. */
private fun escaped(value: String, style: ValueStyle, special: String = ""): List<ValueText> {
  val pieces = mutableListOf<ValueText>()
  var start = 0
  value.forEachIndexed { index, char ->
    val escape = ESCAPES[char]
    if (escape == null && char !in special) return@forEachIndexed
    if (index > start) pieces += ValueText(value.substring(start, index), style)
    pieces += ValueText(if (escape != null) "\\$escape" else "$char", ValueStyle.ESCAPE)
    start = index + 1
  }
  if (start < value.length) pieces += ValueText(value.substring(start), style)
  return pieces
}

/** `StringUtil.isPrintableUnicode`. */
private fun Char.isPrintable() =
  category !in
    setOf(
      CharCategory.UNASSIGNED,
      CharCategory.LINE_SEPARATOR,
      CharCategory.PARAGRAPH_SEPARATOR,
      CharCategory.CONTROL,
      CharCategory.FORMAT,
      CharCategory.PRIVATE_USE,
      CharCategory.SURROGATE,
    ) && this !in '\uFE00'..'\uFE0F'

/** `convertToJavaStringLiteral`, e.g. `"the \\"world\\""` for `the "world"`. */
internal fun javaStringLiteral(text: String) = buildString {
  append('"')
  for (character in text) {
    when (character) {
      '\b' -> append("\\b")
      '\t' -> append("\\t")
      '\n' -> append("\\n")
      '\u000c' -> append("\\f")
      '\r' -> append("\\r")
      '\\' -> append("\\\\")
      '"' -> append("\\\"")
      else ->
        if (character.isPrintable()) append(character)
        else append("\\u").append(character.code.toString(16).uppercase().padStart(4, '0'))
    }
  }
  append('"')
}
