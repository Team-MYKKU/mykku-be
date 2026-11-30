package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.adapter.output.oauth.OauthFailureCause
import com.example.mykku.auth.exception.AuthException
import org.slf4j.LoggerFactory
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.HttpServerErrorException

abstract class AbstractOauthClient {
    private val logger = LoggerFactory.getLogger(javaClass)

    protected fun <T> executeOauthRequest(
        provider: String,
        requestType: String = "USER_INFO",
        block: () -> T
    ): T {
        val startTime = System.currentTimeMillis()
        logger.info("OAuth 요청 시작: provider=$provider, type=$requestType")

        return try {
            block().also { logger.info("OAuth 응답 성공: provider=$provider (${elapsedSince(startTime)}ms)") }
        } catch (e: AuthException) {
            throw e
        } catch (e: Exception) {
            throw translate(provider, e, elapsedSince(startTime))
        }
    }

    private fun translate(provider: String, e: Exception, duration: Long): AuthException = when (e) {
        is HttpClientErrorException -> clientError(provider, e, duration)
        is HttpServerErrorException -> serverError(provider, e, duration)
        else -> failure(provider, e, duration)
    }

    private fun clientError(provider: String, e: HttpClientErrorException, duration: Long): AuthException {
        logger.error("$provider OAuth failed: ${e.message} (${duration}ms)")
        return when (e.statusCode.value()) {
            401 -> AuthException.oauthInvalidToken()
            403 -> AuthException.oauthAccessDenied()
            else -> AuthException.oauthUserInfoFailed()
        }
    }

    private fun serverError(provider: String, e: HttpServerErrorException, duration: Long): AuthException {
        logger.error("$provider OAuth server error: ${e.message} (${duration}ms)")
        return AuthException.oauthServerError()
    }

    private fun failure(provider: String, e: Exception, duration: Long): AuthException {
        val cause = OauthFailureCause.ofUserInfoFailure(e)
        logger.error("${failurePrefix(provider, cause)}: ${e.message} (${duration}ms) [${cause.tag}]")
        return AuthException.oauthUserInfoFailed(cause.describe(e.javaClass.simpleName), e)
    }

    private fun failurePrefix(provider: String, cause: OauthFailureCause): String = when (cause) {
        OauthFailureCause.UPSTREAM_IO -> "$provider OAuth upstream I/O error"
        OauthFailureCause.TOKEN_INVALID -> "$provider OAuth token rejected by JWT validation"
        else -> "Unexpected error during $provider OAuth"
    }

    private fun elapsedSince(startTime: Long): Long = System.currentTimeMillis() - startTime
}
