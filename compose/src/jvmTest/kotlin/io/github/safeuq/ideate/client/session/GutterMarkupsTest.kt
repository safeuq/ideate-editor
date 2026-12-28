package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.lifetime.isAlive
import com.jetbrains.rd.util.reactive.Signal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class GutterMarkupsTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/326
   *
   * Same id from two sources keeps both.
   */
  @Test
  fun sameIdFromTwoSourcesKeepsBoth() {
    val markups = GutterMarkups<String>()
    markups.put("document", 7, "document markup")
    markups.put("editor", 7, "editor markup")
    assertEquals("document markup", markups["document:7"])
    assertEquals("editor markup", markups["editor:7"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1015
   *
   * A closed document's marks go, those of another document stay: both have the same source.
   */
  @Test
  fun removeMarkupLeavesOtherDocumentsMarks() {
    val markups = GutterMarkups<String>()
    markups.put("document", 7, "one document's markup")
    markups.put("document", 8, "another document's markup")
    markups.removeMarkup("one document's markup")
    assertNull(markups["document:7"])
    assertEquals("another document's markup", markups["document:8"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/326
   *
   * Remove markup drops all of its entries and no other's.
   */
  @Test
  fun removeMarkupDropsOnlyItsEntries() {
    val markups = GutterMarkups<String>()
    markups.put("document", 7, "document markup")
    markups.put("editor", 7, "editor markup")
    markups.put("editor", 8, "editor markup")
    markups.removeMarkup("editor markup")
    assertEquals("document markup", markups["document:7"])
    assertNull(markups["editor:7"])
    assertNull(markups["editor:8"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/326
   *
   * Advise once ends the call after the first answer.
   */
  @Test
  fun adviseOnceEndsTheCallAfterTheFirstAnswer() {
    val signal = Signal<String>()
    val answers = mutableListOf<String>()
    lateinit var call: Lifetime
    adviseOnce(Lifetime.Eternal, { lifetime -> signal.also { call = lifetime } }) { answers += it }
    signal.fire("first")
    signal.fire("second")
    assertEquals(listOf("first"), answers)
    assertFalse(call.isAlive)
  }
}
