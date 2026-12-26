package com.example.mykku.feed.application.dto

import com.example.mykku.common.domain.vo.ViewerScope
import org.springframework.data.domain.Pageable

data class SearchBoardFeedsQuery(
    val keyword: String,
    val boardId: Long,
    val memberPk: Long?,
    val pageable: Pageable,
    val scope: ViewerScope
)
