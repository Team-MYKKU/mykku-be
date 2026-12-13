package com.example.mykku.feed.application.port.input

import com.example.mykku.feed.application.dto.GetPinnedFeedsQuery
import com.example.mykku.feed.application.dto.PinnedFeedsResult

interface GetPinnedFeedsUseCase {
    fun execute(query: GetPinnedFeedsQuery): PinnedFeedsResult
}
