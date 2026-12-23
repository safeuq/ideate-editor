package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/** One editor tab's find bar (`EditorSearchSession`): open or not, the query and toggles. */
class FindBarState {
  var open by mutableStateOf(false)
  var options by mutableStateOf(FindOptions(""))
  var result by mutableStateOf<FindResult>(FindResult.Matches(emptyList()))
  /** Bumped by ⌘F: the field takes the focus again. */
  var focusRequests by mutableIntStateOf(0)
  /** Where the search started: while typing, the first match at or after it is selected. */
  var origin = 0
  /** The options the first match was last selected for; a document change keeps the selection. */
  var searched: FindOptions? = null
}

/** The last query of this run, for a bar opened with no selection (IntelliJ's find history). */
internal var lastFindOptions = FindOptions("")

/**
 * IntelliJ's `SearchReplaceComponent`, find row only: the search field with Cc, W and .* inside it,
 * the status ("3/12", "0 results", or a bad pattern in red), ↑ ↓ and ✕.
 */
@Composable
internal fun FindBar(
  state: FindBarState,
  matchCount: Int,
  currentMatch: Int,
  onStep: (forward: Boolean) -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
  /** The W toggle; the terminal's bar has Cc and .* only (`TerminalSearchSession`). */
  withWords: Boolean = true,
) {
  val options = state.options
  val badPattern = state.result as? FindResult.BadPattern
  val focusRequester = remember { FocusRequester() }
  LaunchedEffect(state.focusRequests) { focusRequester.requestFocus() }
  val border = Islands.separator
  Row(
    modifier
      .fillMaxWidth()
      .background(
        Islands.color("Editor.SearchField.background"),
      )
      .drawBehind {
        val y = size.height - 0.5.dp.toPx()
        drawLine(border, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
      }
      .padding(horizontal = 8.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // The field takes what the status and the arrows leave, at most 400. Its box has the weight:
    // SearchTextField hands its modifier to the text field inside, where a weight does nothing.
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.weight(1f, fill = false)) {
        SearchTextField(
          options.query,
          { state.options = options.copy(query = it) },
          Modifier.widthIn(max = 400.dp).focusRequester(focusRequester).onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
              Key.Enter,
              Key.NumPadEnter -> onStep(!event.isShiftPressed)
              Key.DirectionDown -> onStep(true)
              Key.DirectionUp -> onStep(false)
              Key.Escape -> onClose()
              else -> return@onPreviewKeyEvent false
            }
            true
          },
          placeholder = "",
          onSubmit = { onStep(true) },
          selectAllAtStart = true,
          error = badPattern != null || (options.query.isNotEmpty() && matchCount == 0),
          trailing = {
            @Composable
            fun Toggle(icon: String, key: String, on: Boolean, toggled: FindOptions) {
              val name = IdeateBundle.message(key)
              HelpTooltip(name, TooltipAlignment.BOTTOM) {
                IconButton(
                  "expui/inline/$icon.svg",
                  name,
                  { state.options = toggled },
                  selected = on,
                )
              }
            }
            Row {
              Toggle(
                "matchCase",
                "search.everywhere.match.case",
                options.matchCase,
                options.copy(matchCase = !options.matchCase),
              )
              if (withWords)
                Toggle(
                  "exactWords",
                  "search.everywhere.words",
                  options.wholeWords,
                  options.copy(wholeWords = !options.wholeWords),
                )
              Toggle(
                "regex",
                "search.everywhere.regex",
                options.regex,
                options.copy(regex = !options.regex),
              )
            }
          },
        )
      }
      // ApplicationBundle's editorsearch.current.cursor.position and editorsearch.matches.
      val status =
        when {
          badPattern != null -> badPattern.message
          options.query.isEmpty() -> ""
          currentMatch >= 0 -> "${currentMatch + 1}/$matchCount"
          else -> if (matchCount == 1) "1 result" else "$matchCount results"
        }
      BasicText(
        status,
        Modifier.padding(horizontal = 8.dp),
        style =
          LocalClientFonts.current.label(
            if (badPattern != null || (options.query.isNotEmpty() && matchCount == 0))
              Islands.textError
            else Islands.text,
          ),
        maxLines = 1,
      )
      IconButton("expui/general/up.svg", "Previous Occurrence", { onStep(false) })
      IconButton("expui/general/down.svg", "Next Occurrence", { onStep(true) })
    }
    IconButton("expui/general/closeSmall.svg", "Close", onClose)
  }
}
