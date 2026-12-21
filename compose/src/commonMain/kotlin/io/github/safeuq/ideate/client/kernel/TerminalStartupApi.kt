package io.github.safeuq.ideate.client.kernel

import fleet.rpc.RemoteApiDescriptor

/**
 * IntelliJ's `TerminalProjectOptionsRemoteApi`
 * (plugins/terminal/src/.../settings/impl/TerminalProjectOptionsRemoteApi.kt):
 * `getProjectOptions(projectId)` answers the terminal options saved on the backend as
 * `TerminalProjectOptionsDto`, e.g. `{startingDirectory: null, shellPath: "/bin/zsh", envData:
 * {envs: {JAVA_HOME: "/opt/jdk"}, isPassParentEnvs: true}}` (null fields: not set; `envData` null:
 * no envs and pass the parent's). JetBrains Client reads it once, in
 * `TerminalProjectOptionsMigration`; Ideate has no terminal settings of its own, so it reads it at
 * each shell start (docs/plans/ijent.md, step 5).
 */
internal val TerminalProjectOptionsApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "org.jetbrains.plugins.terminal.settings.impl.TerminalProjectOptionsRemoteApi",
    mapOf(signature("getProjectOptions", debuggerJson, "projectId" to debuggerJson)),
  )

/**
 * IntelliJ's `TerminalExecOptionsCustomizationRemoteApi`
 * (plugins/terminal/src/.../startup/TerminalExecOptionsCustomizationRemoteApi.kt):
 * `customizeExecOptions(TerminalExecOptionsCustomizationRequest)` runs the backend's
 * `LocalTerminalCustomizer`s and `ShellExecOptionsCustomizer`s on the shell command and env and
 * answers `{shellCommand, envVariables}`. The backend adds e.g. `SSH_AUTH_SOCK` here (seen in
 * JetBrains Client's start, 2026-12-21).
 */
internal val TerminalExecOptionsCustomizationApiDescriptor: RemoteApiDescriptor<DebuggerJsonApi> =
  DebuggerApiDescriptor(
    "org.jetbrains.plugins.terminal.startup.TerminalExecOptionsCustomizationRemoteApi",
    mapOf(signature("customizeExecOptions", debuggerJson, "request" to debuggerJson)),
  )
