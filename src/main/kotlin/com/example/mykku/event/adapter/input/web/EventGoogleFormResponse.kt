package com.example.mykku.event.adapter.input.web

import com.example.mykku.event.application.dto.EventGoogleFormResult

data class EventGoogleFormResponse(
    val eventId: Long,
    val googleFormUrl: String
) {
    companion object {
        fun from(result: EventGoogleFormResult): EventGoogleFormResponse {
            return EventGoogleFormResponse(
                eventId = result.eventId,
                googleFormUrl = result.googleFormUrl
            )
        }
    }
}
