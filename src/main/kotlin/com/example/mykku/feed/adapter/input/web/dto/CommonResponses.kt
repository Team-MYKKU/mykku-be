package com.example.mykku.feed.adapter.input.web.dto

import com.example.mykku.feed.application.dto.AuthorResult
import com.example.mykku.feed.application.dto.FeedImageResult
import com.example.mykku.feed.application.dto.TagResult
import com.example.mykku.role.adapter.input.web.RoleResponse

data class AuthorResponse(
    val memberId: String?,
    val nickname: String?,
    val profileImage: String,
    val role: RoleResponse?
) {
    companion object {
        fun from(result: AuthorResult): AuthorResponse = AuthorResponse(
            memberId = result.memberId,
            nickname = result.nickname,
            profileImage = result.profileImage,
            role = result.role?.let { RoleResponse.from(it) }
        )
    }
}

data class TagResponse(
    val title: String,
    val isContest: Boolean
) {
    companion object {
        fun from(result: TagResult): TagResponse = TagResponse(result.title, result.isContest)
    }
}

data class FeedImageResponse(
    val id: Long,
    val url: String,
    val width: Int,
    val height: Int
) {
    companion object {
        fun from(result: FeedImageResult): FeedImageResponse =
            FeedImageResponse(result.id, result.url, result.width, result.height)
    }
}
