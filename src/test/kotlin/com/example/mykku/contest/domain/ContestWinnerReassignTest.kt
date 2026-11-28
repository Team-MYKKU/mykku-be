package com.example.mykku.contest.domain

import com.example.mykku.contest.domain.entity.ContestWinner
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.contest.domain.vo.ContestWinnerId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("ContestWinner.reassign 규칙 테스트")
class ContestWinnerReassignTest {

    @Test
    @DisplayName("재선정하면 순위·상 이름·설명만 바꾸고 id·수상 소감·콘테스트·참여·생성/수정 시각은 그대로 둔다")
    fun `재선정 - 순위·상 이름·설명만 바뀐다`() {
        val reassigned = winner().reassign(winnerRank = 3, awardTitle = "장려상", description = "3등으로 재선정")

        assertThat(reassigned.winnerRank).isEqualTo(3)
        assertThat(reassigned.awardTitle).isEqualTo("장려상")
        assertThat(reassigned.description).isEqualTo("3등으로 재선정")
        assertKept(reassigned)
    }

    @Test
    @DisplayName("상 이름 없이 재선정하면 기존 상 이름을 null로 바꾼다")
    fun `재선정 - 상 이름 없이 재선정하면 null`() {
        val reassigned = winner().reassign(winnerRank = 1, awardTitle = null, description = "1등 유지")

        assertThat(reassigned.awardTitle).isNull()
        assertThat(reassigned.winnerRank).isEqualTo(1)
        assertKept(reassigned)
    }

    private fun winner(): ContestWinner {
        return ContestWinner.reconstitute(
            id = WINNER_ID,
            winnerRank = 1,
            awardTitle = "대상",
            description = "1등",
            acceptanceSpeech = SPEECH,
            contestId = CONTEST_ID,
            participationId = PARTICIPATION_ID,
            createdAt = CREATED_AT,
            updatedAt = UPDATED_AT
        )
    }

    private fun assertKept(reassigned: ContestWinner) {
        assertThat(reassigned.id).isEqualTo(WINNER_ID)
        assertThat(reassigned.acceptanceSpeech).isEqualTo(SPEECH)
        assertThat(reassigned.contestId).isEqualTo(CONTEST_ID)
        assertThat(reassigned.participationId).isEqualTo(PARTICIPATION_ID)
        assertThat(reassigned.createdAt).isEqualTo(CREATED_AT)
        assertThat(reassigned.updatedAt).isEqualTo(UPDATED_AT)
    }

    companion object {
        private const val SPEECH = "처음 남긴 수상 소감"
        private val WINNER_ID = ContestWinnerId(7L)
        private val CONTEST_ID = ContestId(11L)
        private val PARTICIPATION_ID = ContestParticipationId(13L)
        private val CREATED_AT = LocalDateTime.of(2026, 4, 1, 12, 0, 0, 123_456_000)
        private val UPDATED_AT = LocalDateTime.of(2026, 4, 2, 12, 0)
    }
}
