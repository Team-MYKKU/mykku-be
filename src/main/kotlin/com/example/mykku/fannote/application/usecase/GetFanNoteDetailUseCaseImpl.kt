package com.example.mykku.fannote.application.usecase

import com.example.mykku.achievement.application.event.ActivityEvent
import com.example.mykku.achievement.application.port.output.ActivityEventPublisher
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.fannote.application.dto.FanNoteDetailResult
import com.example.mykku.fannote.application.dto.GetFanNoteDetailQuery
import com.example.mykku.fannote.application.port.input.GetFanNoteDetailUseCase
import com.example.mykku.fannote.application.port.output.FanNotePageRepository
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import com.example.mykku.fannote.domain.vo.FanNoteId
import com.example.mykku.fannote.exception.FanNoteException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetFanNoteDetailUseCaseImpl(
    private val fanNoteRepository: FanNoteRepository,
    private val fanNotePageRepository: FanNotePageRepository,
    private val activityEventPublisher: ActivityEventPublisher
) : GetFanNoteDetailUseCase {

    override fun execute(query: GetFanNoteDetailQuery): FanNoteDetailResult {
        val fanNote = fanNoteRepository.findById(FanNoteId.of(query.fanNoteId))
            ?: throw FanNoteException.fanNoteNotFound()
        fanNote.requireVisibleTo(query.scope)

        val pages = fanNotePageRepository.findByFanNoteIdOrderByPageNumber(FanNoteId.of(query.fanNoteId))

        query.memberPk?.let { activityEventPublisher.publish(ActivityEvent(it, ActivityType.FANNOTE_VIEW)) }

        return FanNoteDetailResult.from(fanNote, pages)
    }
}
