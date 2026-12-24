package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.SearchableOption
import com.jetbrains.codeWithMe.model.remoteSearchableOptions
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** The words on the Settings pages (docs/plans/search-everywhere-actions.md). */
class SearchableOptionsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun closeBackend() = fakeBackend.close()

  private fun option(word: String, hit: String, page: String) =
    SearchableOption(word, null, hit, page, "Page $page")

  private val records =
    listOf(
      option("notifications", "Show notifications", "balloons"),
      option("show", "Show notifications", "balloons"),
      option("show", "Show line numbers", "editor"),
      option("line", "Show line numbers", "editor"),
      option("numbers", "Show line numbers", "editor"),
      option("line", "Wrap at line end", "wraps"),
      option("css", "CSS files", "css"),
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/597
   *
   * A word is found by its beginning and in another form; several words must all be there; "for",
   * which no page has, doesn't count next to another word.
   */
  @Test
  fun wordsFindTheirPagesAndOptions() {
    val options = SearchableOptions(records)
    assertEquals(setOf("balloons"), options.pagesWith("notif"))
    assertEquals(setOf("balloons"), options.pagesWith("Notification"))
    assertEquals(setOf("editor", "wraps"), options.pagesWith("line"))
    assertEquals(setOf("editor"), options.pagesWith("show lines"))
    assertEquals(setOf("editor"), options.pagesWith("numbers for line"))
    assertEquals(emptySet(), options.pagesWith("line nowhere"))
    assertEquals(emptySet(), options.pagesWith("xyz"))
    assertEquals(emptySet(), options.pagesWith(" "))
    assertEquals(listOf("Show line numbers"), options.optionsWith("show line").map { it.hit })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/597
   *
   * As IntelliJ's own PorterStemmerTest, and one word for each step of the algorithm.
   */
  @Test
  fun wordsAreStemmedAsIntelliJDoes() {
    val expected =
      mapOf(
        "names" to "name",
        "j2ee" to "j2ee",
        "keyword1" to "keyword1",
        "initializer" to "initi",
        "initialization" to "initi",
        "go2file" to "go2file",
        "caresses" to "caress",
        "agreed" to "agre",
        "hopping" to "hop",
        "filing" to "file",
        "happy" to "happi",
        "string" to "string",
        "electrical" to "electr",
        "adoption" to "adopt",
        "controlling" to "control",
      )
    assertEquals(expected, expected.keys.associateWith(PorterStemmer::stem))
    assertEquals(null, PorterStemmer.stem("a+b"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/597
   *
   * The backend is asked with the first search and once, however many wait for the answer.
   */
  @Test
  fun theBackendIsAskedOnce() {
    val asked = CopyOnWriteArrayList<Unit>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      protocol.remoteSearchableOptions.requestOptions.set { _ ->
        asked += Unit
        records
      }
    }
    val session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    assertEquals(0, asked.size)
    val answers = CopyOnWriteArrayList<SearchableOptions?>()
    repeat(2) { session.loadSearchableOptions(answers::add) }
    val end = System.nanoTime() + 5_000_000_000
    while (answers.size < 2 && System.nanoTime() < end) fakeBackend.settle()
    session.loadSearchableOptions(answers::add)
    fakeBackend.settle()
    assertEquals(3, answers.size)
    assertEquals(setOf("css"), assertNotNull(answers.last()).pagesWith("css"))
    assertEquals(1, asked.size)
  }
}
