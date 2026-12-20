package com.example.mykku.feed.application.dto

import org.springframework.data.domain.Pageable

data class GetFeedCommentsQuery(
    val feedId: Long,
    val memberPk: Long?,
    val pageable: Pageable
)
