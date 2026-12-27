package io.github.safeuq.ideate.client.session

import com.jetbrains.ide.model.uiautomation.BePosition
import com.jetbrains.rd.ide.model.BeBalloon
import com.jetbrains.rd.ide.model.LxPoint

/**
 * A balloon the backend shows at a place (`UIAutomationInteractionModel.beBalloons`), e.g. "No
 * related symbols" over the caret, which `GotoRelatedSymbolAction` shows through
 * `JBPopupFactory.createHtmlTextBalloonBuilder`. Notifications come another way
 * ([BackendNotifications]).
 */
class BackendBalloon(
  val id: Int,
  val items: List<PopupItem>,
  /** The file in whose editor it points at the caret; null: it points at [anchor]. */
  val path: String?,
  /** What it points at, in window dp; null: the backend's place isn't known here. */
  val anchor: LxPoint?,
  /** The editor window the user worked in when it came ([EditorsSplitters.activeDock]). */
  val dock: Int?,
  internal val model: BeBalloon,
) {
  internal val settings
    get() = model.settings

  /** Over its place unless the backend says under it. */
  val isAbove
    get() = model.context.valueOrNull?.position != BePosition.BOTTOM
}
