package dev.fandiidnaf.arbeditorintellij.core

sealed interface IcuAstNode {
    val span: TextSpan
}

data class IcuLiteralNode(
    val text: String,
    override val span: TextSpan
) : IcuAstNode

data class IcuPoundNode(
    override val span: TextSpan
) : IcuAstNode

data class IcuPlaceholderNode(
    val name: String,
    val argType: String? = null,
    val style: String? = null,
    override val span: TextSpan,
    val nameSpan: TextSpan,
    val typeSpan: TextSpan? = null
) : IcuAstNode

enum class IcuBranchKind {
    PLURAL,
    SELECT_ORDINAL,
    SELECT
}

data class IcuBranch(
    val selector: String,
    val selectorSpan: TextSpan,
    val nodes: List<IcuAstNode>,
    val bodySpan: TextSpan
)

data class IcuBranchingNode(
    val name: String,
    val kind: IcuBranchKind,
    val offset: Int?,
    val branches: List<IcuBranch>,
    override val span: TextSpan,
    val nameSpan: TextSpan,
    val kindSpan: TextSpan
) : IcuAstNode

data class IcuParseResult(
    val nodes: List<IcuAstNode>,
    val diagnostics: List<ArbDiagnostic>,
    val placeholders: Set<String>
)

/**
 * Lightweight recursive-descent parser for ICU MessageFormat strings embedded inside ARB values.
 * Produces an AST with exact 0-based character offsets for IDE highlighting and quick fixes.
 */
class IcuMessageParser(private val input: String) {
    private var pos = 0
    private val diagnostics = mutableListOf<ArbDiagnostic>()
    private val collectedPlaceholders = linkedSetOf<String>()

    fun parse(): IcuParseResult {
        val nodes = parseMessage(inBranch = false, allowPound = false)
        return IcuParseResult(
            nodes = nodes,
            diagnostics = diagnostics.toList(),
            placeholders = collectedPlaceholders.toSet()
        )
    }

    private fun parseMessage(inBranch: Boolean, allowPound: Boolean): List<IcuAstNode> {
        val nodes = mutableListOf<IcuAstNode>()
        val literalBuf = StringBuilder()
        var literalStart = pos

        fun flushLiteral() {
            if (literalBuf.isNotEmpty()) {
                nodes += IcuLiteralNode(literalBuf.toString(), TextSpan(literalStart, pos))
                literalBuf.clear()
            }
        }

        while (pos < input.length) {
            val ch = input[pos]
            when {
                ch == '\'' -> {
                    if (pos + 1 < input.length && input[pos + 1] == '\'') {
                        // Escaped apostrophe ''
                        if (literalBuf.isEmpty()) literalStart = pos
                        literalBuf.append('\'')
                        pos += 2
                    } else if (startsQuotedSection(allowPound)) {
                        if (literalBuf.isEmpty()) literalStart = pos
                        val quoteStart = pos
                        pos++ // consume opening '
                        var closed = false
                        while (pos < input.length) {
                            val qCh = input[pos]
                            if (qCh == '\'') {
                                if (pos + 1 < input.length && input[pos + 1] == '\'') {
                                    literalBuf.append('\'')
                                    pos += 2
                                } else {
                                    pos++ // consume closing '
                                    closed = true
                                    break
                                }
                            } else {
                                literalBuf.append(qCh)
                                pos++
                            }
                        }
                        if (!closed) {
                            diagnostics += ArbDiagnostic(
                                code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                                severity = DiagnosticSeverity.ERROR,
                                message = "Unclosed quoted literal in ICU message",
                                span = TextSpan(quoteStart, pos)
                            )
                        }
                    } else {
                        // Standalone apostrophe (e.g. "Don't")
                        if (literalBuf.isEmpty()) literalStart = pos
                        literalBuf.append(ch)
                        pos++
                    }
                }

                ch == '{' -> {
                    flushLiteral()
                    nodes += parseArgument()
                    literalStart = pos
                }

                ch == '}' -> {
                    if (inBranch) {
                        flushLiteral()
                        return nodes
                    }
                    flushLiteral()
                    diagnostics += ArbDiagnostic(
                        code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                        severity = DiagnosticSeverity.ERROR,
                        message = "Unmatched closing brace '}'",
                        span = TextSpan(pos, pos + 1)
                    )
                    pos++
                    literalStart = pos
                }

                ch == '#' && allowPound -> {
                    flushLiteral()
                    nodes += IcuPoundNode(TextSpan(pos, pos + 1))
                    pos++
                    literalStart = pos
                }

                else -> {
                    if (literalBuf.isEmpty()) literalStart = pos
                    literalBuf.append(ch)
                    pos++
                }
            }
        }

        flushLiteral()
        return nodes
    }

    private fun startsQuotedSection(allowPound: Boolean): Boolean {
        if (pos + 1 >= input.length) return false
        val next = input[pos + 1]
        return next == '{' || next == '}' || (allowPound && next == '#')
    }

    private fun parseArgument(): IcuAstNode {
        val argStart = pos
        pos++ // consume '{'
        skipWhitespace()

        if (pos >= input.length || input[pos] == '}') {
            val end = if (pos < input.length) pos + 1 else pos
            if (pos < input.length && input[pos] == '}') pos++
            diagnostics += ArbDiagnostic(
                code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                severity = DiagnosticSeverity.ERROR,
                message = "Empty ICU placeholder '{}'",
                span = TextSpan(argStart, end)
            )
            return IcuPlaceholderNode(
                name = "",
                span = TextSpan(argStart, end),
                nameSpan = TextSpan(argStart, end)
            )
        }

        val nameStart = pos
        while (pos < input.length && input[pos] !in charArrayOf(',', '}', ' ', '\t', '\n', '\r')) {
            pos++
        }
        val nameEnd = pos
        val name = input.substring(nameStart, nameEnd)
        val nameSpan = TextSpan(nameStart, nameEnd)

        if (name.isEmpty() || !IDENTIFIER_REGEX.matches(name)) {
            diagnostics += ArbDiagnostic(
                code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                severity = DiagnosticSeverity.ERROR,
                message = "Invalid ICU placeholder identifier '$name'",
                span = nameSpan
            )
        } else {
            collectedPlaceholders += name
        }

        skipWhitespace()
        if (pos >= input.length) {
            diagnostics += unclosedArgError(argStart, pos)
            return IcuPlaceholderNode(name = name, span = TextSpan(argStart, pos), nameSpan = nameSpan)
        }

        if (input[pos] == '}') {
            pos++ // consume '}'
            return IcuPlaceholderNode(
                name = name,
                span = TextSpan(argStart, pos),
                nameSpan = nameSpan
            )
        }

        if (input[pos] != ',') {
            val badStart = pos
            recoverToClosingBrace()
            diagnostics += ArbDiagnostic(
                code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                severity = DiagnosticSeverity.ERROR,
                message = "Expected ',' or '}' after placeholder '$name'",
                span = TextSpan(badStart, pos)
            )
            return IcuPlaceholderNode(name = name, span = TextSpan(argStart, pos), nameSpan = nameSpan)
        }

        pos++ // consume ','
        skipWhitespace()

        val typeStart = pos
        while (pos < input.length && input[pos] !in charArrayOf(',', '}', ' ', '\t', '\n', '\r')) {
            pos++
        }
        val typeEnd = pos
        val argType = input.substring(typeStart, typeEnd)
        val typeSpan = TextSpan(typeStart, typeEnd)

        if (argType.isEmpty()) {
            recoverToClosingBrace()
            diagnostics += ArbDiagnostic(
                code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                severity = DiagnosticSeverity.ERROR,
                message = "Missing argument type after ',' for '$name'",
                span = TextSpan(argStart, pos)
            )
            return IcuPlaceholderNode(name = name, span = TextSpan(argStart, pos), nameSpan = nameSpan)
        }

        skipWhitespace()

        return when (argType) {
            "plural", "selectordinal", "select" -> {
                val kind = when (argType) {
                    "plural" -> IcuBranchKind.PLURAL
                    "selectordinal" -> IcuBranchKind.SELECT_ORDINAL
                    else -> IcuBranchKind.SELECT
                }
                parseBranchingBody(argStart, name, nameSpan, kind, typeSpan)
            }

            in SIMPLE_FORMAT_TYPES -> {
                var style: String? = null
                if (pos < input.length && input[pos] == ',') {
                    pos++ // consume ','
                    val styleStart = pos
                    while (pos < input.length && input[pos] != '}') {
                        pos++
                    }
                    style = input.substring(styleStart, pos).trim().ifEmpty { null }
                }
                if (pos < input.length && input[pos] == '}') {
                    pos++
                } else {
                    diagnostics += unclosedArgError(argStart, pos)
                }
                IcuPlaceholderNode(
                    name = name,
                    argType = argType,
                    style = style,
                    span = TextSpan(argStart, pos),
                    nameSpan = nameSpan,
                    typeSpan = typeSpan
                )
            }

            else -> {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.ICU_UNKNOWN_FORMAT_TYPE,
                    severity = DiagnosticSeverity.ERROR,
                    message = "Unknown ICU argument type '$argType'",
                    span = typeSpan
                )
                recoverToClosingBrace()
                IcuPlaceholderNode(
                    name = name,
                    argType = argType,
                    span = TextSpan(argStart, pos),
                    nameSpan = nameSpan,
                    typeSpan = typeSpan
                )
            }
        }
    }

    private fun parseBranchingBody(
        argStart: Int,
        name: String,
        nameSpan: TextSpan,
        kind: IcuBranchKind,
        kindSpan: TextSpan
    ): IcuBranchingNode {
        if (pos >= input.length || input[pos] != ',') {
            diagnostics += ArbDiagnostic(
                code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                severity = DiagnosticSeverity.ERROR,
                message = "Expected ',' and branches after '${kind.wireName}'",
                span = TextSpan(argStart, pos)
            )
            recoverToClosingBrace()
            return IcuBranchingNode(
                name = name,
                kind = kind,
                offset = null,
                branches = emptyList(),
                span = TextSpan(argStart, pos),
                nameSpan = nameSpan,
                kindSpan = kindSpan
            )
        }

        pos++ // consume ','
        skipWhitespace()

        var offset: Int? = null
        if ((kind == IcuBranchKind.PLURAL || kind == IcuBranchKind.SELECT_ORDINAL) &&
            input.startsWith("offset:", pos)
        ) {
            val offsetStart = pos
            pos += "offset:".length
            val numStart = pos
            while (pos < input.length && input[pos].isDigit()) {
                pos++
            }
            val rawOffset = input.substring(numStart, pos)
            val parsedOffset = rawOffset.toIntOrNull()
            if (parsedOffset == null) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                    severity = DiagnosticSeverity.ERROR,
                    message = "Invalid plural offset value",
                    span = TextSpan(offsetStart, pos)
                )
            } else {
                offset = parsedOffset
            }
            skipWhitespace()
        }

        val branches = mutableListOf<IcuBranch>()
        val allowPound = kind == IcuBranchKind.PLURAL || kind == IcuBranchKind.SELECT_ORDINAL

        while (pos < input.length && input[pos] != '}') {
            val selStart = pos
            while (pos < input.length && input[pos] !in charArrayOf('{', '}', ' ', '\t', '\n', '\r')) {
                pos++
            }
            val selEnd = pos
            val selector = input.substring(selStart, selEnd)
            val selectorSpan = TextSpan(selStart, selEnd)

            if (selector.isEmpty()) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                    severity = DiagnosticSeverity.ERROR,
                    message = "Expected branch selector (e.g. 'other') before '{'",
                    span = TextSpan(pos, (pos + 1).coerceAtMost(input.length))
                )
                recoverToClosingBrace()
                break
            }

            if (allowPound && !isValidPluralSelector(selector)) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.ICU_INVALID_PLURAL_CATEGORY,
                    severity = DiagnosticSeverity.ERROR,
                    message = "Invalid plural selector '$selector'. Expected zero, one, two, few, many, other, or =N",
                    span = selectorSpan
                )
            }

            skipWhitespace()
            if (pos >= input.length || input[pos] != '{') {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                    severity = DiagnosticSeverity.ERROR,
                    message = "Expected '{' for branch '$selector'",
                    span = selectorSpan
                )
                recoverToClosingBrace()
                break
            }

            val bodyStart = pos
            pos++ // consume '{'
            val branchNodes = parseMessage(inBranch = true, allowPound = allowPound)
            if (pos < input.length && input[pos] == '}') {
                pos++ // consume '}'
            } else {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
                    severity = DiagnosticSeverity.ERROR,
                    message = "Unclosed branch '$selector'",
                    span = TextSpan(bodyStart, pos)
                )
            }
            val bodySpan = TextSpan(bodyStart, pos)
            if (branchNodes.isEmpty()) {
                diagnostics += ArbDiagnostic(
                    code = ArbDiagnosticCode.ICU_EMPTY_BRANCH,
                    severity = DiagnosticSeverity.WARNING,
                    message = "Empty message in branch '$selector'",
                    span = bodySpan
                )
            }

            branches += IcuBranch(
                selector = selector,
                selectorSpan = selectorSpan,
                nodes = branchNodes,
                bodySpan = bodySpan
            )
            skipWhitespace()
        }

        if (pos < input.length && input[pos] == '}') {
            pos++ // consume outer '}'
        } else {
            diagnostics += unclosedArgError(argStart, pos)
        }

        if (branches.none { it.selector == "other" }) {
            diagnostics += ArbDiagnostic(
                code = ArbDiagnosticCode.ICU_MISSING_OTHER_CLAUSE,
                severity = DiagnosticSeverity.ERROR,
                message = "ICU ${kind.wireName} for '$name' must include an 'other' clause",
                span = kindSpan,
                relatedKey = name
            )
        }

        return IcuBranchingNode(
            name = name,
            kind = kind,
            offset = offset,
            branches = branches,
            span = TextSpan(argStart, pos),
            nameSpan = nameSpan,
            kindSpan = kindSpan
        )
    }

    private fun skipWhitespace() {
        while (pos < input.length && input[pos].isWhitespace()) {
            pos++
        }
    }

    private fun recoverToClosingBrace() {
        var depth = 1
        while (pos < input.length && depth > 0) {
            when (input[pos]) {
                '{' -> depth++
                '}' -> depth--
            }
            pos++
        }
    }

    private fun unclosedArgError(start: Int, end: Int): ArbDiagnostic =
        ArbDiagnostic(
            code = ArbDiagnosticCode.ICU_SYNTAX_ERROR,
            severity = DiagnosticSeverity.ERROR,
            message = "Unclosed ICU argument '{...'",
            span = TextSpan(start, end)
        )

    private fun isValidPluralSelector(selector: String): Boolean {
        if (selector in PLURAL_CATEGORIES) return true
        return EXACT_COUNT_REGEX.matches(selector)
    }

    private val IcuBranchKind.wireName: String
        get() = when (this) {
            IcuBranchKind.PLURAL -> "plural"
            IcuBranchKind.SELECT_ORDINAL -> "selectordinal"
            IcuBranchKind.SELECT -> "select"
        }

    companion object {
        private val IDENTIFIER_REGEX = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$")
        private val EXACT_COUNT_REGEX = Regex("^=\\d+$")
        private val PLURAL_CATEGORIES = setOf("zero", "one", "two", "few", "many", "other")
        private val SIMPLE_FORMAT_TYPES = setOf("number", "date", "time", "spellout", "ordinal", "duration")
    }
}
