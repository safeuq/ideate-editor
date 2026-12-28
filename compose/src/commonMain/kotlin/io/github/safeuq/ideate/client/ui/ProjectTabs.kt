package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.OpenProject
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.stripeNames

/** Each tab's width for [count] tabs in [total]: equal, the last takes the remainder. */
internal fun projectTabWidths(total: Int, count: Int): List<Int> {
  if (count <= 0) return emptyList()
  val each = total / count
  return List(count) { index -> if (index == count - 1) total - each * (count - 1) else each }
}

/** The project [step] tabs after [shown] (`1` next, `-1` previous); null past either end. */
internal fun neighbourProject(projects: List<OpenProject>, shown: String?, step: Int): String? {
  val index = projects.indexOfFirst { it.hostPath == shown }
  return if (index < 0) null else projects.getOrNull(index + step)?.hostPath
}

/**
 * Where the title bar is in the window, top and bottom in px. Phone layouts have no tab bar: a
 * sideways drag that starts on the title bar slides between the projects, as the toolbar of Chrome
 * on Android does.
 */
class ProjectSwipeArea {
  var top = 0f
  var bottom = 0f
}

/** Set where the projects slide (EditorApp on a phone); null elsewhere. */
val LocalProjectSwipeArea = staticCompositionLocalOf<ProjectSwipeArea?> { null }

/**
 * The tab bar's insets. With Islands, IslandsUICustomization.configureToolWindowPane's `empty(0,
 * left toolbar + 1, 2, right toolbar + 2)` on macOS's window tabs container: 39, 40, 2 (compact 34,
 * 35, 2). Without Islands it sets none, and the tabs are as wide as the window (measured on
 * JetBrains Client). A bar with names is wider.
 */
internal fun projectTabsPadding(): PaddingValues {
  if (!Islands.isIslands) return PaddingValues()
  val left = stripeButtonWidth(stripeNames.left) - Islands.stripeButtonWidth
  val right = stripeButtonWidth(stripeNames.right) - Islands.stripeButtonWidth
  return PaddingValues(
    start = Islands.stripeBarWidth + 1.dp + left,
    end = Islands.stripeBarWidth + 2.dp + right,
    bottom = 2.dp,
  )
}

/**
 * `JBUI.CurrentTheme.MainWindow.Tab.background`; with Islands paintProjectTab knows no inactive
 * window, and a tab that is neither selected nor hovered has no fill.
 */
internal fun projectTabFill(selected: Boolean, hovered: Boolean, windowFocused: Boolean): Color? =
  when {
    selected && !windowFocused && !Islands.isIslands -> Islands.projectTabSelectedInactiveBackground
    selected -> Islands.projectTabSelectedBackground
    hovered -> Islands.projectTabHoverBackground
    !Islands.isIslands -> Islands.projectTabBackground
    else -> null
  }

/**
 * IntelliJ's macOS project tabs (WindowTabsComponent, IslandsUICustomization.paintProjectTab): one
 * tab per open project under the main toolbar; [shown] (a host path) is the selected one.
 */
@Composable
fun ProjectTabs(
  projects: List<OpenProject>,
  shown: String?,
  onShow: (hostPath: String) -> Unit,
  onClose: (hostPath: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var hoveredPath by remember { mutableStateOf<String?>(null) }
  // No background of its own with Islands: IntelliJ registers the tab bar as a window background
  // component, so
  // the header's project gradient shows behind tabs that are neither selected nor hovered. With
  // Islands only, IslandsUICustomization.configureToolWindowPane gives it the border
  // empty(0, left tool window bar + 1, 2, right tool window bar + 2): see projectTabsPadding.
  BoxWithConstraints(
    modifier.fillMaxWidth().padding(projectTabsPadding()).height(30.dp),
  ) {
    val widths = projectTabWidths(constraints.maxWidth, projects.size)
    val density = LocalDensity.current
    Row(Modifier.fillMaxHeight()) {
      projects.forEachIndexed { index, project ->
        val next = projects.getOrNull(index + 1)
        // Only with three or more tabs, and not next to a selected or, with Islands, hovered tab.
        val separator =
          projects.size >= 3 &&
            next != null &&
            listOf(project.hostPath, next.hostPath).none {
              it == shown || Islands.isIslands && it == hoveredPath
            }
        ProjectTab(
          project,
          selected = project.hostPath == shown,
          separator = separator,
          borderBefore = index > 0,
          borderAfter = next != null,
          onHover = { hovered ->
            if (hovered) hoveredPath = project.hostPath
            else if (hoveredPath == project.hostPath) hoveredPath = null
          },
          onShow = { onShow(project.hostPath) },
          onClose = { onClose(project.hostPath) },
          modifier = Modifier.width(with(density) { widths[index].toDp() }),
        )
      }
    }
  }
}

@Composable
private fun ProjectTab(
  project: OpenProject,
  selected: Boolean,
  separator: Boolean,
  borderBefore: Boolean,
  borderAfter: Boolean,
  onHover: (Boolean) -> Unit,
  onShow: () -> Unit,
  onClose: () -> Unit,
  modifier: Modifier,
) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  LaunchedEffect(hovered) { onHover(hovered) }
  Box(
    modifier
      .fillMaxHeight()
      .hoverable(interaction)
      .clickable(interactionSource = interaction, indication = null, onClick = onShow),
  ) {
    val fill = projectTabFill(selected, hovered, LocalWindowInfo.current.isWindowFocused)
    // fillRoundRect 1 px in from each side, full height, arc Island.arc (20 in the Islands themes,
    // a diameter).
    if (fill != null && Islands.isIslands) {
      Box(
        Modifier.matchParentSize()
          .padding(horizontal = 1.dp)
          .background(fill, RoundedCornerShape(Islands.islandRadius)),
      )
    } else if (fill != null) {
      // WindowTabsComponent's paintBackground: the whole tab, lines around the selected one.
      Box(
        Modifier.matchParentSize().drawBehind {
          drawRect(fill)
          if (!selected) return@drawBehind
          val line = 1.dp.toPx()
          val border = Islands.projectTabBorder
          drawRect(border, size = Size(size.width, line))
          if (borderBefore) drawRect(border, size = Size(line, size.height))
          if (borderAfter) drawRect(border, Offset(size.width - line, 0f), Size(line, size.height))
        },
      )
    }
    BasicText(
      project.name,
      style =
        LocalClientFonts.current
          .label()
          .copy(
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            color =
              when {
                selected -> Islands.projectTabSelectedForeground
                hovered -> Islands.projectTabHoverForeground
                else -> Islands.projectTabForeground
              },
          ),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(start = 4.dp, end = 15.dp),
    )
    if (hovered) {
      Box(Modifier.align(Alignment.CenterStart).padding(start = 6.dp)) {
        ProjectTabCloseButton(project.name, onClose)
      }
    }
    if (separator) {
      Box(
        Modifier.align(Alignment.CenterEnd)
          .padding(vertical = if (Islands.isIslands) 5.dp else 0.dp)
          .width(1.dp)
          .fillMaxHeight()
          .background(Islands.projectTabSeparator),
      )
    }
  }
}

/** `closeSmall`, `closeSmallHovered` under the pointer, 16 dp. */
@Composable
private fun ProjectTabCloseButton(name: String, onClose: () -> Unit) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val icon =
    LocalIcons.current.painter(
      if (hovered) "expui/general/closeSmallHovered.svg" else "expui/general/closeSmall.svg",
    ) ?: return
  Image(
    icon,
    contentDescription = IdeateBundle.message("editor.tabs.close.named", name),
    modifier =
      Modifier.size(16.dp)
        .hoverable(interaction)
        .clickable(interactionSource = interaction, indication = null, onClick = onClose),
  )
}
