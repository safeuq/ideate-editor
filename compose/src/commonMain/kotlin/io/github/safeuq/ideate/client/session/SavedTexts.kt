package io.github.safeuq.ideate.client.session

import java.security.MessageDigest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** The SHA-256 of [text] in hexadecimal digits. */
@OptIn(ExperimentalStdlibApi::class)
internal fun sha256(text: String): String =
  MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).toHexString()

/**
 * What is on disk of the files edited here, as a hash: the backend keeps a change in memory until
 * it saves, so after a crash the file can be older than the text it confirmed
 * (docs/plans/unconfirmed-edits.md). JetBrains Client keeps the same as `ThinClientVirtualFile`'s
 * saved stamp (`FrontendDocumentSaveListener`). Used on the rd thread only.
 *
 * @param readFile the text on disk; null when it can't be read
 */
internal class SavedTexts(private val readFile: (path: String, (String?) -> Unit) -> Unit) {
  private val hashes = mutableMapOf<String, String>()
  /** The newest read of a file, for one overtaken by a save. */
  private val reads = mutableMapOf<String, Any>()

  /** The [sha256] of the file at [path] as saved; null when unknown. */
  operator fun get(path: String): String? = hashes[path]

  /** The text of [path] changed here: from now on what is on disk matters. */
  fun edited(path: String) {
    if (path !in hashes && path !in reads) read(path)
  }

  /** The backend saved [path], or loaded it again; [text] when it is known. */
  fun saved(path: String, text: String?) {
    if (path !in hashes && path !in reads) return
    if (text == null) return read(path)
    reads.remove(path)
    hashes[path] = sha256(text)
  }

  fun renamed(old: String, new: String) {
    hashes.remove(old)?.let { hashes[new] = it }
    if (reads.remove(old) != null) read(new)
  }

  private fun read(path: String) {
    val turn = Any()
    hashes.remove(path)
    reads[path] = turn
    readFile(path) { text ->
      // A file that can't be read is asked for again at the next edit.
      if (reads[path] === turn) {
        reads.remove(path)
        if (text != null) hashes[path] = sha256(text)
      }
    }
  }
}

/**
 * `DocumentSaveEvent` of the topic `com.intellij.save.afterDocumentSaved`, e.g. `{"fileId":
 * {"serializedValue": "…"}, "documentModificationStamp": 12, "savedVersion": {"value": 3, "hash":
 * 9382}}`; without a version for a document no client has bound.
 */
internal class DocumentSaved(event: JsonObject) {
  val fileId = event["fileId"]?.let(::fileIdOf)
  private val version = event["savedVersion"] as? JsonObject
  val versionValue = (version?.get("value") as? JsonPrimitive)?.longOrNull
  val versionHash = (version?.get("hash") as? JsonPrimitive)?.longOrNull
}
