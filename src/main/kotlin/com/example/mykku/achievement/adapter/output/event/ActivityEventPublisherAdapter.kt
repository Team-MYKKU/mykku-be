package com.example.mykku.achievement.adapter.output.event

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.application.port.output.ActivityOutboxRepository
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component

@Component
class ActivityEventPublisherAdapter(
    private val applicationEventPublisher: ApplicationEventPublisher,
    private val activityOutboxRepository: ActivityOutboxRepository
) : ActivityEventPublisher {

    override fun publish(event: ActivityEvent) {
        val outboxId = activityOutboxRepository.appendInCurrentTransaction(event)
        applicationEventPublisher.publishEvent(event.copy(outboxId = outboxId))
    }
}
