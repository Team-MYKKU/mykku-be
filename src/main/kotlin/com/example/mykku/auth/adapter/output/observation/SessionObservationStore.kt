package com.example.mykku.auth.adapter.output.observation

import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.CredentialChanged
import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.SessionLoggedOut
import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.SessionRefreshed
import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.SessionStarted
import com.example.mykku.auth.adapter.output.observation.SessionObservationKeys.AMBIGUOUS_FAMILY
import com.example.mykku.auth.adapter.output.observation.SessionObservationKeys.FAMILY_PREFIX
import com.example.mykku.auth.adapter.output.observation.SessionObservationKeys.NO_TOKEN
import com.example.mykku.auth.adapter.output.observation.SessionObservationKeys.RECORDS
import com.example.mykku.auth.adapter.output.observation.SessionObservationKeys.family
import com.example.mykku.auth.adapter.output.observation.SessionObservationKeys.member
import com.example.mykku.auth.adapter.output.observation.SessionObservationKeys.token
import com.example.mykku.auth.config.JwtProperties
import com.example.mykku.common.redis.LimitRedisClient
import com.example.mykku.common.redis.RedisCallBudget
import org.redisson.api.RScript
import org.redisson.api.RedissonClient
import org.redisson.client.codec.StringCodec
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.CompletionStage

@Component
class SessionObservationStore(
    private val limitRedisClient: LimitRedisClient,
    private val properties: SessionObservationProperties,
    private val jwtProperties: JwtProperties
) {

    fun started(event: SessionStarted, budget: RedisCallBudget): Long? {
        val keys = listOf(RECORDS, token(event.accessHash), token(event.refreshHash), family(event.family))
        val session = listOf("${event.memberPk}", at(event), event.refreshHash, AMBIGUOUS_FAMILY)
        val values = listOf(event.family, accessTtl(), refreshTtl()) + session
        return limitRedisClient.await(budget, "observe-session-started", target(event)) {
            eval<Long>(it, SessionObservationScripts.STARTED, RScript.ReturnType.INTEGER, keys, values)
        }
    }

    fun refreshed(event: SessionRefreshed, budget: RedisCallBudget): RefreshObservation? {
        val tokens = listOf(token(event.presentedHash), token(event.accessHash), token(event.refreshHash))
        val keys = listOf(RECORDS) + tokens + member(event.memberPk)
        val ttls = listOf(accessTtl(), refreshTtl())
        val session = listOf("${event.memberPk}", at(event), event.refreshHash)
        val values = ttls + session + listOf(event.candidateFamily, FAMILY_PREFIX, AMBIGUOUS_FAMILY)
        return limitRedisClient.await(budget, "observe-session-refreshed", target(event)) {
            eval<List<Any>>(it, SessionObservationScripts.REFRESHED, RScript.ReturnType.MULTI, keys, values)
                .thenApply(RefreshObservation::of)
        }
    }

    fun loggedOut(event: SessionLoggedOut, budget: RedisCallBudget): String? {
        val accessHash = event.accessHash ?: return null
        return limitRedisClient.await(budget, "observe-session-logged-out", target(event)) {
            eval<String>(it, SessionObservationScripts.LOGGED_OUT, RScript.ReturnType.VALUE,
                listOf(token(accessHash)), listOf(FAMILY_PREFIX, at(event), AMBIGUOUS_FAMILY))
        }
    }

    fun credentialChanged(event: CredentialChanged, budget: RedisCallBudget): Long? {
        val keys = listOf(RECORDS, member(event.memberPk), event.accessHash?.let(::token) ?: NO_TOKEN)
        val values = listOf(at(event), event.change.name, refreshTtl(), AMBIGUOUS_FAMILY)
        return limitRedisClient.await(budget, "observe-credential-changed", target(event)) {
            eval<Long>(it, SessionObservationScripts.CREDENTIAL_CHANGED, RScript.ReturnType.INTEGER, keys, values)
        }
    }

    private fun <T> eval(
        redisson: RedissonClient,
        script: String,
        returnType: RScript.ReturnType,
        keys: List<Any>,
        values: List<String>
    ): CompletionStage<T> = redisson.getScript(StringCodec.INSTANCE).evalAsync(
        RScript.Mode.READ_WRITE, script, returnType, keys, *(windowArgs() + values).toTypedArray()
    )

    private fun windowArgs(): List<String> = listOf("${RECORD_WINDOW.toMillis()}", "${properties.dailyRecordLimit}")

    private fun accessTtl(): String = "${jwtProperties.accessTokenExpiration}"

    private fun refreshTtl(): String = "${jwtProperties.refreshTokenExpiration}"

    private fun target(event: SessionObservationEvent): String = "memberPk=${event.memberPk}"

    private fun at(event: SessionObservationEvent): String = "${event.occurredAt}"

    private companion object {
        val RECORD_WINDOW: Duration = Duration.ofHours(24)
    }
}
