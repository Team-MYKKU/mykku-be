package com.example.mykku.auth.adapter.output.oauth.audience

import ch.qos.logback.classic.Level
import com.example.mykku.auth.adapter.output.oauth.OauthFailureCause
import com.example.mykku.auth.config.OauthAudienceProperties
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.core.task.TaskExecutor
import org.springframework.core.task.TaskRejectedException
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import java.time.Duration

@DisplayName("OAuth 발급 대상 검사 판정 - 빈 목록은 검사 없음, 관찰은 요청 밖·예외 없음, 강제는 목록 밖만 AU203·장애 fail-open·예산 (SEC-02)")
class OauthAudienceVerifierTest {

    private val properties = OauthAudienceProperties()
    private val lookup = mock<OauthAudienceLookup>()
    private val executor = RecordingExecutor()

    @AfterEach
    fun clearRequestContext() {
        RequestContextHolder.resetRequestAttributes()
    }

    @Test
    fun `실제 기본값(빈 목록·enforce false) 그대로면 확인 호출·관찰 작업·Apple 비교 로그 없이 통과한다`() {
        val verifier = verifier()

        val warnings = warningsOf {
            verifier.checkAccessToken(SocialProvider.GOOGLE, TOKEN, System.nanoTime())
            verifier.checkAccessToken(SocialProvider.KAKAO, TOKEN, System.nanoTime())
            verifier.checkAppleAudience(setOf(OTHER))
            verifier.checkAppleAudience(null)
        }

        verifyNoInteractions(lookup)
        assertThat(executor.tasks).isEmpty()
        assertThat(warnings).isEmpty()
    }

    @Test
    fun `목록이 비면 enforce를 켜도 확인 호출·관찰 작업·Apple 비교 로그 없이 통과한다`() {
        properties.google.enforce = true
        properties.kakao.enforce = true
        properties.apple.enforce = true
        val verifier = verifier()

        val warnings = warningsOf {
            verifier.checkAccessToken(SocialProvider.GOOGLE, TOKEN, System.nanoTime())
            verifier.checkAccessToken(SocialProvider.KAKAO, TOKEN, System.nanoTime())
            verifier.checkAppleAudience(setOf(OTHER))
        }

        verifyNoInteractions(lookup)
        assertThat(executor.tasks).isEmpty()
        assertThat(warnings).isEmpty()
    }

    @Test
    fun `공백만 있는 목록 값은 버리고 앞뒤 공백을 지운 값으로 비교한다`() {
        properties.google.allowedClientIds = listOf("  ", "")
        properties.kakao.allowedAppIds = listOf("  $ALLOWED  ")
        properties.kakao.enforce = true
        whenever(lookup.lookup(any(), any())).thenReturn(issued("app_id" to ALLOWED))
        val verifier = verifier()

        verifier.checkAccessToken(SocialProvider.GOOGLE, TOKEN, System.nanoTime())
        verifier.checkAccessToken(SocialProvider.KAKAO, TOKEN, System.nanoTime())

        verify(lookup, times(1)).lookup(SocialProvider.KAKAO, TOKEN)
        verify(lookup, never()).lookup(SocialProvider.GOOGLE, TOKEN)
        assertThat(executor.tasks).isEmpty()
    }

    @Test
    fun `기동 때 빈 목록은 INFO, 빈 목록인데 enforce면 WARN, 목록이 있으면 모드와 개수를 한 줄씩 남긴다`() {
        properties.google.enforce = true
        properties.kakao.allowedAppIds = listOf(ALLOWED)
        properties.apple.allowedAudiences = listOf(ALLOWED, OTHER)
        properties.apple.enforce = true

        val (infos, warnings) = LogCapture(OauthAudienceVerifier::class.java).use { capture ->
            verifier()
            capture.messages(Level.INFO) to capture.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("OAuth 발급 대상 강제가 켜졌지만 허용 목록이 비어 있어 강제하지 않습니다: provider=GOOGLE")
        assertThat(infos).containsExactly(
            "OAuth 발급 대상 검사: provider=KAKAO, mode=OBSERVE, allowed=1개",
            "OAuth 발급 대상 검사: provider=APPLE, mode=ENFORCE, allowed=2개"
        )
    }

    @Test
    fun `관찰 모드는 요청 스레드에서 확인 호출을 하지 않고 작업 하나만 맡긴다`() {
        properties.google.allowedClientIds = listOf(ALLOWED)
        whenever(lookup.lookup(any(), any())).thenReturn(issued("aud" to ALLOWED, "azp" to ALLOWED))
        val verifier = verifier()

        verifier.checkAccessToken(SocialProvider.GOOGLE, TOKEN, System.nanoTime())

        verifyNoInteractions(lookup)
        assertThat(executor.tasks).hasSize(1)
        executor.runAll()
        verify(lookup, times(1)).lookup(SocialProvider.GOOGLE, TOKEN)
    }

    @Test
    fun `관찰 모드의 목록 밖 값·토큰 무효·확인 불가는 작업 안에서 WARN만 남기고 예외를 내지 않는다`() {
        properties.google.allowedClientIds = listOf(ALLOWED)
        val results = listOf(issued("aud" to OTHER, "azp" to null), REJECTED_400, UNAVAILABLE_503)
        whenever(lookup.lookup(any(), any())).thenReturn(results[0], results[1], results[2])
        val verifier = verifier()

        val warnings = warningsOf {
            repeat(3) { verifier.checkGoogle(System.nanoTime()) }
            assertThatCode { executor.runAll() }.doesNotThrowAnyException()
        }

        assertThat(warnings).hasSize(3).allMatch { it.contains("mode=OBSERVE") }.noneMatch { it.contains(TOKEN) }
        assertThat(warnings[0]).contains("values=aud=$OTHER, azp=-")
        assertThat(warnings[1]).contains("result=status=400")
        assertThat(warnings[2]).contains("cause=HTTP_503")
    }

    @Test
    fun `관찰 작업 안에서 확인 호출이 예외를 던져도 삼키고 WARN만 남긴다`() {
        properties.google.allowedClientIds = listOf(ALLOWED)
        whenever(lookup.lookup(any(), any())).thenThrow(IllegalStateException("boom"))
        val verifier = verifier()

        val warnings = warningsOf {
            verifier.checkGoogle(System.nanoTime())
            assertThatCode { executor.runAll() }.doesNotThrowAnyException()
        }

        assertThat(warnings.single()).contains("관찰 작업이 실패했습니다", "cause=IllegalStateException")
    }

    @Test
    fun `관찰 작업을 맡기지 못해도 요청 쪽으로 예외가 새지 않는다`() {
        properties.kakao.allowedAppIds = listOf(ALLOWED)
        executor.rejectWith = TaskRejectedException("saturated")
        val verifier = verifier()

        val warnings = warningsOf {
            assertThatCode { verifier.checkAccessToken(SocialProvider.KAKAO, TOKEN, System.nanoTime()) }
                .doesNotThrowAnyException()
        }

        assertThat(warnings.single()).contains("맡기지 못해", "provider=KAKAO", "cause=TaskRejectedException")
        verifyNoInteractions(lookup)
    }

    @Test
    fun `강제 모드는 aud나 azp 하나라도 허용되면 통과하고 둘 다 목록 밖이면 원인 태그를 단 AU203이다`() {
        properties.google.allowedClientIds = listOf(ALLOWED)
        properties.google.enforce = true
        whenever(lookup.lookup(any(), any()))
            .thenReturn(issued("aud" to OTHER, "azp" to ALLOWED), issued("aud" to ALLOWED, "azp" to OTHER))
            .thenReturn(issued("aud" to OTHER, "azp" to OTHER))
        val verifier = verifier()

        repeat(2) { verifier.checkAccessToken(SocialProvider.GOOGLE, TOKEN, System.nanoTime()) }
        val rejected = assertThrows<AuthException> { verifier.checkGoogle(System.nanoTime()) }

        assertThat(rejected.errorCode).isEqualTo(AuthErrorCode.OAUTH_INVALID_TOKEN)
        assertThat(rejected.message).contains(OauthFailureCause.AUDIENCE_NOT_ALLOWED.tag, "provider=GOOGLE")
        assertThat(rejected.message).doesNotContain(TOKEN)
        assertThat(executor.tasks).isEmpty()
    }

    @Test
    fun `강제 모드에서 확인 호출이 토큰을 무효로 보면 AU203이고 확인 불가는 WARN만 남기고 통과한다`() {
        properties.kakao.allowedAppIds = listOf(ALLOWED)
        properties.kakao.enforce = true
        whenever(lookup.lookup(any(), any()))
            .thenReturn(AudienceLookup.TokenRejected(401), AudienceLookup.Unavailable("ResourceAccessException"))
        val verifier = verifier()

        val rejected = assertThrows<AuthException> { verifier.checkKakao() }
        val warnings = warningsOf { verifier.checkKakao() }

        assertThat(rejected.errorCode).isEqualTo(AuthErrorCode.OAUTH_INVALID_TOKEN)
        assertThat(rejected.message).contains(OauthFailureCause.AUDIENCE_TOKEN_REJECTED.tag)
        assertThat(warnings.single()).contains("mode=ENFORCE", "cause=ResourceAccessException")
    }

    @Test
    fun `강제 모드는 userinfo 직전부터 남은 예산이 연결과 읽기 타임아웃 합보다 작으면 확인 호출 없이 통과한다`() {
        properties.google.allowedClientIds = listOf(ALLOWED)
        properties.google.enforce = true
        whenever(lookup.lookup(any(), any())).thenReturn(issued("aud" to OTHER, "azp" to OTHER))
        val verifier = verifier()

        val warnings = warningsOf { verifier.checkGoogle(startedAgo(Duration.ofSeconds(43))) }
        verify(lookup, never()).lookup(any(), any())
        assertThrows<AuthException> { verifier.checkGoogle(startedAgo(Duration.ofSeconds(41))) }

        assertThat(warnings.single()).contains("예산이 모자라", "provider=GOOGLE", "neededMillis=8000")
        verify(lookup, times(1)).lookup(SocialProvider.GOOGLE, TOKEN)
    }

    @Test
    fun `Apple aud는 하나라도 허용되면 통과하고, 목록 밖·없음·빈 값은 관찰이면 WARN만, 강제면 AU203이다`() {
        properties.apple.allowedAudiences = listOf(ALLOWED)
        val verifier = verifier()

        val observed = warningsOf { listOf(setOf(OTHER), null, emptySet()).forEach { verifier.checkAppleAudience(it) } }
        properties.apple.enforce = true
        verifier.checkAppleAudience(setOf(OTHER, ALLOWED))
        val rejected = listOf(setOf(OTHER), null, emptySet()).map { aud ->
            assertThrows<AuthException> { verifier.checkAppleAudience(aud) }.errorCode
        }

        assertThat(observed).hasSize(3).allMatch { it.contains("provider=APPLE") && it.contains("mode=OBSERVE") }
        assertThat(observed[0]).contains("values=aud=[$OTHER]")
        assertThat(rejected).containsOnly(AuthErrorCode.OAUTH_INVALID_TOKEN)
        verifyNoInteractions(lookup)
    }

    @Test
    fun `User-Agent는 요청 컨텍스트에서 읽고 제어 문자를 바꾸고 200자로 잘라 남기며 요청이 없으면 -로 남긴다`() {
        properties.apple.allowedAudiences = listOf(ALLOWED)
        val verifier = verifier()

        val withoutRequest = warningsOf { verifier.checkAppleAudience(setOf(OTHER)) }
        useUserAgent("MyKKU/2.4.0\r\nX-Injected: yes" + "a".repeat(300))
        val withRequest = warningsOf { verifier.checkAppleAudience(setOf(OTHER)) }

        assertThat(withoutRequest.single()).endsWith("userAgent=-")
        val logged = withRequest.single().substringAfter("userAgent=")
        assertThat(logged).startsWith("MyKKU/2.4.0__X-Injected: yes").hasSize(200).doesNotContain("\r", "\n")
    }

    private fun verifier(): OauthAudienceVerifier = OauthAudienceVerifier(properties, lookup, executor)

    private fun OauthAudienceVerifier.checkGoogle(startedNanos: Long) =
        checkAccessToken(SocialProvider.GOOGLE, TOKEN, startedNanos)

    private fun OauthAudienceVerifier.checkKakao() = checkAccessToken(SocialProvider.KAKAO, TOKEN, System.nanoTime())

    private fun warningsOf(block: () -> Unit): List<String> = LogCapture(OauthAudienceVerifier::class.java).use {
        block()
        it.messages(Level.WARN)
    }

    private fun useUserAgent(userAgent: String) {
        val request = MockHttpServletRequest().apply { addHeader("User-Agent", userAgent) }
        RequestContextHolder.setRequestAttributes(ServletRequestAttributes(request))
    }

    private fun startedAgo(elapsed: Duration): Long = System.nanoTime() - elapsed.toNanos()

    private fun issued(vararg claims: Pair<String, String?>): AudienceLookup = AudienceLookup.Issued(mapOf(*claims))

    private class RecordingExecutor : TaskExecutor {
        val tasks = mutableListOf<Runnable>()
        var rejectWith: RuntimeException? = null

        override fun execute(task: Runnable) {
            rejectWith?.let { throw it }
            tasks.add(task)
        }

        fun runAll() {
            val pending = tasks.toList()
            tasks.clear()
            pending.forEach { it.run() }
        }
    }

    private companion object {
        val REJECTED_400 = AudienceLookup.TokenRejected(400)
        val UNAVAILABLE_503 = AudienceLookup.Unavailable("HTTP_503")
        const val TOKEN = "provider-access-token"
        const val ALLOWED = "allowed-client"
        const val OTHER = "other-client"
    }
}
