package com.example.mykku.util

enum class RejectedAuthorization {
    NONE,
    OTHER_SECRET,
    EXPIRED,
    REFRESH,
    NO_BEARER_PREFIX;

    fun of(tokens: JwtTestTokens, memberPk: Long): String? = when (this) {
        NONE -> null
        OTHER_SECRET -> JwtTestTokens.bearer(tokens.otherSecretAccess(memberPk))
        EXPIRED -> JwtTestTokens.bearer(tokens.expiredAccess(memberPk))
        REFRESH -> JwtTestTokens.bearer(tokens.refresh(memberPk))
        NO_BEARER_PREFIX -> tokens.access(memberPk)
    }

    companion object {
        val INVALID_TOKENS: List<RejectedAuthorization> = entries - NONE
    }
}
