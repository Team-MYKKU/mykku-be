package com.example.mykku.dailymessage.application.usecase

import com.example.mykku.common.util.AfterCommit
import com.example.mykku.dailymessage.application.dto.ChangeDailyMessageVisibilityCommand
import com.example.mykku.dailymessage.application.dto.DailyMessageVisibilityResult
import com.example.mykku.dailymessage.application.port.input.ChangeDailyMessageVisibilityUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.dailymessage.exception.DailyMessageException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ChangeDailyMessageVisibilityUseCaseImpl(
    private val dailyMessageRepository: DailyMessageRepository
) : ChangeDailyMessageVisibilityUseCase {

    @Transactional
    override fun execute(command: ChangeDailyMessageVisibilityCommand): DailyMessageVisibilityResult {
        val id = DailyMessageId.of(command.dailyMessageId)
        if (!dailyMessageRepository.updateVisibility(id, command.visibility)) {
            throw DailyMessageException.dailyMessageNotFound()
        }
        val dailyMessage = dailyMessageRepository.findById(id) ?: throw DailyMessageException.dailyMessageNotFound()
        AfterCommit.run { log.info(CHANGE_LOG, id.value, command.visibility) }
        return DailyMessageVisibilityResult(id = dailyMessage.id.value, visibility = dailyMessage.visibility)
    }

    companion object {
        private val log = LoggerFactory.getLogger(ChangeDailyMessageVisibilityUseCaseImpl::class.java)
        private const val CHANGE_LOG = "admin change daily message visibility dailyMessageId={} visibility={}"
    }
}
