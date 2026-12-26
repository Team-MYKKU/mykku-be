package com.example.mykku.board.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.admin.support.OfficialAccountFixture
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.like.exception.LikeErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.HibernateStatisticsDelta
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("게시판 공개 상태 노출 통합 테스트 - 비공개·테스터만 게시판은 일반 회원·비로그인에게 없는 게시판과 같다(B1~B9)")
class BoardVisibilityLeakControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private lateinit var boards: Map<String, Long>

    @BeforeEach
    fun seed() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        boards = BOARD_ROWS.associate { (name, visibility, order) -> name to saveBoard(name, visibility, order) }
    }

    @Nested
    @DisplayName("B1 게시판 목록")
    inner class BoardList {

        @Test
        @DisplayName("비로그인·일반 회원은 공개 게시판만 표시 순서대로 받고 비공개·테스터만은 받지 않는다")
        fun `공개 게시판만`() {
            val expected = listOf("공개2", "공개1").map { boards.getValue(it) }

            assertThat(listIds(RestAssured.given().get(LIST))).containsExactlyElementsOf(expected)
            assertThat(listIds(asMember(general).get(LIST))).containsExactlyElementsOf(expected)
        }

        @Test
        @DisplayName("숨긴 게시판을 만들기 전후로 일반 회원의 목록 응답 본문이 같다")
        fun `숨긴 게시판 전후 공개 응답`() {
            jdbcTemplate.update("DELETE FROM board WHERE visibility <> 'PUBLIC'")
            val before = body(asMember(general).get(LIST))

            saveBoard("새 테스터만", TESTER_ONLY, 0)
            saveBoard("새 비공개", PRIVATE, 0)

            assertThat(body(asMember(general).get(LIST))).isEqualTo(before)
        }
    }

    @Nested
    @DisplayName("B1 게시판 목록 선택 인증(D5)")
    inner class BoardListOptionalAuth {

        @Test
        @DisplayName("유효한 비테스터 토큰은 헤더 없을 때와 같은 응답 본문이다")
        fun `비테스터 토큰은 헤더 없음과 같다`() {
            assertThat(body(asMember(general).get(LIST))).isEqualTo(body(RestAssured.given().get(LIST)))
        }

        @Test
        @DisplayName("테스터 토큰은 테스터만 게시판도 표시 순서대로 받고 비공개는 받지 않는다")
        fun `테스터 토큰은 테스터만도 받는다`() {
            val expected = listOf("테스터만", "공개2", "공개1").map { boards.getValue(it) }

            assertThat(listIds(asMember(tester).get(LIST))).containsExactlyElementsOf(expected)
        }
    }

    @Nested
    @DisplayName("B2~B5 게시판 id 경로(게시판 피드·고정·인기·게시판 내 검색)")
    inner class BoardIdPaths {

        @BeforeEach
        fun seedFeeds() {
            boards.values.forEach { boardId -> rows.pin(boardId, rows.feed(boardId, general.id)) }
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = [FEEDS, PINNED, POPULAR, SEARCH])
        @DisplayName("일반 회원·비로그인은 숨긴 게시판에 404 BO001, 테스터는 테스터만에 200이고 비공개에는 테스터도 404다")
        fun `게시판 id 경로 노출`(path: String) {
            listOf(RestAssured.given(), asMember(general)).forEach { viewer ->
                assertThat(get(viewer, path, "공개1").statusCode).isEqualTo(200)
                assertNotFound(get(viewer, path, "테스터만"))
                assertNotFound(get(viewer, path, "비공개"))
            }
            assertThat(get(asMember(tester), path, "테스터만").statusCode).isEqualTo(200)
            assertNotFound(get(asMember(tester), path, "비공개"))
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = [FEEDS, PINNED, POPULAR, SEARCH])
        @DisplayName("숨긴 게시판 요청의 SQL 수는 없는 게시판 요청과 같다(첫 게시판 조회에서 끝난다)")
        fun `숨김은 없는 게시판과 같은 문장 수`(path: String) {
            val hidden = statements { get(asMember(general), path, "테스터만") }
            val missing = statements { asMember(general).get(path.format(MISSING_ID)) }

            assertThat(hidden).isEqualTo(missing)
        }

        @Test
        @DisplayName("게시판 내 검색은 검색어 오류(FD109)가 게시판 판정보다 먼저다(지금 순서)")
        fun `검색어 오류가 먼저`() {
            val response = asMember(general).queryParam("keyword", " ")
                .get("/api/v1/search/feeds/boards/${boards.getValue("테스터만")}")

            ErrorResponseBytes.assertExact(response, FeedErrorCode.SEARCH_KEYWORD_EMPTY)
        }

        private fun get(viewer: RequestSpecification, path: String, board: String): Response =
            viewer.get(path.format(boards.getValue(board)))
    }

    @Nested
    @DisplayName("B2~B4 공개 게시판 응답 바이트")
    inner class BoardIdPathBytes {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = [FEEDS, PINNED, POPULAR])
        @DisplayName("숨긴 게시판과 그 글을 만들기 전후로 일반 회원의 공개 게시판 응답 본문이 같다")
        fun `숨김 전후 공개 응답`(path: String) {
            jdbcTemplate.update("DELETE FROM board WHERE visibility <> 'PUBLIC'")
            val publicBoard = boards.getValue("공개1")
            rows.pin(publicBoard, rows.feed(publicBoard, general.id))
            val before = body(asMember(general).get(path.format(publicBoard)))

            listOf(TESTER_ONLY, PRIVATE).forEach { visibility ->
                val hidden = saveBoard("새 $visibility", visibility, 0)
                rows.pin(hidden, rows.feed(hidden, general.id))
            }

            assertThat(body(asMember(general).get(path.format(publicBoard)))).isEqualTo(before)
        }
    }

    @Nested
    @DisplayName("B6 피드 작성")
    inner class CreateFeed {

        @Test
        @DisplayName("일반 회원은 숨긴 게시판에 404 BO001이고 피드·업로드·FEED_UPLOAD 활동이 없다")
        fun `일반 회원은 숨긴 게시판에 못 쓴다`() {
            listOf("테스터만", "비공개").forEach { board ->
                assertNotFound(postFeed(general, boards.getValue(board), images = 1))
            }

            assertThat(count("SELECT COUNT(*) FROM feed")).isZero()
            assertThat(testImageUploadService.uploadedUrls).isEmpty()
            assertThat(activityCount(general, ActivityType.FEED_UPLOAD)).isZero()
        }

        @Test
        @DisplayName("테스터는 테스터만 게시판에 쓰고, 비공개 게시판에는 404 BO001이다")
        fun `테스터는 테스터만 게시판에 쓴다`() {
            assertThat(postFeed(tester, boards.getValue("테스터만"), images = 0).statusCode).isEqualTo(200)
            assertNotFound(postFeed(tester, boards.getValue("비공개"), images = 0))

            assertThat(count("SELECT COUNT(*) FROM feed WHERE board_id = ${boards.getValue("테스터만")}")).isEqualTo(1)
        }

        @Test
        @DisplayName("어드민 공식 글은 비공개·테스터만 게시판에도 쓴다(어드민 범위)")
        fun `공식 글은 숨긴 게시판에도 쓴다`() {
            OfficialAccountFixture.insert(jdbcTemplate)
            val session = getAdminSessionId()

            listOf("테스터만", "비공개").forEach { board ->
                val response = RestAssured.given().sessionId(session).contentType(ContentType.MULTIPART)
                    .multiPart(jsonPart("""{"title":"공식 글","content":"본문"}"""))
                    .post("/admin/api/v1/boards/${boards.getValue(board)}/feeds")
                assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
            }
        }
    }

    @Nested
    @DisplayName("B7·B8 게시판 즐겨찾기 등록·해제")
    inner class LikeBoard {

        @Test
        @DisplayName("일반 회원의 숨긴 게시판 즐겨찾기는 404 BO001이고 행이 없으며, 테스터는 테스터만 게시판을 즐겨찾기한다")
        fun `즐겨찾기 등록`() {
            listOf("테스터만", "비공개").forEach { assertNotFound(post(general, "/api/v1/likes/boards/${boards[it]}")) }
            assertThat(post(tester, "/api/v1/likes/boards/${boards["테스터만"]}").statusCode).isEqualTo(200)
            assertNotFound(post(tester, "/api/v1/likes/boards/${boards["비공개"]}"))

            assertThat(count("SELECT COUNT(*) FROM like_board WHERE member_id = ${general.id}")).isZero()
            assertThat(count("SELECT COUNT(*) FROM like_board WHERE member_id = ${tester.id}")).isEqualTo(1)
        }

        @Test
        @DisplayName("숨기기 전에 즐겨찾기했으면 다시 등록은 지금처럼 400 LK101이고, 해제는 지금처럼 된다")
        fun `이미 즐겨찾기와 해제는 그대로`() {
            val boardId = boards.getValue("테스터만")
            rows.boardLike(boardId, general.id)

            ErrorResponseBytes.assertExact(
                post(general, "/api/v1/likes/boards/$boardId"), LikeErrorCode.LIKE_BOARD_ALREADY_LIKED
            )
            assertThat(asMember(general).delete("/api/v1/likes/boards/$boardId").statusCode).isEqualTo(200)
            assertThat(count("SELECT COUNT(*) FROM like_board")).isZero()
        }
    }

    @Nested
    @DisplayName("B9 즐겨찾기 게시판 목록")
    inner class LikedBoards {

        @BeforeEach
        fun seedLikes() {
            listOf(general, tester).forEach { member -> boards.values.forEach { rows.boardLike(it, member.id) } }
        }

        @Test
        @DisplayName("일반 회원은 공개 게시판 즐겨찾기만, 테스터는 테스터만도 받고 비공개는 아무도 받지 않는다")
        fun `목록 노출`() {
            assertThat(likedTitles(general, 20)).containsExactlyInAnyOrder("공개1", "공개2")
            assertThat(likedTitles(tester, 20)).containsExactlyInAnyOrder("공개1", "공개2", "테스터만")
        }

        @Test
        @DisplayName("꽉 찬 첫 쪽(size=1)의 개수·쪽 수도 보이는 게시판만 센다")
        fun `개수도 보이는 게시판만`() {
            assertThat(likedPage(general, 1).jsonPath().getLong("data.totalElements")).isEqualTo(2)
            assertThat(likedPage(general, 1).jsonPath().getInt("data.totalPages")).isEqualTo(2)
            assertThat(likedPage(tester, 1).jsonPath().getLong("data.totalElements")).isEqualTo(3)
        }

        @Test
        @DisplayName("숨긴 게시판을 만들기 전후로 일반 회원의 즐겨찾기 목록 응답 본문이 같다")
        fun `숨긴 게시판 전후 공개 응답`() {
            jdbcTemplate.update("DELETE FROM board WHERE visibility <> 'PUBLIC'")
            val before = body(likedPage(general, 20))

            val hidden = saveBoard("새 테스터만", TESTER_ONLY, 0)
            rows.boardLike(hidden, general.id)

            assertThat(body(likedPage(general, 20))).isEqualTo(before)
        }

        private fun likedTitles(member: MemberJpaEntity, size: Int): List<String> =
            likedPage(member, size).jsonPath().getList("data.content.title", String::class.java)

        private fun likedPage(member: MemberJpaEntity, size: Int): Response {
            val response = asMember(member).queryParam("size", size).get("/api/v1/likes/boards")
            assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
            return response
        }
    }

    private fun saveBoard(title: String, visibility: String, order: Int): Long {
        val id = createAndSaveBoard(title = title).id!!
        jdbcTemplate.update("UPDATE board SET visibility = ?, display_order = ? WHERE id = ?", visibility, order, id)
        return id
    }

    private fun listIds(response: Response): List<Long> {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response.jsonPath().getList("data.boards.id", Long::class.java)
    }

    private fun body(response: Response): String = String(response.asByteArray(), Charsets.UTF_8)

    private fun postFeed(member: MemberJpaEntity, boardId: Long, images: Int): Response {
        val spec = asMember(member).contentType(ContentType.MULTIPART)
            .multiPart(jsonPart("""{"title":"글","content":"본문","boardId":$boardId}"""))
        repeat(images) { spec.multiPart(MultipartParts.image("images")) }
        return spec.post("/api/v1/feeds")
    }

    private fun jsonPart(json: String) = MultiPartSpecBuilder(json).controlName("request")
        .mimeType("application/json").charset(Charsets.UTF_8).build()

    private fun post(member: MemberJpaEntity, path: String): Response = asMember(member).post(path)

    private fun count(sql: String): Long = jdbcTemplate.queryForObject(sql, Long::class.java)!!

    private fun activityCount(member: MemberJpaEntity, type: ActivityType): Long = jdbcTemplate.queryForList(
        "SELECT `count` FROM member_activity_count WHERE member_id = ? AND activity_type = ?",
        Long::class.java, member.id, type.name
    ).singleOrNull() ?: 0L

    private fun statements(request: () -> Unit): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements(request)

    private fun assertNotFound(response: Response) =
        ErrorResponseBytes.assertExact(response, BoardErrorCode.BOARD_NOT_FOUND)

    private fun asMember(member: MemberJpaEntity): RequestSpecification =
        RestAssured.given().headers(createAuthHeaders(member.id))

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        const val LIST = "/api/v1/boards"
        const val FEEDS = "/api/v1/boards/%d/feeds"
        const val PINNED = "/api/v1/boards/%d/feeds/pinned"
        const val POPULAR = "/api/v1/boards/%d/feeds/popular"
        const val SEARCH = "/api/v1/search/feeds/boards/%d?keyword=글"
        const val MISSING_ID = 999_999L
        val BOARD_ROWS = listOf(
            Triple("공개1", PUBLIC, 3), Triple("테스터만", TESTER_ONLY, 1), Triple("비공개", PRIVATE, 2),
            Triple("공개2", PUBLIC, 1)
        )
    }
}
