package dev.fandiidnaf.arbeditorintellij.ui

import com.intellij.openapi.Disposable
import com.intellij.openapi.ui.ComponentValidator
import com.intellij.openapi.ui.InputValidatorEx
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.components.JBTextField
import dev.fandiidnaf.arbeditorintellij.core.ArbValidator
import java.util.function.Supplier
import javax.swing.event.DocumentEvent

/**
 * Attaches real-time ARB key validation (non-empty, valid Dart identifier, and duplicate check)
 * directly to a dialog text field and keeps the dialog OK button synchronized on every keystroke.
 */
object ArbKeyFieldValidation {

    fun install(
        disposable: Disposable,
        keyField: JBTextField,
        existingKeys: Set<String>,
        templateFileName: String,
        originalKey: String? = null,
        onValidityChanged: (Boolean) -> Unit
    ): () -> ValidationInfo? {
        var showEmptyError = keyField.text.isNotBlank()

        fun validateNow(): String? = ArbValidator.validateKeyInput(
            rawKey = keyField.text,
            existingKeys = existingKeys,
            templateFileName = templateFileName,
            originalKey = originalKey
        )

        val validator = ComponentValidator(disposable).withValidator(Supplier {
            val err = validateNow() ?: return@Supplier null
            if (keyField.text.isBlank() && !showEmptyError) return@Supplier null
            ValidationInfo(err, keyField)
        }).installOn(keyField)

        keyField.document.addDocumentListener(object : DocumentAdapter() {
            override fun textChanged(e: DocumentEvent) {
                showEmptyError = true
                validator.revalidate()
                onValidityChanged(validateNow() == null)
            }
        })

        if (keyField.text.isNotBlank()) {
            validator.revalidate()
        }
        onValidityChanged(validateNow() == null)

        return { validateNow()?.let { ValidationInfo(it, keyField) } }
    }

    fun inputValidator(
        existingKeys: Set<String>,
        templateFileName: String,
        originalKey: String? = null
    ): InputValidatorEx = object : InputValidatorEx {
        override fun checkInput(inputString: String?): Boolean =
            getErrorText(inputString) == null

        override fun canClose(inputString: String?): Boolean =
            checkInput(inputString)

        override fun getErrorText(inputString: String?): String? =
            ArbValidator.validateKeyInput(
                rawKey = inputString.orEmpty(),
                existingKeys = existingKeys,
                templateFileName = templateFileName,
                originalKey = originalKey
            )
    }
}
