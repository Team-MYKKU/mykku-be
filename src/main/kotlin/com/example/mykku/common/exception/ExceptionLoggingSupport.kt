package com.example.mykku.common.exception

import org.slf4j.Logger
import org.springframework.http.HttpStatus
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.validation.BindException
import org.springframework.validation.BindingResult
import org.springframework.validation.FieldError
import org.springframework.validation.ObjectError

object ExceptionLoggingSupport {

    private const val NO_CAUSE = "-"
    private const val OPTIMISTIC_LOCKING_FAILURE = "동시 변경 충돌(낙관적 잠금 실패)"

    fun logException(logger: Logger, exception: Exception) {
        logException(logger, exception, (exception as? BaseException)?.errorCode?.status)
    }

    fun logException(logger: Logger, exception: Exception, status: HttpStatus?) {
        val message = describe(exception)
        if (status?.is4xxClientError == true) {
            logger.warn(message)
            return
        }
        logger.error(message, exception)
    }

    fun logOptimisticLockingFailure(logger: Logger, exception: Exception) {
        logger.error("$OPTIMISTIC_LOCKING_FAILURE cause=${causeOf(exception)} - ${describe(exception)}", exception)
    }

    private fun describe(exception: Exception): String {
        val code = (exception as? BaseException)?.errorCode?.code?.let { "[$it]" } ?: ""
        return "${exception::class.simpleName}$code: ${detailOf(exception)}"
    }

    private fun detailOf(exception: Exception): String = when (exception) {
        is BindException -> bindingSummary(exception.bindingResult)
        is HttpMessageNotReadableException -> "cause=${causeOf(exception)}"
        else -> "${exception.message}"
    }

    private fun causeOf(exception: Exception): String = exception.cause?.let { it::class.simpleName } ?: NO_CAUSE

    private fun bindingSummary(bindingResult: BindingResult): String {
        val errors = bindingResult.allErrors.joinToString(", ", prefix = "[", postfix = "]") { errorCodeOf(it) }
        return "objectName=${bindingResult.objectName}, errors=$errors"
    }

    private fun errorCodeOf(error: ObjectError): String {
        val target = if (error is FieldError) error.field else error.objectName
        return "$target:${error.code}"
    }
}
