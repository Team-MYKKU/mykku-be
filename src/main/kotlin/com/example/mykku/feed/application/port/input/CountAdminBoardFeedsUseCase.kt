package com.example.mykku.feed.application.port.input

import com.example.mykku.feed.application.dto.AdminBoardFeedCountResult
import com.example.mykku.feed.domain.vo.BoardFeedFilter

interface CountAdminBoardFeedsUseCase {
    fun execute(boardId: Long, filter: BoardFeedFilter): AdminBoardFeedCountResult
}
