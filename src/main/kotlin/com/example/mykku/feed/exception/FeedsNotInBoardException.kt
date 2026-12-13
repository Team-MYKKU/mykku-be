package com.example.mykku.feed.exception

import com.example.mykku.common.exception.BaseDomainException
import com.example.mykku.common.exception.CommonErrorCode

class FeedsNotInBoardException(
    val invalidFeedIds: List<Long>,
    val responseMessage: String = MESSAGE
) : BaseDomainException(CommonErrorCode.INVALID_INPUT, "$responseMessage: $invalidFeedIds") {

    companion object {
        const val MESSAGE = "이 게시판의 글이 아닌 ID가 있어 아무것도 지우지 않았습니다"
        const val PIN_MESSAGE = "이 게시판의 글만 고정할 수 있습니다"

        fun forPin(feedId: Long): FeedsNotInBoardException = FeedsNotInBoardException(listOf(feedId), PIN_MESSAGE)
    }
}
