package com.example.mykku.contest.application.port.output

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.domain.entity.ContestWinner
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.contest.domain.vo.ContestWinnerId
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface ContestWinnerRepository {
    /** 관리 중인 수상 행의 소감을 바꾼다. 같은 소감이어도 updated_at을 바꿔 UPDATE가 나간다. */
    fun updateAcceptanceSpeech(id: ContestWinnerId, speech: String): ContestWinner
    fun saveAll(winners: List<ContestWinner>): List<ContestWinner>
    fun findById(id: ContestWinnerId): ContestWinner?
    fun findByContestId(contestId: ContestId): List<ContestWinner>
    fun findByContestIdAndMemberId(contestId: ContestId, memberPk: Long): ContestWinner?
    fun findByContestIds(contestIds: List<ContestId>): List<ContestWinner>
    fun findByMemberIdAndContestVisibilityIn(
        memberPk: Long,
        visibilities: Set<ContentVisibility>,
        pageable: Pageable
    ): Page<ContestWinner>
    fun findAllByMemberIdAndContestVisibilityIn(
        memberPk: Long,
        visibilities: Set<ContentVisibility>
    ): List<ContestWinner>
    fun findByMemberIdAndContestIds(memberPk: Long, contestIds: List<ContestId>): List<ContestWinner>
    fun findByParticipationIds(participationIds: List<ContestParticipationId>): List<ContestWinner>
    fun deleteAllByParticipationIds(participationIds: List<ContestParticipationId>)
    fun deleteAllByIds(ids: List<ContestWinnerId>)
    fun countByContestIds(contestIds: List<ContestId>): Map<Long, Int>
}
