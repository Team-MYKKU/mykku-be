package com.example.mykku.feed.application.dto

data class PinBoardFeedCommand(
    val boardId: Long,
    val feedId: Long,
    val expected: ExpectedPinnedFeed = ExpectedPinnedFeed.Any
)

data class UnpinBoardFeedCommand(
    val boardId: Long,
    val expected: ExpectedPinnedFeed = ExpectedPinnedFeed.Any
)
