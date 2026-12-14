package com.example.mykku.contest.application.port.output

import com.example.mykku.contest.domain.entity.ContestWinnerAnnouncement
import com.example.mykku.contest.domain.vo.ContestId
import java.time.LocalDate

interface ContestWinnerAnnouncementRepository {
    /**
     * 그 콘테스트의 공지를 조회한 뒤 있으면 갱신하고 없으면 삽입한다.
     * 네이티브 upsert는 쓰지 않는다. 동시 첫 저장의 패자는 UNIQUE 위반으로 409 C302를 받는다.
     */
    fun upsertByContestId(
        contestId: ContestId,
        title: String,
        content: String,
        announcedAt: LocalDate
    ): ContestWinnerAnnouncement

    fun findByContestId(contestId: ContestId): ContestWinnerAnnouncement?
}
