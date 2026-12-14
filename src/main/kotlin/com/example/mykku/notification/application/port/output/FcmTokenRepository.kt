package com.example.mykku.notification.application.port.output

import com.example.mykku.notification.domain.entity.FcmToken

interface FcmTokenRepository {
    fun save(fcmToken: FcmToken): FcmToken
    fun findAllByMemberId(memberId: Long): List<FcmToken>
    fun findByMemberIdAndDeviceId(memberId: Long, deviceId: String): FcmToken?
    fun findByToken(token: String): FcmToken?
    fun deleteByMemberIdAndDeviceId(memberId: Long, deviceId: String)
    fun deleteByToken(token: String)
}
