package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.BackgroundType
import com.jetbrains.rd.ide.model.DiffMarkerType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The change colours of `DiffDrawUtil` and `TextDiffTypeFactory` (diff-viewer.md, 05:13). */
class DiffMarksTest {
  private val editorBackground = 0xFF1E1F22
  private val modified = 0xFF2F3E5C
  private val inserted = 0xFF294436
  private val deletedForeground = 0xFF484A4A

  private val scheme =
    EditorScheme(
      "Test",
      listOf(
        mapOf(
          "TEXT" to TextStyle(foreground = 0xFFBCBEC4, background = editorBackground),
          "DIFF_MODIFIED" to TextStyle(background = modified),
          "DIFF_INSERTED" to TextStyle(background = inserted),
          "DIFF_DELETED" to TextStyle(foreground = deletedForeground, background = 0xFF484A4A),
        ),
      ),
      listOf(emptyMap()),
      emptyMap(),
    )

  /** Highlights in the markups they came in. */
  private fun marks(vararg marks: Pair<String, ClientSession.RawHighlight>) =
    DocumentMarks().apply { marks.forEach { (name, mark) -> markup(name)[mark.id] = mark } }

  private fun raw(id: Long, start: Int, end: Int, mark: DiffMark?) =
    ClientSession.RawHighlight(
      id,
      start,
      end,
      0,
      emptyList(),
      emptyList(),
      null,
      false,
      "Test",
      diffMark = mark,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/202
   *
   * Mix follows color util.
   */
  @Test
  fun mixFollowsColorUtil() {
    // Per channel: 0x29 + round(0.6 × (0x1E − 0x29)) = 0x22, and so on.
    assertEquals(0xFF222E2A, DiffMarks.mix(inserted, editorBackground, 0.6))
    assertEquals(inserted, DiffMarks.mix(inserted, editorBackground, 0.0))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/202
   *
   * Ignored color is the foreground else the mix.
   */
  @Test
  fun ignoredColorIsTheForegroundElseTheMix() {
    assertEquals(deletedForeground, DiffMarks.ignoredColor(0xFF484A4A, deletedForeground, 0))
    assertEquals(0xFF222E2A, DiffMarks.ignoredColor(inserted, null, editorBackground))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/202
   *
   * Block without inner mark has the full colour.
   */
  @Test
  fun blockWithoutInnerMarkHasTheFullColour() {
    val block = raw(1, 0, 10, DiffMark(DiffMarkerType.INSERTED, block = true))
    val highlight = DiffMarks.toHighlights(listOf(block), scheme).single()
    assertEquals(inserted, highlight.style.background)
    assertTrue(highlight.wholeLines)
    assertFalse(highlight.emptyBlock)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/202
   *
   * Block with inner mark has the ignored colour and the mark the full one.
   */
  @Test
  fun blockWithInnerMarkHasTheIgnoredColourAndTheMarkTheFullOne() {
    val block = raw(1, 0, 20, DiffMark(DiffMarkerType.MODIFIED, block = true))
    val inner = raw(2, 5, 9, DiffMark(DiffMarkerType.MODIFIED, block = false))
    // An inner mark of another block doesn't count.
    val otherBlock = raw(3, 30, 40, DiffMark(DiffMarkerType.MODIFIED, block = true))
    val (blockHighlight, innerHighlight, otherHighlight) =
      DiffMarks.toHighlights(listOf(block, inner, otherBlock), scheme)
    // 0x2F + round(0.6 × (0x1E − 0x2F)) = 0x25; 0x3E → 0x2B; 0x5C → 0x39.
    assertEquals(0xFF252B39, blockHighlight.style.background)
    assertEquals(modified, innerHighlight.style.background)
    assertFalse(innerHighlight.wholeLines)
    assertEquals(modified, otherHighlight.style.background)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/202
   *
   * Empty block is marked with the full colour.
   */
  @Test
  fun emptyBlockIsMarkedWithTheFullColour() {
    val empty = raw(1, 4, 4, DiffMark(DiffMarkerType.DELETED, block = true, emptyRange = true))
    val highlight = DiffMarks.toHighlights(listOf(empty), scheme).single()
    assertTrue(highlight.emptyBlock)
    assertEquals(0xFF484A4A, highlight.style.background)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/202
   *
   * Other highlights are unchanged.
   */
  @Test
  fun otherHighlightsAreUnchanged() {
    val plain = raw(1, 0, 3, null).copy(keyChains = listOf(listOf("DIFF_INSERTED")))
    val highlight = DiffMarks.toHighlights(listOf(plain), scheme).single()
    assertEquals(plain.toHighlight(scheme), highlight)
    assertFalse(highlight.wholeLines)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/166
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/202
   *
   * Tab gets no diff marks and each pane only its own.
   */
  @Test
  fun tabGetsNoDiffMarksAndEachPaneOnlyItsOwn() {
    val syntax = raw(1, 0, 7, null)
    val leftBlock = raw(2, 0, 7, DiffMark(DiffMarkerType.MODIFIED, block = true))
    val leftSyntax = raw(3, 0, 7, null)
    val rightBlock = raw(4, 0, 7, DiffMark(DiffMarkerType.MODIFIED, block = true))
    val entries =
      marks(
        "editor" to syntax,
        DiffMarks.source("kernel:left") to leftBlock,
        DiffMarks.source("kernel:left") to leftSyntax,
        DiffMarks.source("kernel:right") to rightBlock,
      )
    assertEquals("kernel:left", DiffMarks.sideKeyOf("diff:kernel:left"))
    assertEquals(null, DiffMarks.sideKeyOf("editor"))
    assertEquals(listOf(syntax), entries.inOrder(7) { DiffMarks.sideKeyOf(it) == null })
    // A side without a tab takes everything its markup holds, nothing from another side.
    assertEquals(
      listOf(leftBlock, leftSyntax),
      entries.inOrder(7) { DiffMarks.isOfSide(it, "kernel:left") },
    )
    // A side over a tab adds only its own diff marks.
    assertEquals(
      mapOf("kernel:left" to listOf(leftBlock), "kernel:right" to listOf(rightBlock)),
      DiffMarks.marksBySide(entries.bySide(7)),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/659
   *
   * An old revision's fields get their colour from the analysis, which the backend puts in the
   * document's markup, not in the side's.
   */
  @Test
  fun aSideWithoutATabShowsItsDocumentsMarkup() {
    val field = raw(1, 0, 7, null)
    val block = raw(2, 0, 7, DiffMark(DiffMarkerType.MODIFIED, block = true))
    val entries =
      marks(
        DiffMarks.DOCUMENT_SOURCE to field,
        DiffMarks.source("kernel:left") to block,
        DiffMarks.source("kernel:right") to raw(3, 0, 7, null),
      )
    assertEquals(listOf(field, block), entries.inOrder(7) { DiffMarks.isOfSide(it, "kernel:left") })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/608
   *
   * The Find window's preview adds its marked usage to the file's tab, not its syntax colours.
   */
  @Test
  fun aPreviewsMarkedUsageIsAMark() {
    val usage = raw(1, 0, 5, null).copy(keyChains = listOf(listOf("SEARCH_RESULT_ATTRIBUTES")))
    val syntax = raw(2, 0, 5, null).copy(keyChains = listOf(listOf("JAVA_KEYWORD")))
    val source = DiffMarks.source("kernel:preview")
    val entries = marks("editor" to syntax, source to usage, source to syntax)
    assertEquals(mapOf("kernel:preview" to listOf(usage)), DiffMarks.marksBySide(entries.bySide(7)))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/207
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/277
   *
   * Unified block colour follows its background type.
   */
  @Test
  fun unifiedBlockColourFollowsItsBackgroundType() {
    val ignored = DiffMarks.mix(inserted, editorBackground, 0.6)
    fun color(background: BackgroundType?, hasInnerMark: Boolean) =
      DiffMarks.blockColor(background, hasInnerMark, inserted, null, editorBackground)
    assertEquals(inserted, color(BackgroundType.DEFAULT, hasInnerMark = true))
    assertEquals(ignored, color(BackgroundType.IGNORED, hasInnerMark = false))
    assertEquals(null, color(BackgroundType.NONE, hasInnerMark = false))
    assertEquals(ignored, color(null, hasInnerMark = true))
    assertEquals(inserted, color(null, hasInnerMark = false))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/635
   *
   * In the gutter a block has the full colour, also when its text has the ignored one. A change
   * that isn't ticked for the commit has the ignored colour there, between two full lines.
   */
  @Test
  fun theGutterShowsWhetherAChangeIsIncluded() {
    val inner = raw(2, 5, 9, DiffMark(DiffMarkerType.MODIFIED, block = false))
    val included = raw(1, 0, 20, DiffMark(DiffMarkerType.MODIFIED, block = true))
    val excluded =
      included.copy(
        diffMark =
          included.diffMark?.copy(
            gutterBackground = BackgroundType.IGNORED,
            hasGutterBorder = true,
          ),
      )
    val shown = DiffMarks.toHighlights(listOf(included, inner), scheme).first()
    assertEquals(modified, shown.gutterBackground)
    assertEquals(null, shown.gutterBorder)
    val left = DiffMarks.toHighlights(listOf(excluded, inner), scheme).first()
    assertEquals(0xFF252B39, left.gutterBackground)
    assertEquals(modified, left.gutterBorder)
  }
}
