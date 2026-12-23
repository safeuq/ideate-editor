package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.safeuq.ideate.client.session.TrustedDomains
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OpenUrlDialogTest {
  private fun answers(check: ComposeUiTest.() -> Unit): List<String> {
    val answers = mutableListOf<String>()
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          OpenUrlDialog("https://example.com/a", { answers += "open" }, { answers += "close" })
        }
      },
    ) {
      check()
      waitForIdle()
    }
    return answers
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/494
   *
   * A URL the backend sends opens only after Open, and the question names it.
   */
  @Test
  fun aBackendUrlWaitsForOpen() {
    val question = "Remote host wants to open the following URL: https://example.com/a"
    assertEquals(emptyList(), answers { onNodeWithText(question).assertExists() })
    assertEquals(listOf("open"), answers { onNodeWithText("Open").performClick() })
    assertEquals(listOf("close"), answers { onNodeWithText("Cancel").performClick() })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * On a Mac an alert focuses its button that isn't the default, so Enter doesn't open the page.
   */
  @Test
  fun enterCancelsOnAMac() {
    val expected = if (IS_MAC) "close" else "open"
    assertEquals(
      listOf(expected),
      answers {
        waitForIdle()
        onNode(isFocused()).performKeyInput { pressKey(Key.Enter) }
      },
    )
  }

  /** The pages opened, the domains trusted after [check] with [urls] waiting. */
  private fun opened(vararg urls: String, check: ComposeUiTest.() -> Unit): List<String> {
    var waiting by mutableStateOf(urls.toList())
    val opened = mutableListOf<String>()
    val browser =
      object : UriHandler {
        override fun openUri(uri: String) {
          opened += uri
        }
      }
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(
          LocalClientFonts provides testFonts,
          LocalUriHandler provides browser,
        ) {
          UrlsToOpen(waiting, { waiting = waiting.drop(1) }, {})
        }
      },
    ) {
      waitForIdle()
      check()
      waitForIdle()
    }
    return opened
  }

  @AfterTest fun forget() = TrustedDomains.loadState("[]")

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * A ticked box and Open trust the page's domain, so its next page opens without a question; the
   * box starts empty for another domain.
   */
  @Test
  fun aTickedBoxTrustsTheDomain() {
    val first = "https://example.com/a"
    val second = "https://example.com/b"
    val pages =
      opened(first, second, "https://other.example/") {
        onNodeWithText("Do not ask for 'example.com'").assertIsOff().performClick()
        onNodeWithText("Open").performClick()
        waitForIdle()
        onNodeWithText("Do not ask for 'other.example'").assertIsOff()
      }
    assertEquals(listOf(first, second), pages)
    assertEquals(listOf("example.com"), TrustedDomains.domains)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * Cancel trusts nothing, ticked or not, nor does Open without the tick.
   */
  @Test
  fun onlyATickAndOpenTrust() {
    opened("https://example.com/a", "https://other.example/") {
      onNodeWithText("Do not ask for 'example.com'").performClick()
      onNodeWithText("Cancel").performClick()
      waitForIdle()
      onNodeWithText("Open").performClick()
    }
    assertEquals(emptyList(), TrustedDomains.domains)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * An address that isn't a plain web page has no domain to trust, so no box.
   */
  @Test
  fun noBoxWithoutADomain() {
    opened("mailto:someone@example.com") {
      onNodeWithText("Do not ask for", substring = true).assertDoesNotExist()
      onNodeWithText("Open").assertExists()
    }
  }
}
