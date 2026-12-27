package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle

/** One page of documentation: the backend's [html] and the line under it. */
class DocumentationPage(
  val html: String,
  /** E.g. "< 26 >" or the module's name "alpha"; null without one. */
  val locationText: String? = null,
  val locationIcons: List<String> = emptyList(),
)

/** `DocumentationToolWindowManager.TOOL_WINDOW_ID`. */
internal const val DOCUMENTATION_WINDOW = "documentation.v2"

/**
 * With the Documentation window while it has a page ([shown]): JetBrains Client registers it itself
 * (`DocumentationToolWindowManager`, on the right, `sideTool`, `shouldBeAvailable = false`), so the
 * backend doesn't list it.
 */
internal fun List<BackendToolWindow>.withDocumentation(shown: Boolean): List<BackendToolWindow> {
  val others = filter { it.id != DOCUMENTATION_WINDOW }
  if (!shown) return others
  return others +
    BackendToolWindow(
      DOCUMENTATION_WINDOW,
      IdeateBundle.message("toolwindow.stripe.documentation.v2"),
      "expui/toolwindows/documentation.svg",
      "RIGHT",
      split = true,
      onStripe = true,
    )
}

/**
 * The options of the popup's and the window's menu, on in IntelliJ until switched off.
 *
 * @property popupFirst Show Documentation Popup First (not `documentation.skip.popup`): off, F1
 *   opens the window.
 * @property autoUpdate Auto-Update from Source (`documentation.auto.update`): the window follows
 *   the caret.
 * @property onHover Show on Mouse Move
 *   (`EditorSettingsExternalizable.isShowQuickDocOnMouseOverElement`).
 */
data class DocumentationOptions(
  val popupFirst: Boolean = true,
  val autoUpdate: Boolean = true,
  val onHover: Boolean = true,
  val fontSize: DocumentationFontSize = DocumentationFontSize.SMALL,
)

/** `FontSize`, the steps of Adjust Font Size…; [SMALL] is the size of the other texts. */
enum class DocumentationFontSize(private val size: Int) {
  XX_SMALL(10),
  X_SMALL(12),
  SMALL(13),
  MEDIUM(14),
  LARGE(16),
  X_LARGE(18),
  XX_LARGE(24);

  /** `DocumentationEditorPane.applyFontProps`. */
  val scale: Float
    get() = size.toFloat() / SMALL.size

  companion object {
    fun of(name: String?): DocumentationFontSize = entries.find { it.name == name } ?: SMALL
  }
}

/**
 * The documentation shown for the file [path], in the popup or in the tool window: IntelliJ's
 * `DocumentationBrowser` with its `DocumentationBrowserHistory`. [index] is the shown one of
 * [pages]; -1 while the first page is still loading. [isHover]: of the symbol under the mouse
 * pointer, in the editor's hover popup. [isSizing]: the slider of Adjust Font Size… is open, with
 * its middle at [sizingAt] on the screen, px (null: in the middle of the page). Not [isFocused]:
 * beside the completion list, which keeps the keys until it is asked for again.
 */
data class QuickDocumentation(
  val path: String,
  val pages: List<DocumentationPage> = emptyList(),
  val index: Int = -1,
  val isHover: Boolean = false,
  val isSizing: Boolean = false,
  val sizingAt: Pair<Float, Float>? = null,
  val isFocused: Boolean = true,
) {
  val page: DocumentationPage?
    get() = pages.getOrNull(index)

  val canGoBack: Boolean
    get() = index > 0

  val canGoForward: Boolean
    get() = index < pages.lastIndex

  /** A link's page after the shown one; what Forward led to is gone. */
  fun opened(page: DocumentationPage): QuickDocumentation =
    copy(pages = pages.take(index + 1) + page, index = index + 1)

  fun back(): QuickDocumentation = if (canGoBack) copy(index = index - 1) else this

  fun forward(): QuickDocumentation = if (canGoForward) copy(index = index + 1) else this

  companion object {
    /** `ThinClientDocumentationLinkHandler.resolveLink`: only these go to the backend. */
    fun isBackendLink(url: String): Boolean = url.startsWith("psi_element://")

    /** The other links open in this device's browser; no `file:`, `javascript:` or the like. */
    fun isWebLink(url: String): Boolean =
      url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
  }
}
