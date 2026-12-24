package io.github.safeuq.ideate.client

import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class IdeateBundleTest {
  private val root = File(System.getProperty("user.dir")).parentFile

  private val call = Regex("IdeateBundle\\.message\\(\\s*\"([^\"]+)\"")

  /** `KeymapTree.textOf` makes these from an action's id. */
  private val actionText = Regex("""action\.\w+\.text""")

  /** A comment line: one starting with two slashes, a star, or slash-star. */
  private val commentLine = Regex("""^\s*(//|/?\*)""")

  private fun sourceFiles() =
    listOf("compose/src/commonMain", "desktop/src/main", "android/src/main")
      .map { File(root, it) }
      .filter { it.isDirectory }
      .flatMap { folder -> folder.walk().filter { it.extension == "kt" }.toList() }

  /** Every `IdeateBundle.message("…")` key in the client's code, comments left out. */
  private fun keysInCode(): Set<String> =
    sourceFiles()
      .flatMap { file ->
        val code = file.readLines().filterNot(commentLine::containsMatchIn).joinToString("\n")
        call.findAll(code).map { it.groupValues[1] }.toList()
      }
      .toSet()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/316
   *
   * Row 129: a comment says the English text; a bundle call there neither reads nor counts.
   */
  @Test
  fun noCommentHoldsABundleCall() {
    val inComments =
      sourceFiles().flatMap { file ->
        file.readLines().mapIndexedNotNull { index, line ->
          "${file.name}:${index + 1}"
            .takeIf { commentLine.containsMatchIn(line) && call.containsMatchIn(line) }
        }
      }
    assertEquals(emptyList(), inComments)
  }

  private fun keysInBundle(): Set<String> =
    File(root, "compose/src/commonMain/resources/messages/IdeateBundle.properties").reader().use {
      reader ->
      Properties().apply { load(reader) }.stringPropertyNames()
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/229
   *
   * Every key in code is in the bundle and none is unused.
   */
  @Test
  fun everyKeyInCodeIsInTheBundleAndNoneIsUnused() {
    val inCode = keysInCode()
    val inBundle = keysInBundle()
    assertTrue(inCode.isNotEmpty(), "no IdeateBundle.message calls found under $root")
    assertEquals(emptySet(), inCode - inBundle, "keys used in code but missing from the bundle")
    assertEquals(
      emptySet(),
      (inBundle - inCode).filterNotTo(HashSet(), actionText::matches),
      "keys in the bundle that no code uses",
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/229
   *
   * Fills message format parameters.
   */
  @Test
  fun fillsMessageFormatParameters() {
    assertEquals("Project closed: beta", IdeateBundle.message("project.closed.title", "beta"))
    assertEquals(
      "Couldn't connect: timeout",
      IdeateBundle.message("connect.failed", "timeout"),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/229
   *
   * Missing key throws naming the key.
   */
  @Test
  fun missingKeyThrowsNamingTheKey() {
    val failure = assertFailsWith<IllegalArgumentException> { IdeateBundle.message("no.such.key") }
    assertTrue("no.such.key" in failure.message.orEmpty())
  }
}
