package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("MemberContestController 통합 테스트")
class MemberContestControllerTest : BaseControllerTest() {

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
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 정상 케이스")
    fun `getMyParticipatedContests - 참여한 콘테스트 목록을 조회한다`() {
        val member = createAndSaveMember()
        val contest1 = saveContest(title = "콘테스트1", subTitle = "부제1", description = "설명1")
        val contest2 = saveContest(title = "콘테스트2", subTitle = "부제2", description = "설명2")
        spreadParticipatedAt(listOf(participate(member, contest1), participate(member, contest2)), listOf(1L, 2L))

        requestMyContests(member.id, page = 0, size = 20)
            .statusCode(200)
            .body("message", equalTo("참여한 콘테스트 목록을 성공적으로 조회했습니다."))
            .body("data", notNullValue())
            .body("data.totalElements", equalTo(2))
            .body("data.content.subTitle", contains("부제2", "부제1"))
            .body("data.content.description", contains("설명2", "설명1"))
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 참여한 콘테스트가 없는 경우")
    fun `getMyParticipatedContests - 참여한 콘테스트가 없으면 빈 목록을 반환한다`() {
        // given
        val member = createAndSaveMember()
        val authHeader = getBearerToken(member.id)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .queryParam("page", 0)
            .queryParam("size", 20)
        .`when`()
            .get("/api/v1/members/me/contests")
        .then()
            .statusCode(200)
            .body("message", equalTo("참여한 콘테스트 목록을 성공적으로 조회했습니다."))
            .body("data", notNullValue())
            .body("data.totalElements", equalTo(0))
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 페이지네이션 동작 확인")
    fun `getMyParticipatedContests - 페이지네이션이 정상 동작한다`() {
        // given
        val member = createAndSaveMember()
        val board = createAndSaveBoard()
        val authHeader = getBearerToken(member.id)

        repeat(5) { index ->
            val contest = contestJpaRepository.save(
                ContestJpaEntity(
                    title = "콘테스트${index + 1}",
                    startedAt = LocalDateTime.now(),
                    expiredAt = LocalDateTime.now().plusDays(7),
                    thumbnailUrl = "https://example.com/thumbnail.jpg"
                )
            )
            val feed = feedJpaRepository.save(
                FeedJpaEntity(title = "피드${index + 1}", content = "내용", board = board, member = member)
            )
            contestParticipationJpaRepository.save(ContestParticipationJpaEntity(member = member, contest = contest, feed = feed))
        }

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .queryParam("page", 0)
            .queryParam("size", 2)
        .`when`()
            .get("/api/v1/members/me/contests")
        .then()
            .statusCode(200)
            .body("data.totalElements", equalTo(5))
            .body("data.totalPages", equalTo(3))
            .body("data.size", equalTo(2))
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 수상 시 winnerStatus가 WON, 미수상 발표완료 시 LOST, 발표 전 PENDING")
    fun `getMyParticipatedContests - winnerStatus 3상태를 구분한다`() {
        val member = createAndSaveMember()
        val board = createAndSaveBoard()
        val authHeader = getBearerToken(member.id)

        val wonContest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "수상 콘테스트",
                startedAt = LocalDateTime.now().minusDays(7),
                expiredAt = LocalDateTime.now().minusDays(1),
                status = ContestStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "수상작", content = "내용", board = board, member = member)
        )
        val participation = contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = wonContest, feed = feed)
        )
        contestWinnerJpaRepository.save(
            ContestWinnerJpaEntity(
                winnerRank = 1,
                description = "수상 설명",
                acceptanceSpeech = "",
                contest = wonContest,
                participation = participation
            )
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .queryParam("page", 0)
            .queryParam("size", 20)
        .`when`()
            .get("/api/v1/members/me/contests")
        .then()
            .statusCode(200)
            .body("data.content[0].status", equalTo("EXPIRED"))
            .body("data.content[0].winnerStatus", equalTo("WON"))
            .body("data.content[0].winnerRank", equalTo(1))
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 발표 완료 미수상이면 winnerStatus가 LOST이다")
    fun `getMyParticipatedContests - 발표 완료 미수상이면 winnerStatus가 LOST이다`() {
        val member = createAndSaveMember()
        val board = createAndSaveBoard()
        val authHeader = getBearerToken(member.id)

        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "낙선 콘테스트",
                startedAt = LocalDateTime.now().minusDays(7),
                expiredAt = LocalDateTime.now().minusDays(1),
                status = ContestStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작", content = "내용", board = board, member = member)
        )
        contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .queryParam("page", 0)
            .queryParam("size", 20)
        .`when`()
            .get("/api/v1/members/me/contests")
        .then()
            .statusCode(200)
            .body("data.content[0].status", equalTo("EXPIRED"))
            .body("data.content[0].winnerStatus", equalTo("LOST"))
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 마감됐지만 발표 전이면 status는 EXPIRED, winnerStatus는 PENDING이다")
    fun `getMyParticipatedContests - 마감 후 발표 전이면 EXPIRED와 PENDING이다`() {
        val member = createAndSaveMember()
        val board = createAndSaveBoard()
        val authHeader = getBearerToken(member.id)

        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "마감된 콘테스트",
                startedAt = LocalDateTime.now().minusDays(7),
                expiredAt = LocalDateTime.now().minusDays(1),
                status = ContestStatusType.ACTIVE,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작", content = "내용", board = board, member = member)
        )
        contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .queryParam("page", 0)
            .queryParam("size", 20)
        .`when`()
            .get("/api/v1/members/me/contests")
        .then()
            .statusCode(200)
            .body("data.content[0].status", equalTo("EXPIRED"))
            .body("data.content[0].winnerStatus", equalTo("PENDING"))
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 발표 전이면 winnerStatus가 PENDING이다")
    fun `getMyParticipatedContests - 발표 전이면 winnerStatus가 PENDING이다`() {
        val member = createAndSaveMember()
        val board = createAndSaveBoard()
        val authHeader = getBearerToken(member.id)

        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "진행중 콘테스트",
                startedAt = LocalDateTime.now().minusDays(1),
                expiredAt = LocalDateTime.now().plusDays(7),
                status = ContestStatusType.ACTIVE,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작", content = "내용", board = board, member = member)
        )
        contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        )

        RestAssured.given()
            .header("Authorization", authHeader)
            .queryParam("page", 0)
            .queryParam("size", 20)
        .`when`()
            .get("/api/v1/members/me/contests")
        .then()
            .statusCode(200)
            .body("data.content[0].winnerStatus", equalTo("PENDING"))
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 인증 없이 접근 시 401 에러")
    fun `getMyParticipatedContests - 인증 없이 접근하면 401 에러가 발생한다`() {
        // when & then
        RestAssured.given()
            .queryParam("page", 0)
            .queryParam("size", 20)
        .`when`()
            .get("/api/v1/members/me/contests")
        .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 다른 회원의 참여는 목록과 totalElements에 들어가지 않는다")
    fun `getMyParticipatedContests - 다른 회원의 참여는 빼고 내가 참여한 콘테스트만 반환한다`() {
        val member = createAndSaveMember()
        val other = createOtherMember()
        val shared = saveContest(title = "함께 참여한 콘테스트")
        val mine = saveContest(title = "나만 참여한 콘테스트")
        val othersOnly = saveContest(title = "다른 회원만 참여한 콘테스트")
        listOf(shared, mine).forEach { participate(member, it) }
        listOf(shared, othersOnly).forEach { participate(other, it) }

        requestMyContests(member.id, page = 0, size = 20)
            .statusCode(200)
            .body("data.totalElements", equalTo(2))
            .body("data.content.id", containsInAnyOrder(*idsOf(listOf(shared, mine))))
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 발표 완료 콘테스트에서 다른 회원만 수상하면 내 항목은 LOST, winnerRank null이다")
    fun `getMyParticipatedContests - WINNER_SELECTED 콘테스트에서 다른 회원만 수상하면 내 항목은 LOST이고 winnerRank는 null이다`() {
        val member = createAndSaveMember()
        val other = createOtherMember()
        val contest = saveAnnouncedContest(title = "다른 회원 수상 콘테스트")
        participate(member, contest)
        saveWinner(participate(other, contest), winnerRank = 1)

        requestMyContests(member.id, page = 0, size = 20)
            .statusCode(200)
            .body("data.content.id", contains(contest.id!!.toInt()))
            .hasContestItem(contest, status = "EXPIRED", winnerStatus = "LOST", winnerRank = null)
        requestMyContests(other.id, page = 0, size = 20)
            .statusCode(200)
            .hasContestItem(contest, status = "EXPIRED", winnerStatus = "WON", winnerRank = 1)
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 현재 동작: 피드 2건으로 참여한 콘테스트는 페이지 안에서 한 번만 나오고 totalElements는 content 수다")
    fun `getMyParticipatedContests - 현재 동작 - 내 피드 2건으로 참여해 1건이 수상한 콘테스트는 한 번만 나오고 WON이며 totalElements는 1이다`() {
        val member = createAndSaveMember()
        val contest = saveAnnouncedContest(title = "두 피드로 참여한 콘테스트")
        saveWinner(participate(member, contest), winnerRank = 2)
        participate(member, contest)
        assertThat(contestParticipationJpaRepository.countByContest(contest)).isEqualTo(2)

        requestMyContests(member.id, page = 0, size = 20)
            .statusCode(200)
            .body("data.content.id", contains(contest.id!!.toInt()))
            .hasContestItem(contest, status = "EXPIRED", winnerStatus = "WON", winnerRank = 2)
            .body("data.totalElements", equalTo(1))
            .body("data.totalPages", equalTo(1))
            .body("data.isLast", equalTo(true))
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - 콘테스트 생성 순서가 아니라 참여 기록 생성 시각 최신순으로 페이지를 나눈다")
    fun `getMyParticipatedContests - 참여 기록 createdAt 최신순으로 size 2씩 page 0·1·2를 나눈다`() {
        val member = createAndSaveMember()
        val contests = (1..5).map { saveContest(title = "콘테스트$it") }
        spreadParticipatedAt(contests.map { participate(member, it) }, listOf(3L, 1L, 5L, 2L, 4L))

        assertContestPage(member.id, page = 0, expected = listOf(contests[2], contests[4]), isLast = false)
        assertContestPage(member.id, page = 1, expected = listOf(contests[0], contests[3]), isLast = false)
        assertContestPage(member.id, page = 2, expected = listOf(contests[1]), isLast = true)
    }

    @Test
    @DisplayName("내가 참여한 콘테스트 목록 조회 - page가 음수면 400 C103")
    fun `getMyParticipatedContests - page가 음수면 400 C103을 반환한다`() {
        val member = createAndSaveMember()

        requestMyContests(member.id, page = -1, size = 20)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_NUMBER.code))
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 1001])
    @DisplayName("내가 참여한 콘테스트 목록 조회 - size가 1 미만이거나 1000을 넘으면 400 C104")
    fun `getMyParticipatedContests - size가 1 미만이거나 1000을 넘으면 400 C104를 반환한다`(size: Int) {
        val member = createAndSaveMember()

        requestMyContests(member.id, page = 0, size = size)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_SIZE.code))
    }

    private fun createOtherMember(): MemberJpaEntity {
        return createAndSaveMember(
            memberId = "othermember",
            nickname = "다른유저",
            email = "other@example.com",
            socialId = "67890"
        )
    }

    private fun saveContest(
        title: String,
        subTitle: String? = null,
        description: String? = null,
        status: ContestStatusType = ContestStatusType.ACTIVE,
        expiredAt: LocalDateTime = LocalDateTime.now().plusDays(7)
    ): ContestJpaEntity {
        val contest = ContestJpaEntity(
            title = title,
            subTitle = subTitle,
            description = description,
            startedAt = expiredAt.minusDays(8),
            expiredAt = expiredAt,
            status = status,
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
        return contestJpaRepository.save(contest)
    }

    private fun saveAnnouncedContest(title: String): ContestJpaEntity {
        return saveContest(
            title = title,
            status = ContestStatusType.WINNER_SELECTED,
            expiredAt = LocalDateTime.now().minusDays(1)
        )
    }

    private fun participate(member: MemberJpaEntity, contest: ContestJpaEntity): ContestParticipationJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작", content = "내용", board = createAndSaveBoard(), member = member)
        )
        return contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        )
    }

    private fun saveWinner(participation: ContestParticipationJpaEntity, winnerRank: Int): ContestWinnerJpaEntity {
        val winner = ContestWinnerJpaEntity(
            winnerRank = winnerRank,
            description = "수상 설명",
            contest = participation.contest,
            participation = participation
        )
        return contestWinnerJpaRepository.save(winner)
    }

    private fun spreadParticipatedAt(participations: List<ContestParticipationJpaEntity>, hours: List<Long>) {
        val createdAts = hours.map { BASE_TIME.plusHours(it) }
        participations.zip(createdAts).forEach { (participation, createdAt) ->
            jdbcTemplate.update(UPDATE_PARTICIPATED_AT, createdAt, participation.id)
        }
        val stored = participations.map {
            jdbcTemplate.queryForObject(SELECT_PARTICIPATED_AT, LocalDateTime::class.java, it.id)
        }
        assertThat(stored).doesNotHaveDuplicates().containsExactlyElementsOf(createdAts)
    }

    private fun requestMyContests(memberPk: Long, page: Int, size: Int): ValidatableResponse {
        return RestAssured.given()
            .header("Authorization", getBearerToken(memberPk))
            .queryParam("page", page)
            .queryParam("size", size)
        .`when`()
            .get("/api/v1/members/me/contests")
        .then()
    }

    private fun assertContestPage(memberPk: Long, page: Int, expected: List<ContestJpaEntity>, isLast: Boolean) {
        requestMyContests(memberPk, page, size = 2)
            .statusCode(200)
            .body("data.content.id", contains(*idsOf(expected)))
            .body("data.page", equalTo(page))
            .body("data.totalElements", equalTo(5))
            .body("data.totalPages", equalTo(3))
            .body("data.isLast", equalTo(isLast))
    }

    private fun ValidatableResponse.hasContestItem(
        contest: ContestJpaEntity,
        status: String,
        winnerStatus: String,
        winnerRank: Int?
    ): ValidatableResponse {
        val item = "data.content.find { it.id == ${contest.id} }"
        return body("$item.status", equalTo(status))
            .body("$item.winnerStatus", equalTo(winnerStatus))
            .body("$item.winnerRank", equalTo(winnerRank))
    }

    private fun idsOf(contests: List<ContestJpaEntity>): Array<Int> = contests.map { it.id!!.toInt() }.toTypedArray()

    private companion object {
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        const val UPDATE_PARTICIPATED_AT = "UPDATE contest_participation SET created_at = ? WHERE id = ?"
        const val SELECT_PARTICIPATED_AT = "SELECT created_at FROM contest_participation WHERE id = ?"
    }
}
