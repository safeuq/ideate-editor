package io.github.safeuq.ideate.client.android

import android.content.Intent
import io.github.safeuq.ideate.client.connect.ConnectController
import io.github.safeuq.ideate.client.connect.ConnectionHistory
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import java.nio.file.Files
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LaunchLinkRestoreTest {
  /** Counts reads; the saved session is unreadable, so a restore reads it and stops there. */
  private class SavedSessionText : StoredText {
    var reads = 0

    override fun read(): String {
      reads++
      return "not a saved session"
    }

    override fun write(text: String) = Unit
  }

  private class MemoryText(private var text: String? = null) : StoredText {
    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  private fun controller(savedSession: StoredText) =
    ConnectController(
      ConnectionHistory(MemoryText()),
      MemoryText(),
      MemoryText(),
      OpenEditors(
        MemoryText(),
        JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
      ),
      termux = null,
      savedSession = savedSession,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/94
   *
   * A launch with a join link (`--es joinLink`) connects to that link and doesn't put the saved
   * screen of an earlier connection over it; a plain launch still restores.
   */
  @Test
  fun aLaunchLinkSkipsTheSavedScreen() {
    val withLink = SavedSessionText()
    restoresSavedScreen(
      Intent().putExtra("joinLink", "tcp://127.0.0.1:1#jt=t&fp=AB"),
      controller(withLink),
    )
    assertEquals(0, withLink.reads, "the saved session was read for a launch with a link")
    val plain = SavedSessionText()
    restoresSavedScreen(Intent(), controller(plain))
    assertEquals(1, plain.reads, "a plain launch did not look for a saved session")
  }
}
