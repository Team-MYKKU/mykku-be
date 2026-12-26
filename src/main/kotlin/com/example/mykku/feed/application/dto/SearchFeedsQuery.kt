package com.example.mykku.feed.application.dto

import com.example.mykku.common.domain.vo.ViewerScope

data class SearchFeedsQuery(
    val keyword: String,
    val memberPk: Long?,
    val scope: ViewerScope
)
