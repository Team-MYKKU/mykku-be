package com.example.mykku.email.limit

class SendReservation(
    val subject: VerificationSubject,
    val reserved: Boolean,
    val skipsSend: Boolean
) {
    val attemptsReset: Boolean
        get() = reserved
}
