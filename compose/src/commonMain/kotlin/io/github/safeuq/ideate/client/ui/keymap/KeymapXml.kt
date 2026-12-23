package io.github.safeuq.ideate.client.ui.keymap

import com.jetbrains.rd.ide.model.KeyStrokeModel
import com.jetbrains.rd.ide.model.KeyboardShortcutModel

/** One shortcut of an action in a keymap, IntelliJ's `Shortcut`. */
sealed interface KeymapShortcut {
  /** `KeyboardShortcut`. Made with [keyboard], so equal shortcuts are equal here too. */
  data class Keyboard(val model: KeyboardShortcutModel) : KeymapShortcut

  /** `KeyboardModifierGestureShortcut`: `shift shift` ([KeyStrokeText.toText]), `dblClick`. */
  data class Gesture(val keystroke: String, val modifier: String) : KeymapShortcut

  /** `MouseShortcut` or `PressureShortcut`. Made with [mouse], so equal shortcuts are equal. */
  data class Mouse(val keystroke: String) : KeymapShortcut

  companion object {
    /** [text] as the client writes it: `ctrl button1` is `control button1`. */
    fun mouse(text: String): Mouse = Mouse(MouseStroke.parse(text)?.toText() ?: text)

    /**
     * [model] with AWT's old modifier bits and key characters left out, which the backend sends.
     */
    fun keyboard(model: KeyboardShortcutModel): Keyboard {
      fun plain(stroke: KeyStrokeModel) =
        KeyStrokeModel(
          KeyStrokeText.UNDEFINED_CHAR,
          stroke.keyCode,
          KeyStrokeText.modifiersOf(stroke.modifiers),
          stroke.onKeyRelease,
        )
      return Keyboard(
        KeyboardShortcutModel(plain(model.firstKeyStroke), model.secondKeyStroke?.let(::plain)),
      )
    }
  }
}

/** A keymap file, read and written as `KeymapImpl.readExternal` and `writeScheme` do. */
internal object KeymapXml {
  class Content(
    val name: String,
    val parentName: String?,
    /** Every `<action>`, in file order; an empty list takes the parent's shortcuts away. */
    val actions: Map<String, List<KeymapShortcut>>,
  )

  /** Fails with a message naming [path] when [text] isn't a keymap. */
  fun read(text: String, path: String): Content {
    val header = checkNotNull(KEYMAP.find(text)) { "No <keymap> in $path" }
    check(header.groupValues[2].isNotEmpty() || text.trimEnd().endsWith("</keymap>")) {
      "No </keymap> in $path"
    }
    val attributes = attributes(header.groupValues[1])
    return Content(
      checkNotNull(attributes["name"]) { "<keymap> without name in $path" },
      attributes["parent"],
      actions(text, path),
    )
  }

  private fun actions(text: String, path: String): Map<String, List<KeymapShortcut>> {
    val result = LinkedHashMap<String, List<KeymapShortcut>>()
    var actionId: String? = null
    val shortcuts = mutableListOf<KeymapShortcut>()
    fun stroke(attributes: Map<String, String>, name: String): KeyStrokeModel? =
      attributes[name]?.let { text ->
        checkNotNull(KeyStrokeText.parse(text)) { "Unreadable key stroke \"$text\" in $path" }
      }
    for (tag in TAG.findAll(text.replace(COMMENT, ""))) {
      val (closing, name, attributeText, selfClosing) = tag.destructured
      val attributes = attributes(attributeText)
      fun keystroke() = checkNotNull(attributes["keystroke"]) { "$name without keystroke in $path" }
      when (name) {
        "action" ->
          if (closing.isNotEmpty()) {
            val id = checkNotNull(actionId) { "</action> without <action> in $path" }
            result[id] = shortcuts.toList()
            actionId = null
          } else {
            val id = checkNotNull(attributes["id"]) { "<action> without id in $path" }
            if (selfClosing.isNotEmpty()) result[id] = emptyList()
            else {
              actionId = id
              shortcuts.clear()
            }
          }
        "keyboard-shortcut" ->
          if (closing.isEmpty())
            shortcuts +=
              KeymapShortcut.Keyboard(
                KeyboardShortcutModel(
                  checkNotNull(stroke(attributes, "first-keystroke")) {
                    "keyboard-shortcut without first-keystroke in $path"
                  },
                  stroke(attributes, "second-keystroke"),
                ),
              )
        "keyboard-gesture-shortcut" ->
          if (closing.isEmpty())
            shortcuts +=
              KeymapShortcut.Gesture(
                KeyStrokeText.toText(
                  checkNotNull(KeyStrokeText.parse(keystroke())) {
                    "Unreadable key stroke \"${keystroke()}\" in $path"
                  },
                ),
                checkNotNull(attributes["modifier"]) { "$name without modifier in $path" },
              )
        "mouse-shortcut" -> if (closing.isEmpty()) shortcuts += KeymapShortcut.mouse(keystroke())
      }
    }
    return result
  }

  /** `KeymapImpl.writeScheme` as `JDOMUtil.write` prints it: the actions sorted by id. */
  fun write(content: Content): String = buildString {
    append("<keymap version=\"1\" name=\"").append(escape(content.name)).append('"')
    content.parentName?.let { append(" parent=\"").append(escape(it)).append('"') }
    if (content.actions.isEmpty()) {
      append(" />")
      return@buildString
    }
    append(">\n")
    for ((actionId, shortcuts) in content.actions.toSortedMap()) {
      append("  <action id=\"").append(escape(actionId)).append('"')
      if (shortcuts.isEmpty()) {
        append(" />\n")
        continue
      }
      append(">\n")
      for (shortcut in shortcuts) append("    ").append(element(shortcut)).append('\n')
      append("  </action>\n")
    }
    append("</keymap>")
  }

  private fun element(shortcut: KeymapShortcut): String =
    when (shortcut) {
      is KeymapShortcut.Keyboard -> {
        val second =
          shortcut.model.secondKeyStroke?.let {
            " second-keystroke=\"${KeyStrokeText.toText(it)}\""
          }
        val first = KeyStrokeText.toText(shortcut.model.firstKeyStroke)
        "<keyboard-shortcut first-keystroke=\"$first\"${second.orEmpty()} />"
      }
      is KeymapShortcut.Gesture ->
        "<keyboard-gesture-shortcut keystroke=\"${escape(shortcut.keystroke)}\" " +
          "modifier=\"${escape(shortcut.modifier)}\" />"
      is KeymapShortcut.Mouse -> "<mouse-shortcut keystroke=\"${escape(shortcut.keystroke)}\" />"
    }

  private fun attributes(text: String): Map<String, String> =
    ATTRIBUTE.findAll(text).associate { it.groupValues[1] to unescape(it.groupValues[2]) }

  private val ESCAPES =
    listOf("&" to "&amp;", "<" to "&lt;", ">" to "&gt;", "\"" to "&quot;", "'" to "&apos;")

  fun escape(text: String) =
    ESCAPES.dropLast(1).fold(text) { result, (plain, escaped) -> result.replace(plain, escaped) }

  // "&amp;" last, so "&amp;lt;" gives "&lt;".
  fun unescape(text: String) =
    ESCAPES.reversed().fold(text) { result, (plain, escaped) -> result.replace(escaped, plain) }

  private val KEYMAP = Regex("""<keymap\b([^>]*?)(/?)>""")
  private val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
  private val TAG =
    Regex(
      """<(/?)(action|keyboard-shortcut|keyboard-gesture-shortcut|mouse-shortcut)\b([^>]*?)(/?)>""",
    )
  private val ATTRIBUTE = Regex("""([\w-]+)\s*=\s*"([^"]*)"""")
}
