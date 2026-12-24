package io.github.safeuq.ideate.client.desktop

import io.github.safeuq.ideate.client.dataFolder
import io.github.safeuq.ideate.client.jetBrainsWorkspace
import io.github.safeuq.ideate.client.session.SplitTree
import io.github.safeuq.ideate.client.session.WorkspaceTab
import io.github.safeuq.ideate.client.session.WorkspaceWindow
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir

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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/289
   *
   * A run given `-Dideate.jetbrains.config` saves its tabs and layout there and writes nothing into
   * the user's IntelliJ settings folder, though that folder has JetBrains Client's projects.
   */
  @Test
  fun aGivenJetBrainsConfigFolderIsTheOnlyOneWritten(@TempDir temp: File) {
    val home = temp.resolve("home")
    val product = home.resolve("Library/Application Support/JetBrains/IntelliJIdea2026.3")
    product.resolve("projects").mkdirs()
    val scratch = temp.resolve("scratch")

    val window = WorkspaceWindow(listOf(WorkspaceTab("/project/Main.java", current = true)))
    jetBrainsWorkspace(temp.resolve("data"), override = scratch.path, home = home.path)
      .save("project-id", SplitTree.Part(window))

    assertTrue(scratch.resolve("workspace").listFiles().orEmpty().isNotEmpty())
    assertEquals(listOf("projects"), product.list().orEmpty().toList())
    assertEquals(emptyList(), product.resolve("projects").list().orEmpty().toList())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/498
   *
   * Every task that starts the app (`run`, `hotRun`, `hotRunAgent`, …) gets the scratch data
   * folder, as the tests do; `:desktop:run -PideateData=…` once ignored it and wrote into
   * ~/.ideate.
   */
  @Test
  fun everyRunTaskGetsTheScratchDataFolder() {
    val folders =
      System.getProperty("ideate.test.runTaskDataFolders").split(",").associate {
        it.substringBefore("=") to it.substringAfter("=")
      }
    assertTrue(folders.keys.containsAll(listOf("run", "hotRun", "hotRunAgent")), "$folders")
    folders.forEach { (task, folder) ->
      assertEquals(System.getProperty("ideate.data"), folder, "data folder of $task")
    }
  }
}
