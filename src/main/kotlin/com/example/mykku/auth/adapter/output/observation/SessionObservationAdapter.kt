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
import java.time.Clock
import java.util.UUID

@Component
class SessionObservationAdapter(
    private val properties: SessionObservationProperties,
    private val applicationEventPublisher: ApplicationEventPublisher,
    private val clock: Clock
) : SessionObservationPort {

    override fun sessionStarted(memberPk: Long, accessToken: String, refreshToken: String) = publish { now ->
        SessionStarted(memberPk, now, newFamily(), TokenHash.of(accessToken), TokenHash.of(refreshToken))
    }

    override fun sessionRefreshed(
        memberPk: Long,
        presentedRefreshToken: String,
        accessToken: String,
        refreshToken: String
    ) = publish { now ->
        val presented = TokenHash.of(presentedRefreshToken)
        SessionRefreshed(memberPk, now, presented, newFamily(), TokenHash.of(accessToken), TokenHash.of(refreshToken))
    }

    override fun sessionLoggedOut(memberPk: Long) = publish { now ->
        SessionLoggedOut(memberPk, now, currentAccessHash())
    }

    override fun credentialChanged(memberPk: Long, change: CredentialChange) = publish { now ->
        val changer = if (change == CredentialChange.PASSWORD_CHANGE) currentAccessHash() else null
        CredentialChanged(memberPk, now, change, changer)
    }

    private fun publish(event: (Long) -> SessionObservationEvent) {
        if (properties.enabled) {
            applicationEventPublisher.publishEvent(event(clock.millis()))
        }
    }

    private fun newFamily(): String = UUID.randomUUID().toString()

    private fun currentAccessHash(): String? = CurrentRequestHeaders.bearerToken()?.let(TokenHash::of)
}
