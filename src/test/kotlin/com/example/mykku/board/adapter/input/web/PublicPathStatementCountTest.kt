package com.example.mykku.board.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.feed.adapter.input.web.UpdateFeedRequestDto
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.HibernateStatisticsDelta
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName(
    "공개 경로 요청당 SQL 수 - 공개 데이터만 있을 때의 문장 수(4f1b0db8에서 잰 값 + 이 PR이 더한 조회는 " +
        "HIDDEN_BOARD_IDS·UPDATE_PRECHECK_VISIBILITY·HIDDEN_ROW_CHECK·MEMBER_LOOKUP 상수로 따로 적는다)"
)
class PublicPathStatementCountTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var environment: Environment

    private val rows: FeedFixtureRows by lazy { FeedFixtureRows(jdbcTemplate) }
    private lateinit var author: MemberJpaEntity
    private lateinit var withdrawnToken: String
    private var boardId: Long = 0
    private var feedId: Long = 0
    private var imageId: Long = 0

    @BeforeEach
    fun seed() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        author = createAndSaveMember(memberId = "author01", email = "author@example.com", socialId = "author")
        withdrawnToken = withdrawnMemberToken()
        boardId = createAndSaveBoard().id!!
        feedId = rows.feed(boardId, author.id)
        rows.feed(boardId, author.id)
        seedFeedChildren()
        seedListContents()
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(PathCase::class)
    @DisplayName("경로마다 문장 수가 고정값과 같다")
    fun `공개 경로 문장 수`(case: PathCase) {
        val statements = HibernateStatisticsDelta(entityManagerFactory).statements {
            val response = send(case)
            assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        }

        assertThat(statements).isEqualTo(case.expected + if (isOsivOff()) case.osivOffExtra else 0L)
    }

    private fun send(case: PathCase): Response {
        val path = case.path.replace("{boardId}", "$boardId").replace("{feedId}", "$feedId")
        val spec = when (case.viewer) {
            Viewer.ANONYMOUS -> RestAssured.given()
            Viewer.AUTHOR -> RestAssured.given().headers(createAuthHeaders(author.id))
            Viewer.WITHDRAWN -> RestAssured.given().header("Authorization", withdrawnToken)
        }
        if (case == PathCase.FEED_UPDATE) return patchFeed(spec, path)
        return spec.get(path)
    }

    private fun patchFeed(spec: RequestSpecification, path: String): Response {
        val request = UpdateFeedRequestDto("수정한 글", null, null, listOf("새태그"), listOf(imageId))
        val part = MultiPartSpecBuilder(Jackson2Mappers.PLAIN.writeValueAsString(request))
            .controlName("request").mimeType(MediaType.APPLICATION_JSON_VALUE).charset(Charsets.UTF_8).build()
        return spec.contentType(ContentType.MULTIPART).multiPart(part).patch(path)
    }

    private fun seedFeedChildren() {
        imageId = rows.image(feedId, "one.jpg").id
        rows.image(feedId, "two.jpg")
        rows.tag(feedId, "태그1")
        rows.tag(feedId, "태그2")
        rows.comment(feedId, null, author.id)
        rows.feedLike(feedId, author.id)
        rows.pin(boardId, feedId)
        rows.boardLike(boardId, author.id)
        val contestId = rows.contest("수상 콘테스트")
        rows.winner(contestId, rows.participation(contestId, feedId, author.id))
    }

    private fun seedListContents() {
        repeat(2) {
            rows.execute(INSERT_FAN_NOTE, "덕질노트$it", "2026-11-1$it")
            rows.execute(INSERT_DAILY_MESSAGE, "덕담$it", "2026-11-1$it")
        }
    }

    private fun withdrawnMemberToken(): String {
        val member = createAndSaveMember(memberId = "gone01", email = "gone@example.com", socialId = "gone")
        val token = getBearerToken(member.id)
        withdraw(member)
        return token
    }

    private fun isOsivOff(): Boolean = !environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)

    enum class Viewer { ANONYMOUS, AUTHOR, WITHDRAWN }

    enum class PathCase(val path: String, val viewer: Viewer, val expected: Long, val osivOffExtra: Long = 0) {
        FEED_DETAIL_ANONYMOUS("/api/v1/feeds/{feedId}", Viewer.ANONYMOUS, 8),
        FEED_DETAIL_MEMBER("/api/v1/feeds/{feedId}", Viewer.AUTHOR, 11, osivOffExtra = 1),
        FEED_UPDATE("/api/v1/feeds/{feedId}", Viewer.AUTHOR, 21 + UPDATE_PRECHECK_VISIBILITY),
        BOARD_FEEDS("/api/v1/boards/{boardId}/feeds", Viewer.ANONYMOUS, 13),
        BOARD_FEEDS_FULL_PAGE("/api/v1/boards/{boardId}/feeds?size=1", Viewer.AUTHOR, 17),
        PINNED_FEEDS("/api/v1/boards/{boardId}/feeds/pinned", Viewer.AUTHOR, 17),
        POPULAR_FEEDS("/api/v1/boards/{boardId}/feeds/popular", Viewer.AUTHOR, 6),
        BOARD_SEARCH("/api/v1/search/feeds/boards/{boardId}?keyword=글&size=1", Viewer.AUTHOR, 5),
        MY_FEEDS("/api/v1/members/me/feeds", Viewer.AUTHOR, 16 + HIDDEN_BOARD_IDS),
        MY_FEEDS_FULL_PAGE("/api/v1/members/me/feeds?size=1", Viewer.AUTHOR, 15 + HIDDEN_BOARD_IDS),
        LIKED_BOARDS("/api/v1/likes/boards", Viewer.AUTHOR, 2 + HIDDEN_BOARD_IDS),
        LIKED_BOARDS_FULL_PAGE("/api/v1/likes/boards?size=1", Viewer.AUTHOR, 3 + HIDDEN_BOARD_IDS),
        AWARD_FEEDS("/api/v1/contests/my-awards/feeds", Viewer.AUTHOR, 18 + HIDDEN_BOARD_IDS),
        BOARD_LIST_ANONYMOUS("/api/v1/boards", Viewer.ANONYMOUS, 1),
        BOARD_LIST_MEMBER("/api/v1/boards", Viewer.AUTHOR, 1 + MEMBER_LOOKUP),
        BOARD_LIST_WITHDRAWN("/api/v1/boards", Viewer.WITHDRAWN, 1 + MEMBER_LOOKUP),
        FAN_NOTE_LIST_ANONYMOUS("/api/v1/fan-notes?size=1", Viewer.ANONYMOUS, 2 + HIDDEN_ROW_CHECK),
        FAN_NOTE_LIST_MEMBER("/api/v1/fan-notes?size=1", Viewer.AUTHOR, 2 + HIDDEN_ROW_CHECK + MEMBER_LOOKUP),
        FAN_NOTE_LIST_WITHDRAWN("/api/v1/fan-notes?size=1", Viewer.WITHDRAWN, 2 + HIDDEN_ROW_CHECK + MEMBER_LOOKUP),
        DAILY_MESSAGE_LIST_ANONYMOUS(DAILY_MESSAGE_LIST, Viewer.ANONYMOUS, 2 + HIDDEN_ROW_CHECK),
        DAILY_MESSAGE_LIST_MEMBER(DAILY_MESSAGE_LIST, Viewer.AUTHOR, 2 + HIDDEN_ROW_CHECK + MEMBER_LOOKUP),
        DAILY_MESSAGE_LIST_WITHDRAWN(DAILY_MESSAGE_LIST, Viewer.WITHDRAWN, 2 + HIDDEN_ROW_CHECK + MEMBER_LOOKUP)
    }

    private companion object {
        const val INSERT_FAN_NOTE = "INSERT INTO fan_note (title, production_date, created_at, updated_at) " +
            "VALUES (?, ?, NOW(6), NOW(6))"
        const val INSERT_DAILY_MESSAGE = "INSERT INTO daily_message (title, content, date, created_at, updated_at) " +
            "VALUES (?, '좋은 하루', ?, NOW(6), NOW(6))"
    }
}

private const val DAILY_MESSAGE_LIST = "/api/v1/daily-messages?date=2026-12-01&size=1"
private const val HIDDEN_BOARD_IDS = 1L
private const val UPDATE_PRECHECK_VISIBILITY = 1L
private const val HIDDEN_ROW_CHECK = 1L
private const val MEMBER_LOOKUP = 1L
