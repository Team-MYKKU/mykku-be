package com.example.mykku.admin.dto.event

import com.example.mykku.event.application.dto.DrawEventEntrantsQuery
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min

data class DrawEventEntrantsRequest(
    @field:Min(value = 1, message = COUNT_MESSAGE)
    @field:Max(value = 1000, message = COUNT_MESSAGE)
    val count: Int
) {
    fun toQuery(eventId: Long): DrawEventEntrantsQuery = DrawEventEntrantsQuery(eventId = eventId, count = count)

    companion object {
        const val COUNT_MESSAGE = "뽑을 인원(count)은 1명 이상 1000명 이하로 보내야 합니다"
    }
}
