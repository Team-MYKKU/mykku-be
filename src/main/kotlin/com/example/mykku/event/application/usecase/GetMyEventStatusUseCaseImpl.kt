package com.example.mykku.event.application.usecase

import com.example.mykku.common.util.KstTime
import com.example.mykku.event.application.dto.AttendanceStatusResult
import com.example.mykku.event.application.dto.EntryStatusResult
import com.example.mykku.event.application.dto.GetMyEventStatusQuery
import com.example.mykku.event.application.dto.MyEventStatusResult
import com.example.mykku.event.application.port.input.GetMyEventStatusUseCase
import com.example.mykku.event.application.port.output.EventAttendanceRepository
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.findDatesIn
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime

@Service
class GetMyEventStatusUseCaseImpl(
    private val clock: Clock,
    private val eventRepository: EventRepository,
    private val eventAttendanceRepository: EventAttendanceRepository,
    private val eventEntryRepository: EventEntryRepository
) : GetMyEventStatusUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetMyEventStatusQuery): MyEventStatusResult {
        val now = KstTime.now(clock)
        val event = eventRepository.findById(EventId.of(query.eventId)) ?: throw EventException.eventNotFound()
        return when (event.type) {
            EventType.GENERAL, EventType.GOOGLE_FORM -> statusWithoutParticipation(event, now)
            EventType.ATTENDANCE -> attendanceStatus(event, query.memberId, now)
            EventType.ENTRY -> entryStatus(event, query.memberId, now)
        }
    }

    private fun statusWithoutParticipation(event: Event, now: LocalDateTime): MyEventStatusResult {
        return MyEventStatusResult.of(event, now, attendance = null, entry = null)
    }

    private fun attendanceStatus(event: Event, memberId: Long, now: LocalDateTime): MyEventStatusResult {
        val attendedDates = eventAttendanceRepository.findDatesIn(event.id, memberId, event.attendancePeriod())
        val attendance = AttendanceStatusResult.of(event, now, attendedDates)
        return MyEventStatusResult.of(event, now, attendance = attendance, entry = null)
    }

    private fun entryStatus(event: Event, memberId: Long, now: LocalDateTime): MyEventStatusResult {
        val hasEntered = eventEntryRepository.existsByEventIdAndMemberId(event.id, memberId)
        val entry = EntryStatusResult.of(event, now, hasEntered)
        return MyEventStatusResult.of(event, now, attendance = null, entry = entry)
    }
}
