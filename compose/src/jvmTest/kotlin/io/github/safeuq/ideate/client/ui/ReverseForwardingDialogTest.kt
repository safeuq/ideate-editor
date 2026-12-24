package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.jetbrains.codeWithMe.model.portForwardingModel
import io.github.safeuq.ideate.client.session.RefusedPort
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals

/** The question before the backend's programs may connect to a port of this device. */
@OptIn(ExperimentalTestApi::class)
class ReverseForwardingDialogTest {
  private fun answers(check: ComposeUiTest.() -> Unit): List<Boolean> {
    val answers = mutableListOf<Boolean>()
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          ReverseForwardingDialog("build-server", 3000) { answers += it }
        }
      },
    ) {
      waitForIdle()
      check()
      waitForIdle()
    }
    return answers
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * The question names the host and the port, and only Allow means yes: Enter and Escape say no.
   */
  @Test
  fun onlyAllowMeansYes() {
    val question =
      "Programs on build-server will be able to connect to port 3000 on this device.\n\n" +
        "If you don't trust the source, decline the operation."
    assertEquals(emptyList(), answers { onNodeWithText(question).assertExists() })
    assertEquals(listOf(true), answers { onNodeWithText("Allow").performClick() })
    assertEquals(listOf(false), answers { onNodeWithText("Deny").performClick() })
    for (pressed in listOf(Key.Enter, Key.Escape)) {
      val answer = answers { onNode(isFocused()).performKeyInput { pressKey(pressed) } }
      assertEquals(listOf(false), answer, "$pressed")
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * A key pressed right after the question came up must reach it: it has the focus one frame later.
   */
  @Test
  fun theFirstKeyReachesTheQuestion() {
    val answers = mutableListOf<Boolean>()
    var asked by mutableStateOf(false)
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          if (asked) ReverseForwardingDialog("build-server", 3000) { answers += it }
        }
      },
    ) {
      mainClock.autoAdvance = false
      asked = true
      mainClock.advanceTimeByFrame()
      onNode(isFocused()).performKeyInput { pressKey(Key.Enter) }
      assertEquals(listOf(false), answers)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * The reasons stay until the user closes them; many ports make one dialog.
   */
  @Test
  fun refusedPortsStayUntilClosed() {
    var closed = 0
    val refused = (3000..3006).map { RefusedPort(it, RefusedPort.Reason.DENIED_BEFORE) }
    showUi(
      800,
      600,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          RefusedPortsDialog(refused) { closed++ }
        }
      },
    ) {
      waitForIdle()
      onNodeWithText("Port 3000 of this device isn't forwarded", substring = true).assertExists()
      onNodeWithText("And 2 more.", substring = true).assertExists()
      mainClock.advanceTimeBy(60_000)
      assertEquals(0, closed)
      onNodeWithText("OK").performClick()
      waitForIdle()
      assertEquals(1, closed)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/607
   *
   * The popup with the Ports tab is a window over the question: it closes when one shows.
   */
  @Test
  fun aQuestionClosesThePopup() {
    FakeBackend().use { fakeBackend ->
      val session = fakeBackend.session("/work/alpha")
      var popupClosed = 0
      showUi(
        800,
        600,
        {
          CompositionLocalProvider(LocalClientFonts provides testFonts) {
            ReverseForwardingQuestions(session, "build-server") { popupClosed++ }
          }
        },
      ) {
        waitForIdle()
        assertEquals(0, popupClosed)
        fakeBackend.backend { protocol ->
          protocol.portForwardingModel.askReverseForwardingConfirmation.start(
            protocol.lifetime,
            3000,
          )
        }
        fakeBackend.settle()
        waitForIdle()
        assertEquals(1, popupClosed)
        onNodeWithText("Deny").performClick()
        waitForIdle()
        onNodeWithText("Deny").assertDoesNotExist()
      }
    }
  }
}
