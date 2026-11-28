package com.example.mykku.feed.application.port.input

import com.example.mykku.feed.application.dto.BulkDeleteFeedsCommand
import com.example.mykku.feed.application.dto.BulkDeleteFeedsResult

interface AdminBulkDeleteFeedsUseCase {
    fun execute(command: BulkDeleteFeedsCommand): BulkDeleteFeedsResult

    companion object {
        const val MAX_FEEDS_PER_CALL = 500
    }
}
