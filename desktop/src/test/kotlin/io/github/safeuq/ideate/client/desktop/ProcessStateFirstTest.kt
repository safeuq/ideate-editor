package io.github.safeuq.ideate.client.desktop

import androidx.compose.runtime.snapshots.Snapshot
import io.github.safeuq.ideate.client.ui.keymap.KeymapDispatcher
import io.github.safeuq.ideate.client.ui.keymap.KeymapManager
import io.github.safeuq.ideate.client.ui.theme.LafManager
import java.io.File
import java.net.URLClassLoader
import java.util.function.Function
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Row 142: the live tests' first composition reads LafManager, KeymapManager and KeymapDispatcher;
 * made after its snapshot was taken (by the session's thread), their state is unreadable there.
 * Each case runs in a fresh class loader, so the objects are new: the composition's snapshot is
 * taken, the objects are made outside it, and the composition reads them.
 */
class ProcessStateFirstTest {
  private fun inFreshLoader(madeFirst: Boolean): String {
    val classpath =
      System.getProperty("java.class.path")
        .split(File.pathSeparator)
        .map { File(it).toURI().toURL() }
        .toTypedArray()
    return URLClassLoader(classpath, ClassLoader.getPlatformClassLoader()).use { loader ->
      @Suppress("UNCHECKED_CAST")
      val case =
        loader.loadClass(LateObjectsInComposition::class.java.name).getConstructor().newInstance()
          as Function<Boolean, String>
      case.apply(madeFirst)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/307
   *
   * Objects made before the first composition read in it.
   */
  @Test
  fun objectsMadeBeforeTheFirstCompositionReadInIt() {
    assertEquals("read", inFreshLoader(madeFirst = true))
    // Without makeProcessStateFirst, the error the live test hit.
    assertEquals(
      "Reading a state that was created after the snapshot was taken or in a snapshot that has " +
        "not yet been applied",
      inFreshLoader(madeFirst = false),
    )
  }
}

/** Run in its own class loader by [ProcessStateFirstTest]. */
class LateObjectsInComposition : Function<Boolean, String> {
  private fun readAll() {
    LafManager.currentTheme
    KeymapManager.activeKeymap
    KeymapDispatcher.waitingText
  }

  override fun apply(madeFirst: Boolean): String {
    if (madeFirst) makeProcessStateFirst()
    val composition = Snapshot.takeMutableSnapshot()
    try {
      // The session's thread touching them while the composition runs.
      Snapshot.global { readAll() }
      return composition.enter { runCatching { readAll() }.exceptionOrNull()?.message ?: "read" }
    } finally {
      composition.dispose()
    }
  }
}
