package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import java.time.LocalDateTime

@DisplayName("AdminContestApiController 수상자 선정 검증 통합 테스트")
class AdminContestWinnerValidationTest : BaseControllerTest() {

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

    @Test
    @DisplayName("수상자 선정 - 다른 콘테스트의 참여작이 하나라도 섞이면 400 CN109이고 수상자와 콘테스트 상태를 저장하지 않는다")
    fun `setWinners - 다른 콘테스트 참여작이 섞이면 CN109`() {
        val contest = saveExpiredContest("대상 공모전")
        val other = saveExpiredContest("다른 공모전")
        val own = participate(contest, "own")
        val foreign = participate(other, "foreign")

        postWinners(contest.id!!, listOf(winner(own, 1), winner(foreign, 2)))
            .statusCode(400)
            .body("code", equalTo(ContestErrorCode.PARTICIPATION_NOT_BELONG_TO_CONTEST.code))

        assertNothingSaved(contest, other)
    }

    @Test
    @DisplayName("수상자 선정 - 없는 참여작이 섞이면 404 CN003이고 함께 보낸 참여작도 저장하지 않는다")
    fun `setWinners - 없는 참여작이 섞이면 CN003`() {
        val contest = saveExpiredContest("대상 공모전")
        val own = participate(contest, "own")

        postWinners(contest.id!!, listOf(winner(own, 1), winner(MISSING_ID, 2)))
            .statusCode(404)
            .body("code", equalTo(ContestErrorCode.PARTICIPATION_NOT_FOUND.code))

        assertNothingSaved(contest)
    }

    @Test
    @DisplayName("수상자 선정 - 다른 콘테스트 참여작과 없는 참여작이 함께 오면 존재 검사가 소속 검사보다 먼저라 404 CN003이다")
    fun `setWinners - 존재 검사가 소속 검사보다 먼저`() {
        val contest = saveExpiredContest("대상 공모전")
        val other = saveExpiredContest("다른 공모전")
        val foreign = participate(other, "foreign")

        postWinners(contest.id!!, listOf(winner(foreign, 1), winner(MISSING_ID, 2)))
            .statusCode(404)
            .body("code", equalTo(ContestErrorCode.PARTICIPATION_NOT_FOUND.code))

        assertNothingSaved(contest, other)
    }

    @Test
    @DisplayName("수상자 선정 - 서로 다른 참여작 두 개에 같은 순위를 주면 400 CN108이고 수상자와 콘테스트 상태를 저장하지 않는다")
    fun `setWinners - 같은 순위 중복이면 CN108`() {
        val contest = saveExpiredContest("대상 공모전")
        val first = participate(contest, "first")
        val second = participate(contest, "second")

        postWinners(contest.id!!, listOf(winner(first, 1), winner(second, 1)))
            .statusCode(400)
            .body("code", equalTo(ContestErrorCode.DUPLICATE_WINNER_RANK.code))

        assertNothingSaved(contest)
    }

    @Test
    @DisplayName("수상자 선정 - 없는 콘테스트면 본문이 유효해도 404 CN001이다")
    fun `setWinners - 없는 콘테스트면 CN001`() {
        val contest = saveExpiredContest("대상 공모전")
        val own = participate(contest, "own")

        postWinners(MISSING_ID, listOf(winner(own, 1)))
            .statusCode(404)
            .body("code", equalTo(ContestErrorCode.CONTEST_NOT_FOUND.code))

        assertNothingSaved(contest)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(ints = [0, 4])
    @DisplayName("수상자 선정 - 수상자 1명의 순위가 1~3 밖이면 400 C101이다")
    fun `setWinners - 순위가 1~3 밖이면 C101`(winnerRank: Int) {
        val contest = saveExpiredContest("대상 공모전")
        val own = participate(contest, "own")

        postWinners(contest.id!!, listOf(winner(own, winnerRank)))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
    }

    @Test
    @DisplayName("수상자 선정 - 순위가 모두 1~3이어도 수상자가 4명이면 400 C101이다")
    fun `setWinners - 수상자 4명이면 C101`() {
        val contest = saveExpiredContest("대상 공모전")
        val participations = listOf("a", "b", "c", "d").map { participate(contest, it) }
        val winners = participations.zip(listOf(1, 2, 3, 1)) { participationId, rank -> winner(participationId, rank) }

        postWinners(contest.id!!, winners)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
    }

    @Test
    @DisplayName("수상자 선정 - 수상자가 0명이면 400 C101이다")
    fun `setWinners - 수상자 0명이면 C101`() {
        val contest = saveExpiredContest("대상 공모전")

        postWinners(contest.id!!, emptyList())
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
    }

    @Test
    @DisplayName("수상자 재선정 - 남은 수상자의 순위·수상명을 바꿔도 contest_winner의 id와 created_at(내 수상 정렬 기준인 처음 선정 시각)은 그대로다")
    fun `setWinners - 재선정해도 남은 수상자의 id와 created_at이 그대로다`() {
        val contest = saveExpiredContest("대상 공모전")
        val added = participate(contest, "added")
        val kept = participate(contest, "kept")
        postWinners(contest.id!!, listOf(winner(kept, 1, "대상"))).statusCode(200)
        val before = backdateWinner(kept, FIRST_SELECTED_AT)

        postWinners(contest.id!!, listOf(winner(kept, 2, "우수상"), winner(added, 1, "대상"))).statusCode(200)

        assertThat(winnerRowOf(kept)).isEqualTo(before.copy(winnerRank = 2, awardTitle = "우수상"))
    }

    private fun saveExpiredContest(title: String): ContestJpaEntity {
        val contest = ContestJpaEntity(
            title = title,
            description = "수상자 선정 검증 공모전",
            startedAt = EXPIRED_AT.minusDays(30),
            expiredAt = EXPIRED_AT,
            status = ContestStatusType.ACTIVE,
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
        return contestJpaRepository.save(contest)
    }

    private fun participate(contest: ContestJpaEntity, key: String): Long {
        val member = createAndSaveMember(
            memberId = key, nickname = "회원-$key", email = "$key@example.com", socialId = "social-$key"
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작-$key", content = "참여작 내용", member = member, board = createAndSaveBoard())
        )
        val participation = ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        return contestParticipationJpaRepository.save(participation).id!!
    }

    private fun winner(participationId: Long, winnerRank: Int, awardTitle: String = "최우수상"): Map<String, Any> {
        return mapOf(
            "participationId" to participationId,
            "winnerRank" to winnerRank,
            "awardTitle" to awardTitle,
            "description" to "${winnerRank}등 수상작"
        )
    }

    private fun postWinners(contestId: Long, winners: List<Map<String, Any>>): ValidatableResponse {
        return RestAssured.given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(mapOf("winners" to winners))
            .`when`()
            .post("/admin/api/v1/contests/{contestId}/winners", contestId)
            .then()
    }

    private fun assertNothingSaved(vararg contests: ContestJpaEntity) {
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM contest_winner", Int::class.java)).isZero()
        contests.forEach {
            val status = jdbcTemplate.queryForObject(SELECT_STATUS, String::class.java, it.id)
            assertThat(status).`as`(it.title).isEqualTo(ContestStatusType.ACTIVE.name)
        }
    }

    private fun backdateWinner(participationId: Long, createdAt: LocalDateTime): WinnerRow {
        jdbcTemplate.update(UPDATE_CREATED_AT, createdAt, winnerRowOf(participationId).id)
        val row = winnerRowOf(participationId)
        assertThat(row.createdAt).isEqualTo(createdAt)
        return row
    }

    private fun winnerRowOf(participationId: Long): WinnerRow {
        val rowMapper = RowMapper { rs, _ ->
            WinnerRow(
                id = rs.getLong("id"),
                createdAt = rs.getObject("created_at", LocalDateTime::class.java),
                winnerRank = rs.getInt("winner_rank"),
                awardTitle = rs.getString("award_title")
            )
        }
        return jdbcTemplate.queryForObject(SELECT_WINNER, rowMapper, participationId)!!
    }

    private data class WinnerRow(
        val id: Long,
        val createdAt: LocalDateTime,
        val winnerRank: Int,
        val awardTitle: String?
    )

    private companion object {
        const val MISSING_ID = 999999L
        const val SELECT_STATUS = "SELECT status FROM contest WHERE id = ?"
        const val SELECT_WINNER =
            "SELECT id, created_at, winner_rank, award_title FROM contest_winner WHERE participation_id = ?"
        const val UPDATE_CREATED_AT = "UPDATE contest_winner SET created_at = ? WHERE id = ?"
        val EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 31, 23, 59, 59)
        val FIRST_SELECTED_AT: LocalDateTime = LocalDateTime.of(2026, 2, 1, 12, 0, 0, 123_456_000)
    }
}
