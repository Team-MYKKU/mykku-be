package com.example.mykku.common.exception

class TextTooLongException(
    val responseMessage: String,
    measuredBytes: Int
) : BaseDomainException(CommonErrorCode.INVALID_INPUT, "$responseMessage (끝 공백을 뺀 UTF-8 ${measuredBytes}바이트)")
