package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("콘테스트 공개 상태 노출 통합 테스트 - 비공개·테스터만 콘테스트는 일반 회원·비로그인에게 없는 콘테스트와 같다(C1~C6, C11)")
class ContestVisibilityLeakControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity

    @BeforeEach
    fun setUpMembers() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
    }

    @Nested
    @DisplayName("C1 목록")
    inner class ListContests {

        private lateinit var ids: Map<String, Long>

        @BeforeEach
        fun seed() {
            ids = LIST_ROWS.mapIndexed { index, (name, active, visibility) ->
                name to saveContest(name, visibility, active = active, createdMinute = index)
            }.toMap()
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.example.mykku.contest.adapter.input.web.ContestVisibilityLeakControllerTest#listCases")
        @DisplayName("일반 회원은 공개 콘테스트만, 테스터는 공개와 테스터만을 받고 비공개는 아무도 받지 않는다")
        fun `앱 목록 쿼리별 노출`(query: String, generalNames: List<String>, testerNames: List<String>) {
            val generalIds = listIds(general, query)
            val testerIds = listIds(tester, query)

            assertThat(generalIds).containsExactlyElementsOf(generalNames.map { ids.getValue(it) })
            assertThat(testerIds).containsExactlyElementsOf(testerNames.map { ids.getValue(it) })
            assertThat(testerIds.filter { it in generalIds }).containsExactlyElementsOf(generalIds)
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = ["status=ALL", ACTIVE_LATEST, "status=EXPIRED"])
        @DisplayName("꽉 찬 첫 쪽(size=1)의 개수·쪽 수·마지막 여부도 보이는 콘테스트만 센다")
        fun `개수도 보이는 콘테스트만`(query: String) {
            val generalPage = get(general, "/api/v1/contests?$query&size=1").jsonPath()
            val testerPage = get(tester, "/api/v1/contests?$query&size=1").jsonPath()

            val publicCount = PUBLIC_COUNTS.getValue(query)
            assertThat(generalPage.getLong("data.totalElements")).isEqualTo(publicCount)
            assertThat(generalPage.getLong("data.totalPages")).isEqualTo(publicCount)
            assertThat(generalPage.getBoolean("data.isLast")).isEqualTo(publicCount == 1L)
            assertThat(testerPage.getLong("data.totalElements")).isEqualTo(TESTER_COUNTS.getValue(query))
        }
    }

    @Nested
    @DisplayName("C2 상세·C6 내 수상 여부")
    inner class Detail {

        @Test
        @DisplayName("상세 - 일반 회원에게 테스터만·비공개는 404 CN001이고, 테스터는 테스터만만 200이다")
        fun `상세`() {
            val testerOnly = saveContest("테스터만", TESTER_ONLY)
            val private = saveContest("비공개", PRIVATE)
            val public = saveContest("공개", PUBLIC)

            assertNotFound(get(general, "/api/v1/contests/$testerOnly"))
            assertNotFound(get(general, "/api/v1/contests/$private"))
            assertThat(get(general, "/api/v1/contests/$public").statusCode).isEqualTo(200)
            assertThat(get(tester, "/api/v1/contests/$testerOnly").statusCode).isEqualTo(200)
            assertNotFound(get(tester, "/api/v1/contests/$private"))
        }

        @Test
        @DisplayName("내 수상 여부 - 숨긴 콘테스트는 발표 전이어도(CN111) CN001이고, 공개 콘테스트는 지금 규칙(CN111)이다")
        fun `내 수상 여부`() {
            val selected = saveContest("발표함", TESTER_ONLY, status = ContestStatusType.WINNER_SELECTED)
            val notAnnounced = saveContest("발표 전", TESTER_ONLY)
            val public = saveContest("공개 발표 전", PUBLIC)

            assertNotFound(get(general, "/api/v1/contests/$selected/my-winner-status"))
            assertNotFound(get(general, "/api/v1/contests/$notAnnounced/my-winner-status"))
            assertThat(get(tester, "/api/v1/contests/$selected/my-winner-status").statusCode).isEqualTo(200)
            assertError(get(tester, "/api/v1/contests/$notAnnounced/my-winner-status"), WINNER_NOT_ANNOUNCED)
            assertError(get(general, "/api/v1/contests/$public/my-winner-status"), WINNER_NOT_ANNOUNCED)
        }

        @Test
        @DisplayName("내 수상 여부 - 비공개 콘테스트는 테스터에게도 발표 여부와 관계없이 404 CN001이다")
        fun `내 수상 여부 비공개는 테스터도 404`() {
            val selected = saveContest("비공개 발표함", PRIVATE, status = ContestStatusType.WINNER_SELECTED)
            val notAnnounced = saveContest("비공개 발표 전", PRIVATE)

            assertNotFound(get(tester, "/api/v1/contests/$selected/my-winner-status"))
            assertNotFound(get(tester, "/api/v1/contests/$notAnnounced/my-winner-status"))
        }
    }

    @Nested
    @DisplayName("C3~C5 인증 없는 수상 조회(일반 범위 고정)")
    inner class Winners {

        @Test
        @DisplayName("전체 수상자 - 숨긴 콘테스트는 비로그인·테스터 토큰 모두 빠지고 공개 콘테스트는 id 오름차순이다")
        fun `전체 수상자`() {
            val public1 = saveContestWithWinner("공개1", PUBLIC)
            val hidden = saveContestWithWinner("테스터만", TESTER_ONLY)
            val private = saveContestWithWinner("비공개", PRIVATE)
            val public2 = saveContestWithWinner("공개2", PUBLIC)

            val anonymousIds = winnerContestIds(RestAssured.given())
            val testerIds = winnerContestIds(RestAssured.given().headers(createAuthHeaders(tester.id)))

            assertThat(anonymousIds).containsExactly(public1, public2).doesNotContain(hidden, private)
            assertThat(testerIds).containsExactly(public1, public2)
        }

        @Test
        @DisplayName("수상작 목록 - 숨긴 콘테스트는 비로그인·테스터 토큰 모두 404 CN001이고 공개는 200이다")
        fun `수상작 목록`() {
            val hidden = saveContestWithWinner("테스터만", TESTER_ONLY)
            val public = saveContestWithWinner("공개", PUBLIC)

            assertNotFound(RestAssured.given().get("/api/v1/contests/$hidden/winners"))
            assertNotFound(get(tester, "/api/v1/contests/$hidden/winners"))
            assertThat(RestAssured.given().get("/api/v1/contests/$public/winners").statusCode).isEqualTo(200)
        }

        @Test
        @DisplayName("발표 공지 - 숨긴 콘테스트는 공지가 있어도 없어도(CN004) 404 CN001이고, 공개 콘테스트는 지금 규칙(CN004)이다")
        fun `발표 공지`() {
            val announced = saveContest("공지 있음", TESTER_ONLY, status = ContestStatusType.WINNER_SELECTED)
            insertAnnouncement(announced)
            val unannounced = saveContest("공지 없음", PRIVATE)
            val public = saveContest("공개 공지 없음", PUBLIC)

            assertNotFound(RestAssured.given().get("/api/v1/contests/$announced/winner-announcement"))
            assertNotFound(get(tester, "/api/v1/contests/$announced/winner-announcement"))
            assertNotFound(RestAssured.given().get("/api/v1/contests/$unannounced/winner-announcement"))
            val publicResponse = RestAssured.given().get("/api/v1/contests/$public/winner-announcement")
            assertError(publicResponse, ContestErrorCode.WINNER_ANNOUNCEMENT_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("C11 수상 소감·공개 응답·어드민")
    inner class Others {

        @Test
        @DisplayName("숨긴 콘테스트의 수상 소감은 당첨 회원 본인이 지금처럼 고칠 수 있다(D25)")
        fun `숨긴 콘테스트 수상 소감`() {
            val contest = saveContest("테스터만", TESTER_ONLY, status = ContestStatusType.WINNER_SELECTED)
            val winnerId = insertWinner(contest, general)

            val response = RestAssured.given().headers(createAuthHeaders(general.id)).contentType(ContentType.JSON)
                .body("""{"acceptanceSpeech":"소감"}""").patch("/api/v1/contests/winners/$winnerId/acceptance-speech")

            assertThat(response.statusCode).isEqualTo(200)
            assertThat(response.jsonPath().getString("data.acceptanceSpeech")).isEqualTo("소감")
        }

        @Test
        @DisplayName("숨긴 콘테스트를 만들기 전후로 일반 회원의 목록·상세·전체 수상자 응답 본문이 같다")
        fun `숨긴 콘테스트 전후 공개 응답`() {
            val public = saveContestWithWinner("공개", PUBLIC)
            val before = publicBodies(public)

            saveContestWithWinner("테스터만", TESTER_ONLY)
            saveContestWithWinner("비공개", PRIVATE)

            assertThat(publicBodies(public)).isEqualTo(before)
        }

        @Test
        @DisplayName("어드민 목록·수정·참여자 화면은 숨긴 콘테스트도 200이고 참여자 화면은 발표 공지를 읽는다")
        fun `어드민 화면`() {
            val session = getAdminSessionId()
            val private = saveContest("비공개 콘테스트 제목", PRIVATE, status = ContestStatusType.WINNER_SELECTED)
            insertAnnouncement(private)
            val testerOnly = saveContest("테스터만 콘테스트 제목", TESTER_ONLY)

            val listHtml = admin(session).get("/admin/contest").then().statusCode(200).extract().asString()
            assertThat(listHtml).contains("비공개 콘테스트 제목", "테스터만 콘테스트 제목")
            admin(session).get("/admin/contest/$testerOnly/edit").then().statusCode(200)
            val participantsHtml = admin(session).get("/admin/contest/$private/participants").then().statusCode(200)
                .extract().asString()
            assertThat(participantsHtml).contains(ANNOUNCEMENT_TITLE)
        }

        private fun publicBodies(contestId: Long): List<String> = listOf(
            body(get(general, "/api/v1/contests?status=ALL")),
            body(get(general, "/api/v1/contests/$contestId")),
            body(RestAssured.given().get("/api/v1/contests/winners"))
        )
    }

    private fun saveContest(
        title: String,
        visibility: String,
        active: Boolean = true,
        status: ContestStatusType = ContestStatusType.ACTIVE,
        createdMinute: Int? = null
    ): Long {
        val now = LocalDateTime.now()
        val expiredAt = if (active) now.plusDays(4) else now.minusDays(1)
        val entity = ContestJpaEntity(
            title = title, startedAt = now.minusDays(3), expiredAt = expiredAt, status = status,
            thumbnailUrl = "https://example.com/$title.jpg"
        )
        val id = contestJpaRepository.save(entity).id!!
        jdbcTemplate.update("UPDATE contest SET visibility = ? WHERE id = ?", visibility, id)
        createdMinute?.let { jdbcTemplate.update(UPDATE_CREATED_AT, BASE.plusMinutes(it.toLong()), id) }
        return id
    }

    private fun saveContestWithWinner(title: String, visibility: String): Long {
        val id = saveContest(title, visibility, active = false, status = ContestStatusType.WINNER_SELECTED)
        insertWinner(id, general)
        return id
    }

    private fun insertWinner(contestId: Long, member: MemberJpaEntity): Long {
        val board = jdbcTemplate.queryForObject("SELECT MIN(id) FROM board", Long::class.java)
            ?: createAndSaveBoard().id!!
        jdbcTemplate.update(INSERT_FEED, "수상작$contestId", board, member.id)
        val feedId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM feed", Long::class.java)!!
        jdbcTemplate.update(INSERT_PARTICIPATION, member.id, contestId, feedId)
        val participationSql = "SELECT id FROM contest_participation WHERE feed_id = ? AND contest_id = ?"
        val participationId = jdbcTemplate.queryForObject(participationSql, Long::class.java, feedId, contestId)!!
        jdbcTemplate.update(INSERT_WINNER, contestId, participationId)
        return jdbcTemplate.queryForObject(
            "SELECT id FROM contest_winner WHERE participation_id = ?", Long::class.java, participationId
        )!!
    }

    private fun insertAnnouncement(contestId: Long) {
        jdbcTemplate.update(
            "INSERT INTO contest_winner_announcement (contest_id, title, content, announced_at, created_at, " +
                "updated_at) VALUES (?, ?, '내용', ?, NOW(6), NOW(6))",
            contestId, ANNOUNCEMENT_TITLE, LocalDate.of(2026, 12, 1)
        )
    }

    private fun winnerContestIds(request: RequestSpecification): List<Long> {
        val response = request.get("/api/v1/contests/winners")
        assertThat(response.statusCode).isEqualTo(200)
        return response.jsonPath().getList("data.contests.contestId", Long::class.java)
    }

    private fun listIds(member: MemberJpaEntity, query: String): List<Long> {
        val response = get(member, "/api/v1/contests?$query")
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.jsonPath().getList("data.content.id", Long::class.java)
    }

    private fun body(response: Response): String = String(response.asByteArray(), Charsets.UTF_8)

    private fun admin(session: String): RequestSpecification = RestAssured.given().sessionId(session)

    private fun get(member: MemberJpaEntity, path: String): Response =
        RestAssured.given().headers(createAuthHeaders(member.id)).get(path)

    private fun assertNotFound(response: Response) = assertError(response, ContestErrorCode.CONTEST_NOT_FOUND)

    private fun assertError(response: Response, errorCode: DomainErrorCode) =
        ErrorResponseBytes.assertExact(response, errorCode)

    companion object {
        private const val PRIVATE = "PRIVATE"
        private const val TESTER_ONLY = "TESTER_ONLY"
        private const val PUBLIC = "PUBLIC"
        private const val ACTIVE_LATEST = "status=ACTIVE&sortType=LATEST"
        private const val ANNOUNCEMENT_TITLE = "수상자 발표 공지 제목"
        private const val UPDATE_CREATED_AT = "UPDATE contest SET created_at = ? WHERE id = ?"
        private const val INSERT_FEED = "INSERT INTO feed (title, content, like_count, comment_count, board_id, " +
            "member_id, created_at, updated_at) VALUES (?, '본문', 0, 0, ?, ?, NOW(6), NOW(6))"
        private const val INSERT_PARTICIPATION = "INSERT INTO contest_participation (member_id, contest_id, feed_id, " +
            "created_at, updated_at) VALUES (?, ?, ?, NOW(6), NOW(6))"
        private const val INSERT_WINNER = "INSERT INTO contest_winner (winner_rank, award_title, description, " +
            "acceptance_speech, contest_id, participation_id, created_at, updated_at) " +
            "VALUES (1, NULL, '', '', ?, ?, NOW(6), NOW(6))"
        private val WINNER_NOT_ANNOUNCED = ContestErrorCode.WINNER_NOT_ANNOUNCED
        private val BASE: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
        private val LIST_ROWS = listOf(
            Triple("aPublic1", true, PUBLIC), Triple("aTester", true, TESTER_ONLY), Triple("aPrivate", true, PRIVATE),
            Triple("aPublic2", true, PUBLIC), Triple("ePublic", false, PUBLIC), Triple("eTester", false, TESTER_ONLY),
            Triple("ePrivate", false, PRIVATE)
        )
        private val PUBLIC_COUNTS = mapOf("status=ALL" to 3L, ACTIVE_LATEST to 2L, "status=EXPIRED" to 1L)
        private val TESTER_COUNTS = mapOf("status=ALL" to 5L, ACTIVE_LATEST to 3L, "status=EXPIRED" to 2L)

        @JvmStatic
        fun listCases(): List<Arguments> = listOf(
            Arguments.of("status=ALL", listOf("ePublic", "aPublic2", "aPublic1"),
                listOf("eTester", "ePublic", "aPublic2", "aTester", "aPublic1")),
            Arguments.of(ACTIVE_LATEST, listOf("aPublic2", "aPublic1"), listOf("aPublic2", "aTester", "aPublic1")),
            Arguments.of("status=ACTIVE&sortType=POPULAR", listOf("aPublic2", "aPublic1"),
                listOf("aPublic2", "aTester", "aPublic1")),
            Arguments.of("status=ACTIVE&sortType=OLDEST", listOf("aPublic1", "aPublic2"),
                listOf("aPublic1", "aTester", "aPublic2")),
            Arguments.of("status=EXPIRED", listOf("ePublic"), listOf("eTester", "ePublic"))
        )
    }
}
