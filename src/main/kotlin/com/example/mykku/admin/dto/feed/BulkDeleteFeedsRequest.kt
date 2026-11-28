package com.example.mykku.admin.dto.feed

import com.example.mykku.feed.application.dto.BulkDeleteFeedsCommand
import com.example.mykku.feed.application.port.input.AdminBulkDeleteFeedsUseCase
import com.example.mykku.feed.domain.vo.BoardFeedFilter
import com.fasterxml.jackson.annotation.JsonIgnore
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Size
import java.time.LocalDateTime

data class BulkDeleteFeedsRequest(
    @field:Size(min = 1, max = AdminBulkDeleteFeedsUseCase.MAX_FEEDS_PER_CALL, message = FEED_IDS_SIZE_MESSAGE)
    val feedIds: List<Long?>? = null,
    val createdBefore: LocalDateTime? = null,
    val keyword: String? = null
) {
    @get:JsonIgnore
    @get:AssertTrue(message = SINGLE_MODE_MESSAGE)
    val isSingleMode: Boolean
        get() = (feedIds != null) != !filter().isEmpty

    @get:JsonIgnore
    @get:AssertTrue(message = FEED_IDS_NULL_MESSAGE)
    val isFeedIdsWithoutNull: Boolean
        get() = feedIds.orEmpty().none { it == null }

    fun toCommand(boardId: Long): BulkDeleteFeedsCommand {
        val ids = feedIds ?: return BulkDeleteFeedsCommand.ByFilter(boardId, filter())
        return BulkDeleteFeedsCommand.ByIds(boardId, ids.filterNotNull())
    }

    private fun filter(): BoardFeedFilter = BoardFeedFilter.of(createdBefore, keyword)

    companion object {
        const val SINGLE_MODE_MESSAGE = "지울 글 ID 목록(feedIds)과 조건(createdBefore·keyword) 중 하나만 보내야 합니다"
        const val FEED_IDS_SIZE_MESSAGE =
            "feedIds는 1개 이상 ${AdminBulkDeleteFeedsUseCase.MAX_FEEDS_PER_CALL}개 이하로 보내야 합니다"
        const val FEED_IDS_NULL_MESSAGE = "feedIds에 빈 값(null)이 있습니다"
    }
}
