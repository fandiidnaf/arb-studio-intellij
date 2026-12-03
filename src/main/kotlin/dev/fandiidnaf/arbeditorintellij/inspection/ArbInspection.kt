package dev.fandiidnaf.arbeditorintellij.inspection

import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonProperty
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import dev.fandiidnaf.arbeditorintellij.core.ArbCrossFileValidator
import dev.fandiidnaf.arbeditorintellij.core.ArbDiagnostic
import dev.fandiidnaf.arbeditorintellij.core.ArbDiagnosticCode
import dev.fandiidnaf.arbeditorintellij.core.ArbValidator
import dev.fandiidnaf.arbeditorintellij.core.DiagnosticSeverity
import dev.fandiidnaf.arbeditorintellij.lang.ArbFileType
import dev.fandiidnaf.arbeditorintellij.lang.ArbPsiExtractor
import dev.fandiidnaf.arbeditorintellij.project.ArbProjectService
import dev.fandiidnaf.arbeditorintellij.settings.ArbProjectSettings

/**
 * Unified ARB inspection running ICU MessageFormat validation, @metadata checks,
 * key naming checks, and cross-file template synchronization checks.
 */
class ArbInspection : LocalInspectionTool() {

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor {
        return object : PsiElementVisitor() {
            override fun visitFile(file: PsiFile) {
                if (file !is JsonFile || !ArbFileType.isArbFile(file)) return
                inspectArbFile(file, holder)
            }
        }
    }

    private fun inspectArbFile(file: JsonFile, holder: ProblemsHolder) {
        val extracted = ArbPsiExtractor.extract(file)
        val rootObj = extracted.rootObject ?: return

        val virtualFile = file.virtualFile
        val context = virtualFile?.let { ArbProjectService.getInstance(file.project).resolveContextFor(it) }
        val templateVf = context?.templateFile
        val isTemplate = virtualFile == null || templateVf == null || templateVf == virtualFile

        val settings = ArbProjectSettings.getInstance(file.project)
        val options = settings.toValidationOptions().copy(
            isTemplateFile = isTemplate,
            requireMetadataForKeys = settings.state.requireMetadataForKeys ||
                (isTemplate && context?.config?.requiredResourceAttributes == true)
        )
        val singleResult = ArbValidator.validate(extracted.document, options)

        for (diag in singleResult.diagnostics) {
            registerSingleFileDiagnostic(diag, extracted, singleResult.parsedMessages, holder)
        }

        if (virtualFile == null || !settings.state.enableCrossFileValidation) return
        if (templateVf == null || templateVf == virtualFile) return

        val templateJson = PsiManager.getInstance(file.project).findFile(templateVf) as? JsonFile ?: return
        val templateDoc = ArbPsiExtractor.extract(templateJson).document

        val anchorElement = rootObj.findProperty("@@locale")?.nameElement ?: rootObj.firstChild ?: rootObj
        val crossDiags = ArbCrossFileValidator.validateAgainstTemplate(
            template = templateDoc,
            target = extracted.document,
            templateFileName = templateVf.name,
            targetAnchorSpan = dev.fandiidnaf.arbeditorintellij.core.TextSpan(
                anchorElement.textRange.startOffset,
                anchorElement.textRange.endOffset
            )
        )

        for (diag in crossDiags) {
            if (diag.code in options.suppressedCodes) continue
            registerCrossFileDiagnostic(diag, extracted, anchorElement, templateVf.name, holder)
        }
    }

    private fun registerSingleFileDiagnostic(
        diag: ArbDiagnostic,
        extracted: ArbPsiExtractor.ExtractedArbPsi,
        parsedMessages: Map<String, dev.fandiidnaf.arbeditorintellij.core.IcuParseResult>,
        holder: ProblemsHolder
    ) {
        val highlight = diag.severity.toHighlightType()
        val key = diag.relatedKey

        val (targetElement, rangeInElement) = resolvePsiTarget(diag, extracted)
        val fixes = buildQuickFixes(diag, key, parsedMessages)

        holder.registerProblem(
            targetElement,
            diag.message,
            highlight,
            rangeInElement,
            *fixes.toTypedArray()
        )
    }

    private fun registerCrossFileDiagnostic(
        diag: ArbDiagnostic,
        extracted: ArbPsiExtractor.ExtractedArbPsi,
        anchorElement: PsiElement,
        templateFileName: String,
        holder: ProblemsHolder
    ) {
        val highlight = diag.severity.toHighlightType()
        when (diag.code) {
            ArbDiagnosticCode.MISSING_KEY_IN_LOCALE -> {
                holder.registerProblem(
                    anchorElement,
                    diag.message,
                    highlight,
                    AddAllMissingKeysFromTemplateQuickFix(templateFileName),
                    SuppressArbWarningQuickFix(diag.code)
                )
            }

            ArbDiagnosticCode.EXTRA_KEY_IN_LOCALE -> {
                val prop = diag.relatedKey?.let { extracted.messageProperties[it] }
                val target = prop?.nameElement ?: anchorElement
                holder.registerProblem(target, diag.message, highlight, SuppressArbWarningQuickFix(diag.code))
            }

            ArbDiagnosticCode.MISMATCHED_PLACEHOLDERS_IN_LOCALE -> {
                val prop = diag.relatedKey?.let { extracted.messageProperties[it] }
                val target = prop?.value ?: anchorElement
                holder.registerProblem(target, diag.message, highlight, SuppressArbWarningQuickFix(diag.code))
            }

            else -> Unit
        }
    }

    private fun resolvePsiTarget(
        diag: ArbDiagnostic,
        extracted: ArbPsiExtractor.ExtractedArbPsi
    ): Pair<PsiElement, TextRange?> {
        val key = diag.relatedKey
        val msgProp = key?.let { extracted.messageProperties[it] }
        val metaProp = key?.let { extracted.metadataProperties[it] }

        return when (diag.code) {
            ArbDiagnosticCode.INVALID_KEY_NAME,
            ArbDiagnosticCode.MISSING_METADATA_FOR_KEY -> {
                val elem = msgProp?.nameElement ?: extracted.rootObject ?: return Pair(msgProp!!, null)
                Pair(elem, null)
            }

            ArbDiagnosticCode.ORPHAN_METADATA -> {
                val elem = metaProp?.nameElement ?: extracted.rootObject!!
                Pair(elem, null)
            }

            ArbDiagnosticCode.UNUSED_PLACEHOLDER -> {
                val placeholdersObj = (metaProp?.value as? JsonObject)
                    ?.findProperty("placeholders")?.value as? JsonObject
                val pProp = diag.placeholderName?.let { placeholdersObj?.findProperty(it) }
                val elem = pProp?.nameElement ?: metaProp?.nameElement ?: extracted.rootObject!!
                Pair(elem, null)
            }

            ArbDiagnosticCode.INCOMPATIBLE_PLACEHOLDER_FORMAT,
            ArbDiagnosticCode.UNKNOWN_PLACEHOLDER_FORMAT -> {
                val placeholdersObj = (metaProp?.value as? JsonObject)
                    ?.findProperty("placeholders")?.value as? JsonObject
                val pObj = diag.placeholderName?.let { placeholdersObj?.findProperty(it)?.value as? JsonObject }
                val elem = pObj?.findProperty("format")?.value ?: pObj ?: metaProp?.nameElement ?: extracted.rootObject!!
                Pair(elem, null)
            }

            ArbDiagnosticCode.UNSUPPORTED_OPTIONAL_PARAMETER -> {
                val placeholdersObj = (metaProp?.value as? JsonObject)
                    ?.findProperty("placeholders")?.value as? JsonObject
                val pObj = diag.placeholderName?.let { placeholdersObj?.findProperty(it)?.value as? JsonObject }
                val optObj = pObj?.findProperty("optionalParameters")?.value as? JsonObject
                val optProp = diag.secondaryValue?.let { optObj?.findProperty(it) }
                val elem = optProp?.nameElement ?: optObj ?: metaProp?.nameElement ?: extracted.rootObject!!
                Pair(elem, null)
            }

            else -> {
                // ICU diagnostics and UNDEFINED_PLACEHOLDER live inside the message string literal
                val literal = msgProp?.value as? JsonStringLiteral
                val entry = key?.let { extracted.document.messages[it] }
                if (literal != null && entry != null) {
                    val relativeStart = (diag.span.start - entry.valueSpan.start).coerceAtLeast(0)
                    val relativeEnd = (diag.span.end - entry.valueSpan.start).coerceAtLeast(relativeStart)
                    val docRange = ArbPsiExtractor.mapUnescapedSpanToFileRange(
                        literal,
                        dev.fandiidnaf.arbeditorintellij.core.TextSpan(relativeStart, relativeEnd)
                    )
                    val litStart = literal.textRange.startOffset
                    val localRange = TextRange(
                        (docRange.startOffset - litStart).coerceIn(0, literal.textLength),
                        (docRange.endOffset - litStart).coerceIn(0, literal.textLength)
                    )
                    Pair(literal, if (localRange.isEmpty) null else localRange)
                } else {
                    Pair(msgProp ?: extracted.rootObject!!, null)
                }
            }
        }
    }

    private fun buildQuickFixes(
        diag: ArbDiagnostic,
        key: String?,
        parsedMessages: Map<String, dev.fandiidnaf.arbeditorintellij.core.IcuParseResult>
    ): List<LocalQuickFix> {
        val fixes = mutableListOf<LocalQuickFix>()
        when (diag.code) {
            ArbDiagnosticCode.MISSING_METADATA_FOR_KEY -> {
                if (key != null) {
                    val placeholders = parsedMessages[key]?.placeholders?.toList().orEmpty()
                    fixes += AddMetadataEntryQuickFix(key, placeholders)
                }
            }

            ArbDiagnosticCode.UNDEFINED_PLACEHOLDER -> {
                if (key != null && diag.placeholderName != null) {
                    fixes += AddPlaceholderMetadataQuickFix(key, diag.placeholderName)
                }
            }

            ArbDiagnosticCode.ORPHAN_METADATA -> {
                if (key != null) {
                    fixes += RemoveOrphanMetadataQuickFix(key)
                    fixes += CreateMissingMessageFromMetadataQuickFix(key)
                }
            }

            ArbDiagnosticCode.INCOMPATIBLE_PLACEHOLDER_FORMAT -> {
                if (key != null && diag.placeholderName != null) {
                    fixes += RemovePlaceholderFormatQuickFix(key, diag.placeholderName)
                    diag.secondaryValue?.let { targetType ->
                        fixes += ChangePlaceholderTypeQuickFix(key, diag.placeholderName, targetType)
                    }
                }
            }

            ArbDiagnosticCode.UNKNOWN_PLACEHOLDER_FORMAT -> {
                if (key != null && diag.placeholderName != null) {
                    fixes += RemovePlaceholderFormatQuickFix(key, diag.placeholderName)
                }
            }

            ArbDiagnosticCode.UNSUPPORTED_OPTIONAL_PARAMETER -> {
                if (key != null && diag.placeholderName != null && diag.secondaryValue != null) {
                    fixes += RemoveOptionalParameterQuickFix(key, diag.placeholderName, diag.secondaryValue)
                }
            }

            else -> Unit
        }
        if (diag.severity != DiagnosticSeverity.ERROR) {
            fixes += SuppressArbWarningQuickFix(diag.code)
        }
        return fixes
    }

    private fun DiagnosticSeverity.toHighlightType(): ProblemHighlightType = when (this) {
        DiagnosticSeverity.ERROR -> ProblemHighlightType.GENERIC_ERROR
        DiagnosticSeverity.WARNING -> ProblemHighlightType.WARNING
        DiagnosticSeverity.INFO -> ProblemHighlightType.INFORMATION
    }
}
