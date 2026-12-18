package com.example.mykku.notification.adapter.output.persistence

import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import com.example.mykku.notification.adapter.output.persistence.entity.FcmTokenJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.FcmTokenJpaRepository
import com.example.mykku.notification.application.port.output.FcmTokenRepository
import com.example.mykku.notification.domain.entity.FcmToken
import org.springframework.stereotype.Repository

@Repository
class FcmTokenRepositoryAdapter(
    private val fcmTokenJpaRepository: FcmTokenJpaRepository,
    private val memberJpaRepository: MemberJpaRepository
) : FcmTokenRepository {

    override fun save(fcmToken: FcmToken): FcmToken {
        val memberEntity = memberJpaRepository.findById(fcmToken.memberPk)
            .orElseThrow { IllegalArgumentException("Member not found: ${fcmToken.memberPk}") }

        val entity = if (fcmToken.id != null) {
            val existingEntity = fcmTokenJpaRepository.findById(fcmToken.id.value)
                .orElseThrow { IllegalArgumentException("FcmToken not found: ${fcmToken.id.value}") }
            existingEntity.updateToken(fcmToken.token)
            existingEntity
        } else {
            FcmTokenJpaEntity.fromDomain(fcmToken, memberEntity)
        }

        return fcmTokenJpaRepository.save(entity).toDomain()
    }

    override fun findAllByMemberId(memberPk: Long): List<FcmToken> {
        return fcmTokenJpaRepository.findAllByMemberId(memberPk).map { it.toDomain() }
    }

    override fun findByMemberIdAndDeviceId(memberPk: Long, deviceId: String): FcmToken? {
        return fcmTokenJpaRepository.findByMemberIdAndDeviceId(memberPk, deviceId)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findByToken(token: String): FcmToken? {
        return fcmTokenJpaRepository.findByToken(token)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun deleteByMemberIdAndDeviceId(memberPk: Long, deviceId: String) {
        fcmTokenJpaRepository.deleteByMemberIdAndDeviceId(memberPk, deviceId)
    }

    override fun deleteByToken(token: String) {
        fcmTokenJpaRepository.deleteByToken(token)
    }
}
