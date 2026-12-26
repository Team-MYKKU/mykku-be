package com.example.mykku.dailymessage.application.dto

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import java.time.LocalDate

data class CreateDailyMessageCommand(
    val title: String,
    val content: String,
    val date: LocalDate,
    val visibility: ContentVisibility
)

data class UpdateDailyMessageCommand(
    val id: Long,
    val title: String,
    val content: String,
    val date: LocalDate
)

data class ChangeDailyMessageVisibilityCommand(
    val dailyMessageId: Long,
    val visibility: ContentVisibility
)

data class CreateDailyMessageCommentCommand(
    val dailyMessageId: Long,
    val memberPk: Long,
    val content: String,
    val parentCommentId: Long?,
    val scope: ViewerScope
)

data class UpdateDailyMessageCommentCommand(
    val commentId: Long,
    val memberPk: Long,
    val content: String,
    val scope: ViewerScope
)

data class DeleteDailyMessageCommentCommand(
    val commentId: Long,
    val memberPk: Long,
    val scope: ViewerScope
)
