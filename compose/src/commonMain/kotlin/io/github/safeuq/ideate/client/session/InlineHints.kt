package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.HighlighterModel
import com.jetbrains.rd.ide.model.HintInlayHighlighterModel
import com.jetbrains.rd.ide.model.InlayPlacement
import com.jetbrains.rd.ide.model.MultipleDeclarativeHintsInlayModel
import java.io.ByteArrayInputStream
import java.io.DataInput
import java.io.DataInputStream
import kotlinx.serialization.Serializable

/**
 * A small box the editor shows inside a line, e.g. `e1:` before an argument or `Integer` before a
 * lambda's parameter. It takes no place in the document; its colours are its [Highlight]'s style.
 */
@Serializable
data class InlineHint(
  val text: String,
  /** Which class of JetBrains Client draws it: they have other sizes. */
  val kind: Kind,
  /** One size smaller than the editor's font. */
  val small: Boolean = true,
  /** `HintMarginPadding.MarginAndSmallerPadding`; only for [Kind.DECLARATIVE]. */
  val margin: Boolean = false,
  /** Belongs to the text before it: the caret stands before the hint, not after it. */
  val relatesToPrecedingText: Boolean = false,
  /** Of two hints at one offset, the higher one comes first. */
  val priority: Int = 0,
  /** After the line's end instead of at its offset (`InlayPlacement.AFTER_LINE_END`). */
  val atLineEnd: Boolean = false,
  /** What a click can hit; empty when no part of the hint does anything. */
  val parts: List<HintPart> = emptyList(),
  /** Sent with a [Kind.DECLARATIVE] hint; that of a [Kind.PLAIN] one is asked for. */
  val tooltip: String? = null,
  /** Null for a hint without a list to open or close. */
  val tree: HintTree? = null,
  /** Where the session finds the hint's markup, as [GutterIcon.markupKey]. */
  val markupKey: String = "",
) {
  /** With the lists of [switched] nodes open instead of closed, or the other way round. */
  fun switched(switched: Set<Int>): InlineHint {
    if (tree == null || switched.isEmpty()) return this
    val parts = tree.parts(switched)
    return copy(text = parts.joinToString("") { it.text }, parts = parts)
  }

  companion object {
    /** Of the hints at one offset, from left to right (`INLINE_ELEMENTS_COMPARATOR`). */
    val ORDER: Comparator<InlineHint> = compareBy({ it.relatesToPrecedingText }, { -it.priority })
  }

  enum class Kind {
    /** `HintInlayHighlighterModel`, drawn by `FrontendInlayModelAdapter.createRenderer`. */
    PLAIN,
    /** `MultipleDeclarativeHintsInlayModel`, drawn by `InlayPresentationList`. */
    DECLARATIVE,
  }
}

/**
 * One text of a declarative hint (`InlayPresentationEntry`): [action] is the node whose action a
 * ⌘-click (Ctrl-click) runs, [list] the one a click opens or closes (`parentIndexToSwitch`).
 */
@Serializable data class HintPart(val text: String, val action: Int? = null, val list: Int? = null)

/** A declarative hint's `TinyTree`: per node its first child, next sibling, tag and text. */
@Serializable
data class HintTree(
  private val firstChild: List<Int>,
  private val nextChild: List<Int>,
  private val tags: List<Int>,
  private val texts: List<String?>,
  /** Nodes with an action. The action itself is not sent. */
  private val actions: Set<Int>,
) {
  val hasLists
    get() = tags.any { it in EXPLICITLY_EXPANDED..IMPLICITLY_COLLAPSED }

  /** `PresentationEntryBuilder`: the texts that show, in order. */
  fun parts(switched: Set<Int> = emptySet()): List<HintPart> = buildList {
    fun children(node: Int) =
      generateSequence(firstChild[node]) { nextChild[it] }.takeWhile { it >= 0 }
    fun add(node: Int, action: Int?, list: Int?, toSwitch: Int?) {
      val tag = tags[node]
      if (tag == TEXT) {
        val text = texts[node].orEmpty()
        add(HintPart(text, action ?: node.takeIf { it in actions }, toSwitch))
        return
      }
      val isList = tag in EXPLICITLY_EXPANDED..IMPLICITLY_COLLAPSED
      val isOpen = (tag <= IMPLICITLY_EXPANDED) != (node in switched)
      val hidden = if (!isList) null else if (isOpen) COLLAPSED_BRANCH else EXPANDED_BRANCH
      for (child in children(node)) {
        if (tags[child] == hidden) continue
        add(
          child,
          action = if (tag == CLICK_HANDLER_SCOPE) node else action,
          list = if (isList) node else list,
          toSwitch = if (tag == COLLAPSE_BUTTON) list else toSwitch,
        )
      }
    }
    children(0).forEach { add(it, action = null, list = null, toSwitch = null) }
  }

  private companion object {
    // InlayTags.
    const val TEXT = 1
    const val COLLAPSE_BUTTON = 3
    const val EXPANDED_BRANCH = 4
    const val COLLAPSED_BRANCH = 5
    const val EXPLICITLY_EXPANDED = 6
    const val IMPLICITLY_EXPANDED = 7
    const val IMPLICITLY_COLLAPSED = 9
    const val CLICK_HANDLER_SCOPE = 10
  }
}

/** Reads the hints out of the backend's highlighters; see `docs/plans/inline-hints.md`. */
internal object InlineHints {
  /** A hint and the scheme keys its colours come from. */
  data class Sent(val hint: InlineHint, val keys: List<String>)

  fun isHint(model: HighlighterModel): Boolean =
    model is HintInlayHighlighterModel || model is MultipleDeclarativeHintsInlayModel

  /** Null for any other highlighter, and for a hint Ideate does not draw. */
  fun of(model: HighlighterModel): Sent? =
    when (model) {
      is HintInlayHighlighterModel -> plain(model)
      // shortcut: one hint per highlighter; several come only for the lines above code, which
      // Ideate does not draw yet.
      is MultipleDeclarativeHintsInlayModel ->
        // Bytes of another IDE version may not fit this reader: the hint is left out.
        model.hints.singleOrNull()?.let { runCatching { read(it.data) }.getOrNull() }
      else -> null
    }

  private fun plain(model: HintInlayHighlighterModel): Sent? {
    val atLineEnd = model.placement == InlayPlacement.AFTER_LINE_END
    if (model.placement != InlayPlacement.INLINE && !atLineEnd) return null
    // Shown only while Ctrl is held.
    if (model.inlayProperties.inPushToHintMode) return null
    val text = model.text?.parts.orEmpty().joinToString("") { it.text }
    if (text.isBlank()) return null
    return Sent(
      InlineHint(
        text,
        InlineHint.Kind.PLAIN,
        relatesToPrecedingText = model.relatesToPrecedingText,
        priority = model.priority,
        atLineEnd = atLineEnd,
      ),
      model.textAttributesKey?.let(EditorScheme::keyChain) ?: listOf("INLINE_PARAMETER_HINT"),
    )
  }

  /** `RdInlayDataExternalizer.read`; null for a hint above a line or without text. */
  fun read(data: ByteArray): Sent? {
    val input = DataInputStream(ByteArrayInputStream(data))
    var preceding = true
    val position = input.readCompressedInt()
    when (position) {
      INLINE -> {
        input.readCompressedInt()
        preceding = input.readBoolean()
      }
      END_OF_LINE -> input.readCompressedInt()
      else -> return null
    }
    val priority = input.readCompressedInt()
    val tooltip = if (input.readBoolean()) input.readText() else null
    val colour = input.readText()
    val size = input.readText()
    val padding = input.readText()
    val tree = readTree(input)
    val parts = tree.parts()
    val text = parts.joinToString("") { it.text }
    if (text.isBlank()) return null
    return Sent(
      InlineHint(
        text,
        InlineHint.Kind.DECLARATIVE,
        small = size == "ABitSmallerThanInEditor",
        margin = padding == "MarginAndSmallerPadding",
        relatesToPrecedingText = preceding,
        priority = priority,
        atLineEnd = position == END_OF_LINE,
        parts = parts.takeIf { all -> all.any { it.action != null || it.list != null } }.orEmpty(),
        tooltip = tooltip,
        tree = tree.takeIf { it.hasLists },
      ),
      listOf(
        when (colour) {
          "Parameter" -> "INLINE_PARAMETER_HINT"
          "TextWithoutBackground" -> "INLAY_TEXT_WITHOUT_BACKGROUND"
          else -> "INLAY_DEFAULT"
        },
      ),
    )
  }

  /** `TinyTree.Externalizer.read`. */
  private fun readTree(input: DataInput): HintTree {
    val size = input.readCompressedInt()
    require(size in 1..Byte.MAX_VALUE + 1) { "A hint's tree has $size nodes" }
    fun readBytes() = ByteArray(size).also(input::readFully).map { it.toInt() }
    val firstChild = readBytes()
    val nextChild = readBytes()
    val tags = readBytes()
    val actions = mutableSetOf<Int>()
    val texts =
      List(size) { node ->
        when (val type = input.readCompressedInt()) {
          0 -> if (input.readBoolean()) input.readText() else null
          1 -> input.readText().also { actions += node }
          2 -> null
          else -> error("Unknown payload type $type in a hint's tree")
        }
      }
    return HintTree(firstChild, nextChild, tags, texts, actions)
  }

  /** `DataInputOutputUtilRt.readINT`. */
  private fun DataInput.readCompressedInt(): Int {
    val first = readUnsignedByte()
    if (first < 192) return first
    var result = first - 192
    var shift = 6
    while (true) {
      val next = readUnsignedByte()
      result = result or ((next and 0x7F) shl shift)
      if (next and 0x80 == 0) return result
      shift += 7
    }
  }

  /** `IOUtil.readUTFFast`: a length byte and Latin-1 bytes, or 255 and Java's own format. */
  private fun DataInput.readText(): String {
    val length = readUnsignedByte()
    if (length == 0xFF) return readUTF()
    return String(ByteArray(length).also(::readFully), Charsets.ISO_8859_1)
  }

  // InlayDataExternalizer.writePosition.
  private const val INLINE = 0
  private const val END_OF_LINE = 1
}
