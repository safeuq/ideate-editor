package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.text.style.TextAlign
import java.io.StringReader
import org.ccil.cowan.tagsoup.HTMLSchema
import org.ccil.cowan.tagsoup.Parser
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

/** A part of a documentation page, one under the other (docs/plans/quick-documentation.md). */
internal sealed interface DocBlock {
  /** The part of the Markdown file it is made of; null in a page of the backend. */
  val source: IntRange?
    get() = null

  data class Text(
    val runs: List<DocRun>,
    val kind: TextKind,
    override val source: IntRange? = null,
  ) : DocBlock

  /** `<pre><code>` or `<blockquote><pre>`. */
  data class Code(
    val text: String,
    /** Where its text starts in the Markdown file it is from. */
    val start: Int? = null,
    override val source: IntRange? = null,
  ) : DocBlock

  data object Rule : DocBlock

  /** A list's row: [marker] is "•" or e.g. "2.". */
  data class Item(
    val marker: String,
    val blocks: List<DocBlock>,
    override val source: IntRange? = null,
  ) : DocBlock

  /** A picture of the project, [path] in the preview of a file; [text] stands for it until then. */
  data class Picture(
    val path: String,
    val text: String,
    override val source: IntRange? = null,
  ) : DocBlock

  data class Quote(val blocks: List<DocBlock>, override val source: IntRange? = null) : DocBlock

  /** Each row's cells; [isSections]: `<table class='sections'>`, e.g. "Returns:" and its text. */
  data class Table(
    val rows: List<List<DocCell>>,
    val isSections: Boolean,
    override val source: IntRange? = null,
  ) : DocBlock
}

/** This block, made of [source] unless it knows a smaller part itself. */
private fun DocBlock.madeOf(source: IntRange?): DocBlock =
  if (source == null || this.source != null) this
  else
    when (this) {
      is DocBlock.Text -> copy(source = source)
      is DocBlock.Code -> copy(source = source)
      is DocBlock.Item -> copy(source = source)
      is DocBlock.Picture -> copy(source = source)
      is DocBlock.Quote -> copy(source = source)
      is DocBlock.Table -> copy(source = source)
      is DocBlock.Rule -> this
    }

internal data class DocCell(
  val blocks: List<DocBlock>,
  val align: TextAlign = TextAlign.Start,
  /** A `th`. */
  val isHeading: Boolean = false,
)

internal enum class TextKind {
  /** `div.top` and `div.bottom`: the class or package. */
  EDGE,
  /** `div.definition`: the signature in the editor's font. */
  DEFINITION,
  PARAGRAPH,
  /** Text with no `<p>` around it, e.g. after a code block: no space above and below. */
  BARE,
  /** A list's row, and a `<p>` in a cell: a paragraph's lines without its space. */
  ROW,
  SECTION_TITLE,
  HEADING_1,
  HEADING_2,
  HEADING_3,
  HEADING_4,
  HEADING_5,
  HEADING_6,
}

/** Text of one look, or the icon [iconPath] in its place. */
internal data class DocRun(
  val text: String,
  val look: DocLook = DocLook(),
  val iconPath: String? = null,
)

internal data class DocLook(
  val isBold: Boolean = false,
  val isItalic: Boolean = false,
  val isUnderlined: Boolean = false,
  val isStruck: Boolean = false,
  val isCode: Boolean = false,
  val isGrey: Boolean = false,
  /** 1 for `<sup>`, -1 for `<sub>`. */
  val shift: Int = 0,
  val link: String? = null,
)

/**
 * The backend's documentation HTML as blocks, after `DocumentationManager.decorate`: a line between
 * the signature and the text, a paragraph around the first bare text and an arrow behind a web
 * link. Nothing of it is run or loaded: no scripts, no styles, and [imageText] stands for a picture
 * without a text of its own.
 */
internal fun documentationBlocks(
  html: String,
  imageText: String,
  /** An arrow behind a link to the web. */
  hasWebArrows: Boolean = true,
  /** The file of a picture that may be loaded, by its `src`; null for any other. */
  picturePath: (String) -> String? = { null },
): List<DocBlock> = DocumentationReader(imageText, hasWebArrows, picturePath).read(parse(html))

/** How long the page's text is, which decides the popup's width (`getPreferredContentWidth`). */
internal fun List<DocBlock>.textLength(): Int = sumOf { block ->
  when (block) {
    is DocBlock.Text -> block.runs.sumOf { it.text.length }
    is DocBlock.Code -> block.text.length
    is DocBlock.Rule -> 0
    is DocBlock.Picture -> block.text.length
    is DocBlock.Item -> block.blocks.textLength()
    is DocBlock.Quote -> block.blocks.textLength()
    is DocBlock.Table -> block.rows.sumOf { row -> row.sumOf { it.blocks.textLength() } }
  }
}

private class Node(val tag: String, val attributes: Map<String, String> = emptyMap()) {
  val children = mutableListOf<Any>()

  val classes: List<String>
    get() = attributes["class"].orEmpty().split(' ')

  val elements: List<Node>
    get() = children.filterIsInstance<Node>()

  /** The Markdown parser's `md-src-pos="12..40"`. */
  val source: IntRange?
    get() {
      val offsets = attributes["md-src-pos"]?.split("..")?.map { it.toIntOrNull() ?: return null }
      return if (offsets?.size == 2 && offsets[0] <= offsets[1]) offsets[0]..offsets[1] else null
    }

  fun find(name: String): Node? = elements.firstNotNullOfOrNull {
    if (it.tag == name) it else it.find(name)
  }

  fun text(): String =
    children.joinToString("") {
      when {
        it !is Node -> it.toString()
        it.tag == "br" -> "\n"
        else -> it.text()
      }
    }

  val isBlank: Boolean
    get() = children.all {
      if (it is Node) it.tag !in setOf("img", "icon") && it.isBlank else it.toString().isBlank()
    }
}

private val htmlSchema: HTMLSchema by lazy { HTMLSchema() }

/** `<icon>` has no end tag in the backend's HTML and TagSoup doesn't know it. */
private val openIcon = Regex("""(<icon\b[^>]*>)(?!</icon>)""", RegexOption.IGNORE_CASE)

/**
 * `<table class='sections'><p><tr>`: at the `<p>` TagSoup ends the table and starts one without a
 * class.
 */
private val paragraphInTable = Regex("""(<table\b[^>]*>)\s*<p>""", RegexOption.IGNORE_CASE)

private fun closed(html: String) =
  html.replace(openIcon) { it.value + "</icon>" }.replace(paragraphInTable) { it.groupValues[1] }

private fun parse(html: String): Node {
  val root = Node("#root")
  val open = ArrayDeque(listOf(root))
  val parser = Parser()
  parser.setProperty(Parser.schemaProperty, htmlSchema)
  parser.contentHandler =
    object : DefaultHandler() {
      override fun startElement(
        uri: String?,
        localName: String,
        qualifiedName: String?,
        attributes: Attributes,
      ) {
        val values =
          (0 until attributes.length).associate {
            attributes.getLocalName(it).lowercase() to attributes.getValue(it)
          }
        val node = Node(localName.lowercase(), values)
        open.last().children += node
        open.addLast(node)
      }

      override fun endElement(uri: String?, localName: String, qualifiedName: String?) {
        if (open.size > 1) open.removeLast()
      }

      override fun characters(characters: CharArray, start: Int, length: Int) {
        open.last().children += String(characters, start, length)
      }
    }
  parser.parse(InputSource(StringReader(closed(html))))
  return root
}

private class DocumentationReader(
  private val imageText: String,
  private val hasWebArrows: Boolean,
  private val picturePath: (String) -> String?,
) {
  fun read(root: Node): List<DocBlock> {
    val body = root.find("body") ?: root
    val parts = body.elements.filterNot { "sections" in it.classes && it.isBlank }
    val hasParts = parts.any { part -> part.classes.any { it in DECORATED } }
    if (!hasParts) return blocksOf(body, firstIsParagraph = true)
    return buildList {
      parts.forEachIndexed { index, part ->
        addAll(part(part))
        val next = parts.getOrNull(index + 1)
        if (next != null && needsRule(part.classes, next.classes)) add(DocBlock.Rule)
      }
    }
  }

  private fun part(part: Node): List<DocBlock> =
    when {
      "definition" in part.classes ->
        listOfNotNull(textOf(part.children, TextKind.DEFINITION, isPre = true))
      "bottom" in part.classes || "top" in part.classes ->
        listOfNotNull(textOf(part.children, TextKind.EDGE))
      part.tag in BLOCK_TAGS && part.tag != "div" -> block(part)
      else -> blocksOf(part, firstIsParagraph = true)
    }

  /** `decorate`'s `<hr>`: in front of a signature or a text, and behind a signature. */
  private fun needsRule(part: List<String>, next: List<String>): Boolean {
    if (part.none { it in DECORATED }) return false
    return "definition" in next ||
      ("content" in next && "sections" !in part) ||
      ("definition" in part && ("sections" in next || "bottom" in next))
  }

  /** [parent]'s children: a run of text and inline tags is one [DocBlock.Text]. */
  private fun blocksOf(
    parent: Node,
    firstIsParagraph: Boolean = false,
    kind: TextKind = TextKind.BARE,
  ): List<DocBlock> {
    val blocks = mutableListOf<DocBlock>()
    val inline = mutableListOf<Any>()
    fun endText() {
      textOf(inline, if (firstIsParagraph && blocks.isEmpty()) TextKind.PARAGRAPH else kind)
        ?.let(blocks::add)
      inline.clear()
    }
    for (child in parent.children) {
      if (child is Node && child.holdsBlocks()) {
        endText()
        blocks += block(child)
      } else inline += child
    }
    endText()
    return blocks
  }

  /** Also an inline tag around a block, e.g. `<b><p>…</p></b>`, so that nothing gets lost. */
  private fun Node.holdsBlocks(): Boolean =
    tag in BLOCK_TAGS || pathOf(this) != null || elements.any { it.holdsBlocks() }

  // shortcut: a picture stands in a row of its own, also one inside a line of text.
  private fun pathOf(node: Node): String? =
    if (node.tag == "img") node.attributes["src"]?.let(picturePath) else null

  private fun textOf(picture: Node): String =
    picture.attributes["alt"]?.takeIf { it.isNotBlank() } ?: imageText

  private fun block(node: Node): List<DocBlock> {
    // Of a fence only the `<code>` in the `<pre>` has it.
    val source = node.source ?: node.elements.singleOrNull()?.source
    return blocksIn(node).map { it.madeOf(source) }
  }

  private fun blocksIn(node: Node): List<DocBlock> {
    val only =
      node.elements.singleOrNull().takeIf {
        node.children.all { it is Node || it.toString().isBlank() }
      }
    return when (node.tag) {
      "p" -> blocksOf(node, kind = TextKind.PARAGRAPH)
      "h1" -> blocksOf(node, kind = TextKind.HEADING_1)
      "h2" -> blocksOf(node, kind = TextKind.HEADING_2)
      "h3" -> blocksOf(node, kind = TextKind.HEADING_3)
      "h4" -> blocksOf(node, kind = TextKind.HEADING_4)
      "h5" -> blocksOf(node, kind = TextKind.HEADING_5)
      "h6" -> blocksOf(node, kind = TextKind.HEADING_6)
      "hr" -> listOf(DocBlock.Rule)
      "pre" ->
        if (only?.tag == "code") listOf(code(only))
        else listOfNotNull(textOf(node.children, TextKind.DEFINITION, isPre = true))
      "blockquote" ->
        if (only?.tag == "pre") listOf(code(only)) else listOf(DocBlock.Quote(blocksOf(node)))
      "ul",
      "ol" -> items(node)
      "dd" -> listOf(DocBlock.Item("", blocksOf(node)))
      "table" -> listOfNotNull(table(node))
      "img" -> listOf(DocBlock.Picture(checkNotNull(pathOf(node)), textOf(node)))
      "script",
      "style",
      "head" -> emptyList()
      else -> blocksOf(node)
    }
  }

  private fun code(node: Node) = DocBlock.Code(node.text().trim('\n', '\r').replace("\t", "    "))

  private fun items(list: Node): List<DocBlock> {
    var number = list.attributes["start"]?.toIntOrNull() ?: 1
    return list.elements.map { item ->
      if (item.tag != "li") return@map DocBlock.Item("", block(item))
      DocBlock.Item(
        if (list.tag == "ol") "${number++}." else "•",
        blocksOf(item, kind = TextKind.ROW),
        item.source,
      )
    }
  }

  private fun table(table: Node): DocBlock.Table? {
    val isSections = "sections" in table.classes
    val rows =
      rowsOf(table)
        .filterNot { it.isBlank }
        .map { row ->
          row.elements
            .filter { it.tag == "td" || it.tag == "th" }
            .map { cell ->
              if ("section" in cell.classes)
                DocCell(listOfNotNull(textOf(withoutParagraphs(cell), TextKind.SECTION_TITLE)))
              else
                DocCell(
                  blocksOf(cell).map { block ->
                    inCell(block).let { if (cell.tag == "th") inBold(it) else it }
                  },
                  alignOf(cell),
                  isHeading = cell.tag == "th",
                )
            }
        }
    return DocBlock.Table(rows, isSections).takeIf { rows.isNotEmpty() }
  }

  /** `td p { padding-top: 0; padding-bottom: 0; }`: the cell has the space. */
  private fun inCell(block: DocBlock): DocBlock =
    if (block is DocBlock.Text && block.kind == TextKind.PARAGRAPH) block.copy(kind = TextKind.ROW)
    else block

  private fun alignOf(cell: Node): TextAlign =
    when (cell.attributes["align"]) {
      "left" -> TextAlign.Start
      "center" -> TextAlign.Center
      "right" -> TextAlign.End
      else -> TextAlign.Start
    }

  private fun inBold(block: DocBlock): DocBlock =
    if (block is DocBlock.Text)
      block.copy(runs = block.runs.map { it.copy(look = it.look.copy(isBold = true)) })
    else block

  private fun withoutParagraphs(node: Node): List<Any> =
    node.children.flatMap {
      if (it is Node && it.tag == "p") withoutParagraphs(it) else listOf(it)
    }

  private fun rowsOf(node: Node): List<Node> =
    node.elements.flatMap { if (it.tag == "tr") listOf(it) else rowsOf(it) }

  private fun textOf(children: List<Any>, kind: TextKind, isPre: Boolean = false): DocBlock.Text? {
    val runs = mutableListOf<DocRun>()
    for (child in children) addRuns(child, DocLook(), isPre, runs)
    val trimmed = trimmed(runs)
    return DocBlock.Text(trimmed, kind).takeIf { trimmed.isNotEmpty() }
  }

  private fun addRuns(child: Any, look: DocLook, isPre: Boolean, runs: MutableList<DocRun>) {
    if (child !is Node) {
      val text = if (isPre) child.toString() else collapsed(child.toString(), runs)
      val last = runs.lastOrNull()
      // The parser hands over "<T>" in three parts.
      if (last != null && last.iconPath == null && last.look == look && last.text != "\n")
        runs[runs.lastIndex] = last.copy(text = last.text + text)
      else if (text.isNotEmpty()) runs += DocRun(text, look)
      return
    }
    when (child.tag) {
      "br" -> runs += DocRun("\n", look)
      "icon" -> iconPath(child.attributes["src"].orEmpty())?.let { runs += DocRun("", look, it) }
      "img" -> runs += DocRun(textOf(child), look.copy(isGrey = true))
      // A Markdown task: `- [x] done`.
      "input" ->
        if (child.attributes["type"] == "checkbox")
          runs += DocRun(if ("checked" in child.attributes) "☑ " else "☐ ", look)
      "script",
      "style" -> {}
      else -> {
        val inner = lookIn(child, look)
        child.children.forEach { addRuns(it, inner, isPre || child.tag == "pre", runs) }
        val isWebLink = hasWebArrows && child.tag == "a" && inner.link?.startsWith("http") == true
        if (isWebLink && runs.lastOrNull()?.iconPath != EXTERNAL_LINK)
          runs += DocRun("", inner, EXTERNAL_LINK)
      }
    }
  }

  private fun lookIn(node: Node, look: DocLook): DocLook =
    when (node.tag) {
      "b",
      "strong",
      "th" -> look.copy(isBold = true)
      "i",
      "em",
      "cite",
      "dfn",
      "var" -> look.copy(isItalic = true)
      "u" -> look.copy(isUnderlined = true)
      "s",
      "del",
      "strike" -> look.copy(isStruck = true)
      "code",
      "tt",
      "samp",
      "kbd" -> look.copy(isCode = true)
      "sup" -> look.copy(shift = 1)
      "sub" -> look.copy(shift = -1)
      "a" -> look.copy(link = node.attributes["href"])
      "span" -> if ("grayed" in node.classes) look.copy(isGrey = true) else look
      else -> look
    }

  /** White space as a browser shows it: one space, and none after another one. */
  private fun collapsed(text: String, before: List<DocRun>): String {
    val one = text.replace(whiteSpace, " ")
    val last = before.lastOrNull()
    val endsWithSpace =
      last == null ||
        (last.iconPath == null && last.text.lastOrNull().let { it == ' ' || it == '\n' })
    return if (endsWithSpace) one.removePrefix(" ") else one
  }

  private fun trimmed(runs: List<DocRun>): List<DocRun> {
    fun DocRun.isEmptyText() = iconPath == null && text.isBlank()
    val kept =
      runs.dropWhile { it.isEmptyText() }.dropLastWhile { it.isEmptyText() }.toMutableList()
    if (kept.isNotEmpty() && kept.last().iconPath == null)
      kept[kept.lastIndex] = kept.last().let { it.copy(text = it.text.trimEnd(' ', '\n', '\r')) }
    if (kept.isNotEmpty() && kept.first().iconPath == null)
      kept[0] = kept.first().let { it.copy(text = it.text.trimStart('\n', '\r')) }
    return kept
  }

  private companion object {
    val DECORATED = setOf("definition", "content", "sections")
    val BLOCK_TAGS =
      setOf("p", "div", "pre", "table", "blockquote", "ol", "ul", "dl", "dt", "dd", "hr") +
        setOf("h1", "h2", "h3", "h4", "h5", "h6", "details", "summary", "center", "script", "style")

    /** Not the no-break space, which HTML keeps. */
    val whiteSpace = Regex("[ \t\r\n]+")
  }
}

internal const val EXTERNAL_LINK = "expui/ide/externalLink.svg"

/**
 * The file of an icon the backend names, e.g. "AllIcons.Nodes.Class" is `expui/nodes/class.svg`;
 * null for one that Ideate doesn't have. The names that differ are PlatformIconMappings.json's.
 */
private fun iconPath(name: String): String? {
  if (name == "AllIcons.Ide.External_link_arrow") return EXTERNAL_LINK
  val node = name.removePrefix("AllIcons.Nodes.").takeIf { it != name } ?: return null
  val file = RENAMED_NODES[node] ?: node.replaceFirstChar { it.lowercase() }
  return "expui/nodes/$file.svg".takeIf { '.' !in file && '/' !in file }
}

private val RENAMED_NODES =
  mapOf(
    "Annotationtype" to "annotation",
    "AbstractClass" to "classAbstract",
    "AnonymousClass" to "classAnonymous",
    "ExceptionClass" to "exception",
    "AbstractMethod" to "methodAbstract",
    "JavaModule" to "moduleJava",
    "PpLib" to "library",
    "PpLibFolder" to "libraryFolder",
    "PpJdk" to "jdk",
  )
