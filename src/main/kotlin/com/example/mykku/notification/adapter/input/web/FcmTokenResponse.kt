package com.example.mykku.notification.adapter.input.web

import com.example.mykku.notification.application.dto.FcmTokenResult
import java.time.LocalDateTime

data class FcmTokenResponse(
    val id: Long,
    val deviceId: String,
    val deviceType: String?,
    val createdAt: LocalDateTime
) {
    companion object {
        fun from(result: FcmTokenResult): FcmTokenResponse {
            return FcmTokenResponse(
                id = result.id,
                deviceId = result.deviceId,
                deviceType = result.deviceType,
                createdAt = result.createdAt
            )
        }
    }
}
