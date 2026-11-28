package com.example.mykku.feed.exception

import com.example.mykku.common.exception.BaseDomainException
import com.example.mykku.common.exception.CommonErrorCode

class FeedsNotInBoardException(
    val invalidFeedIds: List<Long>
) : BaseDomainException(CommonErrorCode.INVALID_INPUT, "$MESSAGE: $invalidFeedIds") {

    companion object {
        const val MESSAGE = "이 게시판의 글이 아닌 ID가 있어 아무것도 지우지 않았습니다"
    }
}
