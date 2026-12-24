package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.CodeVisionAnchorKind
import com.jetbrains.rd.ide.model.CodeVisionProviderModel
import com.jetbrains.rd.ide.model.CodeVisionRelativeOrdering
import com.jetbrains.rd.ide.model.CodeVisionRelativeOrderingAfter
import com.jetbrains.rd.ide.model.CodeVisionRelativeOrderingBefore
import com.jetbrains.rd.ide.model.CodeVisionRelativeOrderingFirst
import kotlin.test.Test
import kotlin.test.assertEquals

class CodeVisionsTest {
  private fun provider(anchor: CodeVisionAnchorKind, vararg order: CodeVisionRelativeOrdering) =
    CodeVisionProviderModel("name", order.toList(), anchor, "group of $anchor", false)

  private fun entry(id: String) =
    Highlight(0, 0, 0, 0, TextStyle(), codeVision = CodeVisionEntry(id, id))

  /**
   * Usages, inheritors and the author stand in the providers' order, not in the one the backend
   * happens to send them in.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612
   */
  @Test
  fun theEntriesStandInTheProvidersOrder() {
    val sorted =
      CodeVisionLayout.sortedIds(
        listOf(
          "author" to listOf(CodeVisionRelativeOrderingAfter("inheritors")),
          "inheritors" to emptyList(),
          "usages" to listOf(CodeVisionRelativeOrderingBefore("inheritors")),
          "problems" to listOf(CodeVisionRelativeOrderingFirst()),
        ),
      )
    assertEquals(listOf("problems", "usages", "inheritors", "author"), sorted)
  }

  /**
   * An entry's place is the one chosen for its group, else its provider's, else the standard one;
   * only so many of a line show.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/612
   */
  @Test
  fun anEntryStandsAboveOrAfterTheLineAsTheSettingsSay() {
    val providers =
      mapOf(
        "own" to provider(CodeVisionAnchorKind.Right),
        "standard" to provider(CodeVisionAnchorKind.Default),
        "chosen" to provider(CodeVisionAnchorKind.Top),
      )
    fun layout(standard: CodeVisionAnchorKind) =
      CodeVisionLayout.of(
        providers,
        mapOf(
          "group of Top" to CodeVisionAnchorKind.Right,
          "group of Right" to CodeVisionAnchorKind.Default,
        ),
        standard,
        mostAbove = 1,
        mostAfterLine = 5,
      )
    assertEquals(setOf("own", "chosen"), layout(CodeVisionAnchorKind.Top).afterLine)
    assertEquals(providers.keys, layout(CodeVisionAnchorKind.Right).afterLine)
    val (above, after) =
      layout(CodeVisionAnchorKind.Top)
        .ofLine(listOf(entry("standard"), entry("own"), entry("unknown")))
    assertEquals(1, above.size)
    assertEquals(listOf("own"), after.map { it.codeVision?.providerId })
  }
}
