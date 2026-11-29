package com.example.mykku.auth.adapter.output.observation

import com.example.mykku.auth.application.dto.CredentialChange

sealed interface SessionObservationEvent {

    val memberPk: Long

    val occurredAt: Long

    data class SessionStarted(
        override val memberPk: Long,
        override val occurredAt: Long,
        val family: String,
        val accessHash: String,
        val refreshHash: String
    ) : SessionObservationEvent

    data class SessionRefreshed(
        override val memberPk: Long,
        override val occurredAt: Long,
        val presentedHash: String,
        val candidateFamily: String,
        val accessHash: String,
        val refreshHash: String
    ) : SessionObservationEvent

    data class SessionLoggedOut(
        override val memberPk: Long,
        override val occurredAt: Long,
        val accessHash: String?
    ) : SessionObservationEvent

    data class CredentialChanged(
        override val memberPk: Long,
        override val occurredAt: Long,
        val change: CredentialChange,
        val accessHash: String?
    ) : SessionObservationEvent
}
