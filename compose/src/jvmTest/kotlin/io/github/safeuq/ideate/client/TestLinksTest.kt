package io.github.safeuq.ideate.client

import java.io.File
import kotlin.test.Test
import kotlin.test.fail

/**
 * Bug: https://github.com/safeuq/ideate-editor/issues/365
 *
 * Every test names the bug it guards: each `@Test` (or its class) carries a KDoc with a `Bug:
 * https://github.com/safeuq/ideate-editor/issues/N` line, per the link rule in
 * docs/plans/regression-tests.md. Files not linked yet are listed in
 * compose/src/jvmTest/resources/tests-without-links.txt and shrink as they are done.
 */
class TestLinksTest {

  @Test
  fun everyTestNamesItsBug() {
    val repoRoot = repoRoot()
    val bugLine = Regex("""Bug: https://github\.com/safeuq/ideate-editor/issues/\d+""")
    val sources =
      listOf(
          "compose/src/jvmTest",
          "desktop/src/test",
          "android/src/test",
          "android/src/androidTest",
        )
        .map(repoRoot::resolve)
        .filter { it.isDirectory }
    val testFiles =
      sources
        .flatMap { source ->
          source.walkTopDown().filter { it.isFile && it.name.endsWith("Test.kt") }.toList()
        }
        .sorted()
    val listed =
      repoRoot
        .resolve("compose/src/jvmTest/resources/tests-without-links.txt")
        .readLines()
        .map(String::trim)
        .filter(String::isNotEmpty)
    val problems = mutableListOf<String>()
    for (entry in listed) {
      val file = repoRoot.resolve(entry)
      when {
        !file.isFile -> problems += "$entry is listed but no longer exists"
        unlinkedTests(file, bugLine).isEmpty() ->
          problems += "$entry now passes; remove it from the list"
      }
    }
    for (file in testFiles) {
      val relative = file.toRelativeString(repoRoot)
      if (relative in listed) continue
      val unlinked = unlinkedTests(file, bugLine)
      if (unlinked.isNotEmpty()) problems += "$relative: ${unlinked.joinToString()}"
    }
    if (problems.isNotEmpty()) {
      fail(
        "Tests without a bug link (the link rule in docs/plans/regression-tests.md):\n" +
          problems.joinToString("\n"),
      )
    }
  }

  /**
   * The repo root: the first folder above the working directory that holds `settings.gradle.kts`.
   */
  private fun repoRoot(): File {
    val start = File(System.getProperty("user.dir"))
    var folder: File? = start
    while (folder != null && !File(folder, "settings.gradle.kts").isFile) {
      folder = folder.parentFile
    }
    return folder ?: fail("No settings.gradle.kts above ${start.absolutePath}: repo root not found")
  }

  /**
   * The names of the `@Test` functions in [file] whose own KDoc and enclosing class's KDoc both
   * lack a bug link. Plain text scan: the KDoc sits above the function with only annotations
   * between, or above the class declaration.
   */
  private fun unlinkedTests(file: File, bugLine: Regex): List<String> {
    val lines = file.readLines()
    val names = mutableListOf<String>()
    for (index in lines.indices) {
      if (!lines[index].trim().startsWith("@Test")) continue
      // A @Test with no readable name is reported by its line, never skipped.
      val name = testName(lines, index) ?: "@Test at line ${index + 1}"
      val own = kdocAbove(lines, index)
      val enclosing = classKdocAbove(lines, index)
      if (
        own?.let(bugLine::containsMatchIn) != true &&
          enclosing?.let(bugLine::containsMatchIn) != true
      ) {
        names += name
      }
    }
    return names
  }

  /** The KDoc block ending on the line above [index] (annotations in between allowed), or null. */
  private fun kdocAbove(lines: List<String>, index: Int): String? {
    var line = index - 1
    while (line >= 0 && lines[line].trim().startsWith("@")) line--
    if (line < 0 || !lines[line].trimEnd().endsWith("*/")) return null
    val block = mutableListOf<String>()
    while (line >= 0) {
      block += lines[line].trim()
      if (lines[line].contains("/**")) break
      line--
    }
    return block.joinToString("\n")
  }

  /**
   * The KDoc above the file's top-level `class` declaration, or null. Only a column-0 declaration
   * counts: a test file's helper classes sit indented inside it, above some of the tests.
   */
  private fun classKdocAbove(lines: List<String>, index: Int): String? {
    for (line in index - 1 downTo 0) {
      val raw = lines[line]
      if (
        raw.startsWith("class ") ||
          raw.startsWith("internal class ") ||
          raw.startsWith("private class ")
      ) {
        return kdocAbove(lines, line)
      }
    }
    return null
  }

  /** The name of the function of the `@Test` at [index] (same line or below), or null. */
  private fun testName(lines: List<String>, index: Int): String? {
    var line = index
    while (line < lines.size) {
      val trimmed = lines[line].trim()
      val marker = trimmed.indexOf("fun ")
      if (marker >= 0) {
        val name = trimmed.substring(marker + 4).substringBefore("(").trim()
        return name.takeIf(String::isNotEmpty)
      }
      if (line > index && (trimmed.isEmpty() || !trimmed.startsWith("@"))) return null
      line++
    }
    return null
  }
}
