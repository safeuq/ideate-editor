package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class CompletionTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/605
   *
   * "n" opened the list, "qxw" left nothing in it, but the completion stayed open. The backend
   * analyses nothing during a completion, so the unknown name never turned red.
   */
  @Test
  fun anAutopopupWithNothingToOfferCloses() {
    fun item(name: String, worthShowing: Boolean = false) =
      LookupItem(name, name, name, "", "", null, false, false, worthShowing = worthShowing)
    fun meaningless(text: String, prefix: String, vararg items: LookupItem) =
      autopopupIsMeaningless(items.toList(), text, text.length, prefix)

    assertEquals(true, meaningless("total + nqxw", "nqxw"))
    assertEquals(true, meaningless("1 + total", "total", item("total")))
    assertEquals(false, meaningless("1 + total", "total", item("total"), item("totalCount")))
    assertEquals(false, meaningless("1 + tot", "tot", item("total")))
    assertEquals(false, meaningless("1 + total", "total", item("total", worthShowing = true)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/384
   *
   * Camel humps match like the recorded popup.
   */
  @Test
  fun camelHumpsMatchLikeTheRecordedPopup() {
    // Recorded for the prefix "gre": greeting, getRegistry and getReceiver were all offered.
    assertEquals(setOf(0, 1, 2), matchedIndices("gre", "greeting"))
    assertEquals(setOf(0, 3, 4), matchedIndices("gre", "getRegistry"))
    assertEquals(setOf(0, 3, 4), matchedIndices("gre", "getReceiver"))
    assertNull(matchedIndices("gx", "greeting"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/184
   *
   * Matches as IntelliJ's completion does.
   */
  @Test
  fun matchesAsIntelliJsCompletionDoes() {
    // CamelHumpMatcher's defaults: middle matching; a case-insensitive item also matches
    // ignoring case.
    assertEquals(setOf(1, 2), matchedIndices("re", "greeting"))
    assertEquals(setOf(0, 1, 2), matchedIndices("Gre", "greeting"))
    assertEquals(setOf(0, 1, 2), matchedIndices("gre", "Greeting"))
    assertEquals(setOf(0, 1, 6, 7), matchedIndices("StBu", "StringBuilder"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/384
   *
   * Icon id blob holds the icon path.
   */
  @Test
  fun iconIdBlobHoldsTheIconPath() {
    // `presentation.icon.serializedValue` of the recorded item "greeting".
    val blob =
      "Pj1d3rHk9q2MAAAAPQAAAAAAAAABKV1/a6Mo6e13AAAAAQAAAAguMPjbbDkRZwAAABUBAAAAAAAAGAAAAGUAeABwAHUAaQAvAGYAaQBsAGUAVAB5AHAAZQBzAC8AagBhAHYAYQAuAHMAdgBnAAEMAAAAYwBvAG0ALgBpAG4AdABlAGwAbABpAGoAABAAAAAQAAAAAAAAAAAAAAAAAAAAAA=="
    assertEquals(
      "expui/fileTypes/java.svg",
      iconPath(buildJsonObject { put("serializedValue", blob) }),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/243
   *
   * A deferred icon blob gives its id, so the real icon sent on `deferredIconReady` replaces the
   * base icon (the Java file icon on the first completion after a backend start).
   */
  @Test
  fun aDeferredIconBlobGivesItsId() {
    // `presentation.icon.serializedValue` of "total", recorded from JetBrains Client: base icon
    // java.svg; the backend sent `deferredIconReady(id = 82)` with expui/nodes/variable.svg.
    val total =
      "Pj1d3rHk9q2MAAAAUgAAAAAAAAABKV1/a6Mo6e13AAAAAQAAAAguMPjbbDkRZwAAAGAAAAAAAAAAGAAAAGUAeABwAHUAaQAvAGYAaQBsAGUAVAB5AHAAZQBzAC8AagBhAHYAYQAuAHMAdgBnAAEMAAAAYwBvAG0ALgBpAG4AdABlAGwAbABpAGoAABAAAAAQAAAAAAAAAAAAAAAAAAAAAA=="
    assertEquals(82L, deferredIconId(buildJsonObject { put("serializedValue", total) }))
    assertEquals(
      "expui/fileTypes/java.svg",
      iconPath(buildJsonObject { put("serializedValue", total) }),
    )
    // A colorized icon is not deferred.
    val colorized =
      "cCnOMArcPva7AAAAvAOFVCcLAgAQAAAA1gAAAE0AAABbAAAA/wAAAAguMPjbbDkRkwAAAOYBAAAAAAAALgAAAGUAeABwAHUAaQAvAGcAZQBuAGUAcgBhAGwALwBpAG4AcwBwAGUAYwB0AGkAbwBuAHMALwBpAG4AcwBwAGUAYwB0AGkAbwBuAHMARQByAHIAbwByAC4AcwB2AGcAAQwAAABjAG8AbQAuAGkAbgB0AGUAbABsAGkAagAAEAAAABAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    assertNull(deferredIconId(buildJsonObject { put("serializedValue", colorized) }))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * Colorized icon blob keeps its tint.
   */
  @Test
  fun colorizedIconBlobKeepsItsTint() {
    // `problemDto.icon.serializedValue` of a build error in Project Errors: IntelliJ's
    // `HighlightDisplayLevel.ERROR` icon, a white shape tinted 214, 77, 91.
    val blob =
      "cCnOMArcPva7AAAAvAOFVCcLAgAQAAAA1gAAAE0AAABbAAAA/wAAAAguMPjbbDkRkwAAAOYBAAAAAAAALgAAAGUAeABwAHUAaQAvAGcAZQBuAGUAcgBhAGwALwBpAG4AcwBwAGUAYwB0AGkAbwBuAHMALwBpAG4AcwBwAGUAYwB0AGkAbwBuAHMARQByAHIAbwByAC4AcwB2AGcAAQwAAABjAG8AbQAuAGkAbgB0AGUAbABsAGkAagAAEAAAABAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    assertEquals(
      "colorize/D64D5B/expui/general/inspections/inspectionsError.svg",
      iconPath(buildJsonObject { put("serializedValue", blob) }),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/41
   *
   * Backspace in the lookup truncates the typed characters, restarts past them, and closes the
   * popup once the caret reaches the prefix's start.
   */
  @Test
  fun backspaceFollowsIntellijsLookup() {
    // Popup opened after "p", then "svm" typed into it.
    assertEquals(
      BackspaceInLookup.TRUNCATE,
      backspaceInLookup(prefixLength = 4, typedSinceOpen = 3),
    )
    assertEquals(
      BackspaceInLookup.TRUNCATE,
      backspaceInLookup(prefixLength = 2, typedSinceOpen = 1),
    )
    assertEquals(BackspaceInLookup.HIDE, backspaceInLookup(prefixLength = 1, typedSinceOpen = 0))
    // Ctrl+Space after "psvm".
    assertEquals(BackspaceInLookup.RESTART, backspaceInLookup(prefixLength = 4, typedSinceOpen = 0))
    // Popup opened on an empty prefix (after a '.').
    assertEquals(BackspaceInLookup.HIDE, backspaceInLookup(prefixLength = 0, typedSinceOpen = 0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/372
   *
   * Char filter result identifier characters add to prefix.
   */
  @Test
  fun charFilterResultIdentifierCharactersAddToPrefix() {
    assertEquals(CharFilterResult.ADD_TO_PREFIX, charFilterResult('a'))
    assertEquals(CharFilterResult.ADD_TO_PREFIX, charFilterResult('_'))
    assertEquals(CharFilterResult.ADD_TO_PREFIX, charFilterResult('1'))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/372
   *
   * Char filter result finish characters select and finish.
   */
  @Test
  fun charFilterResultFinishCharactersSelectAndFinish() {
    assertEquals(CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP, charFilterResult('.'))
    assertEquals(CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP, charFilterResult(','))
    assertEquals(CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP, charFilterResult(';'))
    assertEquals(CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP, charFilterResult('='))
    assertEquals(CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP, charFilterResult(' '))
    assertEquals(CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP, charFilterResult(':'))
    assertEquals(CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP, charFilterResult('('))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/372
   *
   * Char filter result hyphen with matches add to prefix.
   */
  @Test
  fun charFilterResultHyphenWithMatchesAddToPrefix() {
    assertEquals(CharFilterResult.ADD_TO_PREFIX, charFilterResult('-', minusMatches = { true }))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/372
   *
   * Char filter result hyphen without matches hides.
   */
  @Test
  fun charFilterResultHyphenWithoutMatchesHides() {
    assertEquals(CharFilterResult.HIDE_LOOKUP, charFilterResult('-', minusMatches = { false }))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/372
   *
   * Char filter result other characters hide lookup.
   */
  @Test
  fun charFilterResultOtherCharactersHideLookup() {
    assertEquals(CharFilterResult.HIDE_LOOKUP, charFilterResult(')'))
    assertEquals(CharFilterResult.HIDE_LOOKUP, charFilterResult('+'))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/372
   *
   * A finish character in a focused popup is left to the backend.
   */
  @Test
  fun aFinishCharacterInAFocusedPopupIsLeftToTheBackend() {
    val finish = CharFilterResult.SELECT_ITEM_AND_FINISH_LOOKUP
    assertEquals(
      TypedInLookup.LEAVE_TO_BACKEND,
      typedInLookup(finish, focused = true, hasSelection = true),
    )
    assertEquals(TypedInLookup.CANCEL, typedInLookup(finish, focused = false, hasSelection = true))
    assertEquals(TypedInLookup.CANCEL, typedInLookup(finish, focused = true, hasSelection = false))
    assertEquals(
      TypedInLookup.CANCEL,
      typedInLookup(CharFilterResult.HIDE_LOOKUP, focused = true, hasSelection = true),
    )
    assertEquals(
      TypedInLookup.ADD_TO_PREFIX,
      typedInLookup(CharFilterResult.ADD_TO_PREFIX, focused = false, hasSelection = false),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/267
   *
   * An rd `ColorizedIconModel` keeps its tint, as the serialized blob does.
   */
  @Test
  fun aColorizedIconModelKeepsItsTint() {
    assertEquals(
      listOf("colorize/D64D5B/expui/general/inspections/inspectionsError.svg"),
      tinted(
        com.jetbrains.rd.ide.model.RgbaColor(214, 77, 91, 255),
        listOf("expui/general/inspections/inspectionsError.svg"),
      ),
    )
  }
}
