package com.example.mykku.achievement.application.event

import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.TaskExecutor
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class ActivityEventListener(
    private val awardTitlesUseCase: AwardTitlesUseCase,
    @param:Qualifier("titleAwardExecutor") private val titleAwardExecutor: TaskExecutor
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun handleActivityEvent(event: ActivityEvent) {
        titleAwardExecutor.execute(TitleAwardTask(event) { award(event) })
    }

    private fun award(event: ActivityEvent) {
        try {
            awardTitlesUseCase.handleActivity(event.memberId, event.activityType)
        } catch (e: Exception) {
            log.error("칭호 부여 처리 실패: memberId={}, activityType={}", event.memberId, event.activityType, e)
        }
    }
}
