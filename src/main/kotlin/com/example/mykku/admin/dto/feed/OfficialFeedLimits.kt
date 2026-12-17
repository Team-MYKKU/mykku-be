package com.example.mykku.admin.dto.feed

import com.example.mykku.feed.policy.FeedLimits

object OfficialFeedLimits {
    const val TITLE_MAX_LENGTH = 255
    const val TITLE_REQUIRED_MESSAGE = "제목은 필수입니다"
    const val CONTENT_REQUIRED_MESSAGE = "내용은 필수입니다"
    const val TITLE_SIZE_MESSAGE = "제목은 ${TITLE_MAX_LENGTH}자 이하여야 합니다"
    const val CONTENT_SIZE_MESSAGE = "내용은 ${FeedLimits.CONTENT_MAX_LENGTH}자 이하여야 합니다"
    const val TAG_COUNT_MESSAGE = "태그는 ${FeedLimits.TAG_MAX_COUNT}개 이하여야 합니다"
    const val TAG_NULL_MESSAGE = "tags에 빈 값(null)이 있습니다"
}
