package com.example.mykku.block.application.dto

import org.springframework.data.domain.Pageable

data class GetMemberBlocksQuery(
    val memberPk: Long,
    val pageable: Pageable
)

data class GetKeywordBlocksQuery(
    val memberPk: Long,
    val pageable: Pageable
)
