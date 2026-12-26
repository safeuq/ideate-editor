package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.connect.StoredText
import kotlinx.serialization.json.Json

/**
 * Which entry is meant (IntelliJ's `CredentialAttributes`). No `toString` on purpose: the names
 * must not get into a log.
 */
class PasswordEntry(
  /** E.g. `IntelliJ Platform Git HTTP — http://someone@localhost:8080/r.git`. */
  val serviceName: String,
  val userName: String?,
  /** The backend keeps the password in its own memory; only the user name is saved. */
  val isPasswordMemoryOnly: Boolean = false,
)

/** A login (IntelliJ's `Credentials`), its [password] as UTF-8. No `toString`, as above. */
class SavedLogin(val userName: String?, val password: ByteArray?) {
  /** Saving an empty login removes the entry. */
  val isEmpty: Boolean
    get() = userName == null && (password == null || password.isEmpty())
}

/** The user, or the system, refused access to the store. */
class PasswordAccessDeniedException : Exception()

/** Where saved logins are kept on this device (IntelliJ's `CredentialStore`). Calls may block. */
interface PasswordStore {
  /** IntelliJ's `ProviderType`, e.g. `KEYCHAIN`: the backend tells the user how long it lasts. */
  val providerType: String

  /** The login of [entry], null when there is none. The caller clears its password. */
  fun read(entry: PasswordEntry): SavedLogin?

  fun save(entry: PasswordEntry, login: SavedLogin)

  fun remove(entry: PasswordEntry)
}

/** Keeps logins until the connection ends (Deviation D107, docs/deviations.md). */
class MemoryPasswordStore : PasswordStore {
  override val providerType = "MEMORY_ONLY"
  private val logins = HashMap<Pair<String, String?>, SavedLogin>()

  /** As `KeyChainCredentialStore`: one login per service, except for the bare prefix. */
  private fun key(entry: PasswordEntry, account: String?) =
    entry.serviceName to account.takeIf { entry.serviceName == SERVICE_NAME_PREFIX }

  private fun find(entry: PasswordEntry): SavedLogin? =
    logins[key(entry, entry.userName)]?.takeIf {
      entry.userName == null || it.userName == entry.userName
    }

  @Synchronized
  override fun read(entry: PasswordEntry): SavedLogin? =
    find(entry)?.let { SavedLogin(it.userName, it.password?.copyOf()) }

  @Synchronized
  override fun save(entry: PasswordEntry, login: SavedLogin) {
    val account = entry.userName ?: login.userName
    val password = login.password.takeUnless { entry.isPasswordMemoryOnly }
    logins[key(entry, account)] = SavedLogin(account, password?.copyOf())
  }

  @Synchronized
  override fun remove(entry: PasswordEntry) {
    if (find(entry) != null) logins.remove(key(entry, entry.userName))?.password?.fill(0)
  }
}

/** Every name IntelliJ saves under starts with this. */
const val SERVICE_NAME_PREFIX = "IntelliJ Platform"

/**
 * The backends with "Always Allow for This Backend": the backend's id with the fingerprint of its
 * certificate, e.g. `{"4c1f…": "F66A…"}`. The id alone proves nothing, any backend can send it; the
 * certificate is what the connection has checked. A backend makes a new one at every start, so it
 * is asked again then (Deviation D106, docs/deviations.md).
 */
object PasswordAccess {
  /** Where the list goes after each change. Set once at startup. */
  var storage: StoredText? = null

  /** This device's store, made for each connection. Set once at startup. */
  var newStore: () -> PasswordStore = ::MemoryPasswordStore

  private var always: Map<String, String> = emptyMap()

  /** A damaged [text] allows nothing, so Ideate asks again. */
  @Synchronized
  fun loadState(text: String?) {
    always =
      runCatching { Json.decodeFromString<Map<String, String>>(text ?: "{}") }
        .getOrDefault(emptyMap())
  }

  @Synchronized
  fun isAllowed(backendId: String, certificate: String) = always[backendId] == certificate

  /** Only the newest certificate of each backend is kept. */
  @Synchronized
  fun allow(backendId: String, certificate: String) {
    always = always + (backendId to certificate)
    storage?.write(Json.encodeToString(always))
  }
}
