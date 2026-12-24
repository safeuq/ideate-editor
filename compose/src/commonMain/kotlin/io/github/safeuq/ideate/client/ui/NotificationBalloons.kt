package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.BalloonLayout
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.NotificationBalloon
import io.github.safeuq.ideate.client.session.NotificationsModel
import io.github.safeuq.ideate.client.session.SettingsOpen
import io.github.safeuq.ideate.client.session.SettingsTree
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.htmlText
import io.github.safeuq.ideate.client.ui.keymap.SystemShortcuts
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The session's balloons over the screen (`BalloonLayoutImpl`): in the bottom right corner of
 * [area], the part of the window between the stripes and the status bar, the oldest lowest, and
 * above them the ports refused to the backend, which stay until closed and don't count. They never
 * take the keyboard's focus.
 */
@Composable
internal fun NotificationBalloons(
  session: ClientSession,
  area: Rect,
  /** A phone's width: only the newest balloon shows (docs/deviations.md, D63). */
  isNarrow: Boolean,
  /** The row to keep free, from top to bottom in the window: the caret's, while one types. */
  caretRow: () -> ClosedFloatingPointRange<Float>?,
) {
  val portForwarding = session.connection.portForwarding
  val refusals by portForwarding.refusals.collectAsState()
  val refused =
    remember(refusals) {
      if (refusals.isEmpty()) null
      else BalloonLayout.Shown(refusedPortsBalloon(refusals, portForwarding::closeRefusals), 0)
    }
  val notifications by session.balloons.balloons.collectAsState()
  val shown = (if (isNarrow) notifications.takeLast(1) else notifications) + listOfNotNull(refused)
  if (shown.isEmpty() || area.isEmpty) return
  val density = LocalDensity.current
  val width =
    with(density) { minOf(BalloonLook.width, area.width.toDp() - BalloonLook.windowMargin * 2) }
  val inset =
    with(density) { if (width < BalloonLook.width) BalloonLook.windowMargin.roundToPx() else 0 }
  Layout(
    {
      for (each in shown) key(each.balloon) {
        Balloon(
          each.balloon,
          each.more,
          session.notifications.takeIf { each !== refused },
          width,
          { session.showToolWindow(ToolWindow.NOTIFICATIONS.id) },
          { session.balloons.remove(each.balloon) },
          {
            session.balloons.closeAll()
            portForwarding.closeRefusals()
          },
        )
      }
    },
    Modifier.fillMaxSize().focusProperties { onEnter = { cancelFocusChange() } }.focusGroup(),
  ) { measurables, constraints ->
    val balloons = measurables.map {
      it.measure(Constraints(maxWidth = width.roundToPx(), maxHeight = area.height.toInt()))
    }
    layout(constraints.maxWidth, constraints.maxHeight) {
      // [area] counts from the root; on a phone this layer starts below the system's status bar.
      val origin = coordinates?.positionInRoot()?.round() ?: IntOffset.Zero
      val tops = balloonTops(balloons.map { it.height }, area, caretRow())
      balloons.forEachIndexed { index, balloon ->
        tops[index]?.let {
          balloon.place(area.right.toInt() - inset - balloon.width - origin.x, it - origin.y)
        }
      }
    }
  }
}

/**
 * Where balloons [heights] high go in [area], the first lowest: upwards from its bottom, or
 * downwards from its top when they would cover [caretRow] and don't there. The oldest that has no
 * room gets none, as `BalloonLayoutImpl.createColumns` drops it.
 */
internal fun balloonTops(
  heights: List<Int>,
  area: Rect,
  caretRow: ClosedFloatingPointRange<Float>?,
): List<Int?> {
  var room = area.height
  // The newest first.
  val shown = heights.asReversed().takeWhile { height -> (room - height).also { room = it } >= 0 }
  val total = shown.sum()
  fun covers(top: Float) =
    caretRow != null && caretRow.start < top + total && caretRow.endInclusive > top
  val atTop = covers(area.bottom - total) && !covers(area.top)
  var top = if (atTop) area.top.toInt() else area.bottom.toInt() - total
  val tops = shown.map { height -> top.also { top += height } }
  return List(heights.size - shown.size) { null } + tops.asReversed()
}

/**
 * `SystemShortcuts.doNotify`: once per run, when a key that macOS also uses reached Ideate. Modify
 * Shortcut opens the dialog for the action, Modify Shortcuts the Keymap page.
 */
@Composable
internal fun SystemShortcutsNotice(session: ClientSession) {
  val uriHandler = LocalUriHandler.current
  val pressed = SystemShortcuts.pressed ?: return
  LaunchedEffect(pressed) {
    // The action's name comes from the keymap's tree, which is read on the first need.
    session.readActionGroups()
    withTimeoutOrNull(NAME_WAIT_MILLIS) { session.actionGroupsKnown.first { it } }
    val name =
      withContext(Dispatchers.Default) { session.actionSearch.placeOf(pressed.actionId)?.name }
    session.notifications.notify(
      shortcutConflictBalloon(
        pressed,
        name ?: pressed.actionId,
        onModify = {
          if (pressed.others > 0) session.openSettingsWindow(SettingsOpen(SettingsTree.KEYMAP))
          else session.assignShortcut(pressed.actionId)
        },
        onChangeSystem = { uriHandler.openUri(MAC_KEYBOARD_SETTINGS) },
        close = session.notifications::expire,
      ),
    )
    // Last: it ends this effect.
    SystemShortcuts.pressed = null
  }
}

private const val NAME_WAIT_MILLIS = 5_000L

/** System Settings | Keyboard; IntelliJ asks for the same page through `osascript`. */
private const val MAC_KEYBOARD_SETTINGS =
  "x-apple.systempreferences:com.apple.Keyboard-Settings.extension?Shortcuts"

internal fun shortcutConflictBalloon(
  pressed: SystemShortcuts.Pressed,
  actionName: String,
  onModify: () -> Unit,
  onChangeSystem: () -> Unit,
  close: (NotificationBalloon) -> Unit,
): NotificationBalloon {
  lateinit var balloon: NotificationBalloon
  val hasOthers = pressed.others > 0
  val message =
    if (hasOthers)
      IdeateBundle.message(
        "notification.content.more.shortcut.conflict",
        actionName,
        pressed.others,
      )
    else
      IdeateBundle.message(
        "notification.content.shortcut.conflicts.with.macos.shortcut.modify",
        actionName,
        " '${pressed.system.name}'",
      )
  val modify =
    NotificationBalloon.Action(
      if (hasOthers) IdeateBundle.message("action.text.modify.shortcuts")
      else IdeateBundle.message("action.text.modify.shortcut"),
    ) {
      onModify()
      if (!hasOthers) close(balloon)
    }
  val mute =
    NotificationBalloon.Action(IdeateBundle.message("action.dont.show.again.text")) {
      SystemShortcuts.mute(pressed.actionId)
      close(balloon)
    }
  val change =
    NotificationBalloon.Action(
      IdeateBundle.message("action.text.change.system.shortcuts"),
      onChangeSystem,
    )
  balloon =
    NotificationBalloon(
      NotificationsModel.SHORTCUT_CONFLICTS,
      NotificationBalloon.Type.WARNING,
      IdeateBundle.message("notification.title.shortcuts.conflicts"),
      message.replace("&", "&amp;").replace("<", "&lt;"),
      actions = listOfNotNull(modify, mute, change.takeIf { !hasOthers }),
      fadeoutMillis = NotificationBalloon.STICKY_FADEOUT_MILLIS,
    )
  return balloon
}

/**
 * One balloon (`NotificationsManagerImpl.createBalloon`): the icon, the title, the text cut to 4
 * lines with the title and the actions counted in, and the actions. The arrow at the text's last
 * line shows up to 10 lines, which scroll.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Balloon(
  balloon: NotificationBalloon,
  more: Int,
  /** For the ⋯ button; null: a notice of Ideate's that can't be turned off. */
  dots: NotificationsModel?,
  width: Dp,
  onMore: () -> Unit,
  onClose: () -> Unit,
  onCloseAll: () -> Unit,
) {
  val hover = remember { MutableInteractionSource() }
  val hovered by hover.collectIsHoveredAsState()
  Fadeout(balloon, isPaused = hovered || !LocalWindowInfo.current.isWindowFocused) {
    onClose()
    balloon.onClosed()
  }
  val style = LocalClientFonts.current.label(Islands.notificationText)
  val linkColor = Islands.notificationLink
  val title = remember(balloon) { balloonText(balloon.title, linkColor, balloon.onLink) }
  val content = remember(balloon) { balloonText(balloon.content, linkColor, balloon.onLink) }
  val hasTitle = title.isNotEmpty()
  val hasContent = content.isNotEmpty()
  val hasActions = balloon.actions.isNotEmpty()
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  val textWidth = width - BalloonLook.textInsets
  val buttonsRoom = if (dots == null) BalloonLook.closeRoom else BalloonLook.dotsRoom
  val lines =
    remember(content, textWidth, style, density) {
      if (!hasContent) 0
      else
        measurer
          .measure(
            content,
            style,
            constraints = Constraints(maxWidth = with(density) { textWidth.roundToPx() }),
          )
          .lineCount
    }
  val collapsedLines = 4 - (if (hasTitle) 1 else 0) - (if (hasActions) 1 else 0)
  val isExpandable = lines > collapsedLines
  var isExpanded by remember { mutableStateOf(false) }
  // BalloonLayoutConfiguration.create: treeLines or twoLines.
  val isThreeLines =
    (hasTitle && hasContent && hasActions) || lines > (if (hasTitle || hasActions) 1 else 2)
  val look = if (isThreeLines) BalloonLook.threeLines else BalloonLook.twoLines
  Box(
    Modifier.fillMaxWidth()
      .testTag("notification-balloon")
      .semantics { liveRegion = LiveRegionMode.Polite }
      .notificationBody(Islands.notificationBackground, Islands.notificationBorder)
      .padding(LogpointBoxLayout.SHADOW.dp)
      .hoverable(hover)
      // A press on the balloon doesn't go on to what is under it.
      .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
  ) {
    Column(Modifier.fillMaxWidth().padding(BalloonLook.contentPadding)) {
      Row(Modifier.padding(top = look.top, bottom = look.bottom)) {
        LocalIcons.current.painter(balloon.iconPath ?: iconOf(balloon.type))?.let {
          Image(
            it,
            null,
            Modifier.padding(start = BalloonLook.iconX)
              .offset(y = look.iconY - look.top)
              .size(BalloonLook.icon),
          )
        }
        Column(
          Modifier.padding(start = BalloonLook.textX - BalloonLook.iconX - BalloonLook.icon)
            .weight(1f),
        ) {
          if (hasTitle)
            BasicText(
              title,
              Modifier.padding(end = buttonsRoom),
              style = if (hasContent) style.copy(fontWeight = FontWeight.Bold) else style,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          if (hasContent) {
            if (hasTitle) Box(Modifier.height(look.titleToContent))
            val lineHeight = with(density) { (measurer.measure("Xg", style).size.height).toDp() }
            Box(Modifier.fillMaxWidth()) {
              BasicText(
                content,
                Modifier.padding(
                    end = if (hasTitle) BalloonLook.expandRoom else buttonsRoom,
                  )
                  .then(
                    if (!isExpanded) Modifier
                    else
                      Modifier.heightIn(max = lineHeight * BalloonLook.MAX_LINES)
                        .verticalScroll(rememberScrollState()),
                  ),
                style = style,
                maxLines = if (isExpanded) Int.MAX_VALUE else collapsedLines,
                overflow = TextOverflow.Ellipsis,
              )
              if (isExpandable)
                IconButton(
                  if (isExpanded) "expui/general/chevronUp.svg"
                  else "expui/general/chevronDown.svg",
                  if (isExpanded) IdeateBundle.message("notification.collapse")
                  else IdeateBundle.message("notification.expand"),
                  { isExpanded = !isExpanded },
                  Modifier.align(Alignment.BottomEnd)
                    .padding(end = BalloonLook.closeOffset - BalloonLook.hoverGap),
                  size = BalloonLook.button,
                )
            }
          }
          if (hasActions) {
            Box(
              Modifier.height(if (hasContent) look.contentToActions else look.titleToActions),
            )
            // IntelliJ keeps one row and puts what doesn't fit in a list (D63).
            FlowRow(horizontalArrangement = Arrangement.spacedBy(BalloonLook.actionGap)) {
              for (action in balloon.actions) Link(
                action.text,
                action.run,
                Modifier.focusProperties { canFocus = false },
                color = Islands.notificationLink,
              )
            }
          }
        }
      }
      if (more > 0) MoreRow(more, onMore)
    }
    Row(
      Modifier.align(Alignment.TopEnd)
        .padding(
          top = BalloonLook.closeOffset - BalloonLook.hoverGap,
          end = BalloonLook.closeOffset - BalloonLook.hoverGap,
        ),
      Arrangement.spacedBy(BalloonLook.dotsGap),
    ) {
      if (dots != null) NotificationDots(balloon, dots, BalloonLook.button)
      CloseButton(
        onClose = {
          onClose()
          balloon.onClosed()
        },
        onCloseAll,
        Modifier,
      )
    }
  }
}

/**
 * `BalloonImpl.startSmartFadeoutTimer`: [onOver] after the balloon's time. The time stands still
 * while [isPaused]: the pointer is over the balloon, or the user is in another app.
 */
@Composable
private fun Fadeout(balloon: NotificationBalloon, isPaused: Boolean, onOver: () -> Unit) {
  val currentOnOver by rememberUpdatedState(onOver)
  var left by remember { mutableLongStateOf(balloon.fadeoutMillis ?: 0) }
  LaunchedEffect(isPaused) {
    if (isPaused || balloon.fadeoutMillis == null) return@LaunchedEffect
    val started = TimeSource.Monotonic.markNow()
    try {
      delay(left)
      currentOnOver()
    } finally {
      left = (left - started.elapsedNow().inWholeMilliseconds).coerceAtLeast(1)
    }
  }
}

/** `NotificationBalloonActionProvider`'s close button; with Alt it closes every balloon. */
@Composable
private fun CloseButton(onClose: () -> Unit, onCloseAll: () -> Unit, modifier: Modifier) {
  // The click's own Alt: the window learns of keys only while it has the focus.
  var isAltClick by remember { mutableStateOf(false) }
  val tooltip = IdeateBundle.message("tooltip.close.notification", if (IS_MAC) "⌥" else "Alt+")
  IconButton(
    "expui/general/close.svg",
    tooltip,
    { if (isAltClick) onCloseAll() else onClose() },
    modifier.pointerInput(Unit) {
      awaitPointerEventScope {
        while (true) isAltClick =
          awaitPointerEvent(PointerEventPass.Initial).keyboardModifiers.isAltPressed
      }
    },
    size = BalloonLook.button,
  )
}

/**
 * `createMergeAction`: the strip with "N more" under a balloon that took others' place; a click
 * opens the Notifications tool window (`ActionCenter.showLog`).
 */
@Composable
private fun MoreRow(more: Int, onClick: () -> Unit) {
  val line = Islands.notificationMoreLine
  Box(
    Modifier.fillMaxWidth()
      .focusProperties { canFocus = false }
      .clickable(onClick = onClick)
      .height(BalloonLook.moreHeight)
      .background(Islands.notificationMoreBackground)
      .drawBehind { drawRect(line, size = Size(size.width, 1.dp.toPx())) },
    contentAlignment = Alignment.Center,
  ) {
    val style = LocalClientFonts.current.label(Islands.notificationMoreText)
    BasicText(
      IdeateBundle.message("notification.manager.merge.n.more", more),
      // FontUtil.minusOne
      style = style.copy(fontSize = (style.fontSize.value - 1).sp, textAlign = TextAlign.Center),
    )
  }
}

/** `NotificationsUtil.getIcon` for a notification without its own icon. */
internal fun iconOf(type: NotificationBalloon.Type): String =
  when (type) {
    NotificationBalloon.Type.INFORMATION -> "expui/status/info.svg"
    NotificationBalloon.Type.WARNING -> "expui/status/warning.svg"
    NotificationBalloon.Type.ERROR -> "expui/status/error.svg"
  }

/**
 * [html] with its links going to [onLink]: nothing opens here by itself, and pictures aren't
 * loaded. `<p/>` is a line break, as in `NotificationsUtil.buildHtml`; longer than 10,000
 * characters it is cut, as there.
 */
internal fun balloonText(
  html: String,
  linkColor: Color,
  onLink: (String) -> Unit,
): AnnotatedString {
  if (html.isEmpty()) return AnnotatedString("")
  val style = TextLinkStyles(SpanStyle(linkColor))
  val text = htmlText(html.take(BalloonLook.TEXT_LIMIT).replace("<p/>", "<br>"))
  return text
    .mapAnnotations { range ->
      val url = range.item as? LinkAnnotation.Url ?: return@mapAnnotations range
      AnnotatedString.Range(
        LinkAnnotation.Clickable(url.url, style) { onLink(url.url) },
        range.start,
        range.end,
        range.tag,
      )
    }
    .let { it.subSequence(0, it.text.trimEnd().length) }
}

/** `BalloonLayoutConfiguration` and `createBalloon`, New UI, in dp. */
internal object BalloonLook {
  /** `FixedWidth`: 360 and the shadow's two sides. */
  val width = (360 + 2 * LogpointBoxLayout.SHADOW).dp
  /** A narrower window keeps 10 free on each side (`windowComponent.getWidth() - 20`). */
  val windowMargin = 10.dp

  /** `Notification.borderInsets`. */
  val contentPadding = PaddingValues(start = 4.dp, top = 4.dp, end = 0.dp, bottom = 6.dp)
  val icon = 16.dp
  val iconX = 10.dp
  /** `iconPanelWidth` 32 and the layout's gap 2. */
  val textX = 34.dp
  /** `rightActionsOffset` from the body's top right corner to the close icon. */
  val closeOffset = 9.dp
  /** The hover square goes 2 further than the icon on each side (`paintHover`). */
  val hoverGap = 2.dp
  val button = 20.dp
  /** Kept free right of the title, for the close button. */
  val closeRoom = 32.dp
  /** `gearCloseSpace` 12 between the two icons, without what their hover squares take of it. */
  val dotsGap = 8.dp
  /** Kept free right of the title, for ⋯ and the close button. */
  val dotsRoom = closeRoom + dotsGap + button
  /** Kept free right of the text, for the arrow. */
  val expandRoom = 32.dp
  /** Everything beside the text. */
  val textInsets = (2 * LogpointBoxLayout.SHADOW).dp + 4.dp + textX + expandRoom
  val actionGap = 16.dp
  val moreHeight = 22.dp
  const val MAX_LINES = 10
  const val TEXT_LIMIT = 10_000

  class Spaces(
    val iconY: Dp,
    val top: Dp,
    val titleToContent: Dp,
    val contentToActions: Dp,
    val titleToActions: Dp,
    val bottom: Dp,
  )

  /** `twoLines`: up to two lines in all. */
  val twoLines = Spaces(11.dp, 11.dp, 5.dp, 5.dp, 5.dp, 14.dp)
  /** `treeLines`: more. */
  val threeLines = Spaces(7.dp, 7.dp, 3.dp, 7.dp, 0.dp, 8.dp)
}
