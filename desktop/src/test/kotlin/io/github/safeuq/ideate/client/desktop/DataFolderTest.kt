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
}
