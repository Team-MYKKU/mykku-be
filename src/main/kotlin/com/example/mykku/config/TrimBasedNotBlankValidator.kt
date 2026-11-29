package com.example.mykku.config

import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.constraints.NotBlank

class TrimBasedNotBlankValidator : ConstraintValidator<NotBlank, CharSequence> {

    override fun isValid(value: CharSequence?, context: ConstraintValidatorContext?): Boolean =
        value != null && value.any { it > LAST_TRIMMED_CHARACTER }

    private companion object {
        const val LAST_TRIMMED_CHARACTER = ' '
    }
}
