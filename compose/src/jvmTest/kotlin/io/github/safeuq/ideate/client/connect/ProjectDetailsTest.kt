package io.github.safeuq.ideate.client.connect

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a project's own files say about it, on real folders. */
class ProjectDetailsTest {
  // Not in the build folder: that is in Ideate's own repository, whose branch would be found.
  private val work = Files.createTempDirectory(Path.of("/tmp"), "projects").toFile()

  @AfterTest
  fun removeFolders() {
    work.deleteRecursively()
  }

  private fun file(path: String, text: String) =
    work.resolve(path).apply { parentFile.mkdirs() }.writeText(text)

  private fun details(project: String) =
    checkNotNull(readProjectDetails(work.resolve(project).apply { mkdirs() }.path))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * The branch is the one IntelliJ shows: from the nearest repository at or above the project, in a
   * worktree from the folder its `.git` file names, and none for a commit or a reftable stub.
   */
  @Test
  fun theBranchComesFromHead() {
    file("payment/.git/HEAD", "ref: refs/heads/feature/payouts\n")
    assertEquals("feature/payouts", details("payment").branch)
    assertEquals("feature/payouts", details("payment/modules/api").branch)

    file("payment/.git/worktrees/fix/HEAD", "ref: refs/heads/fix\n")
    file("absolute/.git", "gitdir: ${work.path}/payment/.git/worktrees/fix\n")
    file("relative/.git", "gitdir: ../payment/.git/worktrees/fix\n")
    assertEquals("fix", details("absolute").branch)
    assertEquals("fix", details("relative").branch)

    file("commit/.git/HEAD", "9bba4a0c1d2e3f405162738495a6b7c8d9e0f112\n")
    file("reftable/.git/HEAD", "ref: refs/heads/.invalid\n")
    file("broken/.git", "nothing git knows")
    for (project in listOf("commit", "reftable", "broken", "no-repository")) assertEquals(
      null,
      details(project).branch,
      project,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/644
   *
   * A folder that no longer exists is gone.
   */
  @Test
  fun aMissingFolderIsGone() =
    assertEquals(ProjectDetails(isGone = true), readProjectDetails(work.resolve("moved").path))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * A folder that can't be read has no details, as after a "no" to macOS's question.
   */
  @Test
  fun aFolderThatCannotBeReadHasNoDetails() {
    val project = work.resolve("private").apply { mkdirs() }
    check(project.setReadable(false)) { "The test can't take the folder's read permission" }
    try {
      assertEquals(null, readProjectDetails(project.path))
    } finally {
      project.setReadable(true)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * `.idea/.name` names the project; without it, or with an empty one, the folder does.
   */
  @Test
  fun theNameComesFromTheIdeaFolder() {
    file("one/.idea/.name", "Payments\n")
    file("two/.idea/.name", "")
    assertEquals(
      listOf("Payments", null, null),
      listOf("one", "two", "three").map { details(it).name },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * A dark theme tries the dark files first, then the plain ones; a light one only the plain ones.
   */
  @Test
  fun iconsInIntelliJsOrder() {
    file("icons/.idea/icon.svg", "<svg id='plain'/>")
    file("icons/.idea/icon_dark.svg", "<svg id='dark'/>")
    work.resolve("icons/.idea/icon.png").writeBytes(png(32))
    val found = details("icons")
    assertEquals(3, found.darkIcons.size)
    assertEquals(found.darkIcons.drop(1), found.lightIcons)
    assertTrue(found.lightIcons.last().startsWith("image/"), "$found")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * Files that could cost much are left out: a large one, a small PNG of a huge picture, one that
   * isn't a PNG, and a folder in place of the file.
   */
  @Test
  fun iconsThatAreTooMuchAreLeftOut() {
    file("large/.idea/icon.svg", "<svg>" + " ".repeat(300 * 1024) + "</svg>")
    work.resolve("huge/.idea").mkdirs()
    work.resolve("huge/.idea/icon.png").writeBytes(png(1100))
    file("text/.idea/icon.png", "not a picture, only some text")
    work.resolve("folder/.idea/icon.svg").mkdirs()
    for (project in listOf("large", "huge", "text", "folder")) assertEquals(
      emptyList(),
      details(project).darkIcons,
      project,
    )
  }

  private fun png(side: Int): ByteArray =
    ByteArrayOutputStream()
      .also { ImageIO.write(BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB), "png", it) }
      .toByteArray()
}
