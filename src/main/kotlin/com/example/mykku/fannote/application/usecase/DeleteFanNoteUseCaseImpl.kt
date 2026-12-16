package com.example.mykku.fannote.application.usecase

import com.example.mykku.fannote.application.port.input.DeleteFanNoteUseCase
import com.example.mykku.fannote.application.port.output.FanNotePageRepository
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.fannote.exception.FanNoteException
import com.example.mykku.image.ImageCleanupPort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class DeleteFanNoteUseCaseImpl(
    private val fanNoteRepository: FanNoteRepository,
    private val fanNotePageRepository: FanNotePageRepository,
    private val imageCleanupPort: ImageCleanupPort
) : DeleteFanNoteUseCase {

    override fun execute(fanNoteId: Long) {
        val id = FanNoteId.of(fanNoteId)
        val fanNote = fanNoteRepository.findById(id)
            ?: throw FanNoteException.fanNoteNotFound()
        val pageUrls = fanNotePageRepository.findByFanNoteIdOrderByPageNumber(id).map { it.imageUrl }

        fanNotePageRepository.deleteByFanNoteId(id)
        fanNoteRepository.deleteById(id)
        imageCleanupPort.deleteAfterCommit(listOfNotNull(fanNote.coverImageUrl) + pageUrls)
    }
}
