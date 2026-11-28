package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.EventGoogleFormResult
import com.example.mykku.event.application.dto.GetEventGoogleFormQuery
import com.example.mykku.member.domain.entity.Member

interface GetEventGoogleFormUseCase {
    fun execute(query: GetEventGoogleFormQuery, member: Member): EventGoogleFormResult
}
