package com.example.mykku.contest.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.ContestWinnerRepositoryAdapter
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
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.IncorrectResultSizeDataAccessException
import java.time.LocalDateTime

@DisplayName("수상 여부 조회 - 같은 회원의 같은 콘테스트 수상 행이 여럿일 때 원인 로그")
class ContestWinnerDuplicateRowsLogControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var contestWinnerJpaRepository: ContestWinnerJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Test
    @DisplayName("같은 회원 수상 행이 한 콘테스트에 둘이면 콘테스트 ID·회원 PK만 담은 WARN 한 줄을 남기고 같은 예외로 500 C402를 준다 (BUG-59)")
    fun `getMyWinnerStatus - 수상 행이 둘이면 WARN 한 줄을 남기고 같은 예외를 다시 던진다`() {
        createMember("logdecoy")
        val contest = createContest()
        val member = createMember("logwinner")
        listOf(1, 2).forEach { rank -> saveWinner(contest, participate(contest, member), rank) }

        val logs = captureLogs {
            myWinnerStatus(member, contest).statusCode(500)
                .body("code", equalTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code))
                .body("message", equalTo(CommonErrorCode.INTERNAL_SERVER_ERROR.message))
        }

        assertDuplicateWinnerLogs(logs, contest, member)
    }

    @Test
    @DisplayName("수상 행이 하나거나 없으면 수상 여부 조회는 200이고 WARN·ERROR를 남기지 않는다 (BUG-59)")
    fun `getMyWinnerStatus - 수상 행이 하나거나 없으면 WARN이 없다`() {
        val contest = createContest()
        val winner = createMember("logsinglewinner")
        val nonWinner = createMember("lognonwinner")
        saveWinner(contest, participate(contest, winner), 1)

        val logs = captureLogs {
            myWinnerStatus(winner, contest).statusCode(200).body("data.isWinner", equalTo(true))
            myWinnerStatus(nonWinner, contest).statusCode(200).body("data.isWinner", equalTo(false))
        }

        assertThat(logs.warnings).isEmpty()
        assertThat(logs.errors).isEmpty()
    }

    private fun captureLogs(requests: () -> Unit): CapturedLogs =
        LogCapture(ContestWinnerRepositoryAdapter::class.java).use { adapterLog ->
            LogCapture(BaseExceptionHandler::class.java).use { handlerLog ->
                requests()
                CapturedLogs(adapterLog.events(Level.WARN), handlerLog.events(Level.ERROR))
            }
        }

    private fun assertDuplicateWinnerLogs(logs: CapturedLogs, contest: ContestJpaEntity, member: MemberJpaEntity) {
        assertThat(logs.warnings.map { it.formattedMessage }).containsExactly(
            "같은 회원의 수상 행이 한 콘테스트에 여러 개라 수상 여부를 고를 수 없습니다: " +
                "contestId=${contest.id}, memberPk=${member.id}"
        )
        assertThat(logs.warnings.single().throwableProxy).isNull()
        assertThat(logs.errors.map { it.throwableProxy?.className })
            .containsExactly(IncorrectResultSizeDataAccessException::class.java.name)
    }

    private fun createContest(): ContestJpaEntity =
        contestJpaRepository.save(
            ContestJpaEntity(
                title = "수상 행 로그 콘테스트",
                description = "수상 행 로그 설명",
                startedAt = LocalDateTime.of(2001, 1, 1, 9, 0),
                expiredAt = LocalDateTime.of(2001, 1, 31, 9, 0),
                status = ContestStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/duplicate-winner-log.jpg"
            )
        )

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun participate(contest: ContestJpaEntity, member: MemberJpaEntity): ContestParticipationJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여 피드", content = "참여 피드 내용", member = member, board = createAndSaveBoard())
        )
        return contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        )
    }

    private fun saveWinner(contest: ContestJpaEntity, participation: ContestParticipationJpaEntity, winnerRank: Int) {
        contestWinnerJpaRepository.save(
            ContestWinnerJpaEntity(
                winnerRank = winnerRank,
                awardTitle = "로그상",
                description = "로그 설명",
                acceptanceSpeech = "",
                contest = contest,
                participation = participation
            )
        )
    }

    private fun myWinnerStatus(member: MemberJpaEntity, contest: ContestJpaEntity): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .`when`()
            .get("/api/v1/contests/{contestId}/my-winner-status", contest.id)
            .then()

    private data class CapturedLogs(val warnings: List<ILoggingEvent>, val errors: List<ILoggingEvent>)
}
