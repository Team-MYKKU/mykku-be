package com.example.mykku.achievement

import ch.qos.logback.classic.Level
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.achievement.support.ProductionTitleAwardExecutor
import com.example.mykku.achievement.support.TitleAwardRecoveryTestSupport
import com.example.mykku.config.TitleAwardAsyncConfig
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.TestPropertySource

@TestPropertySource(
    properties = [
        "achievement.activity-outbox.retry-enabled=true",
        "achievement.activity-outbox.retry-interval=200ms",
        "achievement.activity-outbox.retry-min-age=5s"
    ]
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@DisplayName(
    "칭호 활동 집계 유실 - 큐 포화·종료 대기 초과·처리 중 DB 예외로 처리하지 못한 활동도 주기 재처리 뒤 " +
        "집계가 커밋된 요청 수가 된다 (BUG-05, 주기 작업을 켠 컨텍스트)"
)
class TitleAwardRecoveryJobTest : TitleAwardRecoveryTestSupport() {

    @Test
    fun `실행 1·대기 500이 찬 칭호 실행기에서 거부된 덕질노트 열람 3번도 주기 재처리 뒤 3으로 집계된다`() {
        val member = createAndSaveMember(memberId = "saturated", socialId = "saturated-1")
        val fanNoteId = saveFanNote()

        val deferred = ProductionTitleAwardExecutor.open().use { production ->
            val release = production.saturate()
            val warnings = LogCapture(TitleAwardAsyncConfig::class.java).use { logs ->
                withListenerExecutor(production.executor) { viewFanNoteTimes(member.id, fanNoteId) }
                logs.messages(Level.WARN)
            }
            release.countDown()
            warnings
        }

        assertThat(deferred).hasSize(VIEWS).allMatch { it.startsWith(DEFERRED_PREFIX) }
        awaitActivityCount(member.id, ActivityType.FANNOTE_VIEW, VIEWS.toLong())
    }

    @Test
    fun `종료 대기 시간 안에 끝내지 못한 대기 작업의 열람 3번도 다음 기동의 주기 재처리로 3으로 집계된다`() {
        val member = createAndSaveMember(memberId = "shutdown", socialId = "shutdown-1")
        val fanNoteId = saveFanNote()

        val cancelled = ProductionTitleAwardExecutor.open(SHORT_DRAIN).use { production ->
            val release = production.block()
            withListenerExecutor(production.executor) { viewFanNoteTimes(member.id, fanNoteId) }
            closeCapturingWarnings(production).also { release.countDown() }
        }

        assertThat(cancelled).contains(DRAIN_CANCELLED_THREE)
        awaitActivityCount(member.id, ActivityType.FANNOTE_VIEW, VIEWS.toLong())
    }

    @Test
    fun `커밋 뒤 칭호 처리가 DB 예외로 실패한 열람도 주기 재처리로 1로 집계된다`() {
        val member = createAndSaveMember(memberId = "dbfailure", socialId = "dbfailure-1")
        val fanNoteId = saveFanNote()

        withFailingActivityCountWrites {
            assertThat(viewFanNote(member.id, fanNoteId).statusCode).isEqualTo(200)
        }
        assertThat(activityCount(member.id, ActivityType.FANNOTE_VIEW)).isNull()

        awaitActivityCount(member.id, ActivityType.FANNOTE_VIEW, 1L)
    }

    private fun closeCapturingWarnings(production: ProductionTitleAwardExecutor): List<String> =
        LogCapture(TitleAwardAsyncConfig::class.java).use { logs ->
            production.close()
            logs.messages(Level.WARN)
        }

    private fun viewFanNoteTimes(memberPk: Long, fanNoteId: Long) {
        repeat(VIEWS) { assertThat(viewFanNote(memberPk, fanNoteId).statusCode).isEqualTo(200) }
    }

    private companion object {
        const val VIEWS = 3
        const val SHORT_DRAIN = "achievement.activity-outbox.drain-timeout=300ms"
        const val DEFERRED_PREFIX = "칭호 부여 작업 큐가 포화되어 작업을 아웃박스 재처리로 미뤘습니다"
        const val DRAIN_CANCELLED_THREE = "종료 대기 시간 안에 끝내지 못한 칭호 부여 작업을 멈춥니다. " +
            "아웃박스 행이 남은 활동은 다음 기동 뒤 주기 작업이 다시 처리합니다: drainTimeoutMillis=300, cancelledTasks=3"
    }
}
