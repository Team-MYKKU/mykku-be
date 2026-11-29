package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.EnterEventCommand
import com.example.mykku.event.application.dto.MyEventStatusResult
import com.example.mykku.member.domain.entity.Member

interface EnterEventUseCase {
    fun execute(command: EnterEventCommand, member: Member): MyEventStatusResult
}
