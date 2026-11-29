package com.example.mykku.email.limit

import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.util.EmailMasking

class VerificationSubject(val email: String, val purpose: VerificationPurpose) {

    val label: String = "${EmailMasking.mask(email)}/${purpose.name}"

    fun key(kind: String): String = EmailLimitKeys.ofAddress(kind, purpose.name, email)

    fun attemptKey(): String = key(ATTEMPT)

    private companion object {
        const val ATTEMPT = "attempt"
    }
}
