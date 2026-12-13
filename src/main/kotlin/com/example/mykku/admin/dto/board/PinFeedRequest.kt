package com.example.mykku.admin.dto.board

import com.example.mykku.feed.application.dto.ExpectedPinnedFeed
import com.example.mykku.feed.application.dto.PinBoardFeedCommand
import com.fasterxml.jackson.annotation.JsonIgnore
import jakarta.validation.constraints.NotNull

class PinFeedRequest {
    @field:NotNull(message = FEED_ID_REQUIRED_MESSAGE)
    var feedId: Long? = null

    var expectedPinnedFeedId: Long? = null
        set(value) {
            field = value
            expectedPinnedFeedIdSent = true
        }

    @get:JsonIgnore
    var expectedPinnedFeedIdSent: Boolean = false
        private set

    fun toCommand(boardId: Long): PinBoardFeedCommand = PinBoardFeedCommand(boardId, feedId!!, expected())

    private fun expected(): ExpectedPinnedFeed =
        if (expectedPinnedFeedIdSent) ExpectedPinnedFeed.Exactly(expectedPinnedFeedId) else ExpectedPinnedFeed.Any

    companion object {
        const val FEED_ID_REQUIRED_MESSAGE = "feedId는 필수입니다"
    }
}
