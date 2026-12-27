package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.DownloadFolders
import io.github.safeuq.ideate.client.session.DownloadTarget
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where downloads go, and what says that one didn't arrive (issue 869). */
@OptIn(ExperimentalTestApi::class)
class DownloadFolderChooserTest {
  // Not in the system's temporary folder: the tree lists every folder on the way, and that one can
  // hold a hundred thousand.
  private val scratch =
    Files.createTempDirectory(Files.createDirectories(Path.of("build/tmp")), "chooser-test")
      .toRealPath()
      .toFile()

  private class InMemory(var text: String?) : StoredText {
    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  @AfterTest
  fun reset() {
    DownloadFolders.storage = null
    DownloadFolders.missed.value = null
    // Plain folders only, no links.
    scratch.deleteRecursively()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * The tree starts at the folder chosen last, also when many folders come before it; OK keeps it
   * for the next time. A folder that is gone by then is refused with a message.
   */
  @Test
  fun startsAtTheLastFolder() {
    repeat(80) { scratch.resolve("folder-%02d".format(it)).mkdir() }
    val last = scratch.resolve("folder-79")
    val storage = InMemory(last.path)
    DownloadFolders.storage = storage
    val chosen = mutableListOf<DownloadTarget>()
    showUi(
      1000,
      700,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          DownloadFolderChooser(chosen::add) {}
        }
      },
    ) {
      waitUntil(timeoutMillis = 5_000) {
        runCatching { onNodeWithText("folder-79").assertIsDisplayed() }.isSuccess
      }
      last.delete()
      onNodeWithText("OK").performClick()
      waitForIdle()
      onNodeWithText("Files can't be saved in ${last.path}").assertExists()
      assertEquals(emptyList(), chosen)
      last.mkdir()
      // The message's own button.
      onAllNodesWithText("OK").onLast().performClick()
      waitForIdle()
      onNodeWithText("OK").performClick()
      waitForIdle()
      val file = scratch.resolve("a.txt").apply { writeText("a") }
      chosen.single().save("a.txt", file)
      assertEquals("a", last.resolve("a.txt").readText())
      assertEquals(last.path, storage.text)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/869
   *
   * The session that was fetching has ended: the one that takes its place says what is missing,
   * once it is loaded.
   */
  @Test
  fun theNextSessionSaysWhatIsMissing() {
    FakeBackend().use { fakeBackend ->
      val session = fakeBackend.session("/work/alpha")
      DownloadFolders.missed.value = "Not downloaded: <a>.txt"
      var loaded by mutableStateOf(false)
      showUi(1000, 700, { MissedDownloads(session, loaded) }) {
        waitForIdle()
        assertEquals(0, session.balloons.balloons.value.size)
        loaded = true
        waitForIdle()
        val balloon = session.balloons.balloons.value.single().balloon
        assertEquals("Not downloaded: &lt;a>.txt", balloon.content)
        assertEquals(null, balloon.fadeoutMillis)
        assertEquals(null, DownloadFolders.missed.value)
      }
    }
  }
}
