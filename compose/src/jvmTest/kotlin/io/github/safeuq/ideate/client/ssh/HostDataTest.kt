package io.github.safeuq.ideate.client.ssh

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * HostData's reading of the desktop IDEs' `recentProjects.xml` and the merge with the backends'.
 */
class HostDataTest {
  private val idea =
    InstalledIde("/apps/IDEA.app/Contents", null, "IU", "263.1.1", "2026.3", "IntelliJ IDEA")
  private val newerIdea =
    idea.copy(idePath = "/apps/IDEA-new.app/Contents", buildNumber = "263.10.1")

  /** One entry as IntelliJ IDEA 2026.3 writes it (trimmed), on this Mac. */
  private fun recentProjectsXml(key: String, activation: String?, productCode: String = "IU") =
    """
    <application>
      <component name="RecentProjectsManager">
        <option name="additionalInfo">
          <map>
            <entry key="$key">
              <value>
                <RecentProjectMetaInfo frameTitle="IDLReasonerChoco – OASSolver.java">
                  ${activation?.let { """<option name="activationTimestamp" value="$it" />""" }.orEmpty()}
                  <option name="build" value="$productCode-243.26053.27" />
                  <option name="productionCode" value="$productCode" />
                  <option name="projectOpenTimestamp" value="1700000000000" />
                </RecentProjectMetaInfo>
              </value>
            </entry>
          </map>
        </option>
      </component>
    </application>
    """
      .trimIndent()

  private val choco = "\$USER_HOME\$/Files/Projects/Java/OpenSource/IDLReasonerChoco"

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * Reads an entry with the newest IDE of its product.
   */
  @Test
  fun readsAnEntryWithTheNewestIdeOfItsProduct() {
    assertEquals(
      listOf(
        RecentProject(
          "/Users/dev/Files/Projects/Java/OpenSource/IDLReasonerChoco",
          newerIdea.idePath,
          1745454457133,
          running = false,
        ),
      ),
      HostData.ideRecentProjects(
        mapOf("IntelliJIdea2026.3" to recentProjectsXml(choco, "1745454457133")),
        "/Users/dev",
        listOf(idea, newerIdea),
        emptySet(),
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * Without activation the open time counts.
   */
  @Test
  fun withoutActivationTheOpenTimeCounts() {
    assertEquals(
      listOf(1700000000000),
      HostData.ideRecentProjects(
          mapOf("IntelliJIdea2026.3" to recentProjectsXml("/work/a", null)),
          "/Users/dev",
          listOf(idea),
          emptySet(),
        )
        .map { it.dateLastOpened },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * Only the newest settings folder per product.
   */
  @Test
  fun onlyTheNewestSettingsFolderPerProduct() {
    val projects =
      HostData.ideRecentProjects(
        mapOf(
          "IntelliJIdea2026.2" to recentProjectsXml("/work/old", "1"),
          "IntelliJIdea2026.3" to recentProjectsXml("/work/new", "2"),
          "IntelliJIdea2026.10" to recentProjectsXml("/work/newest", "3"),
          "GoLand2025.1" to recentProjectsXml("/work/go", "4", productCode = "GO"),
        ),
        "/Users/dev",
        listOf(idea),
        emptySet(),
      )
    // GoLand isn't installed: its project is dropped.
    assertEquals(listOf("/work/newest"), projects.map { it.projectPath })
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/633
   *
   * The name and the avatar's colour come from the IDE's file, also when a running backend's entry
   * is the one that counts. A colour index IntelliJ doesn't have is left out.
   */
  @Test
  fun theIdesNameAndColourStayWithARunningBackend() {
    fun xml(color: String) =
      recentProjectsXml("/work/pay", "1")
        .replace("frameTitle=", "displayName=\"Payments\" frameTitle=")
        .replace(
          "</RecentProjectMetaInfo>",
          """<option name="customProjectName" value="pay-all" />
          <option name="colorInfo"><RecentProjectColorInfo $color /></option></RecentProjectMetaInfo>""",
        )
    fun read(color: String) =
      HostData.ideRecentProjects(
        mapOf("IntelliJIdea2026.3" to xml(color)),
        "/Users/dev",
        listOf(idea),
        emptySet(),
      )
    val backend = RecentProject("/work/pay", "/ide/backend", 9, running = true)
    assertEquals(
      listOf(
        backend.copy(
          displayName = "Payments",
          customProjectName = "pay-all",
          color = ProjectColor(4, null),
        ),
      ),
      HostData.mergedRecent(listOf(backend), read("""associatedIndex="4"""")),
    )
    assertEquals(
      ProjectColor(null, "3574F0"),
      read("""associatedIndex="12" customColor="3574F0"""").single().color,
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * A missing folder is dropped.
   */
  @Test
  fun aMissingFolderIsDropped() {
    assertEquals(
      emptyList(),
      HostData.ideRecentProjects(
        mapOf("IntelliJIdea2026.3" to recentProjectsXml(choco, "1")),
        "/Users/dev",
        listOf(idea),
        setOf(choco),
      ),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * Merges by path running first else latest.
   */
  @Test
  fun mergesByPathRunningFirstElseLatest() {
    val backend =
      listOf(
        RecentProject("/work/smoke", "/ide/backend", 1000, running = true),
        RecentProject("/work/xtool", "/ide/backend", 1000, running = false),
      )
    val ide =
      listOf(
        RecentProject("/work/smoke", idea.idePath, 5000, running = false),
        RecentProject("/work/xtool", idea.idePath, 3000, running = false),
        RecentProject("/work/only-ide", idea.idePath, 2000, running = false),
      )
    assertEquals(
      listOf(ide[1], ide[2], backend[0]),
      HostData.mergedRecent(backend, ide),
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * A corrupt file is skipped and the others still count.
   */
  @Test
  fun aCorruptFileIsSkippedAndTheOthersStillCount() {
    assertEquals(
      listOf("/work/go"),
      HostData.ideRecentProjects(
          mapOf(
            "IntelliJIdea2026.3" to "<application><component",
            "GoLand2025.1" to recentProjectsXml("/work/go", "4", productCode = "GO"),
          ),
          "/Users/dev",
          listOf(idea, idea.copy(idePath = "/apps/GoLand.app/Contents", productCode = "GO")),
          emptySet(),
        )
        .map { it.projectPath },
    )
  }

  /**
   * Bug: https://github.com/safeuq/ideate-editor/issues/146
   *
   * A gone key with an escaped ampersand matches.
   */
  @Test
  fun aGoneKeyWithAnEscapedAmpersandMatches() {
    assertEquals(
      emptyList(),
      HostData.ideRecentProjects(
        mapOf("IntelliJIdea2026.3" to recentProjectsXml("/work/R&amp;D", "1")),
        "/Users/dev",
        listOf(idea),
        setOf("/work/R&amp;D"),
      ),
    )
  }
}
