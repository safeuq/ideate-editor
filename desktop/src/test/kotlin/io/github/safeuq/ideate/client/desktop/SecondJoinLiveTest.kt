package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.connect.ConnectController
import io.github.safeuq.ideate.client.connect.ConnectionHistory
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import java.nio.file.Files
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import org.junit.jupiter.api.Assumptions.assumeTrue

/** A join link sent again, against a live backend. Skipped unless `DRIVER_LINK` is set. */
class SecondJoinLiveTest {
  private class Text : StoredText {
    private var text: String? = null

    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/487
   *
   * The open session's own link, already used, is declined; the open session stays connected. The
   * backend ended its wire, noticed 3 to 4 s later.
   */
  @Test
  fun theOpenSessionStaysWhenItsLinkIsSentAgain() {
    val link = System.getenv("DRIVER_LINK")
    assumeTrue(link != null, "DRIVER_LINK is not set")
    val folder = Files.createTempDirectory("ideate-second-join").toFile()
    val controller =
      ConnectController(
        history = ConnectionHistory(Text()),
        lastLink = Text(),
        lastFile = Text(),
        openEditors = OpenEditors(Text(), JetBrainsWorkspace(emptyList(), folder)),
        termux = null,
      )
    fun <T> onUi(action: () -> T): T {
      var result: Result<T>? = null
      SwingUtilities.invokeAndWait { result = runCatching(action) }
      return requireNotNull(result).getOrThrow()
    }
    fun waitFor(what: String, condition: () -> Boolean) {
      val deadline = System.nanoTime() + 30_000_000_000L
      while (!onUi(condition)) {
        check(System.nanoTime() < deadline) { "Not within 30 s: $what" }
        Thread.sleep(100)
      }
    }
    try {
      onUi { controller.connectLink(requireNotNull(link), openFile = null) }
      waitFor("the first link is accepted") {
        controller.session?.state?.value?.project?.openProjects?.isNotEmpty() == true
      }
      val first = assertNotNull(onUi { controller.session })

      onUi { controller.connectLink(requireNotNull(link), openFile = null) }
      waitFor("the second link is declined") { controller.screenState().opening == null }
      Thread.sleep(8_000)

      assertSame(first, onUi { controller.session })
      assertNull(first.state.value.connectionState.connectionLost)
      assertNull(onUi { controller.reconnecting })
    } finally {
      onUi { controller.close() }
      folder.deleteRecursively()
    }
  }
}
