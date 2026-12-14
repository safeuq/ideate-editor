package io.github.safeuq.ideate.client.android

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import io.github.safeuq.ideate.client.connect.ConnectController
import io.github.safeuq.ideate.client.connect.ConnectionHistory
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForegroundTest {
  // Not compose's testing/MemoryText: Android unit tests can't see compose's jvmTest sources.
  private class MemoryText(private var text: String? = null) : StoredText {
    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/21
   *
   * A dropped connection is retried while either window is on screen, and not while both are
   * stopped (screen off).
   */
  @Test
  fun connectionIsRetriedOnlyWhileAWindowIsStarted() {
    val controller =
      ConnectController(
        ConnectionHistory(MemoryText()),
        MemoryText(),
        MemoryText(),
        OpenEditors(
          MemoryText(),
          JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
        ),
        termux = null,
      )
    IdeateProcess.controller = controller
    try {
      IdeateProcess.started(1) // connections window
      IdeateProcess.started(1) // editor window on top
      IdeateProcess.started(-1) // connections window covered
      assertTrue(controller.inForeground)
      IdeateProcess.started(-1) // screen off
      assertFalse(controller.inForeground)
      IdeateProcess.started(1)
      assertTrue(controller.inForeground)
      IdeateProcess.started(-1)
    } finally {
      IdeateProcess.controller = null
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/23
   *
   * No foreground service or connection notification: the app declares no service and doesn't ask
   * for FOREGROUND_SERVICE.
   */
  @Test
  fun noForegroundService() {
    val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    val info =
      context.packageManager.getPackageInfo(
        context.packageName,
        PackageManager.GET_SERVICES or PackageManager.GET_PERMISSIONS,
      )
    assertEquals(emptyList(), info.services.orEmpty().map { it.name })
    assertFalse(
      info.requestedPermissions.orEmpty().any {
        it.startsWith("android.permission.FOREGROUND_SERVICE")
      },
    )
  }
}
