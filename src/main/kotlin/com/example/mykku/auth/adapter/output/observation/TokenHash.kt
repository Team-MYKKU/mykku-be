package com.example.mykku.auth.adapter.output.observation

import java.security.MessageDigest

object TokenHash {

    fun of(token: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
