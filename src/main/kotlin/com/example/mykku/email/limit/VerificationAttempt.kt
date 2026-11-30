package com.example.mykku.email.limit

class VerificationAttempt(
    val subject: VerificationSubject,
    val savedCode: String,
    val attempts: Long?,
    val overLimit: Boolean,
    val enforced: Boolean
) {
    val rejected: Boolean
        get() = overLimit && enforced
}
