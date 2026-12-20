package com.example.mykku.notification.application.dto

import org.springframework.data.domain.Pageable

data class GetNotificationsQuery(
    val memberPk: Long,
    val pageable: Pageable
)

data class GetUnreadNotificationsQuery(
    val memberPk: Long,
    val pageable: Pageable
)

data class GetUnreadCountQuery(
    val memberPk: Long
)
