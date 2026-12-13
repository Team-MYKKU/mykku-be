package com.example.mykku.feed.exception

import com.example.mykku.common.exception.BaseDomainException
import com.example.mykku.common.exception.CommonErrorCode

class PinnedFeedChangedException(
    val boardId: Long,
    val currentFeedId: Long?
) : BaseDomainException(CommonErrorCode.RESOURCE_LOCK_CONFLICT, "$MESSAGE: boardId=$boardId, current=$currentFeedId") {

    companion object {
        const val MESSAGE = "화면을 연 뒤 이 게시판의 고정 글이 바뀌었습니다. 새로고침해 지금 고정 글을 확인하세요"
    }
}
