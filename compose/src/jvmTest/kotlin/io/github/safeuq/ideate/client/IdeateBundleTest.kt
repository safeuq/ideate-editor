package io.github.safeuq.ideate.client

import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class IdeateBundleTest {
  private val root = File(System.getProperty("user.dir")).parentFile

  /** Every `IdeateBundle.message("…")` key in the client's sources. */
  private fun keysInCode(): Set<String> {
    val call = Regex("""IdeateBundle\.message\(\s*"([^"]+)"""")
    return listOf("compose/src/commonMain", "desktop/src/main", "android/src/main")
      .map { File(root, it) }
      .filter { it.isDirectory }
      .flatMap { folder -> folder.walk().filter { it.extension == "kt" }.toList() }
      .flatMap { file -> call.findAll(file.readText()).map { it.groupValues[1] }.toList() }
      .toSet()
  }

  private fun keysInBundle(): Set<String> =
    File(root, "compose/src/commonMain/resources/messages/IdeateBundle.properties").reader().use {
      reader ->
      Properties().apply { load(reader) }.stringPropertyNames()
    }

  @Test
  fun everyKeyInCodeIsInTheBundleAndNoneIsUnused() {
    val inCode = keysInCode()
    val inBundle = keysInBundle()
    assertTrue(inCode.isNotEmpty(), "no IdeateBundle.message calls found under $root")
    assertEquals(emptySet(), inCode - inBundle, "keys used in code but missing from the bundle")
    assertEquals(emptySet(), inBundle - inCode, "keys in the bundle that no code uses")
  }

  @Test
  fun fillsMessageFormatParameters() {
    assertEquals("Project closed: beta", IdeateBundle.message("project.closed.title", "beta"))
    assertEquals(
      "Couldn't connect: timeout",
      IdeateBundle.message("connect.failed", "timeout"),
    )
  }

  @Test
  fun missingKeyThrowsNamingTheKey() {
    val failure = assertFailsWith<IllegalArgumentException> { IdeateBundle.message("no.such.key") }
    assertTrue("no.such.key" in failure.message.orEmpty())
  }
}
