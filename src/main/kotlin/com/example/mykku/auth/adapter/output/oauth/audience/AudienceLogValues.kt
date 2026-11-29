package com.example.mykku.auth.adapter.output.oauth.audience

object AudienceLogValues {

    private const val MAX_LENGTH = 200
    private const val ABSENT = "-"
    private const val REPLACEMENT = "_"
    private val CONTROL = Regex("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]")

    fun safe(value: String?): String = value?.replace(CONTROL, REPLACEMENT)?.take(MAX_LENGTH) ?: ABSENT
}
