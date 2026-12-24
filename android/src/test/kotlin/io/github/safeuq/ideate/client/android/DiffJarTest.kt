package io.github.safeuq.ideate.client.android

import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** IntelliJ's line merge with the classes the APK has (docs/plans/unconfirmed-edits.md). */
@RunWith(RobolectricTestRunner::class)
class DiffJarTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * The diff jar needs classes of IntelliJ's util jar, which Ideate has only in parts: one left out
   * would end the merge with a NoClassDefFoundError.
   */
  @Test
  fun aMergeFindsAllItsClasses() {
    val merge =
      Class.forName("io.github.safeuq.ideate.client.session.RestoredEditsKt")
        .getDeclaredMethod(
          "mergedEdits",
          String::class.java,
          String::class.java,
          String::class.java,
        )
    fun merged(now: String, base: String, result: String) =
      merge.invoke(null, now, base, result).toString()
    val base = (1..40).joinToString("\n")
    assertEquals(
      "Changes(changes=[Change(111, -0, +1)])",
      merged(base.replace("10", "ten"), base, "$base!"),
    )
    assertEquals("Conflict", merged("$base?", base, "$base!"))
  }
}
