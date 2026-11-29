package com.example.mykku.auth.adapter.output.oauth.audience

import com.example.mykku.auth.adapter.output.oauth.OauthFailureCause
import com.example.mykku.auth.config.OauthAudienceProperties
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.config.OauthAudienceAsyncConfig
import com.example.mykku.member.domain.vo.SocialProvider
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.TaskExecutor
import org.springframework.http.HttpHeaders
import org.springframework.stereotype.Component
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import java.time.Duration

@Component
class OauthAudienceVerifier(
    private val properties: OauthAudienceProperties,
    private val lookup: OauthAudienceLookup,
    @param:Qualifier(OauthAudienceAsyncConfig.EXECUTOR_BEAN_NAME)
    private val observer: TaskExecutor
) : OauthAudienceGuard {

    private val log = LoggerFactory.getLogger(OauthAudienceVerifier::class.java)

    init {
        CHECKED_PROVIDERS.forEach { logMode(it, ruleFor(it)) }
    }

    override fun checkAccessToken(provider: SocialProvider, accessToken: String, userInfoStartedNanos: Long) {
        val rule = ruleFor(provider)
        if (!rule.active) return
        if (rule.enforcing) {
            enforce(provider, rule, accessToken, userInfoStartedNanos)
            return
        }
        observe(provider, rule, accessToken)
    }

    override fun checkAppleAudience(audience: Collection<String>?) {
        val rule = ruleFor(SocialProvider.APPLE)
        if (!rule.active) return
        val values = audience.orEmpty()
        if (rule.allows(values)) return
        reject(SocialProvider.APPLE, rule, Finding.notAllowed("aud=$values"), currentUserAgent())
    }

    private fun enforce(provider: SocialProvider, rule: AudienceRule, accessToken: String, startedNanos: Long) {
        val needed = properties.effectiveConnectTimeout() + properties.effectiveReadTimeout()
        val remaining = properties.enforceBudget.minusNanos(System.nanoTime() - startedNanos)
        if (remaining < needed) {
            log.warn(BUDGET_SKIPPED, provider, remaining.toMillis(), needed.toMillis())
            return
        }
        decide(provider, rule, lookup.lookup(provider, accessToken), currentUserAgent())
    }

    private fun observe(provider: SocialProvider, rule: AudienceRule, accessToken: String) {
        val userAgent = currentUserAgent()
        try {
            observer.execute { observeQuietly(provider, rule, accessToken, userAgent) }
        } catch (exception: Exception) {
            log.warn(SUBMIT_FAILED, provider, exception.javaClass.simpleName)
        }
    }

    private fun observeQuietly(provider: SocialProvider, rule: AudienceRule, accessToken: String, userAgent: String?) {
        try {
            decide(provider, rule, lookup.lookup(provider, accessToken), userAgent)
        } catch (exception: Exception) {
            log.warn(OBSERVE_FAILED, provider, exception.javaClass.simpleName)
        }
    }

    private fun decide(provider: SocialProvider, rule: AudienceRule, result: AudienceLookup, userAgent: String?) {
        when (result) {
            is AudienceLookup.Issued -> if (!rule.allows(result.claims.values)) {
                reject(provider, rule, Finding.notAllowed(describe(result.claims)), userAgent)
            }
            is AudienceLookup.TokenRejected -> reject(provider, rule, Finding.tokenRejected(result.status), userAgent)
            is AudienceLookup.Unavailable -> log.warn(LOOKUP_FAILED, provider, rule.mode, result.reason)
        }
    }

    private fun reject(provider: SocialProvider, rule: AudienceRule, finding: Finding, userAgent: String?) {
        val detail = AudienceLogValues.safe(finding.detail)
        log.warn(finding.template, provider, rule.mode, detail, AudienceLogValues.safe(userAgent))
        if (!rule.enforcing) return
        throw AuthException.oauthInvalidToken(finding.cause.describe("provider=${provider.name}"))
    }

    private fun describe(claims: Map<String, String?>): String =
        claims.entries.joinToString(", ") { (name, value) -> "$name=${value ?: ABSENT}" }

    private fun ruleFor(provider: SocialProvider): AudienceRule = when (provider) {
        SocialProvider.GOOGLE -> AudienceRule.of(properties.google.allowedClientIds, properties.google.enforce)
        SocialProvider.KAKAO -> AudienceRule.of(properties.kakao.allowedAppIds, properties.kakao.enforce)
        SocialProvider.APPLE -> AudienceRule.of(properties.apple.allowedAudiences, properties.apple.enforce)
        else -> AudienceRule.of(emptyList(), false)
    }

    private fun logMode(provider: SocialProvider, rule: AudienceRule) {
        when {
            rule.enforceIgnored -> log.warn(ENFORCE_WITHOUT_LIST, provider)
            !rule.active -> log.info(DISABLED, provider)
            else -> log.info(ACTIVE, provider, rule.mode, rule.allowed.size)
        }
    }

    private fun currentUserAgent(): String? {
        val attributes = RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes
        return attributes?.request?.getHeader(HttpHeaders.USER_AGENT)
    }

    private data class Finding(val cause: OauthFailureCause, val template: String, val detail: String) {
        companion object {
            fun notAllowed(detail: String) = Finding(OauthFailureCause.AUDIENCE_NOT_ALLOWED, NOT_ALLOWED, detail)

            fun tokenRejected(status: Int) =
                Finding(OauthFailureCause.AUDIENCE_TOKEN_REJECTED, TOKEN_REJECTED, "status=$status")
        }
    }

    companion object {
        private val CHECKED_PROVIDERS = listOf(SocialProvider.GOOGLE, SocialProvider.KAKAO, SocialProvider.APPLE)
        private const val ABSENT = "-"
        const val NOT_ALLOWED =
            "OAuth 토큰 발급 대상이 허용 목록에 없습니다: provider={}, mode={}, values={}, userAgent={}"
        const val TOKEN_REJECTED =
            "OAuth 발급 대상 확인 호출이 토큰을 무효로 응답했습니다: provider={}, mode={}, result={}, userAgent={}"
        const val LOOKUP_FAILED =
            "OAuth 발급 대상 확인 호출이 실패해 검사 없이 통과합니다: provider={}, mode={}, cause={}"
        const val BUDGET_SKIPPED = "강제 모드 합계 예산이 모자라 OAuth 발급 대상 확인 호출을 건너뛰고 통과합니다: " +
            "provider={}, remainingMillis={}, neededMillis={}"
        const val SUBMIT_FAILED = "OAuth 발급 대상 관찰 작업을 맡기지 못해 관찰 없이 진행합니다: provider={}, cause={}"
        const val OBSERVE_FAILED = "OAuth 발급 대상 관찰 작업이 실패했습니다: provider={}, cause={}"
        const val ENFORCE_WITHOUT_LIST = "OAuth 발급 대상 강제가 켜졌지만 허용 목록이 비어 있어 강제하지 않습니다: provider={}"
        const val DISABLED = "OAuth 발급 대상 허용 목록이 비어 있어 검사하지 않습니다: provider={}"
        const val ACTIVE = "OAuth 발급 대상 검사: provider={}, mode={}, allowed={}개"
    }
}
