package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.HtmlRawSignatureItem
import com.jetbrains.rd.ide.model.ParameterInfoContext
import com.jetbrains.rd.ide.model.ParameterInfoContextsModel
import com.jetbrains.rd.ide.model.Range
import com.jetbrains.rd.ide.model.RawParameterPresentationItem
import com.jetbrains.rd.ide.model.RawSignaturePresentationItem
import com.jetbrains.rd.ide.model.RdFileIdNew
import com.jetbrains.rd.ide.model.SignatureItem
import com.jetbrains.rd.ide.model.documentsOperationModel
import com.jetbrains.rd.ide.model.parameterInfoModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addComposite
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerFileOpen
import io.github.safeuq.ideate.client.testing.openDocument
import io.github.safeuq.ideate.client.testing.setCompositeEditor
import kotlin.test.Test
import kotlin.test.assertEquals

class ParameterInfoTest {
  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * Signature item bolds the current parameter without the space before it.
   */
  @Test
  fun signatureItemBoldsTheCurrentParameterWithoutTheSpaceBeforeIt() {
    // As the backend sent it for `builder.insert(0, greeting)` with the caret on `greeting`.
    val item =
      SignatureItem(
        "int offset, @Nullable Object obj",
        listOf(0, 11),
        listOf(11, 32),
        1,
        false,
        false,
      )
    assertEquals(
      SignatureRow("int offset, @Nullable Object obj", 12 until 32),
      ParameterInfo.toRow(item),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * An index past the parameters bolds nothing.
   */
  @Test
  fun anIndexPastTheParametersBoldsNothing() {
    val item = SignatureItem("int ch", listOf(0), listOf(6), 1, true, true)
    assertEquals(
      SignatureRow("int ch", null, deprecated = true, disabled = true),
      ParameterInfo.toRow(item),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * A method without parameters shows IntelliJ's placeholder.
   */
  @Test
  fun aMethodWithoutParametersShowsIntelliJsPlaceholder() {
    val item = SignatureItem("", emptyList(), emptyList(), 0, false, false)
    assertEquals(SignatureRow("<no parameters>", null), ParameterInfo.toRow(item))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * Html items lose their tags and keep the bold part.
   */
  @Test
  fun htmlItemsLoseTheirTagsAndKeepTheBoldPart() {
    val item = HtmlRawSignatureItem("a: Int, <b>b: List&lt;String&gt;</b>", 1, false, false)
    assertEquals(SignatureRow("a: Int, b: List<String>", 8 until 23), ParameterInfo.toRow(item))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * Raw presentation items join their parameters.
   */
  @Test
  fun rawPresentationItemsJoinTheirParameters() {
    val item =
      RawSignaturePresentationItem(
        listOf(
          RawParameterPresentationItem("<i>a</i>: Int", null, false),
          RawParameterPresentationItem("b: String", null, false),
        ),
        ", ",
        1,
        false,
        false,
      )
    assertEquals(SignatureRow("a: Int, b: String", 8 until 17), ParameterInfo.toRow(item))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/190
   *
   * A context gives one row per signature and the call range.
   */
  @Test
  fun aContextGivesOneRowPerSignatureAndTheCallRange() {
    val context =
      ParameterInfoContext(
        listOf(SignatureItem("int ch", listOf(0), listOf(6), 0, false, false)),
        0,
        Range(193, 195),
        false,
        true,
      )
    assertEquals(
      ParameterInfoState("/p/Main.java", 193, listOf(SignatureRow("int ch", 0 until 6)), 0),
      ParameterInfo.toState("/p/Main.java", context),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1073
   *
   * A file's editor comes before its name in the first look at that file. The hint kept the
   * temporary name `document-7`, so no tab showed it.
   */
  @Test
  fun theHintIsForTheFilesNameAlsoWhenThatCameLater() {
    val path = "/home/demo/Main.java"
    FakeBackend().use { fakeBackend ->
      fakeBackend.backend { protocol ->
        val solution = protocol.addSolution(1, "/home/demo")
        solution.isLoaded.set(true)
        val composite = protocol.answerFileOpen(solution.projectId, path, 7, 24)
        protocol.addComposite(RdFileIdNew(7, 7, 0), composite)
        protocol.openDocument(
          solution.projectId,
          path,
          "class Main {}",
          fileId = RdFileIdNew(7, 7, 0),
          withCaret = true,
        )
        protocol.setCompositeEditor(composite, 24)
      }
      fakeBackend.settle()
      val session = fakeBackend.session("/home/demo")
      fakeBackend.settle()
      assertEquals(listOf(path), session.state.value.editors.map { it.path })
      fakeBackend.backend { protocol ->
        val control =
          protocol.documentsOperationModel.documents.values.single().textControls.values.single()
        val signature = SignatureItem("int ch", listOf(0), listOf(6), 0, false, false)
        control.parameterInfoModel.parameterInfo.set(
          ParameterInfoContextsModel(
            ParameterInfoContext(listOf(signature), 0, Range(6, 10), false, true),
          ),
        )
      }
      fakeBackend.settle()
      assertEquals(path, session.state.value.parameterInfo?.path)
    }
  }
}
