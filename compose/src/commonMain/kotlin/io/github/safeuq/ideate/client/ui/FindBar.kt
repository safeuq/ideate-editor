package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.SearchHistory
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
  /** `FindModel.isReplaceState`: the bar has its replace row. */
  var replaceOpen by mutableStateOf(false)
  var replacement by mutableStateOf("")
  /** Aa: the replacement takes the case of the text it replaces. */
  var preserveCase by mutableStateOf(false)
  /** The matches Replace All leaves out (`SearchResults.myExcluded`). */
  var excluded by mutableStateOf(emptySet<IntRange>())
  /** The text [excluded] is about. */
  var excludedIn = ""
}

/** What the replace row's buttons do; a bar without them is find only (a read-only editor). */
internal class ReplaceActions(
  val replace: () -> Unit,
  val replaceAll: () -> Unit,
  /** Exclude, or Include when the selected match is excluded; then the next match. */
  val exclude: () -> Unit,
)

/** `FindSettings`' recent searches and replacements, for this run. */
private val recentSearches = SearchHistory(size = 30)
private val recentReplacements = SearchHistory(size = 30)

/** The last query of this run, for a bar opened with no selection (IntelliJ's find history). */
internal var lastFindOptions = FindOptions("")

/**
 * IntelliJ's `SearchReplaceComponent`: the search field with Cc, W and .* inside it, the status
 * ("3/12", "0 results", or a bad pattern in red), ↑ ↓ and ✕. With [replace], a chevron before the
 * field shows the second row: the replace field with Aa inside it, Replace, Replace All, Exclude.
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
  replace: ReplaceActions? = null,
) {
  val options = state.options
  val badPattern = state.result as? FindResult.BadPattern
  val focusRequester = remember { FocusRequester() }
  val replaceFocusRequester = remember { FocusRequester() }
  val replaceRow = replace?.takeIf { state.replaceOpen }
  // Without a match left the clicked button is disabled and loses the focus, and Escape with it.
  val buttonActions = replaceRow?.let {
    ReplaceActions(
      {
        replaceFocusRequester.requestFocus()
        it.replace()
      },
      {
        replaceFocusRequester.requestFocus()
        it.replaceAll()
      },
      it.exclude,
    )
  }
  LaunchedEffect(state.focusRequests) { focusRequester.requestFocus() }
  val border = Islands.separator
  Row(
    modifier
      .fillMaxWidth()
      // From a button too: SearchReplaceComponent's Escape works on the whole component.
      .onKeyEvent { event ->
        (event.type == KeyEventType.KeyDown && event.key == Key.Escape).also { if (it) onClose() }
      }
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
    if (replace != null)
      IconButton(
        if (state.replaceOpen) "expui/general/chevronDown.svg"
        else "expui/general/chevronRight.svg",
        if (state.replaceOpen) IdeateBundle.message("find.hide.replace")
        else IdeateBundle.message("find.show.replace"),
        { state.replaceOpen = !state.replaceOpen },
        Modifier.align(Alignment.Top).padding(end = 6.dp, top = 2.dp),
        size = 24.dp,
        width = 26.dp,
      )
    BoxWithConstraints(Modifier.weight(1f)) {
      // On a phone the buttons don't fit beside the replace field: they go under it.
      val buttonsBeside = maxWidth >= FindBarLook.buttonsBesideFrom
      Column(verticalArrangement = Arrangement.spacedBy(FindBarLook.rowGap)) {
        // The fields take what the status and the arrows leave, at most 400. Their box has the
        // weight: SearchTextField hands its modifier to the text field inside, where a weight does
        // nothing.
        Row(verticalAlignment = Alignment.Top) {
          Column(
            Modifier.weight(1f, fill = false).widthIn(max = 400.dp),
            verticalArrangement = Arrangement.spacedBy(FindBarLook.rowGap),
          ) {
            // A new field for each ⌘F or ⌘R: SwitchToFind and SwitchToReplace select its text.
            key(state.focusRequests) {
              SearchField(
                state,
                badPattern != null || (options.query.isNotEmpty() && matchCount == 0),
                Modifier.focusRequester(focusRequester).onPreviewKeyEvent { event ->
                  if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                  when (event.key) {
                    Key.Enter,
                    Key.NumPadEnter -> onStep(!event.isShiftPressed)
                    Key.DirectionDown -> onStep(true)
                    Key.DirectionUp -> onStep(false)
                    Key.Escape -> onClose()
                    Key.Tab ->
                      if (replaceRow != null && !event.isShiftPressed)
                        replaceFocusRequester.requestFocus()
                      else return@onPreviewKeyEvent false
                    else -> return@onPreviewKeyEvent false
                  }
                  true
                },
                onSubmit = { onStep(true) },
                withWords = withWords,
                history = recentSearches.takeIf { replace != null },
              )
            }
            if (replaceRow != null)
              ReplaceField(
                state,
                Modifier.focusRequester(replaceFocusRequester).onPreviewKeyEvent { event ->
                  if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                  when (event.key) {
                    Key.Enter,
                    Key.NumPadEnter -> replaceRow.replace()
                    Key.Escape -> onClose()
                    Key.Tab ->
                      if (event.isShiftPressed) focusRequester.requestFocus()
                      else return@onPreviewKeyEvent false
                    else -> return@onPreviewKeyEvent false
                  }
                  true
                },
                onSubmit = replaceRow.replace,
              )
          }
          Column(verticalArrangement = Arrangement.spacedBy(FindBarLook.rowGap)) {
            Row(
              Modifier.heightIn(min = FindBarLook.fieldHeight),
              verticalAlignment = Alignment.CenterVertically,
            ) {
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
            if (buttonActions != null && buttonsBeside)
              ReplaceButtons(
                state,
                matchCount,
                currentMatch,
                buttonActions,
                Modifier.padding(start = 8.dp),
              )
          }
        }
        if (buttonActions != null && !buttonsBeside)
          ReplaceButtons(state, matchCount, currentMatch, buttonActions)
      }
    }
    IconButton(
      "expui/general/closeSmall.svg",
      "Close",
      onClose,
      if (replaceRow == null) Modifier else Modifier.align(Alignment.Top).padding(top = 2.dp),
    )
  }
}

@Composable
private fun SearchField(
  state: FindBarState,
  error: Boolean,
  modifier: Modifier,
  onSubmit: () -> Unit,
  withWords: Boolean,
  history: SearchHistory?,
) {
  val options = state.options
  SearchTextField(
    options.query,
    { state.options = options.copy(query = it) },
    modifier,
    placeholder = "",
    history = history,
    onSubmit = onSubmit,
    selectAllAtStart = true,
    error = error,
    trailing = {
      Row {
        FieldToggle(
          "matchCase",
          IdeateBundle.message("search.everywhere.match.case"),
          options.matchCase,
        ) {
          state.options = options.copy(matchCase = !options.matchCase)
        }
        if (withWords)
          FieldToggle(
            "exactWords",
            IdeateBundle.message("search.everywhere.words"),
            options.wholeWords,
          ) {
            state.options = options.copy(wholeWords = !options.wholeWords)
          }
        FieldToggle("regex", IdeateBundle.message("search.everywhere.regex"), options.regex) {
          state.options = options.copy(regex = !options.regex)
        }
      }
    },
  )
}

@Composable
private fun ReplaceField(state: FindBarState, modifier: Modifier, onSubmit: () -> Unit) {
  SearchTextField(
    state.replacement,
    { state.replacement = it },
    modifier,
    placeholder = IdeateBundle.message("find.replace"),
    history = recentReplacements,
    onSubmit = onSubmit,
    trailing = {
      FieldToggle("preserveCase", IdeateBundle.message("find.preserve.case"), state.preserveCase) {
        state.preserveCase = !state.preserveCase
      }
    },
  )
}

/** A toggle inside a field, e.g. Cc. */
@Composable
private fun FieldToggle(icon: String, name: String, on: Boolean, onToggle: () -> Unit) {
  HelpTooltip(name, TooltipAlignment.BOTTOM) {
    IconButton("expui/inline/$icon.svg", name, onToggle, selected = on)
  }
}

@Composable
private fun ReplaceButtons(
  state: FindBarState,
  matchCount: Int,
  currentMatch: Int,
  actions: ReplaceActions,
  modifier: Modifier = Modifier,
) {
  val current = (state.result as? FindResult.Matches)?.ranges?.getOrNull(currentMatch)
  Row(
    modifier.heightIn(min = FindBarLook.fieldHeight),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    OutlinedButton(
      IdeateBundle.message("find.replace"),
      enabled = matchCount > 0,
      small = true,
      onClick = actions.replace,
    )
    OutlinedButton(
      IdeateBundle.message("find.replace.all"),
      enabled = matchCount > 0,
      small = true,
      onClick = actions.replaceAll,
    )
    OutlinedButton(
      if (current in state.excluded) IdeateBundle.message("find.include")
      else IdeateBundle.message("find.exclude"),
      enabled = current != null,
      small = true,
      onClick = actions.exclude,
    )
  }
}

private object FindBarLook {
  /** Between the find row and the replace row: rows of 34 with fields of 28 (JetBrains Client). */
  val rowGap = 6.dp
  val fieldHeight = 28.dp
  /** A field of 200, the three buttons (229) and the gaps. */
  val buttonsBesideFrom = 440.dp
}
