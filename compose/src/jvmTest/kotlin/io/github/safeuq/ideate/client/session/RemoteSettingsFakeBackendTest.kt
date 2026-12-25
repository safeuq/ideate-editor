package io.github.safeuq.ideate.client.session

import com.jetbrains.rd.ide.model.RdProjectId
import io.github.safeuq.ideate.client.testing.FakeBackend
import io.github.safeuq.ideate.client.testing.SettingsBackend
import io.github.safeuq.ideate.client.testing.addSettingsSession
import io.github.safeuq.ideate.client.testing.addSolution
import io.github.safeuq.ideate.client.testing.answerSettings
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Row 157 step C: what the backend sees when the Settings window applies, closes and reverts, in
 * JetBrains Client's order (SettingsEditor, ConfigurableEditor, SettingsDialog,
 * ThinClientSettingsDialog; docs/plans/settings-and-project-structure.md, step C).
 */
class RemoteSettingsFakeBackendTest {
  private val fakeBackend = FakeBackend()
  private lateinit var settingsBackend: SettingsBackend
  private lateinit var session: ClientSession
  private val pages = HashMap<String, OpenPage>()
  private val navigated: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList()
  private lateinit var backendSession: com.jetbrains.codeWithMe.model.RemoteSettingsSession

  @AfterTest fun closeBackend() = fakeBackend.close()

  /** The window open with nothing seen yet but `session show`. */
  private fun openWindow() {
    fakeBackend.backend { protocol ->
      protocol.addSolution(1, "/work/alpha")
      backendSession = protocol.addSettingsSession(RdProjectId("p-alpha"))
      settingsBackend = backendSession.answerSettings(protocol.lifetime)
    }
    session = fakeBackend.session("/work/alpha")
    fakeBackend.settle()
    session.openSettings(navigate = { navigated += it }) {}
    fakeBackend.settle()
    assertEquals(listOf("session show"), takeSeen())
  }

  /** Selects page [id] after leaving [left], as SettingsWindow does. */
  private fun show(id: String, left: String? = null) {
    if (left != null) session.leaveSettingsPage(left)
    session.showSettingsPage(id) { pages[id] = it }
    fakeBackend.settle()
  }

  private fun setModified(id: String) {
    fakeBackend.backend { settingsBackend.setModified(id, true) }
    fakeBackend.settle()
  }

  private fun takeSeen(): List<String> {
    val seen = settingsBackend.seen.toList()
    settingsBackend.seen.clear()
    return seen
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * ThinClientRemoteSettingsManager.bindModel: `navigate` reaches the open window only.
   */
  @Test
  fun navigateReachesTheOpenWindowOnly() {
    openWindow()
    fakeBackend.backend { backendSession.navigate.fire("http.proxy") }
    fakeBackend.settle()
    assertEquals(listOf("http.proxy"), navigated)
    session.closeSettings(ok = false)
    fakeBackend.settle()
    fakeBackend.backend { backendSession.navigate.fire("preferences.general") }
    fakeBackend.settle()
    assertEquals(listOf("http.proxy"), navigated)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * A shown page is added asked for and checked.
   */
  @Test
  fun aShownPageIsAddedAskedForAndChecked() {
    openWindow()
    show("http.proxy")
    assertEquals(
      listOf("model added http.proxy", "content asked http.proxy", "checkIsModified http.proxy"),
      takeSeen(),
    )
    assertNotNull(pages["http.proxy"]?.content)
    assertFalse(session.settingsStatus.applyEnabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/674
   *
   * The search text goes to the backend, which shows the option on the page; not after closing.
   */
  @Test
  fun theSearchTextGoesToTheBackend() {
    openWindow()
    session.showFoundOption("wrap comments")
    session.showFoundOption("")
    fakeBackend.settle()
    assertEquals(listOf("found option wrap comments", "found option "), takeSeen())
    session.closeSettings(ok = false)
    session.showFoundOption("wrap")
    fakeBackend.settle()
    assertEquals(listOf("session cancel"), takeSeen())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Ok applies every modified page then the session.
   */
  @Test
  fun okAppliesEveryModifiedPageThenTheSession() {
    openWindow()
    show("http.proxy")
    show("preferences.general", left = "http.proxy")
    takeSeen()
    // The backend's isModified changes: each is checked at once (ExternalUpdateRequest).
    setModified("http.proxy")
    setModified("preferences.general")
    assertEquals(
      listOf("checkIsModified http.proxy", "checkIsModified preferences.general"),
      takeSeen(),
    )
    assertTrue(session.settingsStatus.applyEnabled)
    session.closeSettings(ok = true)
    fakeBackend.settle()
    assertEquals(
      listOf(
        // checkModified(current), then each page of the set in the order it joined.
        "checkIsModified preferences.general",
        "page apply http.proxy",
        "checkIsModified http.proxy",
        "page apply preferences.general",
        "checkIsModified preferences.general",
        // The window closes (disposeUIResources), then ThinClientSettingsDialog fires apply.
        "model removed preferences.general",
        "model removed http.proxy",
        "session apply",
      ),
      takeSeen(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Apply applies the pages only and stays enabled on another page.
   */
  @Test
  fun applyAppliesThePagesOnlyAndStaysEnabledOnAnotherPage() {
    openWindow()
    show("http.proxy")
    setModified("http.proxy")
    // Another page: Apply follows the whole set, Revert only the shown page.
    show("preferences.general", left = "http.proxy")
    assertTrue(session.settingsStatus.applyEnabled)
    assertFalse(session.settingsStatus.revertEnabled)
    takeSeen()
    session.applySettingsPages()
    fakeBackend.settle()
    assertEquals(
      listOf(
        "checkIsModified preferences.general",
        "page apply http.proxy",
        "checkIsModified http.proxy",
      ),
      takeSeen(),
    )
    // The backend still says modified, so the page stays in the set until it says otherwise.
    assertTrue(session.settingsStatus.applyEnabled)
    fakeBackend.backend { settingsBackend.setModified("http.proxy", false) }
    fakeBackend.settle()
    assertFalse(session.settingsStatus.applyEnabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Cancel ends the pages then cancels the session.
   */
  @Test
  fun cancelEndsThePagesThenCancelsTheSession() {
    openWindow()
    show("http.proxy")
    show("preferences.general", left = "http.proxy")
    setModified("http.proxy")
    takeSeen()
    session.closeSettings(ok = false)
    fakeBackend.settle()
    // SettingsDialog closes (lifetimes end) before ThinClientSettingsDialog fires cancel.
    assertEquals(
      listOf(
        "model removed preferences.general",
        "model removed http.proxy",
        "session cancel",
      ),
      takeSeen(),
    )
    assertFalse(session.settingsStatus.applyEnabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * A released page asks for its content again.
   */
  @Test
  fun aReleasedPageAsksForItsContentAgain() {
    openWindow()
    val ids = (1..7).map { "page$it" }
    var left: String? = null
    for (id in ids) {
      show(id, left)
      left = id
    }
    show("page1", left = "page7")
    val seen = takeSeen()
    val firstAsked = seen.indexOf("content asked page1")
    val released = seen.indexOf("content released page1")
    assertTrue(released >= 0, "page1 was let go: $seen")
    assertEquals(firstAsked, seen.indexOf("content asked page1"))
    assertTrue(seen.lastIndexOf("content asked page1") > released, "asked again: $seen")
    assertNotNull(pages["page1"]?.content)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Ok right after the backend says modified applies.
   */
  @Test
  fun okRightAfterTheBackendSaysModifiedApplies() {
    openWindow()
    show("http.proxy")
    takeSeen()
    fakeBackend.backend { settingsBackend.setModified("http.proxy", true) }
    fakeBackend.settle()
    fakeBackend.client { session.closeSettings(ok = true) }
    fakeBackend.settle()
    assertEquals(
      listOf(
        "checkIsModified http.proxy",
        "checkIsModified http.proxy",
        "page apply http.proxy",
        "checkIsModified http.proxy",
        "model removed http.proxy",
        "session apply",
      ),
      takeSeen(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Ok before the backend says modified applies nothing.
   */
  @Test
  fun okBeforeTheBackendSaysModifiedAppliesNothing() {
    openWindow()
    show("http.proxy")
    takeSeen()
    // OK is queued on the rd thread before the backend's isModified reaches it: the set is empty
    // when OK runs, so no page applies.
    fakeBackend.client {
      session.closeSettings(ok = true)
      fakeBackend.backend { settingsBackend.setModified("http.proxy", true) }
    }
    fakeBackend.settle()
    assertEquals(
      listOf("checkIsModified http.proxy", "model removed http.proxy", "session apply"),
      takeSeen(),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Revert resets only a loaded page.
   */
  @Test
  fun revertResetsOnlyALoadedPage() {
    openWindow()
    fakeBackend.client {
      // Content not arrived yet: reset sends nothing (ThinClientRemoteConfigurable.reset).
      session.showSettingsPage("http.proxy") { pages["http.proxy"] = it }
      session.revertSettingsPage()
    }
    fakeBackend.settle()
    assertFalse("page reset http.proxy" in takeSeen())
    setModified("http.proxy")
    assertTrue(session.settingsStatus.revertEnabled)
    takeSeen()
    session.revertSettingsPage()
    fakeBackend.settle()
    assertEquals(listOf("page reset http.proxy", "checkIsModified http.proxy"), takeSeen())
    fakeBackend.backend { settingsBackend.setModified("http.proxy", false) }
    fakeBackend.settle()
    assertFalse(session.settingsStatus.revertEnabled)
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * Leaving a loaded page in the cache keeps its content.
   */
  @Test
  fun leavingALoadedPageInTheCacheKeepsItsContent() {
    openWindow()
    show("http.proxy")
    show("preferences.general", left = "http.proxy")
    assertNotNull(pages["http.proxy"]?.content)
    assertFalse("content released http.proxy" in takeSeen())
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/323
   *
   * The visible page falling out of the cache keeps its content.
   */
  @Test
  fun theVisiblePageFallingOutOfTheCacheKeepsItsContent() {
    openWindow()
    show("visible")
    fakeBackend.client {
      // Six pages shown and left before their content came; it arrives while "visible" shows
      // again, and each joins the cache, pushing "visible" out.
      var left = "visible"
      for (index in 1..6) {
        val id = "page$index"
        session.leaveSettingsPage(left)
        session.showSettingsPage(id) { pages[id] = it }
        left = id
      }
      session.leaveSettingsPage(left)
      session.showSettingsPage("visible") {}
    }
    fakeBackend.settle()
    assertNotNull(pages["page6"]?.content)
    assertFalse("content released visible" in takeSeen())
    assertNotNull(pages["visible"]?.content)
  }
}
