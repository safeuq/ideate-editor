package io.github.safeuq.ideate.client.ui.keymap

import com.jetbrains.rd.ide.model.ActionBaseModel
import com.jetbrains.rd.ide.model.ActionRegistrationModel
import com.jetbrains.rd.ide.model.KeyStrokeModel
import com.jetbrains.rd.ide.model.KeyboardShortcutModel
import com.jetbrains.rd.ide.model.KeymapShortcutsModel

/**
 * IntelliJ's `KeyStrokeAdapter.getKeyStroke(String)`: a key stroke written as in the keymap files,
 * e.g. `meta shift O`, `control alt LEFT`, `alt BACK_SPACE`. Modifier and key names are read
 * without regard to case, as IntelliJ reads them. The codes are AWT's (`KeyEvent.VK_*`,
 * `InputEvent.*_DOWN_MASK`), written out so Android needs no java.awt.
 */
object KeyStrokeText {
  const val SHIFT = 0x40
  const val CONTROL = 0x80
  const val META = 0x100
  const val ALT = 0x200
  const val ALT_GRAPH = 0x2000

  /**
   * Every modifier bit, new style; the old `*_MASK` bits are mapped onto these by [modifiersOf].
   */
  const val ALL_MODIFIERS = SHIFT or CONTROL or META or ALT or ALT_GRAPH

  private val MODIFIERS =
    mapOf(
      "shift" to SHIFT,
      "ctrl" to CONTROL,
      "control" to CONTROL,
      "meta" to META,
      "alt" to ALT,
      "altgr" to ALT_GRAPH,
      "altgraph" to ALT_GRAPH,
    )

  /** `KeyEvent.VK_*` by the name after `VK_`, lower case: every key the 15 keymap files name. */
  val KEY_CODES: Map<String, Int> = buildMap {
    for (letter in 'a'..'z') put(letter.toString(), letter.uppercaseChar().code)
    for (digit in '0'..'9') put(digit.toString(), digit.code)
    for (number in 1..12) put("f$number", 0x6F + number)
    for (number in 0..9) put("numpad$number", 0x60 + number)
    put("enter", 0x0A)
    put("back_space", 0x08)
    put("tab", 0x09)
    put("cancel", 0x03)
    put("shift", 0x10)
    put("control", 0x11)
    put("alt", 0x12)
    put("pause", 0x13)
    put("escape", 0x1B)
    put("space", 0x20)
    put("page_up", 0x21)
    put("page_down", 0x22)
    put("end", 0x23)
    put("home", 0x24)
    put("left", 0x25)
    put("up", 0x26)
    put("right", 0x27)
    put("down", 0x28)
    put("comma", 0x2C)
    put("minus", 0x2D)
    put("period", 0x2E)
    put("slash", 0x2F)
    put("semicolon", 0x3B)
    put("equals", 0x3D)
    put("open_bracket", 0x5B)
    put("back_slash", 0x5C)
    put("close_bracket", 0x5D)
    put("multiply", 0x6A)
    put("add", 0x6B)
    put("subtract", 0x6D)
    put("divide", 0x6F)
    put("delete", 0x7F)
    put("insert", 0x9B)
    put("meta", 0x9D)
    put("back_quote", 0xC0)
    put("quote", 0xDE)
    put("plus", 0x0209)
    put("context_menu", 0x020D)
  }

  /** The stroke for [text]; null when a word is neither a modifier nor a key name. */
  fun parse(text: String): KeyStrokeModel? {
    val words = text.trim().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return null
    var modifiers = 0
    for (word in words.dropLast(1)) {
      modifiers = modifiers or (MODIFIERS[word.lowercase()] ?: return null)
    }
    val keyCode = KEY_CODES[words.last().lowercase()] ?: return null
    return KeyStrokeModel(UNDEFINED_CHAR, keyCode, modifiers, false)
  }

  /** [modifiers] with AWT's old `*_MASK` bits turned into the `*_DOWN_MASK` ones. */
  fun modifiersOf(modifiers: Int): Int {
    var result = modifiers and ALL_MODIFIERS
    if (modifiers and 0x1 != 0) result = result or SHIFT
    if (modifiers and 0x2 != 0) result = result or CONTROL
    if (modifiers and 0x4 != 0) result = result or META
    if (modifiers and 0x8 != 0) result = result or ALT
    if (modifiers and 0x20 != 0) result = result or ALT_GRAPH
    return result
  }

  fun same(left: KeyStrokeModel?, right: KeyStrokeModel?): Boolean =
    if (left == null || right == null) left == null && right == null
    else
      left.keyCode == right.keyCode && modifiersOf(left.modifiers) == modifiersOf(right.modifiers)

  /** `KeyEvent.CHAR_UNDEFINED`. */
  const val UNDEFINED_CHAR = '￿'
}

/**
 * The active keymap's shortcuts, IntelliJ's `KeymapImpl.getShortcuts` and `getActionIdList`, with
 * the backend's shortcuts filled in as JetBrains Client's `FrontendActionsRegistrationHost
 * .registerKeymapShortcuts` does.
 *
 * - An action the keymap file lists has exactly the shortcuts it lists there (none for `<action
 *   id="X"/>`); any other action has its parent keymap's (`getShortcutList`). A keymap whose name
 *   starts with "Mac OS X" swaps Ctrl and ⌘ in what it takes from its parent
 *   (`MacOSDefaultKeymap`).
 * - An action the chain gives no keyboard shortcut takes the backend's entry for the keymap's name.
 * - Every single-stroke Shift+letter or Shift+common-symbol shortcut is dropped
 *   (`removeUpperLetterShortcuts`, `ShortcutsKt.isUpperLetter`).
 *
 * The table is built again when the active keymap changes or new backend registrations come in.
 */
object KeymapShortcuts {
  /** One action's shortcuts: keyboard ones and `dblClick` gesture key strokes (`shift SHIFT`). */
  private class Entry(val keyboard: List<KeyboardShortcutModel>, val gestures: List<String>)

  internal class Table(
    val keymapName: String,
    val backend: Map<String, List<KeymapShortcutsModel>>,
    /** In keymap file order: the keymap's own actions, then its parent's. */
    val shortcuts: Map<String, List<KeyboardShortcutModel>>,
    val gestures: Map<String, List<String>>,
  )

  /**
   * `actionId → keymapShortcutsList` from `AsyncActionsModel.registerActions`, the latest per id.
   */
  @Volatile internal var backend: Map<String, List<KeymapShortcutsModel>> = emptyMap()

  /** `actionId → presentation text` from the same registrations, for the waiting status text. */
  @Volatile internal var backendTexts: Map<String, String> = emptyMap()

  @Volatile private var table: Table? = null

  /** Each keymap file read once: its `parent="…"` and its own actions. */
  private val parsed = mutableMapOf<String, Pair<String?, Map<String, Entry>>>()

  /** The backend's actions (`registerActions`); only ids and shortcuts are kept. */
  fun backendRegistered(actions: List<ActionRegistrationModel>) {
    val added = actions.filterIsInstance<ActionBaseModel>()
    if (added.isEmpty()) return
    backend = backend + added.associate { it.actionId to it.keymapShortcutsList }
    backendTexts =
      backendTexts +
        added.mapNotNull { action -> action.presentation?.text?.let { action.actionId to it } }
  }

  /** Whether the backend has registered [actionId], so a shortcut can run it there. */
  fun isBackendAction(actionId: String): Boolean = actionId in backend

  fun shortcutsOf(actionId: String): List<KeyboardShortcutModel> =
    current().shortcuts[actionId].orEmpty()

  /** The actions whose shortcut is [first], or [first] then [second], in keymap order. */
  fun actionIdsFor(first: KeyStrokeModel, second: KeyStrokeModel? = null): List<String> =
    actionIdsFor(current(), first, second)

  /** Whether some shortcut starts with [first] and has a second stroke. */
  fun hasSecondStroke(first: KeyStrokeModel, allowed: (String) -> Boolean = { true }): Boolean =
    current().shortcuts.any { (actionId, shortcuts) ->
      allowed(actionId) &&
        shortcuts.any { it.secondKeyStroke != null && KeyStrokeText.same(it.firstKeyStroke, first) }
    }

  /** Every (action id, second stroke) pair whose shortcut starts with [first], in keymap order. */
  fun secondStrokesAfter(
    first: KeyStrokeModel,
    allowed: (String) -> Boolean = { true },
  ): List<Pair<String, KeyStrokeModel>> =
    current().shortcuts.flatMap { (actionId, shortcuts) ->
      if (!allowed(actionId)) emptyList()
      else
        shortcuts
          .filter { it.secondKeyStroke != null && KeyStrokeText.same(it.firstKeyStroke, first) }
          .map { actionId to checkNotNull(it.secondKeyStroke) }
    }

  /** Actions by `dblClick` gesture, e.g. `shift SHIFT` → `SearchEverywhere`. */
  fun gestureActionIds(): Map<String, List<String>> = current().gestures

  internal fun actionIdsFor(
    table: Table,
    first: KeyStrokeModel,
    second: KeyStrokeModel?,
  ): List<String> =
    table.shortcuts
      .filterValues { shortcuts ->
        shortcuts.any {
          KeyStrokeText.same(it.firstKeyStroke, first) &&
            KeyStrokeText.same(it.secondKeyStroke, second)
        }
      }
      .keys
      .toList()

  private fun current(): Table {
    val keymapName = KeymapManager.activeKeymap.name
    val backendNow = backend
    table
      ?.takeIf { it.keymapName == keymapName && it.backend === backendNow }
      ?.let {
        return it
      }
    return tableFor(keymapName, backendNow).also { table = it }
  }

  internal fun tableFor(
    keymapName: String,
    backendNow: Map<String, List<KeymapShortcutsModel>> = emptyMap(),
  ): Table {
    val entries = resolve(keymapName)
    val shortcuts = LinkedHashMap<String, List<KeyboardShortcutModel>>()
    entries.forEach { (actionId, entry) -> shortcuts[actionId] = entry.keyboard }
    for ((actionId, keymaps) in backendNow) {
      if (shortcuts[actionId].isNullOrEmpty()) {
        val sent = keymaps.firstOrNull { it.keymapName == keymapName } ?: continue
        shortcuts[actionId] = sent.shortcuts.filterIsInstance<KeyboardShortcutModel>()
      }
    }
    for ((actionId, boundTo) in BOUND_ACTIONS) if (shortcuts[actionId].isNullOrEmpty())
      shortcuts[boundTo]?.let { shortcuts[actionId] = it }
    val kept = LinkedHashMap<String, List<KeyboardShortcutModel>>()
    shortcuts.forEach { (actionId, list) -> kept[actionId] = list.filterNot(::isUpperLetter) }
    val gestures = LinkedHashMap<String, MutableList<String>>()
    entries.forEach { (actionId, entry) ->
      entry.gestures.forEach { gesture ->
        gestures.getOrPut(gesture) { mutableListOf() } += actionId
      }
    }
    return Table(keymapName, backendNow, kept, gestures)
  }

  /** `getShortcutList` for every action [keymapName] or its parents list. */
  private fun resolve(keymapName: String): Map<String, Entry> {
    val (parentName, own) = parse(keymapName)
    if (parentName == null) return own
    val swap = keymapName.startsWith(Keymap.MAC_OS_X_KEYMAP)
    val result = LinkedHashMap(own)
    for ((actionId, entry) in resolve(parentName)) {
      if (actionId in own) continue
      result[actionId] =
        if (!swap) entry else Entry(entry.keyboard.map(::swapControlAndMeta), entry.gestures)
    }
    return result
  }

  private fun parse(keymapName: String): Pair<String?, Map<String, Entry>> =
    synchronized(parsed) {
      parsed.getOrPut(keymapName) {
        val path = "keymaps/$keymapName.xml"
        val text =
          checkNotNull(KeymapShortcuts::class.java.classLoader.getResourceAsStream(path)) {
              "Missing keymap resource $path"
            }
            .use { it.readBytes().decodeToString() }
        val own = parseKeymap(text, path)
        PLUGIN_SHORTCUTS[keymapName]?.forEach { (actionId, strokes) ->
          val added = strokes.map {
            KeyboardShortcutModel(checkNotNull(KeyStrokeText.parse(it)), null)
          }
          val listed = own[actionId]
          own[actionId] =
            Entry((listed?.keyboard.orEmpty() + added).distinct(), listed?.gestures.orEmpty())
        }
        PARENT.find(text)?.groupValues?.get(1) to own
      }
    }

  /**
   * The terminal plugin's own `<keyboard-shortcut keymap="…">` lines for the actions the terminal
   * runs itself (`plugin.xml` and `intellij.terminal.frontend.xml`), and the logpoint plugin's for
   * AddLogpoint (`intellij.debugger.logpoints.frontend.xml`). The backend never registers these,
   * and IntelliJ adds them to the named keymap, so its children inherit them: Emacs gets Ctrl+C
   * from `$default`, and the macOS keymaps get ⌘C through the Ctrl/⌘ swap.
   */
  private val PLUGIN_SHORTCUTS: Map<String, Map<String, List<String>>> =
    mapOf(
      "\$default" to
        mapOf(
          "Terminal.CopySelectedText" to listOf("control C", "control INSERT"),
          "Terminal.Paste" to listOf("control V", "shift INSERT"),
          "AddLogpoint" to listOf("control alt F8"),
          "Terminal.NewTab" to listOf("control shift T"),
          "Terminal.LineUp" to listOf("control UP"),
          "Terminal.LineDown" to listOf("control DOWN"),
          "Terminal.PageUp" to listOf("shift PAGE_UP"),
          "Terminal.PageDown" to listOf("shift PAGE_DOWN"),
        ),
      "Default for XWin" to
        mapOf(
          "Terminal.CopySelectedText" to listOf("control shift C", "control C", "control INSERT"),
          "Terminal.Paste" to listOf("control shift V", "control V", "shift INSERT"),
          // The logpoint plugin removes `control alt F8` here, GNOME and KDE (children of XWin):
          // this entry hides the parent's.
          "AddLogpoint" to listOf("control alt 8"),
        ),
      // Terminal.NewTab's ⌘T replaces the ⌘⇧T the swap would give (`replace-all="true"`).
      "Mac OS X" to
        mapOf(
          "Terminal.ClearBuffer" to listOf("meta K"),
          "Terminal.NewTab" to listOf("meta T"),
          "Terminal.SelectAll" to listOf("meta A"),
        ),
      "Mac OS X 10.5+" to
        mapOf(
          "Terminal.ClearBuffer" to listOf("meta K"),
          "Terminal.NewTab" to listOf("meta T"),
          "Terminal.SelectAll" to listOf("meta A"),
        ),
    )

  /**
   * Actions declared with `use-shortcut-of` (`KeymapManagerEx.bindShortcuts`): they have the other
   * action's shortcuts in every keymap. `intellij.terminal.frontend.xml`'s Terminal.Find uses
   * Find's.
   */
  private val BOUND_ACTIONS =
    mapOf(
      "Terminal.Find" to "Find",
      "Terminal.CloseTab" to "CloseContent",
      "TW.SplitRight" to "SplitVertically",
      "TW.SplitAndMoveRight" to "MoveTabRight",
      "TW.SplitDown" to "SplitHorizontally",
      "TW.SplitAndMoveDown" to "MoveTabDown",
      "TW.Unsplit" to "Unsplit",
      "TW.MoveToNextSplitter" to "NextSplitter",
      "TW.MoveToPreviousSplitter" to "PrevSplitter",
    )

  /** The `<action>` elements of a keymap file, in file order. */
  private fun parseKeymap(text: String, path: String): MutableMap<String, Entry> {
    val result = LinkedHashMap<String, Entry>()
    var actionId: String? = null
    val keyboard = mutableListOf<KeyboardShortcutModel>()
    val gestures = mutableListOf<String>()
    fun stroke(attributes: Map<String, String>, name: String): KeyStrokeModel? =
      attributes[name]?.let { text ->
        checkNotNull(KeyStrokeText.parse(text)) { "Unreadable key stroke \"$text\" in $path" }
      }
    for (tag in TAG.findAll(text.replace(COMMENT, ""))) {
      val (closing, name, attributeText, selfClosing) = tag.destructured
      val attributes =
        ATTRIBUTE.findAll(attributeText).associate { it.groupValues[1] to it.groupValues[2] }
      when (name) {
        "action" ->
          if (closing.isNotEmpty()) {
            val id = checkNotNull(actionId) { "</action> without <action> in $path" }
            result[id] = Entry(keyboard.toList(), gestures.toList())
            actionId = null
          } else {
            val id = checkNotNull(attributes["id"]) { "<action> without id in $path" }
            if (selfClosing.isNotEmpty()) result[id] = Entry(emptyList(), emptyList())
            else {
              actionId = id
              keyboard.clear()
              gestures.clear()
            }
          }
        "keyboard-shortcut" ->
          keyboard +=
            KeyboardShortcutModel(
              checkNotNull(stroke(attributes, "first-keystroke")) {
                "keyboard-shortcut without first-keystroke in $path"
              },
              stroke(attributes, "second-keystroke"),
            )
        "keyboard-gesture-shortcut" ->
          if (attributes["modifier"] == "dblClick") attributes["keystroke"]?.let { gestures += it }
      }
    }
    return result
  }

  /** `MacOSDefaultKeymap.mapModifiers`: Ctrl becomes ⌘ and ⌘ becomes Ctrl. */
  private fun swapControlAndMeta(shortcut: KeyboardShortcutModel): KeyboardShortcutModel {
    fun swap(stroke: KeyStrokeModel): KeyStrokeModel {
      val modifiers = KeyStrokeText.modifiersOf(stroke.modifiers)
      var swapped = modifiers and (KeyStrokeText.CONTROL or KeyStrokeText.META).inv()
      if (modifiers and KeyStrokeText.CONTROL != 0) swapped = swapped or KeyStrokeText.META
      if (modifiers and KeyStrokeText.META != 0) swapped = swapped or KeyStrokeText.CONTROL
      return KeyStrokeModel(stroke.keyChar, stroke.keyCode, swapped, stroke.onKeyRelease)
    }
    return KeyboardShortcutModel(
      swap(shortcut.firstKeyStroke),
      shortcut.secondKeyStroke?.let(::swap),
    )
  }

  /** `ShortcutsKt.isUpperLetter`: one stroke, Shift alone, a letter or a common symbol. */
  private fun isUpperLetter(shortcut: KeyboardShortcutModel): Boolean {
    if (shortcut.secondKeyStroke != null) return false
    val stroke = shortcut.firstKeyStroke
    if (KeyStrokeText.modifiersOf(stroke.modifiers) != KeyStrokeText.SHIFT) return false
    return stroke.keyCode in 0x41..0x5A || stroke.keyCode in COMMON_SYMBOLS
  }

  /** `ShortcutsKt.COMMON_SYMBOLS`: = - . , / \ ; ' ` */
  private val COMMON_SYMBOLS = setOf(0x3D, 0x2D, 0x2E, 0x2C, 0x2F, 0x5C, 0x3B, 0xDE, 0xC0)

  private val PARENT = Regex("""<keymap\s[^>]*\bparent="([^"]*)"""")
  private val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
  private val TAG =
    Regex(
      """<(/?)(action|keyboard-shortcut|keyboard-gesture-shortcut|mouse-shortcut)\b([^>]*?)(/?)>""",
    )
  private val ATTRIBUTE = Regex("""([\w-]+)\s*=\s*"([^"]*)"""")
}
