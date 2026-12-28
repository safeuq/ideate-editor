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

  private val KEY_NAMES: Map<Int, String> =
    KEY_CODES.entries.associate { (name, keyCode) -> keyCode to name }

  /** `KeyStrokeAdapter.toString`: `shift ctrl meta alt l`; `#` and hex for a key with no name. */
  fun toText(stroke: KeyStrokeModel): String = buildString {
    val modifiers = modifiersOf(stroke.modifiers)
    if (modifiers and SHIFT != 0) append("shift ")
    if (modifiers and CONTROL != 0) append("ctrl ")
    if (modifiers and META != 0) append("meta ")
    if (modifiers and ALT != 0) append("alt ")
    if (modifiers and ALT_GRAPH != 0) append("altGraph ")
    append(KEY_NAMES[stroke.keyCode] ?: "#${stroke.keyCode.toString(16)}")
  }

  /**
   * The stroke for [text]; null when a word is neither a modifier nor a key name. `AWTKeyStroke`
   * writes `pressed` before the key, e.g. `meta pressed DOWN`.
   */
  fun parse(text: String): KeyStrokeModel? {
    val words = text.trim().split(' ').filter { it.isNotEmpty() && it != "pressed" }
    if (words.isEmpty()) return null
    var modifiers = 0
    for (word in words.dropLast(1)) {
      modifiers = modifiers or (MODIFIERS[word.lowercase()] ?: return null)
    }
    val key = words.last().lowercase()
    val keyCode =
      (if (key.startsWith('#')) key.drop(1).toIntOrNull(16) else KEY_CODES[key]) ?: return null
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
  internal class Table(
    val keymap: Keymap,
    val backend: Map<String, List<KeymapShortcutsModel>>,
    /** In keymap file order: the keymap's own actions, then its parent's. */
    val all: Map<String, List<KeymapShortcut>>,
  ) {
    /** The keyboard shortcuts of [all]. */
    val shortcuts: Map<String, List<KeyboardShortcutModel>> = all.mapValues { (_, shortcuts) ->
      keyboardOf(shortcuts)
    }

    /** Actions by `dblClick` gesture key stroke (`shift SHIFT`). */
    val gestures: Map<String, List<String>> =
      buildMap<String, MutableList<String>> {
        for ((actionId, shortcuts) in all) for (shortcut in shortcuts) if (
          shortcut is KeymapShortcut.Gesture && shortcut.modifier.equals("dblClick", true)
        )
          getOrPut(shortcut.keystroke) { mutableListOf() } += actionId
      }
  }

  private fun keyboardOf(shortcuts: List<KeymapShortcut>): List<KeyboardShortcutModel> =
    shortcuts.filterIsInstance<KeymapShortcut.Keyboard>().map { it.model }

  /**
   * `actionId → keymapShortcutsList` from `AsyncActionsModel.registerActions`, the latest per id.
   */
  @Volatile internal var backend: Map<String, List<KeymapShortcutsModel>> = emptyMap()

  /** `actionId → presentation text` from the same registrations, for the waiting status text. */
  @Volatile internal var backendTexts: Map<String, String> = emptyMap()

  @Volatile private var table: Table? = null

  /** Each bundled keymap file's own actions, read once. */
  private val parsed = mutableMapOf<String, Map<String, List<KeymapShortcut>>>()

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

  /** Every shortcut [keymap] gives, its parents' and the backend's included. */
  internal fun allShortcuts(keymap: Keymap): Map<String, List<KeymapShortcut>> =
    tableFor(keymap, backend).all

  /** The action [actionId] takes its shortcuts from (`ActionManagerEx.getActionBinding`). */
  internal fun boundTo(actionId: String): String? = BOUND_ACTIONS[actionId]

  /**
   * Whether [actionId] has another action's shortcuts in [inKeymap] and none of its own there or in
   * a parent (`hasAssociatedShortcutsInHierarchy`).
   */
  internal fun isBorrowed(
    actionId: String,
    inKeymap: Keymap = KeymapManager.activeKeymap,
  ): Boolean =
    boundTo(actionId) != null &&
      generateSequence(inKeymap) { keymap ->
          keymap.parentName?.let {
            KeymapManager.findKeymap(it) ?: KeymapManager.loadBundledKeymap(it)
          }
        }
        .none { actionId in (it.own ?: parse(it)) }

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

  /** The actions of a click or a turn of the wheel, in keymap order. */
  fun mouseActionIds(stroke: MouseStroke): List<String> {
    // A third quick click is no double click.
    if (stroke.clicks > 2) return emptyList()
    val shortcut = KeymapShortcut.Mouse(stroke.toText())
    return current().all.filterValues { shortcut in it }.keys.toList()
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
    val keymap = KeymapManager.activeKeymap
    val backendNow = backend
    table
      ?.takeIf { it.keymap === keymap && it.backend === backendNow }
      ?.let {
        return it
      }
    return tableFor(keymap, backendNow).also { table = it }
  }

  internal fun tableFor(
    keymap: Keymap,
    backendNow: Map<String, List<KeymapShortcutsModel>> = emptyMap(),
  ): Table {
    val shortcuts = resolve(keymap, backendNow)
    for ((actionId, boundTo) in BOUND_ACTIONS) if (
      shortcuts[actionId].isNullOrEmpty() && keymap.own?.containsKey(actionId) != true
    )
      shortcuts[boundTo]?.let { shortcuts[actionId] = it }
    return Table(
      keymap,
      backendNow,
      shortcuts.mapValues { (_, list) ->
        list.filterNot { it is KeymapShortcut.Keyboard && isUpperLetter(it.model) }
      },
    )
  }

  /**
   * `registerShortcuts`: an action [keymap] gives no keyboard shortcut takes the ones the backend
   * sent for the keymap of that name. One the user took every shortcut from stays without.
   */
  private fun fillFromBackend(
    shortcuts: MutableMap<String, List<KeymapShortcut>>,
    keymap: Keymap,
    backendNow: Map<String, List<KeymapShortcutsModel>>,
  ) {
    for ((actionId, keymaps) in backendNow) {
      // The backend sends what they borrow in its own keymap, e.g. $default's F4 for macOS's ⌘↓.
      if (actionId in BOUND_ACTIONS) continue
      if (keymap.own?.containsKey(actionId) == true) continue
      val listed = shortcuts[actionId].orEmpty()
      if (listed.any { it is KeymapShortcut.Keyboard }) continue
      val sent = keymaps.firstOrNull { it.keymapName == keymap.name } ?: continue
      shortcuts[actionId] =
        listed +
          sent.shortcuts.filterIsInstance<KeyboardShortcutModel>().map(KeymapShortcut::keyboard)
    }
  }

  /**
   * `getShortcutList` for every action [keymap] or its parents list. The backend's are filled in at
   * each step, as `registerKeymapShortcuts` adds them to every keymap by name: "macOS copy", which
   * the backend may not know, has what was sent for its parent.
   */
  private fun resolve(
    keymap: Keymap,
    backendNow: Map<String, List<KeymapShortcutsModel>>,
  ): MutableMap<String, List<KeymapShortcut>> {
    val own = keymap.own ?: parse(keymap)
    val result = LinkedHashMap(own)
    val parentName = keymap.parentName
    if (parentName == null) {
      fillFromBackend(result, keymap, backendNow)
      return result
    }
    val parent = KeymapManager.findKeymap(parentName) ?: KeymapManager.loadBundledKeymap(parentName)
    val swap = !keymap.canModify && keymap.name.startsWith(Keymap.MAC_OS_X_KEYMAP)
    for ((actionId, shortcuts) in resolve(parent, backendNow)) {
      if (actionId in own) continue
      result[actionId] = if (swap) shortcuts.map(::swapControlAndMeta) else shortcuts
    }
    fillFromBackend(result, keymap, backendNow)
    return result
  }

  private fun parse(keymap: Keymap): Map<String, List<KeymapShortcut>> =
    synchronized(parsed) {
      parsed.getOrPut(keymap.name) {
        val path = checkNotNull(keymap.resourcePath) { "${keymap.name} has no file" }
        val text =
          checkNotNull(KeymapShortcuts::class.java.classLoader.getResourceAsStream(path)) {
              "Missing keymap resource $path"
            }
            .use { it.readBytes().decodeToString() }
        val own = LinkedHashMap(KeymapXml.read(text, path).actions)
        PLUGIN_SHORTCUTS[keymap.name]?.forEach { (actionId, strokes) ->
          val added = strokes.map {
            KeymapShortcut.Keyboard(
              KeyboardShortcutModel(checkNotNull(KeyStrokeText.parse(it)), null),
            )
          }
          own[actionId] = (own[actionId].orEmpty() + added).distinct()
        }
        own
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
   * Find's, `ExternalSystemActions.xml` has the last four.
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
      "ExternalSystem.DetachProject" to "\$Delete",
      "ExternalSystem.OpenConfig" to "EditSource",
      "ExternalSystem.ExpandAll" to "ExpandAll",
      "ExternalSystem.CollapseAll" to "CollapseAll",
    )

  /** `MacOSDefaultKeymap.convertShortcutFromParent`. */
  private fun swapControlAndMeta(shortcut: KeymapShortcut): KeymapShortcut =
    when (shortcut) {
      is KeymapShortcut.Keyboard -> KeymapShortcut.Keyboard(swapControlAndMeta(shortcut.model))
      is KeymapShortcut.Mouse ->
        KeymapShortcut.mouse(
          shortcut.keystroke.split(' ').joinToString(" ") { word ->
            when (word) {
              "control",
              "ctrl" -> "meta"
              "meta" -> "control"
              else -> word
            }
          },
        )
      is KeymapShortcut.Gesture -> shortcut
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
}
