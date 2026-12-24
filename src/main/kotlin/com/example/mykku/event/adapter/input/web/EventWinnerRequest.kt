package com.example.mykku.event.adapter.input.web

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.application.dto.UpdateEventAcceptanceSpeechCommand
import com.example.mykku.event.policy.EventLimits
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class UpdateEventAcceptanceSpeechRequest(
    @field:NotBlank(message = "수상 소감은 필수입니다")
    @field:Size(
        max = EventLimits.ACCEPTANCE_SPEECH_MAX_LENGTH,
        message = "수상 소감은 ${EventLimits.ACCEPTANCE_SPEECH_MAX_LENGTH}자 이하여야 합니다"
    )
    val acceptanceSpeech: String
) {
    fun toCommand(winnerId: Long, memberPk: Long, scope: ViewerScope): UpdateEventAcceptanceSpeechCommand {
        return UpdateEventAcceptanceSpeechCommand(
            winnerId = winnerId,
            memberPk = memberPk,
            acceptanceSpeech = acceptanceSpeech,
            scope = scope
        )
    }
}
