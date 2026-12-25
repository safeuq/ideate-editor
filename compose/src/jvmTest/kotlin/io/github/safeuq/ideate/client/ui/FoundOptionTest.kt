package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.testing.showUi
import kotlin.test.Test
import kotlin.test.assertEquals

class FoundOptionTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/674
   *
   * The text is sent for each page when it is chosen and when it is there, and a window without a
   * search takes the last window's away.
   */
  @Test
  fun theTextIsSentForEachPage() {
    var text by mutableStateOf("")
    var page by mutableStateOf<String?>("java")
    var isThere by mutableStateOf(true)
    val sent = mutableListOf<String>()
    showUi(100, 100, content = { FoundOption(text, page, isThere) { sent += it } }) {
      fun taken(afterMs: Long = 400): List<String> {
        waitForIdle()
        mainClock.advanceTimeBy(afterMs)
        waitForIdle()
        return sent.toList().also { sent.clear() }
      }
      assertEquals(listOf(""), taken())

      page = null
      text = "wrap"
      assertEquals(emptyList(), taken())
      isThere = false
      page = "java"
      assertEquals(listOf("wrap"), taken())
      isThere = true
      assertEquals(listOf("wrap"), taken())
      // At once on another page: 0.2 s later the backend shows the text it had before.
      page = "kotlin"
      assertEquals(listOf("wrap"), taken(32))
      text = "wrap c"
      assertEquals(emptyList(), taken(100))
      assertEquals(listOf("wrap c"), taken())

      // Emptied: the marks go at once.
      text = ""
      assertEquals(listOf(""), taken(32))
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/674
   *
   * "advanced settings" after "caret blinking" showed "Nothing found" on that page.
   */
  @Test
  fun aPagesOwnNameFiltersNothingOnIt() {
    assertEquals("", foundText(" advanced set", "Advanced Settings"))
    assertEquals("cyclic", foundText("cyclic ", "Advanced Settings"))
    assertEquals("settings", foundText("settings", "Advanced Settings"))
    assertEquals("", foundText("", null))
    assertEquals("wrap", foundText("wrap", null))
  }
}
