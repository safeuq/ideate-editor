package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DEBUG_WINDOW
import io.github.safeuq.ideate.client.session.NotificationBalloon
import io.github.safeuq.ideate.client.session.NotificationEntry
import io.github.safeuq.ideate.client.session.NotificationsModel
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.OutlinedButton
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts
import io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.medium
import io.github.safeuq.ideate.client.ui.theme.small
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val FIND = "Find"

/**
 * The Notifications tool window (`NotificationContent`): the Find field while it is shown, then
 * Suggestions above the Timeline, each only while it has an entry.
 */
@Composable
internal fun NotificationsToolWindow(session: ClientSession, modifier: Modifier = Modifier) {
  val model = session.notifications
  // Opening closes the balloons, hiding marks what was seen as read; NotificationContent.isVisible.
  DisposableEffect(model) {
    session.balloons.closeAll()
    onDispose { model.markAllRead() }
  }
  val entries by model.entries.collectAsState()
  val query by model.query.collectAsState()
  var filter by remember { mutableStateOf(query.orEmpty()) }
  LaunchedEffect(query) {
    if (!query.isNullOrEmpty()) delay(NotificationsLook.SEARCH_DELAY_MILLIS)
    filter = query.orEmpty()
  }
  val shown = remember(entries, filter) { entries.filter { matches(it.balloon, filter) } }
  val now by
    produceState(System.currentTimeMillis()) {
      while (true) {
        delay(NotificationsLook.TIME_REFRESH_MILLIS)
        value = System.currentTimeMillis()
      }
    }
  Column(
    modifier
      .onPreviewKeyEvent { event ->
        val isFind =
          event.type == KeyEventType.KeyDown &&
            keyStrokeOf(event)?.let { FIND in KeymapShortcuts.actionIdsFor(it) } == true
        if (isFind) showFind(model)
        isFind
      }
      .focusable(),
  ) {
    query?.let { text ->
      FindField(text, hasNoMatch = filter.isNotEmpty() && shown.isEmpty()) {
        model.query.value = it
      }
      Spacer(Modifier.height(4.dp))
    }
    val (suggestions, timeline) = shown.partition { it.isSuggestion }
    when {
      shown.isEmpty() -> if (query == null) EmptyText()
      timeline.isEmpty() -> Suggestions(suggestions, model, now)
      suggestions.isEmpty() -> Timeline(timeline, model, now)
      else -> SuggestionsAndTimeline(suggestions, timeline, model, now)
    }
  }
}

private fun showFind(model: NotificationsModel) {
  if (model.query.value == null) model.query.value = ""
}

/** The window's own rows of its ⋮ menu: `NotificationsToolWindowFactory`'s gear actions. */
internal fun notificationsGearMenu(model: NotificationsModel): List<MenuEntry> {
  val hasEntries = model.entries.value.isNotEmpty()
  return listOf(
    MenuItem(
      IdeateBundle.message("notifications.find"),
      ActionMenus.shortcutText(FIND),
      iconPath = "expui/general/search.svg",
    ) {
      showFind(model)
    },
    MenuSeparator,
    MenuItem(
      IdeateBundle.message("action.ClearAllNotifications.text"),
      enabled = hasEntries,
      iconPath = "expui/general/delete.svg",
      onClick = model::clearAll,
    ),
    MenuItem(
      IdeateBundle.message("action.MarkAllNotificationsAsReadAction.text"),
      enabled = hasEntries,
      onClick = model::expireAll,
    ),
    MenuSeparator,
  )
}

/**
 * The dot on the window's button (`ActionCenter`'s icon): an unread error or important suggestion
 * has the error color, any other unread one the info color.
 */
internal enum class NotificationsBadge(val colorKey: String) {
  ERROR("IconBadge.errorBackground"),
  INFO("IconBadge.infoBackground"),
}

internal fun badgeOf(entries: List<NotificationEntry>): NotificationsBadge? {
  val unread = entries.filter { it.isNew }
  return when {
    unread.any { it.balloon.type == NotificationBalloon.Type.ERROR || it.isImportantSuggestion } ->
      NotificationsBadge.ERROR
    unread.isNotEmpty() -> NotificationsBadge.INFO
    else -> null
  }
}

/** The dots on the tool window buttons, by the window's id. */
@Composable
internal fun toolWindowBadges(session: ClientSession, isDebugRunning: Boolean): Map<String, Color> {
  // Only the badge: a new entry that doesn't change it must not recompose the screen.
  val badge by
    remember(session) { session.notifications.entries.map(::badgeOf).distinctUntilChanged() }
      .collectAsState(null)
  return buildMap {
    if (isDebugRunning) put(DEBUG_WINDOW, Islands.color("IconBadge.successBackground"))
    badge?.let { put(ToolWindow.NOTIFICATIONS.id, Islands.color(it.colorKey)) }
  }
}

/** `NotificationComponent.applySearchQuery`: any case, in the texts as the backend wrote them. */
internal fun matches(balloon: NotificationBalloon, query: String): Boolean =
  query.isEmpty() ||
    (listOf(balloon.title, balloon.content) + balloon.actions.map { it.text }).any {
      it.contains(query, ignoreCase = true)
    }

/** An entry's time: the time of day today, "Yesterday", else the date. */
internal fun entryTime(
  thenMillis: Long,
  nowMillis: Long,
  zone: ZoneId = ZoneId.systemDefault(),
  locale: Locale = Locale.getDefault(),
): String {
  val then = Instant.ofEpochMilli(thenMillis).atZone(zone)
  val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
  return when (then.toLocalDate()) {
    today -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(then)
    today.minusDays(1) -> IdeateBundle.message("date.format.yesterday")
    else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale).format(then)
  }
}

/** `createSearchComponent`; Escape hides it, which also ends the search. */
@Composable
private fun FindField(text: String, hasNoMatch: Boolean, onChange: (String?) -> Unit) {
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { focus.requestFocus() }
  val color = if (hasNoMatch) Islands.searchNotFound else Islands.color("ToolWindow.background")
  Column(Modifier.background(color)) {
    Box(
      Modifier.fillMaxWidth()
        .height(NotificationsLook.findHeight - 1.dp)
        .padding(horizontal = 8.dp),
      contentAlignment = Alignment.CenterStart,
    ) {
      SearchTextField(
        text,
        onChange,
        Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { event ->
          val isEscape = event.type == KeyEventType.KeyDown && event.key == Key.Escape
          if (isEscape) onChange(null)
          isEscape
        },
        placeholder = "",
        undecorated = true,
        selectAllAtStart = true,
      )
    }
    PanelLine(vertical = false)
  }
}

@Composable
private fun EmptyText() =
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    BasicText(
      IdeateBundle.message("notifications.toolwindow.empty.text.first.line") +
        "\n" +
        IdeateBundle.message("notifications.toolwindow.empty.text.second.line"),
      style =
        LocalClientFonts.current
          .uiWrappedText(color = Islands.contextHelpForeground)
          .copy(textAlign = TextAlign.Center),
    )
  }

@Composable
private fun Suggestions(
  entries: List<NotificationEntry>,
  model: NotificationsModel,
  now: Long,
  list: LazyListState = rememberLazyListState(),
) =
  EntryGroup(
    IdeateBundle.message("notifications.toolwindow.suggestions"),
    entries,
    model,
    now,
    list,
  )

@Composable
private fun Timeline(entries: List<NotificationEntry>, model: NotificationsModel, now: Long) =
  EntryGroup(
    IdeateBundle.message("notifications.toolwindow.timeline"),
    entries,
    model,
    now,
    rememberLazyListState(),
    onClearAll = model::clearTimeline,
  )

/**
 * `NotificationContent`'s splitter: the suggestions are as high as they need, half of the window at
 * most, until the user drags the line.
 */
@Composable
private fun SuggestionsAndTimeline(
  suggestions: List<NotificationEntry>,
  timeline: List<NotificationEntry>,
  model: NotificationsModel,
  now: Long,
) {
  var dragged by remember { mutableStateOf<Float?>(null) }
  val list = rememberLazyListState()
  // Known only while the last row is in view; else they need more than they have.
  val listHeight by
    remember(list) {
      derivedStateOf {
        val layout = list.layoutInfo
        val last = layout.visibleItemsInfo.lastOrNull()
        val first = layout.visibleItemsInfo.firstOrNull()
        if (first == null || last == null || last.index != layout.totalItemsCount - 1) null
        else if (first.index != 0) null else last.offset + last.size - first.offset
      }
    }
  BoxWithConstraints {
    val needed = listHeight?.let {
      with(LocalDensity.current) { it.toDp() } + NotificationsLook.titleRowHeight + 10.dp
    }
    val fitting = needed?.let { (it / maxHeight).coerceAtMost(0.5f) } ?: 0.5f
    SplitPane(
      stacked = true,
      dragged ?: fitting,
      { dragged = it },
      Modifier.fillMaxSize(),
      gap = 1.dp,
      gapColor = Islands.separator,
      first = { Suggestions(suggestions, model, now, list) },
      second = { Timeline(timeline, model, now) },
    )
  }
}

/** `NotificationGroupComponent`: the title, "Clear all" on the Timeline's, and the entries. */
@Composable
private fun EntryGroup(
  title: String,
  entries: List<NotificationEntry>,
  model: NotificationsModel,
  now: Long,
  list: LazyListState,
  onClearAll: (() -> Unit)? = null,
) {
  val fonts = LocalClientFonts.current
  Column(Modifier.fillMaxSize()) {
    Row(
      Modifier.fillMaxWidth()
        .height(NotificationsLook.titleRowHeight)
        .padding(start = 18.dp, end = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicText(title, Modifier.weight(1f), fonts.medium(Islands.contextHelpForeground))
      if (onClearAll != null)
        Link(
          IdeateBundle.message("notifications.toolwindow.timeline.clear.all"),
          onClearAll,
          style = fonts.medium(),
        )
    }
    LazyColumn(
      Modifier.fillMaxSize(),
      list,
      PaddingValues(start = 8.dp, end = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      items(entries, key = { it.serial }) { Entry(it, model, now) }
    }
  }
}

/**
 * `NotificationComponent`: the icon, then the title, the text and the actions. The time is on the
 * first line there is; a suggestion has none.
 */
@Composable
private fun Entry(entry: NotificationEntry, model: NotificationsModel, now: Long) {
  val balloon = entry.balloon
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  val background =
    when {
      entry.isNew && hovered ->
        Islands.color("NotificationsToolwindow.newNotification.hoverBackground")
      entry.isNew -> Islands.color("NotificationsToolwindow.newNotification.background")
      hovered -> Islands.color("NotificationsToolwindow.Notification.hoverBackground")
      else -> Color.Transparent
    }
  val onLink = { address: String -> if (!entry.isExpired) balloon.onLink(address) }
  val linkColor = Islands.link
  val title = remember(entry, linkColor) { balloonText(balloon.title, linkColor, onLink) }
  val content = remember(entry, linkColor) { balloonText(balloon.content, linkColor, onLink) }
  val actions =
    balloon.actions.map { action ->
      NotificationBalloon.Action(action.text) {
        model.markRead(entry.serial)
        action.run()
      }
    }
  val style = LocalClientFonts.current.uiWrappedText()
  // A finger can't hover, so after a touch the button always shows (docs/deviations.md, D76).
  val dots =
    @Composable {
      if (!entry.isExpired)
        NotificationDots(
          balloon,
          model,
          NotificationsLook.dots,
          isShown = hovered || LastPress.isFinger,
        )
    }
  Box(Modifier.hoverable(hover)) {
    Row(
      Modifier.fillMaxWidth()
        .testTag("notification-entry")
        .background(background, RoundedCornerShape(NotificationsLook.radius))
        .padding(start = 10.dp, top = 10.dp, bottom = 10.dp),
    ) {
      LocalIcons.current.painter(balloon.iconPath ?: iconOf(balloon.type))?.let {
        Image(it, null, Modifier.size(16.dp))
      }
      Column(
        Modifier.padding(start = 7.dp, end = 10.dp).weight(1f),
        Arrangement.spacedBy(8.dp),
      ) {
        val texts =
          listOfNotNull(
            title
              .takeIf { it.isNotEmpty() }
              ?.let {
                it to if (content.isEmpty()) style else style.copy(fontWeight = FontWeight.Bold)
              },
            content.takeIf { it.isNotEmpty() }?.let { it to style },
          )
        texts.forEachIndexed { index, (text, textStyle) ->
          Row {
            SelectionContainer(Modifier.weight(1f)) { BasicText(text, style = textStyle) }
            if (index == 0 && !entry.isSuggestion) EntryTime(entry.timestamp, now, dots)
          }
        }
        if (actions.isNotEmpty())
          Row {
            Box(Modifier.weight(1f)) {
              if (entry.isSuggestion) SuggestionActions(actions)
              else TimelineActions(actions, isEnabled = !entry.isExpired)
            }
            if (texts.isEmpty() && !entry.isSuggestion) EntryTime(entry.timestamp, now, dots)
          }
      }
    }
    if (entry.isSuggestion)
      Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 5.dp)) { dots() }
  }
}

@Composable
private fun EntryTime(timestamp: Long, now: Long, dots: @Composable () -> Unit) {
  val tooltip =
    remember(timestamp) {
      DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))
    }
  Row {
    // Its room stays free while it is hidden, and it makes no line higher.
    Box(
      Modifier.size(NotificationsLook.dots, 0.dp)
        .wrapContentHeight(Alignment.Top, unbounded = true),
    ) {
      dots()
    }
    Box(Modifier.padding(start = 10.dp, top = 3.dp, end = 10.dp)) {
      HelpTooltip(tooltip, TooltipAlignment.BOTTOM) {
        BasicText(
          entryTime(timestamp, now),
          style = LocalClientFonts.current.small(Islands.contextHelpForeground),
        )
      }
    }
  }
}

/** Whether the last press on the screen was a finger's. */
internal object LastPress {
  var isFinger by mutableStateOf(false)
}

/**
 * The ⋯ of a balloon (`NotificationBalloonActionProvider.showMorePopup`) and of an entry
 * (`NotificationComponent.createPopupAction`). "Settings…" is there for a group the page lists.
 * With [isShown] false it stays only while its menu is open.
 */
@Composable
internal fun NotificationDots(
  balloon: NotificationBalloon,
  model: NotificationsModel,
  size: Dp,
  isShown: Boolean = true,
) {
  var isOpen by remember { mutableStateOf(false) }
  if (!isShown && !isOpen) return
  Box {
    IconButton(
      MORE_ICON,
      IdeateBundle.message("tooltip.turn.notification.off"),
      { isOpen = true },
      size = size,
      selected = isOpen,
    )
    if (isOpen) {
      val project = model.project()
      val settings =
        if (balloon.groupId in model.groups.value)
          listOf(
            MenuItem(IdeateBundle.message("notification.settings.action.text")) {
              model.onSettings(balloon.groupId)
            },
            MenuSeparator,
          )
        else emptyList()
      val menu =
        settings +
          listOfNotNull(
            project?.let {
              MenuItem(
                IdeateBundle.message("notifications.toolwindow.dont.show.again.for.this.project"),
              ) {
                model.turnOff(balloon, it)
              }
            },
            MenuItem(IdeateBundle.message("notifications.toolwindow.dont.show.again")) {
              model.turnOff(balloon)
            },
          )
      DropDownMenu(menu, beside = false) { isOpen = false }
    }
  }
}

/** A button for the first action; the others are a link, or under "More" when there are more. */
@Composable
private fun SuggestionActions(actions: List<NotificationBalloon.Action>) =
  Row(
    horizontalArrangement = Arrangement.spacedBy(NotificationsLook.actionGap),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    OutlinedButton(actions.first().text, onClick = actions.first().run)
    when {
      actions.size == 2 -> Link(actions[1].text, actions[1].run)
      actions.size > 2 -> MoreActions(actions.drop(1), isEnabled = true)
    }
  }

/** `DropDownActionLayout`: the last actions that don't fit in the row go under "More". */
@Composable
private fun TimelineActions(actions: List<NotificationBalloon.Action>, isEnabled: Boolean) =
  BoxWithConstraints {
    val measurer = rememberTextMeasurer()
    val style = LocalClientFonts.current.uiWrappedText()
    val fitting =
      with(LocalDensity.current) {
        fun widthOf(text: String) = measurer.measure(text, style, maxLines = 1).size.width.toDp()
        val more = widthOf(IdeateBundle.message("notifications.action.more")) + 16.dp
        fittingActions(
          actions.map { widthOf(it.text).value },
          NotificationsLook.actionGap.value,
          more.value,
          maxWidth.value,
        )
      }
    Row(horizontalArrangement = Arrangement.spacedBy(NotificationsLook.actionGap)) {
      for (action in actions.take(fitting)) Link(action.text, action.run, enabled = isEnabled)
      if (fitting < actions.size) MoreActions(actions.drop(fitting), isEnabled)
    }
  }

/** How many of the actions [widths] wide go into [room], with [more] after them if not all do. */
internal fun fittingActions(widths: List<Float>, gap: Float, more: Float, room: Float): Int {
  if (widths.size < 2 || widths.sum() + gap * (widths.size - 1) <= room) return widths.size
  return (widths.size - 1 downTo 1).firstOrNull { count ->
    widths.take(count).sum() + gap * count + more <= room
  } ?: 0
}

/** `MoreAction`: a link that opens the list of [actions]. */
@Composable
private fun MoreActions(actions: List<NotificationBalloon.Action>, isEnabled: Boolean) {
  var isOpen by remember { mutableStateOf(false) }
  Box {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Link(
        IdeateBundle.message("notifications.action.more"),
        { isOpen = true },
        enabled = isEnabled,
      )
      LocalIcons.current.painter("expui/general/chevronDown.svg")?.let {
        Image(it, null, Modifier.size(16.dp))
      }
    }
    if (isOpen)
      DropDownMenu(actions.map { MenuItem(it.text, onClick = it.run) }, beside = false) {
        isOpen = false
      }
  }
}

/** Sizes measured in JetBrains Client 263.7307.200 (docs/plans/notifications.md). */
private object NotificationsLook {
  val findHeight = 35.dp
  /** 8 above and below the title, which is 15 high. */
  val titleRowHeight = 31.dp
  /** Half of `Notification.arc`. */
  val radius = 6.dp
  /** The ⋯ button; 10 right of it is the time. */
  val dots = 22.dp
  val actionGap = 16.dp
  const val SEARCH_DELAY_MILLIS = 100L
  const val TIME_REFRESH_MILLIS = 30_000L
}
