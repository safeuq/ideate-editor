package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jetbrains.codeWithMe.model.RdNotificationDisplayType
import com.jetbrains.codeWithMe.model.RdNotificationGroupModel
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.DoNotAskGroup
import io.github.safeuq.ideate.client.session.DoNotAskNotifications
import io.github.safeuq.ideate.client.session.NotificationsConfiguration
import io.github.safeuq.ideate.client.session.NotificationsModel
import io.github.safeuq.ideate.client.session.NotificationsState
import io.github.safeuq.ideate.client.session.PopupRow
import io.github.safeuq.ideate.client.session.naturalCompare
import io.github.safeuq.ideate.client.session.speedSearchMatcher
import io.github.safeuq.ideate.client.ui.component.CheckboxRow
import io.github.safeuq.ideate.client.ui.component.ComboBox
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.withLargerText

/** What the user changed on the Notifications page, saved by OK or Apply. */
internal class NotificationsPageChanges {
  /** The groups to turn on again. */
  private var turnedOn by mutableStateOf(emptySet<DoNotAskGroup>())
  /** Null: nothing changed. */
  private var changed by mutableStateOf<NotificationsState?>(null)

  val configuration: NotificationsState
    get() = changed ?: NotificationsConfiguration.state

  val doNotAskGroups: List<DoNotAskGroup>
    get() = DoNotAskNotifications.groups - turnedOn

  val isModified: Boolean
    get() = turnedOn.isNotEmpty() || configuration != NotificationsConfiguration.state

  fun change(configuration: NotificationsState) {
    changed = configuration
  }

  fun turnOn(group: DoNotAskGroup) {
    turnedOn += group
  }

  fun apply() {
    if (turnedOn.isNotEmpty()) DoNotAskNotifications.clearDoNotAsk(turnedOn)
    if (configuration != NotificationsConfiguration.state)
      NotificationsConfiguration.apply(configuration)
    reset()
  }

  fun reset() {
    turnedOn = emptySet()
    changed = null
  }
}

/**
 * Settings | Appearance & Behavior | Notifications (`NotificationsConfigurableUi`): the balloons'
 * check box, the list of [groups] with the settings of the selected one beside it, and the groups
 * turned off with "Don't Show Again". Without the system's notifications, the balloons' place,
 * sounds and reading aloud (docs/deviations.md, D76). [initialGroup]: the id of the group to open
 * with (`enableSearch`).
 */
@Composable
internal fun NotificationsPage(
  groups: Collection<RdNotificationGroupModel>,
  changes: NotificationsPageChanges,
  initialGroup: String? = null,
) {
  val listed =
    remember(groups) {
      groups
        .filter { !it.hideFromSettings && !it.id.startsWith(LIGHTWEIGHT_PREFIX) }
        .sortedWith { first, second -> naturalCompare(first.shownTitle, second.shownTitle) }
    }
  var selectedId by remember { mutableStateOf(initialGroup) }
  val selected = listed.firstOrNull { it.id == selectedId } ?: listed.firstOrNull()
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val isOneColumn = maxWidth < NotificationsPageLook.twoColumns
    val pageHeight = maxHeight
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
      CheckboxRow(
        IdeateBundle.message("notifications.configurable.display.balloon.notifications"),
        changes.configuration.showBalloons,
        Modifier.padding(start = 12.dp, top = 7.dp, bottom = 8.dp),
      ) {
        changes.change(changes.configuration.copy(showBalloons = it))
      }
      val list =
        @Composable { modifier: Modifier ->
          GroupList(listed, selected, { selectedId = it.id }, modifier)
        }
      if (isOneColumn) {
        list(Modifier.padding(horizontal = 16.dp).fillMaxWidth())
        selected?.let { GroupSettings(it, changes, Modifier.padding(start = 12.dp, top = 8.dp)) }
      } else
        Row {
          list(Modifier.padding(start = 16.dp).width(NotificationsPageLook.listWidth))
          // The label starts 17 right of the list; the check boxes' insets are 4.
          selected?.let { GroupSettings(it, changes, Modifier.padding(start = 13.dp)) }
        }
      var turnedOff by remember { mutableStateOf<DoNotAskGroup?>(null) }
      val above =
        if (isOneColumn) NotificationsPageLook.aboveOneColumn else NotificationsPageLook.above
      Box(
        Modifier.height((pageHeight - above).coerceAtLeast(NotificationsPageLook.doNotAskLeast)),
      ) {
        AddEditDeleteListPanel(
          IdeateBundle.message("notifications.configurable.do.not.ask.title"),
          IdeateBundle.message("notifications.configurable.do.not.ask.empty"),
          changes.doNotAskGroups,
          ::doNotAskText,
          turnedOff,
          { turnedOff = it },
          changes::turnOn,
          paddingTop = 21.dp,
          titleHeight = 23.dp,
        )
      }
    }
  }
}

/** `NotificationSettingsUi`: the popup type and the check box of [group]. */
@Composable
private fun GroupSettings(
  group: RdNotificationGroupModel,
  changes: NotificationsPageChanges,
  modifier: Modifier,
) {
  val configuration = changes.configuration
  val settings = configuration.settingsOf(group)
  Column(modifier) {
    Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      BasicText(
        IdeateBundle.message("notifications.configurable.column.popup"),
        Modifier.padding(end = 3.dp),
        style = LocalClientFonts.current.label(),
      )
      val types = displayTypesOf(group)
      ComboBox(
        titleOf(
          if (configuration.showBalloons) settings.displayType else RdNotificationDisplayType.NONE,
        ),
        NotificationsPageLook.typeWidth,
        rows = { types.map { PopupRow(null, titleOf(it)) } },
        selected = { types.indexOf(settings.displayType) },
        onChoose = {
          changes.change(configuration.with(group, settings.copy(displayType = types[it])))
        },
        enabled = configuration.showBalloons,
      )
    }
    val isAlwaysListed = group.id in NotificationsModel.ALWAYS_LISTED
    CheckboxRow(
      IdeateBundle.message("notifications.configurable.column.toolwindow"),
      settings.isShouldLog || isAlwaysListed,
      Modifier.padding(top = 7.dp),
      enabled = !isAlwaysListed,
    ) {
      changes.change(configuration.with(group, settings.copy(isShouldLog = it)))
    }
  }
}

/** `createComboboxModel`: a tool window's balloon only for a group that has a tool window. */
internal fun displayTypesOf(group: RdNotificationGroupModel): List<RdNotificationDisplayType> =
  listOfNotNull(
    RdNotificationDisplayType.NONE,
    RdNotificationDisplayType.BALLOON,
    RdNotificationDisplayType.STICKY_BALLOON,
    RdNotificationDisplayType.TOOL_WINDOW.takeIf {
      group.toolwindowId != null || group.displayType == it
    },
  )

/** `NotificationDisplayType.getTitle`. */
private fun titleOf(type: RdNotificationDisplayType) =
  when (type) {
    RdNotificationDisplayType.NONE -> IdeateBundle.message("notification.type.no.popup")
    RdNotificationDisplayType.BALLOON -> IdeateBundle.message("notification.type.balloon")
    RdNotificationDisplayType.STICKY_BALLOON ->
      IdeateBundle.message("notification.type.sticky.balloon")
    RdNotificationDisplayType.TOOL_WINDOW ->
      IdeateBundle.message("notification.type.tool.window.balloon")
  }

/** `createNotificationList`; typing looks for a group (`ListSpeedSearch`). */
@Composable
private fun GroupList(
  groups: List<RdNotificationGroupModel>,
  selected: RdNotificationGroupModel?,
  onSelect: (RdNotificationGroupModel) -> Unit,
  modifier: Modifier,
) {
  val focus = remember { FocusRequester() }
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  val listState = rememberLazyListState()
  val place = groups.indexOf(selected)
  var search by remember { mutableStateOf("") }
  if (!focused && search.isNotEmpty()) search = ""

  fun isMatch(group: RdNotificationGroupModel, text: String) =
    speedSearchMatcher(text)?.matches(group.shownTitle) == true

  /** The match at or after the selected row, else the first one. */
  fun searchFor(text: String) {
    search = text
    if (text.isEmpty()) return
    val from = place.coerceAtLeast(0)
    (groups.drop(from) + groups.take(from)).firstOrNull { isMatch(it, text) }?.let(onSelect)
  }

  fun move(steps: Int) {
    val target =
      if (search.isEmpty()) groups.getOrNull((place + steps).coerceIn(0, groups.lastIndex))
      else {
        val matches = groups.filter { isMatch(it, search) }
        matches.getOrNull((matches.indexOf(selected) + steps).coerceIn(0, matches.lastIndex))
      }
    target?.let(onSelect)
  }

  fun onKey(event: KeyEvent): Boolean {
    when (event.key) {
      Key.DirectionUp -> if (groups.isNotEmpty()) move(-1)
      Key.DirectionDown -> if (groups.isNotEmpty()) move(1)
      Key.PageUp -> if (groups.isNotEmpty()) move(-NotificationsPageLook.PAGE_ROWS)
      Key.PageDown -> if (groups.isNotEmpty()) move(NotificationsPageLook.PAGE_ROWS)
      Key.MoveHome -> groups.firstOrNull()?.let(onSelect)
      Key.MoveEnd -> groups.lastOrNull()?.let(onSelect)
      Key.Escape -> if (search.isEmpty()) return false else searchFor("")
      Key.Backspace -> if (search.isEmpty()) return false else searchFor(search.dropLast(1))
      else -> {
        val typed = event.utf16CodePoint
        if (event.isCtrlPressed || event.isMetaPressed || typed !in 0x20..0xFFFE || typed == 0x7F)
          return false
        val character = typed.toChar()
        if (search.isEmpty() && !character.isLetterOrDigit() && character !in PUNCTUATION_MARKS)
          return false
        searchFor(search + character)
      }
    }
    return true
  }

  Box(modifier.height(NotificationsPageLook.listHeight).zIndex(1f)) {
    val name = IdeateBundle.message("configurable.notifications.name")
    LazyColumn(
      Modifier.fillMaxSize()
        .border(1.dp, Islands.borders)
        .padding(1.dp)
        .focusRequester(focus)
        .onKeyEvent { it.type == KeyEventType.KeyDown && onKey(it) }
        .focusable(interactionSource = interaction)
        .semantics { contentDescription = name },
      listState,
    ) {
      itemsIndexed(groups, { _, group -> group.id }) { index, group ->
        val background =
          when {
            index != place -> Color.Transparent
            focused -> Islands.selectionBackground
            else -> Islands.selectionInactiveBackground
          }
        Box(
          Modifier.fillMaxWidth()
            .height(NotificationsPageLook.rowHeight.withLargerText())
            .semantics { this.selected = index == place }
            .focusProperties { canFocus = false }
            .clickable(interactionSource = null, indication = null) {
              onSelect(group)
              focus.requestFocus()
            }
            .padding(horizontal = 8.dp)
            .background(background, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp),
          Alignment.CenterStart,
        ) {
          BasicText(
            group.shownTitle,
            style = LocalClientFonts.current.label(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
    if (search.isNotEmpty())
      Box(Modifier.offset(y = -NotificationsPageLook.searchAbove)) {
        SpeedSearchField(search, hasMatch = selected?.let { isMatch(it, search) } == true)
      }
  }
  LaunchedEffect(place) {
    if (place < 0) return@LaunchedEffect
    val layout = listState.layoutInfo
    val row = layout.visibleItemsInfo.firstOrNull { it.index == place }
    val rowHeight = layout.visibleItemsInfo.firstOrNull()?.size ?: 0
    when {
      row != null && row.offset >= 0 && row.offset + row.size <= layout.viewportEndOffset -> Unit
      place <= listState.firstVisibleItemIndex -> listState.scrollToItem(place)
      else -> listState.scrollToItem(place, rowHeight - layout.viewportEndOffset)
    }
  }
}

/** A group without a title is listed by its id. */
private val RdNotificationGroupModel.shownTitle: String
  get() = title ?: id

/** `NotificationsConfiguration.LIGHTWEIGHT_PREFIX`: groups that aren't listed. */
private const val LIGHTWEIGHT_PREFIX = "LIGHTWEIGHT"

/** Measured in JetBrains Client 263.7307.200 (docs/plans/notifications.md). */
private object NotificationsPageLook {
  val listWidth = 386.dp
  val listHeight = 213.dp
  val rowHeight = 24.dp
  const val PAGE_ROWS = 8
  val typeWidth = 133.dp
  /** The list, and beside it the popup type's label and combo box. */
  val twoColumns = 650.dp
  /** Over the list of turned off groups; on a narrow page the group's settings are there too. */
  val above = 253.dp
  val aboveOneColumn = 327.dp
  /** Below this the page scrolls. */
  val doNotAskLeast = 160.dp
  val searchAbove = 30.dp
}

/**
 * E.g. "Compiler", or "Compiler (alpha, me@build.example)" for one project. IntelliJ writes "This
 * Project", but Ideate's list has those of every project.
 */
internal fun doNotAskText(group: DoNotAskGroup): String {
  val project = group.project ?: return group.title
  val host = project.address.substringAfter(':')
  return "${group.title} (${project.path.trimEnd('/').substringAfterLast('/')}, $host)"
}
