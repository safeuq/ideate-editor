package io.github.safeuq.ideate.client

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Android's regex engine (ICU) rejects a `}` that is neither escaped nor the end of a `{n}`, `{n,}`
 * or `{n,m}` quantifier; the JVM accepts it, so the app crashed on the phone while every JVM test
 * passed (row 122; fixed once by 00bea06 in ProblemsView.kt; guard per phase 5 item 1 of
 * docs/plans/protocol-replay-tests.md). This test walks each regex literal in the app sources and
 * fails on a pattern ICU would reject.
 */
class RegexSourceTest {

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/294
   *
   * Lone closing braces finds what ICU rejects.
   */
  @Test
  fun loneClosingBracesFindsWhatIcuRejects() {
    assertEquals(listOf(21), loneClosingBraces("""\{0,\s*choice,\s*(.*)}"""))
    assertEquals(emptyList(), loneClosingBraces("""\{0,\s*choice,\s*(.*)\}"""))
    assertEquals(emptyList(), loneClosingBraces("[0-9a-f]{64}"))
    assertEquals(emptyList(), loneClosingBraces("""(?:[\x20-\x7E]\x00){4,}"""))
    assertEquals(emptyList(), loneClosingBraces("a{2,5}"))
    assertEquals(emptyList(), loneClosingBraces("[}]"))
    assertEquals(listOf(2), loneClosingBraces("""\\}"""))
    assertEquals(listOf(1, 3), loneClosingBraces("x}y}"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/294
   *
   * No regex in the app has a lone closing brace.
   */
  @Test
  fun noRegexInTheAppHasALoneClosingBrace() {
    val repoRoot = repoRoot()
    val sourceDirectories =
      listOf("compose/src/commonMain", "android/src/main", "desktop/src/main").map {
        repoRoot.resolve(it)
      }
    val kotlinFiles =
      sourceDirectories
        .filter { directory -> directory.isDirectory }
        .flatMap { directory ->
          directory.walkTopDown().filter { file -> file.isFile && file.extension == "kt" }.toList()
        }
    var literalCount = 0
    var templateCount = 0
    val hits = mutableListOf<String>()
    for (kotlinFile in kotlinFiles) {
      val text = kotlinFile.readText()
      for (literal in stringLiterals(text)) {
        val isRegexCall = regexCallBefore(literal.start, text)
        val isToRegexCall = toRegexCallAfter(literal.end, text)
        if (!isRegexCall && !isToRegexCall) continue
        if (templateStart.containsMatchIn(literal.content)) {
          templateCount++
          continue
        }
        literalCount++
        val pattern = if (literal.isRaw) literal.content else plainStringToPattern(literal.content)
        val loneIndexes = loneClosingBraces(pattern)
        if (loneIndexes.isNotEmpty()) {
          val line = text.substring(0, literal.start).count { it == '\n' } + 1
          hits += "${kotlinFile.toRelativeString(repoRoot)}:$line $pattern"
        }
      }
    }
    println("RegexSourceTest: $literalCount literals read, $templateCount skipped (templates)")
    assertTrue(literalCount >= 30, "the reader found only $literalCount literals")
    assertEquals(
      emptyList(),
      hits,
      "regexes with a lone closing brace that Android's ICU rejects:\n" + hits.joinToString("\n"),
    )
  }

  private fun repoRoot(): File {
    var directory: File? = File(System.getProperty("user.dir")).absoluteFile
    while (directory != null && !File(directory, "settings.gradle.kts").exists()) {
      directory = directory.parentFile
    }
    return checkNotNull(directory) {
      "no settings.gradle.kts above ${System.getProperty("user.dir")}"
    }
  }

  private companion object {
    /** An unescaped `$` followed by `{` or a letter: a Kotlin string template. */
    val templateStart = Regex("""(^|[^\\])\$[\p{L}\{]""")
  }
}

/** A string literal in file text: raw `"""…"""` or plain `"…"`, with its span and content. */
internal class StringLiteral(val start: Int, val end: Int, val isRaw: Boolean, val content: String)

/**
 * Every string literal in [text], left to right. A raw string ends at its last `"""`; a plain
 * string ends at its first unescaped `"` and never spans a line. Scanned by hand: a regex star over
 * long raw strings overflows the stack (java.util.regex recurses per repetition).
 */
internal fun stringLiterals(text: String): List<StringLiteral> {
  val literals = mutableListOf<StringLiteral>()
  var index = 0
  while (index < text.length) {
    if (text[index] != '"') {
      index++
      continue
    }
    if (text.startsWith("\"\"\"", index)) {
      var closing = text.indexOf("\"\"\"", index + 3)
      if (closing < 0) return literals
      // A raw string ends at the last three quotes of a run: `"""a""""` holds `a"`.
      while (closing + 3 < text.length && text[closing + 3] == '"') closing++
      literals += StringLiteral(index, closing + 3, true, text.substring(index + 3, closing))
      index = closing + 3
      continue
    }
    var cursor = index + 1
    while (cursor < text.length && text[cursor] != '"' && text[cursor] != '\n') {
      cursor += if (text[cursor] == '\\') 2 else 1
    }
    if (cursor < text.length && text[cursor] == '"') {
      literals += StringLiteral(index, cursor + 1, false, text.substring(index + 1, cursor))
      index = cursor + 1
    } else {
      index++
    }
  }
  return literals
}

/** True when only whitespace separates `Regex(` from the literal that starts at [literalStart]. */
internal fun regexCallBefore(literalStart: Int, text: String): Boolean {
  var index = literalStart - 1
  while (index >= 0 && text[index].isWhitespace()) index--
  return index >= "Regex(".length && text.regionMatches(index - 5, "Regex(", 0, 6)
}

/** True when only whitespace separates the literal ending at [literalEnd] from `.toRegex(`. */
internal fun toRegexCallAfter(literalEnd: Int, text: String): Boolean {
  var index = literalEnd
  while (index < text.length && text[index].isWhitespace()) index++
  return text.startsWith(".toRegex(", index)
}

/**
 * Walks [pattern] once from left to right and returns the index of every `}` that ICU rejects: a
 * `\` skips itself and the next char; a `[` skips to the matching unescaped `]` (a `\` inside the
 * class still skips one char); a `{` followed by `{n}`, `{n,}` or `{n,m}` skips past that `}`; any
 * other `}` is lone.
 */
internal fun loneClosingBraces(pattern: String): List<Int> {
  val loneIndexes = mutableListOf<Int>()
  var index = 0
  while (index < pattern.length) {
    when (pattern[index]) {
      '\\' -> index += 2
      '[' -> {
        index++
        while (index < pattern.length && pattern[index] != ']') {
          if (pattern[index] == '\\') index++
          index++
        }
        index++
      }
      '{' -> {
        val quantifier = Regex("""\{\d+(,\d*)?\}""").matchAt(pattern, index)
        index += if (quantifier == null) 1 else quantifier.value.length
      }
      '}' -> {
        loneIndexes += index
        index++
      }
      else -> index++
    }
  }
  return loneIndexes
}

/** Turns the escapes of a plain Kotlin string literal back into the pattern text. */
internal fun plainStringToPattern(content: String): String {
  val pattern = StringBuilder()
  var index = 0
  while (index < content.length) {
    val character = content[index]
    if (character == '\\' && index + 1 < content.length) {
      when (content[index + 1]) {
        '\\' -> pattern.append('\\')
        '"' -> pattern.append('"')
        '$' -> pattern.append('$')
        'n' -> pattern.append('\n')
        't' -> pattern.append('\t')
        else -> pattern.append('\\').append(content[index + 1])
      }
      index += 2
    } else {
      pattern.append(character)
      index++
    }
  }
  return pattern.toString()
}
