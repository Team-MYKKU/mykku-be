package com.example.mykku.contest.adapter.input.web

import com.example.mykku.contest.application.dto.ContestDetailResult
import com.example.mykku.contest.application.dto.ContestImageResult
import com.example.mykku.contest.application.dto.ContestListResult
import com.example.mykku.contest.application.dto.CreateContestResult
import com.example.mykku.contest.application.dto.PagedContestsResult
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.domain.vo.ContestWinnerStatus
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

data class ContestImageResponse(
    val url: String,
    val orderIndex: Int
) {
    companion object {
        fun from(result: ContestImageResult): ContestImageResponse {
            return ContestImageResponse(
                url = result.url,
                orderIndex = result.orderIndex
            )
        }
    }
}

data class ContestListResponse(
    val id: Long,
    val title: String,
    val subTitle: String?,
    val description: String?,
    val startedAt: LocalDateTime,
    val expiredAt: LocalDateTime,
    val status: ContestStatusType,
    val thumbnailUrl: String,
    val tags: List<String>,
    val winnerStatus: ContestWinnerStatus,
    val winnerRank: Int?
) {
    companion object {
        private val WINNER_STATUSES = setOf(ContestStatusType.WINNER_SELECTING, ContestStatusType.WINNER_SELECTED)

        fun from(result: ContestListResult): ContestListResponse {
            return ContestListResponse(
                id = result.id,
                title = result.title,
                subTitle = result.subTitle,
                description = result.description,
                startedAt = result.startedAt,
                expiredAt = result.expiredAt,
                status = if (result.status in WINNER_STATUSES) ContestStatusType.EXPIRED else result.status,
                thumbnailUrl = result.thumbnailUrl,
                tags = result.tags,
                winnerStatus = result.winnerStatus,
                winnerRank = result.winnerRank
            )
        }
    }
}

data class PagedContestsResponse(
    val content: List<ContestListResponse>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val isLast: Boolean
) {
    companion object {
        fun from(result: PagedContestsResult): PagedContestsResponse {
            return PagedContestsResponse(
                content = result.content.map { ContestListResponse.from(it) },
                page = result.page,
                size = result.size,
                totalElements = result.totalElements,
                totalPages = result.totalPages,
                isLast = result.isLast
            )
        }
    }
}

data class ContestDetailResponse(
    val id: Long,
    val title: String,
    val subTitle: String?,
    val description: String?,
    val startedAt: LocalDateTime,
    val expiredAt: LocalDateTime,
    val status: ContestStatusType,
    val thumbnailUrl: String,
    val images: List<ContestImageResponse>,
    val tags: List<String>,
    val createdAt: LocalDateTime
) {
    companion object {
        fun from(result: ContestDetailResult): ContestDetailResponse {
            return ContestDetailResponse(
                id = result.id,
                title = result.title,
                subTitle = result.subTitle,
                description = result.description,
                startedAt = result.startedAt,
                expiredAt = result.expiredAt,
                status = result.status,
                thumbnailUrl = result.thumbnailUrl,
                images = result.images.map { ContestImageResponse.from(it) },
                tags = result.tags,
                createdAt = result.createdAt
            )
        }
    }
}
