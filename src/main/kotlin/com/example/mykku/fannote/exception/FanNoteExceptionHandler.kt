package com.example.mykku.fannote.exception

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
class FanNoteExceptionHandler {

    private val logger = LoggerFactory.getLogger(FanNoteExceptionHandler::class.java)

    @ExceptionHandler(FanNoteException::class)
    fun handleFanNoteException(exception: FanNoteException): ResponseEntity<ErrorResponse> {
        ExceptionLoggingSupport.logException(logger, exception)

        return exception.errorCode.toErrorResponseEntity()
    }
}
