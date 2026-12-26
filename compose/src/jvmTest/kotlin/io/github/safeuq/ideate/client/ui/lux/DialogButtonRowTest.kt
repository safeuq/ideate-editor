package io.github.safeuq.ideate.client.ui.lux

import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The bottom row of Update Project as the backend painted it on 2026-12-26: 594 by 136. */
class DialogButtonRowTest {
  private fun button(left: Float, right: Float, default: Boolean = false, text: String = "") =
    Rect(left, 94f, right, 128f).let { Painted(it, DialogCell(it, default, text = text)) }

  private val ok = button(504f, 582f, default = true, "OK")
  private val cancel = button(420f, 498f, text = "Cancel")
  private val reset = button(194f, 400f, text = "Reset")
  private val checkBox = Painted(Rect(40f, 99f, 174f, 123f))

  /** Bug: https://github.com/safeuq/ideate-editor/issues/908 */
  @Test
  fun resetGoesBehindTheArrowLeftOfCancel() {
    val row = assertNotNull(dialogRow(listOf(ok, cancel, reset, checkBox), 594f, 136f, 529f))
    assertEquals(listOf("Reset"), row.hidden.map { it.text })
    assertEquals(listOf(355f, 439f), row.pieces.map { it.left })
    assertEquals(315f, row.arrowLeft)
    assertEquals(174f, row.rest.right)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/908 */
  @Test
  fun nothingIsHiddenWithRoomForAllButtons() {
    val row = assertNotNull(dialogRow(listOf(ok, cancel, reset, checkBox), 594f, 136f, 590f))
    assertEquals(emptyList(), row.hidden)
    assertEquals(null, row.arrowLeft)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/908 */
  @Test
  fun anUnknownRowStaysAsItIs() {
    val list = Painted(Rect(0f, 20f, 500f, 110f))
    assertNull(dialogRow(listOf(ok, cancel, list), 594f, 136f, 529f))
    assertNull(dialogRow(listOf(cancel, reset), 594f, 136f, 529f))
    assertNull(dialogRow(listOf(checkBox), 594f, 136f, 529f))
    assertNull(dialogRow(listOf(ok, cancel, reset, checkBox), 594f, 136f, 300f))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/908 */
  @Test
  fun aButtonsStateIsReadFromItsColours() {
    val buttons = LuxButtons()
    val clip = Rect(194f, 94f, 400f, 128f)
    val drawn = Rect(197f, 97f, 397f, 125f)
    buttons.painted(LuxButtons.Kind.BACKGROUND, clip, clip, "Button.background")
    buttons.painted(LuxButtons.Kind.ROUND, drawn, clip, "Button.startBackground")
    buttons.painted(LuxButtons.Kind.TEXT, Rect(211f, 106f, 383f, 119f), clip, null, "Reset")
    buttons.painted(LuxButtons.Kind.SHAPE, drawn.inflate(1f), clip, "Component.focusColor")
    buttons.publish()
    assertEquals(
      listOf(DialogCell(clip, focused = true, text = "Reset")),
      buttons.shown.map { it.button },
    )
  }

  /**
   * Push, laid out 512 wide after 800: its button with an arrow is three pieces, and the wider
   * layout's are still known.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   */
  @Test
  fun aButtonWithAnArrowIsOnePiece() {
    val push =
      listOf(button(391f, 462f, true, "Push"), button(462f, 476f, true), button(476f, 500f, true))
    val old = button(679f, 750f, default = true)
    val row =
      assertNotNull(
        dialogRow(push + button(307f, 385f, text = "Cancel") + old, 512f, 136f, 512f),
      )
    assertEquals(listOf(307f, 391f), row.pieces.map { it.left })
  }

  /**
   * Run/Debug Configurations: Run stands only 12 from Cancel, and is still no Cancel.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   */
  @Test
  fun aSmallerGapStillPartsTheGroups() {
    val run = button(40f, 119f, text = "Run")
    val row =
      assertNotNull(
        dialogRow(
          listOf(
            Painted(Rect(10f, 99f, 34f, 123f)),
            run,
            button(131f, 209f, text = "Cancel"),
            button(215f, 293f, text = "Apply"),
            button(299f, 377f, default = true),
          ),
          389f,
          136f,
          365f,
        ),
      )
    assertEquals(listOf("Run"), row.hidden.map { it.text })
    assertEquals(listOf(131f, 215f, 299f), row.pieces.map { it.source.left })
  }

  /**
   * Tag before a name is typed: Create Tag is disabled and has no colour of the default button.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   */
  @Test
  fun aDisabledDefaultButtonIsKnownByItsPlace() {
    val create = button(550f, 653f).let { it.copy(button = it.button!!.copy(enabled = false)) }
    val row =
      assertNotNull(
        dialogRow(listOf(button(466f, 544f, text = "Cancel"), create), 665f, 136f, 365f),
      )
    assertEquals(listOf(166f, 250f), row.pieces.map { it.left })
    assertEquals(emptyList(), row.hidden)
  }

  /**
   * A Linux backend: the default first, then Cancel, then the others. The arrow is right of Cancel,
   * and the left-side action goes behind it before Apply does.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   */
  @Test
  fun onLinuxTheArrowIsRightOfCancel() {
    val reset = button(40f, 246f, text = "Reset")
    val row =
      listOf(
        reset,
        button(266f, 344f, default = true, "OK"),
        button(350f, 428f, text = "Cancel"),
        button(434f, 512f, text = "Apply"),
      )
    val one = assertNotNull(dialogRow(row, 524f, 136f, 330f))
    assertEquals(listOf("Reset"), one.hidden.map { it.text })
    assertEquals(listOf(266f to 32f, 350f to 116f, 434f to 240f), one.places())
    assertEquals(200f, one.arrowLeft)
    val both = assertNotNull(dialogRow(row, 524f, 136f, 250f))
    assertEquals(listOf("Reset", "Apply"), both.hidden.map { it.text })
    assertEquals(listOf(266f to 36f, 350f to 120f), both.places())
    assertEquals(204f, both.arrowLeft)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/908 */
  @Test
  fun aDisabledDefaultButtonOnLinuxIsKnownByItsPlaceToo() {
    val create = button(466f, 569f).let { it.copy(button = it.button!!.copy(enabled = false)) }
    val apply = button(659f, 737f, text = "Apply")
    val row =
      assertNotNull(
        dialogRow(
          listOf(create, button(575f, 653f, text = "Cancel"), apply),
          749f,
          136f,
          260f,
        ),
      )
    assertEquals(listOf("Apply"), row.hidden.map { it.text })
    assertEquals(listOf(466f to 21f, 575f to 130f), row.places())
    assertEquals(214f, row.arrowLeft)
  }

  /**
   * A button with a list of its own never goes behind the arrow, where that list couldn't be
   * reached.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   */
  @Test
  fun aButtonWithAnArrowIsNeverHidden() {
    val row =
      listOf(
        button(40f, 150f, text = "More"),
        button(150f, 174f),
        button(194f, 272f, text = "Cancel"),
        button(278f, 356f, default = true, "OK"),
      )
    assertNull(dialogRow(row, 368f, 136f, 300f))
  }

  /**
   * A caret that blinks isn't the answer to a Tab.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/908
   */
  @Test
  fun aBlinkingCaretDoesNotCountAsPainted() {
    val buttons = LuxButtons()
    val field = Rect(100f, 40f, 400f, 68f)
    buttons.painted(LuxButtons.Kind.BACKGROUND, field, Rect(120f, 44f, 124f, 62f), null)
    buttons.publish()
    assertEquals(0, buttons.paints)
    buttons.painted(LuxButtons.Kind.SHAPE, field, null, "Component.focusColor")
    buttons.publish()
    assertEquals(1, buttons.paints)
  }

  /** Where each button was, and where it is now. */
  private fun DialogRow.places() = pieces.map { it.source.left to it.left }
}
