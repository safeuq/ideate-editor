package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.DualColor
import com.jetbrains.rd.ide.model.RgbaColor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class SearchEverywhereTest {
  /** The client-side settings are the app's: each test starts without any. */
  @kotlin.test.BeforeTest fun noSettings() = SearchSettings.loadState(null)

  /** An item as the backend sent it for "Main" (icons left out). */
  private fun item(uuid: String, name: String, match: Int, extra: String = "") =
    Json.parseToJsonElement(
        """
        {"type": "com.intellij.platform.searchEverywhere.SeItemDataImpl", "uuid": "$uuid",
         "providerId": {"value": "FileSearchEverywhereContributor"},
         "composedWeight": {"components": [
           {"key": {"id": "matchWeight", "order": 0, "defaultWeight": 0}, "weight": $match}$extra]},
         "presentation": {
           "type": "com.intellij.platform.searchEverywhere.presentations.SeTargetItemPresentationImpl",
           "backgroundColorId": null, "iconId": null, "presentableText": "$name",
           "presentableTextMatchedRanges": [{"startOffset": 0, "endOffset": 4}],
           "containerText": "src/demo", "containerTextMatchedRanges": [], "locationText": "smoke"},
         "uuidsToReplace": []}
        """,
      )
      .jsonObject

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/168
   *
   * Row from item.
   */
  @Test
  fun rowFromItem() {
    val row = searchRow(item("8d19", "Main.java", 11052)) as TargetRow
    assertEquals("Main.java", row.name)
    assertEquals(listOf(0 until 4), row.nameMatches)
    assertEquals("src/demo", row.container)
    assertEquals("smoke", row.location)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * The backend's rows are listed in weight order, with their name matches, folder and location.
   */
  @Test
  fun rowsInWeightOrder() {
    val notDeprecated =
      """, {"key": {"id": "notDeprecated", "order": 200, "defaultWeight": 1}, "weight": 0}"""
    var rows = emptyList<SearchRow>()
    for (next in
      listOf(
        item("a", "MainTest.java", 9000),
        item("b", "Main.java", 11052),
        // Same match weight as b, but deprecated: below it (a missing component counts as 1).
        item("c", "MainOld.java", 11052, notDeprecated),
      )) rows = insertByWeight(rows, searchRow(next)!!)
    assertEquals(listOf("b", "c", "a"), rows.map { it.uuid })
  }

  /**
   * A Text tab row as the backend sent it for "class" (the path in extendedInfo cut to the name).
   */
  private val textItem =
    Json.parseToJsonElement(
        """
        {"type":"com.intellij.platform.searchEverywhere.SeItemDataImpl","uuid":"6b6fb6eb",
         "providerId":{"value":"TextSearchContributor"},
         "composedWeight":{"components":[{"key":{"id":"matchWeight","order":0,"defaultWeight":0},"weight":0}]},
         "presentation":{"type":"com.intellij.platform.searchEverywhere.presentations.SeTextSearchItemPresentation",
          "text":"1class Main { void run() {} }",
          "extendedInfo":{"type":"com.intellij.platform.searchEverywhere.SeExtendedInfoImpl","text":"Main.java",
           "actionText":"Open In Right Split","actionDescription":null,"keyCode":null,"modifiers":null},
          "textChunks":[
           {"text":"1","foregroundColorId":{"serializedValue":"HSSGcTP1PgBhAAAAGAAAAEMAbwBtAHAAbwBuAGUAbgB0AC4AaQBuAGYAbwBGAG8AcgBlAGcAcgBvAHUAbgBkAAF0efbEpAACACAAAAB4AAAAeAAAAHgAAAD/AAAAeAAAAHgAAAB4AAAA/wAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="},"fontType":0,"effectType":null,"effectColor":null},
           {"text":"class","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAzwAAAI4AAABtAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":1,"effectType":"BOXED","effectColor":null},
           {"text":" Main { ","foregroundColorId":{"serializedValue":"vAOFVCcLAgAQAAAAvAAAAL4AAADEAAAA/wAAAAAAAAAAAAAAAAAAAA=="},"fontType":0,"effectType":"BOXED","effectColor":null}],
          "backgroundColorId":null,"fileString":"Main.java","isMultiSelectionSupported":false},
         "uuidsToReplace":[],"additionalInfo":{},"itemRef":{"uid":"m0772n75328p3iahnupl"}}
        """,
      )
      .jsonObject

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/168
   *
   * Text row from item.
   */
  @Test
  fun textRowFromItem() {
    val row = searchRow(textItem) as TextRow
    assertEquals("Main.java", row.fileString)
    assertEquals(listOf("1", "class", " Main { "), row.chunks.map { it.text })
    assertEquals(ColorRef("Component.infoForeground", 0xFF787878), row.chunks[0].foreground)
    assertEquals(ColorRef(null, 0xFFCF8E6D), row.chunks[1].foreground)
    assertEquals(true, row.chunks[1].bold)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/168
   *
   * Unknown presentation is dropped.
   */
  @Test
  fun unknownPresentationIsDropped() {
    val adapted =
      Json.parseToJsonElement(
          """{"uuid":"a","presentation":{"type":"com.intellij.platform.searchEverywhere.presentations.SeAdaptedItemEmptyPresentation","isMultiSelectionSupported":false}}""",
        )
        .jsonObject
    assertEquals(null, searchRow(adapted))
  }

  /** `SeSortedProviderIds` as the test backend returned it (fetchTestItemData left out). */
  private val sorted =
    SortedProviderIds.from(
      Json.parseToJsonElement(
          """
          {"essential":[{"value":"FileSearchEverywhereContributor"},{"value":"RecentFilesSEContributor"},{"value":"ClassSearchEverywhereContributor"}],
           "adapted":{"allTab":[{"value":"ActionSearchEverywhereContributor"}],
            "separateTab":[{"providerId":{"value":"ActionSearchEverywhereContributor"},"tabSortWeight":400,"tabName":"Actions"}]},
           "adaptedWithPresentation":{"allTab":[{"value":"CalculatorSEContributor"}],"separateTab":[]},
           "nonEssentialNonAdapted":[{"value":"TextSearchContributor"},{"value":"SymbolSearchEverywhereContributor"}]}
          """,
        )
        .jsonObject,
    )

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/168
   *
   * Providers per tab.
   */
  @Test
  fun providersPerTab() {
    assertEquals(
      listOf(
        "FileSearchEverywhereContributor",
        "RecentFilesSEContributor",
        "ClassSearchEverywhereContributor",
        "TextSearchContributor",
        "SymbolSearchEverywhereContributor",
        "CalculatorSEContributor",
      ),
      sorted.forTab(SearchTab.ALL),
    )
    assertEquals(listOf("TextSearchContributor"), sorted.forTab(SearchTab.TEXT))
    // Adapted without a presentation: Ideate has no legacy contributor to draw it.
    assertEquals(emptyList(), sorted.forTab(SearchTab.ACTIONS))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/168
   *
   * Tabs wrap around.
   */
  @Test
  fun tabsWrapAround() {
    assertEquals(SearchTab.ALL, nextTab(SearchTab.TEXT, 1))
    assertEquals(SearchTab.TEXT, nextTab(SearchTab.ALL, -1))
    assertEquals(SearchTab.FILES, nextTab(SearchTab.CLASSES, 1))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/297
   *
   * Row 154: the agent's `press Tab` flipped between two tabs. The popup's key path (keyStrokeOf,
   * the keymap's SearchEverywhere.NextTab / PrevTab, selectNextTab / selectPreviousTab) visits
   * every tab once and wraps, as `SeTabsModel.selectNextTab` does.
   */
  @Test
  fun tabAndShiftTabVisitEveryTabOnceAndWrap() {
    val backend =
      object : SearchBackend {
        override fun search(
          providerIds: List<String>,
          isAllTab: Boolean,
          filter: kotlinx.serialization.json.JsonObject,
          query: String,
          onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
          onProvider: (String, Boolean) -> Unit,
          onEnd: () -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun choose(
          item: kotlinx.serialization.json.JsonObject,
          modifiers: Int,
          query: String,
          isAllTab: Boolean,
          onDone: (Boolean) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun availableProviderIds(
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun endSession() {}
      }
    var popup: SearchPopup? = null
    val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
    search.open(SearchTab.ALL)
    fun press(shift: Boolean): SearchTab {
      val stroke =
        checkNotNull(
          io.github.safeuq.ideate.client.ui.keymap.keyStrokeOf(
            androidx.compose.ui.input.key.Key.Tab,
            shift = shift,
            control = false,
            alt = false,
            meta = false,
          ),
        )
      val action =
        io.github.safeuq.ideate.client.ui.keymap.KeymapShortcuts.actionIdsFor(stroke).first {
          it == "SearchEverywhere.NextTab" || it == "SearchEverywhere.PrevTab"
        }
      if (action == "SearchEverywhere.PrevTab") search.selectPreviousTab(popup!!)
      else search.selectNextTab(popup!!)
      return popup!!.tab
    }
    val forward = List(6) { press(shift = false) }
    assertEquals(SearchTab.entries.drop(1) + SearchTab.ALL, forward)
    val back = List(6) { press(shift = true) }
    assertEquals(SearchTab.entries.reversed(), back)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/168
   *
   * Without the backend list every tab but actions still searches.
   */
  @Test
  fun withoutTheBackendListEveryTabButActionsStillSearches() {
    val fallback = SortedProviderIds.WITHOUT_BACKEND_LIST
    assertEquals(listOf("FileSearchEverywhereContributor"), fallback.forTab(SearchTab.FILES))
    assertEquals(emptyList(), fallback.forTab(SearchTab.ACTIONS))
    assertTrue("ClassSearchEverywhereContributor" in fallback.forTab(SearchTab.ALL))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * Queries typed before the provider ids arrive ask for them once and search only the latest
   * query.
   */
  @Test
  fun queriesBeforeProviderIdsAskOnceAndSearchTheLatest() {
    val providerIdCalls = mutableListOf<(kotlinx.serialization.json.JsonElement?) -> Unit>()
    val searchedQueries = mutableListOf<String>()
    val backend =
      object : SearchBackend {
        override fun search(
          providerIds: List<String>,
          isAllTab: Boolean,
          filter: kotlinx.serialization.json.JsonObject,
          query: String,
          onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
          onProvider: (String, Boolean) -> Unit,
          onEnd: () -> Unit,
        ) = kotlinx.coroutines.Job().also { searchedQueries += query }

        override fun choose(
          item: kotlinx.serialization.json.JsonObject,
          modifiers: Int,
          query: String,
          isAllTab: Boolean,
          onDone: (Boolean) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun availableProviderIds(
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) = kotlinx.coroutines.Job().also { providerIdCalls += onResult }

        override fun endSession() {}
      }
    var popup: SearchPopup? = null
    val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
    search.open(SearchTab.FILES)
    search.query("Mai")
    search.query("Main")
    assertEquals(1, providerIdCalls.size)
    assertEquals(emptyList(), searchedQueries)
    providerIdCalls.single()(null)
    assertEquals(listOf("Main"), searchedQueries)
    assertEquals(1, providerIdCalls.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/183
   *
   * The Actions tab searches on the client, drops old answers and runs the chosen action after the
   * popup closes.
   */
  @Test
  fun actionsTabSearchesOnTheClientDropsOldAnswersAndRunsAfterClosing() {
    val backend =
      object : SearchBackend {
        override fun search(
          providerIds: List<String>,
          isAllTab: Boolean,
          filter: kotlinx.serialization.json.JsonObject,
          query: String,
          onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
          onProvider: (String, Boolean) -> Unit,
          onEnd: () -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun choose(
          item: kotlinx.serialization.json.JsonObject,
          modifiers: Int,
          query: String,
          isAllTab: Boolean,
          onDone: (Boolean) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun availableProviderIds(
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun endSession() {}
      }
    val asked = mutableListOf<Triple<String, () -> Boolean, (ActionResults) -> Unit>>()
    val ran = mutableListOf<String>()
    val assigned = mutableListOf<String>()
    val opened = mutableListOf<Pair<String, String>>()
    var popup: SearchPopup? = null
    val actions =
      object : ActionSearchBackend {
        override fun search(
          pattern: String,
          includeDisabled: Boolean,
          withOptions: Boolean,
          isCurrent: () -> Boolean,
          answer: (ActionResults) -> Unit,
        ) {
          asked += Triple(pattern, isCurrent, answer)
        }

        override fun run(actionId: String) {
          assertEquals(null, popup, "the popup closes before the action runs")
          ran += actionId
        }

        override fun assignShortcut(actionId: String) {
          assertEquals(null, popup, "the popup closes before the dialog opens")
          assigned += actionId
        }

        override fun openSettings(pageId: String, filter: String) {
          assertEquals(null, popup, "the popup closes before the window opens")
          opened += pageId to filter
        }
      }
    fun row(id: String) = ActionRow(id, id, null, null, null, null, true)
    val search = SearchEverywhere(backend, {}, actions) { change -> popup = change(popup) }
    search.open(SearchTab.ACTIONS)
    search.query("ref")
    search.query("refo")
    // The empty query on open asks too: the tab shows recent actions for it.
    assertEquals(listOf("", "ref", "refo"), asked.map { it.first })
    assertEquals(false, asked[1].second(), "the older query is no longer current")
    assertEquals(true, asked[2].second())
    asked[2].third(ActionResults(listOf(row("ReformatCode")), false, false))
    asked[1].third(ActionResults(listOf(row("Late")), false, false))
    assertEquals(listOf("ReformatCode"), popup!!.rows.map { it.uuid })
    assertEquals(false, popup!!.unavailable)
    ActionHistory.loadState(null)
    // Assign Shortcut (issue 286), not for an action Ideate only lists.
    assertEquals(false, search.assignShortcut(null))
    assertEquals(
      false,
      search.assignShortcut(ActionItemRow(row(FRONTEND_ONLY_ID_PREFIX + "File//Exit"))),
    )
    val shown = popup!!
    assertEquals(true, search.assignShortcut(shown.rows.single()))
    assertEquals(listOf("ReformatCode"), assigned)
    popup = shown
    search.choose(popup!!.rows.single(), popup!!)
    assertEquals(listOf("ReformatCode"), ran)
    assertEquals(listOf("ReformatCode"), ActionHistory.ids(), "a chosen action is saved as recent")
    // A Settings page (issue 242) opens with the typed text and isn't a recent action.
    popup = shown
    val page = ActionItemRow(row(SETTINGS_ID_PREFIX + "editing.templates"))
    assertEquals(false, search.assignShortcut(page))
    search.choose(page, popup!!)
    assertEquals(listOf("editing.templates" to "refo"), opened)
    assertEquals(listOf("ReformatCode"), ActionHistory.ids())
    ActionHistory.loadState(null)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/275
   *
   * All tab action rows go in among the backend rows by match weight.
   */
  @Test
  fun allTabActionRowsGoInAmongTheBackendRowsByMatchWeight() {
    // As JetBrains Client's All tab for "main": Maintenance above Main.java, Mark File Dirty below.
    val file =
      TargetRow(
        "file",
        null,
        "Main.java",
        emptyList(),
        null,
        null,
        null,
        mapOf((0 to "matchWeight") to 9000, (200 to "notDeprecated") to 1),
        mapOf((0 to "matchWeight") to 0, (200 to "notDeprecated") to 1),
      )
    fun action(id: String, weight: Int) =
      ActionItemRow(ActionRow(id, id, null, null, null, null, true, weight))
    val rows =
      listOf(action("Maintenance", 11052), action("MarkFileDirty", 1000))
        .fold(listOf<SearchRow>(file), ::insertByWeight)
    assertEquals(listOf("Maintenance", "file", "MarkFileDirty"), rows.map { it.uuid })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/275
   *
   * Row 93, as JetBrains Client's All tab showed it for "main" with Main.java recent: the backend's
   * class `Main` replaces the recent file `Main.java` (`JavaClassAndFileEqualityProvider`), and the
   * client keeps the file (`filterOutRecentFilesToReplaceIfNecessary`).
   */
  @Test
  fun aRecentFileIsNotReplaced() {
    val providers =
      mapOf("recent" to RECENT_FILES_ID, "class" to "ClassSearchEverywhereContributor")
    assertEquals(null, keepingRecentFiles(setOf("recent")) { providers[it] })
    assertEquals(setOf("class"), keepingRecentFiles(setOf("recent", "class")) { providers[it] })
    assertEquals(setOf("unseen"), keepingRecentFiles(setOf("unseen")) { providers[it] })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/275
   *
   * Pinned providers go first, and a provider that replaces a recent file takes its place.
   */
  @Test
  fun pinnedProvidersGoFirstAndAReplacementTakesItsPlace() {
    val recent = searchRow(item("recent", "Main.java", 11001))!!
    val symbol = searchRow(item("symbol", "main", 11004))!!
    val priority = { row: SearchRow ->
      providerPriority(if (row.uuid == "recent") RECENT_FILES_ID else "x")
    }
    // Below the symbol by weight, but Recent Files is pinned above it.
    assertEquals(
      listOf("recent", "symbol"),
      insertByWeight(insertByWeight(emptyList(), symbol, priority), recent, priority).map {
        it.uuid
      },
    )
    val other = searchRow(item("other", "Other.java", 9000))!!
    val replacement = searchRow(item("new", "Main", 1))!!
    assertEquals(
      listOf("recent", "new"),
      replaceOrInsert(listOf(recent, other), replacement, setOf("other")).map { it.uuid },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/275
   *
   * `SeResultListModel.pendingReplacementElementUuids`: a row replaced before it arrived stays out.
   */
  @Test
  fun aRowReplacedBeforeItArrivesIsNotShown() {
    val (search, sink) = fakeSearch(SearchTab.FILES)
    search.query("Main")
    val replacing =
      kotlinx.serialization.json.JsonObject(
        item("new", "Main.java", 11002) +
          ("uuidsToReplace" to Json.parseToJsonElement("""["old"]""")),
      )
    sink.onItem(replacing)
    sink.onItem(item("old", "Main", 11001))
    assertEquals(listOf("new"), sink.popup!!.rows.map { it.uuid })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/275
   *
   * `SeResultList.indexToAdd` from `frozenCount`: rows already frozen keep their places.
   */
  @Test
  fun aLaterRowGoesBelowTheFrozenRows() {
    val low = searchRow(item("low", "Low.java", 9000))!!
    val high = searchRow(item("high", "High.java", 11000))!!
    assertEquals(listOf("high", "low"), insertByWeight(listOf(low), high).map { it.uuid })
    assertEquals(
      listOf("low", "high"),
      insertByWeight(listOf(low), high, frozen = 1).map { it.uuid },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/275
   *
   * `SeResultListModel.shouldFreezeImmediately`: a tab's first 15 rows stay; the 16th goes below.
   */
  @Test
  fun aTabsFirstBatchIsFrozenAtOnce() {
    val (search, sink) = fakeSearch(SearchTab.FILES)
    search.query("Main")
    for (index in 1..15) sink.onItem(
      item("r$index", "Main$index.java", 10000 + index),
    )
    sink.onItem(item("best", "Main.java", 20000))
    assertEquals("best", sink.popup!!.rows.last().uuid)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * `SeResultListMoreRow`: shown from the first row until the search ends, never selected.
   */
  @Test
  fun theMoreRowShowsFromTheFirstRowUntilTheEnd() {
    val (search, sink) = fakeSearch(SearchTab.FILES)
    search.query("Main")
    assertEquals(false, sink.popup!!.moreRow)
    sink.onItem(item("main", "Main.java", 11000))
    assertEquals(true, sink.popup!!.moreRow)
    assertEquals(1, sink.popup!!.rows.size)
    sink.onEnd()
    assertEquals(false, sink.popup!!.moreRow)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * `SeTabVm` searches an empty pattern too; the backend's recent files are shown for it.
   */
  @Test
  fun anEmptyQueryShowsWhatTheBackendSends() {
    val (_, sink) = fakeSearch(SearchTab.FILES)
    sink.onItem(item("recent", "Main.java", 11000))
    assertEquals(listOf("recent"), sink.popup!!.rows.map { it.uuid })
    assertEquals("", sink.popup!!.query)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/275
   *
   * `indexToAdd`'s shouldIgnoreFrozenElements: with the list at its top, an exact match goes above
   * the frozen first batch; scrolled down, it goes below it as any other row.
   */
  @Test
  fun anExactMatchAtTheTopGoesAboveTheFrozenRows() {
    fun exact(uuid: String) =
      kotlinx.serialization.json.JsonObject(
        item(uuid, "Main.java", 20000) +
          ("additionalInfo" to
            Json.parseToJsonElement("""{"SeItemDataKeys.IsExactMatch":"true"}""")),
      )
    for (atTop in listOf(true, false)) {
      val (search, sink) = fakeSearch(SearchTab.FILES)
      search.listAtTop = atTop
      search.query("Main")
      for (index in 1..15) sink.onItem(item("r$index", "Main$index.java", 10000 + index))
      sink.onItem(exact("exact"))
      assertEquals(
        if (atTop) 0 else 15,
        sink.popup!!.rows.indexOfFirst { it.uuid == "exact" },
        "list at top: $atTop",
      )
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * `throttleUntilEssentialsArrive`: the All tab shows nothing until each essential provider has
   * sent a row or ended, then 100 ms later all at once; the search's end shows them at once.
   */
  @Test
  fun theAllTabWaitsForTheEssentialProviders() {
    val (search, sink) = fakeSearch(SearchTab.ALL)
    search.query("Main")
    sink.onItem(item("main", "Main.java", 11000))
    Thread.sleep(300)
    assertEquals(emptyList(), sink.popup!!.rows.map { it.uuid }, "held for the other essentials")
    SortedProviderIds.WITHOUT_BACKEND_LIST.essential
      .filter { it != "FileSearchEverywhereContributor" }
      .forEach { sink.onProvider(it, true) }
    assertEquals(emptyList(), sink.popup!!.rows.map { it.uuid }, "100 ms after the last one")
    Thread.sleep(400)
    assertEquals(listOf("main"), sink.popup!!.rows.map { it.uuid })
    sink.onItem(item("later", "Main2.java", 10000))
    assertEquals(listOf("main", "later"), sink.popup!!.rows.map { it.uuid }, "then one by one")

    search.query("Mai")
    sink.onItem(item("mai", "Main.java", 11000))
    assertEquals(emptyList(), sink.popup!!.rows.map { it.uuid })
    sink.onEnd()
    assertEquals(listOf("mai"), sink.popup!!.rows.map { it.uuid }, "the end sends the batch")
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * The All tab's own action rows wait with the backend's while the essentials throttle holds.
   */
  @Test
  fun allTabActionRowsWaitForTheEssentials() {
    val actions =
      object : ActionSearchBackend {
        override fun search(
          pattern: String,
          includeDisabled: Boolean,
          withOptions: Boolean,
          isCurrent: () -> Boolean,
          answer: (ActionResults) -> Unit,
        ) =
          answer(
            ActionResults(
              listOf(ActionRow("Maintenance", "Maintenance", null, null, null, null, true)),
              false,
              false,
            ),
          )

        override fun run(actionId: String) {}

        override fun assignShortcut(actionId: String) {}

        override fun openSettings(pageId: String, filter: String) {}
      }
    val (search, sink) = fakeSearch(SearchTab.ALL, actions)
    search.query("Main")
    assertEquals(emptyList(), sink.popup!!.rows.map { it.uuid }, "held with the backend's rows")
    sink.onEnd()
    assertEquals(listOf("Maintenance"), sink.popup!!.rows.map { it.uuid })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/599
   *
   * "Include disabled actions" ticks itself only for a typed text, is off again for another text,
   * and is left alone once the user has set it.
   */
  @Test
  fun `the disabled actions box is off again for another text`() {
    val asked = mutableListOf<Pair<String, Boolean>>()
    val actions =
      object : ActionSearchBackend {
        // Only a disabled action matches, except for "ref".
        override fun search(
          pattern: String,
          includeDisabled: Boolean,
          withOptions: Boolean,
          isCurrent: () -> Boolean,
          answer: (ActionResults) -> Unit,
        ) {
          asked += pattern to includeDisabled
          val found = pattern == "ref"
          answer(
            ActionResults(
              listOf(ActionRow("Row", "Row", null, null, null, null, enabled = found)),
              includeDisabled || !found,
              autoIncluded = !includeDisabled && !found,
            ),
          )
        }

        override fun run(actionId: String) {}

        override fun assignShortcut(actionId: String) {}

        override fun openSettings(pageId: String, filter: String) {}
      }
    val (search, sink) = fakeSearch(SearchTab.ACTIONS, actions)
    fun shown() = sink.popup!!.includeDisabled to sink.popup!!.rows.size
    search.query("")
    assertEquals(false to 0, shown(), "nothing typed")
    search.query("push")
    assertEquals(true to 1, shown())
    search.query("pushes")
    assertEquals("pushes" to true, asked.last(), "the same text continued")
    search.query("ref")
    assertEquals("ref" to false, asked.last(), "another text")
    assertEquals(false to 1, shown())
    search.includeDisabled(true)
    search.includeDisabled(false)
    search.query("push")
    assertEquals(false to 0, shown(), "the user set the box")
  }

  /** What the fake backend got: the search's item callback and the popup's last state. */
  private class Sink {
    lateinit var onItem: (kotlinx.serialization.json.JsonObject) -> Unit
    lateinit var onEnd: () -> Unit
    lateinit var onProvider: (String, Boolean) -> Unit
    var popup: SearchPopup? = null
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * `SeTextFilter.toState` with every toggle on: the client's keys, each with "true".
   */
  @Test
  fun textFilterCarriesTheToggles() {
    val map = SearchTab.TEXT.filter(TextOptions(matchCase = true, words = true, regex = true))
    assertEquals(
      """{"TEXT_FILTER":["true"],"MATCH_CASE":["true"],"WORDS":["true"],"REGEX":["true"]}""",
      map["map"].toString(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * A toggle searches again with it, and the next popup opens with it, as `findInProjectModel`.
   */
  @Test
  fun textTogglesSearchAgainAndStayForTheNextPopup() {
    val filters = mutableListOf<kotlinx.serialization.json.JsonObject>()
    var providerIds: (kotlinx.serialization.json.JsonElement?) -> Unit = {}
    val backend =
      object : SearchBackend {
        override fun search(
          providerIds: List<String>,
          isAllTab: Boolean,
          filter: kotlinx.serialization.json.JsonObject,
          query: String,
          onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
          onProvider: (String, Boolean) -> Unit,
          onEnd: () -> Unit,
        ) = kotlinx.coroutines.Job().also { filters += filter }

        override fun choose(
          item: kotlinx.serialization.json.JsonObject,
          modifiers: Int,
          query: String,
          isAllTab: Boolean,
          onDone: (Boolean) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun availableProviderIds(
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) = kotlinx.coroutines.Job().also { providerIds = onResult }

        override fun endSession() {}
      }
    var popup: SearchPopup? = null
    val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
    search.open(SearchTab.TEXT)
    providerIds(null)
    search.query("hello")
    search.textOptions(TextOptions(matchCase = true))
    // The empty query on open, "hello", then "hello" with the toggle.
    assertEquals(3, filters.size)
    assertEquals("""["true"]""", filters.last()["map"]!!.jsonObject["MATCH_CASE"].toString())
    assertEquals(TextOptions(matchCase = true), popup?.textOptions)
    search.close()
    search.open(SearchTab.TEXT)
    assertEquals(TextOptions(matchCase = true), popup?.textOptions)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * The header's scope and type go out as `SeTextFilter.toState` puts them, and a choice searches
   * again; the scopes and masks come from the backend when the popup opens.
   */
  @Test
  fun textHeaderFiltersGoInTheFilterAndSearchAgain() {
    val filters = mutableListOf<kotlinx.serialization.json.JsonObject>()
    var providerIds: (kotlinx.serialization.json.JsonElement?) -> Unit = {}
    val backend =
      object : SearchBackend {
        override fun search(
          providerIds: List<String>,
          isAllTab: Boolean,
          filter: kotlinx.serialization.json.JsonObject,
          query: String,
          onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
          onProvider: (String, Boolean) -> Unit,
          onEnd: () -> Unit,
        ) = kotlinx.coroutines.Job().also { filters += filter }

        override fun choose(
          item: kotlinx.serialization.json.JsonObject,
          modifiers: Int,
          query: String,
          isAllTab: Boolean,
          onDone: (Boolean) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun availableProviderIds(
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) = kotlinx.coroutines.Job().also { providerIds = onResult }

        override fun searchScopes(
          providerIds: List<String>,
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) =
          kotlinx.coroutines.Job().also {
            onResult(
              kotlinx.serialization.json.Json.parseToJsonElement(
                """[{"value":"TextSearchContributor"},{"scopes":[
                  {"scopeId":"p","name":"Project Files","isSeparator":false},
                  {"scopeId":"s","name":"","isSeparator":true},
                  {"scopeId":"o","name":"Open Files","isSeparator":false}],
                  "selectedScopeId":"p","projectScopeId":"p","everywhereScopeId":"a"}]""",
              ),
            )
          }

        override fun primaryExtensions(onResult: (List<String>?) -> Unit) =
          kotlinx.coroutines.Job().also { onResult(listOf("java")) }

        override fun endSession() {}
      }
    var popup: SearchPopup? = null
    val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
    search.open(SearchTab.TEXT)
    providerIds(null)
    assertEquals(
      TextScopes(
        listOf(
          TextScope("p", "Project Files", false),
          TextScope("s", "", true),
          TextScope("o", "Open Files", false),
        ),
        "p",
        "a",
        "p",
      ),
      popup?.scopes?.get(SearchTab.TEXT),
    )
    assertEquals(
      listOf("*.java", "*.properties", "*.jsp", "*.xml", "*.html", "*.css"),
      popup?.fileMasks,
    )
    search.query("hello")
    val before = filters.size
    search.textOptions(popup!!.textOptions.copy(scopeId = "o"))
    search.textOptions(popup!!.textOptions.copy(fileMask = "*.xml"))
    assertEquals(before + 2, filters.size)
    val map = filters.last()["map"]!!.jsonObject
    assertEquals("""["o"]""", map["SELECTED_SCOPE_ID"].toString())
    assertEquals("""["*.xml"]""", map["SELECTED_TYPE"].toString())
    search.close()
    search.open(SearchTab.TEXT)
    // The mask stays (FindSettings.fileMask); the scope comes from the backend's selectedScopeId,
    // as scope ids belong to the session that made them.
    assertEquals(TextOptions(fileMask = "*.xml"), popup?.textOptions)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/296
   *
   * Row 136: the scopes and masks a closed popup asked for arrive after it opened again; they are
   * dropped, as scope ids belong to the session that made them.
   */
  @Test
  fun lateScopesOfAClosedPopupAreDropped() {
    val scopes = mutableListOf<(kotlinx.serialization.json.JsonElement?) -> Unit>()
    val masks = mutableListOf<(List<String>?) -> Unit>()
    val backend =
      object : SearchBackend {
        override fun search(
          providerIds: List<String>,
          isAllTab: Boolean,
          filter: kotlinx.serialization.json.JsonObject,
          query: String,
          onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
          onProvider: (String, Boolean) -> Unit,
          onEnd: () -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun choose(
          item: kotlinx.serialization.json.JsonObject,
          modifiers: Int,
          query: String,
          isAllTab: Boolean,
          onDone: (Boolean) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun availableProviderIds(
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun searchScopes(
          providerIds: List<String>,
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) = kotlinx.coroutines.Job().also { scopes += onResult }

        override fun primaryExtensions(onResult: (List<String>?) -> Unit) =
          kotlinx.coroutines.Job().also { masks += onResult }

        override fun endSession() {}
      }
    var popup: SearchPopup? = null
    val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
    search.open(SearchTab.TEXT)
    search.close()
    search.open(SearchTab.TEXT)
    scopes.first()(
      kotlinx.serialization.json.Json.parseToJsonElement(
        """[{"value":"TextSearchContributor"},{"scopes":[
          {"scopeId":"old","name":"Project Files","isSeparator":false}],"selectedScopeId":"old"}]""",
      ),
    )
    masks.first()(listOf("java"))
    assertEquals(null, popup?.scopes?.get(SearchTab.TEXT))
    assertEquals(SearchPopup(SearchTab.TEXT).fileMasks, popup?.fileMasks)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * Files, Classes and Symbols send `SeTargetsFilter.toState()`: the scope as `SELECTED_SCOPE_ID`
   * and the unticked types as `HIDDEN_TYPES.default`; their first search waits for both, and a
   * change searches again. A chosen scope is found again by name in the next popup.
   */
  @Test
  fun targetHeaderFiltersGoInTheFilterAndSearchAgain() {
    for (tab in listOf(SearchTab.FILES, SearchTab.CLASSES, SearchTab.SYMBOLS)) {
      val filters = mutableListOf<kotlinx.serialization.json.JsonObject>()
      var providerIds: (kotlinx.serialization.json.JsonElement?) -> Unit = {}
      var round = 0
      val backend =
        object : SearchBackend {
          override fun search(
            providerIds: List<String>,
            isAllTab: Boolean,
            filter: kotlinx.serialization.json.JsonObject,
            query: String,
            onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
            onProvider: (String, Boolean) -> Unit,
            onEnd: () -> Unit,
          ) = kotlinx.coroutines.Job().also { filters += filter }

          override fun choose(
            item: kotlinx.serialization.json.JsonObject,
            modifiers: Int,
            query: String,
            isAllTab: Boolean,
            onDone: (Boolean) -> Unit,
          ) = kotlinx.coroutines.Job()

          override fun availableProviderIds(
            onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
          ) = kotlinx.coroutines.Job().also { providerIds = onResult }

          // Scope ids are new in each session; the names stay.
          override fun searchScopes(
            providerIds: List<String>,
            onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
          ) =
            kotlinx.coroutines.Job().also {
              onResult(
                kotlinx.serialization.json.Json.parseToJsonElement(
                  """{"x":{"scopes":[
                    {"scopeId":"p$round","name":"Project Files","isSeparator":false},
                    {"scopeId":"a$round","name":"All Places","isSeparator":false}],
                    "selectedScopeId":"p$round","projectScopeId":"p$round",
                    "everywhereScopeId":"a$round"}}""",
                ),
              )
            }

          override fun typeStates(
            providerIds: List<String>,
            onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
          ) =
            kotlinx.coroutines.Job().also {
              onResult(
                kotlinx.serialization.json.Json.parseToJsonElement(
                  """[{"name":"Java","iconId":null,"isEnabled":true},
                    {"name":"XML","iconId":null,"isEnabled":false}]""",
                ),
              )
            }

          override fun endSession() {}
        }
      var popup: SearchPopup? = null
      val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
      search.open(tab)
      providerIds(null)
      assertEquals(listOf("Java", "XML"), popup?.types?.get(tab)?.map { it.name })
      search.query("main")
      val baseline = filters.size
      val first = filters.last()["map"]!!.jsonObject
      assertEquals("""["p0"]""", first["SELECTED_SCOPE_ID"].toString(), "$tab")
      assertEquals("""["true"]""", first["IS_AUTO_TOGGLE_POSSIBLE"].toString(), "$tab")
      assertEquals("""["XML"]""", first["HIDDEN_TYPES.default"].toString(), "$tab")
      search.targetFilter(tab, popup!!.targets[tab]!!.copy(scopeId = "a0", autoToggle = false))
      search.targetFilter(tab, popup!!.targets[tab]!!.copy(hiddenTypes = listOf("Java", "XML")))
      assertEquals(baseline + 2, filters.size, "$tab")
      val map = filters.last()["map"]!!.jsonObject
      assertEquals("""["a0"]""", map["SELECTED_SCOPE_ID"].toString(), "$tab")
      assertEquals("""["false"]""", map["IS_AUTO_TOGGLE_POSSIBLE"].toString(), "$tab")
      assertEquals("""["Java","XML"]""", map["HIDDEN_TYPES.default"].toString(), "$tab")
      search.close()
      round = 1
      search.open(tab)
      providerIds(null)
      assertEquals("a1", popup?.targets?.get(tab)?.scopeId, "$tab")
    }
  }

  /**
   * A fake backend for Files, Classes and Symbols: every search's filter and its `onEnd` are kept,
   * the scopes are Project Files (`p`, selected) and All Places (`a`), one type.
   */
  private class TargetBackend : SearchBackend {
    val searches = mutableListOf<Pair<kotlinx.serialization.json.JsonObject, () -> Unit>>()
    var providerIds: (kotlinx.serialization.json.JsonElement?) -> Unit = {}

    override fun search(
      providerIds: List<String>,
      isAllTab: Boolean,
      filter: kotlinx.serialization.json.JsonObject,
      query: String,
      onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
      onProvider: (String, Boolean) -> Unit,
      onEnd: () -> Unit,
    ) = kotlinx.coroutines.Job().also { searches += filter to onEnd }

    override fun choose(
      item: kotlinx.serialization.json.JsonObject,
      modifiers: Int,
      query: String,
      isAllTab: Boolean,
      onDone: (Boolean) -> Unit,
    ) = kotlinx.coroutines.Job()

    override fun availableProviderIds(onResult: (kotlinx.serialization.json.JsonElement?) -> Unit) =
      kotlinx.coroutines.Job().also { providerIds = onResult }

    override fun searchScopes(
      providerIds: List<String>,
      onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
    ) =
      kotlinx.coroutines.Job().also {
        onResult(
          kotlinx.serialization.json.Json.parseToJsonElement(
            """{"x":{"scopes":[
              {"scopeId":"p","name":"Project Files","isSeparator":false},
              {"scopeId":"a","name":"All Places","isSeparator":false}],
              "selectedScopeId":"p","projectScopeId":"p","everywhereScopeId":"a"}}""",
          ),
        )
      }

    override fun typeStates(
      providerIds: List<String>,
      onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
    ) =
      kotlinx.coroutines.Job().also {
        onResult(
          kotlinx.serialization.json.Json.parseToJsonElement(
            """[{"name":"Java","iconId":null,"isEnabled":true}]""",
          ),
        )
      }

    override fun endSession() {}

    /** The last search's `SELECTED_SCOPE_ID` and `IS_AUTO_TOGGLE_POSSIBLE`, e.g. `a false`. */
    fun lastScope(): String {
      val map = searches.last().first["map"]!!.jsonObject
      return "${map["SELECTED_SCOPE_ID"]!!.jsonArray[0].jsonPrimitive.content} " +
        map["IS_AUTO_TOGGLE_POSSIBLE"]!!.jsonArray[0].jsonPrimitive.content
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * SePopupContentPane: a typed query that finds nothing on Files, Classes or Symbols switches to
   * the everywhere scope and searches again (`autoToggle(true)`); a query that no longer contains
   * it switches back (SeTabVm's `autoToggle(false)`); a scope the user picked stays.
   */
  @Test
  fun nothingFoundSwitchesToEverywhereAndBack() {
    val backend = TargetBackend()
    var popup: SearchPopup? = null
    val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
    search.open(SearchTab.CLASSES)
    backend.providerIds(null)
    search.query("zq")
    assertEquals("p true", backend.lastScope())
    val before = backend.searches.size
    backend.searches.last().second()
    assertEquals(before + 1, backend.searches.size)
    assertEquals("a false", backend.lastScope())
    assertEquals("a", popup?.targets?.get(SearchTab.CLASSES)?.scopeId)
    // Nothing in everywhere either: no more searches.
    backend.searches.last().second()
    assertEquals(before + 1, backend.searches.size)
    // A longer query of the same family stays in everywhere; another one goes back.
    search.query("zqx")
    assertEquals("a false", backend.lastScope())
    search.query("main")
    assertEquals("p true", backend.lastScope())
    // The user picks Project Files: nothing found no longer switches.
    search.targetFilter(SearchTab.CLASSES, popup!!.targets[SearchTab.CLASSES]!!.copy(scopeId = "a"))
    search.targetFilter(SearchTab.CLASSES, popup!!.targets[SearchTab.CLASSES]!!.copy(scopeId = "p"))
    val picked = backend.searches.size
    backend.searches.last().second()
    assertEquals(picked, backend.searches.size)
    // An empty query never switches.
    search.close()
    search.open(SearchTab.FILES)
    backend.providerIds(null)
    val empty = backend.searches.size
    backend.searches.last().second()
    assertEquals(empty, backend.searches.size)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/58
   *
   * SeAllTab's `autoToggle`: nothing found on the All tab ticks "Include non-project items" and
   * searches again with `IS_EVERYWHERE` true; a query outside that family unticks it; after the
   * user clicks the check box, nothing switches.
   */
  @Test
  fun nothingFoundOnAllTabTicksIncludeNonProjectItems() {
    val backend = TargetBackend()
    var popup: SearchPopup? = null
    val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
    fun lastEverywhere() =
      backend.searches
        .last()
        .first["map"]!!
        .jsonObject["IS_EVERYWHERE"]!!
        .jsonArray[0]
        .jsonPrimitive
        .content
    search.open(SearchTab.ALL)
    backend.providerIds(null)
    search.query("zq")
    assertEquals("false", lastEverywhere())
    val before = backend.searches.size
    backend.searches.last().second()
    assertEquals(before + 1, backend.searches.size)
    assertEquals("true", lastEverywhere())
    assertEquals(true, popup?.everywhere)
    search.query("zqx")
    assertEquals("true", lastEverywhere())
    search.query("main")
    assertEquals("false", lastEverywhere())
    assertEquals(false, popup?.everywhere)
    // The user clicks the check box (on, then off): nothing found no longer switches.
    search.everywhere(true)
    search.everywhere(false)
    val clicked = backend.searches.size
    backend.searches.last().second()
    assertEquals(clicked, backend.searches.size)
    assertEquals("false", lastEverywhere())
  }

  /** An action search that answers only when the test calls [answer]. */
  private class LateActions : ActionSearchBackend {
    var answer: (ActionResults) -> Unit = {}

    override fun search(
      pattern: String,
      includeDisabled: Boolean,
      withOptions: Boolean,
      isCurrent: () -> Boolean,
      answer: (ActionResults) -> Unit,
    ) {
      this.answer = answer
    }

    override fun run(actionId: String) {}

    override fun assignShortcut(actionId: String) {}

    override fun openSettings(pageId: String, filter: String) {}
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/597
   *
   * While the options of the Settings pages are on their way the Actions tab shows what it has and
   * goes on loading, without ticking "Include disabled actions"; the second answer keeps the
   * selected row.
   */
  @Test
  fun theActionsTabLoadsOnUntilTheSettingsOptionsAreHere() {
    val actions = LateActions()
    var popup: SearchPopup? = null
    val search =
      SearchEverywhere(TargetBackend(), {}, actions, update = { change -> popup = change(popup) })
    search.open(SearchTab.ACTIONS)
    search.query("inlay")
    fun row(id: String, enabled: Boolean = true) =
      ActionRow(id, id, null, null, null, null, enabled)
    val disabled = listOf(row("Off", enabled = false))
    actions.answer(ActionResults(disabled, true, autoIncluded = true, isLoading = true))
    assertEquals(true, popup?.searching)
    assertEquals(false, popup?.includeDisabled)
    actions.answer(ActionResults(listOf(row("A"), row("B")), false, false, isLoading = true))
    assertEquals(2, popup?.rows?.size)
    popup = popup?.copy(selected = 1)
    actions.answer(ActionResults(listOf(row("A"), row("Option"), row("B")), false, false))
    assertEquals(false, popup?.searching)
    assertEquals(2, popup?.selected)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * SePopupContentPane checks for nothing found when the All tab's results end, the local actions
   * provider's included: action rows that come after an empty backend end keep the box unticked.
   */
  @Test
  fun lateActionRowsOnAllTabKeepIncludeNonProjectItemsOff() {
    val backend = TargetBackend()
    val actions = LateActions()
    var popup: SearchPopup? = null
    val search =
      SearchEverywhere(backend, {}, actions, update = { change -> popup = change(popup) })
    search.open(SearchTab.ALL)
    backend.providerIds(null)
    search.query("Conc")
    val before = backend.searches.size
    backend.searches.last().second()
    assertEquals(before, backend.searches.size, "waits for the action search")
    actions.answer(
      ActionResults(
        listOf(ActionRow("Concurrency", "Concurrency", null, null, null, null, true)),
        false,
        false,
      ),
    )
    assertEquals(before, backend.searches.size)
    assertEquals(false, popup?.everywhere)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * Neither the backend nor the actions find anything: the box ticks once, whichever is last.
   */
  @Test
  fun nothingFoundByBackendAndActionsTicksOnceWhicheverIsLast() {
    for (actionsLast in listOf(true, false)) {
      val backend = TargetBackend()
      val actions = LateActions()
      var popup: SearchPopup? = null
      val search =
        SearchEverywhere(backend, {}, actions, update = { change -> popup = change(popup) })
      search.open(SearchTab.ALL)
      backend.providerIds(null)
      search.query("zq")
      val before = backend.searches.size
      val nothing = ActionResults(emptyList(), false, false)
      if (actionsLast) {
        backend.searches.last().second()
        assertEquals(before, backend.searches.size)
        actions.answer(nothing)
      } else {
        actions.answer(nothing)
        backend.searches.last().second()
      }
      assertEquals(before + 1, backend.searches.size, "actionsLast=$actionsLast")
      assertEquals(true, popup?.everywhere)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * SeAllFilterEditor's provider filter: the names from `getDisplayNameForProviders` by name, the
   * client's Top Hit left out; unticked providers are kept on the client
   * (`SearchEverywhereConfiguration`), not asked, and sent as `ENABLED_PROVIDER_IDS` with the
   * client's Top Hit following the backend's (`fixDisabledProviders`).
   */
  @Test
  fun allTabProviderFilterLeavesOutTheUntickedProviders() {
    SearchSettings.loadState(null)
    try {
      val searches = mutableListOf<Pair<List<String>, kotlinx.serialization.json.JsonObject>>()
      var asked: List<String>? = null
      val backend =
        object : SearchBackend {
          override fun search(
            providerIds: List<String>,
            isAllTab: Boolean,
            filter: kotlinx.serialization.json.JsonObject,
            query: String,
            onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
            onProvider: (String, Boolean) -> Unit,
            onEnd: () -> Unit,
          ) = kotlinx.coroutines.Job().also { searches += providerIds to filter }

          override fun choose(
            item: kotlinx.serialization.json.JsonObject,
            modifiers: Int,
            query: String,
            isAllTab: Boolean,
            onDone: (Boolean) -> Unit,
          ) = kotlinx.coroutines.Job()

          override fun availableProviderIds(
            onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
          ) =
            kotlinx.coroutines.Job().also {
              onResult(
                Json.parseToJsonElement(
                  """{"essential":[{"value":"FileSearchEverywhereContributor"}],
                    "nonEssentialNonAdapted":[{"value":"TextSearchContributor"},
                     {"value":"TopHitSEContributor-Host"}]}""",
                ),
              )
            }

          override fun providerNames(
            providerIds: List<String>,
            onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
          ) =
            kotlinx.coroutines.Job().also {
              asked = providerIds
              onResult(
                Json.parseToJsonElement(
                  """[{"value":"TextSearchContributor"},"Text",
                    {"value":"FileSearchEverywhereContributor"},"Files",
                    {"value":"TopHitSEContributor-Host"},"Top Hit",
                    {"value":"TopHitSEContributor"},"Top Hit (On Client)"]""",
                ),
              )
            }

          override fun endSession() {}
        }
      var popup: SearchPopup? = null
      val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
      search.open(SearchTab.ALL)
      assertEquals(
        listOf(
          "FileSearchEverywhereContributor",
          "TextSearchContributor",
          "TopHitSEContributor-Host",
        ),
        asked,
      )
      assertEquals(
        listOf(
          "FileSearchEverywhereContributor" to "Files",
          "TextSearchContributor" to "Text",
          "TopHitSEContributor-Host" to "Top Hit",
        ),
        popup?.providers,
      )
      search.query("main")
      search.disabledProviders(listOf("TextSearchContributor", "TopHitSEContributor-Host"))
      val (ids, filter) = searches.last()
      assertEquals(listOf("FileSearchEverywhereContributor"), ids)
      assertEquals(
        """["TextSearchContributor","TopHitSEContributor-Host","TopHitSEContributor"]""",
        filter["map"]!!.jsonObject["ENABLED_PROVIDER_IDS"].toString(),
      )
      // Kept for the app: the next popup starts with them.
      search.close()
      search.open(SearchTab.ALL)
      assertEquals(
        listOf("TextSearchContributor", "TopHitSEContributor-Host"),
        popup?.disabledProviders,
      )
    } finally {
      SearchSettings.loadState(null)
    }
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * JComboboxAction's field: a typed mask is the filter's type as it is; blank or "All file types"
   * is none (`getNormalizedText`).
   */
  @Test
  fun typedFileMaskIsNormalized() {
    assertEquals("*.kt", fileMaskOf("*.kt", "All file types"))
    assertEquals("Main*.java", fileMaskOf("Main*.java", "All file types"))
    assertEquals(null, fileMaskOf("", "All file types"))
    assertEquals(null, fileMaskOf("  ", "All file types"))
    assertEquals(null, fileMaskOf("All file types", "All file types"))
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/257
   *
   * FindSettings.recentFileMasks: the mask in use when the popup closes (`saveMask`) is listed
   * first next time, before the language masks; one used again moves to the top.
   */
  @Test
  fun usedFileMasksAreListedFirst() {
    val backend =
      object : SearchBackend {
        override fun search(
          providerIds: List<String>,
          isAllTab: Boolean,
          filter: kotlinx.serialization.json.JsonObject,
          query: String,
          onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
          onProvider: (String, Boolean) -> Unit,
          onEnd: () -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun choose(
          item: kotlinx.serialization.json.JsonObject,
          modifiers: Int,
          query: String,
          isAllTab: Boolean,
          onDone: (Boolean) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun availableProviderIds(
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun primaryExtensions(onResult: (List<String>?) -> Unit) =
          kotlinx.coroutines.Job().also { onResult(listOf("java")) }

        override fun endSession() {}
      }
    var popup: SearchPopup? = null
    val search = SearchEverywhere(backend, {}, update = { change -> popup = change(popup) })
    val languages = listOf("*.java", "*.properties", "*.jsp", "*.xml", "*.html", "*.css")
    search.open(SearchTab.TEXT)
    assertEquals(languages, popup?.fileMasks)
    search.textOptions(popup!!.textOptions.copy(fileMask = "*.kt"))
    search.close()
    search.open(SearchTab.TEXT)
    assertEquals(listOf("*.kt") + languages, popup?.fileMasks)
    search.textOptions(popup!!.textOptions.copy(fileMask = "*.xml"))
    search.close()
    search.open(SearchTab.TEXT)
    assertEquals(listOf("*.xml", "*.kt") + (languages - "*.xml"), popup?.fileMasks)
  }

  /** A [SearchEverywhere] on a fake backend, opened on [tab] with the provider ids answered. */
  private fun fakeSearch(
    tab: SearchTab,
    actions: ActionSearchBackend? = null,
  ): Pair<SearchEverywhere, Sink> {
    val sink = Sink()
    var providerIds: (kotlinx.serialization.json.JsonElement?) -> Unit = {}
    val backend =
      object : SearchBackend {
        override fun search(
          providerIds: List<String>,
          isAllTab: Boolean,
          filter: kotlinx.serialization.json.JsonObject,
          query: String,
          onItem: (kotlinx.serialization.json.JsonObject) -> Unit,
          onProvider: (String, Boolean) -> Unit,
          onEnd: () -> Unit,
        ) =
          kotlinx.coroutines.Job().also {
            sink.onItem = onItem
            sink.onProvider = onProvider
            sink.onEnd = onEnd
          }

        override fun choose(
          item: kotlinx.serialization.json.JsonObject,
          modifiers: Int,
          query: String,
          isAllTab: Boolean,
          onDone: (Boolean) -> Unit,
        ) = kotlinx.coroutines.Job()

        override fun availableProviderIds(
          onResult: (kotlinx.serialization.json.JsonElement?) -> Unit,
        ) = kotlinx.coroutines.Job().also { providerIds = onResult }

        override fun endSession() {}
      }
    val search =
      SearchEverywhere(backend, {}, actions, update = { change -> sink.popup = change(sink.popup) })
    search.open(tab)
    providerIds(null)
    return search to sink
  }

  /**
   * The size before the colour, 16, was taken for its red when the blue was 255: #0080FF was read
   * as #100080.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1054
   */
  @Test
  fun aColourWithAFullBlueIsReadFromItsStart() {
    val bytes = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN)
    bytes.putLong(RgbaColor.id.hash).putInt(16)
    for (part in listOf(0, 128, 255, 255)) bytes.putInt(part)
    val blob = Base64.getEncoder().encodeToString(bytes.array())
    val colour = colorRef(buildJsonObject { put("serializedValue", blob) })
    assertEquals(ColorRef(null, 0xFF0080FF), colour)
  }

  /**
   * A colour with a light and a dark half was read as its light one: black, also in a dark theme.
   *
   * Bug: https://github.com/safeuq/ideate-editor/issues/1053
   */
  @Test
  fun aColourOfTwoHalvesKeepsBoth() {
    val bytes = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    bytes.putLong(DualColor.id.hash).putInt(32)
    for (part in listOf(0, 0, 0, 255, 187, 187, 187, 255)) bytes.putInt(part)
    val blob = Base64.getEncoder().encodeToString(bytes.array())
    val colour = colorRef(buildJsonObject { put("serializedValue", blob) })
    assertEquals(ColorRef(null, 0xFF000000, dark = 0xFFBBBBBB), colour)
  }
}
