package com.example.mykku.event.exception

import com.example.mykku.common.exception.ErrorResponse
import com.example.mykku.common.exception.ExceptionLoggingSupport
import com.example.mykku.common.exception.toErrorResponseEntity
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class EventExceptionHandler {

    private val logger = LoggerFactory.getLogger(EventExceptionHandler::class.java)

    @ExceptionHandler(EventException::class)
    fun handleEventException(exception: EventException): ResponseEntity<ErrorResponse> {
        ExceptionLoggingSupport.logException(logger, exception)

        return exception.errorCode.toErrorResponseEntity()
    }

    @ExceptionHandler(InvalidWinnerMemberIdsException::class)
    fun handleInvalidWinnerMemberIds(
        exception: InvalidWinnerMemberIdsException
    ): ResponseEntity<InvalidWinnerMemberIdsResponse> {
        ExceptionLoggingSupport.logException(logger, exception)
        val errorCode = exception.errorCode
        return ResponseEntity
            .status(errorCode.status)
            .contentType(MediaType.APPLICATION_JSON)
            .body(InvalidWinnerMemberIdsResponse(errorCode.code, errorCode.message, exception.invalidMemberIds))
    }
}
