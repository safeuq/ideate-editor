package io.github.safeuq.ideate.client

import java.text.MessageFormat
import java.util.MissingResourceException
import java.util.ResourceBundle

/**
 * The user-facing texts, kept in `messages/IdeateBundle.properties` as IntelliJ keeps its texts in
 * a `DynamicBundle` (docs/plans/message-bundle.md). Java resources, so desktop and Android (the APK
 * packs this module's resources) read the same file.
 */
object IdeateBundle {
  private val bundle: ResourceBundle = ResourceBundle.getBundle("messages.IdeateBundle")

  /**
   * The text for [key], with `{0}`, `{1}`, … filled from [params] as `AbstractBundle.message` does.
   * A key missing from the file throws, naming the key, rather than showing the key on screen.
   */
  fun message(key: String, vararg params: Any): String {
    val pattern =
      try {
        bundle.getString(key)
      } catch (missingKey: MissingResourceException) {
        throw IllegalArgumentException(
          "No text for key '$key' in messages/IdeateBundle.properties",
          missingKey,
        )
      }
    return if (params.isEmpty()) pattern else MessageFormat.format(pattern, *params)
  }

  /** `AbstractBundle.messageOrNull`: null when the file has no [key]. */
  fun messageOrNull(key: String): String? = if (bundle.containsKey(key)) message(key) else null
}
