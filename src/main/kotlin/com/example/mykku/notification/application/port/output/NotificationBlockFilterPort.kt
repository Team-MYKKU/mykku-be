package com.example.mykku.notification.application.port.output

interface NotificationBlockFilterPort {
    fun getHiddenMemberIds(memberId: Long): Set<Long>
}
