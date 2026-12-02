package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditorSearchTest {
  private fun ranges(text: String, options: FindOptions) =
    (findAll(text, options) as FindResult.Matches).ranges

  @Test
  fun plainIgnoresCaseUnlessMatchCase() {
    assertEquals(listOf(0..2, 4..6), ranges("Foo foo", FindOptions("foo")))
    assertEquals(listOf(4..6), ranges("Foo foo", FindOptions("foo", matchCase = true)))
  }

  @Test
  fun wholeWordsSkipsPartsOfIdentifiers() {
    assertEquals(listOf(0..2), ranges("foo foobar _foo", FindOptions("foo", wholeWords = true)))
    assertEquals(listOf(0..2, 4..6, 12..14), ranges("foo foobar _foo", FindOptions("foo")))
  }

  @Test
  fun overlappingMatchesContinueAfterTheMatch() {
    assertEquals(listOf(0..1, 2..3), ranges("aaaa", FindOptions("aa")))
  }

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

  @Test
  fun regexSkipsEmptyMatches() {
    assertEquals(listOf(1..1), ranges("abc", FindOptions("b*", regex = true)))
  }

  @Test
  fun badRegexIsBadPattern() {
    assertTrue(findAll("abc", FindOptions("(", regex = true)) is FindResult.BadPattern)
  }

  @Test
  fun emptyQueryFindsNothing() {
    assertEquals(emptyList(), ranges("abc", FindOptions("")))
    assertEquals(emptyList(), ranges("abc", FindOptions("", regex = true)))
  }

  @Test
  fun currentIndexWrapsToTheFirst() {
    val matches = listOf(0..1, 5..6, 10..11)
    assertEquals(1, currentIndex(matches, 3))
    assertEquals(1, currentIndex(matches, 5))
    assertEquals(0, currentIndex(matches, 11))
    assertEquals(0, currentIndex(emptyList(), 0))
  }

  @Test
  fun openQueryIsTheOneLineSelectionElseTheLastQuery() {
    assertEquals("String", findBarOpenQuery("String", "last"))
    assertEquals("last", findBarOpenQuery("a\nb", "last"))
    assertEquals("last", findBarOpenQuery("", "last"))
  }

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
}
