package io.github.safeuq.ideate.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.safeuq.ideate.client.IdeateBundle
import io.github.safeuq.ideate.client.connect.FolderChooser
import io.github.safeuq.ideate.client.connect.Termux
import io.github.safeuq.ideate.client.session.ClientSession
import io.github.safeuq.ideate.client.session.DownloadFolders
import io.github.safeuq.ideate.client.session.DownloadTarget
import io.github.safeuq.ideate.client.session.NotificationBalloon
import io.github.safeuq.ideate.client.session.moveInto
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Asks for the folder on this computer that files from the backend go to. */
// shortcut: one tree from `/`, as on macOS and Linux; Windows' other drives need the path typed.
@Composable
internal fun DownloadFolderChooser(onChoose: (DownloadTarget) -> Unit, onCancel: () -> Unit) {
  var refused by remember { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()
  FolderChooser(
    title = IdeateBundle.message("remote.files.target.directory.chooser.title"),
    initialPath = remember { DownloadFolders.initial },
    listFolders = { path, onResult ->
      scope.launch { onResult(withContext(Dispatchers.IO) { runCatching { foldersIn(path) } }) }
    },
    onChoose = { path ->
      val folder = File(path.ifEmpty { "/" })
      if (folder.isAbsolute && folder.isDirectory && Files.isWritable(folder.toPath())) {
        DownloadFolders.storage?.write(folder.path)
        onChoose { name, file -> moveInto(folder, name, file) }
      } else refused = IdeateBundle.message("remote.files.folder.refused", path)
    },
    onCancel = onCancel,
    root = "/",
    home = System.getProperty("user.home").orEmpty(),
    refused = refused,
    onRefusedClosed = { refused = null },
  )
}

/** Says in a balloon of [session], the one on screen, which files didn't arrive. */
@Composable
internal fun MissedDownloads(session: ClientSession, loaded: Boolean) {
  val missed by DownloadFolders.missed.collectAsState()
  LaunchedEffect(session, loaded, missed) {
    val text = missed?.takeIf { loaded } ?: return@LaunchedEffect
    session.balloons.add(
      NotificationBalloon(
        "File download",
        NotificationBalloon.Type.WARNING,
        title = "",
        content = text.replace("&", "&amp;").replace("<", "&lt;"),
        fadeoutMillis = null,
      ),
    )
    DownloadFolders.missed.value = null
  }
}

/**
 * Every folder gets an arrow, and none is marked as a project: looking into each would make macOS
 * ask for access to Documents, Downloads and Desktop as soon as the home folder shows.
 */
private fun foldersIn(path: String): List<Termux.Folder> =
  (File(path).listFiles()
      ?: throw IOException(IdeateBundle.message("remote.files.folder.unread", path)))
    .filter { it.isDirectory }
    .sortedBy { it.name.lowercase() }
    .map { Termux.Folder(it.name, isProject = false, hasFolders = true, hasHiddenFolders = true) }
