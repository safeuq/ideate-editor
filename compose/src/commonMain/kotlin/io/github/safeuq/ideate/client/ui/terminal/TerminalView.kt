package io.github.safeuq.ideate.client.ui.terminal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.areAnyPressed
import androidx.compose.ui.input.pointer.isCtrlPressed as isPointerCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed as isPointerMetaPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import com.jediterm.core.input.InputEvent
import com.jediterm.core.input.KeyEvent as TerminalKey
import com.jediterm.core.input.MouseEvent
import com.jediterm.core.input.MouseWheelEvent
import com.jetbrains.rd.ide.model.KeyStrokeModel
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.EditorFont
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.TextEffect
import io.github.safeuq.ideate.client.session.TextStyle as SchemeTextStyle
import io.github.safeuq.ideate.client.session.terminal.TerminalCursorShape
import io.github.safeuq.ideate.client.session.terminal.TerminalFileUrl
import io.github.safeuq.ideate.client.session.terminal.TerminalHyperlink
import io.github.safeuq.ideate.client.session.terminal.TerminalKeyInput
import io.github.safeuq.ideate.client.session.terminal.TerminalLinkSpan
import io.github.safeuq.ideate.client.session.terminal.TerminalPaint
import io.github.safeuq.ideate.client.session.terminal.TerminalRun
import io.github.safeuq.ideate.client.session.terminal.TerminalScreen
import io.github.safeuq.ideate.client.session.terminal.TerminalTabState
import io.github.safeuq.ideate.client.session.terminal.terminalFileUrl
import io.github.safeuq.ideate.client.session.terminal.terminalLinkSpans
import io.github.safeuq.ideate.client.session.terminal.terminalLogicalLineAt
import io.github.safeuq.ideate.client.session.terminal.terminalLogicalLines
import io.github.safeuq.ideate.client.session.terminal.terminalShownLinkSpans
import io.github.safeuq.ideate.client.ui.ContextMenuArea
import io.github.safeuq.ideate.client.ui.EditorLineMetrics
import io.github.safeuq.ideate.client.ui.EditorTextTarget
import io.github.safeuq.ideate.client.ui.FindBar
import io.github.safeuq.ideate.client.ui.FindBarState
import io.github.safeuq.ideate.client.ui.FindResult
import io.github.safeuq.ideate.client.ui.IS_MAC
import io.github.safeuq.ideate.client.ui.LocalBeep
import io.github.safeuq.ideate.client.ui.LocalEditorTextInput
import io.github.safeuq.ideate.client.ui.MenuEntry
import io.github.safeuq.ideate.client.ui.MenuItem
import io.github.safeuq.ideate.client.ui.MenuSeparator
import io.github.safeuq.ideate.client.ui.SelectedPart
import io.github.safeuq.ideate.client.ui.SelectedRow
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.PopupPlacement
import io.github.safeuq.ideate.client.ui.component.TooltipPanel
import io.github.safeuq.ideate.client.ui.component.ownsClipboard
import io.github.safeuq.ideate.client.ui.drawSelectedRow
import io.github.safeuq.ideate.client.ui.drawTextEffect
import io.github.safeuq.ideate.client.ui.editorPointerIcon
import io.github.safeuq.ideate.client.ui.findAll
import io.github.safeuq.ideate.client.ui.findBarOpenQuery
import io.github.safeuq.ideate.client.ui.keymap.KeyStrokeText
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.selectionBackground
import io.github.safeuq.ideate.client.ui.textTop
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.caretBlinking
import io.github.safeuq.ideate.client.ui.theme.ligatureFeatures
import io.github.safeuq.ideate.client.ui.theme.ligatures
import io.github.safeuq.ideate.client.ui.theme.terminalFont
import io.github.safeuq.ideate.client.ui.theme.terminalOptions
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a terminal view asks of the session. */
class TerminalActions(
  /** The grid is now this many columns and rows; the shell must be told. */
  val resize: (columns: Int, rows: Int) -> Unit,
  /** Paste this text, wrapped as the program asked for (bracketed paste, spec 2.6). */
  val paste: (String) -> Unit,
  val clearBuffer: () -> Unit,
  /** New Tab; null where it is off (a terminal in the editor), so the key goes on. */
  val newTab: (() -> Unit)?,
  val closeTab: () -> Unit,
  /** Follow the link with this id (`handleHyperlinkClick`). */
  val followLink: (Long) -> Unit,
  /**
   * The mouse is over this logical line (absolute, see `terminalLogicalLineAt`), or over no text;
   * its invisible links are asked for (`FrontendInvisibleHyperlinksProcessing`).
   */
  val hoverLine: (Long?) -> Unit = {},
  /**
   * Send a mouse event at a screen cell (column, row, both 0-based) to the program as a report
   * (`TerminalTab.mouseReport`), given IntelliJ's "Mouse reporting" setting; true when sent.
   */
  val mouseReport: (event: MouseEvent, column: Int, row: Int, reporting: Boolean) -> Boolean =
    { _, _, _, _ ->
      false
    },
  /** The backend's menu items for the link with this id (`Terminal.HyperlinkContextMenu`). */
  val linkMenu: (Long, (List<MenuEntry>) -> Unit) -> Unit = { _, result -> result(emptyList()) },
  /** Open the backend's file an OSC 8 `file:` link names (`UrlFilter.FileUrlHyperlinkInfo`). */
  val openFile: (TerminalFileUrl) -> Unit = {},
  /** Show List of Tabs (`ShowContent`); false when it is off (one tab), so the key goes on. */
  val showTabList: () -> Boolean = { false },
  /** Open as Editor Tab; null for a terminal in the editor. */
  val openInEditor: (() -> Unit)? = null,
  /** Runs one of the window's split actions (`TW.*`); false when it is off. */
  val splitAction: (String) -> Boolean = { false },
)

/** A cell: [row] counts from the first history line, [column] from the left. */
internal data class Cell(val row: Int, val column: Int) : Comparable<Cell> {
  override fun compareTo(other: Cell) = compareValuesBy(this, other, { it.row }, { it.column })
}

/** Where a terminal is scrolled to, for as long as its tab is open, also while it isn't shown. */
class TerminalPlace {
  /** How far the view is scrolled up from the end, in px; 0 follows the newest line. */
  var distanceFromBottom by mutableFloatStateOf(0f)

  /** The lines there were when it was last shown; null before that. */
  var knownLines: Int? = null
}

/**
 * One terminal (spec 2.3 to 2.7), drawn from [tab]'s snapshot with a small renderer of its own: a
 * cell grid in the editor font, 6 dp of space above the first line and below the last, 13 dp before
 * the text (see [LEFT_INSET]), lines cut at the grid's width (JediTerm already did that), no marks
 * at the cut. The columns and rows follow the view's size; each change goes to [actions] (`stty
 * size` then prints them).
 *
 * The cursor (spec 2.5): focused, a filled cell with the character under it in the background
 * color; not focused, an outline; underline and bar are 2 dp. It blinks while focused and the
 * program asked for a blinking one, at the editor's "Caret blinking (ms)" ([caretBlinking]), as
 * Reworked's `TerminalCursorPainter` uses `caretBlinkPeriod`.
 *
 * Find (⌘F, Terminal.Find): the editor's [FindBar] in the top-right corner, as
 * `TerminalSearchSession` (see [terminalMatches]).
 *
 * Links ([TerminalTabState.links]) are drawn and followed as `EditorTextDecorationApplier` does for
 * visible links: the link's style or `HYPERLINK_ATTRIBUTES`, its hovered style under the pointer
 * with a hand, and a click follows it; the last one followed takes its followed style or
 * `FOLLOWED_HYPERLINK_ATTRIBUTES`.
 *
 * Mouse: a drag selects text; a right click or a long press opens [terminalContextMenu]. ponytail:
 * programs can't ask for mouse reports (vim's mouse, htop) yet.
 */
@Composable
fun TerminalView(
  tab: TerminalTabState,
  scheme: EditorScheme,
  input: TerminalKeyInput,
  actions: TerminalActions,
  focus: TerminalFocus,
  modifier: Modifier = Modifier,
  /** Whether the terminal takes the keyboard focus when it comes on screen. */
  takesFocus: Boolean = true,
  place: TerminalPlace = remember { TerminalPlace() },
) {
  val fonts = LocalClientFonts.current
  val density = LocalDensity.current
  val measurer = rememberTextMeasurer(cacheSize = 1024)
  val clipboard = LocalClipboardManager.current
  val palette = remember(scheme) { TerminalPalette(scheme) }
  val useLigatures = ligatures.terminal
  val baseStyle =
    remember(fonts, palette, useLigatures, terminalFont) {
      TextStyle(
        fontFamily = fonts.family(terminalFont),
        fontSize = terminalFont.size.sp,
        color = Color(palette.foreground),
        fontFeatureSettings = ligatureFeatures(useLigatures),
      )
    }
  // The pointer handlers below keep running across compositions (`pointerInput(tab.id)` restarts
  // only for another tab), so what changes while a tab is shown is read through
  // `rememberUpdatedState`: the metrics, the screen and the links (#500).
  // IntelliJ's terminal output is an editor at the terminal's line spacing (rows 166, 169).
  val metrics by
    rememberUpdatedState(
      remember(baseStyle, density, terminalFont) {
        val sample = measurer.measure("0".repeat(100), baseStyle)
        val glyphWidth = sample.size.width / 100f
        val (cellWidth, _) = cellMetricsWidths(glyphWidth, terminalFont.columnSpacing)
        val (lineHeight, baseline) = terminalLine(terminalFont, density.density)
        CellMetrics(glyphWidth, cellWidth, lineHeight, baseline)
      },
    )
  val inset = with(density) { VERTICAL_INSET.toPx() }
  val leftInset = with(density) { LEFT_INSET.toPx() }

  val screen by rememberUpdatedState(tab.screen)
  var viewport by remember { mutableStateOf(IntSize.Zero) }
  var focused by remember { mutableStateOf(false) }
  var blinkOn by remember { mutableStateOf(true) }
  var selection by remember { mutableStateOf<Pair<Cell, Cell>?>(null) }
  val focusRequester = remember { FocusRequester() }

  fun contentHeight() =
    screen.lines.size * metrics.lineHeight + if (screen.alternate) 0f else 2 * inset

  fun maxTop() = (contentHeight() - viewport.height).coerceAtLeast(0f)

  fun top() = if (screen.alternate) 0f else (maxTop() - place.distanceFromBottom).coerceAtLeast(0f)

  fun topInset() = if (screen.alternate) 0f else inset

  // New lines under a view scrolled up must not move what it shows.
  LaunchedEffect(screen.lines.size) {
    val added = screen.lines.size - (place.knownLines ?: screen.lines.size)
    if (place.distanceFromBottom > 0f && added > 0)
      place.distanceFromBottom += added * metrics.lineHeight
    place.knownLines = screen.lines.size
  }

  // The grid follows the size: width ÷ cell width columns, height ÷ line height rows. The same grid
  // in the alternate buffer, so a full-screen program doesn't resize the shell on entering.
  val columns = terminalColumns(viewport.width.toFloat(), leftInset, metrics.cellWidth)
  val rows = terminalRows(viewport.height.toFloat(), metrics.lineHeight)
  LaunchedEffect(tab.id, actions, columns, rows) {
    if (columns >= 2 && rows >= 1) actions.resize(columns, rows)
  }

  LaunchedEffect(tab.id) { if (takesFocus) focusRequester.requestFocus() }
  LaunchedEffect(focused, screen.cursor, caretBlinking.periodMillis) {
    blinkOn = true
    while (focused && screen.cursor.blinking) {
      delay(caretBlinking.periodMillis)
      blinkOn = !blinkOn
    }
  }

  // Links: where they are on the rows, the one under the pointer and the one followed last.
  val linkSpans by
    rememberUpdatedState(remember(screen, tab.links) { terminalShownLinkSpans(screen, tab.links) })
  val highlightingSpans =
    remember(screen, tab.highlightings) {
      terminalLinkSpans(screen, tab.highlightings).groupBy { it.row }
    }
  var hoveredLink by remember(tab.id) { mutableStateOf<TerminalHyperlink?>(null) }
  var hoveredLine by remember(tab.id) { mutableStateOf<Long?>(null) }
  var followedLink by remember(tab.id) { mutableStateOf<Long?>(null) }
  // Cmd on macOS, else Ctrl, held at the last pointer event: `EditorMouseEvent.isCtrlPressed`.
  var ctrlHeld by remember { mutableStateOf(false) }
  val uriHandler = LocalUriHandler.current
  // The backend link a context menu was opened on, and its items once the backend sent them.
  var menuLinkId by remember(tab.id) { mutableStateOf<Long?>(null) }
  var linkMenuEntries by remember(tab.id) { mutableStateOf<List<MenuEntry>?>(null) }
  // The "Open ⌘Click" hint of a plain click on an invisible link (`InvisibleHyperlinkHintManager`):
  // the link and the clicked character's top left, and the wait before it shows.
  var linkHint by remember(tab.id) { mutableStateOf<Pair<TerminalHyperlink, Offset>?>(null) }
  var linkHintWait by remember(tab.id) { mutableStateOf<Job?>(null) }
  // An OSC 8 link's URI tooltip (`installOsc8HyperlinksProcessing`): where the pointer rested.
  var uriTooltipAt by remember(tab.id) { mutableStateOf<Offset?>(null) }
  var pointerAt by remember(tab.id) { mutableStateOf(Offset.Zero) }
  val scope = rememberCoroutineScope()

  fun closeLinkHint() {
    linkHintWait?.cancel()
    linkHint = null
  }

  // A Cmd-click on an invisible link, or "Open" in its hint: an OSC 8 target opens here, a
  // backend link is followed by the backend.
  fun openInvisibleLink(link: TerminalHyperlink) {
    val uri = link.uri
    if (uri == null) actions.followLink(link.id)
    else terminalFileUrl(uri)?.let(actions.openFile) ?: uriHandler.openUri(uri)
  }

  LaunchedEffect(hoveredLink) {
    uriTooltipAt = null
    if (hoveredLink?.uri == null) return@LaunchedEffect
    delay(URI_TOOLTIP_DELAY_MS)
    uriTooltipAt = pointerAt
  }

  fun linkAt(position: Offset): TerminalHyperlink? {
    val row = floor((position.y + top() - topInset()) / metrics.lineHeight).toInt()
    val column = floor((position.x - leftInset) / metrics.cellWidth).toInt()
    return linkSpans[row]?.firstOrNull { column in it.start until it.end }?.link
  }

  fun linkStyle(link: TerminalHyperlink): SchemeTextStyle =
    when {
      // An OSC 8 link, or one found for the hovered line, is invisible
      // (`EditorHyperlinkInteraction.calcHoveredLinkAttrs`): plain until hovered, then
      // `getDefaultHoveredLinkAttrs`, or the link style while Cmd is held.
      link.invisible ->
        when {
          link.id != hoveredLink?.id -> SchemeTextStyle()
          ctrlHeld -> scheme.style(listOf(listOf("HYPERLINK_ATTRIBUTES")))
          else -> invisibleLinkHoverStyle(palette.foreground, dark = LafManager.currentTheme.isDark)
        }
      link.id == followedLink ->
        scheme.style(listOf(link.followedStyle.orEmpty() + "FOLLOWED_HYPERLINK_ATTRIBUTES"))
      link.id == hoveredLink?.id && link.hoveredStyle != null ->
        scheme.style(listOf(link.hoveredStyle))
      else -> scheme.style(listOf(link.style.orEmpty() + "HYPERLINK_ATTRIBUTES"))
    }

  fun cellAt(position: Offset): Cell {
    val row = ((position.y + top() - topInset()) / metrics.lineHeight).toInt()
    val column = ((position.x - leftInset) / metrics.cellWidth).toInt()
    return Cell(
      row.coerceIn(0, (screen.lines.size - 1).coerceAtLeast(0)),
      column.coerceIn(0, (screen.columns - 1).coerceAtLeast(0)),
    )
  }

  fun selectedText(): String {
    val (first, second) = selection ?: return ""
    return terminalSelectedText(screen, first, second)
  }

  fun copy() {
    selectedText().takeIf { it.isNotEmpty() }?.let { clipboard.setText(AnnotatedString(it)) }
  }

  // CopyOnSelectionHandler: each new selection is copied while the terminal has the focus.
  // shortcut: no X primary selection (IntelliJ's copyOnSelect() is always on where it exists).
  LaunchedEffect(selection) { if (terminalOptions.copyOnSelection && focused) copy() }

  // TerminalSessionController: each BEL beeps when "Audible bell" is on. A tab opened or shown
  // again starts from its count, so old bells don't ring.
  val beep = LocalBeep.current
  var bellsHeard by remember(tab.id) { mutableStateOf(tab.bells) }
  LaunchedEffect(tab.bells) {
    if (tab.bells > bellsHeard && terminalOptions.audibleBell) beep()
    bellsHeard = tab.bells
  }

  fun paste() {
    clipboard.getText()?.text?.takeIf { it.isNotEmpty() }?.let(actions.paste)
  }

  fun selectAll() {
    selection =
      Cell(0, 0) to
        Cell((screen.lines.size - 1).coerceAtLeast(0), (screen.columns - 1).coerceAtLeast(0))
  }

  // Find (TerminalSearchSession): its own query per tab, the matches of the last search.
  val find = remember(tab.id) { FindBarState() }
  var matches by remember(tab.id) { mutableStateOf(emptyList<TerminalMatch>()) }
  var currentMatch by remember(tab.id) { mutableIntStateOf(-1) }
  var refocusAfterFind by remember { mutableIntStateOf(0) }
  LaunchedEffect(refocusAfterFind) { if (refocusAfterFind > 0) focusRequester.requestFocus() }

  fun showMatch(index: Int) {
    val match = matches.getOrNull(index) ?: return
    currentMatch = index
    val lineTop = topInset() + match.row * metrics.lineHeight
    val newTop =
      terminalTopToShow(top(), lineTop, metrics.lineHeight, viewport.height.toFloat(), maxTop())
    if (!screen.alternate) place.distanceFromBottom = maxTop() - newTop
  }

  fun findStep(forward: Boolean) {
    if (matches.isEmpty()) return
    val size = matches.size
    showMatch(if (forward) (currentMatch + 1).mod(size) else (currentMatch - 1).mod(size))
  }

  // Opens with the one-line selection, else this tab's last query (FindUtil.configureFindModel).
  fun openFind() {
    find.options = find.options.copy(query = findBarOpenQuery(selectedText(), find.options.query))
    find.searched = null
    find.open = true
    find.focusRequests++
  }

  // Search again 100 ms after the query, a toggle or the screen changes; a new query shows its
  // first match (firstTerminalMatch), new output keeps the one shown.
  LaunchedEffect(find, find.open, find.options, screen.lines) {
    if (!find.open) return@LaunchedEffect
    delay(100)
    val options = find.options
    val lines = terminalLogicalLines(screen)
    val result = withContext(Dispatchers.Default) { findAll(terminalSearchText(lines), options) }
    find.result = result
    matches = terminalMatches(screen, lines, (result as? FindResult.Matches)?.ranges.orEmpty())
    if (find.searched == options) {
      currentMatch = currentMatch.coerceAtMost(matches.lastIndex)
      return@LaunchedEffect
    }
    find.searched = options
    val topRow = ((top() - topInset()) / metrics.lineHeight).toInt()
    currentMatch = -1
    showMatch(firstTerminalMatch(matches, topRow))
  }

  // Typing brings the view back to the end (spec 2.6).
  fun typed(send: () -> Unit) {
    place.distanceFromBottom = 0f
    selection = null
    send()
  }

  // The soft keyboard's side (Android): what it commits is typed as it is. The local functions are
  // reached through these, since the object's own members share their names.
  val copySelection = { copy() }
  val pasteFromClipboard = { paste() }
  val selectEverything = { selectAll() }
  val selectedTextNow = { selectedText() }
  // The ⌘ commands, for the hardware ⌘ key and the keyboard bar's sticky ⌘: C copy, V paste, A
  // select all, K clear buffer. False for any other letter.
  fun command(letter: Char): Boolean {
    when (letter.lowercaseChar()) {
      'c' -> copy()
      'v' -> typed(::paste)
      'a' -> selectAll()
      'k' -> actions.clearBuffer()
      else -> return false
    }
    return true
  }
  SideEffect { input.onCommand = ::command }

  val keyboardTarget =
    object : EditorTextTarget {
      // typed() would drop the selection before ⌘C could copy it.
      override fun type(character: Char) =
        if (input.meta) input.type(character) else typed { input.type(character) }

      override fun enter() = typed { input.key(TerminalKey.VK_ENTER) }

      override fun backspace() = typed { input.key(TerminalKey.VK_BACK_SPACE) }

      override fun delete() = typed { input.key(TerminalKey.VK_DELETE) }

      // A word or a clip the keyboard commits at once; not a paste the user asked for.
      override fun paste(text: String) = typed { input.text(text) }

      override fun pasteClipboard() = pasteFromClipboard()

      override fun copy() = copySelection()

      override fun cut() = copySelection()

      override fun selectAll() = selectEverything()

      // A shell has no text around the caret to read back; the keyboard just types.
      override fun textBeforeCaret(count: Int) = ""

      override fun textAfterCaret(count: Int) = ""

      override fun selectedText() = selectedTextNow()
    }

  fun pageLines() = terminalPageLines(viewport.height.toFloat(), metrics.lineHeight)

  fun scrollByLines(lines: Int) {
    val newTop = terminalTopAfterLines(top(), lines, topInset(), metrics.lineHeight, maxTop())
    place.distanceFromBottom = maxTop() - newTop
  }

  /**
   * The terminal's own actions for a key the keymap gives them; false for an id it doesn't run
   * here. Copy without a selection is off, as `TerminalCopyTextAction` is, so Ctrl+C stays the
   * interrupt where the keymap also makes it Copy.
   */
  fun performTerminalAction(actionId: String): Boolean {
    when (actionId) {
      "Terminal.CopySelectedText" -> if (selection == null) return false else copy()
      "Terminal.Paste" -> typed(::paste)
      "Terminal.SelectAll" -> selectAll()
      "Terminal.ClearBuffer" -> actions.clearBuffer()
      "Terminal.Find" -> openFind()
      "Terminal.NewTab" -> actions.newTab?.invoke() ?: return false
      "MoveToolWindowTabToEditorAction" -> actions.openInEditor?.invoke() ?: return false
      "Terminal.CloseTab" -> actions.closeTab()
      "ShowContent" -> if (!actions.showTabList()) return false
      in SPLIT_ACTION_IDS -> if (!actions.splitAction(actionId)) return false
      // Off in the alternate screen (`isOutputModelEditor`): the key then goes to the program.
      "Terminal.LineUp" -> if (screen.alternate) return false else scrollByLines(-1)
      "Terminal.LineDown" -> if (screen.alternate) return false else scrollByLines(1)
      "Terminal.PageUp" -> if (screen.alternate) return false else scrollByLines(-pageLines())
      "Terminal.PageDown" -> if (screen.alternate) return false else scrollByLines(pageLines())
      else -> return false
    }
    return true
  }

  fun onKey(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val key = event.key
    // HIDE_BY_ANY_KEY: IntelliJ closes the hint when a key runs an action or moves the caret, which
    // a modifier alone (the Cmd of a Cmd-click) doesn't.
    if (key !in MODIFIER_KEYS) closeLinkHint()
    // Select All stays ⌘A on the Mac and Ctrl+Shift+A elsewhere, as before keymaps.
    val selectAllKey =
      if (IS_MAC) event.isMetaPressed else event.isCtrlPressed && event.isShiftPressed
    if (selectAllKey && key == Key.A) return command('a')
    // A second stroke the window's dispatcher waits for is its own.
    if (KeymapDispatcher.isWaiting()) return false
    // IntelliJ's TerminalEventDispatcher: only the allowed actions' shortcuts are the IDE's; every
    // other key goes to the shell.
    val stroke = keyStrokeOf(event)
    if (stroke != null) {
      val allowed = { actionId: String -> isAllowedInTerminal(actionId, stroke) }
      val ids = KeymapShortcuts.actionIdsFor(stroke).filter(allowed)
      if (ids.any(::performTerminalAction)) return true
      // The other allowed actions go up to the window's dispatcher.
      if (ids.any { it !in TERMINAL_OWN_ACTION_IDS }) return false
      if (ids.isEmpty() && KeymapShortcuts.hasSecondStroke(stroke, allowed)) return false
    }
    if (event.isMetaPressed) return true
    var modifiers = 0
    if (event.isShiftPressed) modifiers = modifiers or InputEvent.SHIFT_DOWN_MASK
    if (event.isCtrlPressed) modifiers = modifiers or InputEvent.CTRL_DOWN_MASK
    if (event.isAltPressed) modifiers = modifiers or InputEvent.ALT_DOWN_MASK
    terminalKeyCode(key)?.let { keyCode ->
      typed { input.key(keyCode, modifiers) }
      return true
    }
    // Ctrl+letter from the key, not the character: the character can be missing (a synthetic
    // event) or already a control character.
    if (event.isCtrlPressed && !event.isAltPressed) {
      val letter = CONTROL_LETTER_KEYS.indexOf(key)
      if (letter >= 0) {
        typed { input.text((letter + 1).toChar().toString()) }
        return true
      }
    }
    val text =
      TerminalKeyInput.typedText(event.utf16CodePoint, event.isCtrlPressed, event.isAltPressed)
        ?: return false
    typed { input.text(text) }
    return true
  }

  val fieldBackground = Color(palette.background)
  val windowInfo = LocalWindowInfo.current
  // TerminalSearchPresentation: BlockTerminalColors' search entries, the editor's when missing.
  val (matchStyle, currentMatchStyle) =
    remember(scheme) {
      fun style(vararg keys: String) = scheme.style(listOf(keys.toList()))
      style("BLOCK_TERMINAL_SEARCH_ENTRY", "TEXT_SEARCH_RESULT_ATTRIBUTES") to
        style("BLOCK_TERMINAL_CURRENT_SEARCH_ENTRY", "SEARCH_RESULT_ATTRIBUTES")
    }
  val shownMatches =
    remember(find.open, matches) {
      if (!find.open) emptyMap()
      else
        matches
          .withIndex()
          .flatMap { (index, match) ->
            match.perRow().map { IndexedValue(index, it) }
          }
          .groupBy { it.value.row }
    }
  val scrollState = rememberScrollableState { delta ->
    // HintManager.HIDE_BY_SCROLLING.
    closeLinkHint()
    val before = place.distanceFromBottom
    place.distanceFromBottom = (place.distanceFromBottom + delta).coerceIn(0f, maxTop())
    place.distanceFromBottom - before
  }

  Box(modifier.fillMaxSize()) {
    ContextMenuArea(
      entries = {
        val local =
          terminalContextMenu(selection != null, screen.alternate) { performTerminalAction(it) }
        withLinkMenu(local, onLink = menuLinkId != null, linkMenuEntries)
      },
      onOpen = { position, byTouch ->
        if (!byTouch) focusRequester.requestFocus()
        linkMenuEntries = null
        menuLinkId = linkAt(position)?.takeIf { it.uri == null }?.id
        menuLinkId?.let { link -> actions.linkMenu(link) { linkMenuEntries = it } }
      },
      modifier = Modifier.fillMaxSize().background(fieldBackground).onSizeChanged { viewport = it },
    ) {
      Canvas(
        Modifier.fillMaxSize()
          .clipToBounds()
          .scrollable(scrollState, Orientation.Vertical, enabled = !screen.alternate)
          .focusRequester(focusRequester)
          .onFocusChanged {
            focused = it.hasFocus
            if (focused) focus.focused = input
            else if (focus.focused === input) focus.focused = null
          }
          .ownsClipboard(cut = null, copy = copySelection, paste = pasteFromClipboard)
          .then(LocalEditorTextInput.current(keyboardTarget))
          .focusable()
          .onPreviewKeyEvent(::onKey)
          // An invisible link shows the hand only while Cmd is held (`linkHovered`).
          .pointerHoverIcon(
            editorPointerIcon(
              hand = hoveredLink?.let { !it.invisible || ctrlHeld } == true,
              overGutter = false,
            ),
          )
          .pointerInput(tab.id) {
            // TerminalMouseEventsHandlerImpl: a mouse event goes to the program first when it
            // asked for reports; then the view doesn't select or scroll with it. The Initial pass
            // runs before the selection, tap and scroll handlers. As there, the link handler
            // (`EditorTextDecorationApplierImpl`, `consumeOnlyOnCtrlClick`) goes first: with Cmd
            // (Ctrl) held over a link, press, drag and release are the link's; a plain click on a
            // visible link follows it and is reported too.
            awaitPointerEventScope {
              // The button pressed last, kept for its drags and its release as AWT reports them.
              var pressedButton = -1
              var pressedAt: Offset? = null
              while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.first()
                if (change.type != PointerType.Mouse) continue
                val cmdHeld =
                  event.keyboardModifiers.let {
                    if (IS_MAC) it.isPointerMetaPressed else it.isPointerCtrlPressed
                  }
                val link = linkAt(change.position)
                // `consumeIfCtrlClickGuaranteesFollow`: a move with no button is still reported.
                if (
                  cmdHeld &&
                    link != null &&
                    (event.type != PointerEventType.Move || event.buttons.areAnyPressed)
                )
                  continue
                if (event.type == PointerEventType.Press)
                  pressedButton =
                    if (event.buttons.isPrimaryPressed) 0
                    else if (event.buttons.isTertiaryPressed) 1 else -1
                val modifiers = event.keyboardModifiers
                val mouseEvent =
                  terminalMouseEvent(
                    event.type,
                    button = pressedButton,
                    pressed = event.buttons.areAnyPressed,
                    modifiers =
                      (if (modifiers.isPointerCtrlPressed) MOUSE_CTRL else 0) or
                        (if (modifiers.isShiftPressed) MOUSE_SHIFT else 0) or
                        (if (modifiers.isPointerMetaPressed) MOUSE_META else 0),
                    scrollY = change.scrollDelta.y,
                  ) ?: continue
                val now = screen
                val cell = cellAt(change.position)
                val row = (cell.row - (now.lines.size - now.rows)).coerceAtLeast(0)
                if (
                  actions.mouseReport(mouseEvent, cell.column, row, terminalOptions.mouseReporting)
                ) {
                  event.changes.forEach { it.consume() }
                  // The tap handler doesn't see a reported click; follow the link here, as
                  // `followLink` does on a release near its press.
                  if (event.type == PointerEventType.Press) pressedAt = change.position
                  if (event.type == PointerEventType.Release) {
                    val near = pressedAt?.let {
                      (it - change.position).getDistance() < viewConfiguration.touchSlop
                    }
                    if (near == true && link != null && !link.invisible) {
                      followedLink = link.id
                      actions.followLink(link.id)
                    }
                    pressedAt = null
                  }
                  // The selection can be there only with Shift; the program has the event now.
                  if (event.type != PointerEventType.Move) selection = null
                }
              }
            }
          }
          .pointerInput(tab.id) {
            detectTapGestures { position ->
              focusRequester.requestFocus()
              val hadSelection = selection != null
              selection = null
              val link = linkAt(position)
              when {
                link == null -> Unit
                !link.invisible && link.uri == null -> {
                  followedLink = link.id
                  actions.followLink(link.id)
                }
                ctrlHeld -> openInvisibleLink(link)
                // `InvisibleHyperlinkHintManager.showHint`: after a text selection a click only
                // clears it; else the hint waits out a double click. On touch it is the only way
                // to open the link.
                !hadSelection -> {
                  val row = floor((position.y + top() - topInset()) / metrics.lineHeight)
                  val column = floor((position.x - leftInset) / metrics.cellWidth)
                  val at =
                    Offset(
                      leftInset + column * metrics.cellWidth,
                      row * metrics.lineHeight - top() + topInset(),
                    )
                  val wait =
                    LINK_HINT_DELAY_MS.coerceAtMost(viewConfiguration.doubleTapTimeoutMillis)
                  linkHintWait = scope.launch {
                    delay(wait)
                    linkHint = link to at
                  }
                }
              }
            }
          }
          .pointerInput(tab.id) {
            awaitPointerEventScope {
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.first()
                ctrlHeld =
                  event.keyboardModifiers.let {
                    if (IS_MAC) it.isPointerMetaPressed else it.isPointerCtrlPressed
                  }
                val outside =
                  event.type == PointerEventType.Exit || change.type != PointerType.Mouse
                val linkUnder = if (outside) null else linkAt(change.position)
                // A press closes both (`LocalHintManager`'s mousePressed, Swing's tooltip).
                if (event.type == PointerEventType.Press) {
                  closeLinkHint()
                  uriTooltipAt = null
                }
                // shortcut: the hint closes when another link is hovered; IntelliJ also closes
                // it when the pointer leaves the link, the hint and the space between them
                // (`isInsideHintOrBetweenHintAndLink`), add that when the hint's bounds are known.
                val hinted = linkHint?.first?.id
                if (hinted != null && linkUnder != null && linkUnder.id != hinted) closeLinkHint()
                pointerAt = change.position
                hoveredLink = linkUnder
                val line =
                  if (outside) null
                  else
                    terminalLogicalLineAt(
                      screen,
                      floor((change.position.y + top() - topInset()) / metrics.lineHeight).toInt(),
                    )
                if (line != hoveredLine) {
                  hoveredLine = line
                  actions.hoverLine(line)
                }
              }
            }
          }
          .pointerInput(tab.id) {
            // Drag to select with a mouse only: on touch a drag scrolls.
            awaitEachGesture {
              val down = awaitFirstDown()
              if (down.type != PointerType.Mouse) return@awaitEachGesture
              // `EditorImpl.mousePressed`: the press takes the focus, not only a click.
              focusRequester.requestFocus()
              val anchor = cellAt(down.position)
              drag(down.id) { change ->
                change.consume()
                selection = anchor to cellAt(change.position)
              }
            }
          },
      ) {
        drawScreen(
          screen,
          palette,
          metrics,
          measurer,
          baseStyle,
          top = top(),
          topInset = topInset(),
          leftInset = leftInset,
          fieldBackground = fieldBackground,
          selection = selection,
          // The terminal's find bar floats over it: with the focus there the selection is grey.
          selectionColor =
            scheme.selectionBackground(focused && windowInfo.isWindowFocused)
              ?: Color(DEFAULT_SELECTION),
          matches = shownMatches,
          currentMatch = currentMatch,
          matchStyle = matchStyle,
          currentMatchStyle = currentMatchStyle,
          linkSpans = linkSpans,
          linkStyle = ::linkStyle,
          highlightingSpans = highlightingSpans,
          highlightingStyle = { scheme.style(listOfNotNull(it.style)) },
          cursorShown = !focused || !screen.cursor.blinking || blinkOn,
          focused = focused,
          density = density.density,
          font = terminalFont,
        )
      }
    }
    // JetBrains Client: 482 wide, 11 below the top and 9 from the right (terminal-parity.md).
    if (find.open)
      FindBar(
        find,
        matchCount = matches.size,
        currentMatch = currentMatch,
        onStep = ::findStep,
        onClose = {
          find.open = false
          refocusAfterFind++
        },
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 9.dp).width(482.dp),
        withWords = false,
      )
    // HintManager.ABOVE the clicked character, under its line with no room above.
    linkHint?.let { (link, at) ->
      AppPopup(
        PopupPlacement(at.round(), metrics.lineHeight.roundToInt(), above = true),
        focusable = false,
      ) {
        InvisibleLinkHint(
          onOpen = {
            closeLinkHint()
            openInvisibleLink(link)
          },
        )
      }
    }
    // IdeTooltip's preferred position: above the point the pointer rested on; with no room above,
    // below the cursor as Swing's ToolTipManager (20 px). Never over the pointer: that would leave
    // the link and hide the tooltip again.
    val uri = hoveredLink?.uri
    val tooltipAt = uriTooltipAt
    if (uri != null && tooltipAt != null) {
      val gap = with(density) { URI_TOOLTIP_GAP.roundToPx() }
      val below = with(density) { URI_TOOLTIP_BELOW_CURSOR.roundToPx() }
      val at = tooltipAt.round()
      AppPopup(
        PopupPlacement(IntOffset(at.x, at.y - gap), gap + below, above = true),
        focusable = false,
      ) {
        TooltipPanel(AnnotatedString(uri))
      }
    }
  }
}

/**
 * `InvisibleHyperlinkHintManager.createHintLabel`: "Open" as a link, then the click's mouse
 * shortcut, in the information hint's bold font and the tooltip's shortcut colour, in the tooltip's
 * box (new UI: `HintHint.Status.Info` is the tooltip's colours).
 */
@Composable
private fun InvisibleLinkHint(onOpen: () -> Unit) {
  val text = buildAnnotatedString {
    withStyle(SpanStyle(color = Islands.tooltipShortcut, fontWeight = FontWeight.Bold)) {
      // Swing's HTML underlines `a`; the colour is `JBUI.CurrentTheme.Link.Foreground.ENABLED`.
      val linkStyle =
        TextLinkStyles(SpanStyle(color = Islands.link, textDecoration = TextDecoration.Underline))
      withLink(LinkAnnotation.Clickable("open", linkStyle) { onOpen() }) {
        append(IdeateBundle.message("editor.invisible.link.popup.open"))
      }
      append('\u00A0')
      append(IdeateBundle.message("mouse.click.shortcut.text", if (IS_MAC) "⌘" else "Ctrl+"))
    }
  }
  TooltipPanel(text)
}

/**
 * IntelliJ's `Terminal.ReworkedTerminalContextMenu` (`intellij.terminal.frontend.xml`), each item
 * running [perform] with its action id. Copy is off without a selection and the four scrolling
 * items in the alternate screen, as their `update` methods say. shortcut: Paste from History (row
 * 15) comes with its row in terminal-parity.md; `Terminal.HyperlinkContextMenu` is added by the
 *     view on a backend link.
 */
internal fun terminalContextMenu(
  hasSelection: Boolean,
  alternate: Boolean,
  perform: (String) -> Unit,
): List<MenuEntry> {
  fun item(actionId: String, label: String, enabled: Boolean = true) =
    MenuItem(label, ActionMenus.shortcutText(actionId), enabled, onClick = { perform(actionId) })
  return listOf(
    item("Terminal.Find", IdeateBundle.message("terminal.menu.find")),
    item("Terminal.NewTab", IdeateBundle.message("terminal.new.tab")),
    item("Terminal.CloseTab", IdeateBundle.message("terminal.menu.close.tab")),
    MenuSeparator,
    item("Terminal.CopySelectedText", IdeateBundle.message("editor.menu.copy"), hasSelection),
    item("Terminal.Paste", IdeateBundle.message("editor.menu.paste")),
    item("Terminal.SelectAll", IdeateBundle.message("terminal.menu.select.all")),
    MenuSeparator,
    item("Terminal.ClearBuffer", IdeateBundle.message("terminal.menu.clear.buffer")),
    item("Terminal.PageUp", IdeateBundle.message("terminal.menu.page.up"), !alternate),
    item("Terminal.PageDown", IdeateBundle.message("terminal.menu.page.down"), !alternate),
    MenuSeparator,
    item("Terminal.LineUp", IdeateBundle.message("terminal.menu.line.up"), !alternate),
    item("Terminal.LineDown", IdeateBundle.message("terminal.menu.line.down"), !alternate),
  )
}

/**
 * [local] with `Terminal.HyperlinkContextMenu` last, after a separator, as
 * `intellij.terminal.frontend.xml` has it: on a backend link ([onLink]) its [linkEntries], null
 * (the spinner) until the backend sent them; off a link, or with none, [local] alone.
 */
internal fun withLinkMenu(
  local: List<MenuEntry>,
  onLink: Boolean,
  linkEntries: List<MenuEntry>?,
): List<MenuEntry>? =
  when {
    !onLink -> local
    linkEntries == null -> null
    linkEntries.isEmpty() -> local
    else -> local + MenuSeparator + linkEntries
  }

/**
 * The terminal's line height and baseline from a line's top, in whole px: IntelliJ's editor line at
 * the terminal's line spacing ([EditorLineMetrics]). JetBrains Mono 12 at density 2 and spacing
 * 1.0: 17 and 13 units, so 34 and 26 px, as measured in JetBrains Client (row 166); Compose's own
 * height, ceil(31.68) = 32, was 1 short.
 */
internal fun terminalLine(font: EditorFont, density: Float): Pair<Float, Float> {
  val line = EditorLineMetrics.of(font)
  return (line.lineHeight * density).roundToInt().toFloat() to
    (line.baseline * density).roundToInt().toFloat()
}

/**
 * Cell size in px: [glyphWidth] of one character at the terminal font, [cellWidth] of its column
 * ([columnSpacing] wide, `TerminalUiUtils.kt`:533-538), [lineHeight], [baseline] from a line's top.
 */
private class CellMetrics(
  val glyphWidth: Float,
  val cellWidth: Float,
  val lineHeight: Float,
  val baseline: Float,
)

/** `TerminalUi.blockTopInset` and `blockBottomInset`: 6 above the first line, 6 below the last. */
private val VERTICAL_INSET = 6.dp
/**
 * The space before the text: IntelliJ's terminal output editor
 * (`TerminalUiUtils.createOutputEditor`) has no line numbers, icons or folding, but keeps the
 * line-marker area, so its new UI gutter is the empty annotation area 4 + the right free painters
 * 8 + the gap 1 = 13.
 */
private val LEFT_INSET = 13.dp

/**
 * Rows that fit in [height] px: IntelliJ's `CharacterGridImpl.rows`, the editor's visible height ÷
 * line height, the 6 + 6 insets not taken off. JetBrains Client, 566 px at 34: 16 rows (row 166).
 */
internal fun terminalRows(height: Float, lineHeight: Float) = (height / lineHeight).toInt()

/** Columns that fit in [width] px after the [leftInset]. */
internal fun terminalColumns(width: Float, leftInset: Float, cellWidth: Float) =
  ((width - leftInset) / cellWidth).toInt()

/**
 * The cell width in px and the extra width a column has over a glyph: `cellWidth = glyphWidth *
 * columnSpacing`, `extra = cellWidth - glyphWidth`, the space IntelliJ centres a glyph in
 * (`ComplexTextFragment.java`:78-110). Returns (cellWidth, extra).
 */
internal fun cellMetricsWidths(glyphWidth: Float, columnSpacing: Float): Pair<Float, Float> {
  val cellWidth = glyphWidth * columnSpacing
  return cellWidth to cellWidth - glyphWidth
}

/**
 * `EditorHyperlinkInteraction.getDefaultHoveredLinkAttrs`: an underline in the terminal's default
 * [foreground] at 40% alpha in a light theme, 50% in a dark one.
 */
internal fun invisibleLinkHoverStyle(foreground: Long, dark: Boolean): SchemeTextStyle {
  // `ColorUtil.withAlpha` truncates: 0.4 → 102, 0.5 → 127.
  val alpha = (255 * if (dark) 0.5 else 0.4).toLong()
  return SchemeTextStyle(
    effect = TextEffect.LINE_UNDERSCORE,
    effectColor = (foreground and 0xFFFFFF) or (alpha shl 24),
  )
}

/**
 * [run] cut at the highlightings' and links' ends, each part with its foreground: a link's over a
 * highlighting's (`HighlighterLayer.HYPERLINK` over `CONSOLE_FILTER`), a Find match's over both
 * (`TerminalSearchSession`: `SELECTION + 1`), null for the run's own. [matches]: their columns.
 *
 * shortcut: the backend's `layer` is not read; every filter in the platform keeps
 * `Filter.ResultItem`'s default layers. Read it when a filter sends its own.
 */
internal fun terminalStyledParts(
  run: TerminalRun,
  highlightings: List<Pair<TerminalLinkSpan, Color>>,
  links: List<Pair<TerminalLinkSpan, Color>>,
  matches: List<Pair<IntRange, Color>> = emptyList(),
): List<Pair<TerminalRun, Color?>> =
  terminalLinkParts(run, highlightings)
    .flatMap { (part, under) ->
      terminalLinkParts(part, links).map { (piece, over) -> piece to (over ?: under) }
    }
    .flatMap { (part, under) ->
      cutRun(part, matches).map { (piece, over) -> piece to (over ?: under) }
    }

internal fun terminalLinkParts(
  run: TerminalRun,
  links: List<Pair<TerminalLinkSpan, Color>>,
): List<Pair<TerminalRun, Color?>> =
  cutRun(run, links.map { (span, color) -> (span.start until span.end) to color })

/**
 * [run] cut where [spans] (columns of its row, with their text color) start and end, each part with
 * its span's color, null outside them. A wide character is a run of its own and isn't cut.
 */
private fun cutRun(
  run: TerminalRun,
  spans: List<Pair<IntRange, Color>>,
): List<Pair<TerminalRun, Color?>> {
  val runEnd = run.column + run.cells
  val inRun = spans.filter { (span, _) -> span.first < runEnd && span.last >= run.column }
  if (inRun.isEmpty()) return listOf(run to null)
  if (run.isWide) return listOf(run to inRun.last().second)
  val parts = mutableListOf<Pair<TerminalRun, Color?>>()
  var at = run.column
  fun part(until: Int, color: Color?) {
    if (until <= at) return
    val text = run.text.substring(at - run.column, until - run.column)
    parts += run.copy(column = at, cells = until - at, text = text) to color
    at = until
  }
  for ((span, color) in inRun.sortedBy { it.first.first }) {
    part(maxOf(span.first, at), null)
    part(minOf(span.last + 1, runEnd), color)
  }
  part(runEnd, null)
  return parts
}

/**
 * The text from cell [first] to cell [second] (either order). Line breaks as JediTerm's
 * `SelectionUtil.getSelectionText`: none after a row whose own `isWrapped` is set (it continues on
 * the next row), so a wrapped long line copies back as one line. Ideate also cuts trailing spaces
 * of rows that end a line.
 */
internal fun terminalSelectedText(screen: TerminalScreen, first: Cell, second: Cell): String {
  val (start, end) = if (first <= second) first to second else second to first
  return buildString {
    for (row in start.row..end.row) {
      val line = screen.lines.getOrNull(row)
      val from = if (row == start.row) start.column else 0
      val to = if (row == end.row) end.column + 1 else screen.columns
      val part = line?.textIn(from, to).orEmpty()
      val continues = row < end.row && line?.wrapped == true
      append(if (continues) part else part.trimEnd())
      if (row < end.row && !continues) append('\n')
    }
  }
}

private const val DEFAULT_SELECTION = 0xFF214283L

/** Registry `editor.invisible.hyperlink.popup.delay.ms`: the wait for a double click. */
private const val LINK_HINT_DELAY_MS = 180L

/** Registry `ide.tooltip.initialDelay`: the pointer's rest before a tooltip. */
private const val URI_TOOLTIP_DELAY_MS = 1_200L

/** shortcut: the URI tooltip's gap above the pointer; measure IdeTooltip's callout live (#492). */
private val URI_TOOLTIP_GAP = 4.dp

/** `ToolTipManager`: a tooltip under the pointer goes 20 px below it, past the cursor. */
private val URI_TOOLTIP_BELOW_CURSOR = 20.dp

internal val MODIFIER_KEYS =
  setOf(
    Key.ShiftLeft,
    Key.ShiftRight,
    Key.CtrlLeft,
    Key.CtrlRight,
    Key.AltLeft,
    Key.AltRight,
    Key.MetaLeft,
    Key.MetaRight,
  )

/**
 * What an Islands theme shows of [selected] in [row], as in the editor: as wide as the text, and
 * one cell more where it goes on in the next line. A row that a long line wraps at ends with its
 * text.
 */
internal fun selectedPart(
  screen: TerminalScreen,
  selected: Pair<Cell, Cell>,
  row: Int,
  cellWidth: Float,
): List<SelectedPart> {
  val (first, last) = selected
  if (row !in first.row..last.row) return emptyList()
  val line = screen.lines.getOrNull(row) ?: return emptyList()
  // The cells behind the text are blanks without a style.
  val styled =
    line.runs.lastOrNull {
      it.background != TerminalPaint.Default || it.inverse || it.underline
    }
  val end = maxOf(line.columnAt(line.text.length), styled?.let { it.column + it.cells } ?: 0)
  val from = if (row == first.row) minOf(first.column, end) else 0
  val to =
    when {
      row == last.row -> minOf(last.column + 1, end)
      line.wrapped -> end
      else -> end + 1
    }
  return if (to > from) listOf(SelectedPart(from * cellWidth, to * cellWidth)) else emptyList()
}

private fun DrawScope.drawScreen(
  screen: TerminalScreen,
  palette: TerminalPalette,
  metrics: CellMetrics,
  measurer: androidx.compose.ui.text.TextMeasurer,
  baseStyle: TextStyle,
  top: Float,
  topInset: Float,
  leftInset: Float,
  fieldBackground: Color,
  selection: Pair<Cell, Cell>?,
  selectionColor: Color,
  matches: Map<Int, List<IndexedValue<TerminalMatch>>>,
  currentMatch: Int,
  matchStyle: SchemeTextStyle,
  currentMatchStyle: SchemeTextStyle,
  linkSpans: Map<Int, List<TerminalLinkSpan>>,
  linkStyle: (TerminalHyperlink) -> SchemeTextStyle,
  highlightingSpans: Map<Int, List<TerminalLinkSpan>>,
  highlightingStyle: (TerminalHyperlink) -> SchemeTextStyle,
  cursorShown: Boolean,
  focused: Boolean,
  density: Float,
  font: EditorFont,
) {
  val first = ((top - topInset) / metrics.lineHeight).toInt().coerceAtLeast(0)
  val last =
    (((top + size.height - topInset) / metrics.lineHeight).toInt()).coerceAtMost(
      screen.lines.size - 1,
    )
  val selected = selection?.let { (a, b) -> if (a <= b) a to b else b to a }

  fun lineTop(row: Int) = topInset + row * metrics.lineHeight - top

  // On whole pixels, as `EditorPainter.fillRectExact`: a cell is e.g. 15.6 px wide, and with a
  // smoothed edge on both sides a dark line shows between two cells of one colour (issue 789).
  fun fillCells(color: Color, start: Int, end: Int, y: Float) {
    val left = floor(leftInset + start * metrics.cellWidth)
    val right = ceil(leftInset + end * metrics.cellWidth)
    val lineStart = floor(y)
    drawRect(
      color,
      Offset(left, lineStart),
      Size(right - left, ceil(y + metrics.lineHeight) - lineStart),
    )
  }

  fun colors(run: TerminalRun): Pair<Color, Color?> {
    val foreground = Color(palette.foreground(run.foreground))
    val background = palette.background(run.background)?.let(::Color)
    return if (run.inverse) (background ?: fieldBackground) to foreground
    else foreground to background
  }

  for (row in first..last) {
    val y = lineTop(row)
    val line = screen.lines[row]
    val rowHighlightings = highlightingSpans[row].orEmpty().map { it to highlightingStyle(it.link) }
    val rowLinks = linkSpans[row].orEmpty().map { it to linkStyle(it.link) }
    for (run in line.runs) colors(run).second?.let { color ->
      fillCells(color, run.column, run.column + run.cells, y)
    }
    for ((span, style) in rowHighlightings + rowLinks) style.background?.let { color ->
      fillCells(Color(color), span.start, span.end, y)
    }
    // EditorImpl.shouldUseNewSelection: the Islands themes' selection is drawn below.
    if (selected != null && !Islands.isIslands && row in selected.first.row..selected.second.row) {
      val from = if (row == selected.first.row) selected.first.column else 0
      val to = if (row == selected.second.row) selected.second.column + 1 else screen.columns
      fillCells(selectionColor, from, to, y)
    }
    val rowMatches =
      matches[row].orEmpty().map { (index, match) ->
        match to if (index == currentMatch) currentMatchStyle else matchStyle
      }
    for ((match, style) in rowMatches) {
      fillCells(style.background?.let(::Color) ?: selectionColor, match.start, match.end, y)
    }
    // IterationState: over all other backgrounds, as in the editor.
    if (selected != null && Islands.isIslands) {
      fun parts(at: Int) = selectedPart(screen, selected, at, metrics.cellWidth)
      val lineStart = floor(y)
      inset(leftInset, lineStart, 0f, size.height - floor(lineTop(row + 1))) {
        drawSelectedRow(
          SelectedRow(parts(row), parts(row - 1), parts(row + 1)),
          selectionColor,
          metrics.lineHeight,
        )
      }
    }
    fun List<Pair<TerminalLinkSpan, SchemeTextStyle>>.foregrounds() = mapNotNull { (span, style) ->
      style.foreground?.let { span to Color(it) }
    }
    val highlightingColors = rowHighlightings.foregrounds()
    val linkColors = rowLinks.foregrounds()
    val matchColors = rowMatches.mapNotNull { (match, style) ->
      style.foreground?.let { (match.start until match.end) to Color(it) }
    }
    for ((run, linkColor) in
      line.runs.flatMap { terminalStyledParts(it, highlightingColors, linkColors, matchColors) }) {
      if (run.text.isBlank() && !run.underline) continue
      val style =
        baseStyle.copy(
          color = linkColor ?: colors(run).first,
          fontWeight = if (run.bold) FontWeight.Bold else null,
          fontStyle = if (run.italic) FontStyle.Italic else null,
          textDecoration = if (run.underline) TextDecoration.Underline else null,
        )
      // The color goes in at draw time: the measurer's cache returns the layout of the same text in
      // an earlier color (color doesn't change the layout), e.g. a letter last measured under the
      // cursor in the background color, which then stays invisible.
      // The run is drawn on the widened cells: each glyph starts extra/2 into its cell, as
      // IntelliJ centres them (`ComplexTextFragment.java`:78-110). A wide character (CJK, two
      // cells) is a run of its own, centred on its cells as `TerminalPanel.drawChars` does.
      val wide = run.isWide
      val extra = metrics.cellWidth - metrics.glyphWidth
      val layout =
        if (extra > 0 && !wide)
          measurer.measure(
            run.text,
            style.copy(letterSpacing = extra.toSp()),
          )
        else measurer.measure(run.text, style)
      val indent =
        if (wide) (run.cells * metrics.cellWidth - layout.size.width) / 2f else extra / 2f
      drawText(
        layout,
        color = style.color,
        topLeft =
          Offset(
            leftInset + run.column * metrics.cellWidth + indent.coerceAtLeast(0f),
            textTop(y + metrics.baseline, layout, font),
          ),
      )
    }
  }

  for (row in first..last) for ((span, style) in
    highlightingSpans[row].orEmpty().map { it to highlightingStyle(it.link) } +
      linkSpans[row].orEmpty().map { it to linkStyle(it.link) }) {
    val effect = style.effect ?: continue
    translate(top = lineTop(row)) {
      drawTextEffect(
        effect,
        Color(style.effectColor ?: style.foreground ?: palette.foreground),
        leftInset + span.start * metrics.cellWidth,
        leftInset + span.end * metrics.cellWidth,
        metrics.baseline,
        metrics.lineHeight,
        font,
      )
    }
  }

  val cursor = screen.cursor
  val cursorRow = screen.screenTop + cursor.row
  if (!cursor.visible || !cursorShown || cursorRow !in first..last) return
  val x = leftInset + cursor.column * metrics.cellWidth
  val y = lineTop(cursorRow)
  val under =
    screen.lines[cursorRow].runs.firstOrNull {
      cursor.column in it.column until it.column + it.cells
    }
  val cursorColor = under?.let { colors(it).first } ?: Color(palette.foreground)
  val bar = 2f * density
  when {
    cursor.shape == TerminalCursorShape.UNDERLINE ->
      drawRect(cursorColor, Offset(x, y + metrics.lineHeight - bar), Size(metrics.cellWidth, bar))
    cursor.shape == TerminalCursorShape.BAR ->
      drawRect(cursorColor, Offset(x, y), Size(bar, metrics.lineHeight))
    !focused ->
      drawRect(
        cursorColor,
        Offset(x + 0.5f, y + 0.5f),
        Size(metrics.cellWidth - 1f, metrics.lineHeight - 1f),
        style = Stroke(width = 1f),
      )
    else -> {
      drawRect(cursorColor, Offset(x, y), Size(metrics.cellWidth, metrics.lineHeight))
      // The character under a filled block is drawn in the background color.
      if (under != null) {
        val character =
          if (under.text.length == under.cells) under.text[cursor.column - under.column].toString()
          else under.text
        if (character.isNotBlank())
          measurer
            .measure(
              character,
              baseStyle.copy(fontWeight = if (under.bold) FontWeight.Bold else null),
            )
            .let { layout ->
              drawText(
                layout,
                color = fieldBackground,
                topLeft = Offset(x, textTop(y + metrics.baseline, layout, font)),
              )
            }
      }
    }
  }
}

/** Key.A..Key.Z; Ctrl plus the key at index i sends the control character i + 1. */
private val CONTROL_LETTER_KEYS =
  listOf(
    Key.A,
    Key.B,
    Key.C,
    Key.D,
    Key.E,
    Key.F,
    Key.G,
    Key.H,
    Key.I,
    Key.J,
    Key.K,
    Key.L,
    Key.M,
    Key.N,
    Key.O,
    Key.P,
    Key.Q,
    Key.R,
    Key.S,
    Key.T,
    Key.U,
    Key.V,
    Key.W,
    Key.X,
    Key.Y,
    Key.Z,
  )

/** The Terminal window's split actions ([TerminalSplits.perform]). */
internal val SPLIT_ACTION_IDS =
  setOf(
    "TW.SplitRight",
    "TW.SplitDown",
    "TW.SplitAndMoveRight",
    "TW.SplitAndMoveDown",
    "TW.Unsplit",
    "TW.MoveToNextSplitter",
    "TW.MoveToPreviousSplitter",
  )

/** The actions [performTerminalAction] runs. */
private val TERMINAL_OWN_ACTION_IDS =
  setOf(
    "Terminal.CopySelectedText",
    "Terminal.Paste",
    "Terminal.SelectAll",
    "Terminal.ClearBuffer",
    "Terminal.Find",
    "Terminal.NewTab",
    "Terminal.CloseTab",
    "ShowContent",
    "Terminal.LineUp",
    "Terminal.LineDown",
    "Terminal.PageUp",
    "Terminal.PageDown",
  ) + SPLIT_ACTION_IDS

/**
 * `TerminalEventDispatcher.ALLOWED_ACTION_IDS` with `getAllowedActionIds`' platform changes: on a
 * Mac CheckinProject too; elsewhere not NextTab and PreviousTab, which the shell uses (Alt+← and
 * Alt+→).
 */
private val TERMINAL_ALLOWED_ACTION_IDS: Set<String> =
  listOf(
      "ActivateTerminalToolWindow",
      "ActivateProjectToolWindow",
      "ActivateFavoritesToolWindow",
      "ActivateBookmarksToolWindow",
      "ActivateFindToolWindow",
      "ActivateRunToolWindow",
      "ActivateDebugToolWindow",
      "ActivateProblemsViewToolWindow",
      "ActivateTODOToolWindow",
      "ActivateStructureToolWindow",
      "ActivateHierarchyToolWindow",
      "ActivateServicesToolWindow",
      "ActivateCommitToolWindow",
      "ActivateVersionControlToolWindow",
      "HideActiveWindow",
      "HideAllWindows",
      "NextWindow",
      "PreviousWindow",
      "NextProjectWindow",
      "PreviousProjectWindow",
      "ShowBookmarks",
      "ShowTypeBookmarks",
      "FindInPath",
      "GotoBookmark0",
      "GotoBookmark1",
      "GotoBookmark2",
      "GotoBookmark3",
      "GotoBookmark4",
      "GotoBookmark5",
      "GotoBookmark6",
      "GotoBookmark7",
      "GotoBookmark8",
      "GotoBookmark9",
      "GotoAction",
      "GotoFile",
      "GotoClass",
      "GotoSymbol",
      "Vcs.Push",
      "ShowSettings",
      "RecentFiles",
      "Switcher",
      "ResizeToolWindowLeft",
      "ResizeToolWindowRight",
      "ResizeToolWindowUp",
      "ResizeToolWindowDown",
      "MaximizeToolWindow",
      "NextTab",
      "PreviousTab",
      "ShowContent",
      "TW.CloseOtherTabs",
      "TW.CloseAllTabs",
      "TW.SplitRight",
      "TW.SplitDown",
      "TW.SplitAndMoveRight",
      "TW.SplitAndMoveDown",
      "TW.Unsplit",
      "TW.MoveToNextSplitter",
      "TW.MoveToPreviousSplitter",
      "MoveToolWindowTabToEditorAction",
      "TerminalIncreaseFontSize",
      "TerminalDecreaseFontSize",
      "TerminalResetFontSize",
      "Terminal.MoveToEditor",
      "Terminal.Escape",
      "Terminal.SwitchFocusToEditor",
      "Terminal.CopySelectedText",
      "Terminal.Paste",
      "Terminal.PasteFromHistory",
      "Terminal.LineUp",
      "Terminal.LineDown",
      "Terminal.PageUp",
      "Terminal.PageDown",
      "Terminal.RenameSession",
      "Terminal.NewTab",
      "Terminal.CloseTab",
      "Terminal.MoveToolWindowTabLeft",
      "Terminal.MoveToolWindowTabRight",
      "Terminal.ClearBuffer",
      "Terminal.Find",
      "Terminal.CommandCompletion.Invoke",
      "Terminal.CommandCompletion.InsertSuggestion",
      "Terminal.CommandCompletion.SelectSuggestionAbove",
      "Terminal.CommandCompletion.SelectSuggestionBelow",
      "Terminal.InsertInlineCompletion",
    )
    .toSet()
    .let { ids -> if (IS_MAC) ids + "CheckinProject" else ids - "NextTab" - "PreviousTab" }

/**
 * `isAllowedActionShortcut`: [actionId] is on the allowed list; on Windows and Linux Ctrl+E is not
 * RecentFiles in the terminal (registry `terminal.Ctrl-E.opens.RecentFiles.popup`, off).
 */
private fun isAllowedInTerminal(actionId: String, stroke: KeyStrokeModel): Boolean {
  if (actionId !in TERMINAL_ALLOWED_ACTION_IDS) return false
  val controlE = stroke.modifiers == KeyStrokeText.CONTROL && stroke.keyCode == 0x45
  return !(actionId == "RecentFiles" && !IS_MAC && controlE)
}

/** The AWT-numbered code (JediTerm's `KeyEvent.VK_*`) of a key with no character, else null. */
private fun terminalKeyCode(key: Key): Int? =
  when (key) {
    Key.Enter,
    Key.NumPadEnter -> TerminalKey.VK_ENTER
    Key.Backspace -> TerminalKey.VK_BACK_SPACE
    Key.Tab -> TerminalKey.VK_TAB
    Key.Escape -> TerminalKey.VK_ESCAPE
    Key.DirectionUp -> TerminalKey.VK_UP
    Key.DirectionDown -> TerminalKey.VK_DOWN
    Key.DirectionLeft -> TerminalKey.VK_LEFT
    Key.DirectionRight -> TerminalKey.VK_RIGHT
    Key.MoveHome -> TerminalKey.VK_HOME
    Key.MoveEnd -> TerminalKey.VK_END
    Key.PageUp -> TerminalKey.VK_PAGE_UP
    Key.PageDown -> TerminalKey.VK_PAGE_DOWN
    Key.Delete -> TerminalKey.VK_DELETE
    Key.Insert -> TerminalKey.VK_INSERT
    Key.F1 -> TerminalKey.VK_F1
    Key.F2 -> TerminalKey.VK_F2
    Key.F3 -> TerminalKey.VK_F3
    Key.F4 -> TerminalKey.VK_F4
    Key.F5 -> TerminalKey.VK_F5
    Key.F6 -> TerminalKey.VK_F6
    Key.F7 -> TerminalKey.VK_F7
    Key.F8 -> TerminalKey.VK_F8
    Key.F9 -> TerminalKey.VK_F9
    Key.F10 -> TerminalKey.VK_F10
    Key.F11 -> TerminalKey.VK_F11
    Key.F12 -> TerminalKey.VK_F12
    else -> null
  }

// JediTerm's MouseButtonModifierFlags, as AwtMouseEvent sets them.
private const val MOUSE_SHIFT = 4
private const val MOUSE_META = 8
private const val MOUSE_CTRL = 16

/**
 * A Compose mouse event as JediTerm's `AwtMouseEvent` and `AwtMouseWheelEvent` turn an AWT one into
 * its own: [button] 0 left, 1 middle, -1 any other (the right button is never reported, so the
 * context menu still opens); a move is DRAGGED while a button is [pressed], else MOVED; the wheel
 * is button 5 down and 4 up. Null for an event JediTerm has no type for (enter, exit). shortcut:
 * the wheel's units are the Compose delta rounded (at least one), where AWT gives
 * `getUnitsToScroll`; the encoder uses them only for the arrow keys it sends in the alternate
 * screen.
 */
internal fun terminalMouseEvent(
  type: PointerEventType,
  button: Int,
  pressed: Boolean,
  modifiers: Int,
  scrollY: Float,
): MouseEvent? =
  when (type) {
    PointerEventType.Press -> MouseEvent(MouseEvent.Type.PRESSED, button, modifiers)
    PointerEventType.Release -> MouseEvent(MouseEvent.Type.RELEASED, button, modifiers)
    PointerEventType.Move ->
      if (pressed) MouseEvent(MouseEvent.Type.DRAGGED, button, modifiers)
      else MouseEvent(MouseEvent.Type.MOVED, -1, modifiers)
    PointerEventType.Scroll ->
      if (scrollY == 0f) null
      else {
        val units = scrollY.roundToInt().let { if (it == 0) sign(scrollY).toInt() else it }
        MouseWheelEvent(if (scrollY > 0) 5 else 4, modifiers, units)
      }
    else -> null
  }
