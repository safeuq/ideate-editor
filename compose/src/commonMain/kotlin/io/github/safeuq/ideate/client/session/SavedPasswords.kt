package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.util.lifetime.Lifetime
import fleet.rpc.core.Blob
import java.security.KeyPairGenerator
import java.security.spec.MGF1ParameterSpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addAll
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The answers to "Password Storage Access". */
enum class PasswordAccessAnswer {
  ALWAYS,
  SESSION,
  DENY,
}

/** The backend wants to use this device's saved passwords. [answer] takes the user's answer. */
class PasswordAccessQuestion internal constructor(val answer: (PasswordAccessAnswer) -> Unit)

/**
 * Answers the backend's requests for saved passwords (docs/plans/saved-passwords.md), one after the
 * other in the order they came: a login saved and then removed must end as removed. Nothing is read
 * or changed before the user's yes, and only entries whose names start with [SERVICE_NAME_PREFIX].
 * Every request gets an answer, also when something fails: the backend waits up to two minutes for
 * it.
 *
 * The log names the kind of a request and the type of a failure, never a failure's text: it could
 * hold the name of an account.
 */
internal class SavedPasswords(
  lifetime: Lifetime,
  /** The fingerprint of the certificate the backend proved to have. */
  private val certificate: String,
  /** [io.github.safeuq.ideate.client.connection.JoinLink.origin] */
  private val origin: String?,
  private val store: PasswordStore,
  private val log: (String) -> Unit,
) {
  /** Calls a method of the backend's `CredentialStoreCallbackApi`. */
  fun interface Backend {
    suspend fun call(method: String, arguments: List<Any?>): Any?
  }

  // IO: the store may wait for the system's own question to the user.
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val requests = Channel<Request>(Channel.UNLIMITED)

  /** The last project's kernel; a request may outlive the one it came through. */
  @Volatile private var backend: Backend? = null

  // Only used by the loop over the requests.
  private var allowedHere: Boolean? = null
  private var key: SecretKey? = null

  private val mutableQuestion = MutableStateFlow<PasswordAccessQuestion?>(null)
  /** The question the user has to answer now. It goes when the connection ends. */
  val question: StateFlow<PasswordAccessQuestion?> = mutableQuestion

  init {
    lifetime.onTermination { scope.cancel() }
    scope.launch { for (request in requests) send(request.id, resultOf(request)) }
  }

  /** [backend] can be called from now on. It learns what kind of store this device has. */
  fun connect(backend: Backend) {
    this.backend = backend
    scope.launch { call("setRemoteProviderType", store.providerType) }
  }

  /** A `CredentialsRequest` from the backend. */
  fun request(event: JsonObject) {
    val id =
      (event["requestId"] as? JsonPrimitive)?.contentOrNull
        ?: return log("Saved passwords: a request without an id")
    val request = runCatching { Request(id, event) }.getOrNull()
    when {
      request == null -> {
        log("Saved passwords: a request that can't be read")
        scope.launch { send(id, result(Status.ERROR)) }
      }
      !request.entry.serviceName.startsWith(SERVICE_NAME_PREFIX) -> {
        log("Saved passwords: ${request.type} refused, not an entry of IntelliJ")
        scope.launch { send(id, result(Status.ACCESS_DENIED)) }
      }
      else -> requests.trySend(request)
    }
  }

  private suspend fun resultOf(request: Request): JsonObject =
    try {
      if (!isAllowed(request.backendId)) result(Status.ACCESS_DENIED)
      else
        when (request.type) {
          Type.GET -> result(Status.OK, store.read(request.entry)?.let { encrypted(it) })
          Type.SET -> {
            save(request)
            result(Status.OK)
          }
        }
    } catch (denied: PasswordAccessDeniedException) {
      result(Status.ACCESS_DENIED)
    } catch (failure: Throwable) {
      // A call that took too long is a cancellation too; only the connection's end ends the loop.
      if (failure is CancellationException && !scope.isActive) throw failure
      // Throwable: a system library that can't be loaded is an Error.
      log("Saved passwords: ${request.type} failed: ${failure::class.simpleName}")
      result(Status.ERROR)
    }

  private suspend fun isAllowed(backendId: String): Boolean {
    if (PasswordAccess.isAllowed(backendId, certificate, origin)) return true
    allowedHere?.let {
      return it
    }
    val answered = CompletableDeferred<PasswordAccessAnswer>()
    mutableQuestion.value = PasswordAccessQuestion { answered.complete(it) }
    val answer =
      try {
        answered.await()
      } finally {
        mutableQuestion.value = null
      }
    log("Saved passwords: the user's answer is $answer")
    if (answer == PasswordAccessAnswer.ALWAYS) PasswordAccess.allow(backendId, certificate, origin)
    return (answer != PasswordAccessAnswer.DENY).also { allowedHere = it }
  }

  private suspend fun save(request: Request) {
    val login = request.credentials?.let { decrypted(it) }
    try {
      if (login == null || login.isEmpty) store.remove(request.entry)
      else store.save(request.entry, login)
    } finally {
      login?.password?.fill(0)
    }
  }

  private suspend fun encrypted(login: SavedLogin): JsonObject {
    val password = login.password
    val secret =
      try {
        password?.let { Base64.getEncoder().encodeToString(cipher(Cipher.ENCRYPT_MODE, it)) }
      } finally {
        password?.fill(0)
      }
    return buildJsonObject {
      put("userName", login.userName)
      // An array of characters: `CharArray` as kotlinx.serialization writes it.
      if (secret == null) put("password", JsonNull)
      else putJsonArray("password") { addAll(secret.map { it.toString() }) }
    }
  }

  private suspend fun decrypted(credentials: JsonObject): SavedLogin {
    val secret =
      credentials["password"]
        ?.takeIf { it !is JsonNull }
        ?.jsonArray
        ?.joinToString("") { it.jsonPrimitive.content }
    return SavedLogin(
      (credentials["userName"] as? JsonPrimitive)?.contentOrNull?.ifEmpty { null },
      secret?.let { cipher(Cipher.DECRYPT_MODE, Base64.getDecoder().decode(it)) },
    )
  }

  /** The backend sets this encryption: AES in ECB mode, the password only. */
  private suspend fun cipher(mode: Int, bytes: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
    cipher.init(mode, encryptionKey())
    return cipher.doFinal(bytes)
  }

  /** The backend's AES key; it makes one per run, so one per connection is enough. */
  private suspend fun encryptionKey(): SecretKey {
    key?.let {
      return it
    }
    val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    val answer = callOrThrow("getEncryptionKey", Blob(pair.public.encoded)) as Blob?
    val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
    // Written out: what the name alone means for MGF1 depends on the security provider.
    val padding =
      OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)
    cipher.init(Cipher.DECRYPT_MODE, pair.private, padding)
    val encrypted = checkNotNull(answer) { "The backend has no key for saved passwords" }.bytes
    return SecretKeySpec(cipher.doFinal(encrypted), "AES").also { key = it }
  }

  /** The third argument is an error text for the backend's log; there is never one. */
  private suspend fun send(requestId: String, result: JsonObject) =
    call("callback", requestId, result, null)

  private suspend fun call(method: String, vararg arguments: Any?) {
    try {
      callOrThrow(method, *arguments)
    } catch (failure: Exception) {
      if (failure is CancellationException && !scope.isActive) throw failure
      log("Saved passwords: $method failed: ${failure::class.simpleName}")
    }
  }

  private suspend fun callOrThrow(method: String, vararg arguments: Any?): Any? =
    withTimeout(CALL_TIMEOUT_MS) {
      checkNotNull(backend) { "No backend to call" }.call(method, arguments.toList())
    }

  private enum class Type {
    GET,
    SET,
  }

  private enum class Status {
    OK,
    ACCESS_DENIED,
    ERROR,
  }

  private fun result(status: Status, value: JsonObject? = null) = buildJsonObject {
    put("value", value ?: JsonNull)
    put("status", status.name)
  }

  /** Throws when [event] lacks a field. No `toString`: it holds names. */
  private class Request(val id: String, event: JsonObject) {
    val type = Type.valueOf(event.getValue("type").jsonPrimitive.content)
    val backendId = event.getValue("backendId").jsonPrimitive.content
    val entry =
      event.getValue("attributes").jsonObject.let { attributes ->
        PasswordEntry(
          attributes.getValue("serviceName").jsonPrimitive.content,
          attributes["userName"]?.jsonPrimitive?.contentOrNull?.ifEmpty { null },
          attributes["isPasswordMemoryOnly"]?.jsonPrimitive?.booleanOrNull == true,
        )
      }
    val credentials = event["credentials"]?.takeIf { it !is JsonNull }?.jsonObject
  }

  private companion object {
    /** How long one call to the backend may take, so that the next request gets its turn. */
    const val CALL_TIMEOUT_MS = 10_000L
  }
}
