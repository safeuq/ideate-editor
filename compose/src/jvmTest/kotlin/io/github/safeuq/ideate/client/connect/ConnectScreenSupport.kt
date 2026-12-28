package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.session.JetBrainsWorkspace
import io.github.safeuq.ideate.client.session.OpenEditors
import io.github.safeuq.ideate.client.ssh.RecentProject
import io.github.safeuq.ideate.client.ssh.SshHostEntry
import io.github.safeuq.ideate.client.testing.MemoryText
import java.nio.file.Files

/**
 * Shared setup for tests of the connect screen (issue 365): a controller with nothing saved and no
 * Termux, actions that do nothing unless a test passes its own, and a screen on the Link page with
 * nothing going on.
 */
internal fun testConnectActions(
  answerQuestion: () -> Unit = {},
  cancelQuestion: () -> Unit = {},
  dismissMessage: () -> Unit = {},
  cancelStart: () -> Unit = {},
  openDiscovered: (DiscoveredBackend) -> Unit = {},
  openSaved: (SavedConnection) -> Unit = {},
  stopTermux: () -> Unit = {},
  refresh: () -> Unit = {},
  runWithoutProject: (String) -> Unit = {},
) =
  ConnectActions(
    pageChanged = {},
    linkChanged = {},
    fileChanged = {},
    connectLink = {},
    openDiscovered = openDiscovered,
    openSaved = openSaved,
    removeSaved = {},
    allowTermux = {},
    openFolder = {},
    runWithoutProject = runWithoutProject,
    stopTermux = stopTermux,
    listFolders = { _, _ -> },
    refresh = refresh,
    answerQuestion = answerQuestion,
    cancelQuestion = cancelQuestion,
    dismissMessage = dismissMessage,
    cancelStart = cancelStart,
  )

/** The Link page with no backends, no history, nothing busy and nothing asked. */
internal val idleConnectState =
  ConnectScreenState(
    ConnectPage.LINK,
    link = "",
    file = "",
    discovered = emptyList(),
    history = emptyList(),
    termux = null,
    busy = null,
    message = null,
    question = null,
    opening = null,
  )

/** A controller with empty stores, a workspace in a new temporary folder and no Termux. */
internal fun testConnectController(
  storedLostEdits: StoredText? = null,
  storedKeptEdits: KeptEdits? = null,
  ssh: SshSetup? = null,
  termux: Termux? = null,
  savedSession: StoredText? = null,
) =
  ConnectController(
    ConnectionHistory(MemoryText()),
    MemoryText(),
    MemoryText(),
    OpenEditors(
      MemoryText(),
      JetBrainsWorkspace(emptyList(), Files.createTempDirectory("ideate").toFile()),
    ),
    termux = termux,
    storedLostEdits = storedLostEdits,
    storedKeptEdits = storedKeptEdits,
    ssh = ssh,
    savedSession = savedSession,
  )

/** SSH page actions that do nothing. */
internal val testSshActions = sshActions()

/** SSH page actions that do nothing but the ones a test passes. */
internal fun sshActions(
  answerQuestion: () -> Unit = {},
  openProject: (SshHostEntry, RecentProject) -> Unit = { _, _ -> },
  newProjectOn: (SshHostEntry) -> Unit = {},
  runWithoutProject: (String) -> Unit = {},
) =
  SshActions(
    poll = {},
    authenticateHost = {},
    reconnect = {},
    newConnection = {},
    newProjectOn = newProjectOn,
    runWithoutProject = runWithoutProject,
    openBackend = {},
    stopBackend = {},
    formChanged = {},
    checkAndContinue = {},
    ideChosen = {},
    projectPathChanged = {},
    startAndConnect = {},
    authenticate = {},
    cancelDialog = {},
    dialogErrorClosed = {},
    openProject = openProject,
    removeRecent = { _, _ -> },
    stopProject = { _, _ -> },
    removeHost = {},
    listFolders = { { _, _ -> } },
    answerQuestion = answerQuestion,
    cancelQuestion = {},
    cancelProgress = {},
    dismissMessage = {},
  )

/**
 * Waits for the threads of a closed [SshController]: one that still reads a project's files would
 * go to `Dispatchers.Main` after the test took it away, and fail whichever test comes next.
 */
internal fun waitForBackgroundWork() {
  val deadline = System.currentTimeMillis() + 5_000
  while (Thread.getAllStackTraces().keys.any { it.name == "ssh" }) {
    check(System.currentTimeMillis() < deadline) { "SshController's threads didn't end" }
    Thread.sleep(10)
  }
}
