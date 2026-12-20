package com.example.mykku.feed.application.dto

import org.springframework.data.domain.Pageable

data class ListFeedsQuery(
    val boardId: Long,
    val memberPk: Long?,
    val pageable: Pageable
)
