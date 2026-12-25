package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.safeuq.ideate.client.session.SearchBackend
import io.github.safeuq.ideate.client.session.SearchEverywhere
import io.github.safeuq.ideate.client.session.SearchPopup
import io.github.safeuq.ideate.client.session.SearchTab
import io.github.safeuq.ideate.client.session.TargetRow
import io.github.safeuq.ideate.client.testing.boundsOfText
import io.github.safeuq.ideate.client.testing.showUi
import io.github.safeuq.ideate.client.testing.testFonts
import io.github.safeuq.ideate.client.ui.component.SearchHistory
import io.github.safeuq.ideate.client.ui.theme.LocalClientFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Job
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The results in the Search Everywhere popup. */
@OptIn(ExperimentalTestApi::class)
class SearchEverywherePopupTest {
  private object NoBackend : SearchBackend {
    override fun search(
      providerIds: List<String>,
      isAllTab: Boolean,
      filter: JsonObject,
      query: String,
      onItem: (JsonObject) -> Unit,
      onProvider: (providerId: String, ended: Boolean) -> Unit,
      onEnd: () -> Unit,
    ) = Job()

    override fun choose(
      item: JsonObject,
      modifiers: Int,
      query: String,
      isAllTab: Boolean,
      onDone: (Boolean) -> Unit,
    ) = Job()

    override fun availableProviderIds(onResult: (JsonElement?) -> Unit) = Job()

    override fun endSession() = Unit
  }

  private fun row(name: String) =
    TargetRow(name, null, name, emptyList(), null, null, null, emptyMap(), emptyMap())

  private var popup by
    mutableStateOf<SearchPopup?>(
      SearchPopup(SearchTab.FILES, query = "row", rows = List(40) { row("row$it") }),
    )

  private val search = SearchEverywhere(NoBackend, log = {}) { change -> popup = change(popup) }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/904
   *
   * A closer match can come after the first ones. Until the user moves, it is the selected row, so
   * it must be in view too; the list stayed at the row that was first before.
   */
  @Test
  fun aCloserMatchThatComesLaterIsInView() =
    showUi(
      700,
      915,
      {
        CompositionLocalProvider(LocalClientFonts provides testFonts) {
          popup?.let { SearchEverywherePopup(it, search, 46.dp, 500.dp, {}, SearchHistory()) }
        }
      },
    ) {
      waitForIdle()
      val first = boundsOfText("row0")
      popup = popup?.let { it.copy(rows = listOf(row("late")) + it.rows) }
      waitForIdle()
      assertEquals(first.top, boundsOfText("late").top)
      onNodeWithText("row0").assertIsDisplayed()
    }
}
