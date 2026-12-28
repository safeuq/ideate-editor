package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.ActionMenus
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DebugTab
import io.github.safeuq.ideate.client.session.DebugValue
import io.github.safeuq.ideate.client.session.DebugVariables
import io.github.safeuq.ideate.client.session.EVALUATE_EXPRESSION
import io.github.safeuq.ideate.client.session.FocusedValues
import io.github.safeuq.ideate.client.session.JavaRenderer
import io.github.safeuq.ideate.client.session.JavaSession
import io.github.safeuq.ideate.client.session.PinnedMember
import io.github.safeuq.ideate.client.session.ValueTree
import io.github.safeuq.ideate.client.ui.keymap.isKeyOf

/** The pinned members of the project's values, and what pins one or takes the pin away. */
internal class Pins(
  val members: Set<PinnedMember> = emptySet(),
  private val toggle: (PinnedMember) -> Unit = {},
) {
  /** A click on [row]'s icon. */
  fun toggle(variables: DebugVariables, row: Int) {
    variables.rows[row]?.let(variables::pinnedMember)?.let(toggle)
  }

  /** `XDebuggerPinToTopAction`; null where nothing can be pinned, e.g. for an array's element. */
  fun entry(variables: DebugVariables, value: DebugValue): MenuItem? {
    if (value.pin?.canBePinned != true) return null
    val isPinned = variables.isPinned(value, members)
    return MenuItem(
      if (isPinned) IdeateBundle.message("debug.unpin")
      else IdeateBundle.message("debug.pin.to.top"),
      enabled = variables.pinnedMember(value) != null,
      iconPath = if (isPinned) UNPINNED_ICON else PINNED_ICON,
    ) {
      toggle(variables, value.id)
    }
  }

  companion object {
    const val PINNED_ICON = "expui/debugger/pinToTop/pinnedItem.svg"
    const val UNPINNED_ICON = "expui/debugger/pinToTop/unpinnedItem.svg"
  }
}

/** What Java's debugger adds to the menu of a value; [session] says what is there. */
internal class JavaActions(
  private val session: JavaSession,
  private val showInstances: (row: Int) -> Unit,
  private val calculateRetainedSize: (row: Int) -> Unit,
  private val muteRenderers: (Boolean) -> Unit,
  /**
   * Null in the Evaluate dialog, whose menu (`XDebugger.Evaluation.Dialog.Tree.Popup`) lacks it.
   */
  private val customizeDataViews: (() -> Unit)?,
) {
  /** After Add to Watches: `ShowInstancesByClassAction`, `CalculateRetainedSizeAction`. */
  fun ofObject(value: DebugValue?): List<MenuEntry> {
    val javaObject = value?.javaObject
    return listOfNotNull(
      MenuItem(
        if (javaObject == null) IdeateBundle.message("debug.show.instances")
        else
          IdeateBundle.message("debug.show.objects", javaObject.typeName.substringAfterLast('.')),
        enabled = javaObject?.canGetInstances == true,
      ) {
        value?.let { showInstances(it.id) }
      },
      MenuItem(
          IdeateBundle.message("debug.calculate.retained.size"),
          enabled = javaObject != null,
        ) {
          value?.let { calculateRetainedSize(it.id) }
        }
        .takeIf { session.canEvaluate && session.memoryAgent },
    )
  }

  /** After View as: `MuteRenderersAction`, `CustomizeContextViewAction`. */
  fun ofView(): List<MenuEntry> =
    listOfNotNull(
      MenuItem(IdeateBundle.message("debug.mute.renderers"), checked = session.renderersMuted) {
        muteRenderers(!session.renderersMuted)
      },
      customizeDataViews?.let {
        MenuItem(IdeateBundle.message("debug.customize.data.views"), onClick = it)
      },
    )
}

/** The [JavaActions] of [tab]'s variables, or of [tree], the Evaluate dialog's result. */
internal fun javaActions(session: ClientSession, tab: DebugTab, tree: ValueTree? = null) =
  tab.java?.let { java ->
    JavaActions(
      java,
      showInstances = { session.showInstances(tab.id, it, tree) },
      calculateRetainedSize = { session.calculateRetainedSize(tab.id, it, tree) },
      muteRenderers = { session.muteRenderers(tab.id, it) },
      customizeDataViews = session::customizeDataViews.takeIf { tree == null },
    )
  }

/**
 * `XDebugger.ValueGroup`: what the menu and the keys do with the selected values of the variables
 * or of the Evaluate dialog's result. What takes one value gets the first
 * (`XDebuggerTreeSplitActionBase.getSelectedNode`).
 */
internal class ValueActions(
  private val edit: (row: Int) -> Unit = {},
  private val copy: (rows: List<Int>) -> Unit = {},
  private val compareWithClipboard: (rows: List<Int>) -> Unit = {},
  private val copyName: (name: String) -> Unit = {},
  /** Opens the Evaluate dialog with a row's expression; null while nothing can be evaluated. */
  private val evaluate: ((row: Int?) -> Unit)? = null,
  private val focused: FocusedValues = FocusedValues(),
  private val watch: (rows: List<Int>) -> Unit = {},
  private val jump: (row: Int, type: Boolean) -> Unit = { _, _ -> },
  private val createRenderer: (row: Int) -> Unit = {},
  private val setRenderer: (rows: List<Int>, JavaRenderer?) -> Unit = { _, _ -> },
  /** Null for a program that Java's debugger doesn't run. */
  private val java: JavaActions? = null,
  val pins: Pins = Pins(),
  private val viewText: (rows: List<Int>) -> Unit = {},
  private val inspect: (row: Int) -> Unit = {},
  /** Marks the row's object, or takes its mark away. */
  private val mark: (row: Int) -> Unit = {},
  /** The field in a row for its new value, at a place of the tree, which is so wide. */
  val field:
    @Composable
    (row: DebugValue, at: Offset, treeWidth: Dp, onClosed: () -> Unit) -> Unit =
    { _, _, _, _ ->
    },
) {
  /** `AbstractXFetchValueAction.isEnabled`. */
  private fun canCopy(values: List<DebugValue>) = values.any {
    it.raw != null || values.size > 1 && it.watch != null
  }

  /** The menu of the rows with [values], some of [variables]'. */
  fun entries(values: List<DebugValue>, variables: DebugVariables? = null): List<MenuEntry> {
    val value = values.firstOrNull()
    val viewAs = viewAs(values, createRenderer, setRenderer)
    fun item(
      text: String,
      shortcut: String?,
      enabled: Boolean?,
      iconPath: String? = null,
      action: (row: Int) -> Unit,
    ) =
      MenuItem(text, shortcut = shortcut, enabled = enabled == true, iconPath = iconPath) {
        value?.let { action(it.id) }
      }
    val pin = if (variables == null || value == null) null else pins.entry(variables, value)
    // ViewTextActionBase.update
    val viewText =
      item(
        if (values.size == 1 && value?.isString == true && value.canBeModified)
          IdeateBundle.message("debug.view.edit.text")
        else IdeateBundle.message("debug.view.text"),
        null,
        canCopy(values),
      ) {
        viewText(values.map { it.id })
      }
    val view = listOfNotNull(pin, viewText, viewAs) + java?.ofView().orEmpty()
    return listOfNotNull(
      item(
        IdeateBundle.message("debug.inspect"),
        null,
        value?.canBeWatched == true && value.container != null,
        action = inspect,
      ),
      // MarkObjectAction.update: a menu has it only for what can be marked.
      item(
          if (value?.mark == null) IdeateBundle.message("debug.mark.object")
          else IdeateBundle.message("debug.unmark.object"),
          ActionMenus.shortcutText(MARK_OBJECT_KEYS),
          value?.canBeMarked,
          action = mark,
        )
        .takeIf { value?.canBeMarked == true },
      item(
          IdeateBundle.message("debug.set.value"),
          ActionMenus.shortcutText(SET_VALUE),
          value?.canBeModified,
          action = edit,
        )
        .takeIf { value?.isWatch != true },
      item(
        IdeateBundle.message("debug.copy.value"),
        ActionMenus.shortcutText(COPY_KEYS),
        canCopy(values),
      ) {
        copy(values.map { it.id })
      },
      item(IdeateBundle.message("debug.compare.value.clipboard"), null, canCopy(values)) {
        compareWithClipboard(values.map { it.id })
      },
      item(IdeateBundle.message("debug.copy.name"), null, value?.canBeWatched) {
        copyName(checkNotNull(value).name)
      },
      MenuSeparator,
      item(
        IdeateBundle.message("debug.evaluate.expression"),
        ActionMenus.shortcutText(EVALUATE_EXPRESSION),
        value?.canBeWatched == true && evaluate != null,
        "expui/run/evaluateExpression.svg",
      ) {
        evaluate?.invoke(it)
      },
      item(
        IdeateBundle.message("debug.watch.add"),
        null,
        value?.canBeWatched,
        "expui/debugger/addToWatch.svg",
      ) {
        watch(values.map { it.id })
      },
      *java?.ofObject(value).orEmpty().toTypedArray(),
      MenuSeparator,
      item(
        IdeateBundle.message("debug.jump.to.source"),
        ActionMenus.shortcutText(JUMP_TO_SOURCE_KEYS),
        value?.hasSource,
      ) {
        jump(it, false)
      },
      item(
        IdeateBundle.message("debug.jump.to.type.source"),
        ActionMenus.shortcutText(JUMP_TO_TYPE_SOURCE),
        value?.hasTypeSource,
      ) {
        jump(it, true)
      },
      MenuSeparator.takeIf { view.isNotEmpty() },
    ) + view
  }

  /**
   * While the tree with this modifier has the focus, Evaluate Expression… takes [selected], from
   * whichever key the keymap gives it: the window gets that key before the tree does. Each window
   * keeps its own focus while another one is used, as with [reportsFocus].
   */
  @Composable
  fun Modifier.evaluatesSelected(selected: DebugValue?): Modifier {
    var hasFocus by remember { mutableStateOf(false) }
    val evaluateSelected by rememberUpdatedState { evaluate?.invoke(selected?.id) }
    val own: () -> Unit = remember { { evaluateSelected() } }
    val windowFocus = LocalWindowFocus.current
    fun take() {
      windowFocus?.evaluateValue = own
      focused.evaluate = own
    }
    fun leave() {
      if (windowFocus?.evaluateValue === own) windowFocus.evaluateValue = null
      if (focused.evaluate === own) focused.evaluate = null
    }
    DisposableEffect(windowFocus, focused) { onDispose { leave() } }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isWindowFocused) { if (isWindowFocused && hasFocus) take() }
    return onFocusChanged {
        hasFocus = it.hasFocus
        if (hasFocus) take() else leave()
      }
      .pointerInput(windowFocus, focused) {
        awaitPointerEventScope {
          // A click may come before the window has the focus.
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press && hasFocus) take()
          }
        }
      }
  }

  /** What [event]'s key does with the selected [values]; null when it isn't one of these. */
  fun ofKey(event: KeyEvent, values: List<DebugValue>): (() -> Unit)? {
    val value = values.firstOrNull()
    return when {
      value == null -> null
      value.canBeModified && event.isKeyOf(SET_VALUE) -> {
        { edit(value.id) }
      }
      value.canBeMarked && event.isKeyOf(MARK_OBJECT_KEYS) -> {
        { mark(value.id) }
      }
      value.hasSource && event.isKeyOf(JUMP_TO_SOURCE_KEYS) -> {
        { jump(value.id, false) }
      }
      value.hasTypeSource && event.isKeyOf(JUMP_TO_TYPE_SOURCE) -> {
        { jump(value.id, true) }
      }
      event.isKeyOf(COPY_KEYS) -> {
        { copy(values.map { it.id }) }
      }
      else -> null
    }
  }
}

/** The actions of the values in the keymap; Edit… of a watch has the keys of Set Value. */
internal const val SET_VALUE = "XDebugger.SetValue"
private const val JUMP_TO_TYPE_SOURCE = "XDebugger.JumpToTypeSource"

/** The actions whose keys Copy Value, Mark Object and Jump to Source have (`use-shortcut-of`). */
private const val COPY_KEYS = "\$Copy"
private const val MARK_OBJECT_KEYS = "ToggleBookmark"
private const val JUMP_TO_SOURCE_KEYS = "EditSource"
