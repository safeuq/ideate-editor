package io.github.safeuq.ideate.client.session.terminal

import java.util.HexFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * OSC 1341 parsing, as JetBrains Client's `TerminalShellIntegrationController` does it.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class TerminalShellIntegrationControllerTest {
  private val logLines = mutableListOf<String>()
  private val folders = mutableListOf<String>()
  private val controller = TerminalShellIntegrationController { line ->
    logLines += line
  }
    .also { controller ->
      addWorkingDirectoryListener(controller) { folders += it }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * `initialized` and `command_finished` give the folder, hex-decoded as UTF-8; a
   * `command_finished` with no `command_started` before it is dropped, as in JetBrains Client.
   */
  @Test
  fun theFolderComesFromInitializedAndCommandFinished() {
    controller.processCustomCommand(
      listOf("initialized", "current_directory=${hex("/Users/me/проект")}", "history_path="),
    )
    controller.processCustomCommand(
      listOf("command_finished", "exit_code=0", "current_directory=${hex("/ignored")}"),
    )
    controller.processCustomCommand(listOf("command_started", "command=${hex("cd /tmp")}"))
    controller.processCustomCommand(
      listOf("command_finished", "exit_code=0", "current_directory=${hex("/tmp")}"),
    )

    assertEquals(listOf("/Users/me/проект", "/tmp"), folders)
    assertTrue(controller.isShellIntegrationEnabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * An unknown event and a broken one are logged, not thrown into JediTerm's emulator thread.
   */
  @Test
  fun unknownAndBrokenEventsAreLogged() {
    controller.processCustomCommand(listOf("something_new"))
    controller.processCustomCommand(listOf("command_started", "command=zz"))

    assertEquals(2, logLines.size, "$logLines")
    assertTrue(logLines[0].contains("unknown shell integration event"), logLines[0])
    assertTrue(folders.isEmpty())
  }

  private fun hex(text: String) = HexFormat.of().formatHex(text.toByteArray())
}
