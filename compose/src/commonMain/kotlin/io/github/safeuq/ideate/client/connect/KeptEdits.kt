package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.session.LostEdit
import io.github.safeuq.ideate.client.session.sha256
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One file's edits the backend never confirmed, to put back at the next connection
 * (docs/plans/unconfirmed-edits.md): the file at [path] of [address], e.g. `/work/src/Main.java` of
 * `ssh:me@mac.local`. [base] is its text as last confirmed, [result] with the edits. [savedHash] is
 * the [sha256] of the text last known to be on disk; null when unknown. [project] is the host path
 * of the project the file was open in, [edits] what was typed. [restore]: the user pressed Restore.
 */
data class KeptEdit(
  val address: String,
  val path: String,
  val base: String,
  val result: String,
  val savedHash: String?,
  val project: String,
  val edits: List<LostEdit>,
  val restore: Boolean = false,
) {
  /** Only an SSH host's name and This device say which machine it is; a link's port doesn't. */
  val isSameMachine
    get() = address.startsWith("ssh:") || address == "termux"

  /** Puts itself back at the next connection to [project]; else the user is asked. */
  val goesBack
    get() = isSameMachine || restore

  /**
   * [base] may have text that was never saved: it is neither in the file nor in [edits]. Hashes the
   * text: not for each frame.
   */
  fun mayHaveUnsavedText() = savedHash != sha256(base)

  /** Without the texts, which must not get into a log. */
  override fun toString() =
    "KeptEdit($address:$path, ${base.length} and ${result.length} characters)"
}

/**
 * Keeps [KeptEdit]s in [folder], which only the user's account can read ([PrivateText]). Each text
 * is a file named by its [sha256], so an unchanged one isn't written again; `kept.json` names them.
 * It is replaced in one step after the texts are there: a process that ends in between leaves the
 * earlier edits.
 *
 * shortcut: written on the caller's thread, the UI's while the app runs. At most 2 MB for a file;
 * give it a thread of its own if typing stutters while disconnected.
 */
class KeptEdits(private val folder: File) {
  @Serializable
  private data class Entry(
    val address: String,
    val path: String,
    val base: String,
    val result: String,
    val savedHash: String? = null,
    val project: String,
    val edits: List<LostEdit>,
    val restore: Boolean = false,
  )

  private val index = PrivateText(folder.resolve(INDEX))
  private var written: List<KeptEdit>? = null
  private var leftOut = emptyList<KeptEdit>()

  @Synchronized
  fun read(): List<KeptEdit> {
    val stored = index.read() ?: return emptyList()
    val entries =
      try {
        Json.decodeFromString<List<Entry>>(stored)
      } catch (unreadable: IllegalArgumentException) {
        // Its message quotes the text.
        println("The kept edits can't be read: ${unreadable::class.simpleName}")
        return emptyList()
      }
    return entries.mapNotNull { entry ->
      val base = textOf(entry.base) ?: return@mapNotNull null
      val result = textOf(entry.result) ?: return@mapNotNull null
      KeptEdit(
        entry.address,
        entry.path,
        base,
        result,
        entry.savedHash,
        entry.project,
        entry.edits,
        entry.restore,
      )
    }
  }

  /** Null for a text that isn't what was kept. */
  private fun textOf(hash: String): String? {
    // [PrivateText] keeps no file for an empty text.
    val text = PrivateText(folder.resolve(hash)).read().orEmpty()
    return text.takeIf { sha256(it) == hash }
  }

  /** Keeps [edits] and nothing else; those above the limits are left out and returned. */
  @Synchronized
  fun write(edits: List<KeptEdit>): List<KeptEdit> {
    if (edits == written) return leftOut
    var left = MAX_ALL_CHARACTERS
    val tooLarge = mutableListOf<KeptEdit>()
    val entries = edits.mapNotNull { edit ->
      val size = edit.base.length + edit.result.length
      if (size > minOf(left, MAX_FILE_CHARACTERS)) {
        tooLarge += edit
        return@mapNotNull null
      }
      left -= size
      Entry(
        edit.address,
        edit.path,
        keep(edit.base),
        keep(edit.result),
        edit.savedHash,
        edit.project,
        edit.edits,
        edit.restore,
      )
    }
    index.write(if (entries.isEmpty()) "" else Json.encodeToString(entries))
    val named = entries.flatMap { listOf(it.base, it.result) } + INDEX
    folder.listFiles().orEmpty().filter { it.name !in named }.forEach(File::delete)
    written = edits
    leftOut = tooLarge
    return tooLarge
  }

  private fun keep(text: String): String {
    val hash = sha256(text)
    val file = folder.resolve(hash)
    if (!file.isFile && (folder.isDirectory || folder.mkdirs())) PrivateText(file).write(text)
    return hash
  }

  companion object {
    /** For [KeptEdit.base] and [KeptEdit.result] together. */
    const val MAX_FILE_CHARACTERS = 1_000_000
    const val MAX_ALL_CHARACTERS = 4_000_000
    private const val INDEX = "kept.json"
  }
}
