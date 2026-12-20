package com.example.mykku.contest.application.usecase

import com.example.mykku.common.util.AfterCommit
import com.example.mykku.contest.application.dto.ChangeContestVisibilityCommand
import com.example.mykku.contest.application.dto.ContestVisibilityResult
import com.example.mykku.contest.application.port.input.ChangeContestVisibilityUseCase
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.exception.ContestException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ChangeContestVisibilityUseCaseImpl(
    private val contestRepository: ContestRepository
) : ChangeContestVisibilityUseCase {

    @Transactional
    override fun execute(command: ChangeContestVisibilityCommand): ContestVisibilityResult {
        val id = ContestId.of(command.contestId)
        if (!contestRepository.updateVisibility(id, command.visibility)) throw ContestException.contestNotFound()
        val contest = contestRepository.findById(id) ?: throw ContestException.contestNotFound()
        AfterCommit.run { log.info(CHANGE_LOG, id.value, command.visibility) }
        return ContestVisibilityResult(id = contest.id.value, visibility = contest.visibility)
    }

    companion object {
        private val log = LoggerFactory.getLogger(ChangeContestVisibilityUseCaseImpl::class.java)
        private const val CHANGE_LOG = "admin change contest visibility contestId={} visibility={}"
    }
}
