package io.github.safeuq.ideate.client.session.terminal

import io.github.safeuq.ideate.client.session.loopbackServerBuilder
import io.grpc.InsecureChannelCredentials
import io.grpc.InsecureServerCredentials
import io.grpc.okhttp.OkHttpChannelBuilder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/**
 * New Predefined Session ▾'s shells, found as JetBrains Client's `TerminalShellsDetectionUtil`
 * finds them on a POSIX backend: through IJent's stat of 16 paths.
 *
 * Bug: https://github.com/safeuq/ideate-editor/issues/492
 */
class TerminalShellsDetectionTest {
  private val ijent = FakeIjentMachine()
  private val server =
    loopbackServerBuilder(InsecureServerCredentials.create()).addService(ijent).build().start()
  private val channel =
    OkHttpChannelBuilder.forAddress("127.0.0.1", server.port, InsecureChannelCredentials.create())
      .build()
  private val machine = IjentMachine(channel, "darwin")

  @AfterTest
  fun stop() {
    channel.shutdownNow()
    server.shutdownNow()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * The shells come folder first (`/bin`, `/usr/bin`, `/usr/local/bin`, `/opt/homebrew/bin`), then
   * by name (bash, zsh, fish, pwsh), each with the options its start would add. `/bin/sh` is no
   * candidate, and a folder at a candidate path is no shell.
   */
  @Test
  fun theShellsAreFoundInJetBrainsClientsOrder() {
    ijent.regularFiles += listOf("/opt/homebrew/bin/bash", "/usr/local/bin/fish", "/usr/bin/pwsh")
    ijent.directories += "/usr/bin/zsh"

    val shells = runBlocking { TerminalShellsDetectionUtil.detectUnixShells(machine) }

    val login = listOf("--login", "-i")
    assertEquals(
      listOf(
        DetectedShellInfo("bash", "/bin/bash", login),
        DetectedShellInfo("zsh", "/bin/zsh", login),
        DetectedShellInfo("pwsh", "/usr/bin/pwsh", emptyList()),
        DetectedShellInfo("fish", "/usr/local/bin/fish", login),
        DetectedShellInfo("bash", "/opt/homebrew/bin/bash", login),
      ),
      shells,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/492
   *
   * A name found once is its row's text; a name found twice shows each path, grouped where the name
   * was first found. Each row starts its path with its options.
   */
  @Test
  fun aNameFoundTwiceShowsItsPaths() {
    val login = listOf("--login", "-i")
    val actions =
      createOpenShellActions(
        listOf(
          DetectedShellInfo("bash", "/bin/bash", login),
          DetectedShellInfo("zsh", "/bin/zsh", login),
          DetectedShellInfo("bash", "/opt/homebrew/bin/bash", login),
        ),
      )

    assertEquals(
      listOf(
        OpenShellAction("bash (/bin/bash)", listOf("/bin/bash") + login),
        OpenShellAction("bash (/opt/homebrew/bin/bash)", listOf("/opt/homebrew/bin/bash") + login),
        OpenShellAction("zsh", listOf("/bin/zsh") + login),
      ),
      actions,
    )
  }
}
