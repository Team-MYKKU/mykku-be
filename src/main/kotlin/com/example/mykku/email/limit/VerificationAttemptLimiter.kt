package com.example.mykku.email.limit

import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.common.redis.RedisCallBudget
import com.example.mykku.email.tool.RedisVerificationCodeManager
import org.redisson.api.RScript
import org.redisson.client.codec.StringCodec
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class VerificationAttemptLimiter(
    private val limitRedisClient: LimitRedisClient,
    private val properties: EmailAuthLimitProperties
) {

    fun begin(subject: VerificationSubject, savedCode: String, budget: RedisCallBudget): VerificationAttempt {
        val counts = recordAttempt(subject, budget)
        val attempts = counts?.first
        val failures = counts?.second
        val overAttempts = attempts != null && attempts > properties.codeAttempts
        val overFailures = failures != null && failures >= properties.codeFailuresPerDay
        val overLimit = overAttempts || overFailures
        val attempt = VerificationAttempt(subject, savedCode, attempts, overLimit, properties.enforce)
        if (attempt.overLimit) {
            reached(if (overAttempts) CODE_ATTEMPTS else CODE_FAILURES_PER_DAY, attempt, budget)
        }
        return attempt
    }

    fun fail(attempt: VerificationAttempt, budget: RedisCallBudget) {
        val failures = recordFailure(attempt.subject, budget)
        if (attempt.overLimit) {
            return
        }
        val lastAttempt = attempt.attempts != null && attempt.attempts >= properties.codeAttempts
        val dailyLimit = failures != null && failures >= properties.codeFailuresPerDay
        if (lastAttempt || dailyLimit) {
            reached(if (lastAttempt) CODE_ATTEMPTS else CODE_FAILURES_PER_DAY, attempt, budget)
        }
    }

    fun succeed(attempt: VerificationAttempt, budget: RedisCallBudget) {
        reset(attempt.subject, budget)
    }

    fun reset(subject: VerificationSubject, budget: RedisCallBudget) {
        limitRedisClient.await(budget, "reset-attempts", subject.label) { it.keys.deleteAsync(subject.key(ATTEMPT)) }
    }

    private fun reached(limit: String, attempt: VerificationAttempt, budget: RedisCallBudget) {
        LimitDecisionLog.reached(limit, attempt.subject.label, attempt.enforced)
        if (attempt.enforced) {
            discard(attempt, budget)
        }
    }

    private fun discard(attempt: VerificationAttempt, budget: RedisCallBudget) {
        val codeKey = RedisVerificationCodeManager.keyOf(attempt.subject.email, attempt.subject.purpose.name)
        limitRedisClient.await(budget, "discard-code", attempt.subject.label) {
            it.getBucket<String>(codeKey).compareAndSetAsync(attempt.savedCode, null)
        }
    }

    private fun recordAttempt(subject: VerificationSubject, budget: RedisCallBudget): Pair<Long, Long>? =
        limitRedisClient.await(budget, "record-attempt", subject.label) { redisson ->
            redisson.getScript(StringCodec.INSTANCE).evalAsync<List<Any>>(
                RScript.Mode.READ_WRITE,
                RECORD_ATTEMPT,
                RScript.ReturnType.MULTI,
                listOf<Any>(subject.key(ATTEMPT), subject.key(FAILURE)),
                ATTEMPT_WINDOW.toMillis().toString(),
                DAY.toMillis().toString()
            ).thenApply { counts -> (counts[0] as Number).toLong() to (counts[1] as Number).toLong() }
        }

    private fun recordFailure(subject: VerificationSubject, budget: RedisCallBudget): Long? =
        limitRedisClient.await(budget, "record-failure", subject.label) { redisson ->
            redisson.getScript(StringCodec.INSTANCE).evalAsync<Long>(
                RScript.Mode.READ_WRITE,
                RECORD_FAILURE,
                RScript.ReturnType.INTEGER,
                listOf<Any>(subject.key(FAILURE)),
                DAY.toMillis().toString()
            )
        }

    private companion object {
        const val ATTEMPT = "attempt"
        const val FAILURE = "failure"
        const val CODE_ATTEMPTS = "code-attempts"
        const val CODE_FAILURES_PER_DAY = "code-failures-per-day"
        val ATTEMPT_WINDOW: Duration = Duration.ofMinutes(10)
        val DAY: Duration = Duration.ofHours(24)
        val RECORD_ATTEMPT = """
            local attempts = redis.call('incr', KEYS[1])
            if redis.call('pttl', KEYS[1]) < 0 then redis.call('pexpire', KEYS[1], ARGV[1]) end
            if redis.call('pttl', KEYS[2]) == -1 then redis.call('pexpire', KEYS[2], ARGV[2]) end
            local failures = tonumber(redis.call('get', KEYS[2]) or '0')
            return {attempts, failures}
        """.trimIndent()
        val RECORD_FAILURE = """
            local failures = redis.call('incr', KEYS[1])
            if redis.call('pttl', KEYS[1]) < 0 then redis.call('pexpire', KEYS[1], ARGV[1]) end
            return failures
        """.trimIndent()
    }
}
