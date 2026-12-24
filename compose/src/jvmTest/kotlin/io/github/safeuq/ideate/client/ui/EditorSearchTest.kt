package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditorSearchTest {
  private fun ranges(text: String, options: FindOptions) =
    (findAll(text, options) as FindResult.Matches).ranges

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Plain ignores case unless match case.
   */
  @Test
  fun plainIgnoresCaseUnlessMatchCase() {
    assertEquals(listOf(0..2, 4..6), ranges("Foo foo", FindOptions("foo")))
    assertEquals(listOf(4..6), ranges("Foo foo", FindOptions("foo", matchCase = true)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Whole words skips parts of identifiers.
   */
  @Test
  fun wholeWordsSkipsPartsOfIdentifiers() {
    assertEquals(listOf(0..2), ranges("foo foobar _foo", FindOptions("foo", wholeWords = true)))
    assertEquals(listOf(0..2, 4..6, 12..14), ranges("foo foobar _foo", FindOptions("foo")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Overlapping matches continue after the match.
   */
  @Test
  fun overlappingMatchesContinueAfterTheMatch() {
    assertEquals(listOf(0..1, 2..3), ranges("aaaa", FindOptions("aa")))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Regex with groups and line anchors.
   */
  @Test
  fun regexWithGroupsAndLineAnchors() {
    val text = "int a;\nlong b;\nint c;"
    assertEquals(listOf(0..5, 15..20), ranges(text, FindOptions("^(int) (\\w);$", regex = true)))
    assertEquals(listOf(0..2), ranges("Sys Sys", FindOptions("^S.s", regex = true)))
    assertEquals(
      emptyList(),
      ranges("Sys", FindOptions("sys", matchCase = true, regex = true)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Regex skips empty matches.
   */
  @Test
  fun regexSkipsEmptyMatches() {
    assertEquals(listOf(1..1), ranges("abc", FindOptions("b*", regex = true)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Bad regex is bad pattern.
   */
  @Test
  fun badRegexIsBadPattern() {
    assertTrue(findAll("abc", FindOptions("(", regex = true)) is FindResult.BadPattern)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Empty query finds nothing.
   */
  @Test
  fun emptyQueryFindsNothing() {
    assertEquals(emptyList(), ranges("abc", FindOptions("")))
    assertEquals(emptyList(), ranges("abc", FindOptions("", regex = true)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/586
   *
   * After a search the current match is the one that touches the old one, else the next from the
   * caret, else the first.
   */
  @Test
  fun theCurrentMatchStaysAfterASearch() {
    val matches = listOf(0..2, 10..12, 20..22)
    assertEquals(10..12, currentAfterSearch(matches, 10..15, 0))
    assertEquals(10..12, currentAfterSearch(matches, 11..11, 0))
    assertEquals(20..22, currentAfterSearch(matches, 15..17, 14))
    assertEquals(0..2, currentAfterSearch(matches, 30..32, 33))
    assertEquals(10..12, currentAfterSearch(matches, null, 13))
    assertEquals(null, currentAfterSearch(emptyList(), 0..2, 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Current index wraps to the first.
   */
  @Test
  fun currentIndexWrapsToTheFirst() {
    val matches = listOf(0..1, 5..6, 10..11)
    assertEquals(1, currentIndex(matches, 3))
    assertEquals(1, currentIndex(matches, 5))
    assertEquals(0, currentIndex(matches, 11))
    assertEquals(0, currentIndex(emptyList(), 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Open query is the one line selection else the last query.
   */
  @Test
  fun openQueryIsTheOneLineSelectionElseTheLastQuery() {
    assertEquals("String", findBarOpenQuery("String", "last"))
    assertEquals("last", findBarOpenQuery("a\nb", "last"))
    assertEquals("last", findBarOpenQuery("", "last"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Sideways scroll shows amatch off to the side.
   */
  @Test
  fun sidewaysScrollShowsAMatchOffToTheSide() {
    // Shown already: no scroll.
    assertEquals(0f, sidewaysScrollToShow(0f, 100f, 140f, 500f, 1000f))
    // Past the right edge: just far enough that its end is at the edge.
    assertEquals(140f, sidewaysScrollToShow(0f, 600f, 640f, 500f, 1000f))
    // Left of the view: its start at the left edge.
    assertEquals(100f, sidewaysScrollToShow(300f, 100f, 140f, 500f, 1000f))
    // Never past the end of the scroll.
    assertEquals(50f, sidewaysScrollToShow(0f, 600f, 640f, 500f, 50f))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Search Scope and Search In Selection: a string with an escape is one literal of three tokens.
   */
  @Test
  fun theScopeLeavesItsMatches() {
    val text = "a // a\n\"a\\na\" a"
    val all = ranges(text, FindOptions("a"))
    assertEquals(listOf(0..0, 5..5, 8..8, 11..11, 14..14), all)
    val comments = listOf(2..5)
    val strings = joinedRanges(listOf(11..12, 7..8, 9..10))
    assertEquals(listOf(7..12), strings)
    fun left(context: SearchContext, selection: IntRange? = null) =
      matchesInScope(all, context, comments, strings, selection).map { it.first }
    assertEquals(listOf(0, 5, 8, 11, 14), left(SearchContext.ANYWHERE))
    assertEquals(listOf(5), left(SearchContext.IN_COMMENTS))
    assertEquals(listOf(8, 11), left(SearchContext.IN_STRING_LITERALS))
    assertEquals(listOf(0, 8, 11, 14), left(SearchContext.EXCEPT_COMMENTS))
    assertEquals(listOf(0, 5, 14), left(SearchContext.EXCEPT_STRING_LITERALS))
    assertEquals(listOf(0, 14), left(SearchContext.EXCEPT_COMMENTS_AND_STRING_LITERALS))
    assertEquals(listOf(5, 8), left(SearchContext.ANYWHERE, 4..10))
    assertEquals(emptyList(), left(SearchContext.ANYWHERE, 4 until 4), "no selection")
  }
}
