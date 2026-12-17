package com.example.mykku.notification.adapter.output.event

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "notification.community", ignoreInvalidFields = true)
class CommunityNotificationProperties {
    var enabled: Boolean = false
    var receiverAllowlist: List<String> = emptyList()
}
