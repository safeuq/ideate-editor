package io.github.safeuq.ideate.client.session

import com.jetbrains.codeWithMe.model.RemoteSearchableOptions
import com.jetbrains.codeWithMe.model.SearchableOption
import com.jetbrains.rd.util.lifetime.Lifetime

/**
 * One option on a Settings page, IntelliJ's `OptionDescription`: [hit] "Show inlay hints for:" on
 * page [pageId], whose name is [pageName]. [path] is the tab, or says what else it is.
 */
data class SettingsOption(
  val pageId: String,
  val pageName: String?,
  val hit: String?,
  val path: String?,
)

/**
 * The words on every Settings page and the options they belong to:
 * `SearchableOptionsRegistrarImpl`, filled with the backend's list as
 * `ThinClientSearchableOptionContributor` does.
 */
class SearchableOptions(records: List<SearchableOption>) {
  private val options: List<SettingsOption>
  private val words: Array<String>
  private val stems: Array<String?>
  /** By word: indices in [options]. */
  private val optionsOfWord: Array<IntArray>

  init {
    // The list names each option once per word, 123,143 records for 17,285 options, and each record
    // has its own strings: only the first of each is kept.
    val indices = LinkedHashMap<SettingsOption, Int>()
    val byWord = LinkedHashMap<String, MutableSet<Int>>()
    for (record in records) {
      val option =
        SettingsOption(
          record.configurableId,
          record.configurableDisplayName,
          record.hit?.trim(),
          record.path?.trim(),
        )
      byWord.getOrPut(record.text, ::LinkedHashSet) += indices.getOrPut(option) { indices.size }
    }
    options = indices.keys.toList()
    words = byWord.keys.toTypedArray()
    stems = Array(words.size) { PorterStemmer.stem(words[it]) }
    optionsOfWord = byWord.values.map { it.toIntArray() }.toTypedArray()
  }

  /** `findAcceptablePackedDescriptions`: the options of every word that starts with [prefix]. */
  private fun optionsFor(prefix: String): Set<Int> {
    val stem = PorterStemmer.stem(prefix) ?: prefix
    fun String.fits() = startsWith(prefix) || startsWith(stem)
    val found = HashSet<Int>()
    for (index in words.indices) if (words[index].fits() || stems[index]?.fits() == true)
      optionsOfWord[index].forEach { found += it }
    return found
  }

  /**
   * The options of each word of [text]. IntelliJ leaves out the words of a list ("for", "the");
   * those aren't in the index either, so here a short word that finds nothing doesn't count next to
   * another one (docs/deviations.md D61).
   */
  private fun optionsByWord(text: String): List<Set<Int>> {
    val found = WORD.findAll(text.lowercase()).map { it.value to optionsFor(it.value) }.toList()
    val counted = found.filterNot { (word, options) ->
      options.isEmpty() && word.length <= SHORT_WORD
    }
    return counted.ifEmpty { found }.map { it.second }
  }

  /** `findConfigurablesByDescriptions`: the pages that have every word of [text], anywhere. */
  fun pagesWith(text: String): Set<String> =
    optionsByWord(text)
      .map { found -> found.mapTo(HashSet()) { options[it].pageId } as Set<String> }
      .reduceOrNull(Set<String>::intersect)
      .orEmpty()

  /**
   * `ActionAsyncProvider.processOptions`: the options that have every word of [text] themselves.
   * Not the inspections, nor the keymap's actions, which the Actions tab lists itself.
   */
  fun optionsWith(text: String): List<SettingsOption> =
    optionsByWord(text)
      .reduceOrNull(Set<Int>::intersect)
      .orEmpty()
      .sorted()
      .map(options::get)
      .filter { it.hit != null && it.path != "ActionManager" && it.pageName != "Inspections" }

  private companion object {
    /** `WORD_SEPARATOR_CHARS` is everything else. */
    val WORD = Regex("""[-\p{L}\d#+]+""")
    const val SHORT_WORD = 4
  }
}

/**
 * Asks for the backend's [SearchableOptions], once per connection
 * (`ThinClientSearchableOptionsProvider`). JetBrains Client does it soon after the first editor is
 * there; Ideate when the first search needs them (docs/deviations.md D61). On the rd thread.
 */
internal class SearchableOptionsProvider(
  private val lifetime: Lifetime,
  /** Runs its argument on the rd thread. */
  private val onRd: (() -> Unit) -> Unit,
  private val log: (String) -> Unit,
  /** Runs its argument on a thread of its own: 123,143 records take a while to sort. */
  private val inBackground: (() -> Unit) -> Unit = { work ->
    kotlin.concurrent.thread(name = "searchable options", isDaemon = true) { work() }
  },
) {
  /** Null until the first [load] has its answer. */
  var options: SearchableOptions? = null
    private set

  private val waiting = mutableListOf<(SearchableOptions?) -> Unit>()

  /** [done] gets the options, at once when they are there; null when the backend gave none. */
  fun load(model: RemoteSearchableOptions, done: (SearchableOptions?) -> Unit) {
    options?.let {
      return done(it)
    }
    waiting += done
    if (waiting.size > 1) return
    val start = System.nanoTime()
    model.requestOptions.start(lifetime, Unit).result.advise(lifetime) { result ->
      inBackground {
        val read = runCatching { SearchableOptions(result.unwrap()) }
        onRd {
          val millis = (System.nanoTime() - start) / 1_000_000
          log(
            read.fold(
              { "The settings' options are here after $millis ms" },
              { "The settings' options did not come: ${it.message}" },
            ),
          )
          options = read.getOrNull()
          // After a failure the next search asks again.
          val answered = waiting.toList().also { waiting.clear() }
          answered.forEach { it(options) }
        }
      }
    }
  }
}
