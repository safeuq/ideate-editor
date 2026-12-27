package io.github.safeuq.ideate.client.testing

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

class TemporaryFolderTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/960
   *
   * What a test leaves behind is in the module's build folder, which the next run empties (the root
   * build.gradle.kts).
   */
  @Test
  fun isInTheBuildFolder() {
    val folder = Files.createTempDirectory("ideate").toFile()
    val build = File("build").canonicalFile
    assertTrue(folder.canonicalFile.startsWith(build), "$folder isn't in $build")
  }
}
