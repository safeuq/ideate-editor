package io.github.safeuq.ideate.client.ui

import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString

/** Stands in for the machine's clipboard. */
class TestClipboard : ClipboardManager {
  var copied: AnnotatedString? = null

  override fun getText() = copied

  override fun setText(annotatedString: AnnotatedString) {
    copied = annotatedString
  }
}
