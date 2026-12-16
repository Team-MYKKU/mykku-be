package com.example.mykku.notification.adapter.output.event

import com.example.mykku.notification.application.event.CommunityNotificationEvent
import com.example.mykku.notification.application.port.output.NotificationEventPublisher
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.stereotype.Component

@Component
class NotificationEventPublisherAdapter(
    private val properties: CommunityNotificationProperties,
    private val applicationEventPublisher: ApplicationEventPublisher
) : NotificationEventPublisher {

    init {
        log.info(SETTINGS, properties.enabled, properties.receiverAllowlist)
        val invalidEntries = ReceiverAllowlist.parse(properties.receiverAllowlist).invalidEntries
        if (invalidEntries.isNotEmpty()) log.warn(INVALID_ALLOWLIST, invalidEntries)
    }

    override fun publish(event: CommunityNotificationEvent) {
        if (!properties.enabled) return
        if (!ReceiverAllowlist.parse(properties.receiverAllowlist).permits(event.feedAuthorId)) return
        applicationEventPublisher.publishEvent(event)
    }

    private companion object {
        val log = LoggerFactory.getLogger(NotificationEventPublisherAdapter::class.java)
        const val SETTINGS = "커뮤니티 알림 발행 설정: enabled={}, receiverAllowlist={}"
        const val INVALID_ALLOWLIST =
            "커뮤니티 알림 받는 회원 허용 목록에 회원 PK가 아닌 값이 있어 켜져 있어도 발행하지 않습니다: invalidEntries={}"
    }
}
