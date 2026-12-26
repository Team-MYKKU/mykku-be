package com.example.mykku.achievement.application.usecase

import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.application.port.output.ActivityOutboxRepository
import com.example.mykku.achievement.config.ActivityOutboxProperties
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime

@Component
class RecordedActivityProcessor(
    private val awardTitlesUseCase: AwardTitlesUseCase,
    private val activityOutboxRepository: ActivityOutboxRepository,
    private val memberRepository: MemberRepository,
    private val properties: ActivityOutboxProperties,
    transactionManager: PlatformTransactionManager
) {

    private val log = LoggerFactory.getLogger(javaClass)

    private val readCommitted = TransactionTemplate(transactionManager).apply {
        propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
        isolationLevel = TransactionDefinition.ISOLATION_READ_COMMITTED
    }

    fun process(activity: RecordedActivity): Boolean = processChain(activity, countsAttempt = false)

    fun processInOrder(firstPage: List<RecordedActivity>, createdBefore: LocalDateTime) {
        RetryTick(createdBefore).run(firstPage)
    }

    fun retryable(createdBefore: LocalDateTime): List<RecordedActivity> =
        retryableAfter(createdBefore, afterId = 0L, excludedMemberPks = emptySet(), limit = batchSize())

    private fun retryableAfter(
        createdBefore: LocalDateTime,
        afterId: Long,
        excludedMemberPks: Set<Long>,
        limit: Int
    ): List<RecordedActivity> = readCommitted.execute {
        activityOutboxRepository.findRetryable(
            createdBefore, properties.effectiveMaxAttempts(), afterId, excludedMemberPks, limit
        )
    }

    private fun processChain(head: RecordedActivity, countsAttempt: Boolean): Boolean =
        consumedPendingBefore(head, countsAttempt) && consume(head, countsAttempt)

    private fun batchSize(): Int = properties.effectiveRetryBatchSize()

    private fun consumedPendingBefore(head: RecordedActivity, countsAttempt: Boolean): Boolean {
        val pageSize = batchSize()
        var page = pendingBefore(head, afterId = 0L, pageSize)
        while (page.isNotEmpty()) {
            if (!page.all { consume(it, countsAttempt) }) return false
            if (page.size < pageSize) return true
            page = pendingBefore(head, afterId = page.last().id, pageSize)
        }
        return true
    }

    private fun pendingBefore(head: RecordedActivity, afterId: Long, pageSize: Int): List<RecordedActivity> =
        readCommitted.execute {
            activityOutboxRepository.findPendingBefore(head, afterId, properties.effectiveMaxAttempts(), pageSize)
        }

    private fun consume(activity: RecordedActivity, countsAttempt: Boolean): Boolean = try {
        awardTitlesUseCase.handleRecordedActivity(activity)
        true
    } catch (failure: Exception) {
        afterFailure(activity, failure, countsAttempt)
    }

    private fun afterFailure(activity: RecordedActivity, failure: Exception, countsAttempt: Boolean): Boolean {
        if (memberGone(activity)) return discardOfGoneMember(activity)
        if (countsAttempt) {
            recordRetryFailure(activity, failure)
        } else {
            log.error(FAILED_WILL_RETRY, activity.memberPk, activity.activityType, activity.id, failure)
        }
        return false
    }

    private fun memberGone(activity: RecordedActivity): Boolean =
        readCommitted.execute { memberRepository.findById(MemberPk.of(activity.memberPk)) } == null

    private fun discardOfGoneMember(activity: RecordedActivity): Boolean {
        val deleted = readCommitted.execute {
            activityOutboxRepository.deleteRetryable(activity.id, properties.effectiveMaxAttempts())
        }
        if (deleted == true) log.info(DISCARDED_GONE_MEMBER, activity.memberPk, activity.activityType, activity.id)
        return true
    }

    private fun recordRetryFailure(activity: RecordedActivity, failure: Exception) {
        val maxAttempts = properties.effectiveMaxAttempts()
        val attempts = readCommitted.execute { activityOutboxRepository.increaseAttempts(activity.id, maxAttempts) }
        log.error(RETRY_FAILED, activity.memberPk, activity.activityType, activity.id, attempts, failure)
        if (attempts != null && attempts >= maxAttempts) {
            log.error(GAVE_UP, activity.memberPk, activity.activityType, activity.id, attempts)
        }
    }

    private inner class RetryTick(private val createdBefore: LocalDateTime) {

        private val blockedMembers = mutableSetOf<Long>()

        private var budget = batchSize()

        fun run(firstPage: List<RecordedActivity>) {
            var page = firstPage
            var requested = budget
            while (page.isNotEmpty()) {
                page.forEach(::processUnlessBlocked)
                if (budget <= 0 || page.size < requested) return
                requested = budget
                page = retryableAfter(createdBefore, page.last().id, blockedMembers.toSet(), requested)
            }
        }

        private fun processUnlessBlocked(activity: RecordedActivity) {
            if (activity.memberPk in blockedMembers) return
            budget--
            if (!processChain(activity, countsAttempt = true)) blockedMembers.add(activity.memberPk)
        }
    }

    private companion object {
        const val FAILED_WILL_RETRY = "칭호 부여 처리 실패(아웃박스 행은 주기 작업이 다시 처리합니다): " +
            "memberId={}, activityType={}, outboxId={}"
        const val RETRY_FAILED = "칭호 부여 재처리 실패: memberId={}, activityType={}, outboxId={}, attempts={}"
        const val GAVE_UP = "칭호 부여 재시도 상한에 도달해 이 활동을 더 처리하지 않습니다(아웃박스 행은 남겨 둡니다): " +
            "memberId={}, activityType={}, outboxId={}, attempts={}"
        const val DISCARDED_GONE_MEMBER = "탈퇴한 회원의 칭호 활동이라 집계하지 않고 아웃박스 행을 지웁니다: " +
            "memberId={}, activityType={}, outboxId={}"
    }
}
