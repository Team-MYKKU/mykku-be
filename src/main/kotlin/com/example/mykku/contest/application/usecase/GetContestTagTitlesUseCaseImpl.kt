package com.example.mykku.contest.application.usecase

import com.example.mykku.contest.application.port.input.GetContestTagTitlesUseCase
import com.example.mykku.contest.application.port.output.ContestTagRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class GetContestTagTitlesUseCaseImpl(
    private val contestTagRepository: ContestTagRepository
) : GetContestTagTitlesUseCase {

    @Transactional(readOnly = true)
    override fun execute(titles: Collection<String>): Set<String> =
        contestTagRepository.findAllByTitleIn(titles).map { it.title }.toSet()
}
