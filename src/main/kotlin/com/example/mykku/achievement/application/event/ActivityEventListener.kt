package com.example.mykku.achievement.application.event

import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.application.usecase.RecordedActivityProcessor
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import java.util.concurrent.Executor

@Component
class ActivityEventListener(
    private val awardTitlesUseCase: AwardTitlesUseCase,
    private val recordedActivityProcessor: RecordedActivityProcessor,
    @param:Qualifier("titleAwardExecutor") private val titleAwardExecutor: Executor
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleActivityEvent(event: ActivityEvent) {
        titleAwardExecutor.execute(TitleAwardTask(event) { award(event) })
    }

    private fun award(event: ActivityEvent) {
        try {
            awardOnce(event)
        } catch (e: Exception) {
            log.error("칭호 부여 처리 실패: memberId={}, activityType={}", event.memberPk, event.activityType, e)
        }
    }

    private fun awardOnce(event: ActivityEvent) {
        val outboxId = event.outboxId
        if (outboxId == null) {
            awardTitlesUseCase.handleActivity(event.memberPk, event.activityType)
            return
        }
        recordedActivityProcessor.process(RecordedActivity(outboxId, event.memberPk, event.activityType))
    }
}
