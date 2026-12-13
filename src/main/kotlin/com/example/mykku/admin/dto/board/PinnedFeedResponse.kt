package com.example.mykku.admin.dto.board

import com.example.mykku.feed.application.dto.PinBoardFeedCommand

data class PinnedFeedResponse(
    val boardId: Long,
    val feedId: Long
) {
    companion object {
        fun from(command: PinBoardFeedCommand): PinnedFeedResponse = PinnedFeedResponse(command.boardId, command.feedId)
    }
}
