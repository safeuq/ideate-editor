package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.rd.ide.model.BeHint
import com.jetbrains.rd.ide.model.BeHintDisplayFlags
import com.jetbrains.rd.ide.model.LxPoint

/**
 * A hint of the backend's `HintManager` (`UIAutomationInteractionModel.hintCollection`), e.g. "No
 * expression found" over the caret, which `ShowExpressionTypeHandler` shows.
 */
class BackendHint(
  val id: Int,
  val items: List<PopupItem>,
  /** The file in whose editor it stands at the caret; null: it stands at [anchor]. */
  val path: String?,
  /** The 0-based line of [path] it stands under, at the gutter; null: it stands at the caret. */
  val gutterLine: Int?,
  /** Its left edge, in dp from the gutter's. */
  val gutterOffset: Int,
  /** Its upper left corner, in window dp. */
  val anchor: LxPoint?,
  /** The editor window the user worked in when it came ([EditorsSplitters.activeDock]). */
  val dock: Int?,
  internal val model: BeHint,
) {
  /** After this many ms it goes; 0: it stays. */
  internal val timeout
    get() = model.settings.timeout

  /** `HintManager.ABOVE` unless the backend says under the line. */
  val isAbove
    get() = model.context.valueOrNull?.position != BePosition.BOTTOM

  /** `HintManager.HideFlags`: whether it goes with one of [reasons]. */
  internal fun goesWith(vararg reasons: BeHintDisplayFlags) = reasons.any {
    it in model.settings.displayFlags
  }
}
