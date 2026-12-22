package com.example.mykku.like.application.dto

import com.example.mykku.common.domain.vo.ViewerScope

data class LikeDailyMessageCommentCommand(
    val memberPk: Long,
    val dailyMessageCommentId: Long,
    val scope: ViewerScope
)

data class UnlikeDailyMessageCommentCommand(
    val memberPk: Long,
    val dailyMessageCommentId: Long
)
