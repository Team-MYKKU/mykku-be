package com.example.mykku.common.exception

import org.slf4j.Logger
import org.slf4j.MDC
import org.springframework.http.HttpStatus
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.validation.BindException
import org.springframework.validation.BindingResult
import org.springframework.validation.FieldError
import org.springframework.validation.ObjectError

object ExceptionLoggingSupport {

    private const val REQUEST_ID_KEY = "req-id"
    private const val NO_CAUSE = "-"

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

    private fun describe(exception: Exception): String {
        val requestId = MDC.get(REQUEST_ID_KEY) ?: "unknown"
        val code = (exception as? BaseException)?.errorCode?.code?.let { "[$it]" } ?: ""
        return "[$requestId] ${exception::class.simpleName}$code: ${detailOf(exception)}"
    }

    private fun detailOf(exception: Exception): String = when (exception) {
        is BindException -> bindingSummary(exception.bindingResult)
        is HttpMessageNotReadableException -> "cause=${exception.cause?.let { it::class.simpleName } ?: NO_CAUSE}"
        else -> "${exception.message}"
    }

    private fun bindingSummary(bindingResult: BindingResult): String {
        val errors = bindingResult.allErrors.joinToString(", ", prefix = "[", postfix = "]") { errorCodeOf(it) }
        return "objectName=${bindingResult.objectName}, errors=$errors"
    }

    private fun errorCodeOf(error: ObjectError): String {
        val target = if (error is FieldError) error.field else error.objectName
        return "$target:${error.code}"
    }
}
