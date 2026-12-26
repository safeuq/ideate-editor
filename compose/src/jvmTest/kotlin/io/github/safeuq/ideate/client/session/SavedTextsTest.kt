package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileIdNew
import io.github.safeuq.ideate.client.kernel.RemoteTopicsLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
class SavedTextsTest {
  private val reads = mutableListOf<(String?) -> Unit>()
  private val saved = SavedTexts { _, onRead -> reads += onRead }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun aFileIsReadAtItsFirstEditOnly() {
    saved.edited("Main.java")
    saved.edited("Main.java")
    assertNull(saved["Main.java"])
    reads.single()("on disk")
    assertEquals(sha256("on disk"), saved["Main.java"])
    saved.edited("Main.java")
    assertEquals(1, reads.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * The save's text counts, not what an earlier read brings after it.
   */
  @Test
  fun aSaveOvertakesARead() {
    saved.edited("Main.java")
    saved.saved("Main.java", "saved")
    reads.single()("before the save")
    assertEquals(sha256("saved"), saved["Main.java"])
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/689
   *
   * A save of a text unknown here: the file is read again, and until then nothing is known.
   */
  @Test
  fun anUnknownSaveReadsTheFileAgain() {
    saved.edited("Main.java")
    reads.single()("old")
    saved.saved("Main.java", null)
    assertNull(saved["Main.java"])
    reads.last()("new")
    assertEquals(sha256("new"), saved["Main.java"])
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun aFileNobodyEditedHereIsNotRead() {
    saved.saved("other.md", null)
    assertEquals(0, reads.size)
    saved.edited("gone.md")
    reads.single()(null)
    assertNull(saved["gone.md"])
    saved.edited("gone.md")
    assertEquals(2, reads.size)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/689 */
  @Test
  fun theBackendsEventNamesFileAndVersion() {
    val file = RdFileIdNew(7398, 7398, 1796069611850)
    val events = mutableListOf<JsonObject>()
    val topics =
      RemoteTopicsLog({}, showSettings = {}, documentSaved = events::add, credentialsRequest = {})
    for (withVersion in listOf(true, false)) topics.event(
      buildJsonObject {
        put("topicId", "com.intellij.save.afterDocumentSaved")
        putJsonObject("serializedEvent") {
          put("fileId", virtualFileIdJson(file))
          put("documentModificationStamp", 12)
          if (withVersion)
            putJsonObject("savedVersion") {
              put("value", 3)
              put("hash", 9382)
            }
        }
      },
    )
    val (known, unknown) = events.map(::DocumentSaved)
    assertEquals(file, known.fileId)
    assertEquals(3L to 9382L, known.versionValue to known.versionHash)
    assertEquals(file, unknown.fileId)
    assertNull(unknown.versionValue)
  }
}
