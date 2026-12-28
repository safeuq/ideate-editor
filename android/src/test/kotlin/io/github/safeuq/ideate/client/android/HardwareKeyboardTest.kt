package io.github.safeuq.ideate.client.android

import android.content.res.Configuration
import kotlin.test.assertEquals
import org.junit.Test

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/984
 *
 * With a hardware keyboard the editor has the focus after a connect; the soft keyboard alone, or
 * one that is folded away, must not count as one.
 */
class HardwareKeyboardTest {
  @Test
  fun onlyAnOpenKeyboardWithLettersCounts() {
    fun counts(kind: Int, hidden: Int) =
      Configuration()
        .apply {
          keyboard = kind
          hardKeyboardHidden = hidden
        }
        .hasHardwareKeyboard()
    val open = Configuration.HARDKEYBOARDHIDDEN_NO
    val folded = Configuration.HARDKEYBOARDHIDDEN_YES
    assertEquals(true, counts(Configuration.KEYBOARD_QWERTY, open))
    assertEquals(false, counts(Configuration.KEYBOARD_QWERTY, folded))
    assertEquals(false, counts(Configuration.KEYBOARD_NOKEYS, folded))
    assertEquals(false, counts(Configuration.KEYBOARD_12KEY, open))
  }
}
