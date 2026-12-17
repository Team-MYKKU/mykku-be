package com.example.mykku.feed.adapter.input.web.dto

import com.example.mykku.feed.policy.FeedLimits
import jakarta.validation.constraints.Size

data class UpdateFeedRequestDto(
    val title: String?,

    @field:Size(max = FeedLimits.CONTENT_MAX_LENGTH, message = "내용은 ${FeedLimits.CONTENT_MAX_LENGTH}자 이하여야 합니다")
    val content: String?,

    val boardId: Long?,

    @field:Size(max = FeedLimits.TAG_MAX_COUNT, message = "태그는 ${FeedLimits.TAG_MAX_COUNT}개 이하여야 합니다")
    val tags: List<String>?,

    val deleteImageIds: List<Long>?
)
