package com.example.mykku.admin.dto.board

import com.example.mykku.feed.application.dto.PinBoardFeedCommand
import jakarta.validation.constraints.NotNull

data class PinFeedRequest(
    @field:NotNull(message = FEED_ID_REQUIRED_MESSAGE)
    val feedId: Long? = null
) {
    fun toCommand(boardId: Long): PinBoardFeedCommand = PinBoardFeedCommand(boardId = boardId, feedId = feedId!!)

    companion object {
        const val FEED_ID_REQUIRED_MESSAGE = "feedId는 필수입니다"
    }
}
