package com.example.mykku.admin.dto.feed

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.web.toUploadFiles
import com.example.mykku.feed.application.dto.CreateFeedCommand
import com.example.mykku.feed.policy.FeedLimits
import com.fasterxml.jackson.annotation.JsonIgnore
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.web.multipart.MultipartFile

data class OfficialFeedCreateRequest(
    @field:NotBlank(message = OfficialFeedLimits.TITLE_REQUIRED_MESSAGE)
    @field:Size(max = OfficialFeedLimits.TITLE_MAX_LENGTH, message = OfficialFeedLimits.TITLE_SIZE_MESSAGE)
    val title: String,

    @field:NotBlank(message = OfficialFeedLimits.CONTENT_REQUIRED_MESSAGE)
    @field:Size(max = FeedLimits.CONTENT_MAX_LENGTH, message = OfficialFeedLimits.CONTENT_SIZE_MESSAGE)
    val content: String,

    @field:Size(max = FeedLimits.TAG_MAX_COUNT, message = OfficialFeedLimits.TAG_COUNT_MESSAGE)
    val tags: List<String?> = emptyList()
) {
    @get:JsonIgnore
    @get:AssertTrue(message = OfficialFeedLimits.TAG_NULL_MESSAGE)
    val isTagsWithoutNull: Boolean
        get() = tags.none { it == null }

    fun toCommand(boardId: Long, images: List<MultipartFile>): CreateFeedCommand = CreateFeedCommand(
        title = title,
        content = content,
        boardId = boardId,
        images = images.toUploadFiles(),
        tags = tags.filterNotNull(),
        boardScope = ViewerScope.ADMIN,
        recordContestParticipation = false
    )
}
