package com.example.mykku.email.dto

import com.example.mykku.common.domain.PasswordPolicy
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

data class SignupRequest(
    @field:NotBlank(message = "이메일은 필수입니다")
    @field:Email(message = "올바른 이메일 형식이 아닙니다")
    val email: String,

    @field:NotBlank(message = "비밀번호는 필수입니다")
    @field:Size(min = PasswordPolicy.MIN_LENGTH, message = PasswordPolicy.SIZE_MESSAGE)
    @field:Pattern(
        regexp = PasswordPolicy.EMAIL_AUTH_REGEX,
        message = PasswordPolicy.EMAIL_AUTH_PATTERN_MESSAGE
    )
    val password: String
)
