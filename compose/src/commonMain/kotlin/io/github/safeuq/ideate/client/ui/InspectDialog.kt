package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.EditorScheme
import io.github.safeuq.ideate.client.session.FullText
import io.github.safeuq.ideate.client.session.FullValue
import io.github.safeuq.ideate.client.session.InspectedValue
import io.github.safeuq.ideate.client.session.SessionState
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.ui.component.DialogFrame
import io.github.safeuq.ideate.client.ui.component.HelpTooltip
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.component.TooltipAlignment
import io.github.safeuq.ideate.client.ui.component.WindowKeys
import io.github.safeuq.ideate.client.ui.dialog.DialogAction
import io.github.safeuq.ideate.client.ui.dialog.DialogStyle
import io.github.safeuq.ideate.client.ui.dialog.DialogWrapper
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import kotlinx.coroutines.flow.Flow

@Composable
internal fun InspectDialog(
  inspected: InspectedValue,
  state: SessionState,
  session: ClientSession,
  keys: WindowKeys,
) {
  val places = LocalWindowBounds.current
  val project = state.project.projectId
  val bounds = remember { project?.let { places?.dialog(it, DIMENSION_KEY) } }
  val tab = state.debug.tabs.firstOrNull { it.id == inspected.id }
  InspectDialog(
    inspected.name,
    inspected.tree,
    state.scheme,
    session::fullDebugValue,
    inside = { row, tree -> session.inspectedTree(inspected.id, row, tree) },
    close = { session.closeValueWindow(inspected) },
    actionsOf = { treeActions(it, tab, state, session) },
    DialogFrame(
      minimum = MINIMUM,
      bounds,
      onClosed = { if (project != null) places?.saveDialog(project, DIMENSION_KEY, it) },
      toFront = 0,
      keys,
    ),
  )
}

/**
 * `XInspectDialog`: a value as a tree in a window that doesn't block, with the toolbar of
 * `DebuggerTreeWithHistoryPanel` above. It stays when the program ends. IntelliJ's has no button
 * besides the window's own; Ideate's title bars have none, so Close is at the bottom.
 */
@Composable
internal fun InspectDialog(
  name: String,
  first: ValueTree,
  scheme: EditorScheme?,
  fullText: (FullValue) -> Flow<FullText>,
  /** The tree with a row of another one as its root. */
  inside: (row: Int, tree: ValueTree) -> ValueTree?,
  close: () -> Unit,
  actionsOf: @Composable (ValueTree) -> ValueActions,
  window: DialogFrame? = null,
) {
  var history by remember { mutableStateOf(TreeHistory(first)) }
  // All of them go on: a value inside another one is renewed through that one.
  history.items.forEach { key(it) { LaunchedEffect(it) { it.load() } } }
  val tree = history.current
  val variables by tree.variables.collectAsState()
  val past by tree.past.collectAsState()
  val selected = variables.selected?.let(variables.rows::get)?.takeUnless { past }
  DialogWrapper(
    IdeateBundle.message("debug.inspect.title", name),
    listOf(DialogAction(IdeateBundle.message("dialog.close"), isCancel = true, onClick = close)),
    onCancel = close,
    width = SIZE.width,
    maxHeight = SIZE.height,
    contentPadding = PaddingValues(0.dp),
    scrollable = false,
    style = DialogStyle.NO_STYLE,
    ownWindow = window,
  ) {
    Column(
      Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        val moved =
          when (event.key.takeIf { event.isAltPressed }) {
            Key.DirectionLeft -> history.back()
            Key.DirectionRight -> history.forward()
            else -> return@onPreviewKeyEvent false
          }
        if (event.type == KeyEventType.KeyDown) history = moved
        true
      },
    ) {
      Row(Modifier.padding(4.dp)) {
        ToolbarButton(
          "expui/nodes/unmarkWebRoot.svg",
          IdeateBundle.message("debug.inspect.set.root"),
          enabled = selected?.parent != null && selected.hasChildren && selected.canBeWatched,
        ) {
          selected?.let { inside(it.id, tree) }?.let { history = history.adding(it) }
        }
        ToolbarButton(
          "expui/general/left.svg",
          IdeateBundle.message("debug.inspect.back"),
          enabled = history.back() != history,
        ) {
          history = history.back()
        }
        ToolbarButton(
          "expui/general/right.svg",
          IdeateBundle.message("debug.inspect.forward"),
          enabled = history.forward() != history,
        ) {
          history = history.forward()
        }
      }
      if (past)
        BasicText(
          IdeateBundle.message("debug.inspect.past"),
          Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
          style = LocalClientFonts.current.label(Islands.textSecondary),
        )
      key(tree) {
        ResultTree(tree, scheme, fullText, actionsOf(tree), "inspectTree", takesFocus = true)
      }
    }
  }
}

@Composable
private fun ToolbarButton(icon: String, text: String, enabled: Boolean, onClick: () -> Unit) =
  HelpTooltip(text, TooltipAlignment.BOTTOM, Modifier.padding(horizontal = 2.dp)) {
    IconButton(icon, text, onClick, size = 22.dp, enabled = enabled)
  }

/** `DebuggerTreeWithHistoryContainer`'s history: [items], of which the one at [index] shows. */
internal data class TreeHistory<T>(val items: List<T>, val index: Int) {
  constructor(first: T) : this(listOf(first), 0)

  val current: T
    get() = items[index]

  fun back() = copy(index = maxOf(index - 1, 0))

  fun forward() = copy(index = minOf(index + 1, items.lastIndex))

  /** With [item] after the current one, in the last one's place when there is no more room. */
  fun adding(item: T): TreeHistory<T> {
    val place = minOf(index + 1, HISTORY_SIZE)
    val after = if (index == HISTORY_SIZE) emptyList() else items.drop(place)
    return TreeHistory(items.take(place) + item + after, place)
  }
}

/** `DebuggerTreeWithHistoryContainer.HISTORY_SIZE`: how many follow the first one. */
internal const val HISTORY_SIZE = 11

/** Deviation D124: IntelliJ's is 210 x 581 at first, too narrow for the line about old values. */
private val SIZE = DpSize(400.dp, 550.dp)
private val MINIMUM = DpSize(200.dp, 150.dp)

private const val DIMENSION_KEY = "#xdebugger.XInspectDialog"
