package io.github.safeuq.ideate.client.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ProjectTree
import io.github.safeuq.ideate.client.session.TextFragment
import io.github.safeuq.ideate.client.session.TreeNode
import io.github.safeuq.ideate.client.ui.LocalIcons
import io.github.safeuq.ideate.client.ui.ProjectTreeView
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.Link
import io.github.safeuq.ideate.client.ui.component.TextField
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogStyle
import io.github.safeuq.ideate.client.ui.dialog.DialogWrapper
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label

/**
 * IntelliJ's folder chooser ("Open File or Project", `FileChooserDialogImpl`), for folders in
 * Termux. Sizes and colors measured on the real dialog at 2x (docs/intellij-look.md). Left out:
 * Desktop, New Folder, Delete, the path history drop-down and the drag-and-drop hint.
 */
@Composable
fun FolderChooser(
  title: String,
  initialPath: String,
  listFolders: (path: String, onResult: (Result<List<Termux.Folder>>) -> Unit) -> Unit,
  onChoose: (String) -> Unit,
  onCancel: () -> Unit,
  /** The tree's top folder: Termux's files folder, or `/` on an SSH host. */
  root: String = TERMUX_ROOT,
  /** Where the Home button goes. */
  home: String = Termux.HOME,
  /** Why [onChoose] refused the folder; shown like an error of the listing. */
  refused: String? = null,
  onRefusedClosed: () -> Unit = {},
) {
  val fonts = LocalClientFonts.current
  val icons = LocalIcons.current
  val text = fonts.label()

  // Folder contents by path, loaded through Termux when a folder is first expanded.
  val children = remember { mutableStateMapOf<String, List<Termux.Folder>>() }
  var expanded by remember { mutableStateOf(emptySet<String>()) }
  var selected by remember { mutableStateOf<String?>(null) }
  var path by remember { mutableStateOf(initialPath.trimEnd('/')) }
  var showPath by remember { mutableStateOf(true) }
  var showHidden by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }
  val ids = remember { mutableMapOf<String, Int>() }
  fun idOf(folder: String) = ids.getOrPut(folder) { ids.size + 1 }

  fun load(folder: String) =
    listFolders(folder) { result ->
      result.onSuccess { children[folder] = it }.onFailure { error = it.message }
    }

  /**
   * Expands the folders from [root] down to [target] and selects it, like the real chooser does for
   * its path.
   */
  fun reveal(target: String) {
    val clean = target.trimEnd('/').ifEmpty { "/" }
    if (!clean.startsWith(root)) return
    val chain =
      generateSequence(clean) { folder ->
          // `/home` → `/`, so a root of `/` is part of the chain too.
          folder
            .substringBeforeLast('/')
            .ifEmpty { "/" }
            .takeIf { it.length >= root.length && it != folder }
        }
        .toList()
        .reversed()
    chain.forEach { folder -> if (folder !in children) load(folder) }
    expanded = expanded + chain.dropLast(1)
    selected = clean
    path = clean
  }

  LaunchedEffect(Unit) { if (initialPath.startsWith(root)) reveal(initialPath) else load(root) }

  val tree =
    remember(children.toMap(), expanded, selected, showHidden) {
      val nodes = mutableMapOf<Int, TreeNode>()
      /** [listed]: what the parent's listing said about [folder]; null for [root]. */
      fun add(folder: String, parent: String?, listed: Termux.Folder?, sortKey: Int) {
        val loaded = children[folder]?.filter { showHidden || !it.name.startsWith(".") }
        nodes[idOf(folder)] =
          TreeNode(
            id = idOf(folder),
            parentId = parent?.let(::idOf),
            fragments =
              listOf(
                TextFragment(listed?.name ?: root.substringAfterLast('/').ifEmpty { "/" }, 0, null),
              ),
            iconPaths =
              listOf(
                if (listed?.isProject == true) "expui/nodes/ideaProject.svg"
                else "expui/nodes/folder.svg",
              ),
            hasChildren = hasChildFolders(loaded, listed, showHidden),
            isDirectory = true,
            path = folder,
            sortKey = sortKey,
          )
        if (folder in expanded)
          loaded?.forEachIndexed { index, child ->
            add("${folder.trimEnd('/')}/${child.name}", folder, child, index)
          }
      }
      add(root, null, null, 0)
      ProjectTree(nodes, expanded.map(::idOf).toSet(), selected?.let(::idOf))
    }

  DialogWrapper(
    title,
    actions =
      listOf(
        DialogAction(IdeateBundle.message("dialog.ok")) { onChoose(path.trim().trimEnd('/')) },
        DialogAction(IdeateBundle.message("dialog.cancel"), isCancel = true, onClick = onCancel),
      ),
    onCancel = onCancel,
    modifier = Modifier.fillMaxHeight(),
    maxHeight = Chooser.maxHeight,
    contentPadding = PaddingValues(0.dp),
    scrollable = false,
    style = folderChooserStyle,
    error = error ?: refused,
    onErrorClosed = { if (error != null) error = null else onRefusedClosed() },
  ) {
    Row(
      Modifier.fillMaxWidth()
        .height(Chooser.toolbarHeight)
        .padding(start = Chooser.toolbarInset, end = Chooser.sideInset),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        "expui/nodes/homeFolder.svg",
        IdeateBundle.message("folder.chooser.home"),
        { reveal(home) },
        focusable = true,
      )
      Box(
        Modifier.padding(horizontal = 6.dp)
          .width(1.dp)
          .height(20.dp)
          .background(Islands.toolbarSeparator),
      )
      IconButton(
        "expui/general/refresh.svg",
        IdeateBundle.message("connect.refresh"),
        {
          error = null
          val open = children.keys.toList()
          children.clear()
          open.forEach(::load)
        },
        focusable = true,
      )
      IconButton(
        "expui/actions/toggleVisibility.svg",
        IdeateBundle.message("folder.chooser.show.hidden"),
        { showHidden = !showHidden },
        selected = showHidden,
        focusable = true,
      )
      Spacer(Modifier.weight(1f))
      Link(
        if (showPath) IdeateBundle.message("folder.chooser.hide.path")
        else IdeateBundle.message("folder.chooser.show.path"),
        { showPath = !showPath },
        style = text,
      )
    }
    if (showPath) {
      TextField(path, { path = it }, Modifier.padding(horizontal = Chooser.sideInset))
    }
    Box(
      Modifier.padding(horizontal = Chooser.treeInset)
        .padding(top = 6.dp)
        .weight(1f)
        .fillMaxWidth()
        .border(1.dp, Islands.toolWindowBorder), // the tree's JBScrollPane: *.borderColor
    ) {
      ProjectTreeView(
        tree = tree,
        onToggle = { node ->
          val folder = node.path ?: return@ProjectTreeView
          if (folder in expanded) {
            expanded = expanded - folder
          } else {
            if (folder !in children) load(folder)
            expanded = expanded + folder
          }
        },
        onSelect = { node ->
          node.path?.let {
            selected = it
            path = it
          }
        },
        onOpen = { node -> node.path?.let(onChoose) },
        // Not before its row is there: the folders above it are still being listed.
        placedRow = tree.selected?.takeIf { it in tree.nodes },
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

/**
 * Termux's files folder, the top of the tree: it holds `home` and `usr`. Folders above it aren't
 * readable.
 */
private const val TERMUX_ROOT = "/data/data/com.termux/files"

/**
 * Measured on IntelliJ's "Open File or Project" dialog (Islands Dark, macOS, 2x screenshot), in dp
 * = pt.
 */
/** FileChooserDialogImpl keeps DialogWrapper's default NO_STYLE: no line above the buttons. */
internal val folderChooserStyle = DialogStyle.NO_STYLE

private object Chooser {
  val maxHeight = 482.dp
  val toolbarHeight = 28.dp
  val toolbarInset = 17.dp // first icon's 16 px box starts 21 pt in; buttons have 2 pt padding
  val sideInset = 14.dp // path field: 14.5 pt from the dialog's side
  val treeInset = 12.dp // tree panel: 12.5 pt from the dialog's side
}

/**
 * Whether a chooser row gets an expand arrow. Once the folder is listed, from its own listing
 * ([loaded], hidden folders already left out unless shown); before that, from what its parent's
 * listing said ([listed]), so an empty folder never shows an arrow that disappears when expanded.
 * [root] has no parent listing and keeps its arrow until loaded.
 */
internal fun hasChildFolders(
  loaded: List<Termux.Folder>?,
  listed: Termux.Folder?,
  showHidden: Boolean,
): Boolean =
  when {
    loaded != null -> loaded.isNotEmpty()
    listed != null -> listed.hasFolders || (showHidden && listed.hasHiddenFolders)
    else -> true
  }
