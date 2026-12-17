package com.example.mykku.notification.application.port.output

import com.example.mykku.notification.application.event.CommunityNotificationEvent

interface NotificationEventPublisher {
    fun publish(event: CommunityNotificationEvent)
}
