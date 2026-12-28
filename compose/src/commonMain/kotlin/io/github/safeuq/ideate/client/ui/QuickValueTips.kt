package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.QuickValue
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.tooltipBox
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlinx.coroutines.delay

/** Gives the value of the expression at an offset, or null; with side effects also a call's. */
typealias AskQuickValue =
  (offset: Int, sideEffects: Boolean, onAnswer: (QuickValue?) -> Unit) -> Unit

/**
 * The value of the expression under the mouse or at the caret while a program is paused
 * (`ValueLookupManager`, `XValueHint`).
 */
class QuickValueTips(
  /** The popup with the value's tree or text. */
  private val popup:
    @Composable
    (value: QuickValue, position: PopupPositionProvider, close: () -> Unit) -> Unit =
    { _, _, _ ->
    },
) {
  /** Null without a paused program. */
  var ask by mutableStateOf<AskQuickValue?>(null)

  /** The frame the values are of: another one closes the tip. */
  var frame by mutableStateOf<Any?>(null)

  private class Tip(
    val value: QuickValue,
    /** Null for the caret's place. */
    val position: PopupPositionProvider?,
    /** Asked for with a click or a key (`MOUSE_CLICK_HINT`): it opens at once, and tells errors. */
    val requested: Boolean,
  ) {
    var opened by mutableStateOf(false)
    var visible by mutableStateOf(false)
    var answered by mutableStateOf(false)
  }

  private class Pointed(val offset: Int, val position: PopupPositionProvider)

  private var tip by mutableStateOf<Tip?>(null)
  private var pointed by mutableStateOf<Pointed?>(null)
  private var overTip by mutableStateOf(false)

  /** The place under the mouse once it is known to have no value. */
  private var withoutValue by mutableStateOf<Pointed?>(null)
  private var linkAsked = -1

  private var mouse: Offset? = null

  /**
   * Where the mouse was when another window closed the tip: it opens none again until it moved.
   * Compose sends a move for a mouse at rest too, when what is under it changes.
   */
  private var closedAt: Offset? = null

  /** The expression a click with Alt evaluates, while Alt is held (`MOUSE_ALT_OVER_HINT`). */
  var link by mutableStateOf<IntRange?>(null)
    private set

  /** What the tip's value is of. */
  val evaluated: IntRange?
    get() = tip?.value?.range

  /** Instead of the problem or documentation there; not while it only waits for its answer. */
  val coversHover: Boolean
    get() = tip?.let { it.requested || it.visible } == true

  /**
   * While a program is paused the problem or documentation under the mouse waits until there is no
   * value (`ExecutionPointHighlighter.disableMouseHoverPopups`, `ValueLookupManager.doShowHint`).
   */
  val holdsHover: Boolean
    get() = coversHover || (ask != null && (pointed == null || withoutValue !== pointed))

  /** The tip has its answer: what it covers doesn't come back when it closes. */
  val answered: Boolean
    get() = tip?.answered == true

  /** The mouse at [offset] of the text, null when it isn't over text. */
  fun hover(event: PointerEvent, offset: Int?, position: () -> PopupPositionProvider) {
    val before = mouse
    mouse = event.changes.first().position
    if (mouse == closedAt) return
    closedAt = null
    val keys = event.keyboardModifiers
    val otherKey = keys.isCtrlPressed || keys.isMetaPressed || keys.isShiftPressed
    val button = event.buttons.isPrimaryPressed || event.buttons.isSecondaryPressed
    val moved =
      event.type == PointerEventType.Move && event.changes.first().type == PointerType.Mouse
    val over = offset?.takeIf { moved && !otherKey && !button && ask != null }
    val pointedAt = over?.takeIf { !keys.isAltPressed }
    // A mouse at rest doesn't ask again, e.g. after a tip that closed for an error.
    if (mouse != before || pointed?.offset != pointedAt)
      pointed = pointedAt?.let { Pointed(it, position()) }
    val linked = over?.takeIf { keys.isAltPressed }
    if (linked == null) dropLink()
    else if (linked != linkAsked && link?.contains(linked) != true) {
      linkAsked = linked
      ask?.invoke(linked, true) { if (linkAsked == linked) link = it?.range }
    }
  }

  /** Alt was let go. */
  fun dropLink() {
    linkAsked = -1
    link = null
  }

  /** `QuickEvaluateAction`: the value at the caret, which is at [offset]. */
  fun showAtCaret(offset: Int) {
    ask?.invoke(offset, true) { value -> show(value?.let { Tip(it, null, requested = true) }) }
  }

  /** A key, scrolling or another text closes the tip; the popup it opened as stays. */
  fun closeTip() {
    if (tip?.opened == false) show(null)
  }

  private fun show(next: Tip?) {
    tip = next
    overTip = false
  }

  /** The tip; [atCaret] is the place under the caret, null out of view. */
  @Composable
  fun Tips(
    listState: LazyListState,
    scroll: SidewaysScroll,
    text: String,
    scheme: EditorScheme?,
    atCaret: () -> PopupPositionProvider?,
  ) {
    ClosesForNewWindow {
      // Also the one the pointer still waits for (`XDebuggerTooltipPopup`).
      pointed = null
      closedAt = mouse
      closeTip()
    }
    LaunchedEffect(pointed) {
      val at = pointed ?: return@LaunchedEffect
      delay(VALUE_TIP_DELAY_MS)
      if (tip?.requested == true || overTip || evaluated?.contains(at.offset) == true)
        return@LaunchedEffect
      ask?.invoke(at.offset, false) { value ->
        if (pointed !== at) return@invoke
        if (value == null) withoutValue = at else show(Tip(value, at.position, requested = false))
      }
    }
    val left = pointed?.offset?.let { evaluated?.contains(it) } != true && !overTip
    LaunchedEffect(tip, left) {
      if (!left || tip?.requested != false) return@LaunchedEffect
      // Time to move the pointer from the text down into the tip.
      delay(HOVER_HIDE_DELAY_MS)
      closeTip()
    }
    LaunchedEffect(frame) { show(null) }
    val shown = tip ?: return
    val position = remember(shown) { shown.position ?: atCaret() }
    if (position == null || ask == null) {
      LaunchedEffect(shown) { show(null) }
      return
    }
    LaunchedEffect(shown) { shown.value.evaluate() }
    val variables by shown.value.tree.variables.collectAsState()
    val row = variables.rows.getValue(DebugVariables.ROOT)
    val failed = !row.waiting && row.container == null
    if (shown.requested && !row.waiting && row.hasChildren) shown.opened = true
    SideEffect { if (!row.waiting && (!failed || shown.requested)) shown.answered = true }
    if (shown.opened) {
      popup(shown.value, position) { show(null) }
      return
    }
    if (failed && !shown.requested) {
      LaunchedEffect(shown) {
        // XValueHint.errorOccurred.
        withoutValue = pointed?.takeIf { it.offset in shown.value.range }
        show(null)
      }
      return
    }
    HintCloser(listState, scroll, text, ::closeTip)
    var late by remember(shown) { mutableStateOf(false) }
    LaunchedEffect(shown) {
      delay(EVALUATING_DELAY_MS)
      late = true
    }
    if (row.waiting && !late) return
    SideEffect { shown.visible = true }
    AppPopup(position, focusable = false) {
      TipView(variables, scheme, { overTip = it }) { shown.opened = true }
    }
  }
}

/** `AbstractValueHint.createExpandableHintComponent`, without the arrow when nothing opens. */
@Composable
private fun TipView(
  variables: DebugVariables,
  scheme: EditorScheme?,
  onPointerOver: (Boolean) -> Unit,
  onOpen: () -> Unit,
) {
  val row = variables.rows.getValue(DebugVariables.ROOT)
  val opens = !row.waiting && row.hasChildren
  val text =
    remember(variables, scheme) {
      if (row.waiting) buildAnnotatedString { append(IdeateBundle.message("debug.evaluating")) }
      else
        buildAnnotatedString {
          // The value alone, without its name.
          val pieces = variables.asTree(scheme).nodes.getValue(row.id).fragments
          for (piece in pieces.drop(row.nameAndSeparator.size)) {
            val colour = piece.foreground?.let { Color(it) } ?: Color.Unspecified
            withStyle(SpanStyle(color = colour)) { append(piece.text) }
          }
        }
    }
  Row(
    Modifier.tooltipBox(Islands.editorTooltipBackground, Islands.popupBorder)
      .testTag("quickValue")
      .pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            when (awaitPointerEvent(PointerEventPass.Initial).type) {
              PointerEventType.Enter -> onPointerOver(true)
              PointerEventType.Exit -> onPointerOver(false)
            }
          }
        }
      }
      .then(
        if (opens) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onOpen)
        else Modifier,
      )
      .padding(10.dp),
    Arrangement.spacedBy(4.dp),
    Alignment.CenterVertically,
  ) {
    val icons = LocalIcons.current
    for (path in listOfNotNull("expui/general/chevronRight.svg".takeIf { opens }, row.iconPath)) {
      icons.painter(path)?.let { Image(it, null, Modifier.size(16.dp)) }
    }
    BasicText(
      text,
      style = LocalClientFonts.current.label(),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** `XDebuggerSettingsManager.DataViewSettings.DEFAULT_VALUE_TOOLTIP_DELAY`. */
internal const val VALUE_TIP_DELAY_MS = 700L

/** `XValueHint.evaluateAndShowHint`: "Evaluating…" stands there only for a slower answer. */
private const val EVALUATING_DELAY_MS = 200L
