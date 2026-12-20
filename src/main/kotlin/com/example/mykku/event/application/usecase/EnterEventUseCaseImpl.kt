package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.util.KstTime
import com.example.mykku.event.application.dto.EnterEventCommand
import com.example.mykku.event.application.dto.EntryStatusResult
import com.example.mykku.event.application.dto.MyEventStatusResult
import com.example.mykku.event.application.port.input.EnterEventUseCase
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.entity.EventEntry
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.domain.entity.Member
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime

@Service
class EnterEventUseCaseImpl(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val eventEntryRepository: EventEntryRepository
) : EnterEventUseCase {

    @Transactional
    override fun execute(command: EnterEventCommand, member: Member): MyEventStatusResult {
        val now = KstTime.now(clock)
        val event = findEnterableEvent(command.eventId, member.viewerScope(), now)
        member.requireProfileCompleted()
        enter(event, member.id.value)
        val entry = EntryStatusResult.of(event, now, hasEntered = true)
        return MyEventStatusResult.of(event, now, attendance = null, entry = entry)
    }

    private fun findEnterableEvent(eventId: Long, scope: ViewerScope, now: LocalDateTime): Event {
        val event = eventRepository.findById(EventId.of(eventId)) ?: throw EventException.eventNotFound()
        event.requireVisibleTo(scope)
        event.requireType(EventType.ENTRY)
        event.requireInProgress(now)
        return event
    }

    private fun enter(event: Event, memberPk: Long) {
        if (eventEntryRepository.existsByEventIdAndMemberId(event.id, memberPk)) {
            throw EventException.alreadyParticipated()
        }
        eventEntryRepository.save(EventEntry.create(event.id, memberPk))
    }
}
