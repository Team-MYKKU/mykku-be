package com.example.mykku.admin.dto.feed

import com.example.mykku.feed.application.dto.AdminBoardFeedCountResult
import com.example.mykku.feed.application.dto.BulkDeleteFeedsResult

data class BoardFeedCountResponse(
    val count: Long,
    val maxFeedId: Long?
) {
    companion object {
        fun from(result: AdminBoardFeedCountResult): BoardFeedCountResponse =
            BoardFeedCountResponse(result.count, result.maxFeedId)
    }
}

data class BulkDeleteFeedsResponse(
    val deletedCount: Int,
    val remainingCount: Long
) {
    companion object {
        fun from(result: BulkDeleteFeedsResult): BulkDeleteFeedsResponse =
            BulkDeleteFeedsResponse(result.deletedCount, result.remainingCount)
    }
}

data class FeedsNotInBoardResponse(
    val code: String,
    val message: String,
    val invalidFeedIds: List<Long>
)
