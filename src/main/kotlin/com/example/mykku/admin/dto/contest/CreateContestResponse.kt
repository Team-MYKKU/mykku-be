package com.example.mykku.admin.dto.contest

import com.example.mykku.contest.adapter.input.web.ContestImageResponse
import com.example.mykku.contest.application.dto.CreateContestResult
import java.time.LocalDateTime

data class CreateContestResponse(
    val id: Long,
    val title: String,
    val subTitle: String?,
    val description: String?,
    val startedAt: LocalDateTime,
    val expiredAt: LocalDateTime,
    val thumbnailUrl: String,
    val images: List<ContestImageResponse>,
    val tags: List<String>,
    val createdAt: LocalDateTime
) {
    companion object {
        fun from(result: CreateContestResult): CreateContestResponse {
            return CreateContestResponse(
                id = result.id,
                title = result.title,
                subTitle = result.subTitle,
                description = result.description,
                startedAt = result.startedAt,
                expiredAt = result.expiredAt,
                thumbnailUrl = result.thumbnailUrl,
                images = result.images.map { ContestImageResponse.from(it) },
                tags = result.tags,
                createdAt = result.createdAt
            )
        }
    }
}
