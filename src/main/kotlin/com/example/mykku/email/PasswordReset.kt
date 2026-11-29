package com.example.mykku.email

import com.example.mykku.email.limit.VerificationAttempt

class PasswordReset(
    val email: String,
    val code: String,
    val newPassword: String,
    val savedCode: String?,
    val attempt: VerificationAttempt?
) {
    var codeMismatched: Boolean = false
    var codeConsumed: Boolean = false
}
