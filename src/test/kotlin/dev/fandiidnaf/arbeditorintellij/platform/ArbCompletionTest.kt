package dev.fandiidnaf.arbeditorintellij.platform

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class ArbCompletionTest : BasePlatformTestCase() {

    fun testCompletesDeclaredPlaceholdersInsideMessage() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "welcome": "Hello {<caret>}",
              "@welcome": {
                "placeholders": {
                  "userName": { "type": "String" }
                }
              }
            }
            """.trimIndent()
        )

        val items = myFixture.completeBasic()
        val lookupStrings = items?.map { it.lookupString }.orEmpty()
        assertTrue("Expected userName completion, got: $lookupStrings", "userName" in lookupStrings)
    }

    fun testCompletesDartTypesInPlaceholderDefinition() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "welcome": "Hello {userName}",
              "@welcome": {
                "placeholders": {
                  "userName": {
                    "type": "<caret>"
                  }
                }
              }
            }
            """.trimIndent()
        )

        val items = myFixture.completeBasic()
        val lookupStrings = items?.map { it.lookupString }.orEmpty()
        assertTrue("Expected String completion, got: $lookupStrings", "String" in lookupStrings)
        assertTrue("Expected int completion, got: $lookupStrings", "int" in lookupStrings)
    }

    fun testSuggestsOnlyUndocumentedMetadataKeysInPrimaryTemplate() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "hello": "Hello {name}",
              "@<caret>",
              "alreadyDone": "Done",
              "@alreadyDone": {
                "description": "Already documented"
              }
            }
            """.trimIndent()
        )

        val items = myFixture.completeBasic()
        val lookupStrings = items?.map { it.lookupString }.orEmpty()
        assertTrue("Expected @hello suggestion, got: $lookupStrings", "@hello" in lookupStrings)
        assertFalse("Should not suggest @alreadyDone when metadata already exists", "@alreadyDone" in lookupStrings)
    }

    fun testSuggestsFlutterIcuTemplatesInsideMessage() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "pronoun": "{gender, <caret>}"
            }
            """.trimIndent()
        )

        val items = myFixture.completeBasic()
        val lookupStrings = items?.map { it.lookupString }.orEmpty()
        assertTrue(
            "Expected select/plural ICU completions, got: $lookupStrings",
            lookupStrings.any { it.startsWith("select") } && lookupStrings.any { it.startsWith("plural") }
        )
    }

    fun testFormatCompletionFiltersBySiblingTypeAndProvidesBoldTypeDocs() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "created": "At {d}",
              "@created": {
                "placeholders": {
                  "d": {
                    "type": "DateTime",
                    "format": "<caret>"
                  }
                }
              }
            }
            """.trimIndent()
        )

        val items = myFixture.completeBasic()
        val lookupStrings = items?.map { it.lookupString }.orEmpty()
        assertTrue("Expected yMd for DateTime, got: $lookupStrings", "yMd" in lookupStrings)
        assertFalse("Should not suggest currency for DateTime", "currency" in lookupStrings)

        val docProvider = dev.fandiidnaf.arbeditorintellij.documentation.ArbDocumentationProvider()
        val yMdItem = items!!.first { it.lookupString == "yMd" }
        val docElem = docProvider.getDocumentationElementForLookupItem(psiManager, yMdItem.`object`, myFixture.file.findElementAt(myFixture.caretOffset - 1))
        val html = docProvider.generateDoc(docElem, null)
        assertNotNull(html)
        assertTrue(html!!.contains("<b>Type: DateTime</b>"))
        assertTrue(html.contains("DateFormat.yMd"))
    }

    fun testOptionalParametersCompletionFiltersByFormatAndRendersCodeImpactDocs() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "price": "Price {p}",
              "@price": {
                "placeholders": {
                  "p": {
                    "type": "double",
                    "format": "compactCurrency",
                    "optionalParameters": {
                      "<caret>"
                    }
                  }
                }
              }
            }
            """.trimIndent()
        )

        val items = myFixture.completeBasic()
        val lookupStrings = items?.map { it.lookupString }.orEmpty()
        assertTrue("Expected decimalDigits, got: $lookupStrings", "decimalDigits" in lookupStrings)
        assertFalse("customPattern is only for currency, not compactCurrency", "customPattern" in lookupStrings)

        val docProvider = dev.fandiidnaf.arbeditorintellij.documentation.ArbDocumentationProvider()
        val decimalItem = items!!.first { it.lookupString == "decimalDigits" }
        val docElem = docProvider.getDocumentationElementForLookupItem(psiManager, decimalItem.`object`, myFixture.file.findElementAt(myFixture.caretOffset - 1))
        val html = docProvider.generateDoc(docElem, null)
        assertNotNull(html)
        assertTrue(html!!.contains("NumberFormat"))
        assertTrue(html.contains("decimalDigits"))
    }

    fun testGenericSelectAndPluralTemplatesAvoidSpecificDomainWords() {
        myFixture.configureByText(
            "app_en.arb",
            """
            {
              "@@locale": "en",
              "msg": "<caret>"
            }
            """.trimIndent()
        )

        val items = myFixture.completeBasic()
        val lookupStrings = items?.map { it.lookupString }.orEmpty()
        assertTrue("icu-select" in lookupStrings)
        assertTrue("icu-plural" in lookupStrings)
        val presentables = items?.map { it.toString() }.orEmpty()
        assertFalse(presentables.any { "male" in it || "female" in it })
    }
}
