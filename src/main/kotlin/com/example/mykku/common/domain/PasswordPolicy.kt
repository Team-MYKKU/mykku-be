package com.example.mykku.common.domain

import com.example.mykku.common.exception.CommonException

object PasswordPolicy {
    const val MIN_LENGTH = 8
    const val MAX_BYTES = 72
    const val SPECIAL_CHARACTERS = "@\$!%*#?&"
    const val LOOKAHEAD = "^(?=.*[A-Za-z])(?=.*\\d)(?=.*[${SPECIAL_CHARACTERS}])"
    const val CHARSET = "[A-Za-z\\d${SPECIAL_CHARACTERS}]"
    const val EMAIL_AUTH_REGEX = "${LOOKAHEAD}${CHARSET}+\$"
    const val CHANGE_REGEX = "${LOOKAHEAD}${CHARSET}{${MIN_LENGTH},}\$"
    const val SIZE_MESSAGE = "비밀번호는 최소 ${MIN_LENGTH}자 이상이어야 합니다"
    const val EMAIL_AUTH_PATTERN_MESSAGE = "비밀번호는 영문, 숫자, 특수문자를 모두 포함해야 합니다"
    const val CHANGE_PATTERN_MESSAGE = "비밀번호는 ${MIN_LENGTH}자 이상, 영문, 숫자, 특수문자를 포함해야 합니다"
    const val MAX_BYTES_EXCEEDED = "비밀번호가 ${MAX_BYTES}바이트를 넘습니다"

    fun exceedsMaxBytes(password: String): Boolean = password.toByteArray(Charsets.UTF_8).size > MAX_BYTES

    fun requireWithinMaxBytes(password: String) {
        if (exceedsMaxBytes(password)) throw CommonException.invalidInput(MAX_BYTES_EXCEEDED)
    }
}
