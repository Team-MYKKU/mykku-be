package com.example.mykku.admin.dto.feed

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.web.toUploadFiles
import com.example.mykku.feed.application.dto.UpdateFeedCommand
import com.example.mykku.feed.policy.FeedLimits
import com.fasterxml.jackson.annotation.JsonIgnore
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Size
import org.springframework.web.multipart.MultipartFile

data class OfficialFeedUpdateRequest(
    @field:Size(max = OfficialFeedLimits.TITLE_MAX_LENGTH, message = OfficialFeedLimits.TITLE_SIZE_MESSAGE)
    val title: String? = null,

    @field:Size(max = FeedLimits.CONTENT_MAX_LENGTH, message = OfficialFeedLimits.CONTENT_SIZE_MESSAGE)
    val content: String? = null,

    @field:Size(max = FeedLimits.TAG_MAX_COUNT, message = OfficialFeedLimits.TAG_COUNT_MESSAGE)
    val tags: List<String?>? = null,

    val deleteImageIds: List<Long?>? = null
) {
    @get:JsonIgnore
    @get:AssertTrue(message = BLANK_TEXT_MESSAGE)
    val isTextNotBlankWhenSent: Boolean
        get() = (title?.isNotBlank() ?: true) && (content?.isNotBlank() ?: true)

    @get:JsonIgnore
    @get:AssertTrue(message = OfficialFeedLimits.TAG_NULL_MESSAGE)
    val isTagsWithoutNull: Boolean
        get() = tags.orEmpty().none { it == null }

    @get:JsonIgnore
    @get:AssertTrue(message = DELETE_IMAGE_IDS_NULL_MESSAGE)
    val isDeleteImageIdsWithoutNull: Boolean
        get() = deleteImageIds.orEmpty().none { it == null }

    fun toCommand(feedId: Long, images: List<MultipartFile>): UpdateFeedCommand = UpdateFeedCommand(
        feedId = feedId,
        title = title,
        content = content,
        tags = tags?.filterNotNull(),
        deleteImageIds = deleteImageIds.orEmpty().filterNotNull(),
        newImages = images.toUploadFiles(),
        boardScope = ViewerScope.ADMIN
    )

    companion object {
        const val BLANK_TEXT_MESSAGE = "제목과 내용은 보낼 때 비워 둘 수 없습니다"
        const val DELETE_IMAGE_IDS_NULL_MESSAGE = "deleteImageIds에 빈 값(null)이 있습니다"
    }
}
