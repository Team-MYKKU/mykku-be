package com.example.mykku.feed.application.port.input

import com.example.mykku.feed.application.dto.AdminBoardFeedPageResult
import com.example.mykku.feed.application.dto.ListAdminBoardFeedsQuery

interface ListAdminBoardFeedsUseCase {
    fun execute(query: ListAdminBoardFeedsQuery): AdminBoardFeedPageResult
}
