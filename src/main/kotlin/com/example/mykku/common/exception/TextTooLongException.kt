package com.example.mykku.common.exception

class TextTooLongException(
    val responseMessage: String
) : BaseDomainException(CommonErrorCode.INVALID_INPUT, responseMessage)
