package com.example.mykku.like.application.dto

import com.example.mykku.common.domain.vo.ViewerScope

data class LikeFeedCommentCommand(
    val memberPk: Long,
    val feedCommentId: Long,
    val scope: ViewerScope
)

data class UnlikeFeedCommentCommand(
    val memberPk: Long,
    val feedCommentId: Long
)
