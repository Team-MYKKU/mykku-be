package com.example.mykku.admin.dto.event

import com.example.mykku.event.application.dto.EventWinnerEntryResult
import com.example.mykku.event.application.dto.SetEventWinnersResult
import com.example.mykku.event.domain.vo.EventWinnerEntryStatus

data class SetEventWinnersResponse(
    val eventId: Long,
    val eventTitle: String,
    val dryRun: Boolean,
    val entries: List<EventWinnerEntryResponse>,
    val addedCount: Int,
    val keptCount: Int,
    val removedCount: Int,
    val withdrawnKeptCount: Int
) {
    companion object {
        fun from(result: SetEventWinnersResult): SetEventWinnersResponse {
            return SetEventWinnersResponse(
                eventId = result.eventId,
                eventTitle = result.eventTitle,
                dryRun = result.dryRun,
                entries = result.entries.map { EventWinnerEntryResponse.from(it) },
                addedCount = result.addedCount,
                keptCount = result.keptCount,
                removedCount = result.removedCount,
                withdrawnKeptCount = result.withdrawnKeptCount
            )
        }
    }
}

data class EventWinnerEntryResponse(
    val input: String,
    val memberId: String?,
    val nickname: String?,
    val result: EventWinnerEntryStatus
) {
    companion object {
        fun from(result: EventWinnerEntryResult): EventWinnerEntryResponse {
            return EventWinnerEntryResponse(
                input = result.input,
                memberId = result.memberId,
                nickname = result.nickname,
                result = result.result
            )
        }
    }
}
