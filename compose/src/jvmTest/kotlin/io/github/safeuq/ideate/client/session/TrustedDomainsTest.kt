package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class TrustedDomainsTest {
  private class MemoryText(var text: String? = null) : StoredText {
    override fun read() = text

    override fun write(text: String) {
      this.text = text
    }
  }

  @AfterTest
  fun forget() {
    TrustedDomains.storage = null
    TrustedDomains.loadState("[]")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * Only the exact host of a web address is trusted, whatever the port, the case or the scheme.
   */
  @Test
  fun onlyTheExactHostIsTrusted() {
    TrustedDomains.replace(listOf("Example.com", "bücher.example"))
    val trusted =
      listOf(
        "https://example.com/a",
        "http://EXAMPLE.com:8080",
        "https://xn--bcher-kva.example/",
      )
    val asked =
      listOf(
        "https://www.example.com/",
        "https://example.com.bad.example/",
        "https://example.com@bad.example/",
        "https://bad.example/example.com",
        "https://bad.example\\@example.com/",
        // A Cyrillic "а".
        "https://ex\u0430mple.com/",
        "ssh://example.com/",
        "file://example.com/a",
        "example.com",
        "",
      )
    assertEquals(trusted, (trusted + asked).filter(TrustedDomains::isTrusted))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * JetBrains Client's list is taken at the first start only; later starts use Ideate's own, even
   * an empty one, and a damaged one trusts nothing.
   */
  @Test
  fun theClientsListIsReadOnce() {
    val stored = MemoryText()
    TrustedDomains.storage = stored
    fun start(clientDomains: List<String>): List<String> {
      TrustedDomains.loadState(stored.read()) { clientDomains }
      return TrustedDomains.domains
    }
    assertEquals(listOf("a.example", "b.example"), start(listOf("B.example", "a.example")))
    assertEquals(listOf("a.example", "b.example"), start(listOf("c.example")))
    TrustedDomains.replace(emptyList())
    assertEquals(emptyList(), start(listOf("c.example")))
    stored.text = "[\"a.example\""
    assertEquals(emptyList(), start(listOf("c.example")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/504
   *
   * JetBrains Client's file is read from the newest product folder that has one; without one, or
   * with a damaged one, there are no domains.
   */
  @Test
  fun theClientsFileIsRead() {
    val folder = Files.createTempDirectory("ideate-jetbrains").toFile()
    val products = listOf(File(folder, "new"), File(folder, "old"))
    val workspace = JetBrainsWorkspace(products, File(folder, "own"))
    assertEquals(emptyList(), workspace.trustedDomains())
    val file = File(products[1], "options/trusted-domains.xml")
    file.parentFile.mkdirs()
    file.writeText(
      """<application><component name="trustedDomains"><option name="trustedDomains">
        <option value="www.jetbrains.com" /><option value="docs.example.org" />
        </option></component></application>""",
    )
    assertEquals(listOf("www.jetbrains.com", "docs.example.org"), workspace.trustedDomains())
    file.writeText("<application><component")
    assertEquals(emptyList(), workspace.trustedDomains())
    folder.deleteRecursively()
  }
}
