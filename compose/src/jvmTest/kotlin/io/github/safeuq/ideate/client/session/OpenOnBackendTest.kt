package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ssh.ExecResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OpenOnBackendTest {
  private val commands = mutableListOf<List<String>>()

  private fun statusOf(pid: Long) =
    ExecResult(0, "log\nSTATUS:\n{\"appPid\": $pid, \"projects\": []}\n", "")

  private fun open(
    path: String,
    isMac: Boolean,
    executable: String,
    status: ExecResult = statusOf(7),
    exitCode: Int = 0,
  ) =
    openOnBackend(path, 8, 7, isMac, { it != "/work/gone" }) { command ->
      commands += command
      when (command.getOrNull(1)) {
        "status" -> status
        "run" -> ExecResult(exitCode, "", "")
        else -> ExecResult(0, "$executable\n", "")
      }
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/490
   *
   * The launcher of the IDE that IJent runs from gets the path as one argument, once `status` named
   * the backend Ideate is connected to.
   */
  @Test
  fun theRunningBackendsLauncherOpensTheProject() {
    val mac = "/Applications/IntelliJ IDEA.app/Contents"
    open("/work/a b\"; \$HOME", isMac = true, "$mac/lib/ijent/ijent-aarch64-apple-darwin-release")
    val launcher = "$mac/bin/remote-dev-server.sh"
    assertEquals(
      listOf(
        listOf("/bin/ps", "-o", "comm=", "-p", "8"),
        listOf(launcher, "status", "/work/a b\"; \$HOME"),
        listOf(launcher, "run", "/work/a b\"; \$HOME"),
      ),
      commands,
    )
    commands.clear()
    open("/work/beta", isMac = false, "/opt/idea/lib/ijent/ijent-x86_64-unknown-linux-musl-release")
    assertEquals(listOf("readlink", "/proc/8/exe"), commands.first())
    assertEquals(listOf("/opt/idea/bin/remote-dev-server.sh", "run", "/work/beta"), commands.last())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/511
   *
   * Nothing is launched for a missing folder, an IJent elsewhere, or a `status` that doesn't name
   * the connected backend: another one, no pid, no output, or a launcher that can't start.
   */
  @Test
  fun anythingUnexpectedLaunchesNothing() {
    val ijent = "/opt/idea/lib/ijent/ijent"
    assertFailsWith<IllegalStateException> { open("/work/gone", false, ijent) }
    assertFailsWith<IllegalStateException> { open("/work/beta", false, "/tmp/ijent") }
    for (status in
      listOf(
        statusOf(9),
        ExecResult(0, "STATUS:\n{\"projects\": []}\n", ""),
        ExecResult(0, "", ""),
        ExecResult(127, "remote-dev-server.sh: not found\n", ""),
      )) assertFailsWith<RuntimeException> { open("/work/beta", false, ijent, status) }
    assertEquals(emptyList(), commands.filter { it.getOrNull(1) == "run" })
    assertFailsWith<IllegalStateException> { open("/work/beta", false, ijent, exitCode = 1) }
  }
}
