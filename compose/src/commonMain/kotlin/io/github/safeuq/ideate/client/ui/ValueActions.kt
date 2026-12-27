package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.EVALUATE_EXPRESSION
import io.github.safeuq.ideate.client.session.FocusedValues
import io.github.safeuq.ideate.client.session.JavaRenderer

/**
 * `XDebugger.ValueGroup`: what the menu and the keys do with the selected values of the variables
 * or of the Evaluate dialog's result. What takes one value gets the first
 * (`XDebuggerTreeSplitActionBase.getSelectedNode`).
 */
internal class ValueActions(
  private val edit: (row: Int) -> Unit = {},
  private val copy: (rows: List<Int>) -> Unit = {},
  private val copyName: (name: String) -> Unit = {},
  /** Opens the Evaluate dialog with a row's expression; null while nothing can be evaluated. */
  private val evaluate: ((row: Int?) -> Unit)? = null,
  private val focused: FocusedValues = FocusedValues(),
  private val watch: (rows: List<Int>) -> Unit = {},
  private val jump: (row: Int, type: Boolean) -> Unit = { _, _ -> },
  private val createRenderer: (row: Int) -> Unit = {},
  private val setRenderer: (rows: List<Int>, JavaRenderer?) -> Unit = { _, _ -> },
  /** The field in a row for its new value, at a place of the tree, which is so wide. */
  val field:
    @Composable
    (row: DebugValue, at: Offset, treeWidth: Dp, onClosed: () -> Unit) -> Unit =
    { _, _, _, _ ->
    },
) {
  /** `AbstractXFetchValueAction.isEnabled`. */
  private fun canCopy(values: List<DebugValue>) = values.any {
    it.raw != null || values.size > 1 && it.watch != null
  }

  /** The menu of the rows with [values]. */
  fun entries(values: List<DebugValue>): List<MenuEntry> {
    val value = values.firstOrNull()
    val viewAs = viewAs(values, createRenderer, setRenderer)
    fun item(text: String, shortcut: String?, enabled: Boolean?, action: (row: Int) -> Unit) =
      MenuItem(text, shortcut = shortcut, enabled = enabled == true) {
        value?.let { action(it.id) }
      }
    return listOfNotNull(
      item(IdeateBundle.message("debug.set.value"), null, value?.canBeModified, edit).takeIf {
        value?.isWatch != true
      },
      item(
        IdeateBundle.message("debug.copy.value"),
        shortcut("⌘C", "Ctrl+C"),
        canCopy(values),
      ) {
        copy(values.map { it.id })
      },
      item(IdeateBundle.message("debug.copy.name"), null, value?.canBeWatched) {
        copyName(checkNotNull(value).name)
      },
      MenuSeparator,
      item(
        IdeateBundle.message("debug.evaluate.expression"),
        ActionMenus.shortcutText(EVALUATE_EXPRESSION),
        value?.canBeWatched == true && evaluate != null,
      ) {
        evaluate?.invoke(it)
      },
      item(IdeateBundle.message("debug.watch.add"), null, value?.canBeWatched) {
        watch(values.map { it.id })
      },
      MenuSeparator,
      item(
        IdeateBundle.message("debug.jump.to.source"),
        shortcut("⌘↓", "F4"),
        value?.hasSource,
      ) {
        jump(it, false)
      },
      item(
        IdeateBundle.message("debug.jump.to.type.source"),
        shortcut("⇧F4", "Shift+F4"),
        value?.hasTypeSource,
      ) {
        jump(it, true)
      },
      MenuSeparator.takeIf { viewAs != null },
      viewAs,
    )
  }

  /**
   * While the tree with this modifier has the focus, Evaluate Expression… takes [selected], from
   * whichever key the keymap gives it: the window gets that key before the tree does. Each window
   * keeps its own focus while another one is used, as with [reportsFocus].
   */
  @Composable
  fun Modifier.evaluatesSelected(selected: DebugValue?): Modifier {
    var hasFocus by remember { mutableStateOf(false) }
    val evaluateSelected by rememberUpdatedState { evaluate?.invoke(selected?.id) }
    val own: () -> Unit = remember { { evaluateSelected() } }
    val windowFocus = LocalWindowFocus.current
    fun take() {
      windowFocus?.evaluateValue = own
      focused.evaluate = own
    }
    fun leave() {
      if (windowFocus?.evaluateValue === own) windowFocus.evaluateValue = null
      if (focused.evaluate === own) focused.evaluate = null
    }
    DisposableEffect(windowFocus, focused) { onDispose { leave() } }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isWindowFocused) { if (isWindowFocused && hasFocus) take() }
    return onFocusChanged {
        hasFocus = it.hasFocus
        if (hasFocus) take() else leave()
      }
      .pointerInput(windowFocus, focused) {
        awaitPointerEventScope {
          // A click may come before the window has the focus.
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press && hasFocus) take()
          }
        }
      }
  }

  /** What [event]'s key does with the selected [values]; null when it isn't one of these. */
  fun ofKey(event: KeyEvent, values: List<DebugValue>): (() -> Unit)? {
    val value = values.firstOrNull()
    return when {
      value == null -> null
      value.canBeModified && event.key == Key.F2 && !event.hasModifiers() -> {
        { edit(value.id) }
      }
      value.hasSource && event.isEditSource() -> {
        { jump(value.id, false) }
      }
      value.hasTypeSource && event.isTypeSource() -> {
        { jump(value.id, true) }
      }
      event.isMenuKey(Key.C) -> {
        { copy(values.map { it.id }) }
      }
      else -> null
    }
  }
}

/** `EditSource`'s keys: F4, and on a Mac also ⌘↓. */
private fun KeyEvent.isEditSource() =
  key == Key.F4 && !hasModifiers() ||
    IS_MAC && key == Key.DirectionDown && isMetaPressed && !isShiftPressed && !isAltPressed

private fun KeyEvent.isTypeSource() =
  key == Key.F4 && isShiftPressed && !isMetaPressed && !isCtrlPressed && !isAltPressed
