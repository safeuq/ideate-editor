package io.github.safeuq.ideate.client.kernel

import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.ColorRef
import io.github.safeuq.ideate.client.ui.FindOptions
import io.github.safeuq.ideate.client.ui.SearchContext
import io.github.safeuq.ideate.client.ui.fileMaskProblem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Find in Files over `FindInFilesApi` (row 28): the JSON sent and received, seen live. */
class FindInFilesKernelTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * A query is sent as find model JSON.
   */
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

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * Another scope than the project says so: `isProjectScope` is true when it is left out.
   */
  @Test
  fun theScopeTheMaskAndTheFilterAreSent() {
    fun model(scope: FindInFilesScope) =
      FindInFilesQuery("a", context = SearchContext.IN_COMMENTS, fileMask = "*.kt", scope = scope)
        .toFindModel()
        .toString()
    val start = """{"myStringToFind":"a","isMultipleFiles":true,"isProjectScope":false,"""
    val end = """"fileFilter":"*.kt","searchContext":"IN_COMMENTS"}"""
    assertEquals(
      """$start"moduleName":"app",$end""",
      model(FindInFilesScope.Module("app")),
    )
    assertEquals(
      """$start"directoryName":"/p/src",$end""",
      model(FindInFilesScope.Directory("/p/src")),
    )
    assertEquals(
      """$start"directoryName":"/p/src","isWithSubdirectories":false,$end""",
      model(FindInFilesScope.Directory("/p/src", recursive = false)),
    )
    assertEquals(
      """$start"isCustomScope":true,"customScopeName":"Open Files","customScopeId":"7",$end""",
      model(FindInFilesScope.Custom("7", "Open Files")),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * The find bar's Open Results in Find Window searches its file only: the folder without its sub
   * folders, and the name as the mask, also with a comma or a ! in it.
   */
  @Test
  fun oneFileIsItsFolderWithItsNameAsTheMask() {
    fun model(path: String) = FindOptions("a").inFile(path).toFindModel().toString()
    val start = """{"myStringToFind":"a","isMultipleFiles":true,"isProjectScope":false,"""
    assertEquals(
      start +
        """"directoryName":"/p/src","isWithSubdirectories":false,""" +
        """"customScopeName":"File 'Main.java'","fileFilter":"Main.java"}""",
      model("/p/src/Main.java"),
    )
    assertEquals(
      start +
        """"directoryName":"/","isWithSubdirectories":false,""" +
        """"customScopeName":"File '!a,b.txt'","fileFilter":"?a?b.txt"}""",
      model("/!a,b.txt"),
    )
    // The backend's mask reads brackets as they are.
    assertTrue(""""fileFilter":"[id]+(1).kt"}""" in model("/p/[id]+(1).kt"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/609
   *
   * The Find window's title said "in 'src' with mask 'Main.java'". With the backend's scope for its
   * selected file it is "in File 'Main.java'", and the name can hold any sign.
   */
  @Test
  fun oneFileIsTheBackendsCurrentFileScope() {
    val query = FindOptions("a").inFile("/p/!a,[b].txt")
    val scope = (query.scope as FindInFilesScope.File).copy(currentFileId = "id1")
    assertEquals(
      """{"myStringToFind":"a","isMultipleFiles":true,"isProjectScope":false,""" +
        """"isCustomScope":true,"customScopeName":"File '!a,[b].txt'","customScopeId":"id1"}""",
      query.copy(scope = scope).toFindModel().toString(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * A mask that can't work is told before the search.
   */
  @Test
  fun aWrongFileMaskIsTold() {
    assertEquals(null, fileMaskProblem("*.java,!*Test.java"))
    assertEquals("Empty file mask", fileMaskProblem(""))
    assertEquals("File masks should be comma-separated", fileMaskProblem("*.java;*.kt"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * A result is read into a row.
   */
  @Test
  fun aResultIsReadIntoARow() {
    val row = FindInFilesRow.decode(Json.parseToJsonElement(RESULT).jsonObject)
    assertEquals(
      listOf(
        "int" to false,
        " " to false,
        "value" to true,
        " = " to false,
        "1" to false,
        ";" to false,
      ),
      row.chunks.map { it.text to it.bold },
    )
    // The keyword's orange, sent with it (issue 1152).
    assertEquals(0xFFCF8E6D, row.chunks.first().foreground?.argb)
    assertEquals(1, row.line)
    assertEquals(28, row.navigationOffset)
    assertEquals(5, row.length)
    assertEquals("src/Main.java", row.presentablePath)
    assertEquals("Main.java", row.shortenPresentablePath)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/893
   *
   * A match in a file outside the project has the background of such files; others have none.
   */
  @Test
  fun aRowHasItsFilesBackground() {
    fun background(json: String) =
      FindInFilesRow.decode(Json.parseToJsonElement(json).jsonObject).background
    val colour = Regex("""\{"serializedValue":"HSSG[^}]*\}""").find(RESULT)!!.value
    assertEquals(null, background(RESULT))
    assertEquals(
      ColorRef("Component.infoForeground", 0xFF787878),
      background(RESULT.replace(""""backgroundColor":null""", """"backgroundColor":$colour""")),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/258
   *
   * Find in path is drawn by Ideate not greyed out.
   */
  @Test
  fun findInPathIsDrawnByIdeateNotGreyedOut() {
    assertEquals("FindInPath", ClientSession.FIND_IN_PATH)
    assertFalse(ClientSession.FIND_IN_PATH in ActionMenus.UNSHOWN_ACTIONS)
    assertFalse(ClientSession.REPLACE_IN_PATH in ActionMenus.UNSHOWN_ACTIONS)
  }

  private companion object {
    /** `findByModel`'s result for "value" in the alpha project, as logged on 2026-12-02. */
    const val RESULT =
      """{"presentation":[{"text":"2","foregroundColorId":{"serializedValue":"HSSGcTP1PgBhAAAAGAAAAEMAbwBtAHAAbwBuAGUAbgB0AC4AaQBuAGYAbwBGAG8AcgBlAGcAcgBvAHUAbgBkAAF0efbEpAACACAAAAB4AAAAeAAAAHgAAAD/AAAAeAAAAHgAAAB4AAAA/wAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="},"fontType":0,"effectType":null,"effectColor":null},{"text":"int","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAzwAAAI4AAABtAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null},{"text":" ","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAvAAAAL4AAADEAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null},{"text":"value","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAvAAAAL4AAADEAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":1,"effectType":"BOXED","effectColor":null},{"text":" = ","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAvAAAAL4AAADEAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null},{"text":"1","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAKgAAAKwAAAC4AAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null},{"text":";","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAvAAAAL4AAADEAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null}],"line":1,"navigationOffset":28,"mergedOffsets":[28],"length":5,"fileId":{"serializedValue":"RErg1wOBqwcQAAAAMgEAADIBAACEN0gzogEAAAAAAAAAAAAAAAAAAA=="},"presentablePath":"src/Main.java","shortenPresentablePath":"Main.java","backgroundColor":null,"tooltipText":null,"iconId":null,"fileLength":41}"""
  }
}
