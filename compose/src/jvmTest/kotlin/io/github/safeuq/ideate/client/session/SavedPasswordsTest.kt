package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.util.lifetime.LifetimeDefinition
import fleet.rpc.core.Blob
import io.github.safeuq.ideate.client.connect.StoredText
import io.github.safeuq.ideate.client.kernel.RemoteTopicsLog
import java.security.KeyFactory
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addAll
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The backend's requests for saved passwords. Every name and password here is made up. */
class SavedPasswordsTest {
  private val aes = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
  private val log = LinkedBlockingQueue<String>()
  private val calls = LinkedBlockingQueue<Pair<String, List<Any?>>>()
  private val storage =
    object : StoredText {
      var text: String? = null

      override fun read() = text

      override fun write(text: String) {
        this.text = text
      }
    }

  /** Counts what is asked of it. */
  private class CountingStore(private val store: PasswordStore = MemoryPasswordStore()) :
    PasswordStore by store {
    @Volatile var used = 0
    @Volatile var failure: Exception? = null

    override fun read(entry: PasswordEntry): SavedLogin? {
      used++
      failure?.let { throw it }
      return store.read(entry)
    }

    override fun save(entry: PasswordEntry, login: SavedLogin) {
      used++
      store.save(entry, login)
    }

    override fun remove(entry: PasswordEntry) {
      used++
      store.remove(entry)
    }
  }

  private val store = CountingStore()
  private val lifetimes = mutableListOf<LifetimeDefinition>()

  @BeforeTest
  fun nothingAllowed() {
    PasswordAccess.storage = storage
    PasswordAccess.loadState(null)
  }

  @AfterTest
  fun end() {
    lifetimes.forEach { it.terminate() }
    PasswordAccess.storage = null
    PasswordAccess.loadState(null)
  }

  /** Answers as the backend: its AES key goes out encrypted with the client's public key. */
  private fun connection(certificate: String = "AA", origin: String? = null): SavedPasswords {
    val lifetime = LifetimeDefinition().also { lifetimes += it }
    val passwords = SavedPasswords(lifetime, certificate, origin, store, log::add)
    passwords.connect { method, arguments ->
      calls += method to arguments
      if (method != "getEncryptionKey") return@connect Unit
      val public =
        KeyFactory.getInstance("RSA")
          .generatePublic(X509EncodedKeySpec((arguments.single() as Blob).bytes))
      val cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
      cipher.init(
        Cipher.ENCRYPT_MODE,
        public,
        OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT),
      )
      Blob(cipher.doFinal(aes.encoded))
    }
    return passwords
  }

  private fun aes(mode: Int, bytes: ByteArray) =
    Cipher.getInstance("AES/ECB/PKCS5Padding").apply { init(mode, aes) }.doFinal(bytes)

  private fun request(
    id: String,
    type: String = "GET",
    service: String = SERVICE,
    password: String? = null,
    backend: String = "backend-1",
  ) = buildJsonObject {
    put("backendId", backend)
    put("type", type)
    putJsonObject("attributes") {
      put("serviceName", service)
      put("userName", ACCOUNT)
      put("isPasswordMemoryOnly", false)
      put("cacheDeniedItems", true)
    }
    if (password != null)
      putJsonObject("credentials") {
        put("userName", ACCOUNT)
        val secret =
          Base64.getEncoder().encodeToString(aes(Cipher.ENCRYPT_MODE, password.toByteArray()))
        putJsonArray("password") { addAll(secret.map { it.toString() }) }
      }
    put("requestId", id)
  }

  /** The next answer: the request's id, the status and the password. */
  private fun answer(): Triple<String, String, String?> {
    while (true) {
      val (method, arguments) =
        assertNotNull(calls.poll(5, TimeUnit.SECONDS), "No answer came; log: $log")
      if (method != "callback") continue
      val result = arguments[1] as JsonObject
      assertNull(arguments[2])
      val login = result.getValue("value").takeIf { it !is JsonNull }?.jsonObject
      val password =
        login?.getValue("password")?.jsonArray?.joinToString("") { character ->
          character.jsonPrimitive.content
        }
      if (login != null) assertEquals(ACCOUNT, login.getValue("userName").jsonPrimitive.content)
      return Triple(
        arguments[0] as String,
        result.getValue("status").jsonPrimitive.content,
        password?.let {
          aes(Cipher.DECRYPT_MODE, Base64.getDecoder().decode(it)).decodeToString()
        },
      )
    }
  }

  private fun await(what: String, condition: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!condition()) {
      check(System.nanoTime() < deadline) { "Not within 5 s: $what" }
      Thread.sleep(5)
    }
  }

  private fun SavedPasswords.answerQuestion(answer: PasswordAccessAnswer) {
    await("the question") { question.value != null }
    question.value!!.answer(answer)
  }

  private fun saved(password: String = "made-up") =
    store.save(PasswordEntry(SERVICE, ACCOUNT), SavedLogin(ACCOUNT, password.toByteArray())).also {
      store.used = 0
    }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * Nothing is read before the yes; then the saved login goes out, encrypted. The next request of
   * this connection isn't asked about, one of the next connection is.
   */
  @Test
  fun aYesForThisSession() {
    saved()
    val passwords = connection()
    passwords.request(request("1"))
    await("the question") { passwords.question.value != null }
    assertEquals(0, store.used)
    passwords.answerQuestion(PasswordAccessAnswer.SESSION)
    assertEquals(Triple("1", "OK", "made-up"), answer())
    assertNull(passwords.question.value)
    passwords.request(request("2"))
    assertEquals(Triple("2", "OK", "made-up"), answer())
    assertNull(storage.text)

    val next = connection()
    next.request(request("3"))
    next.answerQuestion(PasswordAccessAnswer.DENY)
    assertEquals(Triple("3", "ACCESS_DENIED", null), answer())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * Deny is answered at once, reads nothing, and isn't asked again on this connection.
   */
  @Test
  fun aNoAnswersAtOnce() {
    saved()
    val passwords = connection()
    passwords.request(request("1"))
    passwords.answerQuestion(PasswordAccessAnswer.DENY)
    assertEquals(Triple("1", "ACCESS_DENIED", null), answer())
    passwords.request(request("2", "SET", password = "other"))
    assertEquals(Triple("2", "ACCESS_DENIED", null), answer())
    assertEquals(0, store.used)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * "Always" holds for the same id with the same certificate, also after Ideate restarts. Another
   * certificate is asked, so the id alone opens nothing, and only the newest one is kept.
   */
  @Test
  fun alwaysIsForTheIdWithItsCertificate() {
    val first = connection("AA")
    first.request(request("1"))
    first.answerQuestion(PasswordAccessAnswer.ALWAYS)
    assertEquals("OK", answer().second)
    assertEquals("""{"backend-1":{"certificate":"AA"}}""", storage.text)

    // Ideate restarts: only the stored text is left.
    PasswordAccess.loadState(storage.text)
    val again = connection("AA")
    again.request(request("2"))
    assertEquals("OK", answer().second)

    val stranger = connection("BB")
    stranger.request(request("3"))
    stranger.answerQuestion(PasswordAccessAnswer.DENY)
    assertEquals("ACCESS_DENIED", answer().second)

    val restarted = connection("CC")
    restarted.request(request("4"))
    restarted.answerQuestion(PasswordAccessAnswer.ALWAYS)
    assertEquals("OK", answer().second)
    assertEquals("""{"backend-1":{"certificate":"CC"}}""", storage.text)
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/906 */
  @Test
  fun aDamagedListAllowsNothing() {
    PasswordAccess.loadState("""{"backend-1":""")
    assertFalse(PasswordAccess.isAllowed("backend-1", "AA", null))
    PasswordAccess.loadState("""{"backend-1":{"origin":"$HOST"}}""")
    assertFalse(PasswordAccess.isAllowed("backend-1", "AA", HOST))
  }

  /** Whether the user is asked, as each connection has it after a new start of Ideate. */
  private fun isAsked(certificate: String, origin: String?): Boolean {
    PasswordAccess.loadState(storage.text)
    return !PasswordAccess.isAllowed("backend-1", certificate, origin)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/907
   *
   * A backend on an SSH host is restarted and has a new certificate. "Always" still counts when the
   * same account of the same host names it, and then also for a reconnect by the link alone.
   */
  @Test
  fun alwaysOutlastsARestartOfTheBackend() {
    val first = connection("AA", HOST)
    first.request(request("1"))
    first.answerQuestion(PasswordAccessAnswer.ALWAYS)
    assertEquals("OK", answer().second)

    PasswordAccess.loadState(storage.text)
    val restarted = connection("BB", HOST)
    restarted.request(request("2"))
    assertEquals("OK", answer().second)
    assertFalse(isAsked("BB", null))
    assertTrue(isAsked("AA", null))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/907
   *
   * The same id proves nothing: a pasted link, another host key, another account of the host and
   * another id are asked.
   */
  @Test
  fun onlyTheSameAccountOfTheSameHostIsNotAsked() {
    PasswordAccess.allow("backend-1", "AA", HOST)
    assertTrue(isAsked("BB", null))
    assertTrue(isAsked("BB", "ssh:SHA256:other:someone"))
    assertTrue(isAsked("BB", "ssh:SHA256:made-up:other"))
    assertFalse(PasswordAccess.isAllowed("backend-2", "AA", HOST))
    assertFalse(isAsked("BB", HOST))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/907
   *
   * An "always" without an origin, e.g. from the first version's list, gets one only from a yes on
   * a connection that has one. A yes for a pasted link doesn't take it away again.
   */
  @Test
  fun anOriginComesOnlyFromAYes() {
    storage.text = """{"backend-1":"AA"}"""
    assertFalse(isAsked("AA", HOST))
    assertTrue(isAsked("BB", HOST))
    PasswordAccess.allow("backend-1", "BB", HOST)
    assertFalse(isAsked("CC", HOST))
    PasswordAccess.allow("backend-1", "DD", null)
    assertFalse(isAsked("EE", HOST))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * A login is saved, found, removed and then missing. A missing one is an answer too.
   */
  @Test
  fun aLoginIsSavedAndRemoved() {
    val passwords = connection()
    passwords.request(request("1"))
    passwords.answerQuestion(PasswordAccessAnswer.SESSION)
    assertEquals(Triple("1", "OK", null), answer())
    passwords.request(request("2", "SET", password = "new ü"))
    passwords.request(request("3"))
    passwords.request(request("4", "SET"))
    passwords.request(request("5"))
    assertEquals(
      listOf(
        Triple("2", "OK", null),
        Triple("3", "OK", "new ü"),
        Triple("4", "OK", null),
        Triple("5", "OK", null),
      ),
      List(4) { answer() },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * Two requests at once are one question, and both get the answer.
   */
  @Test
  fun twoRequestsAreOneQuestion() {
    saved()
    val passwords = connection()
    passwords.request(request("1"))
    passwords.request(request("2"))
    passwords.answerQuestion(PasswordAccessAnswer.SESSION)
    assertEquals(setOf("1", "2"), setOf(answer().first, answer().first))
    assertNull(passwords.question.value)
    assertEquals(1, log.count { "answer is" in it })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * Reading, saving and removing an entry that isn't IntelliJ's is refused without a question, also
   * for a backend that is always allowed.
   */
  @Test
  fun onlyEntriesOfIntelliJ() {
    PasswordAccess.allow("backend-1", "AA", null)
    val passwords = connection()
    val others = listOf("com.example.mail", "Not IntelliJ Platform", "")
    for (service in others) {
      passwords.request(request("read", service = service))
      assertEquals(Triple("read", "ACCESS_DENIED", null), answer())
      passwords.request(request("save", "SET", service, "stolen"))
      assertEquals(Triple("save", "ACCESS_DENIED", null), answer())
      passwords.request(request("remove", "SET", service))
      assertEquals(Triple("remove", "ACCESS_DENIED", null), answer())
    }
    assertEquals(0, store.used)
    assertNull(passwords.question.value)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * The backend stopped waiting (10 seconds or 2 minutes) and refuses the late answer: the next
   * request works all the same.
   */
  @Test
  fun aLateAnswerDoesNoHarm() {
    saved()
    val lifetime = LifetimeDefinition().also { lifetimes += it }
    val passwords = SavedPasswords(lifetime, "AA", null, store, log::add)
    passwords.connect { method, arguments ->
      calls += method to arguments
      error("Unknown request of $ACCOUNT")
    }
    passwords.request(request("late", "SET"))
    passwords.answerQuestion(PasswordAccessAnswer.SESSION)
    assertEquals(Triple("late", "OK", null), answer())
    passwords.request(request("next", "SET"))
    assertEquals(Triple("next", "OK", null), answer())
    assertNothingPrivateLogged()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * The backend doesn't give its key in time: that request fails, the next one is answered.
   */
  @Test
  fun aKeyThatNeverComes() {
    saved()
    val lifetime = LifetimeDefinition().also { lifetimes += it }
    val passwords = SavedPasswords(lifetime, "AA", null, store, log::add)
    passwords.connect { method, arguments ->
      calls += method to arguments
      if (method == "getEncryptionKey") throw CancellationException("Timed out")
    }
    passwords.request(request("1"))
    passwords.answerQuestion(PasswordAccessAnswer.SESSION)
    assertEquals(Triple("1", "ERROR", null), answer())
    passwords.request(request("2", "SET"))
    assertEquals(Triple("2", "OK", null), answer())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * The question closes with the connection, and a late click changes nothing.
   */
  @Test
  fun theQuestionEndsWithTheConnection() {
    saved()
    val passwords = connection()
    passwords.request(request("1"))
    await("the question") { passwords.question.value != null }
    val question = passwords.question.value!!
    lifetimes.last().terminate()
    await("no question") { passwords.question.value == null }
    question.answer(PasswordAccessAnswer.ALWAYS)
    Thread.sleep(50)
    assertNull(storage.text)
    assertEquals(0, store.used)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * A store that fails or refuses, and a request that can't be read, are answered; no name gets
   * into the log.
   */
  @Test
  fun everyFailureIsAnswered() {
    val passwords = connection()
    store.failure = IllegalStateException("cannot read $SERVICE of $ACCOUNT")
    passwords.request(request("1"))
    passwords.answerQuestion(PasswordAccessAnswer.SESSION)
    assertEquals(Triple("1", "ERROR", null), answer())
    store.failure = PasswordAccessDeniedException()
    passwords.request(request("2"))
    assertEquals(Triple("2", "ACCESS_DENIED", null), answer())
    passwords.request(JsonObject(request("3") - "attributes"))
    assertEquals(Triple("3", "ERROR", null), answer())
    assertTrue(log.any { "GET failed: IllegalStateException" in it }, "$log")
    assertNothingPrivateLogged()
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/906
   *
   * The topic's request reaches its receiver, and the log has only the topic's id.
   */
  @Test
  fun theTopicIsNotLogged() {
    val requests = mutableListOf<JsonObject>()
    val topics =
      RemoteTopicsLog(
        log::add,
        showSettings = {},
        documentSaved = {},
        credentialsRequest = requests::add,
      )
    topics.event(
      buildJsonObject {
        put("topicId", "com.intellij.credentialStore.CredentialsRequest")
        put("serializedEvent", request("1"))
      },
    )
    topics.event(JsonPrimitive("$SERVICE $ACCOUNT"))
    assertEquals(listOf(request("1")), requests)
    assertEquals(2, log.size)
    assertNothingPrivateLogged()
  }

  /** Bug: https://github.com/safeuq/ideate-editor/issues/906 */
  @Test
  fun theBackendLearnsTheKindOfStore() {
    connection()
    assertEquals(
      "setRemoteProviderType" to listOf<Any?>("MEMORY_ONLY"),
      calls.poll(5, TimeUnit.SECONDS),
    )
  }

  private fun assertNothingPrivateLogged() =
    assertTrue(log.none { ACCOUNT in it || "localhost" in it }, "$log")

  private companion object {
    const val HOST = "ssh:SHA256:made-up:someone"
    const val ACCOUNT = "made-up-account"
    const val SERVICE = "IntelliJ Platform Git HTTP — http://$ACCOUNT@localhost:1/r.git"
  }
}
