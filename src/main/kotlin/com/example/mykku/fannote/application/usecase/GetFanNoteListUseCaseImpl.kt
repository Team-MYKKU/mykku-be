package com.example.mykku.fannote.application.usecase

import com.example.mykku.fannote.application.dto.FanNoteListResult
import com.example.mykku.fannote.application.dto.GetFanNoteListQuery
import com.example.mykku.fannote.application.port.input.GetFanNoteListUseCase
import com.example.mykku.fannote.application.port.output.FanNoteRepository
import org.springframework.data.domain.Page
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class GetFanNoteListUseCaseImpl(
    private val fanNoteRepository: FanNoteRepository
) : GetFanNoteListUseCase {

    override fun execute(query: GetFanNoteListQuery): Page<FanNoteListResult> {
        return fanNoteRepository.findAll(query.pageable, query.scope)
            .map { FanNoteListResult.from(it) }
    }
}
