package com.example.mykku.feed.application.port.input

import com.example.mykku.feed.application.dto.PinBoardFeedCommand

interface PinBoardFeedUseCase {
    fun pin(command: PinBoardFeedCommand)
    fun unpin(boardId: Long)
}
