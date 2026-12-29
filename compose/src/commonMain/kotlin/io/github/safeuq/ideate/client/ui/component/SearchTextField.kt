package io.github.safeuq.ideate.client.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.theme.withLargerText

/**
 * IntelliJ's `SearchTextField` (platform/platform-api/src/com/intellij/ui/SearchTextField.java,
 * painted by `TextFieldWithPopupHandlerUI`), Jewel's `SearchTextField`: a [TextField] with the
 * search icon before the text and, once there is text, a clear icon after it that empties the
 * field.
 *
 * With a [history], the icon is the search-with-history one, and a click or tap on it opens the
 * recent searches underneath; choosing one puts it in the field. As in IntelliJ, the text joins the
 * history when the field loses focus and when the popup opens. [undecorated] drops the border, as
 * on the welcome screen. Example: `SearchTextField(query, { query = it }, history = searches)`.
 */
@Composable
fun SearchTextField(
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  placeholder: String = IdeateBundle.message("search.field.placeholder"),
  history: SearchHistory? = null,
  undecorated: Boolean = false,
  /** From the icon to the text: 2 (`getSearchIconGap`); Search Everywhere's history icon has 6. */
  iconGap: Dp = SearchLook.iconGap,
  /**
   * The soft keyboard's action key (shown as Go, →): it sends no Enter key event, so a field whose
   * Enter does something needs this too. Example: Search Everywhere opens the selected row.
   */
  onSubmit: (() -> Unit)? = null,
  /** Buttons at the field's right end, after the clear icon: Search Everywhere's Text toggles. */
  trailing: (@Composable () -> Unit)? = null,
  selectAllAtStart: Boolean = false,
  error: Boolean = false,
  background: Color? = null,
  /** The New Line button; the field grows to three lines (`ide.find.max.rows`). */
  newLines: Boolean = false,
) {
  val icons = LocalIcons.current
  val currentValue by rememberUpdatedState(value)
  var historyShown by remember { mutableStateOf(false) }
  var hadFocus by remember { mutableStateOf(false) }
  var historyButton by remember { mutableStateOf<IntRect?>(null) }
  var fieldHeight by remember { mutableStateOf(0) }
  val field = remember { FocusRequester() }
  Box(Modifier.onSizeChanged { fieldHeight = it.height }) {
    TextField(
      value,
      onValueChange,
      modifier.focusRequester(field).onFocusChanged {
        // Compose also reports the start without the focus.
        if (hadFocus && !it.isFocused) history?.add(currentValue)
        hadFocus = it.isFocused
      },
      keyboardOptions =
        if (onSubmit == null) KeyboardOptions.Default
        else KeyboardOptions(imeAction = ImeAction.Go),
      keyboardActions = KeyboardActions(onGo = { onSubmit?.invoke() }),
      placeholder = placeholder,
      newLines = newLines,
      maxHeight = SearchLook.threeLines.withLargerText(),
      undecorated = undecorated,
      selectAllAtStart = selectAllAtStart,
      error = error,
      background = background,
      leadingIcon = {
        // AllIcons.Actions.Search / SearchWithHistory, New UI paths from PlatformIconMappings.json.
        val path =
          if (history != null) "expui/inline/searchHistory.svg" else "expui/general/search.svg"
        icons.painter(path)?.let {
          Image(
            it,
            contentDescription =
              if (history != null) IdeateBundle.message("search.field.recent")
              else IdeateBundle.message("search.field.placeholder"),
            modifier =
              Modifier.padding(end = iconGap)
                .size(width = if (history != null) 22.dp else 16.dp, height = 16.dp)
                .then(
                  if (history == null) Modifier
                  else
                    Modifier.onGloballyPositioned {
                        historyButton = it.boundsInWindow().roundToIntRect()
                      }
                      .pointerInput(history) {
                        awaitEachGesture {
                          // `SearchTextArea`: a button beside the text, whose caret stays (issue
                          // 1151). A plain field's icon is a part of the field.
                          val down = awaitFirstDown()
                          if (newLines) down.consume()
                          val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                          if (newLines) {
                            up.consume()
                            field.requestFocus()
                          }
                          // showPopup(): the current text joins the history first.
                          history.add(currentValue)
                          if (history.items.isNotEmpty()) historyShown = true
                        }
                      },
                ),
          )
        }
      },
      trailingIcon =
        if (value.isEmpty() && trailing == null && !newLines) null
        else {
          { insert ->
            androidx.compose.foundation.layout.Row(
              verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
              if (value.isNotEmpty())
                ClearButton {
                  onValueChange("")
                  // The icon is a part of IntelliJ's field: a press on it puts the caret there too.
                  field.requestFocus()
                }
              if (newLines) NewLineButton { insert("\n") }
              trailing?.invoke()
            }
          }
        },
    )
    if (history != null && historyShown) {
      val fieldBottom = 30.dp.withLargerText()
      val below =
        with(LocalDensity.current) {
          if (newLines) fieldHeight + 2.dp.roundToPx() else fieldBottom.roundToPx()
        }
      AppPopup(
        PopupPlacement(IntOffset(0, below), below, button = historyButton),
        onDismissRequest = { historyShown = false },
      ) {
        Menu(
          {
            history.items.map { item ->
              MenuItem(item.replace('\n', ' '), onClick = { onValueChange(item) })
            }
          },
          // The width in JetBrains Client, for short texts (issue 1059).
          minWidth = 120.dp,
          close = { historyShown = false },
        )
      }
    }
  }
}

/**
 * Recent searches, newest first, as `SearchTextField.MyModel.addElement` keeps them: at most [size]
 * (IntelliJ's default 5), no empty entries, and a search already there (ignoring case) moves to the
 * top instead of appearing twice. Example: after `a`, `b`, `A` the list is `A`, `b`; one already at
 * the top stays as it is.
 *
 * ponytail: kept in memory for the app's life; IntelliJ saves it under a property name only when
 * the field has one. Save it when a field needs its history across restarts.
 */
class SearchHistory(private val size: Int = 5) {
  val items = mutableStateListOf<String>()

  fun add(search: String) {
    if (search.isBlank()) return
    val existing = items.indexOfFirst { it.equals(search, ignoreCase = true) }
    if (existing == 0) return // already the newest
    if (existing > 0) items.removeAt(existing)
    else if (items.size >= size) items.removeAt(items.lastIndex)
    items.add(0, search)
  }
}

/** `SearchTextArea.NewLineAction`: 22 x 22 after the clear icon, 8 before the toggles. */
@Composable
private fun NewLineButton(onClick: () -> Unit) {
  HelpTooltip(
    IdeateBundle.message("find.new.line"),
    TooltipAlignment.BOTTOM,
    shortcut = if (IS_MAC) "⇧⌘⏎" else "Ctrl+Shift+Enter",
  ) {
    IconButton(
      "expui/inline/newLine.svg",
      IdeateBundle.message("find.new.line"),
      onClick,
      Modifier.padding(end = 8.dp),
    )
  }
}

/** `getClearIcon`: `AllIcons.Actions.Close`, `CloseHovered` under the pointer; no background. */
@Composable
private fun ClearButton(onClear: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val icon =
    LocalIcons.current.painter(
      if (hovered) "expui/general/closeSmallHovered.svg" else "expui/general/closeSmall.svg",
    ) ?: return
  Image(
    icon,
    contentDescription = IdeateBundle.message("search.field.clear"),
    modifier =
      Modifier.padding(start = SearchLook.iconGap)
        .size(16.dp)
        .hoverable(interaction)
        // IntelliJ's clear icon leaves the caret in the field; a focusable click target would take
        // the focus, and the next typed keys would go to the view behind (row 26).
        .focusProperties { canFocus = false }
        .clickable(interactionSource = interaction, indication = null, onClick = onClear),
  )
}

private object SearchLook {
  val iconGap = 2.dp // TextFieldWithPopupHandlerUI.getSearchIconGap / getClearIconGap
  val threeLines = 60.dp // SearchTextArea, painted 28, 43 and 60 for one to three lines
}
