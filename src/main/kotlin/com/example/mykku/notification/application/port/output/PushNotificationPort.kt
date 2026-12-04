package com.example.mykku.notification.application.port.output

import com.example.mykku.notification.application.dto.PushMessage

interface PushNotificationPort {
    fun send(message: PushMessage)
}
