package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.OpenPage
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.SettingsDialogState
import io.github.safeuq.ideate.client.session.SettingsNode
import io.github.safeuq.ideate.client.session.SettingsTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.SearchTextField
import io.github.safeuq.ideate.client.ui.component.SpinningProgress
import io.github.safeuq.ideate.client.ui.component.SplitPane
import io.github.safeuq.ideate.client.ui.component.swingText
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogButtons
import io.github.safeuq.ideate.client.ui.dialog.DialogLook
import io.github.safeuq.ideate.client.ui.dialog.DialogTitleBar
import io.github.safeuq.ideate.client.ui.dialog.DialogWindow
import io.github.safeuq.ideate.client.ui.dialog.dialogFrame
import io.github.safeuq.ideate.client.ui.lux.LuxPaneView
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * IntelliJ's Settings dialog (SettingsDialog, SettingsEditor) with the backend's pages only (row
 * 157, phase 2): left the search field and the page tree, right the breadcrumb and the page, OK /
 * Cancel / Apply below. Sizes in [SettingsLook]. [onClose] hides the window after the session was
 * told.
 */
@Composable
fun SettingsWindow(state: SessionState, session: ClientSession, onClose: () -> Unit) {
  var roots by remember { mutableStateOf<List<SettingsNode>?>(null) }
  var selectedId by remember { mutableStateOf<String?>(null) }
  var expanded by remember { mutableStateOf(emptySet<String>()) }
  var query by remember { mutableStateOf("") }
  var page by remember { mutableStateOf<OpenPage?>(null) }
  var proportion by remember { mutableFloatStateOf(SettingsDialogState.splitterProportion) }

  fun select(id: String) {
    val all = roots ?: return
    selectedId = id
    SettingsDialogState.selectedConfigurable(id)
    expanded = expanded + SettingsTree.path(all, id).dropLast(1).map { it.id }
  }

  // On the rd thread: the tree arrives once, then the first page is selected (SettingsEditor).
  DisposableEffect(Unit) {
    session.openSettings { tree ->
      roots = tree.roots
      SettingsTree.firstPage(tree.roots, SettingsDialogState.selectedConfigurable)?.let {
        select(it.id)
      }
    }
    onDispose {}
  }

  val selected = selectedId?.let { id -> roots?.let { SettingsTree.find(it, id) } }
  DisposableEffect(selected?.id) {
    page = null
    val shown = selected?.takeIf { it.hasPage }
    if (shown != null)
      session.showSettingsPage(shown.id) { opened -> if (selectedId == opened.id) page = opened }
    onDispose { if (shown != null) session.leaveSettingsPage(shown.id) }
  }

  fun close(ok: Boolean) {
    SettingsDialogState.splitterProportion(proportion)
    session.closeSettings(ok)
    onClose()
  }

  val actions =
    listOf(
      DialogAction(IdeateBundle.message("dialog.ok")) { close(ok = true) },
      DialogAction(IdeateBundle.message("dialog.cancel")) { close(ok = false) },
      DialogAction(IdeateBundle.message("dialog.apply"), enabled = page?.modified == true) {
        session.applySettingsPages()
      },
    )

  // Never larger than Ideate's window: IntelliJ's 200 + 800 by 600 page, cut to fit.
  val windowSize = LocalWindowInfo.current.containerSize
  val (windowWidth, windowHeight) =
    with(LocalDensity.current) { windowSize.width.toDp() to windowSize.height.toDp() }
  // Clear of the strip where the app draws the window's title bar (the window's buttons), as
  // TitleBarSpacer measures it; the dialog is centred, so the same room is left at the bottom.
  val titleStrip =
    LocalTitleBarArea.current?.let { maxOf(it.height, Islands.toolbarHeight) } ?: 0.dp
  DialogWindow(actions, onCancel = { close(ok = false) }, focusFrame = false) {
    Column(
      Modifier.width(min(SettingsLook.width, windowWidth))
        .heightIn(max = windowHeight - titleStrip * 2)
        .dialogFrame(),
    ) {
      DialogTitleBar(IdeateBundle.message("settings.title"))
      SplitPane(
        stacked = false,
        proportion = proportion,
        onProportion = { proportion = it },
        modifier = Modifier.weight(1f, fill = false).height(SettingsLook.splitHeight),
        // OnePixelSplitter (SettingsEditor.java line 383).
        gap = 1.dp,
        gapColor = Islands.panelLineColor,
        first = {
          Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(SettingsLook.searchPadding)) {
              SearchTextField(query, { query = it }, Modifier.fillMaxWidth())
            }
            SettingsTreeView(
              roots.orEmpty(),
              query,
              selectedId,
              expanded,
              onToggle = { id -> expanded = if (id in expanded) expanded - id else expanded + id },
              onSelect = ::select,
            )
          }
        },
        second = {
          Column(Modifier.fillMaxSize()) {
            Breadcrumb(selectedId?.let { id -> roots?.let { SettingsTree.path(it, id) } }.orEmpty())
            Box(Modifier.weight(1f).fillMaxWidth()) {
              when {
                selected == null -> Unit
                !selected.hasPage -> PageLinks(selected, onSelect = ::select)
                else -> PageBody(page, state, session)
              }
            }
          }
        },
      )
      // The COMPACT south panel's line and buttons, as DialogWrapper's.
      Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.southPanelDivider))
      DialogButtons(actions, Modifier.padding(DialogLook.southPadding))
    }
  }
}

/** SettingsTreeView: top-level rows bold (line 762), the rest regular; Ideate's tree rows. */
@Composable
private fun SettingsTreeView(
  roots: List<SettingsNode>,
  query: String,
  selectedId: String?,
  expanded: Set<String>,
  onToggle: (String) -> Unit,
  onSelect: (String) -> Unit,
) {
  val shown = remember(roots, query) { SettingsTree.filter(roots, query) }
  val filtering = query.isNotBlank()
  val nodes = remember(shown) { mutableListOf<Pair<SettingsNode, TreeNode>>() }
  val tree =
    remember(shown, selectedId, expanded) {
      nodes.clear()
      val expandedRows = mutableSetOf<Int>()
      var selectedRow: Int? = null
      fun add(level: List<SettingsNode>, parentRow: Int?) {
        for (node in level) {
          val row = nodes.size
          val treeNode =
            TreeNode(
              id = row,
              parentId = parentRow,
              fragments =
                listOf(TextFragment(node.displayName, if (parentRow == null) 1 else 0, null)),
              iconPaths = emptyList(),
              hasChildren = node.children.isNotEmpty(),
              isDirectory = false,
              path = null,
              sortKey = row,
            )
          nodes += node to treeNode
          if (node.id == selectedId) selectedRow = row
          // While searching every kept row shows, as SettingsFilter expands the matches.
          if (filtering || node.id in expanded) expandedRows += row
          add(node.children, row)
        }
      }
      add(shown, null)
      ProjectTree(nodes.associate { it.second.id to it.second }, expandedRows, selectedRow)
    }
  fun settingsId(node: TreeNode) = nodes[node.id].first.id
  ProjectTreeView(
    tree,
    onToggle = { onToggle(settingsId(it)) },
    onSelect = { onSelect(settingsId(it)) },
    onOpen = { onSelect(settingsId(it)) },
    modifier = Modifier.fillMaxSize(),
  )
}

/**
 * SettingsEditor's banner (`createHeaderPanel`, line 526): the page's path as bold crumbs
 * (`Breadcrumbs.getFontStyle` BOLD, line 129), each with Breadcrumbs' gaps, and its separator: the
 * tip of a `>` 9 wide and as tall as the crumb (Breadcrumbs.createPath / paint, 30 % of it shown).
 */
@Composable
private fun Breadcrumb(path: List<SettingsNode>) {
  val fonts = LocalClientFonts.current
  val style = fonts.label().copy(fontWeight = FontWeight.Bold)
  val color = Islands.text
  Row(Modifier.fillMaxWidth().padding(SettingsLook.bannerPadding)) {
    path.forEachIndexed { index, node ->
      Box(
        Modifier.drawBehind {
            if (index == 0) return@drawBehind
            val right = SettingsLook.crumbRightGap.toPx()
            // The tip right of `bounds.x - (0.3 * rightGap + leftGap)`, i.e. this crumb's start.
            clipRect(left = -0.3f * right, right = 0f, top = 0f, bottom = size.height) {
              drawLine(color, Offset(-right, 0f), Offset(0f, size.height / 2), 1.dp.toPx())
              drawLine(color, Offset(0f, size.height / 2), Offset(-right, size.height), 1.dp.toPx())
            }
          }
          .padding(SettingsLook.crumbPadding),
      ) {
        BasicText(node.displayName, style = style, maxLines = 1)
      }
    }
  }
}

/**
 * ConfigurableEditor.createDefaultContent for a node without a page body (a group, General, Color
 * Scheme): createConfigurablesListPanel's description and one link per child.
 */
@Composable
private fun PageLinks(node: SettingsNode, onSelect: (String) -> Unit) {
  val fonts = LocalClientFonts.current
  Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SettingsLook.linksPadding),
  ) {
    node.description?.let {
      // A JLabel: `<html>` text is rendered as HTML (the groups' descriptions are).
      BasicText(swingText(it), style = fonts.label())
      Spacer(Modifier.height(SettingsLook.descriptionGap))
    }
    Column(Modifier.padding(start = SettingsLook.linksIndent)) {
      for (child in node.children) {
        Link(child.displayName, onClick = { onSelect(child.id) })
        Spacer(Modifier.height(SettingsLook.linkGap))
      }
    }
  }
}

/**
 * A backend page: its Lux panel as tool windows draw theirs; LoadingDecorator's 32 dp spinner until
 * the content arrives; an empty body for `EmptyConfigurableComponentContent` or another control.
 */
@Composable
private fun PageBody(page: OpenPage?, state: SessionState, session: ClientSession) {
  val surface = page?.surface
  when {
    page == null || page.content == null ->
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SpinningProgress(32.dp)
      }
    surface != null ->
      LuxPaneView(
        surface,
        state,
        onResize = { x, y, width, height ->
          session.resizeSettingsPanel(page, x, y, width, height)
        },
        onRepaint = { session.repaintSettingsPanel(page) },
        send = { event -> session.settingsPanelEvent(page, event) },
        session = session,
        modifier = Modifier.fillMaxSize().clipToBounds(),
      )
    else -> Unit
  }
}

/** IntelliJ 263.7307.200's sizes, platform-impl/…/options/newEditor/; dp = IntelliJ's px. */
internal object SettingsLook {
  /** The tree (0.2) and the page (800, `editor.setPreferredSize`, SettingsEditor.java line 391). */
  val width = 1000.dp
  /** The banner above the 600 dp page (line 391): 11 top, the crumb's 3 + 16 + 3. */
  val splitHeight = 600.dp + 11.dp + 22.dp
  /** `searchPanel.setBorder(JBUI.Borders.empty(7, 5, 6, 5))`, SettingsEditor.java line 376. */
  val searchPadding = PaddingValues(start = 5.dp, top = 7.dp, end = 5.dp, bottom = 6.dp)
  /** `JBUI.Borders.empty(11, 6, 0, 10)`, SettingsEditor.java line 526 (not centered). */
  val bannerPadding = PaddingValues(start = 6.dp, top = 11.dp, end = 10.dp)
  /** Breadcrumbs: `LEFT_RIGHT` 5 and `TOP_BOTTOM` 3 (lines 68-69), gaps left 5 and right 9. */
  val crumbLeftGap = 5.dp
  val crumbRightGap = 9.dp
  val crumbPadding =
    PaddingValues(
      start = crumbLeftGap + 5.dp,
      top = 3.dp,
      end = 5.dp + crumbRightGap,
      bottom = 3.dp,
    )
  /** `JBUI.Borders.empty(11, 16, 16, 16)`, ConfigurableEditor.java line 309. */
  val linksPadding = PaddingValues(start = 16.dp, top = 11.dp, end = 16.dp, bottom = 16.dp)
  /** ConfigurablesListPanel.kt: `UnscaledGaps(bottom = 11)` under the description. */
  val descriptionGap = 11.dp
  /**
   * Kotlin UI DSL `indent {}`: `SpacingConfiguration.horizontalIndent` (SpacingConfiguration.kt
   * line 125): `CheckBox.iconSize` 18 − `CheckBox.borderInsets.left` 1 + `CheckBox.textIconGap` 5
   * (the code's defaults).
   */
  val linksIndent = 22.dp
  /** ConfigurablesListPanel.kt: `UnscaledGaps(bottom = 4)` under each link. */
  val linkGap = 4.dp
}
