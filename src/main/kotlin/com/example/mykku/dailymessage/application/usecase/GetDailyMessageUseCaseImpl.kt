package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.dailymessage.application.dto.DailyMessageResult
import com.example.mykku.dailymessage.application.dto.GetDailyMessageQuery
import com.example.mykku.dailymessage.application.port.input.GetDailyMessageUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.dailymessage.exception.DailyMessageException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetDailyMessageUseCaseImpl(
    private val dailyMessageRepository: DailyMessageRepository,
    private val activityEventPublisher: ActivityEventPublisher
) : GetDailyMessageUseCase {

    override fun execute(query: GetDailyMessageQuery): DailyMessageResult {
        val dailyMessage = dailyMessageRepository.findById(DailyMessageId.of(query.id))
            ?: throw DailyMessageException.dailyMessageNotFound()
        dailyMessage.requireVisibleTo(query.scope)

        query.memberPk?.let { activityEventPublisher.publish(ActivityEvent(it, ActivityType.DAILYMESSAGE_VIEW)) }

        return DailyMessageResult.from(dailyMessage)
    }
}
