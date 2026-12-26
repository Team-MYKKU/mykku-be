package com.example.mykku.notification.application.dto

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.notification.domain.vo.NotificationType

const val FEED_RESOURCE_TYPE = "FEED"

data class CreateNotificationCommand(
    val type: NotificationType,
    val senderPk: Long?,
    val receiverPk: Long,
    val content: String,
    val relatedResourceId: Long? = null,
    val relatedResourceType: String? = null,
    val dedupe: Boolean = false,
    val pushBody: String? = null,
    val contentVisibility: ContentVisibility
)

data class MarkAsReadCommand(
    val notificationId: Long,
    val memberPk: Long
)

data class MarkAllAsReadCommand(
    val memberPk: Long
)

data class DeleteNotificationCommand(
    val notificationId: Long,
    val memberPk: Long
)
