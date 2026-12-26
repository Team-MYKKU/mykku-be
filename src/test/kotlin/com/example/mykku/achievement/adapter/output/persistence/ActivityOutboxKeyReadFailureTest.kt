package com.example.mykku.achievement.adapter.output.persistence

import com.example.mykku.achievement.adapter.output.event.ActivityEventPublisherAdapter
import com.example.mykku.achievement.adapter.output.persistence.repository.ActivityOutboxJpaRepository
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.usecase.RecordedActivityProcessor
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.achievement.support.TitleAwardRecoveryTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationEventPublisher
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.LocalDateTime
import javax.sql.DataSource

@DisplayName(
    "칭호 활동 아웃박스 기록 - INSERT 뒤 생성 키를 읽지 못하면 메모리 경로로 대체하지 않아, 그 행이 커밋돼도 " +
        "주기 재처리가 한 번만 센다 (교차 리뷰 #4)"
)
class ActivityOutboxKeyReadFailureTest : TitleAwardRecoveryTestSupport() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var applicationEventPublisher: ApplicationEventPublisher

    @Autowired
    private lateinit var activityOutboxJpaRepository: ActivityOutboxJpaRepository

    @Autowired
    private lateinit var recordedActivityProcessor: RecordedActivityProcessor

    @Autowired
    private lateinit var clock: Clock

    @Test
    fun `키를 읽지 못한 기록은 예외를 그대로 내고, 호출부가 삼켜 커밋돼도 커밋 뒤 집계 없이 재처리가 한 번만 센다`() {
        val member = createAndSaveMember(memberId = "keyread", socialId = "keyread-1")
        val publisher = ActivityEventPublisherAdapter(applicationEventPublisher, keyReadFailingOutbox())

        val failure = transactionTemplate.execute {
            runCatching { publisher.publish(ActivityEvent(member.id, ActivityType.LIKE_PRESS)) }.exceptionOrNull()
        }
        val countAfterCommit = activityCount(member.id, ActivityType.LIKE_PRESS)
        val cutoff = afterAllRows()
        recordedActivityProcessor.processInOrder(recordedActivityProcessor.retryable(cutoff), cutoff)

        assertThat(activityCount(member.id, ActivityType.LIKE_PRESS)).isEqualTo(1L)
        assertThat(countAfterCommit).isNull()
        assertThat(failure).isInstanceOf(DataAccessResourceFailureException::class.java)
        assertThat(outboxRowCount(member.id)).isZero()
    }

    private fun keyReadFailingOutbox(): ActivityOutboxRepositoryAdapter =
        ActivityOutboxRepositoryAdapter(clock, KeyReadFailingJdbcTemplate(dataSource), activityOutboxJpaRepository)

    private fun afterAllRows(): LocalDateTime = LocalDateTime.now(clock).plusMinutes(1)

    private class KeyReadFailingJdbcTemplate(dataSource: DataSource) : JdbcTemplate(dataSource) {

        override fun <T : Any> queryForObject(sql: String, requiredType: Class<T>): T? {
            if (sql == LAST_INSERT_ID) throw DataAccessResourceFailureException(KEY_READ_FAILED)
            return super.queryForObject(sql, requiredType)
        }
    }

    private companion object {
        const val LAST_INSERT_ID = "SELECT LAST_INSERT_ID()"
        const val KEY_READ_FAILED = "INSERT는 실행됐지만 생성 키를 읽다가 연결이 끊겼습니다"
    }
}
