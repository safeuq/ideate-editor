package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.HtmlRawSignatureItem
import com.jetbrains.rd.ide.model.ParameterInfoContext
import com.jetbrains.rd.ide.model.ParameterInfoContextsModel
import com.jetbrains.rd.ide.model.RawSignaturePresentationItem
import com.jetbrains.rd.ide.model.RichTextRawSignatureItem
import com.jetbrains.rd.ide.model.SignatureItem
import com.jetbrains.rd.ide.model.SignatureItemModel
import com.jetbrains.rd.ide.model.TextControlModel
import com.jetbrains.rd.ide.model.parameterInfoModel
import com.jetbrains.rd.util.lifetime.Lifetime
import com.jetbrains.rd.util.reactive.viewNotNull
import io.github.safeuq.ideate.client.IdeateBundle

/**
 * Parameter Info (Cmd+P), docs/plans/parameter-info.md. The backend sends it through the
 * `parameterInfoModel` ext on each editor's [TextControlModel]; JetBrains Client reads it in
 * `FrontendParameterInfoHost` / `FrontendParameterInfoMediator`. Ideate creates the ext in
 * [attach], so the backend's contexts reach it. Runs on the rd scheduler thread.
 */
class ParameterInfo(
  private val publish: (ParameterInfoState?) -> Unit,
  private val log: (String) -> Unit,
) {
  private var shown: ParameterInfoContextsModel? = null

  /** Signature item classes Ideate doesn't know, each logged once. */
  private val unknownKinds = mutableSetOf<String>()

  /** [path] is asked for with each hint: a file's control can come before its name (issue 1073). */
  fun attach(controlLifetime: Lifetime, path: () -> String, control: TextControlModel) {
    control.parameterInfoModel.parameterInfo.viewNotNull(controlLifetime) { lifetime, contexts ->
      shown = contexts
      show(path(), contexts.initialContext)
      contexts.context.advise(lifetime) { show(path(), it) }
      lifetime.onTermination {
        if (shown === contexts) {
          log("Parameter info: closed by the backend")
          shown = null
          publish(null)
        }
      }
    }
  }

  /**
   * Ideate closed the popup (Escape). JetBrains Client fires the signal when its hint closes by
   * itself; Ideate fires it on every close it makes (best guess, written in the plan).
   */
  fun close() {
    val contexts = shown ?: return
    log("Parameter info: closed here")
    shown = null
    publish(null)
    contexts.hintContextuallyDisposed.fire(Unit)
  }

  private fun show(path: String, context: ParameterInfoContext) {
    context.items.filterNot(::isKnown).forEach { item ->
      val name = item::class.simpleName ?: item::class.toString()
      if (unknownKinds.add(name))
        log("Parameter info: unknown signature item $name, shown by its class name")
    }
    log(
      "Parameter info: ${context.items.size} signatures, current ${context.items.map { it.currentArgumentIdx }}, " +
        "range ${context.range.from}..${context.range.to}, matched ${context.matchedSignature}",
    )
    // The backend's first context is a placeholder with no items and range 0..0; the real one
    // follows at once. Showing nothing for it is what JetBrains Client shows.
    if (context.items.isNotEmpty()) publish(toState(path, context))
  }

  companion object {
    fun toState(path: String, context: ParameterInfoContext) =
      ParameterInfoState(
        path,
        context.range.from,
        context.items.map(::toRow),
        context.matchedSignature,
      )

    /** IntelliJ's `CodeInsightBundle` "parameter.info.no.parameters". */
    val NO_PARAMETERS = IdeateBundle.message("parameter.info.no.parameters")

    fun isKnown(item: SignatureItemModel) =
      item is SignatureItem ||
        item is HtmlRawSignatureItem ||
        item is RawSignaturePresentationItem ||
        item is RichTextRawSignatureItem

    fun toRow(item: SignatureItemModel): SignatureRow {
      val index = item.currentArgumentIdx
      val (text, bold) =
        when (item) {
          is SignatureItem -> {
            val start = item.startParamOffsets.getOrNull(index)
            val end = item.endParamOffsets.getOrNull(index)
            // The backend's offsets take in the space after the comma ("int offset, Object obj":
            // 11..32 for " Object obj"); the bold part starts at the parameter itself.
            val trimmedStart = start?.let { s ->
              (s until (end ?: s)).firstOrNull { !item.text[it].isWhitespace() }
            }
            item.text.ifEmpty { NO_PARAMETERS } to
              if (trimmedStart != null && end != null && trimmedStart < end) trimmedStart until end
              else null
          }
          is HtmlRawSignatureItem -> boldFromHtml(item.htmlText)
          is RawSignaturePresentationItem -> {
            val parts = item.parameters.map { stripTags(it.nameAndTypeHtml) }
            val start = parts.take(index).sumOf { it.length + item.separator.length }
            parts.joinToString(item.separator) to
              parts.getOrNull(index)?.let { start until start + it.length }
          }
          is RichTextRawSignatureItem ->
            item.signature.lines.joinToString("\n") { line ->
              line.parts.joinToString("") { it.text }
            } to null
          // A kind this code doesn't know (the model's SignatureItemModel_Unknown, or a new one):
          // [show] logs its class once, and the row shows the class name rather than a blank line.
          else -> (item::class.simpleName ?: "?") to null
        }
      return SignatureRow(text, bold, item.isDeprecated, item.isDisabled)
    }

    private fun stripTags(html: String) =
      html
        .replace(Regex("<[^>]*>"), "")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")

    /** The text without tags, and the part inside `<b>…</b>` as the bold range. */
    private fun boldFromHtml(html: String): Pair<String, IntRange?> {
      val open = html.indexOf("<b>")
      val close = html.indexOf("</b>", open + 3)
      if (open < 0 || close < 0) return stripTags(html) to null
      val before = stripTags(html.substring(0, open))
      val bold = stripTags(html.substring(open + 3, close))
      return stripTags(html) to (before.length until before.length + bold.length)
    }
  }
}
