package io.github.safeuq.ideate.client.ui.popup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import com.jetbrains.rd.ide.model.LxEvent
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.BackendPopup
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorFile
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.PopupCode
import io.github.safeuq.ideate.client.session.PopupFragment
import io.github.safeuq.ideate.client.session.PopupHintLabel
import io.github.safeuq.ideate.client.session.PopupHtml
import io.github.safeuq.ideate.client.session.PopupItem
import io.github.safeuq.ideate.client.session.PopupLabel
import io.github.safeuq.ideate.client.session.PopupList
import io.github.safeuq.ideate.client.session.PopupLux
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.PopupTextField
import io.github.safeuq.ideate.client.session.PopupToolbar
import io.github.safeuq.ideate.client.ui.LastPress
import io.github.safeuq.ideate.client.ui.LocalBackHandler
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.PopupAdText
import io.github.safeuq.ideate.client.ui.ProjectAvatar
import io.github.safeuq.ideate.client.ui.component.AppPopup
import io.github.safeuq.ideate.client.ui.component.GroupHeaderSeparator
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.SubmenuPosition
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.component.htmlText
import io.github.safeuq.ideate.client.ui.component.isPlainPress
import io.github.safeuq.ideate.client.ui.component.popupContainer
import io.github.safeuq.ideate.client.ui.component.swingText
import io.github.safeuq.ideate.client.ui.isPaste
import io.github.safeuq.ideate.client.ui.keymap.isKeyOf
import io.github.safeuq.ideate.client.ui.lux.LuxScale
import io.github.safeuq.ideate.client.ui.lux.LuxSurface
import io.github.safeuq.ideate.client.ui.lux.reportsFocus
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.textAdvance
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import io.github.safeuq.ideate.client.ui.theme.withLargerText
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The backend's BeControl popups (session/BackendPopups.kt), newest on top. IntelliJ shows New ▸
 * File's at the top of the window (`BePopupPositionActiveWindow`, position TOP): its title, then
 * the name field, and under it the backend's validation message ("A file with this name already
 * exists"). Enter is the backend's (its shortcut listener creates the file and closes the popup);
 * Escape, Back or a tap outside cancels.
 */
@Composable
fun BackendPopups(
  popups: List<BackendPopup>,
  session: ClientSession,
  modifier: Modifier = Modifier,
  /** [io.github.safeuq.ideate.client.session.SessionState.embeddedEditors], for a [PopupCode]. */
  editors: Map<String, EditorFile> = emptyMap(),
  scheme: EditorScheme? = null,
) {
  val top = popups.lastOrNull()
  // Back goes to the newest popup, as Escape does in IntelliJ.
  LocalBackHandler.current(top != null) { top?.let { session.popupCancel(it, true) } }
  val button = with(LocalDensity.current) { top?.button?.toPixels(this) }
  // Also with no popup: Compose tells what is under the pointer that it left (Exit) when a layer
  // comes in between, and the backend closes a tooltip on that (issue 672).
  PopupLayer(
    top?.cancelOnClickOutside ?: true,
    { closedByPress(popups)?.let(session::popupCancel) },
    button,
    modifier,
  ) {
    popupColumns(popups).forEach { column ->
      key(column.first().id) { PopupColumn(column, popups, session, editors, scheme) }
    }
  }
}

/**
 * What a press outside [popups] cancels: with it go those opened after it ([BackendPopup]s are
 * oldest first), e.g. New ▸ File's name popup and its error hint. As
 * `StackingPopupDispatcherImpl.dispatchMouseEvent`, which goes down its stack until a popup that
 * stays open on such a press (issue 845).
 */
internal fun closedByPress(popups: List<BackendPopup>): BackendPopup? =
  popups.takeLastWhile { it.cancelOnClickOutside }.firstOrNull()

/**
 * The popups that stand together: one the backend placed itself ([BackendPopup.anchor]) goes there,
 * e.g. the tooltip of a button in a popup; any other later one under the one before it.
 */
private fun popupColumns(popups: List<BackendPopup>): List<List<BackendPopup>> =
  popups.fold(emptyList()) { columns, popup ->
    if (columns.isEmpty() || popup.anchor != null) columns.plusElement(listOf(popup))
    else columns.dropLast(1).plusElement(columns.last() + popup)
  }

@Composable
private fun PopupColumn(
  popups: List<BackendPopup>,
  all: List<BackendPopup>,
  session: ClientSession,
  editors: Map<String, EditorFile>,
  scheme: EditorScheme?,
) {
  // A later popup (the name popup's error hint) shows under the earlier one, where IntelliJ puts
  // it.
  // A popup the backend placed next to something it paints (New ▾ under its button on the welcome
  // panel) goes there, kept inside the window; the others at the top, as IntelliJ shows New ▸ File.
  // One that a button opened goes under it (`JBPopup.showUnderneathOf`) or over it.
  val first = popups.first()
  val anchor = first.anchor
  val opener = first.button
  // A list popup (More Actions, the project widget's) is as wide as its longest row, as
  // ListPopupImpl is, and at least the backend's minimumSize (More Actions: 310); the others keep
  // New ▸ File's 300.
  val width =
    if (sizesToContent(popups.map { it.items }))
      Modifier.width(IntrinsicSize.Max).widthIn(min = popups.maxOf { it.minimumWidth }.dp)
    else if (popups.any(::isCodePopup)) Modifier else Modifier.widthIn(max = Look.width)
  Column(
    if (opener != null) {
      val y = if (first.aboveButton) opener.top else opener.bottom
      Modifier.anchoredAt(opener.left.dp, y.dp, first.aboveButton).then(width)
    } else if (anchor == null) Modifier.padding(top = 48.dp, start = 16.dp, end = 16.dp).then(width)
    else Modifier.anchoredAt(anchor.x.dp, anchor.y.dp).then(width),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    popups.forEach { popup ->
      key(popup.id) {
        if (isCodePopup(popup)) CodePopupView(popup, session, editors, scheme)
        else BackendPopupView(popup, all, session)
      }
    }
  }
}

/**
 * The backend popups placed in the editor ([BackendPopup.atCaret], Alt+Enter's list), drawn by the
 * editor under the caret line as a list popup is: as wide as its longest row.
 */
@Composable
fun CaretBackendPopups(
  popups: List<BackendPopup>,
  session: ClientSession,
  editors: Map<String, EditorFile> = emptyMap(),
  scheme: EditorScheme? = null,
) {
  val top = popups.lastOrNull() ?: return
  LocalBackHandler.current(true) { session.popupCancel(top, true) }
  if (isCodePopup(top)) return CodePopupView(top, session, editors, scheme)
  Column(
    Modifier.width(IntrinsicSize.Max).widthIn(min = popups.maxOf { it.minimumWidth }.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    popups.forEach { popup ->
      key(popup.id) {
        Box(propagateMinConstraints = true) {
          BackendPopupView(popup, popups, session)
          IntentionPreviewBox(popup, scheme) { session.popupCancel(popup) }
        }
      }
    }
  }
}

@Composable
private fun BackendPopupView(
  popup: BackendPopup,
  all: List<BackendPopup>,
  session: ClientSession,
) {
  // A press in this popup is outside those opened after it.
  val onPress by
    rememberUpdatedState(
      {
        val newer = all.takeLastWhile { it.id != popup.id }
        closedByPress(newer)?.let(session::popupCancel)
      },
    )
  // `UIUtil.isSelectionButtonDown` at the last press or release: such a click doesn't choose.
  var onlySelects by remember { mutableStateOf(false) }
  val text = LocalClientFonts.current.label()
  // A popup without a text field (a list popup: More Actions, the project widget's) takes the
  // keyboard itself, as IntelliJ focuses its list (`isFocused`); otherwise Escape and the arrow
  // keys reach nothing.
  val popupFocus = remember { FocusRequester() }
  // One the backend shows without the focus (a tooltip) leaves the keyboard where it is.
  val focusedPanel = popup.focusedPanel
  // The newest goes, also when an older one has the focus
  // (`StackingPopupDispatcherImpl.dispatchKeyEvent`).
  fun cancelByKey() =
    session.popupCancel(all.lastOrNull { it.model.settings.cancelKeyEnabled } ?: popup, true)
  if (
    popup.model.settings.isFocused &&
      focusedPanel == null &&
      popup.items.none { it is PopupTextField }
  )
    // Again when a submenu closes, so the first list's keys work.
    LaunchedEffect(popup.id, popup.submenu == null) {
      if (popup.submenu == null) runCatching { popupFocus.requestFocus() }
    }
  val list = popup.items.filterIsInstance<PopupList>().singleOrNull { it.listPopup }
  LocalBackHandler.current(list != null && list.filter.isNotEmpty()) { list?.type("") }
  val previews = popup.previews
  if (previews != null && list != null)
    LaunchedEffect(previews, list.rows, list.selected) {
      list.rows.getOrNull(list.selected)?.let { session.previewIntention(popup, list, it) }
    }
  val clipboard = LocalClipboardManager.current
  val clipboardText = { clipboard.getText()?.text }
  // The search field has the keyboard, as in IntelliJ. After a touch the popup has it, so that the
  // soft keyboard stays closed until the field is tapped.
  val fieldTakesKeys = remember { list?.searchHint != null && !LastPress.isFinger }
  var isTypingInField by remember { mutableStateOf(false) }
  Column(
    Modifier.fillMaxWidth()
      .popupContainer(Look.radius)
      .pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val keys = event.keyboardModifiers
            onlySelects = keys.isShiftPressed || keys.isCtrlPressed || keys.isMetaPressed
            if (event.type == PointerEventType.Press) onPress()
          }
        }
      }
      // Taps inside the popup stay there. A click on its title or edge leaves the focus in its text
      // field, as in IntelliJ; without one the popup itself takes the focus.
      .then(
        if (popup.items.any { it is PopupTextField })
          Modifier.pointerInput(Unit) { detectTapGestures {} }
        else Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {},
      )
      .onPreviewKeyEvent { event ->
        // The painted panel gets every key but the one that closes the popup, press and release.
        if (focusedPanel != null) {
          val closes = event.key == Key.Escape || event.key == Key.Back
          if (closes && event.type == KeyEventType.KeyDown) cancelByKey()
          return@onPreviewKeyEvent closes
        }
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        if (previews != null && event.isKeyOf(PREVIEW_ACTION)) {
          session.toggleIntentionPreview(popup)
          return@onPreviewKeyEvent true
        }
        // A list popup's keys stay in the client, as in IntelliJ's ListPopupImpl: its selection
        // and its speed search are not sent to the backend.
        if (
          list != null &&
            listKey(
              list,
              event,
              clipboardText,
              isTypingInField,
              onExpand = { row -> session.popupExpand(list, row) },
            ) { row ->
              session.popupSelect(list, row)
            }
        )
          return@onPreviewKeyEvent true
        when (event.key) {
          Key.Enter,
          Key.NumPadEnter -> {
            session.popupEnter(popup)
            true
          }
          // Back too: with the keyboard hidden, the focused text field would otherwise take it
          // just to drop its focus.
          // The backend moves the list's selection (New ▸ Java Class's kinds).
          Key.DirectionUp -> session.popupKey(popup, "pressed UP")
          Key.DirectionDown -> session.popupKey(popup, "pressed DOWN")
          Key.Escape,
          Key.Back -> {
            cancelByKey()
            true
          }
          else -> false
        }
      }
      .then(
        if (fieldTakesKeys || popup.items.any { it is PopupTextField }) Modifier
        else Modifier.takesKeys(popupFocus),
      ),
  ) {
    Column(
      // A list popup's rows reach IntelliJ's selection edge (`Popup.Selection.leftRightInset`, 8
      // from the popup's side) and its body has 8 above and below (`Popup.Body.topInsetNoHeader`,
      // `bottomInsetNoAd`); other popups keep their own inset. A panel the backend paints fills the
      // frame, as in JetBrains Client (`PopupBorder`'s insets are 0): its margin is in its picture.
      Modifier.then(
        if (popup.onlyPanel != null) Modifier.clip(RoundedCornerShape(Look.radius))
        else if (list?.searchHint != null)
          Modifier.padding(horizontal = Look.listInset).padding(bottom = Look.listInset)
        else {
          val inset = if (list != null) Look.listInset else Look.inset
          Modifier.padding(horizontal = inset)
            .padding(top = if (popup.title.isEmpty()) inset else 0.dp, bottom = inset)
        },
      ),
      // A list follows its title at once: the title has its own room below.
      verticalArrangement =
        Arrangement.spacedBy(
          if (popup.title.isNotEmpty() && popup.items.singleOrNull() is PopupList) 0.dp
          else Look.gap,
        ),
    ) {
      if (popup.title.isNotEmpty())
        PopupTitle(swingText(popup.title), Modifier.align(Alignment.CenterHorizontally))
      var first = true
      popup.items.forEach { item ->
        when (item) {
          is PopupLabel -> BasicText(item.text, style = LocalClientFonts.current.uiWrappedText())
          is PopupHintLabel ->
            BasicText(htmlText(item.html), style = LocalClientFonts.current.uiWrappedText())
          is PopupHtml -> PopupHtmlText(item, session)
          is PopupLux -> {
            // As in IntelliJ's popup, the panel fills it, e.g. a diagram of 480 in a popup of 750.
            val margin = if (popup.onlyPanel != null) 0.dp else Look.inset * 2
            Box(
              Modifier.widthIn(min = (popup.minimumWidth.dp - margin).coerceAtLeast(0.dp)),
              propagateMinConstraints = true,
            ) {
              LuxScale { LuxSurface(item, session, hasFocus = item === focusedPanel) }
            }
          }
          is PopupList ->
            PopupListView(
              item,
              onExpand = { row -> session.popupExpand(item, row) },
              submenu =
                popup.submenu?.let { (row, submenu) ->
                  row to
                    {
                      ClientListPopupView(
                        submenu,
                        onChoose = { session.popupSelect(submenu, it) },
                        onCancel = { session.popupCloseSubmenu(popup) },
                        onLeft = { session.popupCloseSubmenu(popup) },
                      )
                    }
                },
              onCloseSubmenu = { session.popupCloseSubmenu(popup) },
              searchField =
                (if (fieldTakesKeys) Modifier.focusRequester(popupFocus) else Modifier)
                  .onFocusChanged { isTypingInField = it.isFocused },
            ) { row ->
              session.popupSelect(item, row, onlySelects)
            }
          is PopupTextField -> {
            val focus = remember { FocusRequester() }
            TextField(
              item.text,
              { typed -> session.popupType(item, typed) },
              Modifier.fillMaxWidth().focusRequester(focus),
              placeholder = item.placeholder,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
              keyboardActions = KeyboardActions(onDone = { session.popupEnter(popup) }),
            )
            item.problem?.let { problem ->
              BasicText(
                problem,
                style =
                  LocalClientFonts.current.uiWrappedText(
                    color = if (item.isError) Islands.textError else Islands.textSecondary,
                  ),
              )
            }
            // The first field takes the keyboard, as IntelliJ focuses it (`isFocused`).
            if (first) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            first = false
          }
          // CodePopupView draws it.
          is PopupCode -> Unit
          // Only a hint has them (BackendPopups.flatten).
          is PopupFragment,
          is PopupToolbar -> Unit
        }
      }
    }
    if (previews != null)
      ActionMenus.shortcutText(PREVIEW_ACTION)?.let { key ->
        Box(
          Modifier.clip(RoundedCornerShape(bottomStart = Look.radius, bottomEnd = Look.radius)),
        ) {
          PopupAdText(IdeateBundle.message("intention.preview.toggle", key))
        }
      }
  }
}

/** Quick Documentation's keys show and hide the preview (`getShortcutSet`). */
private const val PREVIEW_ACTION = "QuickJavaDoc"

/** [text] with [comment] in italics after it, e.g. "Main.java:5 (before the loop)". */
internal fun textWithComment(text: String, comment: String?) = buildAnnotatedString {
  append(text)
  comment?.let { withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(" ($it)") } }
}

/**
 * [row]'s text: its parts in the backend's colours, e.g. a grey "(first)" behind a test's name. A
 * selected or greyed row has one colour, as `SimpleColoredComponent` paints it.
 */
internal fun rowText(row: PopupRow, isSelected: Boolean) =
  if (row.fragments.isEmpty() || isSelected || !row.enabled || row.grayed)
    textWithComment(row.text, row.comment)
  else
    buildAnnotatedString {
      row.fragments.forEach { part ->
        withStyle(SpanStyle(part.foreground?.let { Color(it) } ?: Color.Unspecified)) {
          append(part.text)
        }
      }
    }

/**
 * A list popup the client makes itself (IntelliJ's `ListPopupImpl` for a `BaseListPopupStep`, e.g.
 * the welcome footer's Theme ▾): the backend list popup's box, keys and [PopupListView], with
 * [onChoose] and [onCancel] in place of the backend.
 */
@Composable
fun ClientListPopupView(
  list: PopupList,
  onChoose: (PopupRow) -> Unit,
  onCancel: () -> Unit,
  /** Left: a submenu closes back to its parent list (`ListPopupImpl`'s left key). */
  onLeft: (() -> Unit)? = null,
  minimumWidth: Dp = 0.dp,
  /** The popup's width, e.g. its combo box's; null: as wide as its widest row and [extraWidth]. */
  width: Dp? = null,
  extraWidth: Dp = 0.dp,
  /** Shows at most this many rows and scrolls the rest (`JComboBox.setMaximumRowCount`). */
  maximumRows: Int = Int.MAX_VALUE,
  /** The popup's title, e.g. "Edit Shortcuts" on the Keymap page. */
  title: String? = null,
  /**
   * For the list of a combo box with a plain renderer: this much above and below the rows, nothing
   * beside them, and the selection goes from edge to edge. IntelliJ's rule is
   * `ComboBoxPopup.isRendererWithInsets`: only a renderer that is a `NewUIComboBoxRenderer` (the
   * Kotlin UI DSL's, `GroupedComboBoxRenderer`) gets a list popup's insets. Null: those insets.
   */
  plainInset: Dp? = null,
  /** The list's border, at the sides and ends. */
  listInset: Dp = Look.listInset,
  rowHeight: Dp = Look.rowHeight,
  /** A key the list doesn't take itself, e.g. Home in a breadcrumb's list; true when taken. */
  onOtherKey: (KeyEvent) -> Boolean = { false },
) {
  val popupFocus = remember { FocusRequester() }
  LaunchedEffect(Unit) { runCatching { popupFocus.requestFocus() } }
  val clipboard = LocalClipboardManager.current
  val clipboardText = { clipboard.getText()?.text }
  val scroll = rememberScrollState()
  val scrolls = list.rows.size > maximumRows
  // Measured, because headings between the rows are as high as their text.
  var selectedRow by remember { mutableStateOf<Rect?>(null) }
  if (scrolls)
    LaunchedEffect(selectedRow) {
      val row = selectedRow ?: return@LaunchedEffect
      val top = row.top.roundToInt()
      val lowest = minOf(top, row.bottom.roundToInt() - scroll.viewportSize)
      scroll.scrollTo(scroll.value.coerceIn(lowest, top))
    }
  Column(
    (if (width == null) Modifier.widthIn(min = minimumWidth).widestRow(extraWidth)
      else Modifier.width(width))
      .popupContainer(Look.radius)
      .then(if (plainInset == null) Modifier else Modifier.clip(RoundedCornerShape(Look.radius)))
      .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        if (listKey(list, event, clipboardText, onChoose = onChoose)) return@onPreviewKeyEvent true
        if (event.key == Key.Escape || event.key == Key.Back) {
          onCancel()
          true
        } else if (event.key == Key.DirectionLeft && onLeft != null) {
          onLeft()
          true
        } else onOtherKey(event)
      }
      .takesKeys(popupFocus)
      .padding(
        start = if (plainInset == null) listInset else 0.dp,
        top = if (title == null) plainInset ?: listInset else 0.dp,
        end = if (plainInset == null) listInset else 0.dp,
        bottom = plainInset ?: listInset,
      )
      .then(
        if (scrolls) Modifier.height(rowHeight * maximumRows).verticalScroll(scroll) else Modifier,
      ),
  ) {
    if (title != null)
      PopupTitle(AnnotatedString(title), Modifier.align(Alignment.CenterHorizontally))
    PopupListView(
      list,
      plain = plainInset != null,
      ownList = true,
      rowHeight = rowHeight,
      onSelectedPlaced = { selectedRow = it },
      onChoose = onChoose,
    )
  }
}

/**
 * A popup's title as IntelliJ's `TitlePanel` shows it: bold, 39 high with one line of text, 12
 * above it (`JBUI.CurrentTheme.Popup.headerInsets`). The caller puts it in the middle. A title in
 * HTML may have several lines.
 */
@Composable
private fun PopupTitle(text: AnnotatedString, modifier: Modifier) =
  BasicText(
    text,
    modifier.heightIn(min = 39.dp).padding(top = 12.dp, bottom = 10.dp),
    style =
      LocalClientFonts.current
        .uiWrappedText()
        .copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
  )

/**
 * The popup itself has the keyboard. Not its rows or its background: on Android a `clickable` can't
 * have the focus after a touch (issue 855).
 */
private fun Modifier.takesKeys(focus: FocusRequester) = focusRequester(focus).focusable()

/**
 * A list popup's least width: `JBList.getPreferredSize` takes the wider of the rows and its empty
 * text, "Nothing to show" (`StatusText`), a `SimpleColoredComponent` whose width is `ceil(advance +
 * ipad 2 + 2 + border 1 + 1)`. JetBrains Client's Show List of Tabs was 108 wide with 101-wide
 * rows.
 */
fun TextMeasurer.listPopupMinimumWidth(style: TextStyle, density: Density): Int =
  ceil(textAdvance(IdeateBundle.message("popup.list.empty.text"), style, density) + 6).toInt()

/**
 * The search field over a list popup's rows (`AbstractPopup.customizeSearchFieldLook`), with the
 * line under it; [modifier] is the text field's.
 */
@Composable
private fun SearchField(
  list: PopupList,
  hint: String,
  modifier: Modifier,
  onChoose: (PopupRow) -> Unit,
) {
  Column(Modifier.fillMaxWidth().padding(horizontal = Look.searchSide)) {
    SearchTextField(
      list.filter,
      list::type,
      modifier
        .fillMaxWidth()
        .padding(horizontal = Look.searchTextSide)
        .height(Look.searchHeight.withLargerText()),
      placeholder = hint,
      undecorated = true,
      iconGap = Look.searchIconGap,
      onSubmit = { list.rows.getOrNull(list.selected)?.let(onChoose) },
    )
    Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.color("Popup.separatorColor")))
    Spacer(Modifier.height(Look.searchBottom))
  }
}

/** IntelliJ's New ▸ File popup (`NewItemSimplePopupPanel`), in dp. */
private object Look {
  val width = 300.dp
  val radius = 8.dp
  val inset = 10.dp
  val listInset = 8.dp
  val gap = 8.dp
  /** IntelliJ's list row (`List.rowHeight`), the same for mouse and touch. */
  val rowHeight
    get() = Islands.int("List.rowHeight", 24).dp

  val rowInset = 8.dp
  val iconGap = 6.dp

  // A numbered list popup in JetBrains Client: the number starts 10 after the row's inset and the
  // text 34 after it, whichever digit it is (docs/plans/project-widget-popup.md).
  val numberStart = 10.dp
  val numberWidth = 8.dp
  val numberEnd = 16.dp
  /** After the text, so that the popup is as wide as the client's (179 for Live Templates' +). */
  val numberedTextEnd = 12.dp

  /**
   * Before an action's keys: `SimpleColoredComponent`'s 3 behind the text and 3 before the keys.
   */
  val shortcutGap = 6.dp

  // The client's own numbered lists, e.g. Quick Switch Scheme: `mnemonicInsets` 8 between number
  // and
  // text. From the popup's edge the text starts at 40, or at 60 after an icon.
  val ownNumberStart = 8.dp
  val ownNumberAfterIcon = 6.dp
  val ownNumberEnd = 8.dp
  val selectionRadius = 4.dp

  // Behind an intention's text, in every row of the list: 8, then the place of ⋮ (`buttonWidth`).
  val moreGap = 8.dp
  val moreWidth = 32.dp

  // The search field in JetBrains Client (Project's +): the line from 12 to 12 before the popup's
  // edge at y 33, the rows from 46.
  val searchHeight = 33.dp
  val searchSide = 4.dp
  val searchTextSide = 8.dp
  val searchIconGap = 8.dp
  val searchBottom = 12.dp
}

/**
 * A list in a popup, e.g. New ▸ Java Class's kinds: icon and text per row, the selected one in
 * IntelliJ's list selection color. A tap selects a row; Enter in the name field then uses it.
 */
/**
 * A key in list popup [list]: Up and Down move the selection, Enter chooses the selected row, a
 * numbered row's number chooses that row ([PopupList.numbered]), and with `isSearchEnabled` a typed
 * character adds to the filter (Backspace takes one off, Escape or Back clears it before a second
 * one closes the popup, as `WizardPopup` resets its speed search).
 */
// shortcut: a list without a search field takes hardware keys only, give it one when the project
// popup is used on a phone without a keyboard.
internal fun listKey(
  list: PopupList,
  event: KeyEvent,
  clipboardText: () -> String?,
  /** The list's search field has the focus: it takes the characters and Backspace itself. */
  isTypingInField: Boolean = false,
  /** Opens a row's submenu; null: the list has none. */
  onExpand: ((PopupRow) -> Unit)? = null,
  onChoose: (PopupRow) -> Unit,
): Boolean {
  when (event.key) {
    // ListActions.Right: the submenu, also for a row whose only button is ⋮ (nextExtendedButton).
    Key.DirectionRight -> {
      if (onExpand == null || isTypingInField) return false
      list.rows.getOrNull(list.selected)?.takeIf { it.hasSubmenu }?.let(onExpand)
    }
    Key.DirectionUp -> list.move(-1)
    Key.DirectionDown -> list.move(1)
    Key.Enter,
    Key.NumPadEnter -> list.rows.getOrNull(list.selected)?.let(onChoose)
    Key.Escape,
    Key.Back -> if (list.filter.isEmpty()) return false else list.type("")
    Key.Backspace ->
      if (isTypingInField || list.filter.isEmpty()) return false
      else list.type(list.filter.dropLast(1))
    else -> {
      // ListPopupImpl.replacePasteAction: the clipboard is typed into the search.
      if (list.searchEnabled && !isTypingInField && event.isPaste) {
        clipboardText()?.let { list.type(list.filter + it.replace('\n', ' ')) }
        return true
      }
      val typed = event.utf16CodePoint
      val printable = typed >= ' '.code && typed != 127 && typed != 0xFFFF
      if (!printable || event.isCtrlPressed || event.isMetaPressed) return false
      val numbered = list.numbered(typed.toChar())
      if (numbered != null) {
        if (numbered.enabled) onChoose(numbered)
      } else if (list.searchEnabled && !isTypingInField) list.type(list.filter + typed.toChar())
      else return false
    }
  }
  return true
}

/**
 * `ListPopupImpl.isMouseMoved`: the first event only tells where the mouse is, so a list that opens
 * under a resting mouse keeps its own selection (issue 1119). Compose repeats the last mouse event
 * after a layout. Its place in the window is the old one then, its place in the content isn't.
 */
internal class MouseMoves(
  /** Runs with the mouse's place in the window, the first and each new one; null: it left. */
  private val onMoved: (Offset?) -> Unit = {},
) {
  private var last: IntOffset? = null
  private var place: LayoutCoordinates? = null

  /** Whether the last event moved the mouse. */
  var moved = false
    private set

  /** On what contains everything that asks for [moved]. */
  val modifier =
    Modifier.onPlaced { place = it }
      .pointerInput(this) {
        awaitPointerEventScope {
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val inWindow = place?.localToWindow(event.changes.first().position) ?: continue
            val isNew = inWindow.round() != last
            moved = isNew && last != null
            last = inWindow.round()
            if (isNew) onMoved(inWindow.takeIf { event.type != PointerEventType.Exit })
          }
        }
      }
}

@Composable
internal fun PopupListView(
  list: PopupList,
  /** A click on a row's ▸ ([PopupRow.hasSubmenu]); the rest of the row is [onChoose]. */
  onExpand: ((PopupRow) -> Unit)? = null,
  /** The submenu open beside a row: that row and the submenu's content. */
  submenu: Pair<PopupRow, @Composable () -> Unit>? = null,
  /** A click outside the open [submenu]. */
  onCloseSubmenu: () -> Unit = {},
  /** `plainInset` of [ClientListPopupView]. */
  plain: Boolean = false,
  /** The client's own list: `PopupListElementRenderer`'s number column, not the backend's. */
  ownList: Boolean = false,
  rowHeight: Dp = Look.rowHeight,
  /** The selected row's place in what this list is in. */
  onSelectedPlaced: ((Rect) -> Unit)? = null,
  /** On the search field of a list with a [PopupList.searchHint]. */
  searchField: Modifier = Modifier,
  onChoose: (PopupRow) -> Unit,
) {
  val text = LocalClientFonts.current.label()
  val icons = LocalIcons.current
  // As PopupFactoryImpl's ActionItem: once any row has an icon, a row without one gets an empty
  // icon of the same size, e.g. More Actions' Edit… lines up with "Run 'Forever'" above it.
  val iconSlot = !plain && list.rows.any { it.iconPath != null || it.avatar != null }
  val hasMoreButtons = onExpand != null && list.rows.any { it.isIntention }
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val minimumWidth =
    remember(measurer, text, density) { measurer.listPopupMinimumWidth(text, density) }
  val mouse = remember { MouseMoves() }
  // Both callers pad the list by Look.listInset; JBList's width is the popup's.
  Column(Modifier.widthIn(min = minimumWidth.dp - Look.listInset * 2).then(mouse.modifier)) {
    // The typed text, where IntelliJ's AbstractPopup puts its speed search field: above the rows.
    if (list.searchHint != null) SearchField(list, list.searchHint, searchField, onChoose)
    else if (list.filter.isNotEmpty())
      Row(
        Modifier.fillMaxWidth().height(Look.rowHeight).padding(horizontal = Look.rowInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Look.iconGap),
      ) {
        icons.painter("expui/general/search.svg")?.let { Image(it, null, Modifier.size(16.dp)) }
        BasicText(list.filter, style = text, maxLines = 1)
      }
    list.rows.forEachIndexed { index, row ->
      if (!list.shows(row)) return@forEachIndexed
      // A filtered list has no separators.
      row.header
        ?.takeIf { list.filter.isEmpty() }
        ?.let { header ->
          // The rows' selection spans this list's width, so the cell is Look.rowInset outside it.
          GroupHeaderSeparator(
            header,
            hideLine = index == list.rows.indexOfFirst(list::shows),
            cellInset = Look.rowInset,
          )
        }
      // A project's row (name over path and branch) is as tall as its lines, with the 6 dp above
      // and below that the backend's BeStyleControl margin asks for.
      val details = row.details
      // The backend's margins count from IntelliJ's list cell, Look.rowInset outside the selection.
      val insets = row.insets
      val inside = Look.rowInset.value.toInt()
      // In a list popup the row under the pointer is the selected one, as ListPopupImpl moves its
      // selection with the mouse: one highlight for hover, Up and Down.
      // Only a moved mouse selects (ListPopupImpl.isMouseMoved): Compose repeats the last event
      // when
      // the rows change their place, e.g. after a zoom.
      val interaction = remember { MutableInteractionSource() }
      val selectUnderMouse =
        if (!list.listPopup || !row.enabled) Modifier
        else
          Modifier.pointerInput(list, index) {
            awaitPointerEventScope {
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.first()
                if (
                  change.type != PointerType.Touch &&
                    event.type != PointerEventType.Exit &&
                    mouse.moved
                )
                  list.selected = index
              }
            }
          }
      Box(
        Modifier.fillMaxWidth()
          .then(
            if (onSelectedPlaced == null || index != list.selected) Modifier
            else
              Modifier.onPlaced { row ->
                val column = row.parentLayoutCoordinates ?: return@onPlaced
                onSelectedPlaced(row.boundsInParent().translate(column.positionInParent()))
              },
          )
          .then(
            if (insets.top == 0 && insets.bottom == 0) Modifier.height(rowHeight) else Modifier,
          )
          .background(
            if (index == list.selected) Islands.selectionBackground else Color.Transparent,
            if (plain) RectangleShape else RoundedCornerShape(Look.selectionRadius),
          )
          .then(selectUnderMouse)
          .clickable(interaction, indication = null, enabled = row.enabled) { onChoose(row) }
          .padding(
            start = (insets.left - inside).coerceAtLeast(0).dp,
            top = insets.top.dp,
            end = (insets.right - inside).coerceAtLeast(0).dp,
            bottom = insets.bottom.dp,
          ),
        propagateMinConstraints = true,
      ) {
        // Not a child of the Row, which would put its icon gap before the popup's empty place.
        if (submenu?.first === row)
          // WizardPopup.show: right of the list (STEP_X_PADDING, 2 dp, over its edge), its first
          // row level with this one. The row sits Look.listInset inside the popup on each side.
          with(LocalDensity.current) {
            AppPopup(
              SubmenuPosition(
                (2.dp - Look.listInset).roundToPx(),
                Look.listInset.roundToPx(),
              ),
              onDismissRequest = onCloseSubmenu,
            ) {
              submenu.second()
            }
          }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(insets.iconGap.dp),
        ) {
          val avatar = row.avatar
          val painter = row.iconPath?.let(icons::painter)
          // A project's icon cell: 20 dp (AvatarIconModel.targetSize), at the top after the line
          // gap. The project's own icon file is 16 dp in the middle of it (the backend's
          // CompositionIconModel shifts it by 2), and the cell is kept while the icon is on its
          // way.
          val iconCell = Modifier.align(Alignment.Top).padding(top = insets.lineGap.dp)
          if (avatar != null) ProjectAvatar(avatar, 20.dp, iconCell)
          else if (details.isNotEmpty())
            Box(iconCell.size(20.dp), contentAlignment = Alignment.Center) {
              if (painter != null) Image(painter, null, Modifier.size(16.dp))
            }
          else if (painter != null)
            Row {
              Image(painter, null, Modifier.size(16.dp))
              row.moreIcons
                .mapNotNull { icons.painter(it) }
                .forEach {
                  Image(it, null, Modifier.size(16.dp))
                }
            }
          else if (iconSlot) Spacer(Modifier.size(16.dp))
          row.number?.let { number ->
            BasicText(
              number,
              Modifier.padding(
                  start =
                    when {
                      ownList -> if (iconSlot) Look.ownNumberAfterIcon else Look.ownNumberStart
                      iconSlot -> 0.dp
                      else -> Look.numberStart
                    },
                  end = (if (ownList) Look.ownNumberEnd else Look.numberEnd) - insets.iconGap.dp,
                )
                .widthIn(min = Look.numberWidth),
              style =
                text.copy(
                  color = if (index == list.selected) text.color else Islands.textSecondary,
                  textAlign = TextAlign.End,
                ),
              maxLines = 1,
            )
          }
          val atEnd = row.shortcut ?: row.location?.text
          if (details.isEmpty())
            // With keys behind it the text gives way in a narrow window, and the keys end the row.
            Row(
              if (atEnd == null && !hasMoreButtons) Modifier else Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              BasicText(
                rowText(row, index == list.selected),
                Modifier.weight(1f, fill = atEnd != null)
                  .padding(
                    end = if (row.number == null || ownList) 0.dp else Look.numberedTextEnd,
                    top = insets.lineGap.dp,
                    bottom = insets.lineGap.dp,
                  ),
                style =
                  text.copy(
                    fontWeight = if (row.bold) FontWeight.SemiBold else text.fontWeight,
                    color =
                      when {
                        !row.enabled -> Islands.textDisabled
                        row.grayed && index != list.selected -> Islands.textSecondary
                        else -> text.color
                      },
                  ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val location = row.location?.takeIf { it.iconFirst && row.shortcut == null }
              location?.iconPath?.let(icons::painter)?.let {
                Image(it, null, Modifier.padding(start = Look.shortcutGap).size(16.dp))
              }
              atEnd?.let {
                BasicText(
                  it,
                  Modifier.padding(
                    start = if (location?.iconPath == null) Look.shortcutGap else insets.iconGap.dp,
                  ),
                  style = text,
                  maxLines = 1,
                )
              }
            }
          else
            Column {
              val lineGap = Modifier.padding(vertical = insets.lineGap.dp)
              BasicText(
                row.text,
                lineGap,
                style = text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              // The backend sends no font size; IntelliJ's renderer uses
              // JBFont.smallOrNewUiMedium()
              // and the info colour for each of these lines, and for the branch line's icon.
              val small = text.copy(color = Islands.textSecondary, fontSize = 12.sp)
              details.forEach { detail ->
                Row(
                  lineGap,
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  detail.iconPath?.let(icons::painter)?.let {
                    Image(
                      it,
                      null,
                      Modifier.size(16.dp),
                      colorFilter = ColorFilter.tint(Islands.textSecondary),
                    )
                  }
                  BasicText(
                    detail.text,
                    style = small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          row.location
            ?.takeIf { !it.iconFirst }
            ?.iconPath
            ?.let(icons::painter)
            ?.let {
              Image(it, null, Modifier.size(16.dp))
            }
          // ListPopupImpl's renderer: a row with a submenu ends in the menu arrow, at the right.
          // Only a click on it opens the submenu (handleNextStep); the rest of the row chooses.
          if (hasMoreButtons)
            Box(
              Modifier.width(Look.moreGap + Look.moreWidth - insets.iconGap.dp).height(rowHeight),
              contentAlignment = Alignment.CenterEnd,
            ) {
              val selected = index == list.selected
              // D130: a finger's tap chooses the row, so it can't select it first to get the
              // button.
              if (row.hasSubmenu && (selected || LastPress.isFinger))
                MoreButton(withSeparator = selected) {
                  list.selected = index
                  onExpand?.invoke(row)
                }
            }
          else if (row.hasSubmenu && onExpand != null) {
            if (atEnd == null) Spacer(Modifier.weight(1f))
            icons.painter("expui/general/chevronRight.svg")?.let {
              Image(
                it,
                IdeateBundle.message("toolwindow.options"),
                Modifier.size(16.dp).clickable {
                  // MyMouseListener opens the selected row's submenu; a finger selected none
                  // before.
                  list.selected = index
                  onExpand(row)
                },
              )
            }
          }
        }
      }
    }
  }
}

/**
 * The ⋮ of an intention's row, which opens its submenu: `NonActionsPopupInlineSupport` with
 * `createExtraButton`, and `PopupListElementRenderer`'s line before it.
 */
@Composable
private fun MoreButton(withSeparator: Boolean, onClick: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  Row(verticalAlignment = Alignment.CenterVertically) {
    if (withSeparator)
      Box(
        Modifier.padding(vertical = Islands.int("List.Button.separatorInset", 4).dp)
          .width(1.dp)
          .fillMaxHeight()
          .background(Islands.color("List.Button.separatorColor") { Color.Transparent }),
      )
    Spacer(Modifier.width(1.dp))
    Box(
      Modifier.width(Look.moreWidth)
        .fillMaxHeight()
        .background(
          if (hovered) Islands.color("List.Button.hoverBackground") { Color.Transparent }
          else Color.Transparent,
          RoundedCornerShape(Look.selectionRadius),
        )
        .clickable(interaction, indication = null, onClick = onClick),
      contentAlignment = Alignment.Center,
    ) {
      LocalIcons.current.painter("expui/general/moreVertical.svg")?.let {
        Image(it, IdeateBundle.message("editor.more.actions"), Modifier.size(16.dp))
      }
    }
  }
}

/**
 * A panel the backend paints inside a popup. With [hasFocus] it has the popup's keyboard, as
 * `LuxFrontendPanel` in JetBrains Client's popup; else it only shows and takes the pointer.
 */
@Composable
internal fun LuxSurface(panel: PopupLux, session: ClientSession, hasFocus: Boolean = false) {
  val surface = panel.surface
  if (surface.width == 0 || surface.height == 0) return
  val density = LocalDensity.current
  fun send(event: LxEvent) = session.popupEvent(panel, event)
  Box(
    Modifier.layout { measurable, constraints ->
        // At least 1: a panel of no height isn't drawn, so it would never hear of more room.
        if (constraints.hasBoundedHeight)
          session.popupRoom(
            panel,
            (constraints.minWidth / density.density).toInt(),
            (constraints.maxHeight / density.density).toInt().coerceAtLeast(1),
          )
        // In its own size until the backend painted it in the new one.
        val placeable = measurable.measure(constraints.copy(minWidth = 0))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
      }
      .onGloballyPositioned {
        val place = it.positionInWindow() / density.density
        session.popupMoved(panel, place.x.roundToInt(), place.y.roundToInt())
      }
      .then(
        if (hasFocus) Modifier.reportsFocus(surface.id, session.luxFocus, ::send) else Modifier,
      ),
  ) {
    LuxSurface(surface, session, 1f, ::send, softKeyboard = hasFocus, pane = !hasFocus)
  }
}

/**
 * Whether the popups are as wide as their content instead of New ▸ File's [Look.width]: a list
 * popup is as wide as its longest row, as ListPopupImpl is, and a Lux panel (Run Anything, 670
 * wide) as wide as the backend drew it; held to 300, its bitmap was stretched to less than half
 * (row 197).
 */
internal fun sizesToContent(popupItems: List<List<PopupItem>>): Boolean = popupItems.all { items ->
  items.any { (it is PopupList && it.listPopup) || it is PopupLux }
}

/**
 * Places the content with its top-left corner ([above]: the bottom-left one) at ([x], [y]) in the
 * parent, moved left or up as far as needed to stay inside it.
 */
internal fun Modifier.anchoredAt(x: Dp, y: Dp, above: Boolean = false): Modifier =
  layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    layout(width, height) {
      placeable.place(
        x.roundToPx().coerceIn(0, (width - placeable.width).coerceAtLeast(0)),
        (y.roundToPx() - if (above) placeable.height else 0).coerceIn(
          0,
          (height - placeable.height).coerceAtLeast(0),
        ),
      )
    }
  }

/**
 * The layer under a backend popup, then the popup ([content]) over it, both filling the window.
 *
 * With [cancelOnClickOutside], a press outside the popup cancels it and still reaches what is under
 * it (the terminal, the editor, a tool window), as IntelliJ's PopupDispatcher.dispatchMouseEvent
 * does: it cancels the popup on an outside MOUSE_PRESSED and returns false, so the press goes on
 * (row 132). The layer is an empty sibling that shares the press with the siblings under it
 * ([PointerInputModifierNode.sharePointerInputWithSiblings]). It can't hold the popup: Compose asks
 * the child that was hit whether it shares, so a press inside the popup would then reach the screen
 * too. The popup sits in its own holder above the layer instead; the popup's rows take the press,
 * and the holder, which shares nothing, keeps it from the layer and the screen.
 *
 * Without [cancelOnClickOutside] the popup stays, and the press goes on all the same: the balloon
 * at a wrong value must not block the dialog under it (issue 834).
 *
 * Call it right beside the screen it covers, with [modifier] to fill the window from there: in a
 * box of its own the layer shares with nothing, so a panel's button whose tooltip opens is told
 * that the pointer left, the backend closes the tooltip and opens it again, over and over (issue
 * 672).
 */
@Composable
fun PopupLayer(
  cancelOnClickOutside: Boolean,
  onCancel: () -> Unit,
  /** The button that opened the popup, window px: a press there closes it and is not a click. */
  button: IntRect? = null,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Box(
    if (cancelOnClickOutside) modifier.fillMaxSize().then(CancelOnPressElement(onCancel, button))
    else modifier.fillMaxSize(),
  )
  Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { content() }
}

/** [button] dp as px. */
private fun IntRect.toPixels(density: Density) =
  with(density) {
    IntRect(
      left.dp.roundToPx(),
      top.dp.roundToPx(),
      right.dp.roundToPx(),
      bottom.dp.roundToPx(),
    )
  }

private data class CancelOnPressElement(val onCancel: () -> Unit, val button: IntRect?) :
  ModifierNodeElement<CancelOnPressNode>() {
  override fun create() = CancelOnPressNode(onCancel, button)

  override fun update(node: CancelOnPressNode) {
    node.onCancel = onCancel
    node.button = button
  }
}

/**
 * Cancels on a press; the press is shared with the siblings under it. Only one on [button] is
 * consumed, before the button under it sees it.
 */
private class CancelOnPressNode(var onCancel: () -> Unit, var button: IntRect?) :
  Modifier.Node(), PointerInputModifierNode {
  override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
    if (pointerEvent.type != PointerEventType.Press) return
    if (pass == PointerEventPass.Initial && isPlainPress(pointerEvent)) {
      val point =
        requireLayoutCoordinates().localToWindow(pointerEvent.changes.first().position).round()
      if (button?.contains(point) == true) pointerEvent.changes.forEach { it.consume() }
    }
    if (pass == PointerEventPass.Main) onCancel()
  }

  override fun onCancelPointerInput() {}

  override fun sharePointerInputWithSiblings() = true
}

/** As wide as the widest row and [extra], where there is room. */
private fun Modifier.widestRow(extra: Dp) = layout { measurable, constraints ->
  val widest = measurable.maxIntrinsicWidth(constraints.maxHeight) + extra.roundToPx()
  val width = widest.coerceIn(constraints.minWidth, constraints.maxWidth)
  val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
  layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
