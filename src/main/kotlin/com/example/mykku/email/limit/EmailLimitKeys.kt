package com.example.mykku.email.limit

import com.example.mykku.email.util.EmailNormalizer
import java.security.MessageDigest

object EmailLimitKeys {

    const val PREFIX = "email-auth:limit:"

    fun ofAddress(kind: String, purpose: String, email: String): String =
        "$PREFIX$kind:$purpose:${sha256Hex(EmailNormalizer.normalize(email))}"

    fun ofMember(kind: String, memberPk: Long): String = "$PREFIX$kind:$memberPk"

    private fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
