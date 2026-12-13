package com.example.mykku.admin.exception

import com.example.mykku.admin.dto.feed.FeedsNotInBoardResponse
import com.example.mykku.common.exception.ErrorResponse
import com.example.mykku.common.exception.ExceptionLoggingSupport
import com.example.mykku.feed.exception.FeedsNotInBoardException
import com.example.mykku.feed.exception.PinnedFeedChangedException
import org.slf4j.LoggerFactory
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestControllerAdvice(basePackages = ["com.example.mykku.admin"])
@Order(Ordered.HIGHEST_PRECEDENCE)
class AdminExceptionHandler {

    private val logger = LoggerFactory.getLogger(AdminExceptionHandler::class.java)

    @ExceptionHandler(AdminException::class)
    fun handleAdminException(e: AdminException): ResponseEntity<ErrorResponse> {
        ExceptionLoggingSupport.logException(logger, e)

        return ResponseEntity
            .status(e.errorCode.status)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ErrorResponse(e.errorCode.code, e.errorCode.message))
    }

    @ExceptionHandler(OfficialAccountException::class)
    fun handleOfficialAccountException(e: OfficialAccountException): ResponseEntity<ErrorResponse> {
        ExceptionLoggingSupport.logException(logger, e)

        return ResponseEntity
            .status(e.errorCode.status)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ErrorResponse(e.errorCode.code, e.problem.message))
    }

    @ExceptionHandler(FeedsNotInBoardException::class)
    fun handleFeedsNotInBoard(e: FeedsNotInBoardException): ResponseEntity<FeedsNotInBoardResponse> {
        ExceptionLoggingSupport.logException(logger, e)

        return ResponseEntity
            .status(e.errorCode.status)
            .contentType(MediaType.APPLICATION_JSON)
            .body(FeedsNotInBoardResponse(e.errorCode.code, e.responseMessage, e.invalidFeedIds))
    }

    @ExceptionHandler(PinnedFeedChangedException::class)
    fun handlePinnedFeedChanged(e: PinnedFeedChangedException): ResponseEntity<ErrorResponse> {
        ExceptionLoggingSupport.logException(logger, e)

        return ResponseEntity
            .status(e.errorCode.status)
            .contentType(MediaType.APPLICATION_JSON)
            .body(ErrorResponse(e.errorCode.code, PinnedFeedChangedException.MESSAGE))
    }
}
