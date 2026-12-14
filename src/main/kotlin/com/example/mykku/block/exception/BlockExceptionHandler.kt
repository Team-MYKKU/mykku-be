package com.example.mykku.block.exception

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
class BlockExceptionHandler {

    private val logger = LoggerFactory.getLogger(BlockExceptionHandler::class.java)

    @ExceptionHandler(BlockException::class)
    fun handleBlockException(exception: BlockException): ResponseEntity<ErrorResponse> {
        ExceptionLoggingSupport.logException(logger, exception)

        return exception.errorCode.toErrorResponseEntity()
    }
}
