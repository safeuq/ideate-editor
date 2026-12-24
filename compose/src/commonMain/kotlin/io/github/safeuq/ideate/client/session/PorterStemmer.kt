package io.github.safeuq.ideate.client.session

/**
 * M. F. Porter's stemmer (1980), which IntelliJ's searches use (`PorterStemmerUtil`): "opening" and
 * "opens" → "open", "notifications" → "notif". Lower-case words only. IntelliJ's version gives
 * another stem for 122 of the 14,399 words on its Settings pages, e.g. "elem" for "element", here
 * "element".
 */
internal object PorterStemmer {
  /** Null for a word with other characters than letters, digits, `-` and `_`. */
  fun stem(word: String): String? {
    if (word.isEmpty() || word.any { !it.isLetterOrDigit() && it != '-' && it != '_' }) return null
    // Only what follows the last digit or dash: "go2files" → "go2file".
    val start = word.indexOfLast { !it.isLetter() } + 1
    return word.substring(0, start) + stemLetters(word.substring(start))
  }

  private fun stemLetters(word: String): String {
    if (word.isEmpty()) return word
    var stem = plural(word)
    stem = pastOrIng(stem)
    if (stem.endsWith("y") && stem.dropLast(1).hasVowel()) stem = stem.dropLast(1) + "i"
    stem = replaceEnding(stem, STEP_2) { measure(it) > 0 }
    stem = replaceEnding(stem, STEP_3) { measure(it) > 0 }
    stem = replaceEnding(stem, STEP_4) { measure(it) > 1 }
    if (stem.endsWith("e")) {
      val rest = stem.dropLast(1)
      if (measure(rest) > 1 || measure(rest) == 1 && !rest.endsInShortSyllable()) stem = rest
    }
    return if (stem.endsWith("ll") && measure(stem) > 1) stem.dropLast(1) else stem
  }

  private fun plural(word: String): String =
    when {
      word.endsWith("sses") || word.endsWith("ies") -> word.dropLast(2)
      word.endsWith("ss") -> word
      word.endsWith("s") -> word.dropLast(1)
      else -> word
    }

  private fun pastOrIng(word: String): String {
    if (word.endsWith("eed")) return if (measure(word.dropLast(3)) > 0) word.dropLast(1) else word
    val rest =
      listOf("ed", "ing").firstOrNull(word::endsWith)?.let(word::removeSuffix) ?: return word
    return when {
      !rest.hasVowel() -> word
      rest.endsWith("at") || rest.endsWith("bl") || rest.endsWith("iz") -> rest + "e"
      rest.endsInDoubleConsonant() && rest.last() !in "lsz" -> rest.dropLast(1)
      measure(rest) == 1 && rest.endsInShortSyllable() -> rest + "e"
      else -> rest
    }
  }

  /** The first ending of [rules] that [word] has decides, also when [applies] is false for it. */
  private fun replaceEnding(
    word: String,
    rules: List<Pair<String, String>>,
    applies: (rest: String) -> Boolean,
  ): String {
    val (ending, replacement) = rules.firstOrNull { word.endsWith(it.first) } ?: return word
    val rest = word.removeSuffix(ending)
    if (ending == "ion" && rest.lastOrNull() !in setOf('s', 't')) return word
    return if (applies(rest)) rest + replacement else word
  }

  private fun String.isConsonant(index: Int): Boolean =
    when (this[index]) {
      'a',
      'e',
      'i',
      'o',
      'u' -> false
      'y' -> index == 0 || !isConsonant(index - 1)
      else -> true
    }

  private fun String.hasVowel() = indices.any { !isConsonant(it) }

  private fun String.endsInDoubleConsonant() =
    length > 1 && last() == this[lastIndex - 1] && isConsonant(lastIndex)

  /** Consonant, vowel, consonant, the last not w, x or y: "hop". */
  private fun String.endsInShortSyllable() =
    length > 2 &&
      isConsonant(lastIndex) &&
      !isConsonant(lastIndex - 1) &&
      isConsonant(lastIndex - 2) &&
      last() !in "wxy"

  /** Porter's m: how often a vowel is followed by a consonant. */
  private fun measure(word: String): Int =
    (1..word.lastIndex).count { word.isConsonant(it) && !word.isConsonant(it - 1) }

  // Longer endings before the shorter ones they end with.
  private val STEP_2 =
    listOf(
      "ational" to "ate",
      "tional" to "tion",
      "enci" to "ence",
      "anci" to "ance",
      "izer" to "ize",
      "abli" to "able",
      "alli" to "al",
      "entli" to "ent",
      "eli" to "e",
      "ousli" to "ous",
      "ization" to "ize",
      "ation" to "ate",
      "ator" to "ate",
      "alism" to "al",
      "iveness" to "ive",
      "fulness" to "ful",
      "ousness" to "ous",
      "aliti" to "al",
      "iviti" to "ive",
      "biliti" to "ble",
    )
  private val STEP_3 =
    listOf(
      "icate" to "ic",
      "ative" to "",
      "alize" to "al",
      "iciti" to "ic",
      "ical" to "ic",
      "ful" to "",
      "ness" to "",
    )
  private val STEP_4 =
    listOf(
        "al",
        "ance",
        "ence",
        "er",
        "ic",
        "able",
        "ible",
        "ant",
        "ement",
        "ment",
        "ent",
        "ion",
        "ou",
        "ism",
        "ate",
        "iti",
        "ous",
        "ive",
        "ize",
      )
      .map { it to "" }
}
