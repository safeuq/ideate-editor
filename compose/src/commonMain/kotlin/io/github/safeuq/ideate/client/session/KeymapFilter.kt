package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.ui.keymap.AbbreviationManager
import io.github.safeuq.ideate.client.ui.keymap.KeymapShortcut

/**
 * The Keymap page's search text, as `ActionsTreeUtil.createActionFilter` and `SearchUtil` match it:
 * the text as typed, or its words. The client's word stemmer and stop words are simpler here
 * (docs/deviations.md D39).
 */
internal class KeymapTextFilter(text: String) {
  private val typed = text.trim()

  /** Up to 3 letters don't count next to a longer word: "go to file" looks for "file". */
  private val words: Set<String> =
    wordsOf(typed).let { all ->
      all.filter { it.length > SHORT }.ifEmpty { all }.mapTo(HashSet(), ::stem)
    }

  val isEmpty
    get() = typed.isEmpty()

  /** [allWords]: `force`, every typed word is in [text]; else one of them is enough. */
  fun matches(text: String?, allWords: Boolean): Boolean {
    if (text == null) return false
    if (text.contains(typed, ignoreCase = true)) return true
    val found = wordsOf(text).mapTo(HashSet(), ::stem)
    return words.isNotEmpty() &&
      if (allWords) found.containsAll(words) else words.any(found::contains)
  }

  /**
   * `SearchUtil.appendFragments`: what is marked in [text]. Every typed part wherever it is ("f" in
   * "File"), and whole words that match in another form.
   */
  fun rangesIn(text: String): List<IntRange> {
    val marked = BooleanArray(text.length)
    val ranges = mutableListOf<IntRange>()
    fun mark(range: IntRange) {
      if (range.any { marked[it] }) return
      range.forEach { marked[it] = true }
      ranges += range
    }
    // The longest first: a shorter part inside it isn't marked again.
    for (part in typed.split(' ').filter(String::isNotEmpty).sortedByDescending { it.length }) {
      Regex(Regex.escape(part), RegexOption.IGNORE_CASE).findAll(text).forEach { mark(it.range) }
    }
    WORD.findAll(text).filter { stem(it.value.lowercase()) in words }.forEach { mark(it.range) }
    return ranges.sortedBy { it.first }
  }

  private companion object {
    const val SHORT = 3

    /** The client splits at everything else (`WORD_SEPARATOR_CHARS`). */
    val WORD = Regex("""[-\p{L}\d#+]+""")

    fun wordsOf(text: String) = WORD.findAll(text.lowercase()).map { it.value }.toList()

    /** "Files" and "file" → "fil", "opening" → "open"; "string" stays, "str" has no vowel. */
    fun stem(word: String): String {
      fun String.without(ending: String) =
        removeSuffix(ending).takeIf { rest ->
          rest.length in SHORT..<length && rest.any { it in "aeiouy" }
        }
      val singular =
        if (word.endsWith("ss")) word else word.without("es") ?: word.without("s") ?: word
      val plain = singular.without("ing") ?: singular.without("ed") ?: singular
      return plain.without("e") ?: plain
    }
  }
}

/**
 * The tree's rows for a search: actions that match [text] by name, description, id or abbreviation,
 * and groups with one of them or with a matching name. First with every typed word, and if no
 * action has them all, with any (`ActionsTree.reset`). [descriptionOf] is an action's description.
 */
internal fun List<KeymapTreeRow.Group>.matching(
  text: KeymapTextFilter,
  descriptionOf: (actionId: String) -> String?,
): List<KeymapTreeRow.Group> {
  fun pass(allWords: Boolean) =
    filtered(
      action = { name, id ->
        (listOf(name, descriptionOf(id), id) + AbbreviationManager.abbreviationsOf(id)).any {
          text.matches(it, allWords)
        }
      },
      group = { text.matches(it, allWords) },
    )
  return pass(allWords = true).takeIf { it.hasActions() } ?: pass(allWords = false)
}

/** The rows whose shortcuts, by [shortcutsOf], start with [shortcut]: ⌘K finds ⌘K, ⌘C too. */
internal fun List<KeymapTreeRow.Group>.withShortcut(
  shortcut: KeymapShortcut,
  shortcutsOf: (actionId: String) -> List<KeymapShortcut>,
): List<KeymapTreeRow.Group> =
  filtered(action = { _, id -> shortcutsOf(id).any { it.startsWith(shortcut) } }, group = { false })

/** `ActionsTree.setBaseFilter`: the actions with one of the shortcuts [isTaken] knows. */
internal fun List<KeymapTreeRow.Group>.onlyTaken(
  shortcutsOf: (actionId: String) -> List<KeymapShortcut>,
  isTaken: (KeymapShortcut) -> Boolean,
): List<KeymapTreeRow.Group> =
  filtered(action = { _, id -> shortcutsOf(id).any(isTaken) }, group = { false })

/** `Shortcut.startsWith`. */
private fun KeymapShortcut.startsWith(other: KeymapShortcut): Boolean =
  if (this is KeymapShortcut.Keyboard && other is KeymapShortcut.Keyboard)
    model.firstKeyStroke == other.model.firstKeyStroke &&
      (other.model.secondKeyStroke == null || model.secondKeyStroke == other.model.secondKeyStroke)
  else this == other

private fun List<KeymapTreeRow.Group>.filtered(
  action: (name: String, id: String) -> Boolean,
  group: (name: String) -> Boolean,
): List<KeymapTreeRow.Group> {
  fun rows(rows: List<KeymapTreeRow>): List<KeymapTreeRow> = rows.mapNotNull { row ->
    when (row) {
      is KeymapTreeRow.Action -> row.takeIf { action(it.name, it.id) }
      // `addActionImpl` asks the filter for separators too, and they match nothing.
      KeymapTreeRow.Separator -> null
      is KeymapTreeRow.Group -> {
        val inside = rows(row.children)
        val own = row.id?.let { action(row.name, it) } ?: group(row.name)
        if (inside.isEmpty() && !own) null else row.copy(children = inside)
      }
    }
  }
  return rows(this).filterIsInstance<KeymapTreeRow.Group>()
}

private fun List<KeymapTreeRow>.hasActions(): Boolean = any {
  it is KeymapTreeRow.Action ||
    it is KeymapTreeRow.Group && (it.id != null || it.children.hasActions())
}
