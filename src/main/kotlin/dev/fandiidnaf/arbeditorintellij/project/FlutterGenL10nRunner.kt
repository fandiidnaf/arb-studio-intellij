package dev.fandiidnaf.arbeditorintellij.project

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import dev.fandiidnaf.arbeditorintellij.settings.ArbProjectSettings
import java.io.File

/**
 * Saves open `.arb` / `.dart` documents to disk, runs the configured localization
 * generation command (`flutter gen-l10n`, `fvm flutter gen-l10n`, etc.) via login shell,
 * synchronously refreshes VFS, and restarts the Dart code analyzer.
 */
object FlutterGenL10nRunner {

    const val DEFAULT_COMMAND = "flutter gen-l10n"

    fun runAsync(
        project: Project,
        packageRoot: VirtualFile?,
        commandOverride: String? = null,
        onFinished: (() -> Unit)? = null
    ) {
        if (project.isDisposed || packageRoot == null || !packageRoot.isValid) return

        // Flush edited .arb files to disk before the CLI tool reads them
        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) {
            FileDocumentManager.getInstance().saveAllDocuments()
        } else {
            app.invokeAndWait {
                if (!project.isDisposed) {
                    FileDocumentManager.getInstance().saveAllDocuments()
                }
            }
        }

        val command = resolveCommand(project, packageRoot, commandOverride)

        ProgressManager.getInstance().run(object : Task.Backgroundable(
            project,
            "Running '$command'...",
            false
        ) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                try {
                    val cmdLine = buildShellCommandLine(command, packageRoot.path)
                    val output = CapturingProcessHandler(cmdLine).runProcess(90_000)

                    // Synchronous VFS refresh so generated Dart files are immediately visible
                    VfsUtil.markDirtyAndRefresh(false, true, true, packageRoot)

                    ApplicationManager.getApplication().invokeLater {
                        if (!project.isDisposed) {
                            DaemonCodeAnalyzer.getInstance(project).restart()
                            onFinished?.invoke()
                        }
                    }

                    if (output.exitCode == 0) {
                        notify(project, "'$command' completed successfully.", NotificationType.INFORMATION)
                    } else {
                        val errDetails = (output.stderr.ifBlank { output.stdout }).trim().take(500)
                        notify(
                            project,
                            "'$command' failed (exit ${output.exitCode}): $errDetails",
                            NotificationType.ERROR
                        )
                    }
                } catch (e: Exception) {
                    notify(
                        project,
                        "Failed to run '$command': ${e.message}",
                        NotificationType.ERROR
                    )
                }
            }
        })
    }

    fun resolveCommand(
        project: Project,
        packageRoot: VirtualFile? = null,
        commandFromContext: String? = null
    ): String {
        val settingsCmd = ArbProjectSettings.getInstance(project).state.genL10nCommandOverride.trim()
        if (settingsCmd.isNotEmpty()) return settingsCmd

        val contextCmd = commandFromContext?.trim().orEmpty()
        if (contextCmd.isNotEmpty()) return contextCmd

        if (packageRoot != null) {
            val arbEditorYaml = packageRoot.findChild("arb_editor.yaml")?.takeIf { !it.isDirectory }
            if (arbEditorYaml != null) {
                val parsed = dev.fandiidnaf.arbeditorintellij.core.L10nConfigParser
                    .parseArbEditorYaml(VfsUtil.loadText(arbEditorYaml))
                val yamlCmd = parsed.genL10nCommand?.trim().orEmpty()
                if (yamlCmd.isNotEmpty()) return yamlCmd
            }
        }

        return DEFAULT_COMMAND
    }

    fun buildShellCommandLine(command: String, workDir: String): GeneralCommandLine {
        val cmdLine = if (SystemInfo.isWindows) {
            GeneralCommandLine("cmd.exe", "/c", command)
        } else {
            val shell = System.getenv("SHELL")?.takeIf { File(it).canExecute() }
                ?: listOf("/bin/zsh", "/bin/bash", "/bin/sh").firstOrNull { File(it).canExecute() }
                ?: "/bin/sh"
            GeneralCommandLine(shell, "-lc", command)
        }
        return cmdLine.withWorkDirectory(workDir)
    }

    private fun notify(project: Project, message: String, type: NotificationType) {
        ApplicationManager.getApplication().invokeLater {
            if (project.isDisposed) return@invokeLater
            val group = NotificationGroupManager.getInstance().getNotificationGroup("ARB Editor Notifications")
            group?.createNotification("ARB Editor", message, type)?.notify(project)
        }
    }
}
