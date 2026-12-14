package com.example.mykku.admin.dto.event

import com.example.mykku.event.adapter.input.web.EventImageResponse
import com.example.mykku.event.application.dto.CreateEventResult
import java.time.LocalDateTime

data class CreateEventResponse(
    val id: Long,
    val title: String,
    val subTitle: String?,
    val description: String?,
    val startedAt: LocalDateTime,
    val expiredAt: LocalDateTime,
    val thumbnailUrl: String,
    val images: List<EventImageResponse>,
    val createdAt: LocalDateTime
) {
    companion object {
        fun from(result: CreateEventResult): CreateEventResponse {
            return CreateEventResponse(
                id = result.id,
                title = result.title,
                subTitle = result.subTitle,
                description = result.description,
                startedAt = result.startedAt,
                expiredAt = result.expiredAt,
                thumbnailUrl = result.thumbnailUrl,
                images = result.images.map { EventImageResponse.from(it) },
                createdAt = result.createdAt
            )
        }
    }
}
