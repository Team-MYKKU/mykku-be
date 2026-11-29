package com.example.mykku.auth.adapter.output.observation

import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.CredentialChanged
import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.SessionLoggedOut
import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.SessionRefreshed
import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.SessionStarted
import com.example.mykku.auth.application.dto.CredentialChange
import com.example.mykku.auth.application.port.output.SessionObservationPort
import com.example.mykku.common.web.CurrentRequestHeaders
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class SessionObservationAdapter(
    private val properties: SessionObservationProperties,
    private val applicationEventPublisher: ApplicationEventPublisher
) : SessionObservationPort {

    override fun sessionStarted(memberPk: Long, accessToken: String, refreshToken: String) = publish {
        SessionStarted(memberPk, newFamily(), TokenHash.of(accessToken), TokenHash.of(refreshToken))
    }

    override fun sessionRefreshed(
        memberPk: Long,
        presentedRefreshToken: String,
        accessToken: String,
        refreshToken: String
    ) = publish {
        val presented = TokenHash.of(presentedRefreshToken)
        SessionRefreshed(memberPk, presented, newFamily(), TokenHash.of(accessToken), TokenHash.of(refreshToken))
    }

    override fun sessionLoggedOut(memberPk: Long) = publish { SessionLoggedOut(memberPk, currentAccessHash()) }

    override fun credentialChanged(memberPk: Long, change: CredentialChange) = publish {
        val changer = if (change == CredentialChange.PASSWORD_CHANGE) currentAccessHash() else null
        CredentialChanged(memberPk, change, changer)
    }

    private fun publish(event: () -> SessionObservationEvent) {
        if (properties.enabled) {
            applicationEventPublisher.publishEvent(event())
        }
    }

    private fun newFamily(): String = UUID.randomUUID().toString()

    private fun currentAccessHash(): String? = CurrentRequestHeaders.bearerToken()?.let(TokenHash::of)
}
