package com.example.mykku.notification.application.port.output

interface NotificationBlockFilterPort {
    fun getHiddenMemberIds(memberPk: Long): Set<Long>
}
