package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.dailymessage.application.dto.DailyMessageResult
import com.example.mykku.dailymessage.application.dto.GetDailyMessagesQuery
import com.example.mykku.dailymessage.application.port.input.GetDailyMessagesUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import org.springframework.data.domain.Page
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetDailyMessagesUseCaseImpl(
    private val dailyMessageRepository: DailyMessageRepository
) : GetDailyMessagesUseCase {

    override fun execute(query: GetDailyMessagesQuery): Page<DailyMessageResult> {
        return dailyMessageRepository.findByDateBeforeOrEqual(query.date, query.scope.requireViewer(), query.pageable)
            .map { DailyMessageResult.from(it) }
    }
}
