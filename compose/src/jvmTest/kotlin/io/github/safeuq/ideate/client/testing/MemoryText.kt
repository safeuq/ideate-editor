package io.github.safeuq.ideate.client.testing

import io.github.safeuq.ideate.client.connect.StoredText

/** A [StoredText] kept in memory: [text] is what was last written, null before any write. */
class MemoryText(var text: String? = null) : StoredText {
  override fun read() = text

  override fun write(text: String) {
    this.text = text
  }
}
