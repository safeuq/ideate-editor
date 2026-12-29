package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdProjectId
import com.jetbrains.rd.ide.model.SettingChangeModel
import com.jetbrains.rd.ide.model.SettingsModel
import com.jetbrains.rd.util.lifetime.Lifetime

/**
 * One settings component that IntelliJ keeps equal on both sides (`RemoteSettingInfo`,
 * `InitialFromBackend`), such as `ProjectViewState`: the backend sends its values once the client
 * says the project is ready, afterwards each side sends its changes. The backend's IntelliJ writes
 * a project's into its workspace.xml; Ideate keeps no copy.
 *
 * [projectId] is null for a component of the application, such as `UISettings`: the backend ignores
 * its changes when they name a project (issue 1011).
 */
internal class SyncedSettings(
  private val model: SettingsModel,
  private val projectId: RdProjectId?,
  private val component: String,
  private val plugin: String = "com.intellij",
) {
  /**
   * Calls [changed] with each option's name and its value as JSON (`true`), null for IntelliJ's
   * default.
   */
  fun advise(lifetime: Lifetime, changed: (option: String, json: String?) -> Unit) =
    model.settingsChanges.advise(lifetime) { change ->
      if (change.projectId == projectId && change.componentName == component)
        changed(change.key.removePrefix("$component."), change.value?.let(::cborText))
    }

  /** Sends a change; [advise] hears it too, as a signal's own side does. */
  fun send(option: String, json: String?) =
    model.settingsChanges.fire(
      SettingChangeModel(
        projectId,
        "$component.$option",
        plugin,
        component,
        json?.let(::cborOf),
      ),
    )
}

/** A value travels as JSON in a CBOR text string: `true` is 64 74 72 75 65. */
// shortcut: texts of up to 23 bytes, enough for a switch or an enum name; longer ones need CBOR's
// length bytes.
internal fun cborOf(text: String): ByteArray {
  val bytes = text.encodeToByteArray()
  require(bytes.size < 24) { "Setting value of ${bytes.size} bytes" }
  return byteArrayOf((CBOR_TEXT or bytes.size).toByte()) + bytes
}

/**
 * Null when [bytes] isn't such a string; from 24 bytes on its length follows in 1, 2 or 4 bytes.
 */
internal fun cborText(bytes: ByteArray): String? {
  val short = (bytes.firstOrNull() ?: return null).toInt() - CBOR_TEXT
  val lengthBytes =
    when (short) {
      in 0..23 -> 0
      24 -> 1
      25 -> 2
      26 -> 4
      else -> return null
    }
  val start = 1 + lengthBytes
  if (bytes.size < start) return null
  val length =
    if (lengthBytes == 0) short.toLong()
    else (1..lengthBytes).fold(0L) { sum, index -> sum * 256 + bytes[index].toUByte().toInt() }
  return if (length == (bytes.size - start).toLong()) bytes.decodeToString(startIndex = start)
  else null
}

private const val CBOR_TEXT = 0x60
