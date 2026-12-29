package io.github.safeuq.ideate.client.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.SubMenu

/** The main menu's rows that are about the focused text, not about the backend's selection. */
internal val CUT_ACTIONS = setOf("\$Cut", "EditorCut")
internal val COPY_ACTIONS = setOf("\$Copy", "EditorCopy")
internal val PASTE_ACTIONS = setOf("\$Paste", "EditorPaste", "EditorPasteSimple")

/** A field, a shell or a console: its own Cut, Copy and Paste; null where it has none. */
internal class ClipboardOwner {
  var isFocused by mutableStateOf(false)
  /** The owner when this got the focus. */
  var before: ClipboardOwner? = null
  var cut by mutableStateOf<(() -> Unit)?>(null)
  var copy by mutableStateOf<(() -> Unit)?>(null)
  var paste by mutableStateOf<(() -> Unit)?>(null)
  /** Runs one of them; an embedded editor's with the keys back in it ([ModifierLocalWithKeys]). */
  var withKeys: (() -> Unit) -> Unit = { it() }

  /**
   * Runs [actionId] if it is Cut, Copy or Paste, or nothing where this has none; false: another.
   */
  fun perform(actionId: String): Boolean {
    val run =
      when (actionId) {
        in CUT_ACTIONS -> cut
        in COPY_ACTIONS -> copy
        in PASTE_ACTIONS -> paste
        else -> return false
      }
    run?.let(withKeys)
    return true
  }
}

/**
 * Runs an edit of the embedded editor inside, as if that had the focus. The session sends edits to
 * the editor with the focus, and the open menu has it: they would land in the file (issue 1140).
 */
internal val ModifierLocalWithKeys = modifierLocalOf<(() -> Unit) -> Unit> { { it() } }

/**
 * The [ClipboardOwner] that had the focus last: the main menu takes the focus when it opens.
 * `ActionMenu.getDataContext` asks the most recently focused component, and `CutAction`,
 * `CopyAction` and `PasteAction` its `CUT_PROVIDER`, `COPY_PROVIDER` and `PASTE_PROVIDER`.
 */
internal class ClipboardFocus {
  var owner by mutableStateOf<ClipboardOwner?>(null)

  fun focused(now: ClipboardOwner) {
    if (owner === now) return
    now.before = owner
    owner = now
  }

  /**
   * [gone] left the screen, e.g. Find Action's field: the one under its popup has kept the focus
   * all along, so nothing tells of it again (issue 1144).
   */
  fun left(gone: ClipboardOwner) {
    gone.isFocused = false
    if (owner === gone) owner = gone.before?.takeIf { it.isFocused }
    gone.before = null
  }
}

/** One for all windows, as IntelliJ has one focus for all. */
internal val LocalClipboardFocus = staticCompositionLocalOf { ClipboardFocus() }

/** Forgets the last owner once anything else in the window has the focus, e.g. a tree. */
@Composable
internal fun ForgetsClipboardOwner(isFocusInWindow: () -> Boolean) {
  val focus = LocalClipboardFocus.current
  LaunchedEffect(focus) {
    snapshotFlow { isFocusInWindow() && focus.owner?.isFocused == false }
      .collect { if (it) focus.owner = null }
  }
}

/** The menu's Cut, Copy and Paste are these while this has the focus, and until something else. */
@Composable
internal fun Modifier.ownsClipboard(
  cut: (() -> Unit)?,
  copy: (() -> Unit)?,
  paste: (() -> Unit)?,
): Modifier {
  val focus = LocalClipboardFocus.current
  val owner = remember { ClipboardOwner() }
  SideEffect {
    owner.cut = cut
    owner.copy = copy
    owner.paste = paste
  }
  DisposableEffect(focus) { onDispose { focus.left(owner) } }
  return modifierLocalConsumer { owner.withKeys = ModifierLocalWithKeys.current }
    .onFocusChanged {
      owner.isFocused = it.isFocused
      if (it.isFocused) focus.focused(owner)
    }
}

/** [ownsClipboard] for a `BasicTextField`; a [secret] text is never copied (`JPasswordField`). */
@Composable
internal fun Modifier.ownsClipboard(
  value: TextFieldValue,
  secret: Boolean = false,
  onChange: (TextFieldValue) -> Unit,
): Modifier {
  val clipboard = LocalClipboardManager.current
  val selected = value.text.substring(value.selection.min, value.selection.max)
  val copy = { clipboard.setText(AnnotatedString(selected)) }
  val canCopy = selected.isNotEmpty() && !secret
  return ownsClipboard(
    cut =
      if (!canCopy) null
      else {
        {
          copy()
          onChange(value.withSelectionAs(""))
        }
      },
    copy = copy.takeIf { canCopy },
    // Names `value` itself: with a local function Compose would keep the first text's lambda.
    paste = {
      clipboard
        .getText()
        ?.text
        ?.takeIf { it.isNotEmpty() }
        ?.let { onChange(value.withSelectionAs(it)) }
    },
  )
}

private fun TextFieldValue.withSelectionAs(replacement: String) =
  TextFieldValue(
    text.replaceRange(selection.min, selection.max, replacement),
    TextRange(selection.min + replacement.length),
  )

/** The backend's rows, with Cut, Copy and Paste those of [owner]. */
internal fun withClipboardOf(owner: ClipboardOwner, entries: List<MenuEntry>): List<MenuEntry> =
  entries.map { entry ->
    when (entry) {
      is SubMenu -> entry.copy(entries = withClipboardOf(owner, entry.entries))
      is MenuItem -> {
        fun row(run: (() -> Unit)?) =
          entry.copy(enabled = run != null, onClick = { run?.let(owner.withKeys) })
        when (entry.id) {
          in CUT_ACTIONS -> row(owner.cut)
          in COPY_ACTIONS -> row(owner.copy)
          in PASTE_ACTIONS -> row(owner.paste)
          else -> entry
        }
      }
      else -> entry
    }
  }
