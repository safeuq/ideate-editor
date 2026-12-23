package io.github.safeuq.ideate.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * The find bar's replacement rules, ported from IntelliJ 263.7307.200 (docs/feature-parity-plan.md,
 * addendum "what Replace sends"): FindManagerBase.getStringToReplace with RegExReplacementBuilder
 * and PreserveCaseUtil.applyCase, OptimizedTextReplacement's trimming, and FindUtil.doReplace's
 * Replace All text and caret.
 */
class EditorReplaceTest {
  /** The first match of [query] in [text] replaced as the bar's Replace would. */
  private fun replaceFirst(
    text: String,
    query: String,
    replace: String,
    regex: Boolean = false,
    preserveCase: Boolean = false,
  ): String {
    val options = FindOptions(query, regex = regex)
    val range = assertIs<FindResult.Matches>(findAll(text, options)).ranges.first()
    val replacement =
      assertIs<Replacement.Text>(replacementFor(text, range, options, replace, preserveCase))
    return text.replaceRange(range, replacement.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Plain replacement is taken as it is.
   */
  @Test
  fun plainReplacementIsTakenAsItIs() = assertEquals("a $1 c", replaceFirst("a b c", "b", "$1"))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Regex groups.
   */
  @Test
  fun regexGroups() = assertEquals("b=a", replaceFirst("a=b", "(\\w)=(\\w)", "$2=$1", regex = true))

  // FindManagerTest.doTestRegexpReplace cases.
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Regex case escapes.
   */
  @Test
  fun regexCaseEscapes() {
    assertEquals("SoMETHING", replaceFirst("SOMETHING", "ome", "\\l$0", regex = true))
    assertEquals("sOmething", replaceFirst("something", "ome", "\\u$0", regex = true))
    assertEquals("SomeTHING", replaceFirst("SOMETHING", "ome", "\\L$0\\E", regex = true))
    assertEquals("sOMEthing", replaceFirst("something", "ome", "\\U$0\\E", regex = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Regex character escapes.
   */
  @Test
  fun regexCharacterEscapes() =
    assertEquals("a\nb\tc", replaceFirst("a,b;c", ",(b);", "\\n$1\\t", regex = true))

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * A missing group is malformed.
   */
  @Test
  fun aMissingGroupIsMalformed() {
    val options = FindOptions("(a)", regex = true)
    assertIs<Replacement.Malformed>(replacementFor("a", 0..0, options, "$2", preserveCase = false))
  }

  // PreserveCaseUtilTest.applyCase cases (port the rest of that test's applyCase lines too).
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Preserve case follows the found words.
   */
  @Test
  fun preserveCaseFollowsTheFoundWords() {
    assertEquals("Foo x", replaceFirst("Bar x", "bar", "foo", preserveCase = true))
    assertEquals("FOO x", replaceFirst("BAR x", "bar", "foo", preserveCase = true))
    assertEquals("fooBar x", replaceFirst("bar x", "bar", "fooBar", preserveCase = true))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * A change is trimmed to what differs.
   */
  @Test
  fun aChangeIsTrimmedToWhatDiffers() {
    assertEquals(TextChange(5, "r", "z"), trimmedChange("fooBar", 0, 6, "fooBaz"))
    assertEquals(TextChange(0, "foo", "baz"), trimmedChange("foo bar", 0, 3, "baz"))
    assertEquals(TextChange(1, "X", ""), trimmedChange("aXa", 0, 3, "aa"))
    assertNull(trimmedChange("abc", 0, 3, "abc"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Replace all builds the text and moves the caret after the last replacement.
   */
  @Test
  fun replaceAllBuildsTheTextAndMovesTheCaretAfterTheLastReplacement() {
    val replacements = listOf(0..0 to "bb", 2..2 to "bb", 4..4 to "bb")
    assertEquals(
      ReplaceAllResult("bb.bb.bb", caret = 8, count = 3),
      replaceAll("a.a.a", replacements, caret = 5),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * Every applyCase assertion of PreserveCaseUtilTest.testApplyCase (java-tests, :48-96).
   */
  @Test
  fun applyCaseCasesFromIntelliJ() {
    // the same tests as the replaceWithCaseRespect ones, through applyCase
    assertEquals("Foo", applyCase("Bar", "foo"))
    assertEquals("foo", applyCase("bar", "foo"))
    assertEquals("FOO", applyCase("BAR", "foo"))
    assertEquals("Foo", applyCase("Bar", "Foo"))
    assertEquals("foo", applyCase("bar", "Foo"))
    assertEquals("FOO", applyCase("BAR", "Foo"))
    assertEquals("Foo", applyCase("Bar", "FOO"))
    assertEquals("foo", applyCase("bar", "FOO"))
    assertEquals("FOO", applyCase("BAR", "FOO"))
    assertEquals("FooBar", applyCase("Bar", "fooBar"))
    assertEquals("fooBar", applyCase("bar", "fooBar"))
    assertEquals("def1", applyCase("abc1", "DEF1"))
    assertEquals("Def1", applyCase("Abc1", "DEF1"))
    assertEquals("DEF1", applyCase("ABC1", "DEF1"))
    assertEquals("abc", applyCase("a1", "abc"))
    assertEquals("ABC", applyCase("A1", "abc"))
    assertEquals("report", applyCase("display preferences", "Report"))
    assertEquals("REPORT", applyCase("DISPLAY PREFERENCES", "Report"))
    assertEquals("report", applyCase("display Preferences", "Report"))
    assertEquals("Report", applyCase("Display preferences", "Report"))
    assertEquals("MYTEST", applyCase("USERCODE", "MyTest"))
    assertEquals("MyTest", applyCase("UserCode", "MyTest"))
    assertEquals("myTest", applyCase("userCode", "MyTest"))

    // cases not supported by replaceWithCaseRespect()
    assertEquals("display preferences", applyCase("report", "display preferences"))
    assertEquals("DISPLAY PREFERENCES", applyCase("REPORT", "display preferences"))
    assertEquals("Display Preferences", applyCase("Report", "display preferences"))
    assertEquals("Program_Lead_Id", applyCase("Project_Lead_Id", "PROGRAM_LEAD_ID"))
    assertEquals("sun_shine", applyCase("niceWeather", "SUN_SHINE"))
    assertEquals("sun_shine", applyCase("niceweather", "SUN_SHINE"))
    assertEquals("do nothing", applyCase("111", "do nothing"))
    assertEquals("Do Nothing", applyCase("111", "Do Nothing"))
    assertEquals("DO NOTHING", applyCase("111", "DO NOTHING"))
    assertEquals("222", applyCase("111", "222"))
    assertEquals("String_Test", applyCase("Test_String", "string_test"))
    assertEquals("_Case", applyCase("Case", "_case"))
    assertEquals("control.searchControl", applyCase("control.search", "control.SearchControl"))
    assertEquals("control.SearchControl", applyCase("control.Search", "control.SearchControl"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/259
   *
   * An excluded match stays excluded while the text around it changes, as its RangeMarker does.
   */
  @Test
  fun excludedMatchesMoveWithTheText() {
    val excluded = setOf(0..2, 8..10)
    assertEquals(setOf(0..2, 10..12), movedRanges(excluded, "foo bar foo", "foo barXY foo"))
    assertEquals(setOf(8..10), movedRanges(excluded, "foo bar foo", "fxo bar foo"))
    assertEquals(setOf(5..7), movedRanges(setOf(8..10), "foo foo foo", "foo  foo"))
    assertEquals(excluded, movedRanges(excluded, "foo bar foo", "foo bar foo"))
  }
}
