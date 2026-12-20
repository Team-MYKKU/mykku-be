package com.example.mykku.event.application.usecase

import com.example.mykku.event.application.dto.EventDetailResult
import com.example.mykku.event.application.dto.EventImageResult
import com.example.mykku.event.application.dto.GetEventQuery
import com.example.mykku.event.application.port.input.GetEventUseCase
import com.example.mykku.event.application.port.output.EventImageRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.entity.EventImage
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.exception.EventException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime

@Service
class GetEventUseCaseImpl(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val eventImageRepository: EventImageRepository,
    private val eventWinnerRepository: EventWinnerRepository
) : GetEventUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetEventQuery): EventDetailResult {
        val scope = query.scope.requireViewer()
        val event = eventRepository.findById(EventId.of(query.eventId))
            ?: throw EventException.eventNotFound()
        event.requireVisibleTo(scope)

        val images = eventImageRepository.findByEventIds(listOf(event.id))
        val isWinner = eventWinnerRepository.findByEventIdAndMemberId(event.id, query.memberPk) != null

        return toResult(event, images, isWinner)
    }

    private fun toResult(event: Event, images: List<EventImage>, isWinner: Boolean): EventDetailResult {
        return EventDetailResult(
            id = event.id.value,
            title = event.title,
            subTitle = event.subTitle,
            description = event.description,
            startedAt = event.startedAt,
            expiredAt = event.expiredAt,
            status = event.resolveStatus(LocalDateTime.now(clock)),
            thumbnailUrl = event.thumbnailUrl,
            images = images.sortedBy { it.orderIndex }.map {
                EventImageResult(url = it.url, orderIndex = it.orderIndex)
            },
            createdAt = event.createdAt,
            isWinner = isWinner
        )
    }
}
