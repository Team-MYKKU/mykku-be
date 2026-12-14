package com.example.mykku.preference.exception

import com.example.mykku.common.exception.ErrorResponse
import com.example.mykku.common.exception.ExceptionLoggingSupport
import com.example.mykku.common.exception.toErrorResponseEntity
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class PreferenceExceptionHandler {

    private val logger = LoggerFactory.getLogger(PreferenceExceptionHandler::class.java)

    @ExceptionHandler(PreferenceException::class)
    fun handlePreferenceException(exception: PreferenceException): ResponseEntity<ErrorResponse> {
        ExceptionLoggingSupport.logException(logger, exception)

        return exception.errorCode.toErrorResponseEntity()
    }
}
