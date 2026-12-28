package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.framework.IProtocol
import com.jetbrains.rd.framework.IRdEndpoint
import com.jetbrains.rd.ide.model.AccessTokenResult_RequestFailedModel
import com.jetbrains.rd.ide.model.AgreementAcceptanceResult_RequestFailedModel
import com.jetbrains.rd.ide.model.LicenseListResult_RequestFailedModel
import com.jetbrains.rd.ide.model.LoginResult_FailedModel
import com.jetbrains.rd.ide.model.genericAuthModel
import com.jetbrains.rd.ide.model.jbaInfoModel
import io.github.safeuq.ideate.client.IdeateBundle

/**
 * Answers what the backend asks its client and Ideate has nothing for: the account
 * (`JBAccountInfoService`) and a plugin's own sign-in (`GenericAuthService`). Without an answer the
 * asking task waits for ever (issue 1050). Nothing is signed in, read or sent here.
 *
 * A call without a handler fails by itself once its model is open. That is enough for the service
 * addresses and the plugin's sign-in; the others promise a result and never an error.
 */
internal fun refuseUnsupportedQuestions(protocol: IProtocol) {
  protocol.genericAuthModel
  val account = protocol.jbaInfoModel
  val reason = IdeateBundle.message("account.not.supported")
  account.performLogin.answerWith(LoginResult_FailedModel(reason))
  val noLicences = LicenseListResult_RequestFailedModel(reason)
  account.getAvailableLicenses.answerWith(noLicences)
  account.issueTrialLicense.answerWith(noLicences)
  account.issueTrialLicenseDryRun.answerWith(noLicences)
  account.recordAgreementAcceptance.answerWith(AgreementAcceptanceResult_RequestFailedModel(reason))
  val noToken = AccessTokenResult_RequestFailedModel(null, reason)
  account.getGlobalAccessToken.answerWith(noToken)
  account.getOrgAccessToken.answerWith(noToken)
}

private fun <Question, Answer> IRdEndpoint<Question, Answer>.answerWith(answer: Answer) =
  set(null, null) { _: Question -> answer }
