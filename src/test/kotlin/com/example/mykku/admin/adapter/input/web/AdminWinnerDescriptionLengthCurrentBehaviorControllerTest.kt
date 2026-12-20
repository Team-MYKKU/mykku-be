package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDateTime

@DisplayName(
    "현재 동작 - 어드민 수상 설명(VARCHAR 255)은 255자(코드 포인트)까지 저장되고 넘으면 409 C302다 " +
        "(BUG-37 어드민 부분, READ-01의 TEXT 칸 검사 대상 밖)"
)
class AdminWinnerDescriptionLengthCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("savedWinnerDescriptions")
    fun `현재 동작 - 수상 설명은 255자(코드 포인트)까지 저장되고 초과분이 끝 공백뿐이면 255자로 잘려 저장된다`(
        case: WinnerDescriptionCase
    ) {
        val (contest, participationId) = saveExpiredContestWithParticipation()

        val response = postWinner(contest.id!!, participationId, case.sent)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(jdbcTemplate.queryForObject(SELECT_WINNER_DESCRIPTION, String::class.java)).isEqualTo(case.stored)
    }

    @Test
    fun `현재 동작 - 수상 설명이 마지막 문자가 공백이 아닌 256자면 409 C302이고 수상자와 콘테스트 상태가 저장되지 않는다`() {
        val (contest, participationId) = saveExpiredContestWithParticipation()

        val response = postWinner(contest.id!!, participationId, "가".repeat(VARCHAR_MAX) + "나")

        assertDataIntegrityViolation(response)
        assertThat(rowCount("contest_winner")).isZero()
        assertThat(jdbcTemplate.queryForObject(SELECT_STATUS, String::class.java, contest.id))
            .isEqualTo(ContestStatusType.ACTIVE.name)
    }

    private fun postWinner(contestId: Long, participationId: Long, description: String): Response =
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON)
            .body("""{"winners":[{"participationId":$participationId,"winnerRank":1,"description":"$description"}]}""")
            .request("POST", "$CONTESTS/$contestId/winners")

    private fun assertDataIntegrityViolation(response: Response) {
        val error = CommonErrorCode.DATA_INTEGRITY_VIOLATION
        assertThat(response.statusCode).isEqualTo(409)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8))
            .isEqualTo("""{"code":"${error.code}","message":"${error.message}"}""")
    }

    private fun rowCount(table: String): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Int::class.java)!!

    private fun saveExpiredContestWithParticipation(): Pair<ContestJpaEntity, Long> {
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "검증 콘테스트", startedAt = PAST.minusDays(30), expiredAt = PAST,
                status = ContestStatusType.ACTIVE, thumbnailUrl = THUMBNAIL_URL
            )
        )
        val member = createAndSaveMember()
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작", content = "참여작 내용", member = member, board = createAndSaveBoard())
        )
        val participation = ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        return contest to contestParticipationJpaRepository.save(participation).id!!
    }

    data class WinnerDescriptionCase(val name: String, val sent: String, val stored: String) {
        override fun toString(): String = name
    }

    companion object {
        private const val CONTESTS = "/admin/api/v1/contests"
        private const val VARCHAR_MAX = 255
        private const val THUMBNAIL_URL = "https://test-bucket.s3.amazonaws.com/images/thumbnail.jpg"
        private const val SELECT_STATUS = "SELECT status FROM contest WHERE id = ?"
        private const val SELECT_WINNER_DESCRIPTION = "SELECT description FROM contest_winner"
        private val PAST: LocalDateTime = LocalDateTime.of(2026, 1, 31, 23, 59, 59)

        @JvmStatic
        fun savedWinnerDescriptions(): List<WinnerDescriptionCase> = listOf(
            WinnerDescriptionCase("255자", "가".repeat(VARCHAR_MAX), "가".repeat(VARCHAR_MAX)),
            WinnerDescriptionCase("255자 + 끝 공백", "가".repeat(VARCHAR_MAX) + " ", "가".repeat(VARCHAR_MAX)),
            WinnerDescriptionCase("이모지 섞은 255 코드 포인트", EMOJI_DESCRIPTION, EMOJI_DESCRIPTION)
        )

        private val EMOJI_DESCRIPTION = "😀".repeat(10) + "가".repeat(VARCHAR_MAX - 10)
    }
}
