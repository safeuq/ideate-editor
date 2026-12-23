package io.github.safeuq.ideate.client.connect

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/**
 * How a saved connection gets a fresh join link (docs/connections.md, "History entry"). SSH comes
 * later.
 */
enum class ConnectionKind {
  LINK,
  TERMUX,
  /** Opened from the SSH page: not saved in history, the page lists the host's projects itself. */
  SSH,
}

/**
 * A backend the app connected to. [identity] is the
 * [io.github.safeuq.ideate.client.connection.ClientCertificate] the backend accepted, encoded: with
 * it the same [lastLink] works again after an app restart, until the backend restarts.
 */
data class SavedConnection(
  val kind: ConnectionKind,
  /**
   * For example `192.168.0.105:5990`, or `This device · smoke` for Termux (older entries keep `This
   * phone · smoke`).
   */
  val name: String,
  val host: String,
  val port: Int,
  /**
   * The project folder on the backend, e.g. `/data/data/com.termux/files/home/intellij/smoke`. Null
   * for a link whose backend hasn't named a project yet, and for link entries saved before each
   * project had its own.
   */
  val project: String?,
  val fingerprint: String,
  val lastLink: String,
  val identity: String,
  val openFile: String?,
  /** Milliseconds since 1970. */
  val lastConnected: Long,
) {
  /** One entry per project: of a backend address, or of Termux (its port can change). */
  val key: String
    get() =
      if (kind == ConnectionKind.TERMUX) "termux:$project"
      else "link:$host:$port" + project?.let { ":$it" }.orEmpty()

  /** Both are links to one backend address: they share its join link and accepted identity. */
  fun sameBackend(other: SavedConnection) =
    kind == ConnectionKind.LINK &&
      other.kind == ConnectionKind.LINK &&
      host == other.host &&
      port == other.port

  /** This entry has no project path, and [other] is the project it names, or it names none. */
  fun isReplacedBy(other: SavedConnection) =
    project == null &&
      other.project != null &&
      sameBackend(other) &&
      (" · " !in name || name == other.name)
}

/**
 * Saved connections, newest first, as a JSON array in [storage]. They hold client private keys,
 * which is fine in the app's private storage: a key only works with its backend's join token, and
 * only until that backend restarts. The format is the one the Android app wrote with org.json, so
 * existing history still reads.
 */
class ConnectionHistory(private val storage: StoredText) {
  fun entries(): List<SavedConnection> =
    Json.parseToJsonElement(storage.read() ?: "[]").jsonArray.map { element ->
      element.jsonObject.toSavedConnection()
    }

  /** Puts [entry] first; the other projects of its backend get its link and identity. */
  fun save(entry: SavedConnection) =
    write(
      listOf(entry) +
        entries()
          .filter { it.key != entry.key && !it.isReplacedBy(entry) }
          .map { if (it.sameBackend(entry)) it.sharing(entry) else it },
    )

  /** [accepted]'s link and identity on every entry of its backend; false when there is none. */
  fun renew(accepted: SavedConnection): Boolean {
    val entries = entries()
    if (entries.none { it.sameBackend(accepted) }) return false
    write(entries.map { if (it.sameBackend(accepted)) it.sharing(accepted) else it })
    return true
  }

  private fun SavedConnection.sharing(accepted: SavedConnection) =
    copy(
      fingerprint = accepted.fingerprint,
      lastLink = accepted.lastLink,
      identity = accepted.identity,
    )

  fun remove(entry: SavedConnection) = write(entries().filter { it.key != entry.key })

  private fun write(entries: List<SavedConnection>) =
    storage.write(JsonArray(entries.map { it.toJson() }).toString())

  private companion object {
    fun SavedConnection.toJson() = buildJsonObject {
      put("kind", kind.name)
      put("name", name)
      put("host", host)
      put("port", port)
      // org.json left out null values; reading treats a missing key and null alike.
      project?.let { put("project", it) }
      put("fingerprint", fingerprint)
      put("lastLink", lastLink)
      put("identity", identity)
      openFile?.let { put("openFile", it) }
      put("lastConnected", lastConnected)
    }

    fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    fun JsonObject.optionalText(key: String) = get(key)?.jsonPrimitive?.contentOrNull

    fun JsonObject.toSavedConnection() =
      SavedConnection(
        kind = ConnectionKind.valueOf(text("kind")),
        name = text("name"),
        host = text("host"),
        port = getValue("port").jsonPrimitive.int,
        project = optionalText("project"),
        fingerprint = text("fingerprint"),
        lastLink = text("lastLink"),
        identity = text("identity"),
        openFile = optionalText("openFile"),
        lastConnected = getValue("lastConnected").jsonPrimitive.long,
      )
  }
}
