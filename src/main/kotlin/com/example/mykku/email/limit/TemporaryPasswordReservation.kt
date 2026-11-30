package com.example.mykku.email.limit

class TemporaryPasswordReservation(
    val key: String,
    val entry: String,
    val target: String,
    val reserved: Boolean,
    val skipsIssue: Boolean
)
