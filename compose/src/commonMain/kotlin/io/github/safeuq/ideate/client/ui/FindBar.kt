package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.isNewLineStroke
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

internal enum class FindField {
  SEARCH,
  REPLACE,
}

/** One editor tab's find bar (`EditorSearchSession`): open or not, the query and toggles. */
class FindBarState {
  var open by mutableStateOf(false)
  var options by mutableStateOf(FindOptions(""))
  var result by mutableStateOf<FindResult>(FindResult.Matches(emptyList()))
  /** The text [result] is about. */
  var resultIn by mutableStateOf("")
  /** Bumped by ⌘F: the field takes the focus again. */
  var focusRequests by mutableIntStateOf(0)
  /** The last of [focusRequests] the bar has answered: one composed anew doesn't take the focus. */
  var focusAnswered = -1
  /** The field that has the focus. */
  internal var focusedField: FindField? = null
  /**
   * The field [focusRequests] is about when the bar had the focus before; its text isn't selected.
   */
  internal var focusAgainIn: FindField? = null

  /** [field] had the focus and lost it with its view. */
  internal fun focusAgain(field: FindField) {
    focusAgainIn = field
    focusRequests++
  }

  /** Where the search started: while typing, the first match at or after it is selected. */
  var origin = 0
  /** The options the first match was last selected for; a document change keeps the selection. */
  var searched by mutableStateOf<FindOptions?>(null)
  /** `FindModel.isReplaceState`: the bar has its replace row. */
  var replaceOpen by mutableStateOf(false)
  var replacement by mutableStateOf("")
  /** Aa: the replacement takes the case of the text it replaces. */
  var preserveCase by mutableStateOf(false)
  /** The matches Replace All leaves out (`SearchResults.myExcluded`). */
  var excluded by mutableStateOf(emptySet<IntRange>())
  /** The text [excluded] and [startSelection] are about. */
  var excludedIn = ""
  /** Search In Selection (`!FindModel.isGlobal`): the editor's selection is the scope. */
  var inSelection by mutableStateOf(false)
  /**
   * The match Replace and Exclude act on (`SearchResults.myCursor`); it stays when the caret goes.
   */
  var current by mutableStateOf<IntRange?>(null)
  /**
   * The selection the bar was opened with (`EditorSearchSession.myStartSessionSelectionMarker`).
   */
  var startSelection: IntRange? = null
}

/** [findAll] in [file] with [find]'s options, Search Scope and Search In Selection. */
internal fun findIn(file: EditorFile, find: FindBarState): FindResult {
  val result = findAll(file.text, find.options)
  if (result !is FindResult.Matches) return result
  val selection =
    minOf(file.selectionStart, file.selectionEnd) until
      maxOf(file.selectionStart, file.selectionEnd)
  return FindResult.Matches(
    matchesInScope(
      result.ranges,
      find.options.context,
      file.comments,
      file.strings,
      selection.takeIf { find.inSelection },
    ),
  )
}

/**
 * Scroll to Results During Typing (`FindSettings.isScrollToResultsDuringTyping`): off, typing a
 * query marks the matches and leaves the caret.
 */
internal var scrollToResults by mutableStateOf(true)

/** What the replace row's buttons do; a bar without them is find only (a read-only editor). */
internal class ReplaceActions(
  val replace: () -> Unit,
  val replaceAll: () -> Unit,
  /** Exclude, or Include when the selected match is excluded; then the next match. */
  val exclude: () -> Unit,
)

/** `FindSettings`' recent searches and replacements, for this run. */
internal val recentSearches = SearchHistory(size = 30)
internal val recentReplacements = SearchHistory(size = 30)

/** The last query of this run, for a bar opened with no selection (IntelliJ's find history). */
internal var lastFindOptions = FindOptions("")

/**
 * What Add Selection for Next Occurrence last looked for: Find Next goes on with it while the bar
 * is closed (`FindManager.setFindNextModel`). Null after a search in the bar.
 */
internal var lastOccurrence: FindOptions? = null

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
  /** Search In Selection; the editor's bar has it, and with it the filter and ⋮ menus. */
  onToggleInSelection: (() -> Unit)? = null,
  /** Scroll to Results During Typing was switched; the editor's bar saves it. */
  onScrollToResults: (Boolean) -> Unit = {},
  /** Select All Occurrences; null in an editor with one caret. */
  onSelectAll: (() -> Unit)? = null,
  /** Open Results in Find Window (`FindAllAction`); null where the backend has no such file. */
  onOpenInWindow: (() -> Unit)? = null,
  /** [FindBarState.inSelection] with nothing selected: the status says so. */
  noSelection: Boolean = false,
  /** The editor's selection has a line break: the empty field tells how to search for it. */
  manyLinesSelected: Boolean = false,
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
  LaunchedEffect(state.focusRequests) {
    if (state.focusAnswered == state.focusRequests) return@LaunchedEffect
    state.focusAnswered = state.focusRequests
    val replaceAgain = replaceRow != null && state.focusAgainIn == FindField.REPLACE
    val field = if (replaceAgain) replaceFocusRequester else focusRequester
    field.requestFocus()
    // That can have been the old field: the new one is there after the bar's layout.
    withFrameNanos {}
    field.requestWhenShown()
  }
  fun Modifier.notesFocus(field: FindField) = onFocusChanged {
    if (it.hasFocus) state.focusedField = field
    else if (state.focusedField == field) state.focusedField = null
  }
  val border = Islands.separator
  Row(
    modifier
      .fillMaxWidth()
      // SelectAllAction.getShortcut: the action's own and ⌥Enter; FindAllAction's is Find Usages'.
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val actionIds = keyStrokeOf(event)?.let { KeymapShortcuts.actionIdsFor(it) }.orEmpty()
        val run =
          if ((event.key == Key.Enter && event.isAltPressed) || SELECT_ALL in actionIds)
            onSelectAll.takeIf { matchCount > 0 }
          else if (FIND_USAGES in actionIds) onOpenInWindow.takeIf { matchCount > 0 }
          else onToggleInSelection.takeIf { inSelectionAction(state.replaceOpen) in actionIds }
        run?.invoke()
        run != null
      }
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
      // `IslandsUICustomization.searchReplaceEmptyTopSpace`.
      .padding(top = if (LocalTabsAreAbove.current) 0.dp else 6.dp)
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
      val notFound = options.query.isNotEmpty() && matchCount == 0 && !noSelection
      // ApplicationBundle's editorsearch.current.cursor.position and editorsearch.matches.
      val status =
        when {
          badPattern != null -> badPattern.message
          options.query.isEmpty() -> ""
          noSelection -> IdeateBundle.message("find.no.selection")
          currentMatch >= 0 -> "${currentMatch + 1}/$matchCount"
          else -> if (matchCount == 1) "1 result" else "$matchCount results"
        }
      val statusRow: @Composable () -> Unit = {
        Row(
          Modifier.heightIn(min = FindBarLook.fieldHeight),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // StatusTextAction: small and grey, centred in the room of "9888 results".
          BasicText(
            status,
            Modifier.padding(horizontal = 6.dp).widthIn(min = FindBarLook.statusWidth),
            style =
              LocalClientFonts.current
                .label(
                  if (badPattern != null || notFound) Islands.textError else Islands.textSecondary,
                )
                .copy(fontSize = 11.sp, textAlign = TextAlign.Center),
            maxLines = 1,
          )
          IconButton("expui/general/up.svg", "Previous Occurrence", { onStep(false) })
          IconButton("expui/general/down.svg", "Next Occurrence", { onStep(true) })
          if (onToggleInSelection != null) {
            FindMenu(
              "expui/general/filter.svg",
              IdeateBundle.message("find.filter"),
              filterEntries(state, onToggleInSelection),
              badge = state.inSelection || options.context != SearchContext.ANYWHERE,
            )
            FindMenu(
              "expui/general/moreVertical.svg",
              IdeateBundle.message("find.more"),
              moreEntries(
                onSelectAll.takeIf { matchCount > 0 },
                onOpenInWindow.takeIf { matchCount > 0 },
                onScrollToResults,
              ),
            )
          }
        }
      }
      // In a narrow bar the editor's four buttons would leave the field no room.
      val statusBeside = buttonsBeside || onToggleInSelection == null
      Column(verticalArrangement = Arrangement.spacedBy(FindBarLook.rowGap)) {
        // The fields take what the status and the arrows leave, at most 400. Their box has the
        // weight: SearchTextField hands its modifier to the text field inside, where a weight does
        // nothing.
        Row(verticalAlignment = Alignment.Top) {
          Column(
            Modifier.weight(1f, fill = !statusBeside).widthIn(max = 400.dp),
            verticalArrangement = Arrangement.spacedBy(FindBarLook.rowGap),
          ) {
            // A new field for each ⌘F or ⌘R: SwitchToFind and SwitchToReplace select its text.
            key(state.focusRequests) {
              SearchField(
                state,
                badPattern != null || notFound,
                Modifier.focusRequester(focusRequester)
                  .notesFocus(FindField.SEARCH)
                  .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || isNewLineStroke(event))
                      return@onPreviewKeyEvent false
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
                placeholder =
                  if (onToggleInSelection == null) "" else searchHint(state, manyLinesSelected),
                newLines = onToggleInSelection != null,
              )
            }
            if (replaceRow != null)
              ReplaceField(
                state,
                Modifier.focusRequester(replaceFocusRequester)
                  .notesFocus(FindField.REPLACE)
                  .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || isNewLineStroke(event))
                      return@onPreviewKeyEvent false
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
            if (statusBeside) statusRow()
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
        if (!statusBeside) statusRow()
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
  placeholder: String,
  newLines: Boolean,
) {
  val options = state.options
  SearchTextField(
    options.query,
    { state.options = options.copy(query = it) },
    modifier,
    placeholder = placeholder,
    history = history,
    onSubmit = onSubmit,
    selectAllAtStart = state.focusAgainIn == null,
    error = error,
    newLines = newLines,
    trailing = {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
    newLines = true,
    trailing = {
      FieldToggle("preserveCase", IdeateBundle.message("find.preserve.case"), state.preserveCase) {
        state.preserveCase = !state.preserveCase
      }
    },
  )
}

/** A toggle inside a field, e.g. Cc. */
@Composable
internal fun FieldToggle(icon: String, name: String, on: Boolean, onToggle: () -> Unit) {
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

/** A button of the bar that opens a menu: [icon] with IntelliJ's live dot when [badge]. */
@Composable
internal fun FindMenu(
  icon: String,
  name: String,
  entries: List<MenuEntry>,
  badge: Boolean = false,
) {
  var open by remember { mutableStateOf(false) }
  Box {
    HelpTooltip(name, TooltipAlignment.BOTTOM) {
      IconButton(icon, name, { open = true }, Modifier.liveBadge(badge), selected = open)
    }
    if (open) DropDownMenu(entries, beside = false) { open = false }
  }
}

/** ShowFilterPopupGroup: Search In Selection, then the Search Scope, one of which is on. */
internal fun filterEntries(state: FindBarState, onToggleInSelection: () -> Unit): List<MenuEntry> =
  listOf(
    inSelectionItem(state, onToggleInSelection),
    MenuHeading(IdeateBundle.message("find.scope")),
  ) + contextEntries(state.options.context) { state.options = state.options.copy(context = it) }

/** Search In Selection in the bar's filter menu and, while the bar is open, in the main menu. */
internal fun inSelectionItem(state: FindBarState, onToggleInSelection: () -> Unit) =
  MenuItem(
    IdeateBundle.message("find.in.selection"),
    inSelectionAction(state.replaceOpen)?.let(ActionMenus::shortcutText),
    checked = state.inSelection,
    onClick = onToggleInSelection,
  )

/**
 * `ToggleFindInSelectionAction.getShortcut`: the action whose shortcut toggles Search In Selection
 * in the bar; with the replace row that is Replace. None in the Emacs keymaps.
 */
internal fun inSelectionAction(replaceOpen: Boolean): String? =
  when {
    KeymapManager.isEmacsKeymap() -> null
    replaceOpen -> "Replace"
    else -> "ToggleFindInSelection"
  }

/**
 * The empty field's text (`EditorSearchSession.getEmptyText`): "Search", or the first two toggles
 * that are on, e.g. "match case and regex"; with Search In Selection, that.
 */
internal fun searchHint(state: FindBarState, manyLinesSelected: Boolean): String {
  if (state.inSelection) {
    val shortcut =
      inSelectionAction(state.replaceOpen)
        .takeIf { manyLinesSelected }
        ?.let {
          ActionMenus.shortcutText(it)
        }
    return if (shortcut == null) IdeateBundle.message("find.in.selection.hint")
    else IdeateBundle.message("find.in.selection.hint.shortcut", shortcut)
  }
  val options = state.options
  val on =
    listOfNotNull(
        "search.everywhere.match.case".takeIf { options.matchCase },
        "search.everywhere.words".takeIf { options.wholeWords },
        "search.everywhere.regex".takeIf { options.regex },
      )
      .map { IdeateBundle.message(it).lowercase() }
  return when (on.size) {
    0 -> IdeateBundle.message("search.field.placeholder")
    1 -> on[0]
    else -> IdeateBundle.message("find.hint.options", on[0], on[1])
  }
}

/** The search contexts with [selected] ticked, also the filter of Find in Files. */
internal fun contextEntries(
  selected: SearchContext,
  onSelect: (SearchContext) -> Unit,
): List<MenuEntry> {
  fun scope(label: String, context: SearchContext) =
    MenuItem(label, checked = selected == context) { onSelect(context) }
  return listOf(
    scope(IdeateBundle.message("find.scope.anywhere"), SearchContext.ANYWHERE),
    scope(IdeateBundle.message("find.scope.comments"), SearchContext.IN_COMMENTS),
    scope(IdeateBundle.message("find.scope.literals"), SearchContext.IN_STRING_LITERALS),
    scope(IdeateBundle.message("find.scope.except.comments"), SearchContext.EXCEPT_COMMENTS),
    scope(IdeateBundle.message("find.scope.except.literals"), SearchContext.EXCEPT_STRING_LITERALS),
    scope(
      IdeateBundle.message("find.scope.except.both"),
      SearchContext.EXCEPT_COMMENTS_AND_STRING_LITERALS,
    ),
  )
}

/**
 * EditorSearchSession.createMoreGroup; what can't be done now is grey. The first item has the
 * shortcut of Find Usages (`FindAllAction.getShortcut`).
 */
internal fun moreEntries(
  onSelectAll: (() -> Unit)?,
  onOpenInWindow: (() -> Unit)?,
  onScrollToResults: (Boolean) -> Unit,
): List<MenuEntry> =
  listOf(
    MenuItem(
      IdeateBundle.message("find.open.in.window"),
      ActionMenus.shortcutText(FIND_USAGES),
      enabled = onOpenInWindow != null,
      onClick = onOpenInWindow ?: {},
    ),
    MenuHeading(IdeateBundle.message("find.multiple.cursors")),
    MenuItem(
      IdeateBundle.message("find.select.all"),
      ActionMenus.shortcutText(SELECT_ALL),
      enabled = onSelectAll != null,
      onClick = onSelectAll ?: {},
    ),
    MenuSeparator,
    scrollToResultsItem(onScrollToResults),
  )

/** Scroll to Results During Typing in the bar's ⋮ menu and in the main menu. */
internal fun scrollToResultsItem(save: (Boolean) -> Unit) =
  MenuItem(
    IdeateBundle.message("find.scroll.to.results"),
    ActionMenus.shortcutText("ToggleScrollToResultsDuringTypingAction"),
    checked = scrollToResults,
  ) {
    scrollToResults = !scrollToResults
    save(scrollToResults)
  }

private const val SELECT_ALL = "SelectAllOccurrences"
private const val FIND_USAGES = "FindUsages"

private object FindBarLook {
  /** Between the find row and the replace row: rows of 34 with fields of 28 (JetBrains Client). */
  val rowGap = 6.dp
  val fieldHeight = 28.dp
  val statusWidth = 65.dp
  /** A field of 200, the three buttons (229) and the gaps. */
  val buttonsBesideFrom = 440.dp
}
