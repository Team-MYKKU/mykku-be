package com.example.mykku.event.application.port.input

import com.example.mykku.event.application.dto.UpdateEventAcceptanceSpeechCommand
import com.example.mykku.event.application.dto.UpdateEventAcceptanceSpeechResult

interface UpdateEventAcceptanceSpeechUseCase {
    fun execute(command: UpdateEventAcceptanceSpeechCommand): UpdateEventAcceptanceSpeechResult
}
