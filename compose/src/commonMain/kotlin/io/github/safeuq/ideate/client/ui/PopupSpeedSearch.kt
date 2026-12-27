package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.LocalPopupHost
import io.github.safeuq.ideate.client.ui.theme.Islands

/**
 * The search by typing in Recent Files, Recent Locations and File Structure for a device without a
 * hardware keyboard (deviation D116, docs/deviations.md): [PopupSearchButton] opens the field with
 * the soft keyboard, as [TreeSpeedSearch.open] does in a tree. The text stays in each popup's own
 * model, where the hardware keys put it too.
 */
@Stable
internal class PopupSpeedSearch(private val focusList: () -> Unit) {
  /** The field has the keyboard, not the popup's list. */
  var takesFocus by mutableStateOf(false)
    private set

  /** The open field covers the whole title row, up to the button. */
  internal var takesRow by mutableStateOf(false)

  /** Where the row's first text or box starts that the field must not cut into; null: nowhere. */
  internal var fieldLimit by mutableStateOf<Int?>(null)

  /** Where the button starts. */
  internal var buttonStart by mutableStateOf(0)

  fun open() {
    takesFocus = true
  }

  /** The list gets the keyboard back. */
  fun close() {
    if (takesFocus) focusList()
    focusLeft()
  }

  internal fun focusLeft() {
    takesFocus = false
  }

  /** The open field's keys, before the popup's own. [clear] empties the search. */
  fun onKey(event: KeyEvent, text: String, clear: () -> Unit): Boolean {
    if (!takesFocus || event.type != KeyEventType.KeyDown) return false
    return when (event.key) {
      Key.Escape -> {
        clear()
        close()
        true
      }
      // In the list it closes the selected file or removes the place.
      Key.Backspace,
      Key.Delete -> text.isEmpty()
      else -> false
    }
  }
}

/** Whether a search can be [text]: it starts with a letter, a digit or a punctuation mark. */
internal fun startsSearch(text: String): Boolean =
  text.isEmpty() || text.first().isLetterOrDigit() || text.first() in PUNCTUATION_MARKS

/** Opens the field, or its keyboard again. Not on the desktop, which has a hardware keyboard. */
@Composable
internal fun PopupSearchButton(search: PopupSpeedSearch, modifier: Modifier = Modifier) {
  if (LocalPopupHost.current.framesPopups) return
  val keyboard = LocalSoftwareKeyboardController.current
  IconButton(
    "expui/general/search.svg",
    IdeateBundle.message("search.field.placeholder"),
    { if (search.takesFocus) keyboard?.show() else search.open() },
    modifier,
    size = 24.dp,
  )
}

/**
 * The popup's title, its check box with the [shortcut], and [PopupSearchButton]. Without the room
 * for all of them the shortcut goes first (not on the desktop). A field that would cut into the box
 * or a [isCentred] title takes the whole row: see [PopupSpeedSearchField].
 */
@Composable
internal fun PopupTitleRow(
  search: PopupSpeedSearch,
  padding: PaddingValues,
  modifier: Modifier = Modifier,
  isCentred: Boolean = false,
  hasSearch: Boolean = true,
  options: @Composable () -> Unit = {},
  shortcut: @Composable () -> Unit = {},
  title: @Composable () -> Unit,
) {
  val isDesktop = LocalPopupHost.current.framesPopups
  val button = @Composable { if (hasSearch) PopupSearchButton(search) }
  Layout(listOf(title, options, shortcut, button), modifier) { parts, constraints ->
    val (titles, boxes, shortcuts, buttons) = parts
    val loose = Constraints(maxHeight = constraints.maxHeight)
    val gap = 5.dp.roundToPx()
    val start = padding.calculateLeftPadding(layoutDirection).roundToPx()
    val end = constraints.maxWidth - padding.calculateRightPadding(layoutDirection).roundToPx()
    val buttonShown = buttons.firstOrNull()?.measure(loose)
    val buttonStart = end - (buttonShown?.width ?: 0)
    val optionsEnd = if (buttonShown == null) end else buttonStart - gap
    val box = boxes.firstOrNull()?.measure(loose)
    val boxWidth = box?.width ?: 0
    val titleWidth = titles.first().maxIntrinsicWidth(constraints.maxHeight)
    val shortcutShown =
      shortcuts.firstOrNull()?.measure(loose)?.takeIf {
        isDesktop || start + titleWidth + boxWidth + gap + it.width <= optionsEnd
      }
    val shortcutWidth = shortcutShown?.let { it.width + gap } ?: 0
    val boxStart = optionsEnd - shortcutWidth - boxWidth
    // In the middle, and not under the button.
    val titleRoom =
      if (isCentred) constraints.maxWidth - 2 * (constraints.maxWidth - buttonStart)
      else boxStart - start
    val titleShown = titles.first().measure(loose.copy(maxWidth = titleRoom.coerceAtLeast(0)))
    val titleStart = if (isCentred) (constraints.maxWidth - titleShown.width) / 2 else start
    search.buttonStart = buttonStart
    search.fieldLimit = if (isCentred) titleStart else box?.let { boxStart }
    layout(constraints.maxWidth, constraints.maxHeight) {
      fun Placeable.placeInMiddle(x: Int) = place(x, (constraints.maxHeight - height) / 2)
      buttonShown?.placeInMiddle(buttonStart)
      if (!search.takesRow) {
        titleShown.placeInMiddle(titleStart)
        box?.placeInMiddle(boxStart)
        shortcutShown?.placeInMiddle(optionsEnd - shortcutShown.width)
      }
    }
  }
}

/**
 * The field over the popup's title, while it is open or something was typed. It is as wide as its
 * text, or as the row up to the button when it would cut into [PopupTitleRow]'s texts otherwise.
 */
@Composable
internal fun PopupSpeedSearchField(
  search: PopupSpeedSearch,
  text: String,
  hasMatch: Boolean,
  onText: (String) -> Unit,
  onEnter: () -> Unit,
) {
  if (!search.takesFocus && text.isEmpty()) return
  LocalBackHandler.current(true) {
    onText("")
    search.close()
  }
  DisposableEffect(search) { onDispose { search.takesRow = false } }
  val width =
    if (LocalPopupHost.current.framesPopups) Modifier
    else
      Modifier.layout { field, constraints ->
        val limit = search.fieldLimit ?: Int.MAX_VALUE
        val isWide = field.maxIntrinsicWidth(constraints.maxHeight) > limit
        search.takesRow = isWide
        val row = search.buttonStart
        val placeable =
          field.measure(constraints.copy(minWidth = if (isWide) row else 0, maxWidth = row))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
      }
  SpeedSearchField(text, hasMatch || text.isEmpty(), width) { style ->
    if (text.isEmpty())
      BasicText(
        IdeateBundle.message("search.field.placeholder"),
        style = style.copy(Islands.textSecondary),
      )
    if (search.takesFocus) FocusedSearchText(text, style, onText, onEnter, search::focusLeft)
    else BasicText(text, style = style, maxLines = 1)
  }
}
