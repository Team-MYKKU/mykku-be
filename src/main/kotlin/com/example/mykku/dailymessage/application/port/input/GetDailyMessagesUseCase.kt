package com.example.mykku.dailymessage.application.port.input

import com.example.mykku.dailymessage.application.dto.DailyMessageResult
import com.example.mykku.dailymessage.application.dto.GetDailyMessagesQuery
import org.springframework.data.domain.Page

interface GetDailyMessagesUseCase {
    fun execute(query: GetDailyMessagesQuery): Page<DailyMessageResult>
}
