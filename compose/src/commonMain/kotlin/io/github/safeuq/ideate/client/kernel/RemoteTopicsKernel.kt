package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApi
import fleet.rpc.RemoteApiDescriptor
import fleet.rpc.RemoteKind
import fleet.rpc.RpcSignature
import fleet.rpc.core.Blob
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * IntelliJ's `RemoteTopicApi` (platform/rpc/topics, `com.intellij.platform.rpc.topics.impl`), the
 * backend's application and project topics sent to the client: `subscribe()` streams
 * `RemoteTopicEventDto(topicId, projectId, serializedEvent)` as JSON, e.g. `{"topicId":
 * "ide.show.settings.dialog", "projectId": {…}, "serializedEvent": …}`. JetBrains Client subscribes
 * once per connection (RemoteTopicSubscribersManager).
 */
class RemoteTopicApi(private val proxy: suspend (String, Array<Any?>) -> Any?) : RemoteApi<Unit> {
  @Suppress("UNCHECKED_CAST")
  suspend fun subscribe(): Flow<JsonElement> = proxy("subscribe", emptyArray()) as Flow<JsonElement>
}

internal object RemoteTopicApiDescriptor : RemoteApiDescriptor<RemoteTopicApi> {
  private val json = RemoteKind.Data(JsonElement.serializer())

  override fun getSignature(methodName: String): RpcSignature =
    when (methodName) {
      "subscribe" -> RpcSignature(methodName, emptyArray(), RemoteKind.Flow(json, nullable = false))
      else -> error("RemoteTopicApi has no $methodName")
    }

  override fun clientStub(proxy: suspend (String, Array<Any?>) -> Any?) = RemoteTopicApi(proxy)

  override fun getApiFqn() = "com.intellij.platform.rpc.topics.impl.RemoteTopicApi"

  override suspend fun call(impl: RemoteTopicApi, methodName: String, args: Array<Any?>): Any? =
    error("RemoteTopicApi is a client only")
}

/**
 * IntelliJ's `CredentialStoreCallbackApi`: the answers to the topic
 * [RemoteTopicsLog.CREDENTIALS_TOPIC] (docs/plans/saved-passwords.md).
 */
internal val CredentialStoreCallbackApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "com.intellij.credentialStore.CredentialStoreCallbackApi",
    mapOf(
      signature(
        "setRemoteProviderType",
        debuggerUnit,
        "providerType" to RemoteKind.Data(String.serializer()),
      ),
      signature(
        "getEncryptionKey",
        RemoteKind.Data(Blob.serializer().nullable),
        "publicKey" to RemoteKind.Data(Blob.serializer()),
      ),
      signature(
        "callback",
        debuggerUnit,
        "requestId" to RemoteKind.Data(String.serializer()),
        "result" to debuggerJson,
        "error" to RemoteKind.Data(String.serializer().nullable),
      ),
    ),
  )

/**
 * The connection's remote topics (row 157 step D): every `ide.show.settings.dialog` event is logged
 * in full and its `ShowSettingsRequest` goes to [showSettings], a saved document's event to
 * [documentSaved], a request for a saved password to [credentialsRequest]; each other topic id is
 * logged once. Only the first of these is ever logged with its content.
 */
internal class RemoteTopicsLog(
  private val log: (String) -> Unit,
  private val showSettings: (JsonObject) -> Unit,
  private val documentSaved: (JsonObject) -> Unit,
  private val credentialsRequest: (JsonObject) -> Unit,
) {
  private val seen = HashSet<String>()

  fun event(event: JsonElement) {
    val topicId =
      (event as? JsonObject)?.get("topicId")?.jsonPrimitive?.content
        ?: return log("Remote topic: an event without an id")
    if (topicId == SHOW_SETTINGS_TOPIC) {
      log("Remote topic $topicId: $event")
      (event.jsonObject["serializedEvent"] as? JsonObject)?.let(showSettings)
      return
    }
    if (synchronized(seen) { seen.add(topicId) }) log("Remote topic $topicId (first)")
    if (topicId == DOCUMENT_SAVED_TOPIC)
      (event.jsonObject["serializedEvent"] as? JsonObject)?.let(documentSaved)
    if (topicId == CREDENTIALS_TOPIC)
      (event.jsonObject["serializedEvent"] as? JsonObject)?.let(credentialsRequest)
  }

  companion object {
    const val SHOW_SETTINGS_TOPIC = "ide.show.settings.dialog"
    const val DOCUMENT_SAVED_TOPIC = "com.intellij.save.afterDocumentSaved"
    const val CREDENTIALS_TOPIC = "com.intellij.credentialStore.CredentialsRequest"
  }
}
