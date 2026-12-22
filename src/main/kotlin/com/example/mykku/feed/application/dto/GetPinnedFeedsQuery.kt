package com.example.mykku.feed.application.dto

import com.example.mykku.common.domain.vo.ViewerScope

data class GetPinnedFeedsQuery(
    val boardId: Long,
    val memberPk: Long?,
    val scope: ViewerScope
)
