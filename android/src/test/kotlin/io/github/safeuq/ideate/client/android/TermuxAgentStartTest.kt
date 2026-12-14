package io.github.safeuq.ideate.client.android

import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.util.Collections
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/95
 *
 * With no ssh-agent bridge in Termux, Ideate runs `intellij-backend ssh-agent start` once, and not
 * again in this process after it failed.
 */
@RunWith(RobolectricTestRunner::class)
class TermuxAgentStartTest {
  private val application = ApplicationProvider.getApplicationContext<Application>()

  /** Termux's RUN_COMMAND service: answers each command at once and records it. */
  private inner class FakeTermux(private val agentStartExitCode: Int) :
    ContextWrapper(application) {
    val commands: MutableList<String> = Collections.synchronizedList(mutableListOf())

    override fun startService(service: Intent): ComponentName? {
      val path = service.getStringExtra("com.termux.RUN_COMMAND_PATH").orEmpty()
      val arguments = service.getStringArrayExtra("com.termux.RUN_COMMAND_ARGUMENTS").orEmpty()
      val command =
        if (arguments.getOrNull(1) == "cat -- \"\$1\"") "cat ${arguments.last()}"
        else "${path.substringAfterLast('/')} ${arguments.joinToString(" ")}"
      commands += command
      // No ~/.ssh/agent-bridge: the bridge isn't running.
      val exitCode = if (command.startsWith("cat ")) 1 else agentStartExitCode
      @Suppress("DEPRECATION")
      val resultIntent =
        service.getParcelableExtra<PendingIntent>("com.termux.RUN_COMMAND_PENDING_INTENT")!!
      resultIntent.send(
        application,
        0,
        Intent().putExtra("result", Bundle().apply { putInt("exitCode", exitCode) }),
      )
      return ComponentName(AndroidTermux.PACKAGE, "com.termux.app.RunCommandService")
    }
  }

  /** Runs [block] off the main thread (Termux answers there) while the main looper runs. */
  private fun <T> offMainThread(block: () -> T): T {
    var result: Result<T>? = null
    val worker = thread { result = runCatching(block) }
    while (worker.isAlive) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(5)
    }
    return result!!.getOrThrow()
  }

  private fun openSshFiles(termux: FakeTermux): AndroidOpenSshFiles {
    shadowOf(application).grantPermissions(AndroidTermux.PERMISSION)
    return AndroidOpenSshFiles(AndroidTermux(termux) {})
  }

  private val bridgeFile = "cat /data/data/com.termux/files/home/.ssh/agent-bridge"

  @Test
  fun noBridgeStartsTheAgentAndLooksAgain() {
    val termux = FakeTermux(agentStartExitCode = 0)
    assertNull(offMainThread { openSshFiles(termux).agent() })
    assertEquals(
      listOf(bridgeFile, "intellij-backend ssh-agent start", bridgeFile),
      termux.commands,
    )
  }

  @Test
  fun aFailedStartIsNotTriedAgain() {
    val termux = FakeTermux(agentStartExitCode = 1)
    val files = openSshFiles(termux)
    assertNull(offMainThread { files.agent() })
    assertNull(offMainThread { files.agent() })
    assertEquals(
      listOf(bridgeFile, "intellij-backend ssh-agent start", bridgeFile),
      termux.commands,
    )
  }
}
