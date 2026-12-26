package com.example.mykku.like.application.dto

import com.example.mykku.common.domain.vo.ViewerScope

data class LikeFeedCommand(
    val memberPk: Long,
    val feedId: Long,
    val likerNickname: String?,
    val scope: ViewerScope
)

data class UnlikeFeedCommand(
    val memberPk: Long,
    val feedId: Long
)
