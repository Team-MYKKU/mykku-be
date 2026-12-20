package com.example.mykku.like.application.dto

data class LikeDailyMessageCommentCommand(
    val memberPk: Long,
    val dailyMessageCommentId: Long
)

data class UnlikeDailyMessageCommentCommand(
    val memberPk: Long,
    val dailyMessageCommentId: Long
)
