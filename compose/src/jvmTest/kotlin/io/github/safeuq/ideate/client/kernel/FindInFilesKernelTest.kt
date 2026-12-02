package io.github.safeuq.ideate.client.kernel

import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.ui.matchCountText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Find in Files over `FindInFilesApi` (row 28): the JSON sent and received, seen live. */
class FindInFilesKernelTest {
  @Test
  fun aQueryIsSentAsFindModelJson() {
    assertEquals(
      """{"myStringToFind":"value","isMultipleFiles":true,"isProjectScope":true}""",
      FindInFilesQuery("value").toFindModel().toString(),
    )
    assertEquals(
      """{"myStringToFind":"val.e","isCaseSensitive":true,"isWholeWordsOnly":true,""" +
        """"isRegularExpressions":true,"isMultipleFiles":true,"isProjectScope":true}""",
      FindInFilesQuery("val.e", matchCase = true, wholeWords = true, regex = true)
        .toFindModel()
        .toString(),
    )
  }

  @Test
  fun aResultIsReadIntoARow() {
    val row = FindInFilesRow.decode(Json.parseToJsonElement(RESULT).jsonObject)
    assertEquals(
      listOf(
        FindInFilesChunk("int", false),
        FindInFilesChunk(" ", false),
        FindInFilesChunk("value", true),
        FindInFilesChunk(" = ", false),
        FindInFilesChunk("1", false),
        FindInFilesChunk(";", false),
      ),
      row.chunks,
    )
    assertEquals(1, row.line)
    assertEquals(28, row.navigationOffset)
    assertEquals(5, row.length)
    assertEquals("src/Main.java", row.presentablePath)
    assertEquals("Main.java", row.shortenPresentablePath)
    assertEquals(null, row.iconId)
    assertEquals("1 match in 1 file", matchCountText(listOf(row), limitReached = false))
    assertEquals("2+ matches in 1+ files", matchCountText(listOf(row, row), limitReached = true))
  }

  @Test
  fun findInPathIsDrawnByIdeateNotGreyedOut() {
    assertEquals("FindInPath", ClientSession.FIND_IN_PATH)
    assertFalse(ClientSession.FIND_IN_PATH in ActionMenus.UNSHOWN_ACTIONS)
  }

  private companion object {
    /** `findByModel`'s result for "value" in the alpha project, as logged on 2026-12-02. */
    const val RESULT =
      """{"presentation":[{"text":"2","foregroundColorId":{"serializedValue":"HSSGcTP1PgBhAAAAGAAAAEMAbwBtAHAAbwBuAGUAbgB0AC4AaQBuAGYAbwBGAG8AcgBlAGcAcgBvAHUAbgBkAAF0efbEpAACACAAAAB4AAAAeAAAAHgAAAD/AAAAeAAAAHgAAAB4AAAA/wAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="},"fontType":0,"effectType":null,"effectColor":null},{"text":"int","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAzwAAAI4AAABtAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null},{"text":" ","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAvAAAAL4AAADEAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null},{"text":"value","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAvAAAAL4AAADEAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":1,"effectType":"BOXED","effectColor":null},{"text":" = ","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAvAAAAL4AAADEAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null},{"text":"1","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAKgAAAKwAAAC4AAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null},{"text":";","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAvAAAAL4AAADEAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null}],"line":1,"navigationOffset":28,"mergedOffsets":[28],"length":5,"fileId":{"serializedValue":"RErg1wOBqwcQAAAAMgEAADIBAACEN0gzogEAAAAAAAAAAAAAAAAAAA=="},"presentablePath":"src/Main.java","shortenPresentablePath":"Main.java","backgroundColor":null,"tooltipText":null,"iconId":null,"fileLength":41}"""
  }
}
