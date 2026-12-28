package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.IRdCall
import com.jetbrains.rd.framework.RdTaskResult
import com.jetbrains.rd.ide.model.AccessTokenResult_RequestFailedModel
import com.jetbrains.rd.ide.model.AgreementAcceptanceResult_RequestFailedModel
import com.jetbrains.rd.ide.model.AuthModelRequest
import com.jetbrains.rd.ide.model.GetGlobalAccessTokenParams
import com.jetbrains.rd.ide.model.GetLicensesParams
import com.jetbrains.rd.ide.model.GetOrgAccessTokenParams
import com.jetbrains.rd.ide.model.IssueTrialLicenseParams
import com.jetbrains.rd.ide.model.LicenseListResult_RequestFailedModel
import com.jetbrains.rd.ide.model.LoginModeModel
import com.jetbrains.rd.ide.model.LoginParams
import com.jetbrains.rd.ide.model.LoginResult_FailedModel
import com.jetbrains.rd.ide.model.RecordAgreementAcceptanceParams
import com.jetbrains.rd.ide.model.genericAuthModel
import com.jetbrains.rd.ide.model.jbaInfoModel
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.addSolution
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the backend asks and Ideate has nothing for (docs/split-protocol.md). */
class UnsupportedQuestionsTest {
  private val fakeBackend = FakeBackend()

  @AfterTest fun close() = fakeBackend.close()

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/1050
   *
   * The account's and a plugin's sign-in questions got no answer, so the asking task never ended.
   */
  @Test
  fun `questions about an account are answered as failed`() {
    val answers = ConcurrentHashMap<String, String>()
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/home/demo")
      protocol.jbaInfoModel
      protocol.genericAuthModel
    }
    fakeBackend.settle()
    fakeBackend.session("/home/demo")
    fakeBackend.settle()

    fakeBackend.backend { protocol ->
      fun <Question, Answer> ask(
        name: String,
        call: IRdCall<Question, Answer>,
        question: Question,
      ) {
        call.start(protocol.lifetime, question, null).result.advise(protocol.lifetime) { result ->
          answers[name] =
            when (result) {
              is RdTaskResult.Success<*> -> result.value!!::class.simpleName!!
              else -> "error"
            }
        }
      }
      val account = protocol.jbaInfoModel
      ask("login", account.performLogin, LoginParams(LoginModeModel.AUTO, null))
      ask("licences", account.getAvailableLicenses, GetLicensesParams("IU"))
      ask("trial", account.issueTrialLicense, IssueTrialLicenseParams(emptyList(), "IU"))
      ask("dry run", account.issueTrialLicenseDryRun, GetLicensesParams("IU"))
      ask(
        "agreement",
        account.recordAgreementAcceptance,
        RecordAgreementAcceptanceParams("IU", "document", "1.0"),
      )
      ask("access", account.getGlobalAccessToken, GetGlobalAccessTokenParams("audience", false))
      ask(
        "organization",
        account.getOrgAccessToken,
        GetOrgAccessTokenParams("audience", "workspace", false),
      )
      ask("addresses", account.getServiceConfiguration, Unit)
      ask("plugin", protocol.genericAuthModel.getAuthData, AuthModelRequest("plugin", "request"))
    }
    fakeBackend.settle()

    val noLicences = LicenseListResult_RequestFailedModel::class.simpleName!!
    val noToken = AccessTokenResult_RequestFailedModel::class.simpleName!!
    assertEquals(
      mapOf(
        "login" to LoginResult_FailedModel::class.simpleName!!,
        "licences" to noLicences,
        "trial" to noLicences,
        "dry run" to noLicences,
        "agreement" to AgreementAcceptanceResult_RequestFailedModel::class.simpleName!!,
        "access" to noToken,
        "organization" to noToken,
        "addresses" to "error",
        "plugin" to "error",
      ),
      answers.toMap(),
    )
  }
}
