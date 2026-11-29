package com.example.mykku.email.limit

import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.common.redis.RedisCallBudget
import org.redisson.api.RScript
import org.redisson.client.codec.StringCodec
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class VerificationSendLimiter(
    private val limitRedisClient: LimitRedisClient,
    private val properties: EmailAuthLimitProperties
) {

    fun reserve(subject: VerificationSubject, budget: RedisCallBudget): SendReservation {
        val enforced = properties.enforce
        val result = limitRedisClient.await(budget, "reserve-send", subject.label) { redisson ->
            redisson.getScript(StringCodec.INSTANCE).evalAsync<Long>(
                RScript.Mode.READ_WRITE,
                RESERVE_AND_RESET_ATTEMPTS,
                RScript.ReturnType.INTEGER,
                keysOf(subject) + subject.attemptKey(),
                properties.sendsPerHour.toString(),
                properties.sendsPerDay.toString(),
                HOUR.toMillis().toString(),
                DAY.toMillis().toString()
            )
        }
        return toReservation(subject, result, enforced)
    }

    fun release(reservation: SendReservation, budget: RedisCallBudget) {
        if (!reservation.reserved) {
            return
        }
        limitRedisClient.await(budget, "release-send", reservation.subject.label) { redisson ->
            redisson.getScript(StringCodec.INSTANCE).evalAsync<Long>(
                RScript.Mode.READ_WRITE,
                RELEASE,
                RScript.ReturnType.INTEGER,
                keysOf(reservation.subject)
            )
        }
    }

    private fun toReservation(subject: VerificationSubject, result: Long?, enforced: Boolean): SendReservation {
        if (result != LIMITED) {
            return SendReservation(subject, reserved = result == RESERVED, skipsSend = false)
        }
        LimitDecisionLog.reached(SENDS, subject.label, enforced)
        return SendReservation(subject, reserved = false, skipsSend = enforced)
    }

    private fun keysOf(subject: VerificationSubject): List<Any> = listOf(subject.key(SEND_HOUR), subject.key(SEND_DAY))

    private companion object {
        const val SEND_HOUR = "send-hour"
        const val SEND_DAY = "send-day"
        const val SENDS = "sends-per-hour-or-day"
        const val RESERVED = 1L
        const val LIMITED = 0L
        val HOUR: Duration = Duration.ofHours(1)
        val DAY: Duration = Duration.ofHours(24)
        val RESERVE_AND_RESET_ATTEMPTS = """
            local hour = tonumber(redis.call('get', KEYS[1]) or '0')
            local day = tonumber(redis.call('get', KEYS[2]) or '0')
            local limited = hour >= tonumber(ARGV[1]) or day >= tonumber(ARGV[2])
            for i = 1, 2 do
              if not limited then redis.call('incr', KEYS[i]) end
              if redis.call('pttl', KEYS[i]) == -1 then redis.call('pexpire', KEYS[i], ARGV[i + 2]) end
            end
            if limited then return 0 end
            redis.call('del', KEYS[3])
            return 1
        """.trimIndent()
        val RELEASE = """
            for i = 1, #KEYS do
              local sent = tonumber(redis.call('get', KEYS[i]) or '0')
              if sent > 1 then redis.call('decr', KEYS[i]) elseif sent == 1 then redis.call('del', KEYS[i]) end
            end
            return 1
        """.trimIndent()
    }
}
