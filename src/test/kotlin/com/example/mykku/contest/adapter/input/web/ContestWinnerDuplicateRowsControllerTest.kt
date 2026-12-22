package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.entry
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("수상 여부 조회 - 같은 회원의 같은 콘테스트 수상 행이 둘인 현재 동작")
class ContestWinnerDuplicateRowsControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var contestWinnerJpaRepository: ContestWinnerJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("현재 동작 - 같은 회원의 서로 다른 참여작 두 개가 같은 콘테스트 수상 행이면 그 회원의 수상 여부 조회는 500 C402이고 수상 행은 그대로다 (BUG-59)")
    fun `getMyWinnerStatus - 현재 동작 - 같은 회원 수상 행이 참여작 두 개로 둘이면 500 C402이고 행을 바꾸지 않는다`() {
        val stage = prepareStage()
        saveWinner(stage.contest, participate(stage, stage.member), winnerRank = 1)
        saveWinner(stage.contest, participate(stage, stage.member), winnerRank = 2)
        val rowsBefore = winnerRows()

        assertInternalServerError(myWinnerStatus(stage.member, stage.contest))

        assertThat(winnerRows()).isEqualTo(rowsBefore)
        assertUnaffectedWinners(stage)
    }

    @Test
    @DisplayName("현재 동작 - 같은 참여작 수상 행이 둘이어도(선정 잠금 전 경합이 남긴 모양) 그 회원의 수상 여부 조회는 500 C402이고 행은 그대로다 (BUG-13)")
    fun `getMyWinnerStatus - 현재 동작 - 같은 참여작 수상 행이 둘이면 500 C402이고 행을 바꾸지 않는다`() {
        val stage = prepareStage()
        val participation = participate(stage, stage.member)
        saveWinner(stage.contest, participation, winnerRank = 1)
        saveWinner(stage.contest, participation, winnerRank = 1)
        val rowsBefore = winnerRows()

        assertInternalServerError(myWinnerStatus(stage.member, stage.contest))

        assertThat(winnerRows()).isEqualTo(rowsBefore)
        assertUnaffectedWinners(stage)
    }

    private fun prepareStage(): Stage {
        val otherContest = createContest("먼저 만든 콘테스트")
        val contest = createContest("수상 행 중복 콘테스트")
        val board = createAndSaveBoard()
        val otherWinner = createMember("dupotherwinner")
        val member = createMember("dupwinner")
        val stage = Stage(contest, otherContest, board, member, otherWinner)
        val otherWinnerId = saveWinner(contest, participate(stage, otherWinner), winnerRank = 3).id!!
        val memberOtherContestWinnerId = saveWinner(otherContest, participate(stage, member, otherContest), 2).id!!
        return stage.copy(otherWinnerId = otherWinnerId, memberOtherContestWinnerId = memberOtherContestWinnerId)
    }

    private fun assertUnaffectedWinners(stage: Stage) {
        assertWinnerStatus(myWinnerStatus(stage.otherWinner, stage.contest), stage.otherWinnerId, 3)
        assertWinnerStatus(myWinnerStatus(stage.member, stage.otherContest), stage.memberOtherContestWinnerId, 2)
    }

    private fun createContest(title: String): ContestJpaEntity =
        contestJpaRepository.save(
            ContestJpaEntity(
                title = title,
                description = "수상 행 중복 설명",
                startedAt = LocalDateTime.of(2001, 1, 1, 9, 0),
                expiredAt = LocalDateTime.of(2001, 1, 31, 9, 0),
                status = ContestStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/duplicate-winner.jpg"
            )
        )

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun participate(
        stage: Stage,
        member: MemberJpaEntity,
        contest: ContestJpaEntity = stage.contest
    ): ContestParticipationJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여 피드", content = "참여 피드 내용", member = member, board = stage.board)
        )
        return contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        )
    }

    private fun saveWinner(
        contest: ContestJpaEntity,
        participation: ContestParticipationJpaEntity,
        winnerRank: Int
    ): ContestWinnerJpaEntity =
        contestWinnerJpaRepository.save(
            ContestWinnerJpaEntity(
                winnerRank = winnerRank,
                awardTitle = "중복상",
                description = "중복 설명",
                acceptanceSpeech = "",
                contest = contest,
                participation = participation
            )
        )

    private fun myWinnerStatus(member: MemberJpaEntity, contest: ContestJpaEntity): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .`when`()
            .get("/api/v1/contests/{contestId}/my-winner-status", contest.id)
            .then()

    private fun winnerRows(): List<Map<String, Any?>> =
        jdbcTemplate.queryForList("SELECT * FROM contest_winner ORDER BY id")

    private fun assertInternalServerError(response: ValidatableResponse) {
        val body = response.statusCode(500)
            .contentType(ContentType.JSON)
            .extract()
            .jsonPath()
            .getMap<String, Any?>("")
        assertThat(body).containsOnly(
            entry("code", CommonErrorCode.INTERNAL_SERVER_ERROR.code),
            entry("message", CommonErrorCode.INTERNAL_SERVER_ERROR.message)
        )
    }

    private fun assertWinnerStatus(response: ValidatableResponse, winnerId: Long, winnerRank: Int) {
        response.statusCode(200)
            .body("message", equalTo("수상 여부를 성공적으로 조회했습니다."))
            .body("data.isWinner", equalTo(true))
            .body("data.winnerId", equalTo(winnerId.toInt()))
            .body("data.winnerRank", equalTo(winnerRank))
    }

    private data class Stage(
        val contest: ContestJpaEntity,
        val otherContest: ContestJpaEntity,
        val board: BoardJpaEntity,
        val member: MemberJpaEntity,
        val otherWinner: MemberJpaEntity,
        val otherWinnerId: Long = 0,
        val memberOtherContestWinnerId: Long = 0
    )
}
