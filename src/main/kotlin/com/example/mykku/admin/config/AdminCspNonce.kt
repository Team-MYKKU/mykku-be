package com.example.mykku.admin.config

import org.springframework.stereotype.Component
import java.security.SecureRandom
import java.util.Base64

@Component("adminCspNonce")
class AdminCspNonce {

    private val random = SecureRandom()

    fun next(): String {
        val bytes = ByteArray(NONCE_BYTES)
        random.nextBytes(bytes)
        return ENCODER.encodeToString(bytes)
    }

    private companion object {
        const val NONCE_BYTES = 16
        val ENCODER: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
    }
}
