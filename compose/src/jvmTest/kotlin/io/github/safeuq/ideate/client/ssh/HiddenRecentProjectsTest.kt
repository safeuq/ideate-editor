package io.github.safeuq.ideate.client.ssh

import io.github.safeuq.ideate.client.testing.MemoryText
import kotlin.test.Test
import kotlin.test.assertEquals

class HiddenRecentProjectsTest {

  private fun project(path: String, lastOpened: Long) =
    RecentProject(path, "/Applications/IntelliJ IDEA.app/Contents", lastOpened, running = false)

  private val old = project("/Users/me/RESTest", 1_000)
  private val other = project("/Users/me/xtool", 2_000)

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/151
   *
   * Hide filters the row.
   */
  @Test
  fun hideFiltersTheRow() {
    val hidden = HiddenRecentProjects(MemoryText())
    hidden.hide("local", old.projectPath, 5_000)
    assertEquals(listOf(other), hidden.visible("local", listOf(old, other)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/151
   *
   * Newer use shows it again and clears the entry.
   */
  @Test
  fun newerUseShowsItAgainAndClearsTheEntry() {
    val storage = MemoryText()
    val hidden = HiddenRecentProjects(storage)
    hidden.hide("local", old.projectPath, 5_000)
    val usedAgain = project(old.projectPath, 6_000)
    assertEquals(listOf(usedAgain), hidden.visible("local", listOf(usedAgain)))
    assertEquals("[]", storage.text)
    // An older date after that no longer hides it either: the entry is gone.
    assertEquals(listOf(old), hidden.visible("local", listOf(old)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/151
   *
   * Other hosts unaffected.
   */
  @Test
  fun otherHostsUnaffected() {
    val hidden = HiddenRecentProjects(MemoryText())
    hidden.hide("local", old.projectPath, 5_000)
    assertEquals(listOf(old), hidden.visible("586e63d9", listOf(old)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/151
   *
   * Empty or blank storage reads as empty.
   */
  @Test
  fun emptyOrBlankStorageReadsAsEmpty() {
    assertEquals(listOf(old), HiddenRecentProjects(MemoryText(null)).visible("local", listOf(old)))
    assertEquals(listOf(old), HiddenRecentProjects(MemoryText("  ")).visible("local", listOf(old)))
  }
}
