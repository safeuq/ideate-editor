package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdFileIdNew
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray

class ProblemQuickFixesTest {
  @Test
  fun writesTheVirtualFileIdTheBackendSent() {
    assertEquals(
      """{"serializedValue":"RErg1wOBqwcQAAAA5hwAAOYcAABKWRcuogEAAAAAAAAAAAAAAAAAAA=="}""",
      virtualFileIdJson(RdFileIdNew(7398, 7398, 1796069611850L)).toString(),
    )
  }

  @Test
  fun readsQuickFixesWithTheirOptions() {
    val fixes =
      parseQuickFixes(
        Json.parseToJsonElement(
            """[{"text": "Remove variable 'builder'", "familyName": "Remove", "intentionId": "1",
              "options": [{"text": "Edit inspection profile setting", "familyName": "Edit",
              "intentionId": "2"}]}]""",
          )
          .jsonArray,
      )
    assertEquals(
      listOf(
        QuickFix(
          "Remove variable 'builder'",
          "1",
          listOf(QuickFix("Edit inspection profile setting", "2", emptyList())),
        ),
      ),
      fixes,
    )
  }
}
