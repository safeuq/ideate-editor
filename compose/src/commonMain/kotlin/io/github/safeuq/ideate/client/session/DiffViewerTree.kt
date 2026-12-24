package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BeButton
import com.jetbrains.ide.model.uiautomation.BeContextActionBehavior
import com.jetbrains.ide.model.uiautomation.BeControl
import com.jetbrains.ide.model.uiautomation.BeDynamicControlContainer
import com.jetbrains.ide.model.uiautomation.BeGrid
import com.jetbrains.ide.model.uiautomation.BeGridBagLayoutPanel
import com.jetbrains.ide.model.uiautomation.BeHtmlViewer
import com.jetbrains.ide.model.uiautomation.BeLabel
import com.jetbrains.ide.model.uiautomation.BeRichText
import com.jetbrains.ide.model.uiautomation.BeStyleControl
import com.jetbrains.ide.model.uiautomation.BeTextPanel
import com.jetbrains.ide.model.uiautomation.BeneluxView
import com.jetbrains.ide.model.uiautomation.ControlVisibility
import com.jetbrains.rd.ide.model.BeDiffContentPanel
import com.jetbrains.rd.ide.model.BeDiffFilePathLabel
import com.jetbrains.rd.ide.model.BeDiffSplitter
import com.jetbrains.rd.ide.model.BeOneSideDiffViewer
import com.jetbrains.rd.ide.model.BeSideBySideDiffViewer
import com.jetbrains.rd.ide.model.BeUnifiedDiffViewer
import com.jetbrains.rd.ide.model.IconModel

/**
 * Reads a `DiffBeFileEditorModel.content` BeControl tree (docs/plans/diff-viewer.md, 04:40
 * addendum) into the diff tab's panes: [BeSideBySideDiffViewer] gives two (`editorId1` left,
 * `editorId2` right), [BeOneSideDiffViewer] one. A pane's title is the text under its
 * [BeDiffContentPanel.title] ([BeDiffFilePathLabel.displayedPath], a label's text), in panel order,
 * else `fallbackTitles`. [BeUnifiedDiffViewer] gives one pane, its `editorId`.
 */
object DiffViewerTree {
  fun read(
    content: BeControl,
    iconPath: (IconModel) -> String? = { null },
    log: (String) -> Unit,
  ): DiffTab {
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
        // One text control holds both sides' lines (row 96 addendum).
        is BeUnifiedDiffViewer -> Triple(listOf(viewer.editorId), listOf(""), viewer.content)
        else -> {
          log("No diff viewer yet in ${walk(content).map { it::class.simpleName }.toList()}")
          return DiffTab()
        }
      }
    val panels = walk(viewerContent).filterIsInstance<BeDiffContentPanel>().toList()
    if (panels.isEmpty())
      log(
        "Diff viewer content: no panels in ${walk(viewerContent).map { it::class.simpleName }.toList()}",
      )
    val titles =
      walk(viewerContent)
        .filterIsInstance<BeDiffContentPanel>()
        .mapIndexed { index, panel ->
          // One line per panel: the control classes under the title and their texts, never the
          // document's text (docs/plans/diff-viewer.md, 05:13 addendum).
          val controls = walk(panel.title).toList()
          val texts = controls.mapNotNull(::titleText)
          log(
            "Diff pane $index title: ${controls.map { it::class.simpleName }}" +
              " texts ${texts.map { "\"$it\"" }}",
          )
          PaneTitle(
            texts.joinToString("  ").ifBlank { null },
            controls.filterIsInstance<BeRichText>().firstNotNullOfOrNull {
              it.icon.value?.let(iconPath)
            },
            controls.filterIsInstance<BeDiffFilePathLabel>().firstOrNull()?.displayedPath?.ifBlank {
              null
            },
            controls
              .filterIsInstance<BeButton>()
              .firstOrNull {
                (it.visible.valueOrNull ?: ControlVisibility.Visible) == ControlVisibility.Visible
              }
              ?.let { it.content.icon.value?.let(iconPath) },
          )
        }
        .toList()
    return DiffTab(
      ids.mapIndexed { index, id ->
        DiffSide(
          titles.getOrNull(index)?.text ?: fallbackTitles[index],
          embeddedEditorKey(id),
          editorId = id,
          titleIcon = titles.getOrNull(index)?.icon,
          path = titles.getOrNull(index)?.path,
          tickIcon = titles.getOrNull(index)?.tickIcon,
        )
      },
      changes =
        (viewer as? BeSideBySideDiffViewer)?.mapping?.value?.changes.orEmpty().map {
          DiffChange(it.start1, it.end1, it.start2, it.end2)
        },
      unifiedLineNumbers =
        (viewer as? BeUnifiedDiffViewer)?.state?.value?.let { state ->
          UnifiedLineNumbers(
            state.leftSegments.map { DiffChange(it.start1, it.end1, it.start2, it.end2) },
            state.rightSegments.map { DiffChange(it.start1, it.end1, it.start2, it.end2) },
          )
        },
      folding =
        when (viewer) {
            is BeSideBySideDiffViewer -> viewer.foldingSettings
            is BeUnifiedDiffViewer -> viewer.foldingSettings
            else -> null
          }
          ?.valueOrNull
          ?.let { DiffFolding(it.contextRange, it.isExpandByDefault) },
    )
  }

  private class PaneTitle(
    val text: String?,
    val icon: String?,
    val path: String?,
    val tickIcon: String?,
  )

  /**
   * The tick boxes in [content]'s pane titles (`LocalTrackerDiffUtil.ExcludeAllCheckboxPanel`), by
   * side key: they include the file's changes in the commit, or take them out.
   */
  fun titleTicks(content: BeControl): Map<String, BeButton> {
    val (ids, viewerContent) =
      walk(content).firstNotNullOfOrNull {
        when (it) {
          is BeSideBySideDiffViewer -> listOf(it.editorId1, it.editorId2) to it.content
          is BeUnifiedDiffViewer -> listOf(it.editorId) to it.content
          else -> null
        }
      } ?: return emptyMap()
    val panels = walk(viewerContent).filterIsInstance<BeDiffContentPanel>().toList()
    return ids
      .zip(panels)
      .mapNotNull { (id, panel) ->
        walk(panel.title).filterIsInstance<BeButton>().firstOrNull()?.let {
          embeddedEditorKey(id) to it
        }
      }
      .toMap()
  }

  /** The two-side viewers in [content]: [read] runs again when their `mapping` changes. */
  fun sideBySideViewers(content: BeControl): List<BeSideBySideDiffViewer> =
    walk(content).filterIsInstance<BeSideBySideDiffViewer>().toList()

  /** The unified viewers in [content]: their `state` is logged (row 96). */
  fun unifiedViewers(content: BeControl): List<BeUnifiedDiffViewer> =
    walk(content).filterIsInstance<BeUnifiedDiffViewer>().toList()

  /**
   * The backend-painted panels in [content]: the diff toolbar (Lux id 4 in a Show Diff tab,
   * docs/plans/diff-viewer.md, step 5), then a viewer `DiffComponentConverter` has no model for,
   * e.g. the three sides of a file with a merge conflict. Empty when there are none yet.
   */
  fun luxViews(content: BeControl): List<BeneluxView> =
    walk(content).filterIsInstance<BeneluxView>().toList()

  /**
   * [html] as plain text: tags removed and the common entities decoded, e.g.
   * `<b>a1b2c3</b>&nbsp;Main.java` → `a1b2c3 Main.java`.
   */
  fun htmlText(html: String): String =
    html
      .replace(Regex("<[^>]*>"), "")
      .replace("&nbsp;", " ")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&amp;", "&")
      .trim()

  /**
   * The [BeDynamicControlContainer]s in [content] whose controls are there now: their `content` can
   * come later, e.g. Show Diff's whole viewer (seen live), so [read] runs again when it does.
   */
  fun dynamicContainers(content: BeControl): List<BeDynamicControlContainer> =
    walk(content).filterIsInstance<BeDynamicControlContainer>().toList()

  /** The [BeGrid]s in [content]: a diff viewer switch sets a new list on one's `items` (row 96). */
  fun grids(content: BeControl): List<BeGrid> = walk(content).filterIsInstance<BeGrid>().toList()

  /**
   * The text a title control shows: a path label's path, a label's, text panel's or rich text's
   * text.
   */
  private fun titleText(control: BeControl): String? =
    when (control) {
      is BeDiffFilePathLabel -> control.displayedPath
      is BeLabel -> control.text.value
      is BeTextPanel -> control.text.value
      is BeRichText -> control.text.valueOrNull?.parts.orEmpty().joinToString("") { it.text }
      is BeHtmlViewer -> control.text.value?.let { htmlText(it) }
      else -> null
    }?.takeIf { it.isNotBlank() }

  /** [control] and the controls inside it, depth first. */
  private fun walk(control: BeControl): Sequence<BeControl> = sequence {
    yield(control)
    val children =
      when (control) {
        is BeContextActionBehavior -> listOf(control.content)
        is BeGrid -> control.items.valueOrNull.orEmpty().map { it.content }
        is BeGridBagLayoutPanel -> control.items.valueOrNull.orEmpty().map { it.content }
        is BeDynamicControlContainer -> listOfNotNull(control.content.valueOrNull)
        is BeStyleControl -> listOf(control.content)
        is BeDiffSplitter -> listOf(control.firstPanel, control.secondPanel)
        is BeDiffContentPanel -> listOf(control.title, control.content)
        is BeSideBySideDiffViewer -> listOf(control.content)
        is BeOneSideDiffViewer -> listOf(control.content)
        is BeUnifiedDiffViewer -> listOf(control.content)
        else -> emptyList()
      }
    for (child in children) yieldAll(walk(child))
  }
}
