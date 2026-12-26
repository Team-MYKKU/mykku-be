package com.example.mykku.achievement

import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.achievement.support.ProductionTitleAwardExecutor
import com.example.mykku.achievement.support.TitleAwardRecoveryTestSupport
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

        ProductionTitleAwardExecutor.open().use { production ->
            val release = production.saturate()
            withListenerExecutor(production.executor) {
                repeat(VIEWS) { assertThat(viewFanNote(member.id, fanNoteId).statusCode).isEqualTo(200) }
            }
            release.countDown()
        }

        awaitActivityCount(member.id, ActivityType.FANNOTE_VIEW, VIEWS.toLong())
    }

    @Test
    fun `종료 대기 시간 안에 끝내지 못한 대기 작업의 열람 3번도 다음 기동의 주기 재처리로 3으로 집계된다`() {
        val member = createAndSaveMember(memberId = "shutdown", socialId = "shutdown-1")
        val fanNoteId = saveFanNote()

        ProductionTitleAwardExecutor.open(SHORT_DRAIN).use { production ->
            val release = production.block()
            withListenerExecutor(production.executor) {
                repeat(VIEWS) { assertThat(viewFanNote(member.id, fanNoteId).statusCode).isEqualTo(200) }
            }
            production.close()
            release.countDown()
        }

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

    private companion object {
        const val VIEWS = 3
        const val SHORT_DRAIN = "achievement.activity-outbox.drain-timeout=300ms"
    }
}
