package io.github.safeuq.ideate.client.ui

import java.net.URLDecoder
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.parser.MarkdownParser

/**
 * A Markdown file as blocks: `MarkdownUtil.generateMarkdownHtml` with the same parser, then the
 * painter of Quick Documentation instead of a browser. [file] and [project] are paths, e.g.
 * "/work/demo/docs/notes.md" and "/work/demo".
 *
 * shortcut: no footnotes and no coloured alerts (`> [!NOTE]`), which IntelliJ adds itself.
 */
internal fun markdownBlocks(
  text: String,
  file: String,
  project: String,
  imageText: String,
): List<DocBlock> {
  val flavour = GFMFlavourDescriptor()
  val tree = MarkdownParser(flavour).buildMarkdownTreeFromString(text)
  // A browser centres a heading that names no side; Quick Documentation's Swing view doesn't.
  val html =
    HtmlGenerator(text, tree, flavour).generateHtml().replace("<th>", "<th align=\"center\">")
  return documentationBlocks(html, imageText, hasWebArrows = false) {
    projectFile(it, file, project)
  }
}

/**
 * The project's file an address in [file] names, e.g. "img/a.png" in "/work/demo/notes.md" is
 * "/work/demo/img/a.png"; null for everything a preview may not load (D80): the web, any other
 * `scheme:`, and files outside of [project].
 */
internal fun projectFile(address: String, file: String, project: String): String? {
  val path = runCatching {
    // A plus sign is no space in a path. The charset by name: Android has the other call from 13.
    URLDecoder.decode(
      address.substringBefore('#').substringBefore('?').replace("+", "%2B"),
      "UTF-8",
    )
  }
    .getOrNull()
    ?.replace('\\', '/')
  if (path.isNullOrBlank() || ':' in path || path.startsWith("//")) return null
  val whole = if (path.startsWith("/")) path else "${file.substringBeforeLast('/')}/$path"
  val parts = ArrayDeque<String>()
  for (part in whole.split('/')) {
    when (part) {
      "",
      "." -> {}
      ".." -> parts.removeLastOrNull() ?: return null
      else -> parts.addLast(part)
    }
  }
  // A drive's path has no slash in front: "C:/work/demo".
  val found = (if (whole.startsWith("/")) "/" else "") + parts.joinToString("/")
  return found.takeIf { it.startsWith(project.trimEnd('/') + "/") }
}
