package io.github.safeuq.ideate.client.session

/** One page of the documentation popup: the backend's [html] and the line under it. */
class DocumentationPage(
  val html: String,
  /** E.g. "< 26 >" or the module's name "alpha"; null without one. */
  val locationText: String? = null,
  val locationIcons: List<String> = emptyList(),
)

/**
 * The Quick Documentation popup of the file [path], IntelliJ's `DocumentationBrowser` with its
 * `DocumentationBrowserHistory`. [index] is the shown one of [pages]; -1 while the first page is
 * still loading.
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
