package dev.fandiidnaf.arbeditorintellij.project

import com.intellij.json.psi.JsonFile
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import dev.fandiidnaf.arbeditorintellij.core.ArbEditorConfig
import dev.fandiidnaf.arbeditorintellij.core.ConfigSource
import dev.fandiidnaf.arbeditorintellij.core.DartImportHelper
import dev.fandiidnaf.arbeditorintellij.core.DartStringConverter
import dev.fandiidnaf.arbeditorintellij.core.L10nConfig
import dev.fandiidnaf.arbeditorintellij.core.L10nConfigParser
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType
import dev.fandiidnaf.arbeditorintellij.lang.ArbPsiExtractor
import dev.fandiidnaf.arbeditorintellij.settings.ArbProjectSettings

@Service(Service.Level.PROJECT)
class ArbProjectService(private val project: Project) {

    data class ResolvedArbContext(
        val config: L10nConfig,
        val arbDirectory: VirtualFile?,
        val templateFile: VirtualFile?,
        val l10nYamlFile: VirtualFile? = null,
        val templateLocale: String? = null,
        val packageRoot: VirtualFile? = null,
        val pubspecName: String? = null,
        val arbEditorConfig: ArbEditorConfig = ArbEditorConfig(),
        val arbEditorYamlFile: VirtualFile? = null,
        val effectiveCallTemplate: String = DartStringConverter.defaultCallTemplate(L10nConfig()),
        val resolvedImportUri: String = "",
        val effectiveGenL10nCommand: String = "flutter gen-l10n"
    )

    fun resolveContextFor(arbFile: VirtualFile): ResolvedArbContext {
        val settings = ArbProjectSettings.getInstance(project).state
        val l10nRoot = findAncestorWithFile(arbFile, "l10n.yaml")
        val packageRoot = l10nRoot ?: findAncestorWithFile(arbFile, "pubspec.yaml")
            ?: project.basePath?.let { LocalFileSystem.getInstance().findFileByPath(it) }
        val l10nYamlFile = packageRoot?.findChild("l10n.yaml")?.takeIf { !it.isDirectory }
        val pubspecFile = packageRoot?.findChild("pubspec.yaml")?.takeIf { !it.isDirectory }
        val pubspecName = pubspecFile?.let { L10nConfigParser.parsePubspecName(VfsUtil.loadText(it)) }
        val baseConfig = detectConfig(packageRoot, arbFile)

        val arbEditorYamlFile = packageRoot?.findChild("arb_editor.yaml")?.takeIf { !it.isDirectory }
        val fileEditorCfg = arbEditorYamlFile?.let {
            L10nConfigParser.parseArbEditorYaml(VfsUtil.loadText(it))
        } ?: ArbEditorConfig()

        val effectiveArbDirPath = settings.arbDirOverride.trim()
            .replace('\\', '/')
            .removePrefix("./")
            .trimEnd('/')
            .ifEmpty { baseConfig.arbDir }
        val arbDir = resolveDirectory(packageRoot, effectiveArbDirPath) ?: arbFile.parent

        val templateNameOverride = settings.templateFileOverride.trim()
            .replace('\\', '/')
            .substringAfterLast('/')
        val effectiveTemplateName = templateNameOverride.ifEmpty { baseConfig.templateArbFile }
        val allowFallback = settings.templateFileOverride.isBlank() && baseConfig.source == ConfigSource.FALLBACK_DISCOVERY
        val templateFile = findTemplateFile(arbDir, effectiveTemplateName, allowFallback)
        val templateLocale = templateFile?.let { readLocale(it) }

        val effectiveConfig = baseConfig.copy(
            arbDir = effectiveArbDirPath,
            templateArbFile = templateFile?.name ?: effectiveTemplateName,
            source = if (settings.arbDirOverride.isNotBlank() || templateNameOverride.isNotBlank()) {
                ConfigSource.MANUAL_SETTINGS
            } else {
                baseConfig.source
            }
        )

        val mergedEditorCfg = fileEditorCfg.copy(
            callTemplate = settings.callTemplateOverride.trim().ifEmpty { fileEditorCfg.callTemplate },
            importUri = settings.importUriOverride.trim().ifEmpty { fileEditorCfg.importUri },
            autoRunGenL10n = settings.autoRunGenL10n && fileEditorCfg.autoRunGenL10n,
            genL10nCommand = settings.genL10nCommandOverride.trim().ifEmpty { fileEditorCfg.genL10nCommand },
            addStubEntries = settings.addStubEntries || fileEditorCfg.addStubEntries
        )

        val effectiveCallTemplate = mergedEditorCfg.callTemplate
            ?: DartStringConverter.defaultCallTemplate(effectiveConfig)
        val effectiveGenCommand = mergedEditorCfg.genL10nCommand ?: "flutter gen-l10n"

        val generatedFileOnDisk = checkGeneratedFileExists(packageRoot, effectiveConfig)
        val resolvedImportUri = DartImportHelper.resolveImportUri(
            config = effectiveConfig,
            pubspecName = pubspecName,
            customImportUri = mergedEditorCfg.importUri,
            generatedFileExistsOnDisk = generatedFileOnDisk
        )

        return ResolvedArbContext(
            config = effectiveConfig,
            arbDirectory = arbDir,
            templateFile = templateFile,
            l10nYamlFile = l10nYamlFile,
            templateLocale = templateLocale,
            packageRoot = packageRoot,
            pubspecName = pubspecName,
            arbEditorConfig = mergedEditorCfg,
            arbEditorYamlFile = arbEditorYamlFile,
            effectiveCallTemplate = effectiveCallTemplate,
            resolvedImportUri = resolvedImportUri,
            effectiveGenL10nCommand = effectiveGenCommand
        )
    }

    private fun checkGeneratedFileExists(packageRoot: VirtualFile?, config: L10nConfig): Boolean {
        if (packageRoot == null) return false
        val targetDirPath = (config.outputDir ?: config.arbDir).trim('/').ifEmpty { return false }
        val targetDir = packageRoot.findFileByRelativePath(targetDirPath) ?: return false
        return targetDir.findChild(config.outputLocalizationFile)?.let { !it.isDirectory } == true
    }

    private fun detectConfig(packageRoot: VirtualFile?, arbFile: VirtualFile): L10nConfig {
        if (packageRoot != null) {
            val l10nYaml = packageRoot.findChild("l10n.yaml")
            if (l10nYaml != null && !l10nYaml.isDirectory) {
                val text = VfsUtil.loadText(l10nYaml)
                return L10nConfigParser.parseL10nYaml(text)
            }

            val pubspec = packageRoot.findChild("pubspec.yaml")
            if (pubspec != null && !pubspec.isDirectory) {
                val parsed = L10nConfigParser.parseFlutterIntlFromPubspec(VfsUtil.loadText(pubspec))
                if (parsed != null) return parsed
            }
        }

        val parentName = arbFile.parent?.name ?: "l10n"
        return L10nConfig(
            arbDir = parentName,
            templateArbFile = "app_en.arb",
            source = ConfigSource.FALLBACK_DISCOVERY
        )
    }

    private fun findAncestorWithFile(startFile: VirtualFile, fileName: String): VirtualFile? {
        var dir: VirtualFile? = if (startFile.isDirectory) startFile else startFile.parent
        val basePath = project.basePath
        while (dir != null) {
            if (dir.findChild(fileName)?.let { !it.isDirectory } == true) {
                return dir
            }
            if (basePath != null && dir.path == basePath) break
            dir = dir.parent
        }
        return null
    }

    private fun readLocale(vf: VirtualFile): String? {
        val jsonFile = PsiManager.getInstance(project).findFile(vf) as? JsonFile ?: return null
        return ArbPsiExtractor.extract(jsonFile).document.locale
    }

    private fun resolveDirectory(root: VirtualFile?, relativeOrAbsolute: String): VirtualFile? {
        if (relativeOrAbsolute.isBlank()) return null
        val normalized = relativeOrAbsolute.replace('\\', '/')
        val fromRoot = root?.findFileByRelativePath(normalized)
        if (fromRoot != null && fromRoot.isDirectory) return fromRoot
        return LocalFileSystem.getInstance().findFileByPath(normalized)?.takeIf { it.isDirectory }
    }

    private fun findTemplateFile(arbDir: VirtualFile?, preferredName: String, allowFallback: Boolean): VirtualFile? {
        if (arbDir == null || !arbDir.isDirectory) return null
        arbDir.findChild(preferredName)?.takeIf { !it.isDirectory }?.let { return it }
        if (!allowFallback) return null

        val arbFiles = arbDir.children
            .filter { !it.isDirectory && ArbFileType.isArbFile(it) }
            .sortedBy { it.name }

        arbFiles.firstOrNull { it.name == "intl_en.arb" }?.let { return it }
        arbFiles.firstOrNull { it.name.endsWith("_en.arb", ignoreCase = true) }?.let { return it }

        // Fallback: inspect @@locale == "en"
        val psiManager = PsiManager.getInstance(project)
        for (vf in arbFiles) {
            val jsonFile = psiManager.findFile(vf) as? JsonFile ?: continue
            val extracted = ArbPsiExtractor.extract(jsonFile)
            if (extracted.document.locale?.startsWith("en", ignoreCase = true) == true) {
                return vf
            }
        }
        return null
    }

    fun listArbFiles(context: ResolvedArbContext, fallbackFile: VirtualFile): List<VirtualFile> {
        val dir = context.arbDirectory ?: fallbackFile.parent ?: return listOf(fallbackFile)
        val files = dir.children
            .filter { !it.isDirectory && ArbFileType.isArbFile(it) }
            .sortedBy { it.name }
        if (files.isEmpty()) return listOf(fallbackFile)
        val template = context.templateFile ?: return files
        return listOf(template) + files.filter { it != template }
    }

    companion object {
        fun getInstance(project: Project): ArbProjectService = project.service()
    }
}
