package com.example.mykku.fannote.application.usecase

import com.example.mykku.common.util.AfterCommit
import com.example.mykku.fannote.application.dto.ChangeFanNoteVisibilityCommand
import com.example.mykku.fannote.application.dto.FanNoteVisibilityResult
import com.example.mykku.fannote.application.port.input.ChangeFanNoteVisibilityUseCase
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.fannote.exception.FanNoteException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ChangeFanNoteVisibilityUseCaseImpl(
    private val fanNoteRepository: FanNoteRepository
) : ChangeFanNoteVisibilityUseCase {

    @Transactional
    override fun execute(command: ChangeFanNoteVisibilityCommand): FanNoteVisibilityResult {
        val id = FanNoteId.of(command.fanNoteId)
        if (!fanNoteRepository.updateVisibility(id, command.visibility)) throw FanNoteException.fanNoteNotFound()
        val fanNote = fanNoteRepository.findById(id) ?: throw FanNoteException.fanNoteNotFound()
        AfterCommit.run { log.info(CHANGE_LOG, id.value, command.visibility) }
        return FanNoteVisibilityResult(id = fanNote.id.value, visibility = fanNote.visibility)
    }

    companion object {
        private val log = LoggerFactory.getLogger(ChangeFanNoteVisibilityUseCaseImpl::class.java)
        private const val CHANGE_LOG = "admin change fan note visibility fanNoteId={} visibility={}"
    }
}
