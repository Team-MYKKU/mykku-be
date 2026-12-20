package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.EventWinnerAnnouncementResult
import com.example.mykku.event.application.dto.GetEventWinnerAnnouncementQuery

interface GetEventWinnerAnnouncementUseCase {
    fun execute(query: GetEventWinnerAnnouncementQuery): EventWinnerAnnouncementResult
}
