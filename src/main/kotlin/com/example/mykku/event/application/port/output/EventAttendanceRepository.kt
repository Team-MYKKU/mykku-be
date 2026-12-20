package com.example.mykku.event.application.port.output

import com.example.mykku.event.domain.entity.EventAttendance
import com.example.mykku.event.domain.vo.AttendancePeriod
import com.example.mykku.event.domain.vo.EventId
import java.time.LocalDate

interface EventAttendanceRepository {
    fun save(attendance: EventAttendance): EventAttendance
    fun existsByEventIdAndMemberIdAndDate(eventId: EventId, memberPk: Long, date: LocalDate): Boolean
    fun findDates(eventId: EventId, memberPk: Long, from: LocalDate, to: LocalDate): List<LocalDate>
    fun countByEventIds(eventIds: List<EventId>): Map<Long, Int>
}

fun EventAttendanceRepository.findDatesIn(
    eventId: EventId,
    memberPk: Long,
    period: AttendancePeriod
): List<LocalDate> {
    val from = period.startDate ?: return emptyList()
    val to = period.endDate ?: return emptyList()
    return findDates(eventId, memberPk, from, to)
}
