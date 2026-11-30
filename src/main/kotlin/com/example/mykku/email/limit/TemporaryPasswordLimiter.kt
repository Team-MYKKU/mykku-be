package com.example.mykku.email.limit

import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.common.redis.RedisCallBudget
import com.example.mykku.email.util.EmailMasking
import org.redisson.api.RScript
import org.redisson.client.codec.StringCodec
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.Duration
import java.util.UUID

@Component
class TemporaryPasswordLimiter(
    private val limitRedisClient: LimitRedisClient,
    private val properties: EmailAuthLimitProperties,
    private val clock: Clock
) {

    fun reserve(memberPk: Long, email: String, budget: RedisCallBudget): TemporaryPasswordReservation {
        val enforced = properties.enforce
        val key = EmailLimitKeys.ofMember(KIND, memberPk)
        val entry = UUID.randomUUID().toString()
        val target = "memberPk=$memberPk email=${EmailMasking.mask(email)}"
        val result = limitRedisClient.await(budget, "reserve-temporary-password", target) { redisson ->
            redisson.getScript(StringCodec.INSTANCE).evalAsync<Long>(
                RScript.Mode.READ_WRITE, RESERVE, RScript.ReturnType.INTEGER, listOf<Any>(key), *arguments(entry)
            )
        }
        if (result != LIMITED) {
            return TemporaryPasswordReservation(key, entry, target, reserved = result == RESERVED, skipsIssue = false)
        }
        LimitDecisionLog.reached(TEMPORARY_PASSWORDS, target, enforced)
        return TemporaryPasswordReservation(key, entry, target, reserved = false, skipsIssue = enforced)
    }

    fun release(reservation: TemporaryPasswordReservation, budget: RedisCallBudget) {
        if (!reservation.reserved) {
            return
        }
        limitRedisClient.await(budget, "release-temporary-password", reservation.target) {
            it.getScoredSortedSet<String>(reservation.key, StringCodec.INSTANCE).removeAsync(reservation.entry)
        }
    }

    private fun arguments(entry: String): Array<String> {
        val now = clock.millis()
        return arrayOf(
            now.toString(),
            (now - DAY.toMillis()).toString(),
            (now - TEN_MINUTES.toMillis()).toString(),
            properties.temporaryPasswordsPerTenMinutes.toString(),
            properties.temporaryPasswordsPerDay.toString(),
            entry,
            DAY.toMillis().toString()
        )
    }

    private companion object {
        const val KIND = "temporary-password"
        const val TEMPORARY_PASSWORDS = "temporary-passwords-per-ten-minutes-or-day"
        const val RESERVED = 1L
        const val LIMITED = 0L
        val TEN_MINUTES: Duration = Duration.ofMinutes(10)
        val DAY: Duration = Duration.ofHours(24)
        val RESERVE = """
            redis.call('zremrangebyscore', KEYS[1], '-inf', ARGV[2])
            local recent = redis.call('zcount', KEYS[1], '(' .. ARGV[3], '+inf')
            local daily = redis.call('zcard', KEYS[1])
            local limited = recent >= tonumber(ARGV[4]) or daily >= tonumber(ARGV[5])
            if not limited then
              redis.call('zadd', KEYS[1], ARGV[1], ARGV[6])
              redis.call('pexpire', KEYS[1], ARGV[7])
            end
            if redis.call('pttl', KEYS[1]) == -1 then redis.call('pexpire', KEYS[1], ARGV[7]) end
            if limited then return 0 end
            return 1
        """.trimIndent()
    }
}
