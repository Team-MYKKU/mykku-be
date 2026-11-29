package com.example.mykku.common.logging

object RequestLogContext {

    const val REQUEST_ID_HEADER = "X-Request-ID"
    const val REQUEST_ID_KEY = "req-id"
    const val TRACE_ID_KEY = "trace-id"

    private const val MAX_DISPLAY_LENGTH = 64
    private const val EMPTY_DISPLAY = "-"
    private const val REPLACEMENT = "_"
    private val DISPLAYABLE = Regex("[A-Za-z0-9._:-]{1,$MAX_DISPLAY_LENGTH}")
    private val NOT_DISPLAYABLE_CHARACTER = Regex("[^A-Za-z0-9._:-]")

    fun displayRequestId(requestId: String): String {
        if (requestId.isEmpty()) return EMPTY_DISPLAY
        if (DISPLAYABLE.matches(requestId)) return requestId
        return requestId.replace(NOT_DISPLAYABLE_CHARACTER, REPLACEMENT).take(MAX_DISPLAY_LENGTH)
    }
}
