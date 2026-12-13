package com.example.mykku.feed.application.dto

data class GetPinnedFeedsQuery(
    val boardId: Long,
    val memberId: Long?
)
