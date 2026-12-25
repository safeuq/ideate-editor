package io.github.safeuq.ideate.client.ui

import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * The replacement text the find bar's Replace sends for one match: [Text] is what the document
 * gets, [Malformed] carries the message of the template's error (RegExReplacementBuilder throws
 * IllegalArgumentException for a bad template; the matcher's own group lookup throws
 * IndexOutOfBoundsException, which FindManagerBase turns into the same malformed replacement).
 */
sealed interface Replacement {
  data class Text(val value: String) : Replacement

  /** The builder's IllegalArgumentException message, e.g. "No group 2". */
  data class Malformed(val message: String) : Replacement
}

/**
 * FindManagerBase.getStringToReplace
 * (lang-impl/src/com/intellij/find/impl/FindManagerBase.java:284-298) for the match [match] of
 * [options] in [text]: with `.*` on, the regex replacement template [replace] is built by
 * RegExReplacementBuilder from the match at [match.first] (FindManagerBase.java:305-313); without
 * it the template is taken as it is; then, with Aa on, PreserveCaseUtil.applyCase adapts the found
 * string's case to the replacement (the registry `ide.find.word.based.preserve.case` is true). A
 * malformed template becomes [Replacement.Malformed]. Ideate's text uses `\n` only, so IntelliJ's
 * `StringUtil.convertLineSeparators` before the insert is the `\r\n` and `\r` replacement at the
 * end.
 */
fun replacementFor(
  text: CharSequence,
  match: IntRange,
  options: FindOptions,
  replace: String,
  preserveCase: Boolean,
): Replacement {
  val replacement =
    try {
      if (options.regex) {
        // The same flags findAll compiles with (EditorSearch.kt).
        val flags = Pattern.MULTILINE or (if (options.matchCase) 0 else Pattern.CASE_INSENSITIVE)
        val matcher = Pattern.compile(options.query, flags).matcher(text)
        // FindManagerBase.compileRegexAndFindFirst (FindManagerBase.java:316-327): the match at
        // the bar's current offset. It always exists — the bar replaces a match findAll found.
        if (!matcher.find(match.first)) throw IllegalArgumentException("No match at ${match.first}")
        RegExReplacementBuilder(matcher).createReplacement(replace)
      } else {
        replace
      }
    } catch (malformed: Exception) {
      // FindManagerBase.java:309-313 catches Exception here, not only the builder's
      // IllegalArgumentException: Matcher.group(int) throws IndexOutOfBoundsException for a group
      // the pattern has not.
      return Replacement.Malformed(malformed.message ?: "")
    }
  val withCase =
    if (preserveCase) applyCase(text.substring(match.first, match.last + 1), replacement)
    else replacement
  return Replacement.Text(withCase.replace("\r\n", "\n").replace("\r", "\n"))
}

/**
 * RegExReplacementBuilder
 * (lang-impl/src/com/intellij/find/impl/RegExReplacementBuilder.java:22-274) for the matcher
 * FindManagerBase has positioned on the match: `$0`-`$9` and `${name}` group values, the escapes
 * `\n \r \b \t \f \xhh`, and the case conversion regions `\l \u \L \U \E`.
 */
private class RegExReplacementBuilder(private val matcher: Matcher) {

  private var cursor: Int = 0
  private var replacement: StringBuilder = StringBuilder()
  private var conversionRegions: MutableList<CaseConversionRegion> = mutableListOf()

  /** RegExReplacementBuilder.java:87-101, createReplacement. */
  fun createReplacement(template: String): String {
    cursor = 0
    replacement = StringBuilder()
    conversionRegions = mutableListOf()
    while (cursor < template.length) {
      val nextChar = template[cursor++]
      when {
        nextChar == '\\' -> processEscapedChar(template)
        nextChar == '$' -> processGroupValue(template)
        else -> replacement.append(nextChar)
      }
    }
    return generateResult()
  }

  /** RegExReplacementBuilder.java:110-136, processEscapedChar. */
  private fun processEscapedChar(template: String) {
    if (cursor == template.length) {
      throw IllegalArgumentException("character to be escaped is missing")
    }
    when (val nextChar = template[cursor++]) {
      'n' -> replacement.append('\n')
      'r' -> replacement.append('\r')
      'b' -> replacement.append('\b')
      't' -> replacement.append('\t')
      'f' -> replacement.append('\u000C')
      'x' -> {
        if (cursor + 4 <= template.length) {
          try {
            val code = template.substring(cursor, cursor + 4).toInt(16)
            cursor += 4
            replacement.append(code.toChar())
          } catch (ignored: NumberFormatException) {}
        }
      }
      'l' -> startConversionForCharacter(false)
      'u' -> startConversionForCharacter(true)
      'L' -> startConversionForRegion(false)
      'U' -> startConversionForRegion(true)
      'E' -> resetConversionState()
      else -> replacement.append(nextChar)
    }
  }

  /** RegExReplacementBuilder.java:138-179, processGroupValue. */
  private fun processGroupValue(template: String) {
    if (cursor == template.length) {
      throw IllegalArgumentException("Illegal group reference: group index is missing")
    }
    val nextChar = template[cursor++]
    val group: String? =
      if (nextChar == '{') {
        val name = StringBuilder()
        var nameChar = nextChar
        while (cursor < template.length) {
          nameChar = template[cursor]
          if (isLatinLetter(nameChar) || isDigit(nameChar)) {
            name.append(nameChar)
            cursor++
          } else {
            break
          }
        }
        if (name.isEmpty()) {
          throw IllegalArgumentException("named capturing group has 0 length name")
        }
        if (nameChar != '}') {
          throw IllegalArgumentException("named capturing group is missing trailing '}'")
        }
        val groupName = name.toString()
        if (isDigit(groupName[0])) {
          throw IllegalArgumentException(
            "capturing group name {$groupName} starts with digit character",
          )
        }
        cursor++
        matcher.group(groupName)
      } else {
        // The first number is always a group.
        var referenceNumber = nextChar.code - '0'.code
        if (referenceNumber < 0 || referenceNumber > 9) {
          throw IllegalArgumentException("Illegal group reference")
        }
        // Capture the largest legal group string.
        while (true) {
          if (cursor >= template.length) break
          val nextDigit = template[cursor].code - '0'.code
          if (nextDigit < 0 || nextDigit > 9) break
          val newReferenceNumber = referenceNumber * 10 + nextDigit
          if (matcher.groupCount() < newReferenceNumber) break
          referenceNumber = newReferenceNumber
          cursor++
        }
        matcher.group(referenceNumber)
      }
    if (group != null) replacement.append(group)
  }

  /** RegExReplacementBuilder.java:181-203, generateResult. */
  private fun generateResult(): String {
    if (conversionRegions.isEmpty()) return replacement.toString()
    val lastRegion = conversionRegions[conversionRegions.size - 1]
    if (lastRegion.end < 0 || lastRegion.end > replacement.length) {
      lastRegion.end = replacement.length
    }
    val result = StringBuilder()
    var currentOffset = 0
    for (conversionRegion in conversionRegions) {
      result.append(replacement.substring(currentOffset, conversionRegion.start))
      val region = replacement.substring(conversionRegion.start, conversionRegion.end)
      result.append(
        if (conversionRegion.toUpperCase) region.uppercase(Locale.getDefault())
        else region.lowercase(Locale.getDefault()),
      )
      currentOffset = conversionRegion.end
    }
    result.append(replacement.substring(currentOffset, replacement.length))
    return result.toString()
  }

  /** RegExReplacementBuilder.java:205-212, startConversionForCharacter. */
  private fun startConversionForCharacter(toUpperCase: Boolean) {
    val currentOffset = replacement.length
    val lastRegion = conversionRegions.lastOrNull()
    if (lastRegion == null || (lastRegion.end >= 0 && lastRegion.end <= currentOffset)) {
      conversionRegions += CaseConversionRegion(currentOffset, currentOffset + 1, toUpperCase)
    }
  }

  /** RegExReplacementBuilder.java:214-233, startConversionForRegion. */
  private fun startConversionForRegion(toUpperCase: Boolean) {
    val currentOffset = replacement.length
    val lastRegion = conversionRegions.lastOrNull()
    if (lastRegion == null) {
      conversionRegions += CaseConversionRegion(currentOffset, -1, toUpperCase)
    } else if (lastRegion.start == currentOffset) {
      lastRegion.end = -1
      lastRegion.toUpperCase = toUpperCase
    } else {
      if (lastRegion.end == -1) {
        if (lastRegion.toUpperCase == toUpperCase) {
          return
        }
        lastRegion.end = currentOffset
      }
      conversionRegions += CaseConversionRegion(currentOffset, -1, toUpperCase)
    }
  }

  /** RegExReplacementBuilder.java:235-247, resetConversionState. */
  private fun resetConversionState() {
    if (conversionRegions.isNotEmpty()) {
      val currentOffset = replacement.length
      val lastIndex = conversionRegions.size - 1
      val lastRegion = conversionRegions[lastIndex]
      if (lastRegion.start >= currentOffset) {
        conversionRegions.removeAt(lastIndex)
      } else if (lastRegion.end == -1) {
        lastRegion.end = currentOffset
      }
    }
  }

  /** RegExReplacementBuilder.java:249-255. */
  private fun isLatinLetter(ch: Char): Boolean =
    ((ch.code - 'a'.code) or ('z'.code - ch.code)) >= 0 ||
      ((ch.code - 'A'.code) or ('Z'.code - ch.code)) >= 0

  /** RegExReplacementBuilder.java:257-259, isDigit. */
  private fun isDigit(ch: Char): Boolean = ((ch.code - '0'.code) or ('9'.code - ch.code)) >= 0

  /** RegExReplacementBuilder.java:257-273, CaseConversionRegion. */
  private class CaseConversionRegion(val start: Int, var end: Int, var toUpperCase: Boolean)
}

/**
 * Preserves the case of the found string on the replacement, word by word
 * (PreserveCaseUtil.applyCase, lang-impl/src/com/intellij/find/impl/PreserveCaseUtil.java:84-114,
 * with analyze :116-133, collectWords :135-157, buildWord :159-195 and WordCase :197).
 */
internal fun applyCase(found: String, replacement: String): String {
  if (found.isEmpty() || replacement.isEmpty()) return replacement
  val words = collectWords(found)
  if (words.isEmpty()) {
    return replacement
  }
  val result = StringBuilder()
  var index = 0
  var start = -1
  for (i in 0 until replacement.length) {
    val c = replacement[i]
    if (Character.isLetterOrDigit(c)) {
      if (start < 0) {
        start = i
      }
    } else {
      if (start >= 0) {
        buildWord(replacement.substring(start, i), analyze(words[index]), result)
        start = -1
        if (index < words.size - 1) index++
      }
      result.append(c)
    }
  }
  if (start >= 0) {
    buildWord(replacement.substring(start), analyze(words[index]), result)
  }
  return result.toString()
}

/** PreserveCaseUtil.java:116-133, analyze: the found word's case. */
private fun analyze(word: String): WordCase {
  var upperCase = true
  var lowerCase = true
  var capitalized = true
  for (c in word) {
    // assume no digit at the start of identifier
    if (Character.isLetter(c)) {
      val u = Character.isUpperCase(c)
      val l = Character.isLowerCase(c)
      if (upperCase && lowerCase) {
        capitalized = u
      }
      upperCase = upperCase && u
      lowerCase = lowerCase && l
    }
  }
  return WordCase(upperCase, lowerCase, capitalized)
}

/** PreserveCaseUtil.java:135-157, collectWords: the letter-or-digit runs of the found string. */
private fun collectWords(string: String): List<String> {
  var previousIsWordChar = false
  val result = mutableListOf<String>()
  val word = StringBuilder()
  for (c in string) {
    if (Character.isLetterOrDigit(c)) {
      previousIsWordChar = true
      word.append(c)
    } else if (previousIsWordChar) {
      result += word.toString()
      word.setLength(0)
      previousIsWordChar = false
    }
  }
  if (word.isNotEmpty()) {
    result += word.toString()
  }
  return result
}

/** PreserveCaseUtil.java:159-195, buildWord: one replacement word in the found word's case. */
private fun buildWord(word: String, foundCase: WordCase, result: StringBuilder) {
  if (foundCase.upperCase && foundCase.lowerCase) {
    // no letters seen
    result.append(word)
    return
  }
  val replacementCase = analyze(word)
  if (foundCase.upperCase) {
    if (replacementCase.upperCase) {
      result.append(word)
    } else {
      result.append(word.uppercase(Locale.getDefault()))
    }
  } else {
    var previousIsWordChar = false
    for (c in word) {
      if (Character.isLetter(c)) {
        if (!previousIsWordChar) {
          result.append(
            if (foundCase.lowerCase || !foundCase.capitalized) c.lowercaseChar()
            else c.uppercaseChar(),
          )
          previousIsWordChar = true
        } else {
          result.append(if (replacementCase.upperCase) c.lowercaseChar() else c)
        }
      } else {
        previousIsWordChar = Character.isDigit(c)
        result.append(c)
      }
    }
  }
}

/** PreserveCaseUtil.java:197, WordCase. */
private data class WordCase(
  val upperCase: Boolean,
  val lowerCase: Boolean,
  val capitalized: Boolean,
)

/** One narrowed change event: [offset] is the trimmed start, [oldText] what the document loses. */
data class TextChange(val offset: Int, val oldText: String, val newText: String)

/**
 * OptimizedTextReplacement.perform's trimming
 * (core-impl/src/com/intellij/openapi/editor/impl/OptimizedTextReplacement.java:59-90) of replacing
 * [start, end) with [replacement]: the common prefix and suffix drop out, so one Replace event only
 * covers what changed. Null in the case perform() returns true — nothing changes.
 */
fun trimmedChange(text: String, start: Int, end: Int, replacement: String): TextChange? {
  var newStartOffset = start
  var newEndOffset = end
  var newStartInString = 0
  val replaceLength = replacement.length
  while (
    newStartInString < replaceLength &&
      newStartOffset < newEndOffset &&
      replacement[newStartInString] == text[newStartOffset]
  ) {
    newStartOffset++
    newStartInString++
  }
  if (newStartInString == replaceLength && newStartOffset == newEndOffset) {
    // perform() returns true here and no event is made (initialWholeTextReplaced is false here:
    // the Replace path only; Replace All passes wholeText = true and always makes its event).
    return null
  }
  var newEndInString = replaceLength
  while (
    newEndOffset > newStartOffset &&
      newEndInString > newStartInString &&
      replacement[newEndInString - 1] == text[newEndOffset - 1]
  ) {
    newEndInString--
    newEndOffset--
  }
  return TextChange(
    newStartOffset,
    text.substring(newStartOffset, newEndOffset),
    replacement.substring(newStartInString, newEndInString),
  )
}

/**
 * What the find bar's Replace All asks for: the matches of [text] with their replacements, and the
 * selection (start and end) when only that was searched: it stays around the new text.
 */
class ReplaceAll(
  val text: String,
  val replacements: List<Pair<IntRange, String>>,
  val selection: Pair<Int, Int>?,
)

/** Replace All's outcome: the new text, the caret after the shift, and how many were replaced. */
data class ReplaceAllResult(val text: String, val caret: Int, val count: Int)

/**
 * FindUtil.doReplace's Replace All (lang-impl/src/com/intellij/find/FindUtil.java:643-664):
 * [replacements] are (match range, replacement), any order; they sort by the range's start. The
 * caret shifts by each replacement that ends before it; the shifted caret is capped at the new
 * text's length.
 */
fun replaceAll(
  text: String,
  replacements: List<Pair<IntRange, String>>,
  caret: Int,
): ReplaceAllResult {
  val sorted = replacements.sortedBy { it.first.first }
  val newText = StringBuilder(text.length)
  var offsetBefore = 0
  var caretOffset = caret
  for ((range, replacement) in sorted) {
    newText.append(text, offsetBefore, range.first) // before change
    newText.append(replacement)
    offsetBefore = range.last + 1
    if (offsetBefore < caretOffset) {
      caretOffset += replacement.length - (range.last + 1 - range.first)
    }
  }
  newText.append(text, offsetBefore, text.length) // tail
  if (caretOffset > newText.length) {
    caretOffset = newText.length
  }
  return ReplaceAllResult(newText.toString(), caretOffset, replacements.size)
}

/**
 * [ranges] after the document changed from [before] to [after], as the RangeMarkers of
 * SearchResults.exclude (SearchResults.java:172-186) move: a range before the change stays, one
 * after it shifts, one that the change touches is dropped. The change is what is left between the
 * common start and the common end.
 */
fun movedRanges(ranges: Set<IntRange>, before: String, after: String): Set<IntRange> {
  if (ranges.isEmpty() || before == after) return ranges
  val shorter = minOf(before.length, after.length)
  val start = before.commonPrefixWith(after).length
  var tail = 0
  while (
    tail < shorter - start && before[before.length - 1 - tail] == after[after.length - 1 - tail]
  ) tail++
  val end = before.length - tail
  val shift = after.length - before.length
  return ranges
    .mapNotNull {
      when {
        it.last < start -> it
        it.first >= end -> it.first + shift..it.last + shift
        else -> null
      }
    }
    .toSet()
}
