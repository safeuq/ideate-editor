package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.intellij.psi.codeStyle.MinusculeMatcher
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.session.treeSearchMatcher
import io.github.safeuq.ideate.client.ui.component.ownsClipboard
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.theme.Islands
import kotlinx.coroutines.delay

/** `TreeSpeedSearch.MySelectAllAction` and `Tree-selectAll` have its shortcut. */
internal const val TREE_SELECT_ALL = "\$SelectAll"

/** The searches of a tool window's trees on screen, from the top, for the row in its menu. */
internal val LocalTreeSpeedSearches =
  compositionLocalOf<SnapshotStateList<TreeSpeedSearch>?> { null }

/**
 * Typing in a tree finds the rows that contain the text, as IntelliJ's `TreeSpeedSearch` with
 * `SpeedSearchBase` does: only among the rows shown, by the client alone. [ProjectTreeView] draws
 * the field and the marks. The matches are worked out from the rows of the moment, so rows that
 * come or go while the field is open neither end the search nor move the selection.
 */
@Stable
class TreeSpeedSearch(
  /** The debugger's rows are searched as a whole, others without their grey text. */
  private val searchesGreyText: Boolean = false,
) {
  /** What was typed; null while the field is closed. */
  var text by mutableStateOf<String?>(null)
    private set

  /**
   * The field has the keyboard, not the tree (`SpeedSearchActionHandler.requestFocus`): when the
   * menu opened it, so that a tablet's soft keyboard comes. Started by typing, the tree keeps it.
   */
  var takesFocus by mutableStateOf(false)
    private set

  /** The tree's rows and selection as last drawn. */
  internal var rows: List<TreeNode> = emptyList()
  internal var selectedId: Int? = null
  internal var select: (TreeNode) -> Unit = {}
  /** Null: the tree keeps one selected row. */
  internal var selectAll: ((List<TreeNode>) -> Unit)? = null
  internal var focusTree: () -> Unit = {}

  /** What the last press typed, for the character event after it; see [correct]. */
  private var lastTyped: String? = null
  private var pressHadNoCharacter = false

  fun open() {
    takesFocus = true
    text = ""
  }

  fun close() {
    if (takesFocus && text != null) focusTree()
    focusLeft()
  }

  /** The focus went to another view, which keeps it. */
  internal fun focusLeft() {
    text = null
    takesFocus = false
  }

  /** Changes the text; the first match from the selected row on is selected, itself included. */
  fun search(newText: String) {
    text = newText
    val matcher = matcher() ?: return
    val start = selectedIndex().coerceAtLeast(0)
    val found = (rows.drop(start) + rows.take(start)).firstOrNull { matches(it, matcher) }
    if (found != null && found.id != selectedId) select(found)
  }

  /** [typed] at the end of the text, or a new search with it; false when it can't start one. */
  internal fun type(typed: String): Boolean {
    val current = text ?: return start(typed)
    search(current + typed)
    return true
  }

  /** The soft keyboard's Backspace: deletes in the field and never closes it. */
  internal fun backspace() {
    text?.let { search(it.dropLast(1)) }
  }

  fun matcher(): MinusculeMatcher? =
    text?.trim()?.takeIf { it.isNotEmpty() }?.let { treeSearchMatcher(it) }

  fun matches(node: TreeNode, matcher: MinusculeMatcher): Boolean =
    matcher.match(searchedFragments(node).joinToString("") { it.text }) != null

  /** The fragments of [node] with the found parts cut out and marked. */
  fun marked(node: TreeNode, matcher: MinusculeMatcher): List<TextFragment> {
    val searched = searchedFragments(node)
    val ranges = matcher.match(searched.joinToString("") { it.text }) ?: return node.fragments
    var offset = 0
    return node.fragments.flatMap { fragment ->
      if (searched.none { it === fragment }) return@flatMap listOf(fragment)
      val start = offset
      offset += fragment.text.length
      val cuts =
        ranges
          .flatMap { listOf(it.startOffset - start, it.endOffset - start) }
          .filter { it > 0 && it < fragment.text.length }
      (listOf(0) + cuts + fragment.text.length).distinct().sorted().zipWithNext { from, to ->
        val found = ranges.any { it.startOffset <= start + from && start + to <= it.endOffset }
        fragment.copy(text = fragment.text.substring(from, to), searchMatch = found)
      }
    }
  }

  private fun searchedFragments(node: TreeNode): List<TextFragment> =
    if (searchesGreyText) node.fragments
    else node.fragments.filter { !it.secondary }.ifEmpty { node.fragments }

  private fun selectedIndex() = rows.indexOfFirst { it.id == selectedId }

  /** The rows ↑ and ↓ go through; all of them while nothing is typed. */
  private fun found(): List<TreeNode> {
    val matcher = matcher() ?: return if (text.isNullOrBlank()) rows else emptyList()
    return rows.filter { matches(it, matcher) }
  }

  /** The next match below ([step] 1) or above (-1), round the ends (`cycleScrolling`). */
  private fun move(step: Int) {
    val found =
      found().ifEmpty {
        return
      }
    val places = found.associateWith { rows.indexOf(it) }
    val from = selectedIndex()
    val next =
      if (step > 0) found.firstOrNull { places.getValue(it) > from } ?: found.first()
      else found.lastOrNull { places.getValue(it) < from } ?: found.last()
    select(next)
  }

  /**
   * `SpeedSearchBase.processKeyEvent`, run before the tree's own keys and the keymap's: an open
   * field takes Backspace, Space and Escape, which delete or leave the window otherwise. Enter, ←,
   * → and Page Up and Down close it and go on to the tree.
   */
  fun onKey(event: KeyEvent): Boolean {
    if (event.type == KeyEventType.Unknown) return correct(event)
    if (event.type != KeyEventType.KeyDown) return false
    lastTyped = null
    pressHadNoCharacter = event.utf16CodePoint == NO_CHARACTER
    val actionIds = keyStrokeOf(event)?.let(KeymapShortcuts::actionIdsFor).orEmpty()
    // SpeedSearch has Find's shortcut (use-shortcut-of).
    if (FIND in actionIds) {
      if (text == null) text = ""
      return true
    }
    // The number pad's + and - fold the row and its * is an action too, also in an open field.
    val typed = if (event.key in NUMBER_PAD_ACTIONS) null else typedText(event)
    val current = text
    if (current == null) return typed != null && start(typed)
    val hasModifiers =
      event.isShiftPressed || event.isCtrlPressed || event.isMetaPressed || event.isAltPressed
    val isWordKey = if (IS_MAC) event.isMetaPressed else event.isCtrlPressed
    val key = event.key.takeIf { !hasModifiers }
    when {
      event.key == Key.Backspace && !event.isAltPressed ->
        search(if (isWordKey) withoutLastWord(current) else current.dropLast(1))
      key == Key.Escape -> close()
      key == Key.DirectionUp || actionIds.any { it in PREVIOUS } -> move(-1)
      key == Key.DirectionDown || actionIds.any { it in NEXT } -> move(1)
      key == Key.MoveHome || "EditorLineStart" in actionIds -> found().firstOrNull()?.let(select)
      key == Key.MoveEnd || "EditorLineEnd" in actionIds -> found().lastOrNull()?.let(select)
      TREE_SELECT_ALL in actionIds -> selectAll?.invoke(found()) ?: return false
      event.key in CLOSING && !hasModifiers -> {
        close()
        return false
      }
      typed != null -> {
        lastTyped = typed
        search(current + typed)
      }
      else -> return false
    }
    return true
  }

  private fun start(typed: String): Boolean {
    val first = typed.first()
    if (!first.isLetterOrDigit() && first !in PUNCTUATION_MARKS) return false
    lastTyped = typed
    search(typed)
    return true
  }

  /**
   * The desktop's character event after a press. Its character counts when the press had another or
   * none, as with a dead key; the field never sees it, or it would type it again.
   *
   * shortcut: on Android a physical keyboard's dead key types the plain letter while the tree has
   * the keyboard; combine them with KeyCharacterMap.getDeadChar when somebody misses it.
   */
  private fun correct(event: KeyEvent): Boolean {
    val typed = typedText(event) ?: return false
    val pressed = lastTyped
    val current = text
    lastTyped = null
    when {
      pressed != null && current != null && pressed != typed ->
        search(current.removeSuffix(pressed) + typed)
      pressed == null && pressHadNoCharacter ->
        if (current != null) search(current + typed) else return start(typed)
    }
    pressHadNoCharacter = false
    return current != null
  }

  private companion object {
    const val FIND = "Find"
    const val NO_CHARACTER = 0xFFFF
    val NEXT = setOf("FindNext", "EditorDown")
    val PREVIOUS = setOf("FindPrevious", "EditorUp")
    val CLOSING =
      setOf(
        Key.Enter,
        Key.NumPadEnter,
        Key.DirectionLeft,
        Key.DirectionRight,
        Key.PageUp,
        Key.PageDown,
      )
    val NUMBER_PAD_ACTIONS = setOf(Key.NumPadAdd, Key.NumPadSubtract, Key.NumPadMultiply)

    /** What [event] types, null for a shortcut. AltGr comes as Ctrl and Alt on Windows. */
    fun typedText(event: KeyEvent): String? {
      val character = event.utf16CodePoint
      val isAltGr = !IS_MAC && event.isCtrlPressed && event.isAltPressed && !event.isMetaPressed
      val isShortcut = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed
      if (isShortcut && !isAltGr) return null
      if (character < ' '.code || character == NO_CHARACTER || Character.isISOControl(character))
        return null
      if (Character.getType(character) == Character.PRIVATE_USE.toInt()) return null
      return String(Character.toChars(character))
    }

    fun withoutLastWord(text: String) = text.trimEnd().dropLastWhile { !it.isWhitespace() }
  }
}

/**
 * The open field, its bottom on the tree's top edge and at its left, over the window's title
 * (`SpeedSearchBase.moveSearchPopup`). It takes no room in the tree. [onEnter]: the soft keyboard's
 * Enter.
 */
@Composable
internal fun TreeSpeedSearchField(search: TreeSpeedSearch, hasMatch: Boolean, onEnter: () -> Unit) {
  val text = search.text ?: return
  LocalBackHandler.current(true) { search.close() }
  val placeholder = IdeateBundle.message("search.field.placeholder")
  Box(
    Modifier.layout { measurable, constraints ->
        val field = measurable.measure(Constraints(maxWidth = constraints.maxWidth))
        layout(constraints.minWidth, constraints.minHeight) { field.place(0, -field.height) }
      }
      // A press on the text isn't one on the title under it.
      .pointerInput(Unit) { detectTapGestures {} },
  ) {
    SpeedSearchField(text, hasMatch) { style ->
      if (text.isEmpty()) BasicText(placeholder, style = style.copy(Islands.textSecondary))
      if (search.takesFocus)
        FocusedSearchText(
          text,
          style,
          search::search,
          onEnter = {
            search.close()
            onEnter()
          },
          // A tap on a row gives the tree the keyboard and ends the search.
          onFocusLeft = search::focusLeft,
        )
      else {
        var caretOn by remember { mutableStateOf(true) }
        LaunchedEffect(text) {
          caretOn = true
          while (true) {
            delay(CARET_BLINK_MILLIS)
            caretOn = !caretOn
          }
        }
        BasicText(
          text,
          Modifier.drawWithContent {
            drawContent()
            if (caretOn)
              drawRect(
                style.color,
                Offset(if (text.isEmpty()) 0f else size.width, 0f),
                Size(1.dp.toPx(), size.height),
              )
          },
          style = style,
          maxLines = 1,
        )
      }
    }
  }
}

/** The text of a speed search's field that has the keyboard; [onEnter]: the soft keyboard's. */
@Composable
internal fun FocusedSearchText(
  text: String,
  style: TextStyle,
  onText: (String) -> Unit,
  onEnter: () -> Unit,
  onFocusLeft: () -> Unit,
) {
  val focus = remember { FocusRequester() }
  var hadFocus by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { focus.requestFocus() }
  // With the word the soft keyboard has marked: without it Android starts the keyboard's connection
  // anew, the keyboard marks the word again, and so on for as long as the field is open.
  var typed by remember { mutableStateOf(TextFieldValue()) }
  // The text is changed at its end only, as the keys of IntelliJ's field do.
  val value = if (typed.text == text) typed else TextFieldValue(text, TextRange(text.length))
  val change = { changed: TextFieldValue ->
    typed = changed.copy(selection = TextRange(changed.text.length))
    if (changed.text != text) onText(changed.text)
  }
  BasicTextField(
    value,
    change,
    Modifier.ownsClipboard(value, onChange = change).focusRequester(focus).onFocusChanged {
      if (hadFocus && !it.isFocused) onFocusLeft()
      hadFocus = it.isFocused
    },
    textStyle = style,
    singleLine = true,
    cursorBrush = SolidColor(style.color),
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
    keyboardActions = KeyboardActions(onGo = { onEnter() }),
  )
}

private const val CARET_BLINK_MILLIS = 500L
