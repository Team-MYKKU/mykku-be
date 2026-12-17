package com.example.mykku.like.adapter.input.web.dto

import com.example.mykku.like.application.dto.LikeBoardInfoResult
import com.example.mykku.like.application.dto.LikeBoardResult
import com.example.mykku.like.application.dto.LikeDailyMessageCommentResult
import com.example.mykku.like.application.dto.LikeFeedCommentResult
import com.example.mykku.like.application.dto.LikeFeedResult

data class LikeFeedResponse(
    val id: Long,
    val memberId: String?,
    val feedId: Long
) {
    companion object {
        fun from(result: LikeFeedResult, memberId: String?): LikeFeedResponse {
            return LikeFeedResponse(
                id = result.id,
                memberId = memberId,
                feedId = result.feedId
            )
        }
    }
}

data class LikeFeedCommentResponse(
    val id: Long,
    val memberId: String?,
    val feedCommentId: Long
) {
    companion object {
        fun from(result: LikeFeedCommentResult, memberId: String?): LikeFeedCommentResponse {
            return LikeFeedCommentResponse(
                id = result.id,
                memberId = memberId,
                feedCommentId = result.feedCommentId
            )
        }
    }
}

data class LikeBoardResponse(
    val id: Long,
    val memberId: String?,
    val boardId: Long
) {
    companion object {
        fun from(result: LikeBoardResult, memberId: String?): LikeBoardResponse {
            return LikeBoardResponse(
                id = result.id,
                memberId = memberId,
                boardId = result.boardId
            )
        }
    }
}

data class LikeBoardInfoResponse(
    val id: Long,
    val title: String,
    val logo: String
) {
    companion object {
        fun from(result: LikeBoardInfoResult): LikeBoardInfoResponse {
            return LikeBoardInfoResponse(
                id = result.id,
                title = result.title,
                logo = result.logo
            )
        }
    }
}

data class LikeDailyMessageCommentResponse(
    val id: Long,
    val memberId: String?,
    val dailyMessageCommentId: Long
) {
    companion object {
        fun from(result: LikeDailyMessageCommentResult, memberId: String?): LikeDailyMessageCommentResponse {
            return LikeDailyMessageCommentResponse(
                id = result.id,
                memberId = memberId,
                dailyMessageCommentId = result.dailyMessageCommentId
            )
        }
    }
}
