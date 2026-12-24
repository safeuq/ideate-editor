package io.github.safeuq.ideate.client.session

import kotlinx.serialization.Serializable

/** `TextEditorWithPreview.Layout`: what the tab of a file with a preview shows. */
enum class PreviewLayout(val id: String) {
  EDITOR("Editor only"),
  EDITOR_AND_PREVIEW("Editor and Preview"),
  PREVIEW("Preview only");

  companion object {
    fun of(id: String?): PreviewLayout? = entries.firstOrNull { it.id == id }
  }
}

/** The files with a preview; [key] is what IntelliJ keeps the last layout under. */
enum class PreviewKind(val key: String, private val extensions: Set<String>) {
  MARKDOWN("MarkdownLayout", setOf("md", "markdown")),
  SVG("SvgEditorLayout", setOf("svg"));

  companion object {
    fun of(path: String): PreviewKind? {
      val extension = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
      return entries.firstOrNull { extension in it.extensions }
    }
  }
}

/**
 * How one tab shows its text and its preview. A [narrow] window (a phone) has a layout of its own:
 * both next to each other fit only a [wide] one (docs/plans/file-previews.md, 6).
 */
@Serializable
data class TabPreview(
  val wide: PreviewLayout = PreviewLayout.EDITOR_AND_PREVIEW,
  val narrow: PreviewLayout = PreviewLayout.EDITOR,
  /** `isVerticalSplit`: the preview is below the text. A narrow window always has it there. */
  val isStacked: Boolean = false,
) {
  fun layout(isNarrow: Boolean): PreviewLayout = if (isNarrow) narrow else wide

  /**
   * `ChangePreviewLayoutAction.setSelected`: a click on [layout]'s button. The one of both, when it
   * is already on, turns the split.
   */
  fun choose(layout: PreviewLayout, isNarrow: Boolean): TabPreview =
    when {
      layout != layout(isNarrow) -> if (isNarrow) copy(narrow = layout) else copy(wide = layout)
      layout == PreviewLayout.EDITOR_AND_PREVIEW && !isNarrow -> copy(isStacked = !isStacked)
      else -> this
    }
}

/** What a newly opened file starts with: the layouts chosen last, and the divider's place. */
data class PreviewDefaults(
  val layouts: Map<PreviewKind, TabPreview> = emptyMap(),
  /** `TextEditorWithPreview.SplitterProportionKey`: one for all files. */
  val proportion: Float = 0.5f,
)

/** How [tab] shows its preview; null for a file without one. */
fun SessionState.previewOf(tab: EditorTab): TabPreview? =
  PreviewKind.of(tab.path)
    ?.takeIf { tab.path !in diffs && tab.path !in pictures }
    ?.let {
      previewLayouts[tab] ?: previewDefaults.layouts[it] ?: TabPreview()
    }

/** The user chose [layout] in [tab]. The other open tabs stay as they are, new ones follow it. */
internal fun SessionState.withPreviewLayout(
  tab: EditorTab,
  layout: PreviewLayout,
  isNarrow: Boolean,
): SessionState {
  val kind = PreviewKind.of(tab.path) ?: return this
  val chosen = checkNotNull(previewOf(tab)).choose(layout, isNarrow)
  val open = splitters.tabs().mapNotNull { other -> previewOf(other)?.let { other to it } }
  return copy(
    previewLayouts = open.toMap() + (tab to chosen),
    // The direction of the split is only this editor's, as in IntelliJ.
    previewDefaults =
      previewDefaults.copy(
        layouts = previewDefaults.layouts + (kind to chosen.copy(isStacked = false)),
      ),
  )
}

/** Only the tabs still in [splitters]; one that was split or moved takes its layout along. */
internal fun Map<EditorTab, TabPreview>.following(
  splitters: EditorsSplitters,
): Map<EditorTab, TabPreview> {
  if (isEmpty()) return this
  val byPath = entries.associate { (tab, preview) -> tab.path to preview }
  return splitters
    .tabs()
    .mapNotNull { tab -> (this[tab] ?: byPath[tab.path])?.let { tab to it } }
    .toMap()
}

private fun EditorsSplitters.tabs(): List<EditorTab> = orderedWindows.flatMap { window ->
  window.paths.map { EditorTab(window.id, it) }
}
