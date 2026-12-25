package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.Dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.JavaRenderer

/**
 * `XDebugger.ValueGroup`: what the menu and the keys do with a value of the variables or of the
 * Evaluate dialog's result.
 */
internal class ValueActions(
  private val edit: (row: Int) -> Unit = {},
  private val copy: (row: Int) -> Unit = {},
  private val copyName: (name: String) -> Unit = {},
  /** Opens the Evaluate dialog with a row's expression; null while nothing can be evaluated. */
  private val evaluate: ((row: Int) -> Unit)? = null,
  private val watch: (row: Int) -> Unit = {},
  private val jump: (row: Int, type: Boolean) -> Unit = { _, _ -> },
  private val createRenderer: (row: Int) -> Unit = {},
  private val setRenderer: (row: Int, JavaRenderer?) -> Unit = { _, _ -> },
  /** The field in a row for its new value, at a place of the tree, which is so wide. */
  val field:
    @Composable
    (row: DebugValue, at: Offset, treeWidth: Dp, onClosed: () -> Unit) -> Unit =
    { _, _, _, _ ->
    },
) {
  /** The menu of [value]'s row. */
  fun entries(value: DebugValue?): List<MenuEntry> {
    val viewAs = viewAs(value, createRenderer, setRenderer)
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
        value?.raw != null,
        copy,
      ),
      item(IdeateBundle.message("debug.copy.name"), null, value?.canBeWatched) {
        copyName(checkNotNull(value).name)
      },
      MenuSeparator,
      // shortcut: no key shown, as ⌥F8 takes the editor's expression here too (issue 863).
      item(
        IdeateBundle.message("debug.evaluate.expression"),
        null,
        value?.canBeWatched == true && evaluate != null,
      ) {
        evaluate?.invoke(it)
      },
      item(IdeateBundle.message("debug.watch.add"), null, value?.canBeWatched, watch),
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

  /** What [event]'s key does with the selected [value]; null when it isn't one of these. */
  fun ofKey(event: KeyEvent, value: DebugValue?): (() -> Unit)? =
    when {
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
        { copy(value.id) }
      }
      else -> null
    }
}

/** `EditSource`'s keys: F4, and on a Mac also ⌘↓. */
private fun KeyEvent.isEditSource() =
  key == Key.F4 && !hasModifiers() ||
    IS_MAC && key == Key.DirectionDown && isMetaPressed && !isShiftPressed && !isAltPressed

private fun KeyEvent.isTypeSource() =
  key == Key.F4 && isShiftPressed && !isMetaPressed && !isCtrlPressed && !isAltPressed
