package com.example.mykku.event.application.dto

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.domain.vo.EventContent
import com.example.mykku.event.domain.vo.EventListFilter
import com.example.mykku.event.domain.vo.EventSortType
import com.example.mykku.event.domain.vo.EventType
import org.springframework.data.domain.Pageable
import java.time.LocalDate
import java.time.LocalDateTime

data class CreateEventCommand(
    val title: String,
    val subTitle: String?,
    val description: String?,
    val startedAt: LocalDateTime,
    val expiredAt: LocalDateTime,
    val thumbnailUrl: String,
    val images: List<EventImageCommand>,
    val type: EventType,
    val googleFormUrl: String?,
    val visibility: ContentVisibility
)

data class EventImageCommand(
    val url: String,
    val orderIndex: Int
)

data class EventListQuery(
    val filter: EventListFilter,
    val sortType: EventSortType,
    val page: Int,
    val size: Int,
    val scope: ViewerScope
)

data class SetEventWinnersCommand(
    val eventId: Long,
    val memberIds: List<String>,
    val dryRun: Boolean
)

data class GetMyEventWinnerStatusQuery(
    val eventId: Long,
    val memberPk: Long,
    val scope: ViewerScope
)

data class UpdateEventAcceptanceSpeechCommand(
    val winnerId: Long,
    val memberPk: Long,
    val acceptanceSpeech: String,
    val scope: ViewerScope
)

data class GetMyParticipatedEventsQuery(
    val memberPk: Long,
    val pageable: Pageable,
    val scope: ViewerScope
)

data class GetMyAwardEventsQuery(
    val memberPk: Long,
    val pageable: Pageable,
    val scope: ViewerScope
)

data class UpsertEventWinnerAnnouncementCommand(
    val eventId: Long,
    val title: String,
    val content: String,
    val announcedAt: LocalDate
)

data class AttendEventCommand(
    val eventId: Long
)

data class GetMyEventStatusQuery(
    val eventId: Long,
    val memberPk: Long,
    val scope: ViewerScope
)

data class GetEventGoogleFormQuery(
    val eventId: Long
)

data class EnterEventCommand(
    val eventId: Long
)

data class GetEventEntrantsQuery(
    val eventId: Long,
    val pageable: Pageable
)

data class DrawEventEntrantsQuery(
    val eventId: Long,
    val count: Int
)

data class UpdateEventCommand(
    val eventId: Long,
    val content: EventContent,
    val thumbnailUrl: String?,
    val keepImageUrls: List<String>,
    val newImageUrls: List<String>
)

data class GetEventQuery(
    val eventId: Long,
    val memberPk: Long,
    val scope: ViewerScope
)

data class GetEventForEditQuery(
    val eventId: Long
)

data class GetEventDeletionSummariesQuery(
    val eventIds: List<Long>
)

data class GetEventTypesByIdsQuery(
    val eventIds: List<Long>
)

data class GetEventWinnersQuery(
    val eventId: Long,
    val scope: ViewerScope
)

data class GetEventWinnerSelectionQuery(
    val eventId: Long
)

data class GetEventWinnerAnnouncementQuery(
    val eventId: Long,
    val scope: ViewerScope
)

data class DeleteEventCommand(
    val eventId: Long
)

data class ChangeEventVisibilityCommand(
    val eventId: Long,
    val visibility: ContentVisibility
)
