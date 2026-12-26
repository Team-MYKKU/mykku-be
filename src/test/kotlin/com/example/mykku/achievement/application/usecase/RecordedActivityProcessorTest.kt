package com.example.mykku.achievement.application.usecase

import ch.qos.logback.classic.Level
import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.dto.RetryRecordedActivitiesCommand
import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.application.port.output.ActivityOutboxRepository
import com.example.mykku.achievement.application.port.output.MemberActivityCountRepository
import com.example.mykku.achievement.config.ActivityOutboxProperties
import com.example.mykku.achievement.config.ActivityOutboxProperties.Companion.DEFAULT_RETRY_BATCH_SIZE
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.achievement.support.TitleAwardRecoveryTestSupport
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.LocalDateTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("아웃박스 행 처리 - 같은 회원의 오래된 행 먼저, 실패하면 멈춤, 재시도 상한, PK 삭제로 한 번만 집계 (BUG-05)")
class RecordedActivityProcessorTest : TitleAwardRecoveryTestSupport() {

    @Autowired
    private lateinit var recordedActivityProcessor: RecordedActivityProcessor

    @Autowired
    private lateinit var awardTitlesUseCase: AwardTitlesUseCase

    @Autowired
    private lateinit var activityOutboxRepository: ActivityOutboxRepository

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var memberRepository: MemberRepository

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var clock: Clock

    @Test
    fun `머리 행을 처리하기 전에 같은 회원의 더 오래된 미처리 행을 id 순으로 먼저 처리하고 다른 회원 행은 두며 칭호 순서가 기록 순서와 같다`() {
        val titles = seedTitles()
        val member = createAndSaveMember(memberId = "chain", socialId = "chain-1", role = null)
        val other = createAndSaveMember(memberId = "otherchain", socialId = "chain-2")
        record(member.id, ActivityType.FEED_UPLOAD, ActivityType.COMMENT_CREATE)
        val otherRow = record(other.id, ActivityType.FEED_UPLOAD).single()
        val like = record(member.id, ActivityType.LIKE_PRESS).single()

        assertThat(recordedActivityProcessor.process(like)).isTrue()

        assertThat(outboxIds()).containsExactly(otherRow.id)
        assertThat(CHAIN.map { activityCount(member.id, it) }).containsExactly(1L, 1L, 1L)
        assertThat(awardedTitleIdsInIdOrder(member.id)).containsExactlyElementsOf(titles.map { it.id })
        assertThat(memberJpaRepository.findById(member.id).get().role?.id).isEqualTo(titles.first().id)
    }

    @Test
    fun `커밋 뒤 처리에서 오래된 행이 실패하면 ERROR 한 줄을 남기고 머리 행도 남기며 같은 회원 활동이 몰려도 재시도 횟수는 그대로다`() {
        val member = createAndSaveMember(memberId = "stopchain", socialId = "stop-1")
        val (feed, comment) = record(member.id, ActivityType.FEED_UPLOAD, ActivityType.COMMENT_CREATE)

        val errors = withFailingActivityCountWrites(FEED_ONLY) {
            List(MAX_ATTEMPTS + 2) { errorsWhileProcessing(comment) }.flatten()
        }

        assertThat(errors).hasSize(MAX_ATTEMPTS + 2).containsOnly(failedWillRetry(member.id, feed.id))
        assertThat(attemptsById()).containsExactly(feed.id to 0, comment.id to 0)
        assertThat(recordedActivityProcessor.process(comment)).isTrue()
        assertThat(CHAIN.take(2).map { activityCount(member.id, it) }).containsExactly(1L, 1L)
    }

    @Test
    fun `주기 재처리에서 실패하면 그 행의 재시도 횟수를 1 늘리고 ERROR 한 줄을 남기며 같은 회원의 뒤 행은 남긴다`() {
        val member = createAndSaveMember(memberId = "retrychain", socialId = "retry-1")
        val (feed, comment) = record(member.id, ActivityType.FEED_UPLOAD, ActivityType.COMMENT_CREATE)

        val errors = withFailingActivityCountWrites(FEED_ONLY) {
            LogCapture(RecordedActivityProcessor::class.java).use { logs ->
                retryInOrder(listOf(feed, comment))
                logs.messages(Level.ERROR)
            }
        }

        assertThat(errors).containsExactly(retryFailed(member.id, feed.id, 1))
        assertThat(attemptsById()).containsExactly(feed.id to 1, comment.id to 0)
    }

    @Test
    fun `재시도 상한에 닿은 행은 회원·활동을 ERROR로 남기고 지우지 않으며 그 뒤로는 같은 회원의 다음 행 처리를 막지 않는다`() {
        val member = createAndSaveMember(memberId = "gaveup", socialId = "gaveup-1")
        val (feed, comment) = record(member.id, ActivityType.FEED_UPLOAD, ActivityType.COMMENT_CREATE)
        jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", MAX_ATTEMPTS - 1, feed.id)

        val errors = withFailingActivityCountWrites(FEED_ONLY) { errorsWhileRetrying(listOf(feed)) }
        assertThat(recordedActivityProcessor.process(comment)).isTrue()

        assertThat(errors).containsExactly(retryFailed(member.id, feed.id, MAX_ATTEMPTS), gaveUp(member.id, feed.id))
        assertThat(attemptsById()).containsExactly(feed.id to MAX_ATTEMPTS)
        assertThat(activityCount(member.id, ActivityType.COMMENT_CREATE)).isEqualTo(1L)
    }

    @Test
    fun `탈퇴한 회원의 행은 실패로 남기지 않고 지우며 INFO만 남긴다`() {
        val member = createAndSaveMember(memberId = "withdrawn", socialId = "withdrawn-1")
        val (feed, comment) = record(member.id, ActivityType.FEED_UPLOAD, ActivityType.COMMENT_CREATE)
        withdraw(member)

        val logs = LogCapture(RecordedActivityProcessor::class.java).use { logs ->
            assertThat(recordedActivityProcessor.process(comment)).isTrue()
            logs.messages(Level.INFO) to logs.messages(Level.ERROR)
        }

        assertThat(logs.first).containsExactly(
            discarded(member.id, "FEED_UPLOAD", feed.id),
            discarded(member.id, "COMMENT_CREATE", comment.id)
        )
        assertThat(logs.second).isEmpty()
        assertThat(outboxIds()).isEmpty()
    }

    @Test
    fun `아웃박스 행 처리는 READ COMMITTED 트랜잭션에서 집계하고 행 없는 메모리 경로는 서버 기본 격리 수준 그대로다`() {
        val member = createAndSaveMember(memberId = "isolation", socialId = "isolation-1")
        val row = record(member.id, ActivityType.LIKE_PRESS).single()

        val isolations = recordingIsolationOfCounting {
            awardTitlesUseCase.handleRecordedActivity(row)
            awardTitlesUseCase.handleActivity(member.id, ActivityType.LIKE_PRESS)
        }

        assertThat(isolations).containsExactly("READ-COMMITTED", "REPEATABLE-READ")
        assertThat(activityCount(member.id, ActivityType.LIKE_PRESS)).isEqualTo(2L)
    }

    @Test
    fun `재처리 묶음에서 한 회원의 행이 실패하면 그 회원의 뒤 행은 이번 묶음에서 건너뛰고 다른 회원 행은 처리한다`() {
        val member = createAndSaveMember(memberId = "blocked", socialId = "blocked-1")
        val other = createAndSaveMember(memberId = "unblocked", socialId = "blocked-2")
        val (feed, comment) = record(member.id, ActivityType.FEED_UPLOAD, ActivityType.COMMENT_CREATE)
        val otherRow = record(other.id, ActivityType.COMMENT_CREATE).single()

        withFailingActivityCountWrites(FEED_ONLY) {
            retryInOrder(listOf(feed, comment, otherRow))
        }

        assertThat(attemptsById()).containsExactly(feed.id to 1, comment.id to 0)
        assertThat(activityCount(other.id, ActivityType.COMMENT_CREATE)).isEqualTo(1L)
    }

    @Test
    fun `커밋 뒤 처리와 주기 재처리가 같은 행을 차례로 처리해도 첫 PK 삭제만 집계하고 둘째는 아무것도 바꾸지 않는다`() {
        val member = createAndSaveMember(memberId = "twice", socialId = "twice-1")
        val row = record(member.id, ActivityType.LIKE_PRESS).single()

        val outcomes = List(2) { awardTitlesUseCase.handleRecordedActivity(row) }
        retryInOrder(listOf(row))

        assertThat(outcomes).containsExactly(true, false)
        assertThat(activityCount(member.id, ActivityType.LIKE_PRESS)).isEqualTo(1L)
        assertThat(outboxIds()).isEmpty()
    }

    @Test
    fun `두 스레드가 같은 행을 동시에 처리해도 PK 삭제가 한 번만 성공해 한 번만 집계된다`() {
        val member = createAndSaveMember(memberId = "racing", socialId = "racing-1")
        val row = record(member.id, ActivityType.LIKE_PRESS).single()
        fillConnectionPool(PARTIES * 2)

        val outcomes = consumeConcurrently(row)

        assertThat(outcomes.sortedBy { it }).containsExactly(false, true)
        assertThat(activityCount(member.id, ActivityType.LIKE_PRESS)).isEqualTo(1L)
        assertThat(outboxIds()).isEmpty()
    }

    @Test
    fun `같은 행이 두 번 큐에 들어가 첫 재처리로 상한에 닿으면 두 번째는 그 행을 지우지도 세지도 않는다 (교차 리뷰 #3)`() {
        val member = createAndSaveMember(memberId = "capped", socialId = "capped-1")
        val row = record(member.id, ActivityType.FEED_UPLOAD).single()
        jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", MAX_ATTEMPTS - 1, row.id)

        withFailingActivityCountWrites(FEED_ONLY) { retryInOrder(listOf(row)) }
        retryInOrder(listOf(row))

        assertThat(attemptsById()).containsExactly(row.id to MAX_ATTEMPTS)
        assertThat(activityCount(member.id, ActivityType.FEED_UPLOAD)).isNull()
    }

    @Test
    fun `PK 삭제부터 실패하는 행이 두 번 큐에 들어가도 재시도 횟수는 상한을 넘지 않는다 (교차 리뷰 #3)`() {
        val member = createAndSaveMember(memberId = "deletefail", socialId = "deletefail-1")
        val row = record(member.id, ActivityType.FEED_UPLOAD).single()
        jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", MAX_ATTEMPTS - 1, row.id)

        withFailingOutboxDeletes { repeat(2) { retryInOrder(listOf(row)) } }

        assertThat(attemptsById()).containsExactly(row.id to MAX_ATTEMPTS)
        assertThat(activityCount(member.id, ActivityType.FEED_UPLOAD)).isNull()
    }

    @Test
    fun `같은 회원의 앞 행은 상한 있는 쪽 단위로 읽고 처리에 실패하면 다음 쪽을 읽지 않는다 (교차 리뷰 #6)`() {
        val member = createAndSaveMember(memberId = "pagedstop", socialId = "pagedstop-1")
        val backlog = record(member.id, ActivityType.FEED_UPLOAD, *Array(4) { ActivityType.COMMENT_CREATE })
        val head = record(member.id, ActivityType.LIKE_PRESS).single()
        val outbox = PendingReadRecordingOutbox(activityOutboxRepository)

        val processed = withFailingActivityCountWrites(FEED_ONLY) { processorWithPageSize(2, outbox).process(head) }

        assertThat(processed).isFalse()
        assertThat(outbox.pendingReads).containsExactly(2)
        assertThat(outboxIds()).containsExactlyElementsOf((backlog + head).map { it.id })
    }

    @Test
    fun `앞 행이 한 쪽을 넘으면 다음 쪽을 이어 읽어 id 순으로 처리해 칭호 순서가 기록 순서와 같다 (교차 리뷰 #6)`() {
        val titles = seedTitles()
        val member = createAndSaveMember(memberId = "pagedchain", socialId = "pagedchain-1", role = null)
        record(member.id, ActivityType.FEED_UPLOAD, ActivityType.COMMENT_CREATE)
        val like = record(member.id, ActivityType.LIKE_PRESS).single()
        val outbox = PendingReadRecordingOutbox(activityOutboxRepository)

        assertThat(processorWithPageSize(1, outbox).process(like)).isTrue()

        assertThat(outbox.pendingReads).containsExactly(1, 1, 0)
        assertThat(awardedTitleIdsInIdOrder(member.id)).containsExactlyElementsOf(titles.map { it.id })
        assertThat(outboxIds()).isEmpty()
    }

    @Test
    fun `재처리 첫 쪽이 한 회원의 행으로 차 있고 맨 앞 행이 실패해도 같은 주기 안에서 다른 회원 행을 처리한다 (교차 리뷰 #7)`() {
        val blocked = createAndSaveMember(memberId = "fullpage", socialId = "fullpage-1")
        val other = createAndSaveMember(memberId = "nextpage", socialId = "fullpage-2")
        val blockedRows = record(blocked.id, *CHAIN.toTypedArray())
        record(other.id, ActivityType.COMMENT_CREATE)

        withFailingActivityCountWrites(FEED_ONLY) { retryTick(batchSize = 3) }

        assertThat(activityCount(other.id, ActivityType.COMMENT_CREATE)).isEqualTo(1L)
        assertThat(attemptsById()).containsExactlyElementsOf(blockedRows.map { it.id }.zip(listOf(1, 0, 0)))
    }

    @Test
    fun `한 주기에 처리하는 행은 retry-batch-size까지이고 막힌 회원의 건너뛴 행은 그 수에 들지 않는다 (교차 리뷰 #7)`() {
        val blocked = createAndSaveMember(memberId = "budgetblocked", socialId = "budget-1")
        val other = createAndSaveMember(memberId = "budgetother", socialId = "budget-2")
        val blockedRows = record(blocked.id, *CHAIN.toTypedArray())
        val otherRows = record(other.id, *Array(3) { ActivityType.COMMENT_CREATE })

        val stopped = withFailingActivityCountWrites(FEED_ONLY) { retryStoppedErrors { retryTick(batchSize = 3) } }

        assertThat(stopped).isEmpty()
        assertThat(activityCount(other.id, ActivityType.COMMENT_CREATE)).isEqualTo(2L)
        assertThat(outboxIds()).containsExactlyElementsOf(blockedRows.map { it.id } + otherRows.last().id)
        assertThat(attemptsById().first()).isEqualTo(blockedRows.first().id to 1)
    }

    @Test
    fun `막힌 회원의 뒤 행은 다음 쪽 질의에서 빼서 읽어 그 회원의 적체가 길어도 한 주기의 읽기가 늘지 않는다 (교차 리뷰 #7)`() {
        val blocked = createAndSaveMember(memberId = "longbacklog", socialId = "longbacklog-1")
        val other = createAndSaveMember(memberId = "afterbacklog", socialId = "longbacklog-2")
        record(blocked.id, ActivityType.FEED_UPLOAD, *Array(4) { ActivityType.COMMENT_CREATE })
        record(other.id, ActivityType.COMMENT_CREATE)
        val outbox = RetryReadRecordingOutbox(activityOutboxRepository)

        withFailingActivityCountWrites(FEED_ONLY) { retryTick(batchSize = 3, outbox) }

        assertThat(outbox.retryReads).containsExactly(RetryRead(emptySet(), 3, 3), RetryRead(setOf(blocked.id), 2, 1))
        assertThat(activityCount(other.id, ActivityType.COMMENT_CREATE)).isEqualTo(1L)
    }

    @Test
    fun `실패 기록 직전에 다른 벌이 상한까지 올렸어도 attempts는 상한을 넘지 않고 상한 도달 ERROR를 다시 남기지 않는다 (교차 리뷰 #3)`() {
        val member = createAndSaveMember(memberId = "racecap", socialId = "racecap-1")
        val row = record(member.id, ActivityType.FEED_UPLOAD).single()
        val outbox = CapReachedBeforeIncrease(activityOutboxRepository, jdbcTemplate)

        val errors = withFailingActivityCountWrites(FEED_ONLY) {
            LogCapture(RecordedActivityProcessor::class.java).use { logs ->
                processorWithPageSize(DEFAULT_RETRY_BATCH_SIZE, outbox).processInOrder(listOf(row), afterAllRows())
                logs.messages(Level.ERROR)
            }
        }

        assertThat(attemptsById()).containsExactly(row.id to MAX_ATTEMPTS)
        assertThat(errors).hasSize(1).noneMatch { it.startsWith(GAVE_UP_PREFIX) }
    }

    @Test
    fun `앞 행 쪽이 덜 차면 다음 쪽을 더 읽지 않는다 (교차 리뷰 #6)`() {
        val member = createAndSaveMember(memberId = "pagedtail", socialId = "pagedtail-1")
        record(member.id, *Array(3) { ActivityType.COMMENT_CREATE })
        val head = record(member.id, ActivityType.LIKE_PRESS).single()
        val outbox = PendingReadRecordingOutbox(activityOutboxRepository)

        assertThat(processorWithPageSize(2, outbox).process(head)).isTrue()

        assertThat(outbox.pendingReads).containsExactly(2, 1)
        assertThat(outboxIds()).isEmpty()
    }

    private fun retryTick(batchSize: Int, outbox: ActivityOutboxRepository = activityOutboxRepository) {
        val processor = processorWithPageSize(batchSize, outbox)
        val useCase = RetryRecordedActivitiesUseCaseImpl(processor, Executor { it.run() })
        useCase.execute(RetryRecordedActivitiesCommand(afterAllRows()))
    }

    private fun retryStoppedErrors(action: () -> Unit): List<String> =
        LogCapture(RetryRecordedActivitiesUseCaseImpl::class.java).use { logs ->
            action()
            logs.messages(Level.ERROR)
        }

    private fun retryInOrder(activities: List<RecordedActivity>) {
        recordedActivityProcessor.processInOrder(activities, afterAllRows())
    }

    private fun afterAllRows(): LocalDateTime = LocalDateTime.now(clock).plusMinutes(1)

    private fun processorWithPageSize(
        size: Int,
        outbox: ActivityOutboxRepository = activityOutboxRepository
    ): RecordedActivityProcessor = RecordedActivityProcessor(
        awardTitlesUseCase,
        outbox,
        memberRepository,
        ActivityOutboxProperties().apply { retryBatchSize = size },
        transactionManager
    )

    private fun <T> withFailingOutboxDeletes(action: () -> T): T {
        jdbcTemplate.execute(
            "CREATE TRIGGER $DELETE_FAILURE_TRIGGER BEFORE DELETE ON activity_outbox FOR EACH ROW " +
                "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'injected outbox delete failure'"
        )
        try {
            return action()
        } finally {
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS $DELETE_FAILURE_TRIGGER")
        }
    }

    private fun consumeConcurrently(row: RecordedActivity): List<Boolean> {
        val threads = Executors.newFixedThreadPool(PARTIES)
        val barrier = CyclicBarrier(PARTIES)
        try {
            return List(PARTIES) { CompletableFuture.supplyAsync({ consumeAfter(barrier, row) }, threads) }
                .map { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) }
        } finally {
            threads.shutdownNow()
        }
    }

    private fun errorsWhileProcessing(head: RecordedActivity): List<String> =
        LogCapture(RecordedActivityProcessor::class.java).use { logs ->
            assertThat(recordedActivityProcessor.process(head)).isFalse()
            logs.messages(Level.ERROR)
        }

    private fun errorsWhileRetrying(activities: List<RecordedActivity>): List<String> =
        LogCapture(RecordedActivityProcessor::class.java).use { logs ->
            retryInOrder(activities)
            logs.messages(Level.ERROR)
        }

    private fun recordingIsolationOfCounting(action: () -> Unit): List<String> {
        val target = AopTestUtils.getUltimateTargetObject<Any>(awardTitlesUseCase)
        val original = ReflectionTestUtils.getField(target, COUNT_FIELD) as MemberActivityCountRepository
        val recorder = IsolationRecordingCounts(original, jdbcTemplate)
        ReflectionTestUtils.setField(target, COUNT_FIELD, recorder)
        try {
            action()
        } finally {
            ReflectionTestUtils.setField(target, COUNT_FIELD, original)
        }
        return recorder.isolations
    }

    private fun consumeAfter(barrier: CyclicBarrier, row: RecordedActivity): Boolean {
        barrier.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        return awardTitlesUseCase.handleRecordedActivity(row)
    }

    private fun awardedTitleIdsInIdOrder(memberPk: Long): List<Long?> =
        memberRoleJpaRepository.findByMemberIdWithRole(memberPk).sortedBy { it.id }.map { it.role.id }

    private fun record(memberPk: Long, vararg types: ActivityType): List<RecordedActivity> = types.map { type ->
        val id = transactionTemplate.execute {
            activityOutboxRepository.appendInCurrentTransaction(ActivityEvent(memberPk, type))
        }
        RecordedActivity(checkNotNull(id), memberPk, type)
    }

    private fun seedTitles(): List<RoleJpaEntity> = CHAIN_TITLES.map {
        roleJpaRepository.save(RoleJpaEntity(name = it.roleName, description = it.roleName))
    }

    private fun outboxIds(): List<Long> =
        jdbcTemplate.queryForList("SELECT id FROM activity_outbox ORDER BY id", Long::class.java).requireNoNulls()

    private fun attemptsById(): List<Pair<Long, Int>> = jdbcTemplate.query(
        "SELECT id, attempts FROM activity_outbox ORDER BY id"
    ) { row, _ -> row.getLong(1) to row.getInt(2) }

    private fun failedWillRetry(memberPk: Long, outboxId: Long): String =
        "칭호 부여 처리 실패(아웃박스 행은 주기 작업이 다시 처리합니다): " +
            "memberId=$memberPk, activityType=FEED_UPLOAD, outboxId=$outboxId"

    private fun retryFailed(memberPk: Long, outboxId: Long, attempts: Int): String =
        "칭호 부여 재처리 실패: memberId=$memberPk, activityType=FEED_UPLOAD, outboxId=$outboxId, attempts=$attempts"

    private fun discarded(memberPk: Long, type: String, outboxId: Long): String =
        "탈퇴한 회원의 칭호 활동이라 집계하지 않고 아웃박스 행을 지웁니다: " +
            "memberId=$memberPk, activityType=$type, outboxId=$outboxId"

    private fun gaveUp(memberPk: Long, outboxId: Long): String =
        "칭호 부여 재시도 상한에 도달해 이 활동을 더 처리하지 않습니다(아웃박스 행은 남겨 둡니다): " +
            "memberId=$memberPk, activityType=FEED_UPLOAD, outboxId=$outboxId, attempts=$MAX_ATTEMPTS"

    private class PendingReadRecordingOutbox(
        private val delegate: ActivityOutboxRepository
    ) : ActivityOutboxRepository by delegate {

        val pendingReads = mutableListOf<Int>()

        override fun findPendingBefore(
            activity: RecordedActivity,
            afterId: Long,
            maxAttempts: Int,
            limit: Int
        ): List<RecordedActivity> =
            delegate.findPendingBefore(activity, afterId, maxAttempts, limit).also { pendingReads.add(it.size) }
    }

    private data class RetryRead(val excludedMemberPks: Set<Long>, val limit: Int, val rows: Int)

    private class RetryReadRecordingOutbox(
        private val delegate: ActivityOutboxRepository
    ) : ActivityOutboxRepository by delegate {

        val retryReads = mutableListOf<RetryRead>()

        override fun findRetryable(
            createdBefore: LocalDateTime,
            maxAttempts: Int,
            afterId: Long,
            excludedMemberPks: Set<Long>,
            limit: Int
        ): List<RecordedActivity> =
            delegate.findRetryable(createdBefore, maxAttempts, afterId, excludedMemberPks, limit)
                .also { retryReads.add(RetryRead(excludedMemberPks, limit, it.size)) }
    }

    private class CapReachedBeforeIncrease(
        private val delegate: ActivityOutboxRepository,
        private val jdbcTemplate: JdbcTemplate
    ) : ActivityOutboxRepository by delegate {

        override fun increaseAttempts(id: Long, maxAttempts: Int): Int? {
            jdbcTemplate.update("UPDATE activity_outbox SET attempts = ? WHERE id = ?", maxAttempts, id)
            return delegate.increaseAttempts(id, maxAttempts)
        }
    }

    private class IsolationRecordingCounts(
        private val delegate: MemberActivityCountRepository,
        private val jdbcTemplate: JdbcTemplate
    ) : MemberActivityCountRepository {

        val isolations = mutableListOf<String>()

        override fun incrementAndGet(memberPk: Long, activityType: ActivityType): Long {
            isolations.add(jdbcTemplate.queryForObject("SELECT @@transaction_isolation", String::class.java)!!)
            return delegate.incrementAndGet(memberPk, activityType)
        }
    }

    private companion object {
        const val COUNT_FIELD = "memberActivityCountRepository"
        const val PARTIES = 2
        const val TIMEOUT_SECONDS = 20L
        const val MAX_ATTEMPTS = 10
        const val FEED_ONLY = "NEW.activity_type = 'FEED_UPLOAD'"
        const val DELETE_FAILURE_TRIGGER = "test_fail_activity_outbox_delete"
        const val GAVE_UP_PREFIX = "칭호 부여 재시도 상한에 도달해"
        val CHAIN = listOf(ActivityType.FEED_UPLOAD, ActivityType.COMMENT_CREATE, ActivityType.LIKE_PRESS)
        val CHAIN_TITLES = listOf(TitleThreshold.FEED_FIRST, TitleThreshold.COMMENT_FIRST, TitleThreshold.LIKE_FIRST)
    }
}
