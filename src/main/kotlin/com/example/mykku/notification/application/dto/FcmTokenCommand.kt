package com.example.mykku.notification.application.dto

data class RegisterFcmTokenCommand(
    val memberPk: Long,
    val token: String,
    val deviceId: String,
    val deviceType: String? = null
)

data class DeleteFcmTokenCommand(
    val memberPk: Long,
    val deviceId: String
)
