package com.example.mykku.auth.application.port.output

import com.example.mykku.auth.application.dto.CredentialChange

interface SessionObservationPort {
    fun sessionStarted(memberPk: Long, accessToken: String, refreshToken: String)
    fun sessionRefreshed(memberPk: Long, presentedRefreshToken: String, accessToken: String, refreshToken: String)
    fun sessionLoggedOut(memberPk: Long)
    fun credentialChanged(memberPk: Long, change: CredentialChange)
}
