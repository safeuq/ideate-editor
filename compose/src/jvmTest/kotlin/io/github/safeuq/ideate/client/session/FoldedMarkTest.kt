package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.highlighterRegistration.HighlighterProperties
import com.jetbrains.ide.model.highlighterRegistration.IdeaTextAttributesKey
import com.jetbrains.rd.ide.model.DefaultHighlighterModel
import com.jetbrains.rd.ide.model.HighlighterElement
import com.jetbrains.rd.ide.model.HighlighterModel
import com.jetbrains.rd.ide.model.OccurrenceHighlighterModel
import com.jetbrains.rd.ide.model.RdDocumentVersion
import kotlin.test.Test
import kotlin.test.assertEquals

class FoldedMarkTest {
  private val version = RdDocumentVersion(0, VersionHashes.reset("text"))
  private val notFolded = HighlighterProperties("", "", false, false, false, false)

  private fun shows(model: HighlighterModel) =
    with(ClientSession) { HighlighterElement(model, emptyList()).toRaw() }.visibleIfFolded

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1127
   *
   * What the caret is on shows its usages in a folded part, though the backend sends no mark as
   * such; a warning doesn't.
   */
  @Test
  fun theCaretsUsagesShowInAFoldedPart() {
    fun mark(key: String) =
      DefaultHighlighterModel(
        null,
        false,
        null,
        false,
        false,
        5500,
        true,
        version,
        false,
        false,
        false,
        null,
        IdeaTextAttributesKey(fallback = null, externalName = key),
        1,
        notFolded,
        0,
        4,
      )
    assertEquals(
      listOf(true, true, false),
      listOf(
          "IDENTIFIER_UNDER_CARET_ATTRIBUTES",
          "WRITE_IDENTIFIER_UNDER_CARET_ATTRIBUTES",
          "WARNING_ATTRIBUTES",
        )
        .map { shows(mark(it)) },
    )
    assertEquals(
      true,
      shows(
        OccurrenceHighlighterModel(
          0,
          5500,
          true,
          version,
          false,
          false,
          false,
          null,
          null,
          1,
          notFolded,
          0,
          4,
        ),
      ),
    )
  }
}
