package com.example.mykku.admin.dto.board

import com.example.mykku.feed.application.dto.PinBoardFeedCommand
import jakarta.validation.constraints.NotNull

data class PinFeedRequest(
    @field:NotNull(message = "feedId는 필수입니다")
    val feedId: Long? = null
) {
    fun toCommand(boardId: Long): PinBoardFeedCommand = PinBoardFeedCommand(boardId = boardId, feedId = feedId!!)
}
