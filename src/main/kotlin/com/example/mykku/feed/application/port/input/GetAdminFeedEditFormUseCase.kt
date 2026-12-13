package com.example.mykku.feed.application.port.input

import com.example.mykku.feed.application.dto.AdminFeedEditResult
import com.example.mykku.feed.application.dto.GetAdminBoardFeedQuery

interface GetAdminFeedEditFormUseCase {
    fun execute(query: GetAdminBoardFeedQuery): AdminFeedEditResult
}
