package io.github.safeuq.ideate.client.session.terminal

/**
 * The question before closing tabs whose processes still run (`confirmTermination`,
 * `TerminateRemoteProcessDialog`): [titles] are the running ones'. The tabs are editor paths
 * ([terminalEditorPath] for a terminal, also for one in the Terminal window). Terminate closes
 * [onTerminate]; Cancel closes [onCancel], the tabs asked to close that had nothing running. The
 * question stays when a process ends meanwhile, as JetBrains Client's does: it gives the dialog
 * `NopProcessHandler`s, which never end.
 */
data class TerminateQuestion(
  val titles: List<String>,
  val onTerminate: List<String>,
  val onCancel: List<String>,
  /** Asked because the project or the app closes, not the tabs. */
  val closesProject: Boolean = false,
)

/**
 * `ToolWindowEditorTabSupport.filterTabsToClose`: the one question for closing [paths] together,
 * where [running] has the title of each whose process still runs; null when none does.
 */
internal fun terminateQuestion(paths: List<String>, running: Map<String, String>) =
  if (running.isEmpty()) null
  else TerminateQuestion(running.values.toList(), paths, paths - running.keys)

/**
 * `terminalEelProcesses.kt`'s `hasChildProcesses`: whether [psOutput], the output of `ps -e -o
 * ppid,pid`, has a process whose parent is [shellPid]. E.g. for 4711, the line ` 4711 4720`.
 */
internal fun hasChildProcesses(shellPid: Long, psOutput: String): Boolean =
  psOutput.trimEnd().lineSequence().drop(1).any { line ->
    line.trimStart().substringBefore(' ').toLong() == shellPid
  }
