package com.example.mykku.notification.application.usecase

import com.example.mykku.notification.application.dto.DeleteFcmTokenCommand
import com.example.mykku.notification.application.dto.FcmTokenResult
import com.example.mykku.notification.application.dto.RegisterFcmTokenCommand
import com.example.mykku.notification.application.port.input.ManageFcmTokenUseCase
import com.example.mykku.notification.application.port.output.FcmTokenRepository
import com.example.mykku.notification.domain.entity.FcmToken
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class ManageFcmTokenUseCaseImpl(
    private val fcmTokenRepository: FcmTokenRepository
) : ManageFcmTokenUseCase {

    override fun registerOrUpdateToken(command: RegisterFcmTokenCommand): FcmTokenResult {
        releaseTokenFromPreviousOwner(command.token, command.memberPk)

        val existingToken = fcmTokenRepository.findByMemberIdAndDeviceId(command.memberPk, command.deviceId)

        val fcmToken = if (existingToken != null) {
            existingToken.updateToken(command.token)
            fcmTokenRepository.save(existingToken)
        } else {
            val newToken = newFcmToken(command)
            fcmTokenRepository.save(newToken)
        }

        return FcmTokenResult.from(fcmToken)
    }

    @Transactional(readOnly = true)
    override fun getTokens(memberPk: Long): List<FcmTokenResult> {
        return fcmTokenRepository.findAllByMemberId(memberPk).map { FcmTokenResult.from(it) }
    }

    override fun deleteToken(command: DeleteFcmTokenCommand) {
        fcmTokenRepository.deleteByMemberIdAndDeviceId(command.memberPk, command.deviceId)
    }

    private fun releaseTokenFromPreviousOwner(token: String, currentMemberPk: Long) {
        fcmTokenRepository.findByToken(token)?.let { existingToken ->
            if (existingToken.memberPk != currentMemberPk) {
                fcmTokenRepository.deleteByToken(token)
            }
        }
    }

    private fun newFcmToken(command: RegisterFcmTokenCommand): FcmToken {
        return FcmToken.create(
            memberPk = command.memberPk,
            token = command.token,
            deviceId = command.deviceId,
            deviceType = command.deviceType
        )
    }
}
