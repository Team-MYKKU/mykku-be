package com.example.mykku.auth.adapter.output.observation

import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.CredentialChanged
import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.SessionLoggedOut
import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.SessionRefreshed
import com.example.mykku.auth.adapter.output.observation.SessionObservationEvent.SessionStarted
import com.example.mykku.common.redis.RedisCallBudget
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.time.Duration

@Component
class SessionObservationRecorder(
    private val store: SessionObservationStore,
    private val properties: SessionObservationProperties
) {

    private val log = LoggerFactory.getLogger(SessionObservationRecorder::class.java)

    fun record(event: SessionObservationEvent, userAgent: String) {
        val budget = RedisCallBudget.of(TASK_BUDGET)
        when (event) {
            is SessionStarted -> noteRecords(store.started(event, budget))
            is SessionRefreshed -> store.refreshed(event, budget)?.let { judge(event, it, userAgent) }
            is SessionLoggedOut -> store.loggedOut(event, budget)
            is CredentialChanged -> noteRecords(store.credentialChanged(event, budget))
        }
    }

    private fun judge(event: SessionRefreshed, observed: RefreshObservation, userAgent: String) {
        val now = event.occurredAt
        noteRecords(observed.records)
        val family = observed.family.take(FAMILY_SHOWN)
        val fields = arrayOf<Any?>(event.memberPk, family, observed.ageSeconds(now) ?: UNKNOWN, userAgent)
        if (!observed.tracked) {
            log.info(if (observed.ambiguous) AMBIGUOUS else UNTRACKED, *fields)
            return
        }
        val reuseFields = arrayOf(observed.sinceRotationMillis(now) ?: UNKNOWN, *fields)
        warnIf(observed.rotatedAway(event.presentedHash), REUSED, reuseFields)
        warnIf(observed.refreshedAfterLogout(), AFTER_LOGOUT, fields)
        val changeFields = arrayOf(observed.change, *fields)
        warnIf(observed.startedBeforeOtherCredentialChange(), AFTER_CREDENTIAL_CHANGE, changeFields)
        warnIf(observed.olderThan(now, properties.assumedMaxSessionAge), OVER_MAX_AGE, fields)
    }

    private fun warnIf(condition: Boolean, message: String, fields: Array<Any?>) {
        if (condition) {
            log.warn(message, *fields)
        }
    }

    private fun noteRecords(records: Long?) {
        if (records == properties.dailyRecordLimit + 1) {
            log.warn(LIMIT_REACHED, properties.dailyRecordLimit)
        }
    }

    private companion object {
        const val FAMILY_SHOWN = 8
        const val UNKNOWN = "-"
        val TASK_BUDGET: Duration = Duration.ofSeconds(1)
        const val FIELDS = "memberPk={}, family={}, sessionAgeSeconds={}, userAgent={}"
        const val UNTRACKED = "관측 기록이 없는 리프레시 토큰으로 갱신했습니다(배포 전 발급·기록 생략·만료, 새 패밀리로 기록): $FIELDS"
        const val AMBIGUOUS =
            "같은 회원에게 같은 초에 같은 토큰이 여러 세션으로 발급돼 어느 세션의 갱신인지 정하지 않았습니다" +
                "(관측만, 새 패밀리로 기록): $FIELDS"
        const val REUSED = "회전된 리프레시 토큰이 다시 쓰였습니다(관측만, 갱신은 그대로): sinceRotationMillis={}, $FIELDS"
        const val AFTER_LOGOUT = "로그아웃한 세션의 토큰으로 갱신했습니다(관측만, 갱신은 그대로): $FIELDS"
        const val AFTER_CREDENTIAL_CHANGE =
            "자격 증명 변경 전에 시작된 다른 세션이 변경 뒤 갱신했습니다(관측만, 갱신은 그대로): change={}, $FIELDS"
        const val OVER_MAX_AGE = "가정한 최대 세션 수명을 넘긴 세션이 갱신했습니다(관측만, 갱신은 그대로): $FIELDS"
        const val LIMIT_REACHED = "세션 관측 기록이 24시간 상한에 닿아 이 창이 끝날 때까지 새 기록을 건너뜁니다: limit={}"
    }
}
