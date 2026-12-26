package com.example.mykku.achievement.application.usecase

import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.dto.RetryRecordedActivitiesCommand
import com.example.mykku.achievement.application.event.RecordedActivityRetryTask
import com.example.mykku.achievement.application.port.input.RetryRecordedActivitiesUseCase
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.util.concurrent.Executor

@Service
class RetryRecordedActivitiesUseCaseImpl(
    private val recordedActivityProcessor: RecordedActivityProcessor,
    @param:Qualifier("titleAwardExecutor") private val titleAwardExecutor: Executor
) : RetryRecordedActivitiesUseCase {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun execute(command: RetryRecordedActivitiesCommand) {
        val pending = recordedActivityProcessor.retryable(command.createdBefore)
        if (pending.isEmpty()) return
        log.info(RETRYING, pending.size, pending.first().id)
        titleAwardExecutor.execute(RecordedActivityRetryTask(pending) { retry(pending, command.createdBefore) })
    }

    private fun retry(pending: List<RecordedActivity>, createdBefore: LocalDateTime) {
        try {
            recordedActivityProcessor.processInOrder(pending, createdBefore)
        } catch (failure: Exception) {
            log.error(RETRY_FAILED, pending.size, pending.first().id, failure)
        }
    }

    private companion object {
        const val RETRYING = "처리하지 못한 칭호 활동을 다시 처리합니다: count={}, firstOutboxId={}"
        const val RETRY_FAILED = "처리하지 못한 칭호 활동 재처리가 중간에 멈췄습니다(남은 행은 다음 주기에 다시 고릅니다): " +
            "count={}, firstOutboxId={}"
    }
}
