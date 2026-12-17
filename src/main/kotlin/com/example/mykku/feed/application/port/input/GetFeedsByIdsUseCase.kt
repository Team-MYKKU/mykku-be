package com.example.mykku.feed.application.port.input

import com.example.mykku.feed.application.dto.GetFeedsByIdsQuery
import com.example.mykku.feed.application.dto.PagedFeedsResult

interface GetFeedsByIdsUseCase {
    fun execute(query: GetFeedsByIdsQuery): PagedFeedsResult
}
