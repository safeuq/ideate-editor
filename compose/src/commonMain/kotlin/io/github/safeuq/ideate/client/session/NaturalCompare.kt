package io.github.safeuq.ideate.client.session

/**
 * Port of IntelliJ's `NaturalComparator` (NaturalComparator.java:16-132, `compare` and
 * `naturalCompare` at 20-106; the character compare is Strings.java:46-67), which implements
 * "Sorting for Humans: Natural Sort Order".
 *
 * Handles digit sequences by numeric value, leading zeros/spaces, and case-insensitive comparison
 * with a case-sensitive tie-break. Includes a transitivity fix for characters between space (' ')
 * and digit '0' (e.g. '#').
 */
internal fun naturalCompare(first: String?, second: String?): Int {
  if (first === second) return 0
  if (first == null) return -1
  if (second == null) return 1
  return naturalCompare(
    first,
    second,
    first.length,
    second.length,
    ignoreCase = true,
    likeFileNames = false,
  )
}

/** IntelliJ's `FileNameComparator`: as [naturalCompare], with `-` before `_` and letters. */
internal fun compareFileNames(first: String, second: String): Int =
  naturalCompare(
    first,
    second,
    first.length,
    second.length,
    ignoreCase = true,
    likeFileNames = true,
  )

private fun naturalCompare(
  first: String,
  second: String,
  length1: Int,
  length2: Int,
  ignoreCase: Boolean,
  likeFileNames: Boolean,
): Int {
  var i = 0
  var j = 0
  while (i < length1 && j < length2) {
    val ch1 = first[i]
    val ch2 = second[j]

    // Both are digits or spaces — handle as number sequences.
    if ((isDecimalDigit(ch1) || ch1 == ' ') && (isDecimalDigit(ch2) || ch2 == ' ')) {
      val start1 = skipChar(first, skipChar(first, i, length1, ' '), length1, '0')
      val start2 = skipChar(second, skipChar(second, j, length2, ' '), length2, '0')
      val end1 = skipDigits(first, start1, length1)
      val end2 = skipDigits(second, start2, length2)

      // numbers with more digits are always greater than shorter numbers
      val lengthDiff = (end1 - start1) - (end2 - start2)
      if (lengthDiff != 0) return lengthDiff

      // compare numbers with equal digit count
      val numberDiff = compareCharRange(first, second, start1, start2, end1)
      if (numberDiff != 0) return numberDiff

      // compare number length including leading spaces and zeroes
      val fullLengthDiff = (end1 - i) - (end2 - j)
      if (fullLengthDiff != 0) return fullLengthDiff

      // the numbers are the same; compare leading spaces and zeroes
      val leadingDiff = compareCharRange(first, second, i, j, start1)
      if (leadingDiff != 0) return leadingDiff

      i = end1 - 1
      j = end2 - 1
    } else if (likeFileNames) {
      // super natural comparison: '-' sorts before both '_' and other chars
      if (ch1 != ch2) {
        val diff =
          if (ch1 == '-' && ch2 != '_') {
            compareChars('_', ch2, ignoreCase)
          } else if (ch2 == '-' && ch1 != '_') {
            compareChars(ch1, '_', ignoreCase)
          } else {
            compareChars(ch1, ch2, ignoreCase)
          }
        if (diff != 0) return diff
      }
    } else {
      val diff = compareChars(ch1, ch2, ignoreCase)
      if (diff != 0) return diff
    }
    i++
    j++
  }

  // After the loop, the end of one of the strings might not have been reached if the other
  // string ends with a number and the strings are equal until the end of that number.
  if (i < length1) return 1
  if (j < length2) return -1
  if (length1 != length2) return length1 - length2

  // do case-sensitive compare if case-insensitive strings are equal
  return if (ignoreCase)
    naturalCompare(
      first,
      second,
      length1,
      length2,
      ignoreCase = false,
      likeFileNames = likeFileNames,
    )
  else 0
}

private fun compareCharRange(
  first: String,
  second: String,
  offset1: Int,
  offset2: Int,
  end1: Int,
): Int {
  var i = offset1
  var j = offset2
  while (i < end1) {
    val diff = first[i] - second[j]
    if (diff != 0) return diff
    i++
    j++
  }
  return 0
}

/**
 * Compare two characters, with transitivity fix for characters between ' ' and '0'. When one
 * character is space and the other is between ' ' and '0' (e.g. '#'), the space is considered
 * greater than the other character.
 */
private fun compareChars(ch1: Char, ch2: Char, ignoreCase: Boolean): Int {
  // transitivity fix, otherwise can fail when comparing strings with characters between ' ' and '0'
  // (e.g. '#')
  if (ch1 == ' ' && ch2 > ' ' && ch2 < '0') return 1
  if (ch2 == ' ' && ch1 > ' ' && ch1 < '0') return -1
  return compareCharWithCase(ch1, ch2, ignoreCase)
}

/**
 * `Strings.compare(char, char, boolean)` (Strings.java:46-67), as `String.equalsIgnoreCase`
 * compares.
 */
private fun compareCharWithCase(ch1: Char, ch2: Char, ignoreCase: Boolean): Int {
  val diff = ch1.code - ch2.code
  if (diff == 0 || !ignoreCase) return diff
  val upper1 = ch1.uppercaseChar()
  val upper2 = ch2.uppercaseChar()
  val upperDiff = upper1.code - upper2.code
  // Upper case alone is wrong for the Georgian alphabet, so a difference is taken in lower case.
  return if (upperDiff == 0) 0 else upper1.lowercaseChar().code - upper2.lowercaseChar().code
}

private fun isDecimalDigit(ch: Char): Boolean = ch in '0'..'9'

private fun skipDigits(s: String, start: Int, end: Int): Int {
  var position = start
  while (position < end && isDecimalDigit(s[position])) {
    position++
  }
  return position
}

private fun skipChar(s: String, start: Int, end: Int, c: Char): Int {
  var position = start
  while (position < end && s[position] == c) {
    position++
  }
  return position
}
