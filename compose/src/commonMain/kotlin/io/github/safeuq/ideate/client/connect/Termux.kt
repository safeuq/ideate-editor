package io.github.safeuq.ideate.client.connect

import java.util.Base64

/**
 * Runs `intellij-backend` in Termux on this phone (docs/connections.md in
 * safeuq/intellij-backend-android, "Termux setup"). The Android app implements it with Termux's
 * RUN_COMMAND service; the desktop has none.
 */
interface Termux {
  data class Result(val exitCode: Int, val stdout: String, val stderr: String)

  /**
   * A folder in Termux's file system; [isProject] when it holds an `.idea` folder. [hasFolders] and
   * [hasHiddenFolders]: whether it holds sub-folders whose names don't or do start with `.`; both
   * true when the shell can't read it, so the chooser keeps its arrow.
   */
  data class Folder(
    val name: String,
    val isProject: Boolean,
    val hasFolders: Boolean,
    val hasHiddenFolders: Boolean,
  )

  val isInstalled: Boolean
  val hasPermission: Boolean

  /**
   * Asks the user for the RUN_COMMAND permission; the app calls [ConnectController.refresh] with
   * the answer.
   */
  fun requestPermission()

  /**
   * Runs `intellij-backend <arguments>`; [onResult] gets its exit code and output on the main
   * thread.
   */
  fun run(arguments: List<String>, onResult: (kotlin.Result<Result>) -> Unit)

  /** The folders directly inside [path], sorted like IntelliJ's file chooser (ignoring case). */
  fun listFolders(path: String, onResult: (kotlin.Result<List<Folder>>) -> Unit)

  /**
   * The name, branch and own icons of the projects at [paths], by path; a project with none of them
   * is left out.
   */
  fun readDetails(
    paths: List<String>,
    onResult: (kotlin.Result<Map<String, ProjectDetails>>) -> Unit,
  )

  companion object {
    /**
     * Termux's home folder; RUN_COMMAND passes arguments without a shell, so `~` isn't expanded.
     */
    const val HOME = "/data/data/com.termux/files/home"

    /** `intellij-backend link` / `status`: exit code when no backend is running. */
    const val EXIT_NOT_RUNNING = 3

    /** `intellij-backend start`: another IntelliJ is using the same settings. */
    const val EXIT_SETTINGS_IN_USE = 4

    /**
     * Whether the installed `intellij-backend` can start a backend without a project, from what
     * `intellij-backend help` printed: `start [<project>] …` if it can, `start <project> …` from
     * one before 10 December 2026. The script has no version command, and an older one takes a
     * plain `start` for a mistake.
     */
    fun startsWithoutProject(help: Result): Boolean =
      "start [<project>]" in help.stdout + help.stderr

    /**
     * Shell script for [listFolders]: prints `<kind>/<visible><hidden>/<name>/` per sub-folder of
     * `$1`, e.g. `project/11/xtool/` or `folder/00/empty/`. `<kind>` is `project` (has `.idea`) or
     * `folder`; `<visible>` and `<hidden>` are 1 when the sub-folder itself holds folders whose
     * names don't or do start with `.`. Each line ends with one more `/`: names can hold a line
     * break but no `/`, so only that one ends a folder.
     */
    const val LIST_FOLDERS =
      """cd "${'$'}1" || exit 1
for entry in * .[!.]* ..?*; do
  [ -d "${'$'}entry" ] || continue
  kind=folder
  [ -d "${'$'}entry/.idea" ] && kind=project
  if [ -r "${'$'}entry" ] && [ -x "${'$'}entry" ]; then
    visible=0
    hidden=0
    for sub in "${'$'}entry"/*; do [ -d "${'$'}sub" ] && visible=1 && break; done
    for sub in "${'$'}entry"/.[!.]* "${'$'}entry"/..?*; do [ -d "${'$'}sub" ] && hidden=1 && break; done
  else
    visible=1
    hidden=1
  fi
  printf '%s/%s/\n' "${'$'}kind/${'$'}visible${'$'}hidden" "${'$'}entry"
done"""

    /** Parses [LIST_FOLDERS]' output, sorted like IntelliJ's file chooser (ignoring case). */
    fun parseFolders(output: String): List<Folder> {
      require(output.isEmpty() || output.endsWith("/\n")) { "The folder list is cut off" }
      return output
        .split("/\n")
        .filter { it.isNotEmpty() }
        .map { line ->
          val parts = line.split('/', limit = 3)
          require(parts.size == 3 && parts[1].length == 2) { "Unexpected folder line: $line" }
          val (kind, flags, name) = parts
          Folder(
            name,
            isProject = kind == "project",
            hasFolders = flags[0] == '1',
            hasHiddenFolders = flags[1] == '1',
          )
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /**
     * Shell script for [readDetails], read-only. It prints `start`, then per project (`$1` is
     * project 0) the first line of its `.idea/.name` and of its git `HEAD` and its icon files in
     * Base64, then `end`:
     * ```
     * start
     * 0/name/Payments
     * 0/head/ref: refs/heads/feature/payouts
     * 0/icon.svg/PHN2ZyB4bWxucz0i…
     * end
     * ```
     *
     * An icon of more than 15 KB (20,480 characters) is left out, and so is one that would take all
     * of them over 61,440 characters: that leaves 40,000 of Termux's 102,400 for the other lines.
     *
     * The project's number stands for its path, which may hold any character. Which `HEAD` it is
     * follows [GitRecentProjectsBranchesService].
     */
    const val READ_DETAILS =
      """exec 2>/dev/null
echo start
index=0
left=61440
for project in "${'$'}@"; do
  if [ -f "${'$'}project/.idea/.name" ]; then
    printf '%s/name/%s\n' "${'$'}index" "${'$'}(head -c 512 "${'$'}project/.idea/.name" | head -n 1)"
  fi
  folder=${'$'}{project%/}
  while :; do
    git="${'$'}folder/.git"
    if [ -f "${'$'}git" ]; then
      line=${'$'}(head -c 512 "${'$'}git" | head -n 1)
      case ${'$'}line in gitdir:*) git=${'$'}{line#gitdir:} ;; esac
      git=${'$'}{git# }
      case ${'$'}git in /*) ;; *) git="${'$'}folder/${'$'}git" ;; esac
    fi
    if [ -f "${'$'}git/HEAD" ]; then
      printf '%s/head/%s\n' "${'$'}index" "${'$'}(head -c 512 "${'$'}git/HEAD" | head -n 1)"
      break
    fi
    case ${'$'}folder in */*) folder=${'$'}{folder%/*} ;; *) break ;; esac
  done
  for icon in icon_dark.svg icon_dark.png icon.svg icon.png; do
    [ -f "${'$'}project/.idea/${'$'}icon" ] || continue
    data=${'$'}(head -c 15361 "${'$'}project/.idea/${'$'}icon" | base64 | tr -d '\n')
    [ ${'$'}{#data} -le 20480 ] && [ ${'$'}{#data} -le ${'$'}left ] || continue
    left=${'$'}((left - ${'$'}{#data}))
    printf '%s/%s/%s\n' "${'$'}index" "${'$'}icon" "${'$'}data"
  done
  index=${'$'}((index + 1))
done
echo end"""

    /**
     * Parses [READ_DETAILS]' output for [paths]. Termux sends the last 102,400 characters of an
     * output and doesn't say when it cut the start off, so output without both `start` and `end`
     * counts as none.
     */
    fun parseDetails(paths: List<String>, output: String): Map<String, ProjectDetails> {
      val lines = output.removeSuffix("\n").split('\n')
      if (lines.size < 2 || lines.first() != "start" || lines.last() != "end") return emptyMap()
      return lines
        .subList(1, lines.size - 1)
        .map { it.split('/', limit = 3) }
        .groupBy({ (index) -> paths[index.toInt()] }, { (_, kind, text) -> kind to text })
        .mapValues { (_, values) ->
          val texts = values.toMap()
          val readIcon = { name: String -> texts[name]?.let(Base64.getDecoder()::decode) }
          ProjectDetails(
            name = texts["name"]?.let(::projectNameIn),
            branch = texts["head"]?.let(GitRecentProjectsBranchesService::branchIn),
            lightIcons = RecentProjectIconHelper.getCustomIcons(isDark = false, readIcon),
            darkIcons = RecentProjectIconHelper.getCustomIcons(isDark = true, readIcon),
          )
        }
    }
  }
}

/** One stored string: a shared preference on Android, a file on the desktop. */
interface StoredText {
  fun read(): String?

  fun write(text: String)
}
