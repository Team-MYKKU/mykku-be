package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.dailymessage.adapter.input.web.CreateCommentRequest
import com.example.mykku.dailymessage.adapter.input.web.UpdateCommentRequest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedCommentRequest
import com.example.mykku.feed.adapter.input.web.dto.UpdateFeedCommentRequest
import com.example.mykku.feed.adapter.input.web.dto.UpdateFeedRequestDto
import com.example.mykku.feed.adapter.output.persistence.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.SessionFactory
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import java.time.LocalDate

@DisplayName("차단 관계 조회(member_block 두 방향·keyword_block) 쿼리가 나가는 횟수 현재 동작 통합 테스트 (ARCH-03 사전)")
class BlockFilterQueryCountControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    private lateinit var viewer: MemberJpaEntity
    private lateinit var iBlocked: MemberJpaEntity
    private lateinit var board: BoardJpaEntity
    private lateinit var feed: FeedJpaEntity
    private lateinit var comment: FeedCommentJpaEntity
    private lateinit var dailyMessage: DailyMessageJpaEntity
    private lateinit var dailyComment: DailyMessageCommentJpaEntity

    @BeforeEach
    fun setUp() {
        viewer = saveMember("viewer")
        iBlocked = saveMember("iblocked")
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = iBlocked))
        board = createAndSaveBoard()
        feed = saveFeed(board, viewer)
        saveFeed(board, iBlocked)
        comment = saveComment(viewer, null)
        saveComment(iBlocked, comment)
        dailyMessage = dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "덕담", content = "본문", date = DAY))
        dailyComment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "덕담 댓글", dailyMessage = dailyMessage, member = viewer)
        )
    }

    @Test
    @DisplayName(
        "현재 동작 - 보드·인기·내 피드 목록은 비로그인이거나 목록이 비면 차단 조회를 하지 않고, " +
            "목록이 있으면 보드·인기는 3번(회원 두 방향·키워드, 차단으로 모두 빠져도), 내 피드는 2번이다"
    )
    fun `현재 동작 - 피드 목록 경로의 차단 조회 쿼리 횟수`() {
        assertCounts(feedListCases())
    }

    @Test
    @DisplayName("현재 동작 - 피드 상세·피드 댓글·덕담 댓글 목록은 비로그인이면 차단 조회를 하지 않고 로그인이면 회원 두 방향 2번이다")
    fun `현재 동작 - 상세와 댓글 목록 경로의 차단 조회 쿼리 횟수`() {
        assertCounts(readCases())
    }

    @Test
    @DisplayName("현재 동작 - 피드 수정·피드 댓글 작성·수정·덕담 댓글 작성·수정 응답은 회원 두 방향 차단 조회를 2번씩 한다")
    fun `현재 동작 - 쓰기 응답 경로의 차단 조회 쿼리 횟수`() {
        assertCounts(writeCases())
    }

    @Test
    @DisplayName(
        "보드 피드 목록이 차단 필터 뒤에도 남으면 숨김 회원 ID를 요청당 한 번만 계산해 " +
            "작성자 필터와 첫 댓글 미리보기·commentCount가 함께 쓰므로 차단 조회는 3번(회원 두 방향·키워드)이다"
    )
    fun `보드 목록의 숨김 회원 ID는 요청당 한 번 계산한다`() {
        assertCounts(listOf(QueryCase("보드 로그인", 3) { asViewer().get(BOARD_FEEDS, board.id) }))
    }

    private fun feedListCases(): List<QueryCase> {
        val emptyBoard = createAndSaveBoard(title = "빈 게시판")
        val blockedOnly = createAndSaveBoard(title = "차단 회원만 쓴 게시판")
        saveFeed(blockedOnly, iBlocked)
        val nobody = saveMember("nobody")
        return listOf(
            QueryCase("보드 비로그인", 0) { anonymous().get(BOARD_FEEDS, board.id) },
            QueryCase("보드 로그인 빈 게시판", 0) { asViewer().get(BOARD_FEEDS, emptyBoard.id) },
            QueryCase("보드 로그인 모두 차단", 3) { asViewer().get(BOARD_FEEDS, blockedOnly.id) },
            QueryCase("인기 비로그인", 0) { anonymous().get(POPULAR_FEEDS, board.id) },
            QueryCase("인기 로그인", 3) { asViewer().get(POPULAR_FEEDS, board.id) },
            QueryCase("내 피드", 2) { asViewer().get(MY_FEEDS) },
            QueryCase("내 피드 빈 목록", 0) { authorized(nobody).get(MY_FEEDS) }
        )
    }

    private fun readCases(): List<QueryCase> = listOf(
        QueryCase("상세 비로그인", 0) { anonymous().get(FEED_DETAIL, feed.id) },
        QueryCase("상세 로그인", 2) { asViewer().get(FEED_DETAIL, feed.id) },
        QueryCase("피드 댓글 비로그인", 0) { anonymous().get(FEED_COMMENTS, feed.id) },
        QueryCase("피드 댓글 로그인", 2) { asViewer().get(FEED_COMMENTS, feed.id) },
        QueryCase("덕담 댓글 비로그인", 0) { anonymous().get(DAILY_COMMENTS, dailyMessage.id) },
        QueryCase("덕담 댓글 로그인", 2) { asViewer().get(DAILY_COMMENTS, dailyMessage.id) }
    )

    private fun writeCases(): List<QueryCase> = listOf(
        QueryCase("피드 수정", 2) { patchFeed() },
        QueryCase("피드 댓글 작성", 2) { json(CreateFeedCommentRequest("새 댓글")).post(FEED_COMMENTS, feed.id) },
        QueryCase("피드 댓글 수정", 2) { json(UpdateFeedCommentRequest("수정")).put(FEED_COMMENT, comment.id) },
        QueryCase("덕담 댓글 작성", 2) { json(CreateCommentRequest("새 댓글")).post(DAILY_COMMENTS, dailyMessage.id) },
        QueryCase("덕담 댓글 수정", 2) { json(UpdateCommentRequest("수정")).put(DAILY_COMMENT, dailyComment.id) }
    )

    private fun assertCounts(cases: List<QueryCase>) {
        val actual = cases.associate { it.name to blockQueries(it.request) }

        assertThat(actual).containsExactlyEntriesOf(cases.associate { it.name to it.expected })
    }

    private fun blockQueries(request: () -> Response): Long {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        statistics.clear()
        statistics.isStatisticsEnabled = true
        try {
            assertThat(request().statusCode).isEqualTo(200)
        } finally {
            statistics.isStatisticsEnabled = false
        }
        return statistics.queries.filter { query -> BLOCK_QUERY_MARKERS.any { query.contains(it) } }
            .sumOf { statistics.getQueryStatistics(it).executionCount }
    }

    private fun patchFeed(): Response {
        val request = Jackson2Mappers.PLAIN.writeValueAsString(UpdateFeedRequestDto("수정", null, null, null, null))
        val part = MultiPartSpecBuilder(request)
            .controlName("request")
            .mimeType(MediaType.APPLICATION_JSON_VALUE)
            .charset(Charsets.UTF_8)
            .build()
        return asViewer().contentType(ContentType.MULTIPART).multiPart(part).patch(FEED_DETAIL, feed.id)
    }

    private fun json(body: Any): RequestSpecification = asViewer().contentType(ContentType.JSON).body(body)

    private fun asViewer(): RequestSpecification = authorized(viewer)

    private fun authorized(member: MemberJpaEntity): RequestSpecification =
        RestAssured.given().headers(createAuthHeaders(member.id))

    private fun anonymous(): RequestSpecification = RestAssured.given()

    private fun saveFeed(target: BoardJpaEntity, author: MemberJpaEntity): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = "피드", content = "본문", board = target, member = author))

    private fun saveComment(author: MemberJpaEntity, parent: FeedCommentJpaEntity?): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = feed, parentComment = parent, member = author)
        )

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, nickname = name, email = "$name@example.com", socialId = "$name-social")

    private class QueryCase(val name: String, val expected: Long, val request: () -> Response)

    private companion object {
        const val BOARD_FEEDS = "/api/v1/boards/{boardId}/feeds"
        const val POPULAR_FEEDS = "/api/v1/boards/{boardId}/feeds/popular"
        const val MY_FEEDS = "/api/v1/members/me/feeds"
        const val FEED_DETAIL = "/api/v1/feeds/{feedId}"
        const val FEED_COMMENTS = "/api/v1/feeds/{feedId}/comments"
        const val FEED_COMMENT = "/api/v1/feeds/comments/{commentId}"
        const val DAILY_COMMENTS = "/api/v1/daily-messages/{dailyMessageId}/comments"
        const val DAILY_COMMENT = "/api/v1/daily-messages/comments/{commentId}"
        val DAY: LocalDate = LocalDate.of(2026, 11, 1)
        val BLOCK_QUERY_MARKERS = listOf(
            "SELECT mb.blocked.id FROM MemberBlockJpaEntity",
            "SELECT mb.blocker.id FROM MemberBlockJpaEntity",
            "SELECT kb.keyword FROM KeywordBlockJpaEntity"
        )
    }
}
