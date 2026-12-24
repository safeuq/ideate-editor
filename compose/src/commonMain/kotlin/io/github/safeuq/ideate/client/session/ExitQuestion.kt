package io.github.safeuq.ideate.client.session

import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.StoredText

/**
 * The backend's question before the client leaves its last project
 * (`GatewayExitCustomizationInfo`), e.g. title "Stop the IDE Backend or Keep It Running", [primary]
 * "Close and Stop", [secondary] "Close and Keep Running", no [third]. [key] names the question for
 * "Don't ask again".
 */
data class ExitQuestion(
  val key: String,
  val title: String,
  val text: String,
  val primary: String,
  val secondary: String?,
  val third: String?,
)

/**
 * The backend's [text] with "Ideate" for "the JetBrains Client" or "JetBrains Client", the rest
 * unchanged (docs/deviations.md D15).
 */
internal fun withOwnName(text: String): String =
  text.replace(Regex("(the )?JetBrains Client"), IdeateBundle.message("product.name"))

/**
 * `DefaultGatewayExitCustomizationProvider.rememberId`: IntelliJ's own question. Its primary action
 * stops the backend, whether it was asked or not; another provider's may do anything.
 */
internal const val STOP_OR_KEEP_RUNNING = "DefaultGatewayExitMsg"

/** The answers, numbered as `UnattendedHostClientApplicationListener.processDialogShowResult`. */
enum class ExitAnswer(val code: Int) {
  PRIMARY(0),
  SECONDARY(1),
  CANCEL(2),
  THIRD(3),
}

/**
 * The answers "Don't ask again" keeps, one `name=code` line each, under JetBrains Client's
 * `PropertiesComponent` name: `UNATTHSTCLNT_ON_CLOSE` and the question's key. The one for closing
 * running processes is `processCloseConfirmation=TERMINATE`.
 */
internal object ExitChoices {
  private const val KEY_PREFIX = "UNATTHSTCLNT_ON_CLOSE"
  private const val PROCESS_CLOSE = "processCloseConfirmation"

  fun read(store: StoredText?, key: String): ExitAnswer? =
    store.choices()[KEY_PREFIX + key]?.toIntOrNull()?.let { code ->
      ExitAnswer.entries.firstOrNull { it.code == code && it != ExitAnswer.CANCEL }
    }

  fun write(store: StoredText?, key: String, answer: ExitAnswer) =
    store.choose(KEY_PREFIX + key, answer.code.toString())

  /** What closing a running process's tab does, by a tick made in Ideate; null without one. */
  fun processClose(store: StoredText?): ProcessClose? =
    store.choices()[PROCESS_CLOSE]?.let { saved ->
      ProcessClose.entries.firstOrNull { it.name == saved }
    }

  /**
   * Deviation D24 (docs/deviations.md): kept here, where JetBrains Client writes it to
   * `options/ide.general.xml`.
   */
  fun writeProcessClose(store: StoredText?, close: ProcessClose) =
    store.choose(PROCESS_CLOSE, close.name)
}

/** The choices kept in a file of `name=value` lines. */
internal fun StoredText?.choices(): Map<String, String> =
  this?.read()
    .orEmpty()
    .lines()
    .filter { '=' in it }
    .associate { it.substringBefore('=') to it.substringAfter('=') }

/** Keeps [value] under [name]; null removes the line. */
internal fun StoredText?.choose(name: String, value: String?) {
  this ?: return
  val kept = if (value == null) choices() - name else choices() + (name to value)
  write(kept.entries.joinToString("\n") { "${it.key}=${it.value}" })
}
