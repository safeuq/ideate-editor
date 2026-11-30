package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeContextActionBehavior
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeDynamicControlContainer
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.rd.ide.model.BeDiffContentPanel
import com.jetbrains.rd.ide.model.BeDiffFilePathLabel
import com.jetbrains.rd.ide.model.BeDiffSplitter
import com.jetbrains.rd.ide.model.BeOneSideDiffViewer
import com.jetbrains.rd.ide.model.BeSideBySideDiffViewer
import com.jetbrains.rd.ide.model.BeUnifiedDiffViewer

/**
 * Reads a `DiffBeFileEditorModel.content` BeControl tree (docs/plans/diff-viewer.md, 04:40
 * addendum) into the diff tab's panes: [BeSideBySideDiffViewer] gives two (`editorId1` left,
 * `editorId2` right), [BeOneSideDiffViewer] one. A pane's title is the
 * [BeDiffFilePathLabel.displayedPath] in its [BeDiffContentPanel.title], in panel order, else
 * `fallbackTitles`. [BeUnifiedDiffViewer] gives a notice instead of panes.
 */
object DiffViewerTree {
  fun read(content: BeControl, log: (String) -> Unit): DiffTab {
    val viewer =
      walk(content).firstOrNull {
        it is BeSideBySideDiffViewer || it is BeOneSideDiffViewer || it is BeUnifiedDiffViewer
      }
    val (ids, fallbackTitles, viewerContent) =
      when (viewer) {
        is BeSideBySideDiffViewer ->
          Triple(listOf(viewer.editorId1, viewer.editorId2), listOf("", ""), viewer.content)
        is BeOneSideDiffViewer ->
          Triple(listOf(viewer.editorId), listOf(viewer.side.name), viewer.content)
        is BeUnifiedDiffViewer -> {
          log("Unified diff viewer: not drawn yet")
          return DiffTab(notice = "Unified diff isn't supported in Ideate yet")
        }
        else -> {
          log("No diff viewer yet in ${walk(content).map { it::class.simpleName }.toList()}")
          return DiffTab()
        }
      }
    val titles =
      walk(viewerContent)
        .filterIsInstance<BeDiffContentPanel>()
        .map { panel ->
          walk(panel.title).filterIsInstance<BeDiffFilePathLabel>().firstOrNull()?.displayedPath
        }
        .toList()
    return DiffTab(
      ids.mapIndexed { index, id ->
        DiffSide(
          titles.getOrNull(index) ?: fallbackTitles[index],
          embeddedEditorKey(id),
        )
      },
    )
  }

  /**
   * The [BeDynamicControlContainer]s in [content] whose controls are there now: their `content` can
   * come later, e.g. Show Diff's whole viewer (seen live), so [read] runs again when it does.
   */
  fun dynamicContainers(content: BeControl): List<BeDynamicControlContainer> =
    walk(content).filterIsInstance<BeDynamicControlContainer>().toList()

  /** [control] and the controls inside it, depth first. */
  private fun walk(control: BeControl): Sequence<BeControl> = sequence {
    yield(control)
    val children =
      when (control) {
        is BeContextActionBehavior -> listOf(control.content)
        is BeGrid -> control.items.valueOrNull.orEmpty().map { it.content }
        is BeDynamicControlContainer -> listOfNotNull(control.content.valueOrNull)
        is BeDiffSplitter -> listOf(control.firstPanel, control.secondPanel)
        is BeDiffContentPanel -> listOf(control.content)
        is BeSideBySideDiffViewer -> listOf(control.content)
        is BeOneSideDiffViewer -> listOf(control.content)
        is BeUnifiedDiffViewer -> listOf(control.content)
        else -> emptyList()
      }
    for (child in children) yieldAll(walk(child))
  }
}
