package io.github.safeuq.ideate.client.session

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.EOFException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The bytes of a declarative hint, written here as `RdInlayDataExternalizer.save` writes them. */
class InlineHintsTest {
  private class Node(val tag: Int, val text: String? = null, vararg val children: Node)

  private fun DataOutputStream.number(value: Int) {
    if (value < 192) return writeByte(value)
    writeByte(192 + (value and 0x3F))
    var rest = value ushr 6
    while (rest >= 128) {
      writeByte(rest and 0x7F or 0x80)
      rest = rest ushr 7
    }
    writeByte(rest)
  }

  private fun DataOutputStream.text(value: String) {
    if (value.length < 255 && value.all { it.code < 128 }) {
      writeByte(value.length)
      writeBytes(value)
    } else {
      writeByte(0xFF)
      writeUTF(value)
    }
  }

  private fun bytes(
    position: List<Int>,
    root: Node,
    colour: String = "Default",
    size: String = "AsInEditor",
    padding: String = "OnlyPadding",
    preceding: Boolean = false,
    tooltip: String? = null,
  ): ByteArray {
    val nodes = mutableListOf<Node>()
    val firstChild = mutableListOf<Int>()
    val nextChild = mutableListOf<Int>()
    fun add(node: Node): Int {
      val index = nodes.size
      nodes += node
      firstChild += -1
      nextChild += -1
      node.children
        .map(::add)
        .also { firstChild[index] = it.firstOrNull() ?: -1 }
        .zipWithNext { one, next ->
          nextChild[one] = next
        }
      return index
    }
    add(root)
    val result = ByteArrayOutputStream()
    DataOutputStream(result).run {
      number(position[0])
      number(position[1])
      if (position[0] == 0) writeBoolean(preceding)
      position.drop(2).forEach { number(it) }
      writeBoolean(tooltip != null)
      tooltip?.let { text(it) }
      listOf(colour, size, padding).forEach { text(it) }
      number(nodes.size)
      firstChild.forEach { writeByte(it) }
      nextChild.forEach { writeByte(it) }
      nodes.forEach { writeByte(it.tag) }
      nodes.forEach { node ->
        number(0)
        writeBoolean(node.text != null)
        node.text?.let { text(it) }
      }
      text("java.implicit.types")
      writeBoolean(false)
    }
    return result.toByteArray()
  }

  /**
   * Inferred types (`forEach(Integer item -> …`) did not show at all: nothing read their bytes.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun aTypeHintIsRead() {
    // Offset 300 takes two bytes; the text has a character outside ASCII.
    val sent =
      InlineHints.read(
        bytes(listOf(0, 300, 7), Node(0, null, Node(1, "Liste"), Node(1, "é")), tooltip = "tip"),
      )
    assertEquals(
      InlineHints.Sent(
        InlineHint("Listeé", InlineHint.Kind.DECLARATIVE, small = false, priority = 7),
        listOf("INLAY_DEFAULT"),
      ),
      sent,
    )
    val other =
      InlineHints.read(
        bytes(
          listOf(1, 4, 0),
          Node(0, null, Node(1, "int")),
          "TextWithoutBackground",
          "ABitSmallerThanInEditor",
          "MarginAndSmallerPadding",
        ),
      )
    assertEquals(
      InlineHints.Sent(
        InlineHint(
          "int",
          InlineHint.Kind.DECLARATIVE,
          small = true,
          margin = true,
          relatesToPrecedingText = true,
          atLineEnd = true,
        ),
        listOf("INLAY_TEXT_WITHOUT_BACKGROUND"),
      ),
      other,
    )
  }

  /**
   * A long type comes with both of its forms, `Map<…>` and `Map<String, Integer>`: only the one
   * that is open shows.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun onlyTheOpenFormOfALongTypeShows() {
    fun map(state: Int) =
      bytes(
        listOf(0, 1, 0),
        Node(
          0,
          null,
          Node(1, "Map<"),
          Node(state, null, Node(4, null, Node(1, "String, Integer")), Node(5, null, Node(1, "…"))),
          Node(1, ">"),
        ),
      )
    assertEquals("Map<String, Integer>", InlineHints.read(map(7))?.hint?.text)
    assertEquals("Map<…>", InlineHints.read(map(9))?.hint?.text)
  }

  /**
   * A hint above a line is not one inside it, and bytes cut short end in an error, not in a wrong
   * hint.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/601
   */
  @Test
  fun whatIsNotAnInlineHintIsLeftOut() {
    assertNull(InlineHints.read(bytes(listOf(2, 10, 0, 0), Node(0, null, Node(1, "usages")))))
    val whole = bytes(listOf(0, 1, 0), Node(0, null, Node(1, "Integer")))
    assertFailsWith<EOFException> { InlineHints.read(whole.copyOf(30)) }
  }
}
