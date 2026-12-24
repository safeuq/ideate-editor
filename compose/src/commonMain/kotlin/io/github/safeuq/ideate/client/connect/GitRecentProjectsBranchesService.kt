package io.github.safeuq.ideate.client.connect

import java.nio.file.Files
import java.nio.file.Path

/**
 * IntelliJ's `GitRecentProjectsBranchesService` (git4idea): the branch in a recent project's row,
 * read from `.git/HEAD` without starting git. Blocking.
 */
internal object GitRecentProjectsBranchesService {
  /**
   * `getBranch`: `ref: refs/heads/feature/x` in `HEAD` is `feature/x`, a commit hash is null.
   *
   * shortcut: no branch for a repository in git's reftable format, whose HEAD is the stub `ref:
   * refs/heads/.invalid`; port `GitReftableReader` when somebody uses one.
   */
  fun getCurrentBranch(project: Path): String? {
    val gitDir =
      generateSequence(project) { it.parent }.firstNotNullOfOrNull(::findGitDir) ?: return null
    return readText(gitDir.resolve("HEAD"))?.let(::branchIn)
  }

  /** The branch in the text of a `HEAD` file. */
  fun branchIn(head: String): String? {
    val target = head.trim().takeIf { it.startsWith("ref:") } ?: return null
    val reference = target.removePrefix("ref:").trim()
    val prefix =
      listOf("refs/heads/", "refs/remotes/", "refs/tags/").firstOrNull(reference::startsWith)
    return reference.removePrefix(prefix.orEmpty()).takeIf { it.isNotEmpty() && it != ".invalid" }
  }

  /**
   * `GitUtil.findGitDir`: [folder]'s `.git`, or in a worktree the folder its `.git` file names,
   * e.g. `gitdir: /work/xtool/.git/worktrees/fix`.
   */
  private fun findGitDir(folder: Path): Path? {
    val git = folder.resolve(".git")
    val gitDir =
      if (Files.isDirectory(git)) git
      else
        readText(git)
          ?.trim()
          ?.takeIf { it.startsWith("gitdir:") }
          ?.let { runCatching { folder.resolve(it.removePrefix("gitdir:").trim()) }.getOrNull() }
          ?: return null
    return gitDir.takeIf { Files.isRegularFile(it.resolve("HEAD")) }
  }
}
