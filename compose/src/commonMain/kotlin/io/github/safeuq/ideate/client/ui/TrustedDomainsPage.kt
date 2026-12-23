package io.github.safeuq.ideate.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.session.TrustedDomains
import io.github.safeuq.ideate.client.ui.component.IconButton
import io.github.safeuq.ideate.client.ui.dialog.InputDialog
import io.github.safeuq.ideate.client.ui.theme.Islands
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import io.github.safeuq.ideate.client.ui.theme.label
import io.github.safeuq.ideate.client.ui.theme.withLargerText

/**
 * Settings | Tools | Trusted Domains, JetBrains Client's `TrustedDomainsPanel` (an
 * `AddEditDeleteListPanel`): the hosts of [TrustedDomains] in a list with Add, Remove and Edit.
 * [domains] are the ones being edited, saved by OK or Apply. A new one goes to the end until the
 * page is opened again, as there. Measured in 263.7307.200: the panel at 16, 11; the title line 20
 * high; a 1 px frame around the 24 high toolbar, its line and the list of 24 high rows with 4 above
 * and below.
 */
@Composable
internal fun TrustedDomainsPage(domains: List<String>, onChange: (List<String>) -> Unit) {
  val fonts = LocalClientFonts.current
  var selected by remember { mutableStateOf<String?>(null) }
  // The domain the dialog is open for; "" for a new one.
  var edited by remember { mutableStateOf<String?>(null) }
  val focus = remember { FocusRequester() }
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  val listState = rememberLazyListState()
  val place = domains.indexOf(selected)

  /** `ListUtil.removeSelectedItems`: the row that takes its place is selected, or the last one. */
  fun remove() {
    if (place < 0) return
    val left = domains - domains[place]
    selected = left.getOrNull(place) ?: left.lastOrNull()
    onChange(left)
  }

  Column(Modifier.fillMaxSize().padding(start = 16.dp, top = 11.dp, end = 16.dp, bottom = 16.dp)) {
    BasicText(
      IdeateBundle.message("settings.trusted.domains.title"),
      Modifier.heightIn(min = 20.dp),
      style = fonts.label(),
    )
    Column(Modifier.fillMaxWidth().weight(1f).border(1.dp, Islands.borders).padding(1.dp)) {
      Row(Modifier.height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        val button = Modifier.padding(horizontal = 2.dp)
        IconButton(
          "expui/general/add.svg",
          IdeateBundle.message("settings.trusted.domains.add"),
          { edited = "" },
          button,
        )
        IconButton(
          "expui/general/remove.svg",
          IdeateBundle.message("settings.trusted.domains.remove"),
          ::remove,
          button,
          enabled = place >= 0,
        )
        IconButton(
          "expui/general/edit.svg",
          IdeateBundle.message("settings.trusted.domains.edit"),
          { edited = selected },
          button,
          enabled = place >= 0,
        )
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(Islands.borders))
      Box(
        Modifier.fillMaxSize()
          .focusRequester(focus)
          .onKeyEvent { event ->
            val action: (() -> Unit)? =
              when {
                event.isDelete() -> ::remove.takeIf { place >= 0 }
                // `CommonShortcuts.getNewForDialogs`.
                if (IS_MAC) event.isMetaPressed && event.key == Key.N
                else event.isAltPressed && event.key == Key.Insert -> {
                  { edited = "" }
                }
                event.key == Key.Enter -> ({ edited = selected }).takeIf { place >= 0 }
                event.key == Key.DirectionDown -> { ->
                  selected = domains.getOrNull(place + 1) ?: selected
                }
                event.key == Key.DirectionUp -> { ->
                  selected = domains.getOrNull(place - 1) ?: selected
                }
                else -> null
              }
            if (event.type == KeyEventType.KeyDown) action?.invoke()
            action != null
          }
          .focusable(interactionSource = interaction),
      ) {
        if (domains.isEmpty())
          // `StatusText`: a third of the free height above it.
          BasicText(
            IdeateBundle.message("settings.trusted.domains.empty"),
            Modifier.align(BiasAlignment(0f, -1f / 3)),
            style = fonts.label(Islands.textSecondary),
          )
        LazyColumn(
          Modifier.fillMaxSize(),
          listState,
          contentPadding = PaddingValues(vertical = 4.dp),
        ) {
          itemsIndexed(domains) { index, domain ->
            val background =
              when {
                index != place -> Color.Transparent
                focused -> Islands.selectionBackground
                else -> Islands.selectionInactiveBackground
              }
            Box(
              Modifier.fillMaxWidth()
                .height(24.dp.withLargerText())
                .background(background)
                .semantics { this.selected = index == place }
                .focusProperties { canFocus = false }
                .clickable(interactionSource = null, indication = null) {
                  selected = domain
                  focus.requestFocus()
                }
                .padding(horizontal = 1.dp),
              Alignment.CenterStart,
            ) {
              BasicText(
                domain,
                style = fonts.label(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
  LaunchedEffect(place) {
    if (place >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == place })
      listState.scrollToItem(place)
  }

  edited?.let { before ->
    InputDialog(
      IdeateBundle.message("settings.trusted.domains.dialog.title"),
      IdeateBundle.message("settings.trusted.domains.dialog.message"),
      onCancel = { edited = null },
      initial = before,
    ) { entered ->
      edited = null
      val domain = TrustedDomains.normalized(entered)
      selected = domain
      onChange(
        (if (before.isEmpty()) domains + domain
          else domains.map { if (it == before) domain else it })
          .distinct(),
      )
    }
  }
}
