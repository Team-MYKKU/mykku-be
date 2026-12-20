package com.example.mykku.event.application.usecase

import com.example.mykku.event.application.dto.EventDeletionSummaryResult
import com.example.mykku.event.application.dto.GetEventDeletionSummariesQuery
import com.example.mykku.event.application.port.input.GetEventDeletionSummariesUseCase
import com.example.mykku.event.application.port.output.EventAttendanceRepository
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.vo.EventId
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetEventDeletionSummariesUseCaseImpl(
    private val eventParticipationRepository: EventParticipationRepository,
    private val eventWinnerRepository: EventWinnerRepository,
    private val eventAttendanceRepository: EventAttendanceRepository,
    private val eventEntryRepository: EventEntryRepository
) : GetEventDeletionSummariesUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: GetEventDeletionSummariesQuery): Map<Long, EventDeletionSummaryResult> {
        val ids = query.eventIds.map { EventId.of(it) }
        val participationCounts = eventParticipationRepository.countByEventIds(ids)
        val winnerCounts = eventWinnerRepository.countByEventIds(ids)
        val attendanceCounts = eventAttendanceRepository.countByEventIds(ids)
        val entryCounts = eventEntryRepository.countByEventIds(ids)
        return query.eventIds.associateWith {
            EventDeletionSummaryResult(
                participationCount = participationCounts[it] ?: 0,
                winnerCount = winnerCounts[it] ?: 0,
                attendanceCount = attendanceCounts[it] ?: 0,
                entryCount = entryCounts[it] ?: 0
            )
        }
    }
}
