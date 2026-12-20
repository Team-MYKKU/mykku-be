package com.example.mykku.common.domain

import com.example.mykku.common.exception.TextTooLongException

object TextColumnPolicy {
    const val MAX_BYTES = 65_535
    private val TRUNCATED_TRAILING_CHARS = charArrayOf(' ', '\t', '\n', '\u000B', '\u000C', '\r')

    fun exceedsMaxBytes(text: String?): Boolean = storedBytes(text) > MAX_BYTES

    fun requireWithinMaxBytes(text: String?, label: String) {
        val bytes = storedBytes(text)
        if (bytes > MAX_BYTES) throw TextTooLongException("${label}은 UTF-8 ${MAX_BYTES}바이트 이하여야 합니다", bytes)
    }

    private fun storedBytes(text: String?): Int =
        text?.trimEnd(*TRUNCATED_TRAILING_CHARS)?.toByteArray(Charsets.UTF_8)?.size ?: 0
}
