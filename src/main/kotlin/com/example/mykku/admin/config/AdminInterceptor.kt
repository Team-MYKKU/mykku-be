package com.example.mykku.admin.config

import com.example.mykku.admin.exception.AdminException
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.servlet.HandlerInterceptor
import java.security.MessageDigest

@Component
class AdminInterceptor(
    @Value("\${admin.token}")
    private val adminToken: String,
    private val properties: AdminSecurityProperties
) : HandlerInterceptor {

    private val log = LoggerFactory.getLogger(AdminInterceptor::class.java)

    init {
        warnIfWeak()
    }

    companion object {
        private const val ADMIN_SESSION_KEY = "ADMIN_AUTHENTICATED"
        private const val ADMIN_API_PREFIX = "/admin/api/"
        const val MIN_TOKEN_LENGTH = 32
        const val BLANK_TOKEN_LOG =
            "admin.token 설정이 비어 있습니다. 어떤 토큰으로도 관리자 로그인이 되지 않습니다(기동은 계속합니다)"
        const val CROSS_ORIGIN_LOG =
            "교차 출처 어드민 쓰기 요청을 미인증과 같이 처리합니다(세션은 그대로): method={}, uri={}"
        const val SHORT_TOKEN_LOG =
            "admin.token 설정이 권장 길이보다 짧습니다: length={}, minimum={} (기동은 계속합니다)"
    }

    override fun preHandle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        handler: Any
    ): Boolean {
        val session = request.getSession(false)
        val isAuthenticated = session?.getAttribute(ADMIN_SESSION_KEY) as? Boolean ?: false

        if (isAuthenticated && !rejectsCrossOrigin(request)) {
            return true
        }
        if (request.requestURI.startsWith(ADMIN_API_PREFIX)) {
            throw AdminException.unauthorized()
        }
        response.sendRedirect("/admin/login")
        return false
    }

    fun authenticate(
        token: String,
        request: HttpServletRequest
    ): Boolean {
        if (token.isBlank() || adminToken.isBlank()) {
            return false
        }
        if (!MessageDigest.isEqual(token.toByteArray(), adminToken.toByteArray())) {
            return false
        }

        val session = request.getSession(true)
        request.changeSessionId()
        session.setAttribute(ADMIN_SESSION_KEY, true)
        session.maxInactiveInterval = 3600

        return true
    }

    private fun rejectsCrossOrigin(request: HttpServletRequest): Boolean {
        val guard = properties.crossOriginGuard
        if (!guard.enabled || !AdminRequestOrigin.isCrossOriginWrite(request, properties.allowedOrigin)) {
            return false
        }
        log.warn(CROSS_ORIGIN_LOG, request.method, request.requestURI)
        return true
    }

    fun logout(request: HttpServletRequest) {
        request.getSession(false)?.invalidate()
    }

    private fun warnIfWeak() {
        if (adminToken.isBlank()) {
            log.error(BLANK_TOKEN_LOG)
            return
        }
        if (adminToken.length < MIN_TOKEN_LENGTH) {
            log.error(SHORT_TOKEN_LOG, adminToken.length, MIN_TOKEN_LENGTH)
        }
    }
}
