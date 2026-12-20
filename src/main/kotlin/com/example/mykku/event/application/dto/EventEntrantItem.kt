package com.example.mykku.event.application.dto

import java.time.LocalDateTime

data class EventEntrantItem(
    val entryId: Long,
    val memberPk: Long?,
    val enteredAt: LocalDateTime
)
