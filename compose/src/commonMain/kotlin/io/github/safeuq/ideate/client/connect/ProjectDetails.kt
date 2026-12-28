package io.github.safeuq.ideate.client.connect

import io.github.safeuq.ideate.client.ui.IconJar
import java.nio.file.Files
import java.nio.file.Path

/**
 * What a project's own files say about it, for its row on the This device page. Example:
 * `ProjectDetails(name = "payments", branch = "feature/payouts", …)`.
 */
data class ProjectDetails(
  /** `.idea/.name`, for a project not named after its folder. */
  val name: String? = null,
  /** Null outside git and with a commit checked out instead of a branch. */
  val branch: String? = null,
  /** The project's own icons as [IconJar] paths, the first to try first; one may be broken. */
  val lightIcons: List<String> = emptyList(),
  val darkIcons: List<String> = emptyList(),
  /** The project's folder no longer exists; nothing else is known then. */
  val isGone: Boolean = false,
)

/**
 * [projectPath]'s [ProjectDetails]. Blocking, and a network folder can block for long: call it off
 * the UI thread, one call per project. Null when the folder can't be read, e.g. after a "no" to
 * macOS's question about the Documents folder.
 */
internal fun readProjectDetails(projectPath: String): ProjectDetails? {
  val project = Path.of(projectPath)
  if (!Files.isDirectory(project)) return ProjectDetails(isGone = true)
  if (runCatching { Files.newDirectoryStream(project).close() }.isFailure) return null
  val readIcon = { name: String -> readSmallFile(project.resolve(".idea").resolve(name)) }
  return ProjectDetails(
    name = readProjectName(project),
    branch = GitRecentProjectsBranchesService.getCurrentBranch(project),
    lightIcons = RecentProjectIconHelper.getCustomIcons(isDark = false, readIcon),
    darkIcons = RecentProjectIconHelper.getCustomIcons(isDark = true, readIcon),
  )
}

/** `RecentProjectsManagerBase.readProjectName`: `.idea/.name`, null without one. */
private fun readProjectName(project: Path): String? =
  readText(project.resolve(".idea/.name"))?.let(::projectNameIn)

/** The project's name in the text of its `.idea/.name`. */
internal fun projectNameIn(text: String): String? =
  text.lineSequence().first().trim().ifEmpty { null }

internal fun readText(file: Path): String? = readSmallFile(file)?.decodeToString()

/**
 * [file]'s bytes; null when it is missing, unreadable, larger than [LARGEST_FILE] or no regular
 * file (reading a pipe would never end). Soft on purpose: the row shows without that part.
 */
internal fun readSmallFile(file: Path): ByteArray? = runCatching {
  if (Files.isRegularFile(file) && Files.size(file) <= LARGEST_FILE) Files.readAllBytes(file)
  else null
}
  .getOrNull()

private const val LARGEST_FILE = 256 * 1024L
