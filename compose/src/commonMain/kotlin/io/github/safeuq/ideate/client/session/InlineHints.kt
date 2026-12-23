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
) {
  enum class Kind {
    /** `HintInlayHighlighterModel`, drawn by `FrontendInlayModelAdapter.createRenderer`. */
    PLAIN,
    /** `MultipleDeclarativeHintsInlayModel`, drawn by `InlayPresentationList`. */
    DECLARATIVE,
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
    if (input.readBoolean()) input.readText()
    val colour = input.readText()
    val size = input.readText()
    val padding = input.readText()
    val text = readTree(input)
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

  /** `TinyTree.Externalizer.read` and `PresentationEntryBuilder`: the texts that show, in order. */
  private fun readTree(input: DataInput): String {
    val size = input.readCompressedInt()
    require(size in 1..Byte.MAX_VALUE + 1) { "A hint's tree has $size nodes" }
    val firstChild = ByteArray(size).also(input::readFully)
    val nextChild = ByteArray(size).also(input::readFully)
    val tags = ByteArray(size).also(input::readFully)
    val texts =
      List(size) {
        when (val type = input.readCompressedInt()) {
          0 -> if (input.readBoolean()) input.readText() else null
          // The action itself is not sent.
          1 -> input.readText()
          2 -> null
          else -> error("Unknown payload type $type in a hint's tree")
        }
      }
    fun children(node: Int) =
      generateSequence(firstChild[node].toInt()) { nextChild[it].toInt() }.takeWhile { it >= 0 }
    fun append(node: Int, into: StringBuilder) {
      val hiddenBranch =
        when (tags[node].toInt()) {
          TEXT -> {
            into.append(texts[node].orEmpty())
            return
          }
          EXPLICITLY_EXPANDED,
          IMPLICITLY_EXPANDED -> COLLAPSED_BRANCH
          EXPLICITLY_COLLAPSED,
          IMPLICITLY_COLLAPSED -> EXPANDED_BRANCH
          else -> null
        }
      children(node).filter { tags[it].toInt() != hiddenBranch }.forEach { append(it, into) }
    }
    return buildString { children(0).forEach { append(it, this) } }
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

  // InlayTags.
  private const val TEXT = 1
  private const val EXPANDED_BRANCH = 4
  private const val COLLAPSED_BRANCH = 5
  private const val EXPLICITLY_EXPANDED = 6
  private const val IMPLICITLY_EXPANDED = 7
  private const val EXPLICITLY_COLLAPSED = 8
  private const val IMPLICITLY_COLLAPSED = 9
}
