package com.example.mykku.board.exception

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
class BoardExceptionHandler {

    private val logger = LoggerFactory.getLogger(BoardExceptionHandler::class.java)

    @ExceptionHandler(BoardException::class)
    fun handleBoardException(exception: BoardException): ResponseEntity<ErrorResponse> {
        ExceptionLoggingSupport.logException(logger, exception)

        return exception.errorCode.toErrorResponseEntity()
    }

    @ExceptionHandler(BoardOrderMismatchException::class)
    fun handleBoardOrderMismatch(exception: BoardOrderMismatchException): ResponseEntity<ErrorResponse> {
        ExceptionLoggingSupport.logException(logger, exception)

        return exception.errorCode.toErrorResponseEntity(BoardOrderMismatchException.MESSAGE)
    }
}
