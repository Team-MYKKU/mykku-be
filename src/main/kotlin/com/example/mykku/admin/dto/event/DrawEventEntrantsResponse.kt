package com.example.mykku.admin.dto.event

import com.example.mykku.event.application.dto.DrawEventEntrantsResult
import com.example.mykku.event.application.dto.DrawnEntrantResult

data class DrawEventEntrantsResponse(
    val eventId: Long,
    val entrantCount: Int,
    val eligibleCount: Int,
    val winners: List<DrawnEntrantResponse>
) {
    companion object {
        fun from(result: DrawEventEntrantsResult): DrawEventEntrantsResponse = DrawEventEntrantsResponse(
            eventId = result.eventId,
            entrantCount = result.entrantCount,
            eligibleCount = result.eligibleCount,
            winners = result.winners.map { DrawnEntrantResponse.from(it) }
        )
    }
}

data class DrawnEntrantResponse(
    val memberId: String,
    val nickname: String?
) {
    companion object {
        fun from(result: DrawnEntrantResult): DrawnEntrantResponse =
            DrawnEntrantResponse(memberId = result.memberId, nickname = result.nickname)
    }
}
