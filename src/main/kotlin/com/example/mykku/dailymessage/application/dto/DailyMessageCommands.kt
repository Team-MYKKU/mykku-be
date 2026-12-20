package com.example.mykku.dailymessage.application.dto

import java.time.LocalDate

data class CreateDailyMessageCommand(
    val title: String,
    val content: String,
    val date: LocalDate
)

data class UpdateDailyMessageCommand(
    val id: Long,
    val title: String,
    val content: String,
    val date: LocalDate
)

data class CreateDailyMessageCommentCommand(
    val dailyMessageId: Long,
    val memberPk: Long,
    val content: String,
    val parentCommentId: Long?
)

data class UpdateDailyMessageCommentCommand(
    val commentId: Long,
    val memberPk: Long,
    val content: String
)
