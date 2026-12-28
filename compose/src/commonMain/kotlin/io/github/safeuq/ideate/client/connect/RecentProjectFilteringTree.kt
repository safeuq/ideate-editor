package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.speedSearchMatcher
import io.github.safeuq.ideate.client.ssh.InstalledIde
import io.github.safeuq.ideate.client.ssh.ProjectColor
import io.github.safeuq.ideate.client.ui.ContextMenuArea
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.ProjectAvatar
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.IconButtonLook
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LafManager
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.uiFontSize
import io.github.safeuq.ideate.client.ui.theme.uiWrappedText

/** One project of [RecentProjectFilteringTree], IntelliJ's `RecentProjectItem`. */
internal class RecentProjectItem(
  val projectPath: String,
  val name: String,
  /** What the row shows of the path, e.g. `~/work/payments`. */
  val location: String,
  val branch: String?,
  val lightIcons: List<String>,
  val darkIcons: List<String>,
  val color: ProjectColor?,
  val running: Boolean,
  /** The path, the IDE and when it was last open, one per line. */
  val tooltip: String,
  /** False while this computer can't be asked: the row is grey and does nothing. */
  val enabled: Boolean,
  val onOpen: () -> Unit,
  val onStop: (() -> Unit)?,
  val onRemove: (() -> Unit)?,
)

/**
 * [local]'s projects with their [details] as rows. [search] looks in the name and in the path below
 * the home folder, as `RecentProjectItem.searchName` does; not in the branch.
 */
internal fun recentProjectItems(
  local: SshHostView,
  details: Map<String, ProjectDetails>,
  search: String,
  actions: SshActions,
): List<RecentProjectItem> {
  // A running project stays, so that it can be stopped.
  val projects =
    local.projects.filter { project ->
      val projectDetails = details[project.projectPath]
      val ide = local.ides.firstOrNull { it.idePath == project.idePath }
      // `WelcomeScreenProjectProvider`: Home is known by its name and hidden in recent projects.
      val isHome = ide != null && projectDetails?.name == homeName(ide)
      project.running || (projectDetails?.isGone != true && !isHome)
    }
  val names = projects.associate { project ->
    val fileName = project.projectPath.trimEnd('/').substringAfterLast('/')
    project.projectPath to
      (project.displayName
        ?: project.customProjectName
        ?: details[project.projectPath]?.name
        ?: fileName.removeSuffix(".ipr"))
  }
  val duplicates = getDuplicateProjectNames(names.values)
  return unlistedBackendItems(local, search, actions) +
    projects.mapNotNull { project ->
      val path = project.projectPath
      val ownName = names.getValue(path)
      val location = local.home?.let { locationRelativeToUserHome(path, it) } ?: path
      if (!matchesSearch(search, location, ownName)) return@mapNotNull null
      val projectDetails = details[path] ?: ProjectDetails()
      val ide = local.ides.firstOrNull { it.idePath == project.idePath }
      RecentProjectItem(
        projectPath = path,
        name = if (ownName in duplicates) path else ownName,
        location = location,
        // `isBranchNameAllowed`: a display name stands for more than one folder.
        branch = projectDetails.branch.takeIf { project.displayName == null },
        lightIcons = projectDetails.lightIcons,
        darkIcons = projectDetails.darkIcons,
        color = project.color,
        running = project.running,
        tooltip =
          listOfNotNull(
              location,
              ide?.let { "${it.name} ${it.version}" },
              IdeateBundle.message(
                "connect.last.active",
                lastActive(project.dateLastOpened, System.currentTimeMillis()),
              ),
            )
            .joinToString("\n"),
        enabled = local.phase == SshHostView.Phase.READY,
        onOpen = { actions.openProject(local.entry, project) },
        onStop = if (project.running) ({ actions.stopProject(local.entry, project) }) else null,
        onRemove = { actions.removeRecent(local.entry, project) },
      )
    }
}

/** `WelcomeScreenProjectProvider.getWelcomeScreenProjectName`, e.g. `IntelliJ IDEA Home`. */
private fun homeName(ide: InstalledIde) = homeName(ide.name)

private fun homeName(ideName: String) = IdeateBundle.message("connect.ide.home", ideName)

/** The one IDE `intellij-backend` runs. */
private const val TERMUX_IDE = "IntelliJ IDEA"

/**
 * A backend nobody has joined yet has no project: it is shown as the Home project that joining it
 * opens, so that it can be stopped (docs/deviations.md D108).
 */
private fun unlistedBackendItems(local: SshHostView, search: String, actions: SshActions) =
  local.unlistedBackends.mapNotNull { backend ->
    val ide = local.ides.firstOrNull { it.idePath == backend.idePath } ?: return@mapNotNull null
    val version = "${ide.name} ${ide.version}"
    if (!matchesSearch(search, "", homeName(ide))) return@mapNotNull null
    RecentProjectItem(
      projectPath = ide.idePath,
      name = homeName(ide),
      location = version,
      branch = null,
      lightIcons = emptyList(),
      darkIcons = emptyList(),
      color = null,
      running = true,
      tooltip = version,
      enabled = local.phase == SshHostView.Phase.READY,
      onOpen = { actions.openBackend(backend) },
      onStop = { actions.stopBackend(backend) },
      onRemove = null,
    )
  }

/** Projects of the same name show their full path instead. */
private fun getDuplicateProjectNames(names: Collection<String>): Set<String> =
  names.groupingBy { it }.eachCount().filterValues { it > 1 }.keys

/** `RecentProjectItem.searchName`: the path below the home folder and the name. */
private fun matchesSearch(search: String, location: String, name: String): Boolean {
  val matcher = search.trim().takeIf { it.isNotEmpty() }?.let(::speedSearchMatcher) ?: return true
  return matcher.matches("${location.removePrefix("~")} $name")
}

/**
 * The projects of Termux's backend on this phone as rows: the open ones first, then the saved ones.
 * They share the backend's join link, so Stop on any of them stops it.
 */
internal fun termuxProjectItems(
  state: ConnectScreenState,
  search: String,
  actions: ConnectActions,
): List<RecentProjectItem> {
  val saved = state.history.filter { it.kind == ConnectionKind.TERMUX }
  val running =
    state.discovered.map { backend ->
      TermuxProject(
        backend.project,
        backend.port,
        backend,
        saved.find { it.project == backend.project },
        state.termuxDetails[backend.project]?.name,
      )
    }
  val closed =
    saved
      .filter { entry -> state.discovered.none { it.project == entry.project } }
      // Home is hidden unless it runs, as in [recentProjectItems].
      .filter { state.termuxDetails[it.project]?.name != homeName(TERMUX_IDE) }
      .map { TermuxProject(it.project, it.port, null, it, state.termuxDetails[it.project]?.name) }
  val projects = running + closed
  val duplicates = getDuplicateProjectNames(projects.map { it.name })
  return projects.mapNotNull { project ->
    val location =
      project.path?.let { locationRelativeToUserHome(it, Termux.HOME) } ?: project.address
    if (!matchesSearch(search, location, project.name)) return@mapNotNull null
    val entry = project.saved
    val details = state.termuxDetails[project.path]
    RecentProjectItem(
      projectPath = project.path ?: project.address,
      name = if (project.name in duplicates) project.path ?: project.address else project.name,
      location = location,
      branch = details?.branch,
      lightIcons = details?.lightIcons.orEmpty(),
      darkIcons = details?.darkIcons.orEmpty(),
      color = null,
      running = project.backend != null,
      tooltip =
        listOfNotNull(
            location,
            entry?.let {
              IdeateBundle.message(
                "connect.last.active",
                lastActive(it.lastConnected, System.currentTimeMillis()),
              )
            },
          )
          .joinToString("\n"),
      enabled = true,
      onOpen = {
        if (project.backend != null) actions.openDiscovered(project.backend)
        else entry?.let(actions.openSaved)
      },
      onStop = project.backend?.let { actions.stopTermux },
      onRemove = entry?.let { { actions.removeSaved(it) } },
    )
  }
}

/** A project of Termux's backend: open in it ([backend]), [saved] from before, or both. */
private class TermuxProject(
  /** Null for a backend nobody has joined yet: joining it opens Home ([unlistedBackendItems]). */
  val path: String?,
  port: Int,
  val backend: DiscoveredBackend?,
  val saved: SavedConnection?,
  /** From the project's `.idea/.name`. */
  ownName: String?,
) {
  val address = "127.0.0.1:$port"
  val name = ownName ?: path?.trimEnd('/')?.substringAfterLast('/') ?: homeName(TERMUX_IDE)
}

/**
 * The list's one highlighted row. As in `RecentProjectFilteringTree` the mouse and the keys move
 * the same one: over a row it is that row, off the list none, and Up and Down in the search field
 * go on from it. The first project, the last one opened, has it at the start.
 */
internal class RecentProjectSelection {
  var path by mutableStateOf<String?>(null)
    private set

  /** Set by the keys only: the list scrolls to a row they reach, never under the mouse. */
  var scrollTo by mutableStateOf<String?>(null)
    private set

  /** The mouse moved over the list and the row under it hasn't taken the selection yet. */
  var mouseMoved = false

  fun takeMouseMoved() = mouseMoved.also { mouseMoved = false }

  private var items = emptyList<RecentProjectItem>()

  /** Null before the first projects are there. */
  private var shownPaths: List<String>? = null

  /** The mouse or a key moved the selection; until then it is on the first row. */
  private var moved = false

  /**
   * The rows changed: the first one is selected when the selected one is gone (searched away), or
   * when nobody has moved the selection yet and a running project came in above it.
   */
  fun show(items: List<RecentProjectItem>) {
    this.items = items
    val paths = items.map { it.projectPath }
    if (paths == shownPaths || (shownPaths == null && paths.isEmpty())) return
    val nothingWasThere = shownPaths.isNullOrEmpty()
    shownPaths = paths
    if (nothingWasThere || !moved || (path != null && path !in paths)) path = paths.firstOrNull()
  }

  fun hover(projectPath: String?) {
    moved = true
    path = projectPath
    scrollTo = null
  }

  fun onSearchKey(event: KeyEvent): Boolean {
    val index = items.indexOfFirst { it.projectPath == path }
    val target =
      when (event.key) {
        Key.DirectionDown -> index + 1
        Key.DirectionUp -> if (index < 0) items.lastIndex else index - 1
        Key.Enter,
        Key.NumPadEnter -> {
          val item = items.getOrNull(index)?.takeIf { it.enabled } ?: return false
          if (event.type == KeyEventType.KeyDown) item.onOpen()
          return true
        }
        else -> return false
      }
    if (event.type == KeyEventType.KeyDown)
      items.getOrNull(target)?.let {
        moved = true
        path = it.projectPath
        scrollTo = it.projectPath
      }
    return true
  }
}

/** IntelliJ's `RecentProjectFilteringTree`: the list of recent projects on its welcome screen. */
@Composable
internal fun RecentProjectFilteringTree(
  items: List<RecentProjectItem>,
  selection: RecentProjectSelection,
  /** Android's page: there is no mouse to bring up the buttons, so each row shows them. */
  buttonsAlwaysVisible: Boolean = false,
) {
  Column(
    Modifier.fillMaxSize()
      .pointerInput(selection) {
        awaitPointerEventScope {
          var last: Offset? = null
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.first()
            if (change.type != PointerType.Mouse) continue
            if (event.type == PointerEventType.Exit) {
              selection.hover(null)
              last = null
            } else if (change.position != last) {
              // Rows scrolled by a key move under a mouse that rests; only a moved mouse selects.
              last = change.position
              selection.mouseMoved = true
            }
          }
        }
      }
      .verticalScroll(rememberScrollState())
      .padding(RecentProjectLook.listInset),
  ) {
    items.forEach { item ->
      androidx.compose.runtime.key(item.projectPath) {
        RecentProjectComponent(item, selection, buttonsAlwaysVisible)
      }
    }
  }
}

/** `ProjectActionRenderer.RecentProjectComponent`: icon, then name, path and branch. */
@Composable
private fun RecentProjectComponent(
  item: RecentProjectItem,
  selection: RecentProjectSelection,
  buttonsAlwaysVisible: Boolean,
) {
  val fonts = LocalClientFonts.current
  val selected = selection.path == item.projectPath
  var menuOpen by remember { mutableStateOf(false) }
  val intoView = remember { BringIntoViewRequester() }
  if (selection.scrollTo == item.projectPath) LaunchedEffect(Unit) { intoView.bringIntoView() }
  val menu = projectMenu(item.onOpen, item.onStop, item.onRemove)
  val nameStyle =
    fonts.uiWrappedText(
      color = if (item.enabled) Islands.color("List.foreground") else Islands.textDisabled,
    )
  val smallStyle =
    fonts.uiWrappedText(
      size = uiFontSize - 1,
      color = Islands.color("Component.infoForeground"),
    )
  ContextMenuArea(entries = { menu.takeIf { item.enabled } }) {
    HelpTooltip(
      item.tooltip,
      TooltipAlignment.BOTTOM,
      delayMillis = RecentProjectLook.TOOLTIP_DELAY_MILLIS,
    ) {
      Row(
        Modifier.fillMaxWidth()
          .bringIntoViewRequester(intoView)
          .background(
            if (selected) Islands.color("Table.lightSelectionBackground") else Color.Transparent,
            RecentProjectLook.selectionShape,
          )
          .semantics { this.selected = selected }
          .pointerInput(selection, item.projectPath) {
            awaitPointerEventScope {
              while (true) {
                val event = awaitPointerEvent()
                // The row the mouse leaves hears of the same move.
                if (event.type != PointerEventType.Exit && selection.takeMouseMoved())
                  selection.hover(item.projectPath)
              }
            }
          }
          .pointerHoverIcon(if (item.enabled) PointerIcon.Hand else PointerIcon.Default)
          // The keys stay in the search field, which moves the selection.
          .focusProperties { canFocus = false }
          .clickable(
            remember { MutableInteractionSource() },
            indication = null,
            enabled = item.enabled,
            onClick = item.onOpen,
          )
          .padding(RecentProjectLook.rowInsets),
        horizontalArrangement = Arrangement.spacedBy(RecentProjectLook.iconGap),
      ) {
        ProjectIcon(item)
        Column(
          Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(RecentProjectLook.lineGap),
        ) {
          RowText(item.name, nameStyle)
          RowText(item.location, smallStyle)
          item.branch?.let { branch ->
            Row(
              horizontalArrangement = Arrangement.spacedBy(RecentProjectLook.lineGap),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              LocalIcons.current.painter("expui/general/vcs.svg")?.let {
                Image(
                  it,
                  contentDescription = null,
                  Modifier.size(RecentProjectLook.smallIcon),
                  colorFilter = ColorFilter.tint(smallStyle.color),
                )
              }
              RowText(branch, smallStyle)
            }
          }
        }
        // Deviation D65 (docs/deviations.md): IntelliJ's `projectStatusLabel` is right of the name.
        Row(
          Modifier.align(Alignment.CenterVertically),
          horizontalArrangement = Arrangement.spacedBy(RecentProjectLook.lineGap),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (item.running && item.enabled)
            RowText(
              IdeateBundle.message("connect.running"),
              smallStyle.copy(color = Gateway.running),
            )
          item.onStop
            ?.takeIf { item.enabled }
            ?.let {
              IconButton(
                "expui/run/stop.svg",
                IdeateBundle.message("connect.stop"),
                it,
                focusable = true,
              )
            }
          // Its room stays while it is hidden, so nothing moves under the mouse.
          Box(Modifier.size(IconButtonLook.size)) {
            // An open menu keeps its button: the mouse leaves the row to reach the menu.
            if ((selected || menuOpen || buttonsAlwaysVisible) && item.enabled)
              IconButton(
                "expui/general/moreVertical.svg",
                IdeateBundle.message("connect.more"),
                { menuOpen = true },
                focusable = true,
              )
            if (menuOpen) ProjectMenu(onDismiss = { menuOpen = false }, items = menu)
          }
        }
      }
    }
  }
}

/** The project's own icon, 16 in the middle of the avatar's 20, else its avatar. */
@Composable
private fun ProjectIcon(item: RecentProjectItem) {
  val icons = LocalIcons.current
  val painter =
    (if (LafManager.currentTheme.isDark) item.darkIcons else item.lightIcons).firstNotNullOfOrNull(
      icons::painter,
    )
  val place = Modifier.padding(top = RecentProjectLook.iconTop)
  if (painter == null) ProjectAvatar(item.name, RecentProjectLook.icon, place, item.color)
  else
    Box(place.size(RecentProjectLook.icon), contentAlignment = Alignment.Center) {
      Image(painter, contentDescription = null, Modifier.size(RecentProjectLook.smallIcon))
    }
}

@Composable
private fun RowText(
  text: String,
  style: TextStyle,
  modifier: Modifier = Modifier,
) =
  BasicText(
    text,
    modifier,
    style = style,
    maxLines = 1,
    softWrap = false,
    overflow = TextOverflow.Ellipsis,
  )

/**
 * Measured on IntelliJ IDEA 263.7307.200 (docs/plans/this-device-projects.md, "Layout"), except
 * [listInset].
 */
private object RecentProjectLook {
  /**
   * The space around the rows on all four sides. Deviation D65 (docs/deviations.md): IntelliJ has 2
   * above, 8 left and 12 right.
   */
  val listInset = 8.dp
  val selectionShape = RoundedCornerShape(4.dp)

  // From the selection's edges: the icon 10 right, the text 8 down, the last button 12 left.
  val rowInsets =
    PaddingValues(
      start = 10.dp,
      top = 8.dp,
      end = 12.dp,
      bottom = 8.dp,
    )
  val icon = 20.dp
  val smallIcon = 16.dp
  val iconTop = 2.dp
  val iconGap = 12.dp
  val lineGap = 4.dp
  const val TOOLTIP_DELAY_MILLIS = 1200L
}
