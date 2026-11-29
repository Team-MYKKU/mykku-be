package com.example.mykku.email.signup

import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.common.redis.RedisCallBudget
import com.example.mykku.email.util.EmailMasking
import org.redisson.api.RScript
import org.redisson.client.codec.StringCodec
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Locale

@Component
class SignupVerificationMarker(
    private val limitRedisClient: LimitRedisClient,
    private val properties: SignupMarkerProperties,
    private val applicationEventPublisher: ApplicationEventPublisher,
    private val clock: Clock
) {

    private val log = LoggerFactory.getLogger(SignupVerificationMarker::class.java)

    fun mark(email: String, budget: RedisCallBudget) {
        if (!properties.enabled) {
            return
        }
        val stored = "${clock.millis()}$SEPARATOR$email"
        limitRedisClient.await(budget, MARK, EmailMasking.mask(email)) {
            it.getScript(StringCodec.INSTANCE).evalAsync<Long>(
                RScript.Mode.READ_WRITE,
                MARK_KEEPING_FIRST,
                RScript.ReturnType.INTEGER,
                listOf<Any>(keyOf(email)),
                stored,
                properties.ttl.toMillis().toString()
            )
        }
    }

    fun signedUp(email: String) {
        if (properties.enabled) {
            applicationEventPublisher.publishEvent(EmailSignupCommitted(email, clock.instant()))
        }
    }

    fun check(email: String, signedUpAt: Instant, userAgent: String) {
        val masked = EmailMasking.mask(email)
        when (val marker = consume(email, signedUpAt)) {
            is SignupMarker.Present -> log.info(PRESENT, marker.original == email, masked, userAgent)
            SignupMarker.Absent -> log.warn(ABSENT, masked, userAgent)
            SignupMarker.Unknown -> log.warn(UNKNOWN, masked, userAgent)
        }
    }

    private fun consume(email: String, signedUpAt: Instant): SignupMarker =
        limitRedisClient.await(RedisCallBudget.of(CHECK_BUDGET), CONSUME, EmailMasking.mask(email)) { redisson ->
            redisson.getBucket<String>(keyOf(email), StringCodec.INSTANCE).getAndDeleteAsync()
                .thenApply { markerOf(it, signedUpAt) }
        } ?: SignupMarker.Unknown

    private fun markerOf(stored: String?, signedUpAt: Instant): SignupMarker {
        stored ?: return SignupMarker.Absent
        val (verifiedAt, original) = parse(stored)
        return if (verifiedAt.isAfter(signedUpAt)) SignupMarker.Absent else SignupMarker.Present(original)
    }

    private fun parse(stored: String): Pair<Instant, String> {
        val separator = stored.indexOf(SEPARATOR)
        val millis = stored.takeIf { separator > 0 }?.substring(0, separator)?.toLongOrNull()
            ?: return Instant.EPOCH to stored
        return Instant.ofEpochMilli(millis) to stored.substring(separator + 1)
    }

    companion object {
        const val KEY_PREFIX = "email-auth:signup-verified:"

        private const val SEPARATOR = ' '
        private const val MARK = "mark-signup-verified"
        private const val CONSUME = "consume-signup-verified"
        private val CHECK_BUDGET: Duration = Duration.ofSeconds(1)
        private val MARK_KEEPING_FIRST = """
            if redis.call('exists', KEYS[1]) == 0 then
              redis.call('set', KEYS[1], ARGV[1], 'PX', ARGV[2])
            else
              redis.call('pexpire', KEYS[1], ARGV[2])
            end
            return 1
        """.trimIndent()
        private const val PRESENT =
            "이메일 가입의 가입 검증 표식을 확인하고 지웠습니다: marker=present, sameOriginal={}, email={}, userAgent={}"
        private const val ABSENT =
            "가입 검증 표식 없이 이메일 가입이 끝났습니다(관측만, 가입은 그대로): " +
                "marker=absent, sameOriginal=-, email={}, userAgent={}"
        private const val UNKNOWN =
            "가입 검증 표식을 확인하지 못했습니다(표식 없음과 다름, 가입은 그대로): marker=unknown, email={}, userAgent={}"

        fun keyOf(email: String): String = KEY_PREFIX + email.lowercase(Locale.ROOT)
    }
}
