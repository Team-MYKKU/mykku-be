package com.example.mykku.feed.application.dto

data class GetPinnedFeedsQuery(
    val boardId: Long,
    val memberPk: Long?
)
