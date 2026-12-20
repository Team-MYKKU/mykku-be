package com.example.mykku.feed.application.dto

import org.springframework.data.domain.Pageable

data class GetMyFeedsQuery(
    val memberPk: Long,
    val pageable: Pageable
)
