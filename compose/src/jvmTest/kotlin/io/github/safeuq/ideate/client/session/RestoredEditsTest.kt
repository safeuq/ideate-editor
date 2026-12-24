package io.github.safeuq.ideate.client.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

/** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
class RestoredEditsTest {
  private fun Restored.on(text: String): String =
    assertIs<Restored.Changes>(this).changes.asReversed().fold(text) { left, change ->
      assertEquals(change.removed, left.substring(change.offset).take(change.removed.length))
      left.replaceRange(change.offset, change.offset + change.removed.length, change.inserted)
    }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun theUnchangedFileGetsTheEdits() {
    val saved = sha256("a\nb\n")
    assertEquals("a\nbc\n", restoredEdits("a\nb\n", "a\nb\n", "a\nbc\n", saved).on("a\nb\n"))
    assertEquals(Restored.Already, restoredEdits("a\nbc\n", "a\nb\n", "a\nbc\n", saved))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * The backend was killed before it saved the confirmed `b`: the file as last saved gets all that
   * was typed. When it changed since, nothing may be dropped without a word.
   */
  @Test
  fun confirmedButNeverSavedTextIsNotDropped() {
    val base = "a\nb\nm\nn\n"
    val result = "a\nb\nm\nn\nc\n"
    val saved = sha256("a\nm\nn\n")
    assertEquals(result, restoredEdits("a\nm\nn\n", base, result, saved).on("a\nm\nn\n"))
    val changed = "x\na\nm\nn\n"
    assertEquals(Restored.Conflict, restoredEdits(changed, base, result, saved))
    assertEquals(Restored.Conflict, restoredEdits(changed, base, result, null))
    // Without that the merge would have made this of it: `b` is gone.
    assertEquals("x\na\nm\nn\nc\n", mergedEdits(changed, base, result).on(changed))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun changesInOtherPlacesAreMerged() {
    val base = "1\n2\n3\n4\n5\n6\n7\n"
    val now = "one\n2\n3\n4\n5\n6\n7\n"
    val merged = restoredEdits(now, base, "1\n2\n3\nfour\n5\n6\nseven\n", sha256(base))
    assertEquals("one\n2\n3\nfour\n5\n6\nseven\n", merged.on(now))
    // The lines between stay untouched, with their breakpoints.
    assertEquals(2, assertIs<Restored.Changes>(merged).changes.size)
    assertEquals(
      Restored.Conflict,
      restoredEdits(now, base, "uno\n2\n3\n4\n5\n6\n7\n", sha256(base)),
    )
    // Over a join link the file may be another machine's.
    assertEquals(
      Restored.Conflict,
      restoredEdits(now, base, "$base!", sha256(base), mayMerge = false),
    )
    // The same change on both sides.
    assertEquals(Restored.Already, restoredEdits("$now.", base, now, sha256(base)))
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun theLastLineNeedsNoLineBreak() {
    val texts = listOf("", "a", "a\n", "a\nb", "a\nb\n", "b", "\n", "\n\na", "a\n\n", "x\na\nb")
    for (before in texts) for (after in texts) if (before != after)
      assertEquals(
        after,
        restoredEdits(before, before, after, null).on(before),
        "$before -> $after".replace("\n", "|"),
      )
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun theTextIsNotLogged() {
    assertFalse("secret" in Restored.Change(3, "secret", "secret").toString())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/722
   *
   * Saving strips trailing spaces and may add the last line break: the edit is in the file, and is
   * no conflict. Another text still is.
   */
  @Test
  fun whatSavingChangesIsNoConflict() {
    val base = "a\nb  \nc"
    val result = "a x  \nb  \nc"
    val hash = sha256(base)
    for (saved in listOf("a x\nb  \nc", "a x\nb\nc\n", "a x  \nb  \nc\n")) assertEquals(
      Restored.Already,
      restoredEdits(saved, base, result, hash),
    )
    assertEquals(Restored.Conflict, restoredEdits("a y\nb  \nc", base, result, hash))
  }
}
