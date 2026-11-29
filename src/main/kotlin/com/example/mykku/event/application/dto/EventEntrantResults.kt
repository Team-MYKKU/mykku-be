package com.example.mykku.event.application.dto

import com.example.mykku.event.domain.entity.Event
import com.example.mykku.member.domain.entity.Member
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import java.time.LocalDateTime

data class GetEventEntrantsQuery(
    val eventId: Long,
    val pageable: Pageable
)

data class DrawEventEntrantsQuery(
    val eventId: Long,
    val count: Int
)

data class EventEntrantResult(
    val entryId: Long,
    val memberId: String?,
    val nickname: String?,
    val withdrawn: Boolean,
    val enteredAt: LocalDateTime
) {
    companion object {
        fun of(item: EventEntrantItem, member: Member?): EventEntrantResult = EventEntrantResult(
            entryId = item.entryId,
            memberId = member?.memberId,
            nickname = member?.nickname,
            withdrawn = member == null,
            enteredAt = item.enteredAt
        )
    }
}

data class EventEntrantsResult(
    val eventId: Long,
    val title: String,
    val startedAt: LocalDateTime,
    val expiredAt: LocalDateTime,
    val content: List<EventEntrantResult>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val isLast: Boolean
) {
    companion object {
        fun of(event: Event, page: Page<EventEntrantItem>, content: List<EventEntrantResult>): EventEntrantsResult =
            EventEntrantsResult(
                eventId = event.id.value,
                title = event.title,
                startedAt = event.startedAt,
                expiredAt = event.expiredAt,
                content = content,
                page = page.number,
                size = page.size,
                totalElements = page.totalElements,
                totalPages = page.totalPages,
                isLast = page.isLast
            )
    }
}

data class DrawnEntrantResult(
    val memberId: String,
    val nickname: String?
)

data class DrawEventEntrantsResult(
    val eventId: Long,
    val entrantCount: Int,
    val eligibleCount: Int,
    val winners: List<DrawnEntrantResult>
)
