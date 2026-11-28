package com.example.mykku.feed.application.port.input

import com.example.mykku.feed.application.dto.AdminFeedDetailResult
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery

interface GetAdminBoardFeedUseCase {
    fun execute(query: GetAdminBoardFeedQuery): AdminFeedDetailResult
}
