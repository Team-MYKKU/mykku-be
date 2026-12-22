package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.dailymessage.application.dto.CreateDailyMessageCommand
import com.example.mykku.dailymessage.application.dto.DailyMessageResult
import com.example.mykku.dailymessage.application.port.input.CreateDailyMessageUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.entity.DailyMessage
import com.example.mykku.dailymessage.exception.DailyMessageException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class CreateDailyMessageUseCaseImpl(
    private val dailyMessageRepository: DailyMessageRepository
) : CreateDailyMessageUseCase {

    override fun execute(command: CreateDailyMessageCommand): DailyMessageResult {
        dailyMessageRepository.lockDate(command.date)
        if (dailyMessageRepository.findAllByDate(command.date).isNotEmpty()) {
            throw DailyMessageException.dailyMessageDateAlreadyExists()
        }

        val dailyMessage = DailyMessage.create(
            title = command.title,
            content = command.content,
            date = command.date,
            visibility = command.visibility
        )

        val saved = dailyMessageRepository.save(dailyMessage)
        return DailyMessageResult.from(saved)
    }
}
