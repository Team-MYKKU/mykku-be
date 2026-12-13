package com.example.mykku.feed.application.port.input

import com.example.mykku.feed.application.dto.PinBoardFeedCommand
import com.example.mykku.feed.application.dto.UnpinBoardFeedCommand

interface PinBoardFeedUseCase {
    fun pin(command: PinBoardFeedCommand)
    fun unpin(command: UnpinBoardFeedCommand)
}
