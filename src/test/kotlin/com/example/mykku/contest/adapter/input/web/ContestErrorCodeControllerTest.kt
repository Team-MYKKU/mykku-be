package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("콘테스트·수상 조회 API 에러 코드 통합 테스트")
class ContestErrorCodeControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(longs = [MISSING_CONTEST_ID, 0L, -1L])
    @DisplayName("공모전 상세 조회 - 다른 콘테스트가 있어도 없는 contestId(0 이하 포함)는 404 CN001")
    fun `getContestDetail - 없는 contestId는 0 이하도 404 CN001이다`(contestId: Long) {
        val member = createAndSaveMember()
        saveContest(ContestStatusType.WINNER_SELECTED, LocalDateTime.now().minusDays(1))

        getContest("/api/v1/contests/{contestId}", contestId, getBearerToken(member.id))
            .statusCode(404)
            .body("code", equalTo(ContestErrorCode.CONTEST_NOT_FOUND.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(longs = [MISSING_CONTEST_ID, 0L, -1L])
    @DisplayName("수상작 상세 조회 - 다른 콘테스트가 있어도 없는 contestId(0 이하 포함)는 404 CN001")
    fun `getContestWinnerDetail - 없는 contestId는 0 이하도 404 CN001이다`(contestId: Long) {
        saveContest(ContestStatusType.WINNER_SELECTED, LocalDateTime.now().minusDays(1))

        getContest("/api/v1/contests/{contestId}/winners", contestId)
            .statusCode(404)
            .body("code", equalTo(ContestErrorCode.CONTEST_NOT_FOUND.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(longs = [MISSING_CONTEST_ID, 0L, -1L])
    @DisplayName("수상자 발표 공지 조회 - 다른 콘테스트가 있어도 없는 contestId(0 이하 포함)는 404 CN001")
    fun `getContestWinnerAnnouncement - 없는 contestId는 0 이하도 404 CN001이다`(contestId: Long) {
        saveContest(ContestStatusType.WINNER_SELECTED, LocalDateTime.now().minusDays(1))

        getContest("/api/v1/contests/{contestId}/winner-announcement", contestId)
            .statusCode(404)
            .body("code", equalTo(ContestErrorCode.CONTEST_NOT_FOUND.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(longs = [MISSING_CONTEST_ID, 0L, -1L])
    @DisplayName("수상 여부 조회 - 다른 콘테스트가 있어도 없는 contestId(0 이하 포함)는 404 CN001")
    fun `getMyWinnerStatus - 없는 contestId는 0 이하도 404 CN001이다`(contestId: Long) {
        val member = createAndSaveMember()
        saveContest(ContestStatusType.WINNER_SELECTED, LocalDateTime.now().minusDays(1))

        getContest("/api/v1/contests/{contestId}/my-winner-status", contestId, getBearerToken(member.id))
            .statusCode(404)
            .body("code", equalTo(ContestErrorCode.CONTEST_NOT_FOUND.code))
    }

    @Test
    @DisplayName("수상 여부 조회 - 마감 전이라 저장 상태가 ACTIVE인 콘테스트는 400 CN111")
    fun `getMyWinnerStatus - 마감 전 ACTIVE 콘테스트는 400 CN111이다`() {
        val member = createAndSaveMember()
        val contest = saveContest(ContestStatusType.ACTIVE, LocalDateTime.now().plusDays(7))

        getContest("/api/v1/contests/{contestId}/my-winner-status", contest.id!!, getBearerToken(member.id))
            .statusCode(400)
            .body("code", equalTo(ContestErrorCode.WINNER_NOT_ANNOUNCED.code))
    }

    @Test
    @DisplayName("수상 여부 조회 - 마감됐지만 수상자를 선정하지 않아 저장 상태가 ACTIVE인 콘테스트는 400 CN111")
    fun `getMyWinnerStatus - 마감됐지만 저장 상태가 ACTIVE인 콘테스트는 400 CN111이다`() {
        val member = createAndSaveMember()
        val contest = saveContest(ContestStatusType.ACTIVE, LocalDateTime.now().minusDays(1))

        getContest("/api/v1/contests/{contestId}/my-winner-status", contest.id!!, getBearerToken(member.id))
            .statusCode(400)
            .body("code", equalTo(ContestErrorCode.WINNER_NOT_ANNOUNCED.code))
    }

    private fun getContest(path: String, contestId: Long, bearer: String? = null): ValidatableResponse {
        val request = RestAssured.given()
        bearer?.let { request.header("Authorization", it) }
        return request.`when`()
            .get(path, contestId)
            .then()
    }

    private fun saveContest(status: ContestStatusType, expiredAt: LocalDateTime): ContestJpaEntity {
        val contest = ContestJpaEntity(
            title = "테스트 공모전",
            startedAt = expiredAt.minusDays(30),
            expiredAt = expiredAt,
            status = status,
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
        return contestJpaRepository.save(contest)
    }

    private companion object {
        const val MISSING_CONTEST_ID = 999_999L
    }
}
