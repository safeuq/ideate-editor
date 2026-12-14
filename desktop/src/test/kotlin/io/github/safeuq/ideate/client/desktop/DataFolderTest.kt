package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.dataFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class DataFolderTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/288
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/220
   *
   * A run given `-Dideate.data` keeps its data there, not in the user's ~/.ideate.
   */
  @Test
  fun aGivenDataFolderIsUsed() {
    assertEquals(File("/scratch/data"), dataFolder(override = "/scratch/data", home = "/home/me"))
    assertEquals(File("/home/me/.ideate"), dataFolder(override = null, home = "/home/me"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/288
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/220
   *
   * Agent and test runs default to folders under build/ (the build script's useScratchFolders), not
   * the user's ~/.ideate and JetBrains config.
   */
  @Test
  fun agentAndTestRunsDefaultToBuildFolders() {
    // A run given -PideateData/-PjetbrainsConfig has other folders; the default is what's checked.
    if (System.getProperty("ideate.test.folderOverride") == "true") return
    assertEquals(File("build/agent-data").absolutePath, System.getProperty("ideate.data"))
    assertEquals(
      File("build/agent-jetbrains-config").absolutePath,
      System.getProperty("ideate.jetbrains.config"),
    )
  }
}
