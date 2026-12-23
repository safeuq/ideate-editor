package io.github.safeuq.ideate.client.ui.keymap

import io.github.safeuq.ideate.client.connect.StoredText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AbbreviationManagerTest {
  private var file: String? = null

  init {
    AbbreviationManager.storage =
      object : StoredText {
        override fun read() = file

        override fun write(text: String) {
          file = text
        }
      }
  }

  @AfterTest
  fun forget() {
    AbbreviationManager.storage = null
    AbbreviationManager.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Each change is in `abbrevs.xml` at once and there after a start, special characters too. An
   * action is found by the whole abbreviation only, in the same upper and lower case.
   */
  @Test
  fun `abbreviations are kept and found`() {
    AbbreviationManager.register("rc", "ReformatCode")
    AbbreviationManager.register("<&\">", "ReformatCode")
    AbbreviationManager.register("rc", "RecentChanges")
    AbbreviationManager.register("x", "Exit")
    AbbreviationManager.remove("x", "Exit")
    val kept = file

    AbbreviationManager.loadState(null)
    assertEquals(emptySet(), AbbreviationManager.abbreviationsOf("ReformatCode"))
    AbbreviationManager.loadState(kept)
    assertEquals(setOf("rc", "<&\">"), AbbreviationManager.abbreviationsOf("ReformatCode"))
    assertEquals(emptySet(), AbbreviationManager.abbreviationsOf("Exit"))
    assertEquals(setOf("ReformatCode", "RecentChanges"), AbbreviationManager.findActions("rc"))
    assertEquals(emptySet(), AbbreviationManager.findActions("r"))
    assertEquals(emptySet(), AbbreviationManager.findActions("RC"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * An empty abbreviation, which JetBrains Client lets the user add, is read, so that it can be
   * removed.
   */
  @Test
  fun `an empty abbreviation is read and removed`() {
    AbbreviationManager.loadState(
      """
      <application>
        <component name="AbbreviationManager">
          <abbreviations>
            <action id="Exit">
              <abbreviation name="" />
            </action>
          </abbreviations>
        </component>
      </application>
      """,
    )
    assertEquals(setOf(""), AbbreviationManager.abbreviationsOf("Exit"))
    AbbreviationManager.remove("", "Exit")
    assertEquals(emptySet(), AbbreviationManager.abbreviationsOf("Exit"))
  }
}
