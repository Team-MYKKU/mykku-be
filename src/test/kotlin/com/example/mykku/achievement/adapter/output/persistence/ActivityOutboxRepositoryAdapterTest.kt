package com.example.mykku.achievement.adapter.output.persistence

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityOutboxRepository
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.PessimisticLockingFailureException
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime

@DisplayName("칭호 활동 아웃박스 어댑터 - 활동 트랜잭션 안의 JDBC 기록과 소비·재처리 조회 (BUG-05)")
class ActivityOutboxRepositoryAdapterTest : BaseControllerTest() {

    @Autowired
    private lateinit var activityOutboxRepository: ActivityOutboxRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @AfterEach
    fun dropInjectedTrigger() {
        jdbcTemplate.execute("DROP TRIGGER IF EXISTS $TRIGGER")
    }

    @Test
    fun `쓰기 트랜잭션 안에서는 같은 커넥션으로 한 행을 기록해 그 트랜잭션에서 보이고 커밋 뒤 남는다`() {
        val (id, visibleInside) = transactionTemplate.execute { append(FEED).let { it to rowCount() } }

        assertThat(id).isPositive()
        assertThat(visibleInside).isEqualTo(1L)
        assertThat(rows()).containsExactly(listOf(id, MEMBER_PK, "FEED_UPLOAD", 0))
    }

    @Test
    fun `그 트랜잭션이 롤백되면 기록한 행도 남지 않는다`() {
        transactionTemplate.executeWithoutResult { status ->
            append(FEED)
            status.setRollbackOnly()
        }

        assertThat(rows()).isEmpty()
    }

    @Test
    fun `트랜잭션 밖이나 읽기 전용 트랜잭션에서는 INSERT를 시도하지 않고 null을 돌려준다`() {
        val readOnly = TransactionTemplate(transactionTemplate.transactionManager!!).apply { isReadOnly = true }

        val warnings = LogCapture(ActivityOutboxRepositoryAdapter::class.java).use { logs ->
            assertThat(activityOutboxRepository.appendInCurrentTransaction(FEED)).isNull()
            assertThat(readOnly.execute { activityOutboxRepository.appendInCurrentTransaction(FEED) }).isNull()
            logs.messages(Level.WARN)
        }

        assertThat(warnings).isEmpty()
        assertThat(rows()).isEmpty()
    }

    @Test
    fun `기록이 실패하면 WARN 한 줄과 null로 메모리 경로에 맡기고 그 트랜잭션은 롤백 전용이 되지 않아 다른 쓰기가 커밋된다`() {
        injectInsertFailure("45000", "")
        val member = createAndSaveMember(memberId = "outboxfail", socialId = "outbox-fail-1")

        val warnings = LogCapture(ActivityOutboxRepositoryAdapter::class.java).use { logs ->
            assertThat(appendThenRename(member.id)).containsExactly(null, false)
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly(APPEND_FAILED)
        assertThat(memberJpaRepository.findById(member.id).get().nickname).isEqualTo(RENAMED)
        assertThat(rows()).isEmpty()
    }

    @Test
    fun `기록이 교착 오류(1213)면 삼키지 않고 다시 던져 그 요청의 트랜잭션 전체가 롤백된다`() {
        injectInsertFailure("40001", ", MYSQL_ERRNO = 1213")
        val member = createAndSaveMember(memberId = "outboxdead", socialId = "outbox-dead-1")

        assertThrows<PessimisticLockingFailureException> {
            transactionTemplate.executeWithoutResult {
                jdbcTemplate.update("UPDATE member SET nickname = '무름' WHERE id = ?", member.id)
                append(FEED)
            }
        }

        assertThat(memberJpaRepository.findById(member.id).get().nickname).isEqualTo(member.nickname)
    }

    @Test
    fun `PK 단건 삭제는 처음 한 번만 true이고 같은 행을 다시 지우면 false다`() {
        val id = transactionTemplate.execute { append(FEED) }

        assertThat(List(2) { deleteRetryable(id) }).containsExactly(true, false)
    }

    @Test
    fun `재시도 상한에 닿은 행은 PK 삭제가 false이고 행이 그대로 남는다 (교차 리뷰 #3)`() {
        val ids = appendEach(FEED, COMMENT)
        jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", MAX_ATTEMPTS, ids[0])
        jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", MAX_ATTEMPTS - 1, ids[1])

        val deleted = ids.map { deleteRetryable(it) }

        assertThat(deleted).containsExactly(false, true)
        assertThat(rows()).containsExactly(listOf(ids[0], MEMBER_PK, "FEED_UPLOAD", MAX_ATTEMPTS))
    }

    @Test
    fun `같은 회원의 더 오래된 행 중 재시도 상한 미만만 id 순으로 고르고 다른 회원·뒤 행·상한 도달 행은 뺀다`() {
        val ids = appendEach(FEED, OTHER_MEMBER, COMMENT, LIKE, FEED, COMMENT)
        jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", MAX_ATTEMPTS, ids[2])
        jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", MAX_ATTEMPTS - 1, ids[3])

        val head = RecordedActivity(ids[4], MEMBER_PK, FEED.activityType)
        val pending = activityOutboxRepository.findPendingBefore(head, 0L, MAX_ATTEMPTS, 10)

        assertThat(pending).containsExactly(
            RecordedActivity(ids[0], MEMBER_PK, ActivityType.FEED_UPLOAD),
            RecordedActivity(ids[3], MEMBER_PK, ActivityType.LIKE_PRESS)
        )
    }

    @Test
    fun `같은 회원의 앞 행은 기준 id 뒤부터 개수만큼만 id 순으로 읽는다 (교차 리뷰 #6)`() {
        val ids = appendEach(FEED, COMMENT, LIKE, OTHER_MEMBER, FEED, COMMENT)
        val head = RecordedActivity(ids[5], MEMBER_PK, COMMENT.activityType)

        val first = activityOutboxRepository.findPendingBefore(head, 0L, MAX_ATTEMPTS, 2).map { it.id }
        val next = activityOutboxRepository.findPendingBefore(head, first.last(), MAX_ATTEMPTS, 2).map { it.id }

        assertThat(first).containsExactly(ids[0], ids[1])
        assertThat(next).containsExactly(ids[2], ids[4])
    }

    @Test
    fun `재처리 대상은 기준 시각보다 먼저 기록된 상한 미만 행을 id 순으로 개수만큼 고른다`() {
        val ids = appendEach(FEED, COMMENT, LIKE, OTHER_MEMBER)
        jdbcTemplate.update("UPDATE activity_outbox SET created_at = ? WHERE id <> ?", OLD, ids[1])
        jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", MAX_ATTEMPTS, ids[2])
        jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", MAX_ATTEMPTS - 1, ids[3])

        val retryable = retryableIds(afterId = 0L, excluded = emptySet(), limit = 1)
        val all = retryableIds(afterId = 0L, excluded = emptySet(), limit = 10)

        assertThat(retryable).containsExactly(ids[0])
        assertThat(all).containsExactly(ids[0], ids[3])
    }

    @Test
    fun `재처리 다음 쪽은 기준 id 뒤의 행 중 막힌 회원의 행을 빼고 고른다 (교차 리뷰 #7)`() {
        val ids = appendEach(FEED, COMMENT, OTHER_MEMBER, LIKE, OTHER_MEMBER, THIRD_MEMBER)
        jdbcTemplate.update("UPDATE activity_outbox SET created_at = ?", OLD)

        val afterFirst = retryableIds(afterId = ids[0], excluded = setOf(MEMBER_PK), limit = 10)
        val withoutTwo = retryableIds(afterId = ids[0], excluded = setOf(MEMBER_PK, OTHER_MEMBER.memberPk), limit = 10)

        assertThat(afterFirst).containsExactly(ids[2], ids[4], ids[5])
        assertThat(withoutTwo).containsExactly(ids[5])
    }

    @Test
    fun `재시도 횟수는 상한까지만 1씩 늘린 값을 돌려주고 상한에 닿은 행과 없는 행은 그대로 두고 null이다`() {
        val id = transactionTemplate.execute { append(FEED) }

        val increased = List(MAX_ATTEMPTS + 1) { increaseAttempts(id) }

        assertThat(increased).containsExactly(1, 2, MAX_ATTEMPTS, null)
        assertThat(rows().single()[3]).isEqualTo(MAX_ATTEMPTS)
        assertThat(increaseAttempts(id + 1000)).isNull()
    }

    private fun retryableIds(afterId: Long, excluded: Set<Long>, limit: Int): List<Long> =
        activityOutboxRepository.findRetryable(OLD.plusSeconds(1), MAX_ATTEMPTS, afterId, excluded, limit).map { it.id }

    private fun deleteRetryable(id: Long): Boolean? =
        transactionTemplate.execute { activityOutboxRepository.deleteRetryable(id, MAX_ATTEMPTS) }

    private fun increaseAttempts(id: Long): Int? =
        transactionTemplate.execute { activityOutboxRepository.increaseAttempts(id, MAX_ATTEMPTS) }

    private fun append(event: ActivityEvent): Long =
        checkNotNull(activityOutboxRepository.appendInCurrentTransaction(event))

    private fun appendEach(vararg events: ActivityEvent): List<Long> =
        events.map { event -> transactionTemplate.execute { append(event) } }

    private fun appendThenRename(memberPk: Long): List<Any?> = transactionTemplate.execute { status ->
        val outboxId = activityOutboxRepository.appendInCurrentTransaction(FEED)
        val rollbackOnly = status.isRollbackOnly
        jdbcTemplate.update("UPDATE member SET nickname = ? WHERE id = ?", RENAMED, memberPk)
        listOf(outboxId, rollbackOnly)
    }

    private fun injectInsertFailure(sqlState: String, errno: String) {
        jdbcTemplate.execute(
            "CREATE TRIGGER $TRIGGER BEFORE INSERT ON activity_outbox FOR EACH ROW " +
                "SIGNAL SQLSTATE '$sqlState' SET MESSAGE_TEXT = 'injected outbox failure'$errno"
        )
    }

    private fun rowCount(): Long =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM activity_outbox", Long::class.java)!!

    private fun rows(): List<List<Any?>> = jdbcTemplate.query(
        "SELECT id, member_id, activity_type, attempts FROM activity_outbox ORDER BY id"
    ) { row, _ -> listOf(row.getLong(1), row.getLong(2), row.getString(3), row.getInt(4)) }

    private companion object {
        const val TRIGGER = "test_fail_activity_outbox"
        const val MEMBER_PK = 7L
        const val MAX_ATTEMPTS = 3
        const val RENAMED = "커밋됨"
        const val APPEND_FAILED = "칭호 활동 아웃박스 기록에 실패해 커밋 뒤 메모리 작업으로만 처리합니다: " +
            "memberId=7, activityType=FEED_UPLOAD"
        val FEED = ActivityEvent(MEMBER_PK, ActivityType.FEED_UPLOAD)
        val COMMENT = ActivityEvent(MEMBER_PK, ActivityType.COMMENT_CREATE)
        val LIKE = ActivityEvent(MEMBER_PK, ActivityType.LIKE_PRESS)
        val OTHER_MEMBER = ActivityEvent(8L, ActivityType.FEED_UPLOAD)
        val THIRD_MEMBER = ActivityEvent(9L, ActivityType.LIKE_PRESS)
        val OLD: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
