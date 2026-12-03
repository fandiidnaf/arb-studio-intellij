package dev.fandiidnaf.arbeditorintellij.core

enum class ArbFormatKind {
    NUMBER,
    DATE
}

data class DartPlaceholderTypeSpec(
    val name: String,
    val summary: String,
    val arbExample: String,
    val dartSignature: String,
    val outputPreview: String
)

data class ArbFormatSpec(
    val name: String,
    val kind: ArbFormatKind,
    val compatibleTypes: Set<String>,
    val summary: String,
    val arbExample: String,
    val dartCodeExample: String,
    val outputExample: String,
    val supportedOptionalParams: Set<String>
)

data class OptionalParameterSpec(
    val name: String,
    val valueType: String,
    val summary: String,
    val codeImpact: String,
    val arbExample: String
)

data class IcuSnippetDocSpec(
    val key: String,
    val title: String,
    val summary: String,
    val arbExample: String,
    val categoriesReference: String
)

/**
 * Authoritative catalog of Flutter `gen-l10n` placeholder types, NumberFormat / DateFormat names,
 * and `optionalParameters` behavior based on Flutter Internationalization docs.
 */
object FlutterFormatCatalog {

    val NUMERIC_TYPES = setOf("int", "double", "num")
    val DATE_TYPES = setOf("DateTime")

    val PLACEHOLDER_TYPES: List<DartPlaceholderTypeSpec> = listOf(
        DartPlaceholderTypeSpec(
            name = "String",
            summary = "Plain text or categorical select argument. Does not use NumberFormat or DateFormat.",
            arbExample = """"greeting": "Hello {name}",
"@greeting": {
  "placeholders": {
    "name": { "type": "String", "example": "Budi" }
  }
}""",
            dartSignature = "String greeting(String name)",
            outputPreview = "\"Hello Budi\""
        ),
        DartPlaceholderTypeSpec(
            name = "int",
            summary = "Whole integer number. Required for ICU plural / selectordinal placeholders and supports NumberFormat.",
            arbExample = """"items": "{count, plural, =0{none} =1{one} =2{two} other{{count} items}}",
"@items": {
  "placeholders": {
    "count": { "type": "int", "format": "compact" }
  }
}""",
            dartSignature = "String items(int count)",
            outputPreview = "\"1.2K items\""
        ),
        DartPlaceholderTypeSpec(
            name = "double",
            summary = "Floating-point number. Ideal for prices, percentages, and measurements with NumberFormat.",
            arbExample = """"price": "Total: {amount}",
"@price": {
  "placeholders": {
    "amount": {
      "type": "double",
      "format": "currency",
      "optionalParameters": { "symbol": "Rp", "decimalDigits": 0 }
    }
  }
}""",
            dartSignature = "String price(double amount)",
            outputPreview = "\"Total: Rp15,000\""
        ),
        DartPlaceholderTypeSpec(
            name = "num",
            summary = "Accepts both int and double values in generated Dart methods and supports NumberFormat.",
            arbExample = """"balance": "Balance: {value}",
"@balance": {
  "placeholders": {
    "value": { "type": "num", "format": "decimalPattern" }
  }
}""",
            dartSignature = "String balance(num value)",
            outputPreview = "\"Balance: 1,250.5\""
        ),
        DartPlaceholderTypeSpec(
            name = "DateTime",
            summary = "Date and/or time argument formatted using intl DateFormat skeletons.",
            arbExample = """"createdAt": "Created on {date}",
"@createdAt": {
  "placeholders": {
    "date": { "type": "DateTime", "format": "yMMMd" }
  }
}""",
            dartSignature = "String createdAt(DateTime date)",
            outputPreview = "\"Created on Dec 3, 2026\""
        ),
        DartPlaceholderTypeSpec(
            name = "Object",
            summary = "Generic Dart Object fallback (calls toString() in generated localization code).",
            arbExample = """"log": "Value: {payload}",
"@log": {
  "placeholders": {
    "payload": { "type": "Object" }
  }
}""",
            dartSignature = "String log(Object payload)",
            outputPreview = "\"Value: ...\""
        )
    )

    val NUMBER_FORMATS: List<ArbFormatSpec> = listOf(
        numberSpec(
            name = "compact",
            summary = "Short locale-aware compact number (e.g. 1.2K, 3.4M).",
            dartCode = "NumberFormat.compact(locale: localeName)",
            output = "1.2K",
            params = setOf("locale")
        ),
        numberSpec(
            name = "compactCurrency",
            summary = "Compact currency representation (e.g. \$1.2K).",
            dartCode = "NumberFormat.compactCurrency(locale: localeName, name: ..., symbol: ..., decimalDigits: ...)",
            output = "\$1.2K",
            params = setOf("decimalDigits", "locale", "name", "symbol")
        ),
        numberSpec(
            name = "compactSimpleCurrency",
            summary = "Compact currency using default symbol for locale/currency name.",
            dartCode = "NumberFormat.compactSimpleCurrency(locale: localeName, name: ..., decimalDigits: ...)",
            output = "\$1.2K",
            params = setOf("decimalDigits", "locale", "name")
        ),
        numberSpec(
            name = "compactLong",
            summary = "Long-form compact number (e.g. 1.2 million).",
            dartCode = "NumberFormat.compactLong(locale: localeName)",
            output = "1.2 million",
            params = setOf("locale")
        ),
        numberSpec(
            name = "currency",
            summary = "Full currency format with configurable symbol, ISO name, decimalDigits, and customPattern.",
            dartCode = "NumberFormat.currency(locale: localeName, name: ..., symbol: ..., decimalDigits: ..., customPattern: ...)",
            output = "USD1,234.50",
            params = setOf("decimalDigits", "locale", "name", "symbol", "customPattern")
        ),
        numberSpec(
            name = "decimalPattern",
            summary = "Standard decimal grouping separator format.",
            dartCode = "NumberFormat.decimalPattern(localeName)",
            output = "1,234.56",
            params = setOf("locale")
        ),
        numberSpec(
            name = "decimalPatternDigits",
            summary = "Decimal format with explicit fixed decimalDigits.",
            dartCode = "NumberFormat.decimalPatternDigits(locale: localeName, decimalDigits: ...)",
            output = "1,234.50",
            params = setOf("decimalDigits", "locale")
        ),
        numberSpec(
            name = "decimalPercentPattern",
            summary = "Percentage format (0.25 -> 25%) with configurable decimalDigits.",
            dartCode = "NumberFormat.decimalPercentPattern(locale: localeName, decimalDigits: ...)",
            output = "25.0%",
            params = setOf("decimalDigits", "locale")
        ),
        numberSpec(
            name = "percentPattern",
            summary = "Standard percentage format (0.25 -> 25%).",
            dartCode = "NumberFormat.percentPattern(localeName)",
            output = "25%",
            params = setOf("locale")
        ),
        numberSpec(
            name = "scientificPattern",
            summary = "Scientific exponential notation format.",
            dartCode = "NumberFormat.scientificPattern(localeName)",
            output = "1.23E3",
            params = setOf("locale")
        ),
        numberSpec(
            name = "simpleCurrency",
            summary = "Simple currency using locale/ISO currency name and optional decimalDigits.",
            dartCode = "NumberFormat.simpleCurrency(locale: localeName, name: ..., decimalDigits: ...)",
            output = "\$1,234.50",
            params = setOf("decimalDigits", "locale", "name")
        )
    )

    val DATE_FORMATS: List<ArbFormatSpec> = listOf(
        dateSpec("yMd", "Short numeric date (year, month, day).", "DateFormat.yMd(localeName)", "12/3/2026"),
        dateSpec("yMMMd", "Abbreviated month date.", "DateFormat.yMMMd(localeName)", "Dec 3, 2026"),
        dateSpec("yMMMMd", "Full month name date.", "DateFormat.yMMMMd(localeName)", "December 3, 2026"),
        dateSpec("yMEd", "Short numeric date with weekday.", "DateFormat.yMEd(localeName)", "Thu, 12/3/2026"),
        dateSpec("yMMMEd", "Abbreviated month + weekday date.", "DateFormat.yMMMEd(localeName)", "Thu, Dec 3, 2026"),
        dateSpec("yMMMMEEEEd", "Full weekday + full month date.", "DateFormat.yMMMMEEEEd(localeName)", "Thursday, December 3, 2026"),
        dateSpec("yM", "Numeric year and month.", "DateFormat.yM(localeName)", "12/2026"),
        dateSpec("yMMM", "Abbreviated month and year.", "DateFormat.yMMM(localeName)", "Dec 2026"),
        dateSpec("yMMMM", "Full month and year.", "DateFormat.yMMMM(localeName)", "December 2026"),
        dateSpec("y", "Year only.", "DateFormat.y(localeName)", "2026"),
        dateSpec("yQ", "Numeric quarter and year.", "DateFormat.yQ(localeName)", "Q4 2026"),
        dateSpec("yQQQ", "Abbreviated quarter and year.", "DateFormat.yQQQ(localeName)", "Q4 2026"),
        dateSpec("yQQQQ", "Full quarter name and year.", "DateFormat.yQQQQ(localeName)", "4th quarter 2026"),
        dateSpec("Md", "Numeric month and day.", "DateFormat.Md(localeName)", "12/3"),
        dateSpec("MEd", "Numeric month, day, and weekday.", "DateFormat.MEd(localeName)", "Thu, 12/3"),
        dateSpec("MMMd", "Abbreviated month and day.", "DateFormat.MMMd(localeName)", "Dec 3"),
        dateSpec("MMMEd", "Abbreviated month, day, and weekday.", "DateFormat.MMMEd(localeName)", "Thu, Dec 3"),
        dateSpec("MMMMd", "Full month and day.", "DateFormat.MMMMd(localeName)", "December 3"),
        dateSpec("MMMMEEEEd", "Full weekday, month, and day.", "DateFormat.MMMMEEEEd(localeName)", "Thursday, December 3"),
        dateSpec("M", "Numeric month.", "DateFormat.M(localeName)", "12"),
        dateSpec("MMM", "Abbreviated month name.", "DateFormat.MMM(localeName)", "Dec"),
        dateSpec("MMMM", "Full month name.", "DateFormat.MMMM(localeName)", "December"),
        dateSpec("LLL", "Standalone abbreviated month.", "DateFormat.LLL(localeName)", "Dec"),
        dateSpec("LLLL", "Standalone full month.", "DateFormat.LLLL(localeName)", "December"),
        dateSpec("d", "Day of month.", "DateFormat.d(localeName)", "3"),
        dateSpec("E", "Abbreviated weekday.", "DateFormat.E(localeName)", "Thu"),
        dateSpec("EEEE", "Full weekday.", "DateFormat.EEEE(localeName)", "Thursday"),
        dateSpec("j", "Locale-preferred hour (12h or 24h).", "DateFormat.j(localeName)", "8 AM"),
        dateSpec("jm", "Locale-preferred hour and minute.", "DateFormat.jm(localeName)", "8:30 AM"),
        dateSpec("jms", "Locale-preferred hour, minute, and second.", "DateFormat.jms(localeName)", "8:30:15 AM"),
        dateSpec("H", "24-hour clock hour.", "DateFormat.H(localeName)", "08"),
        dateSpec("Hm", "24-hour clock hour and minute.", "DateFormat.Hm(localeName)", "08:30"),
        dateSpec("Hms", "24-hour clock hour, minute, and second.", "DateFormat.Hms(localeName)", "08:30:15"),
        dateSpec("m", "Minute.", "DateFormat.m(localeName)", "30"),
        dateSpec("ms", "Minute and second.", "DateFormat.ms(localeName)", "30:15"),
        dateSpec("s", "Second.", "DateFormat.s(localeName)", "15"),
        dateSpec("QQQ", "Abbreviated quarter.", "DateFormat.QQQ(localeName)", "Q4"),
        dateSpec("QQQQ", "Full quarter.", "DateFormat.QQQQ(localeName)", "4th quarter")
    )

    val ALL_FORMATS: List<ArbFormatSpec> = NUMBER_FORMATS + DATE_FORMATS
    private val FORMATS_BY_NAME: Map<String, ArbFormatSpec> = ALL_FORMATS.associateBy { it.name }

    val OPTIONAL_PARAMETERS: List<OptionalParameterSpec> = listOf(
        OptionalParameterSpec(
            name = "decimalDigits",
            valueType = "int",
            summary = "Exact number of fractional digits displayed after the decimal separator.",
            codeImpact = "Directly emits `decimalDigits: <n>` inside generated `NumberFormat.*(...)` constructors (`currency`, `compactCurrency`, `compactSimpleCurrency`, `simpleCurrency`, `decimalPatternDigits`, `decimalPercentPattern`).",
            arbExample = """"format": "currency",
"optionalParameters": {
  "decimalDigits": 0
}"""
        ),
        OptionalParameterSpec(
            name = "symbol",
            valueType = "String",
            summary = "Custom currency symbol displayed instead of the default locale/ISO symbol (e.g. \"Rp\", \"€\").",
            codeImpact = "Directly emits `symbol: '...'` inside generated `NumberFormat.currency(...)` or `NumberFormat.compactCurrency(...)`.",
            arbExample = """"format": "currency",
"optionalParameters": {
  "symbol": "Rp"
}"""
        ),
        OptionalParameterSpec(
            name = "name",
            valueType = "String",
            summary = "ISO 4217 currency code (e.g. \"IDR\", \"USD\", \"EUR\") used to resolve currency formatting defaults.",
            codeImpact = "Directly emits `name: '...'` in `NumberFormat.currency`, `compactCurrency`, `compactSimpleCurrency`, and `simpleCurrency`.",
            arbExample = """"format": "simpleCurrency",
"optionalParameters": {
  "name": "IDR"
}"""
        ),
        OptionalParameterSpec(
            name = "customPattern",
            valueType = "String",
            summary = "ICU number pattern override (e.g. \"¤ #,##0.00\") for specialized currency layouts.",
            codeImpact = "Directly emits `customPattern: '...'` in `NumberFormat.currency(...)` (only supported by `currency`).",
            arbExample = """"format": "currency",
"optionalParameters": {
  "symbol": "€",
  "customPattern": "¤ #,##0.00"
}"""
        ),
        OptionalParameterSpec(
            name = "locale",
            valueType = "String",
            summary = "Explicit locale override for this NumberFormat instance instead of the app's active `localeName`.",
            codeImpact = "Overrides the `locale` argument passed to the generated `NumberFormat.*(...)` constructor in Dart.",
            arbExample = """"format": "decimalPattern",
"optionalParameters": {
  "locale": "id_ID"
}"""
        )
    )
    private val OPTIONAL_PARAMS_BY_NAME = OPTIONAL_PARAMETERS.associateBy { it.name }

    val ICU_SNIPPET_DOCS: Map<String, IcuSnippetDocSpec> = mapOf(
        "icu-select" to IcuSnippetDocSpec(
            key = "icu-select",
            title = "ICU Select MessageFormat",
            summary = "Branches message text based on an exact String key (e.g. status, role, plan, category). Always include an `other` fallback.",
            arbExample = """"{arg, select, x0{value0} x1{value1} other{otherValue}}"""",
            categoriesReference = "Any non-empty identifier/value keys (`x0`, `x1`, `active`, etc.) + mandatory `other{...}`."
        ),
        "icu-plural" to IcuSnippetDocSpec(
            key = "icu-plural",
            title = "ICU Plural MessageFormat",
            summary = "Formats count-dependent messages (`int` placeholder). Supports exact numeric selectors (`=0`, `=1`, `=2`, `=3`, ...) AND CLDR plural categories.",
            arbExample = """"{count, plural, =0{none} =1{one} =2{two} other{{count} items}}"""",
            categoriesReference = "Exact counts: `=0`, `=1`, `=2`, `=3`, ... | CLDR categories: `zero`, `one`, `two`, `few`, `many`, `other` (mandatory) | Optional `offset:N` and `#` counter."
        ),
        "icu-selectordinal" to IcuSnippetDocSpec(
            key = "icu-selectordinal",
            title = "ICU SelectOrdinal MessageFormat",
            summary = "Formats ordinal rankings (1st, 2nd, 3rd, 4th) for an `int` placeholder using CLDR ordinal rules.",
            arbExample = """"{place, selectordinal, one{#st} two{#nd} few{#rd} other{#th}}"""",
            categoriesReference = "`one`, `two`, `few`, `many`, `zero`, `=N`, and mandatory `other`."
        )
    )

    fun findTypeSpec(typeName: String?): DartPlaceholderTypeSpec? =
        PLACEHOLDER_TYPES.firstOrNull { it.name == typeName }

    fun findFormatSpec(formatName: String?): ArbFormatSpec? =
        formatName?.let { FORMATS_BY_NAME[it] }

    fun findOptionalParamSpec(paramName: String?): OptionalParameterSpec? =
        paramName?.let { OPTIONAL_PARAMS_BY_NAME[it] }

    fun formatsForType(typeName: String?): List<ArbFormatSpec> {
        val clean = typeName?.trim()?.ifEmpty { null } ?: return ALL_FORMATS
        return when (clean) {
            in NUMERIC_TYPES -> NUMBER_FORMATS
            in DATE_TYPES -> DATE_FORMATS
            "String", "Object" -> emptyList()
            else -> ALL_FORMATS
        }
    }

    fun isFormatCompatibleWithType(typeName: String?, formatName: String): Boolean {
        val cleanType = typeName?.trim()?.ifEmpty { null } ?: return true
        val spec = FORMATS_BY_NAME[formatName] ?: return false
        return cleanType in spec.compatibleTypes
    }

    fun suggestedTypeForFormat(formatName: String): String? =
        FORMATS_BY_NAME[formatName]?.compatibleTypes?.firstOrNull()

    fun optionalParamsFor(typeName: String?, formatName: String?): List<OptionalParameterSpec> {
        if (typeName != null && typeName !in NUMERIC_TYPES) return emptyList()
        if (formatName.isNullOrBlank()) return OPTIONAL_PARAMETERS
        val spec = FORMATS_BY_NAME[formatName] ?: return OPTIONAL_PARAMETERS
        return OPTIONAL_PARAMETERS.filter { it.name in spec.supportedOptionalParams }
    }

    fun isOptionalParamSupported(typeName: String?, formatName: String?, paramName: String): Boolean {
        if (typeName != null && typeName !in NUMERIC_TYPES) return false
        if (formatName.isNullOrBlank()) return false
        val spec = FORMATS_BY_NAME[formatName] ?: return false
        return paramName in spec.supportedOptionalParams
    }

    private fun numberSpec(
        name: String,
        summary: String,
        dartCode: String,
        output: String,
        params: Set<String>
    ): ArbFormatSpec = ArbFormatSpec(
        name = name,
        kind = ArbFormatKind.NUMBER,
        compatibleTypes = NUMERIC_TYPES,
        summary = summary,
        arbExample = """"value": "{amount}",
"@value": {
  "placeholders": {
    "amount": {
      "type": "double",
      "format": "$name"
    }
  }
}""",
        dartCodeExample = dartCode,
        outputExample = output,
        supportedOptionalParams = params
    )

    private fun dateSpec(
        name: String,
        summary: String,
        dartCode: String,
        output: String
    ): ArbFormatSpec = ArbFormatSpec(
        name = name,
        kind = ArbFormatKind.DATE,
        compatibleTypes = DATE_TYPES,
        summary = summary,
        arbExample = """"when": "{date}",
"@when": {
  "placeholders": {
    "date": {
      "type": "DateTime",
      "format": "$name"
    }
  }
}""",
        dartCodeExample = dartCode,
        outputExample = output,
        supportedOptionalParams = emptySet()
    )
}
