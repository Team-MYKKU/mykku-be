package com.example.mykku.feed.application.dto

import com.example.mykku.feed.application.port.input.AdminBulkDeleteFeedsUseCase
import com.example.mykku.feed.domain.vo.BoardFeedFilter

sealed interface BulkDeleteFeedsCommand {
    val boardId: Long
    val mode: String

    data class ByIds(override val boardId: Long, val feedIds: List<Long>) : BulkDeleteFeedsCommand {
        override val mode: String = "ids"

        init {
            require(feedIds.size in 1..AdminBulkDeleteFeedsUseCase.MAX_FEEDS_PER_CALL) {
                "feedIds는 1~${AdminBulkDeleteFeedsUseCase.MAX_FEEDS_PER_CALL}개여야 합니다: ${feedIds.size}"
            }
        }
    }

    data class ByFilter(override val boardId: Long, val filter: BoardFeedFilter) : BulkDeleteFeedsCommand {
        override val mode: String = "condition"

        init {
            require(!filter.isEmpty) { "조건 삭제에는 createdBefore나 keyword가 있어야 합니다" }
        }
    }
}

data class BulkDeleteFeedsResult(
    val deletedCount: Int,
    val remainingCount: Long
)
