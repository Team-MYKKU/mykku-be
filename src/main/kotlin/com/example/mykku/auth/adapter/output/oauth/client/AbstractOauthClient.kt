package com.example.mykku.auth.adapter.output.oauth.client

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
            val result = block()
            val duration = System.currentTimeMillis() - startTime
            logger.info("OAuth 응답 성공: provider=$provider (${duration}ms)")
            result
        } catch (e: HttpClientErrorException) {
            val duration = System.currentTimeMillis() - startTime
            logger.error("$provider OAuth failed: ${e.message} (${duration}ms)")
            when (e.statusCode.value()) {
                401 -> throw AuthException.oauthInvalidToken()
                403 -> throw AuthException.oauthAccessDenied()
                else -> throw AuthException.oauthUserInfoFailed()
            }
        } catch (e: HttpServerErrorException) {
            val duration = System.currentTimeMillis() - startTime
            logger.error("$provider OAuth server error: ${e.message} (${duration}ms)")
            throw AuthException.oauthServerError()
        } catch (e: AuthException) {
            throw e
        } catch (e: Exception) {
            val duration = System.currentTimeMillis() - startTime
            logger.error("Unexpected error during $provider OAuth: ${e.message} (${duration}ms)")
            throw AuthException.oauthUserInfoFailed()
        }
    }
}
