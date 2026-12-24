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
 */
data class DocumentationOptions(val popupFirst: Boolean = true, val autoUpdate: Boolean = true)

/**
 * The documentation shown for the file [path], in the popup or in the tool window: IntelliJ's
 * `DocumentationBrowser` with its `DocumentationBrowserHistory`. [index] is the shown one of
 * [pages]; -1 while the first page is still loading.
 */
data class QuickDocumentation(
  val path: String,
  val pages: List<DocumentationPage> = emptyList(),
  val index: Int = -1,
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
