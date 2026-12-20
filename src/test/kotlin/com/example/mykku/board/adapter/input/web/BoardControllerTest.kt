package com.example.mykku.board.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("BoardController 통합 테스트")
class BoardControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var likeFeedJpaRepository: LikeFeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("게시판 목록 조회 - 정상 케이스")
    fun `getBoards - 정상적으로 게시판 목록을 조회한다`() {
        val free = boardJpaRepository.save(BoardJpaEntity(title = "자유게시판", logo = "logo1.png"))
        val info = boardJpaRepository.save(BoardJpaEntity(title = "정보게시판", logo = "logo2.png"))

        RestAssured.given()
            .`when`()
            .get("/api/v1/boards")
            .then()
            .statusCode(200)
            .body("message", equalTo("게시판 목록을 성공적으로 조회했습니다."))
            .body("data.boards", notNullValue())
            .body("data.boards.size()", equalTo(2))
            .body(BOARD_ID_TITLE_LOGO_ROWS, containsInAnyOrder(boardRow(free), boardRow(info)))
    }

    private fun boardRow(board: BoardJpaEntity): List<Any> = listOf(board.id!!.toInt(), board.title, board.logo)

    @Test
    @DisplayName("게시판 목록 조회 - 빈 목록")
    fun `getBoards - 게시판이 없으면 빈 목록을 반환한다`() {
        RestAssured.given()
            .`when`()
            .get("/api/v1/boards")
            .then()
            .statusCode(200)
            .body("message", equalTo("게시판 목록을 성공적으로 조회했습니다."))
            .body("data.boards.size()", equalTo(0))
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - 정상 케이스")
    fun `getFeedsByBoard - 정상적으로 보드별 피드 목록을 조회한다`() {
        val member = createFeedMember(memberId = "testmemberid1", socialId = "member1", email = "member1@example.com")
        val board = boardJpaRepository.save(BoardJpaEntity(title = "테스트 게시판", logo = "test_logo.png"))
        saveFeedAt(member, board, "보드 피드 2", BASE_TIME.plusHours(1))
        saveFeedAt(member, board, "보드 피드 1", BASE_TIME)

        requestBoardFeeds(board.id!!)
            .statusCode(200)
            .body("message", equalTo("보드별 피드 목록을 성공적으로 조회했습니다."))
            .body("data.feeds.size()", equalTo(2))
            .body("data.feeds.title", contains("보드 피드 2", "보드 피드 1"))
            .body("data.currentPage", equalTo(0))
            .body("data.size", equalTo(10))
            .body("data.totalElements", equalTo(2))
            .body("data.totalPages", equalTo(1))
            .body("data.hasNext", equalTo(false))
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - 피드가 size보다 많으면 첫 페이지는 hasNext가, 마지막 페이지는 hasPrevious가 true다")
    fun `getFeedsByBoard - size 1이면 피드 2건을 최신순으로 page 0·1에 나누고 hasNext·hasPrevious를 채운다`() {
        val member = createFeedMember(memberId = "pagemember", socialId = "pagemember", email = "page@example.com")
        val board = boardJpaRepository.save(BoardJpaEntity(title = "테스트 게시판", logo = "test_logo.png"))
        saveFeedAt(member, board, "보드 피드 1", BASE_TIME)
        saveFeedAt(member, board, "보드 피드 2", BASE_TIME.plusHours(1))

        assertBoardFeedPage(board.id!!, page = 0, expectedTitle = "보드 피드 2", hasNext = true)
        assertBoardFeedPage(board.id!!, page = 1, expectedTitle = "보드 피드 1", hasNext = false)
    }

    private fun assertBoardFeedPage(boardId: Long, page: Int, expectedTitle: String, hasNext: Boolean) {
        requestBoardFeeds(boardId, page, size = 1)
            .statusCode(200)
            .body("data.feeds.title", contains(expectedTitle))
            .body("data.currentPage", equalTo(page))
            .body("data.size", equalTo(1))
            .body("data.totalElements", equalTo(2))
            .body("data.totalPages", equalTo(2))
            .body("data.hasNext", equalTo(hasNext))
            .body("data.hasPrevious", equalTo(page > 0))
    }

    private fun saveFeedAt(member: MemberJpaEntity, board: BoardJpaEntity, title: String, createdAt: LocalDateTime) {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = title, content = "$title 내용", member = member, board = board)
        )
        jdbcTemplate.update(UPDATE_FEED_CREATED_AT, createdAt, feed.id)
    }

    private fun requestBoardFeeds(boardId: Long, page: Int = 0, size: Int = 10): ValidatableResponse =
        RestAssured.given()
            .queryParam("page", page)
            .queryParam("size", size)
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", boardId)
            .then()

    @Test
    @DisplayName("보드별 인기 피드 목록 조회 - 정상 케이스")
    fun `getPopularFeedsByBoard - 실제 좋아요 개수 순으로 인기 피드 목록을 조회한다`() {
        val author = createFeedMember(memberId = "testmemberid2", socialId = "member1", email = "member1@example.com")
        val liker = createFeedMember(memberId = "testmemberid3", socialId = "member2", email = "member2@example.com")
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val popularFeed1 = feedJpaRepository.save(
            FeedJpaEntity(
                title = "인기 피드 1",
                content = "인기 피드 내용 1",
                member = author,
                board = board
            )
        )
        val popularFeed2 = feedJpaRepository.save(
            FeedJpaEntity(
                title = "인기 피드 2",
                content = "인기 피드 내용 2",
                member = author,
                board = board
            )
        )
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = author, feed = popularFeed1))
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = liker, feed = popularFeed1))
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = author, feed = popularFeed2))

        RestAssured.given()
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds/popular", board.id)
            .then()
            .log().ifValidationFails()
            .statusCode(200)
            .body("message", equalTo("인기 피드 목록을 성공적으로 조회했습니다."))
            .body("data.feeds.size()", equalTo(2))
            .body("data.feeds[0].rank", equalTo(1))
            .body("data.feeds[0].title", equalTo("인기 피드 1"))
            .body("data.feeds[0].content", equalTo("인기 피드 내용 1"))
            .body("data.feeds[1].rank", equalTo(2))
            .body("data.feeds[1].title", equalTo("인기 피드 2"))
            .body("data.feeds[1].content", equalTo("인기 피드 내용 2"))

        RestAssured.given()
            .queryParam("page", 0)
            .queryParam("size", 10)
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", board.id)
            .then()
            .statusCode(200)
            .body("data.feeds.find { it.title == '인기 피드 1' }.likeCount", equalTo(2))
            .body("data.feeds.find { it.title == '인기 피드 2' }.likeCount", equalTo(1))
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - 좋아요한 피드는 isLiked=true이면서 likeCount가 0보다 크다")
    fun `getFeedsByBoard - 좋아요를 누른 피드는 isLiked와 likeCount가 함께 반영된다`() {
        val author = createFeedMember(memberId = "feedauthor", socialId = "author1", email = "author1@example.com")
        val liker = createFeedMember(memberId = "feedliker", socialId = "liker1", email = "liker1@example.com")
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "좋아요 게시판",
                logo = "test_logo.png"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(
                title = "좋아요 피드",
                content = "좋아요 피드 내용",
                member = author,
                board = board
            )
        )
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = author, feed = feed))
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = liker, feed = feed))

        RestAssured.given()
            .headers(createAuthHeaders(liker.id))
            .queryParam("page", 0)
            .queryParam("size", 10)
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", board.id)
            .then()
            .log().ifValidationFails()
            .statusCode(200)
            .body("data.feeds.size()", equalTo(1))
            .body("data.feeds[0].isLiked", equalTo(true))
            .body("data.feeds[0].likeCount", equalTo(2))
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - 좋아요를 취소하면 likeCount가 즉시 줄어든다")
    fun `getFeedsByBoard - 좋아요 삭제 후 likeCount가 실시간으로 반영된다`() {
        val author = createFeedMember(memberId = "cancelauthor", socialId = "cancel1", email = "cancel1@example.com")
        val liker = createFeedMember(memberId = "cancelliker", socialId = "cancel2", email = "cancel2@example.com")
        val board = boardJpaRepository.save(BoardJpaEntity(title = "좋아요 취소 게시판", logo = "test_logo.png"))
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "좋아요 취소 피드", content = "좋아요 취소 피드 내용", member = author, board = board)
        )
        listOf(author, liker).forEach { likeFeedJpaRepository.save(LikeFeedJpaEntity(member = it, feed = feed)) }
        RestAssured.given().headers(createAuthHeaders(liker.id))
            .`when`().delete("/api/v1/likes/feeds/{feedId}", feed.id).then().statusCode(200)

        RestAssured.given().headers(createAuthHeaders(liker.id)).queryParam("page", 0).queryParam("size", 10)
            .`when`().get("/api/v1/boards/{boardId}/feeds", board.id)
            .then().statusCode(200)
            .body("data.feeds[0].likeCount", equalTo(1))
            .body("data.feeds[0].isLiked", equalTo(false))
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - commentCount는 대댓글까지 포함해 실시간 집계된다")
    fun `getFeedsByBoard - commentCount가 대댓글을 포함해 실시간으로 반영된다`() {
        val author = createFeedMember(memberId = "cmtauthor", socialId = "cmt1", email = "cmt1@example.com")
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "댓글 수 게시판",
                logo = "test_logo.png"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(
                title = "댓글 수 피드",
                content = "댓글 수 피드 내용",
                member = author,
                board = board
            )
        )
        val parentComment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "부모 댓글", feed = feed, member = author)
        )
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "대댓글 1", feed = feed, parentComment = parentComment, member = author)
        )
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "대댓글 2", feed = feed, parentComment = parentComment, member = author)
        )

        RestAssured.given()
            .queryParam("page", 0)
            .queryParam("size", 10)
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", board.id)
            .then()
            .statusCode(200)
            .body("data.feeds.size()", equalTo(1))
            .body("data.feeds[0].commentCount", equalTo(3))
            .body("data.feeds[0].comment.content", equalTo("부모 댓글"))
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - 첫 댓글 작성자가 탈퇴해도 미리보기 내용이 나간다")
    fun `getFeedsByBoard - 탈퇴 회원의 첫 댓글도 미리보기에 포함된다`() {
        val author = createFeedMember(memberId = "prevauthor", socialId = "prev1", email = "prev1@example.com")
        val board = boardJpaRepository.save(BoardJpaEntity(title = "미리보기 게시판", logo = "test_logo.png"))
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "미리보기 피드", content = "미리보기 피드 내용", member = author, board = board)
        )
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "탈퇴자 첫 댓글", feed = feed, member = null))
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "두번째 댓글", feed = feed, member = author))

        RestAssured.given()
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", board.id)
            .then()
            .statusCode(200)
            .body("data.feeds[0].commentCount", equalTo(2))
            .body("data.feeds[0].comment.content", equalTo("탈퇴자 첫 댓글"))
            .body("data.feeds[0].comment.profileImage", equalTo(null))
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - 내가 차단한 회원의 첫 댓글은 미리보기에서 건너뛴다")
    fun `getFeedsByBoard - 내가 차단한 회원의 첫 댓글은 미리보기에서 건너뛴다`() {
        val viewer = createFeedMember(memberId = "pvviewer", socialId = "pvviewer", email = "pvviewer@example.com")
        val author = createFeedMember(memberId = "pvauthor", socialId = "pvauthor", email = "pvauthor@example.com")
        val blocked = createFeedMember(memberId = "pvblocked", socialId = "pvblocked", email = "pvblocked@example.com")
        val board = boardJpaRepository.save(BoardJpaEntity(title = "미리보기 게시판", logo = "test_logo.png"))
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "미리보기 피드", content = "미리보기 피드 내용", member = author, board = board)
        )
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "차단 회원 첫 댓글", feed = feed, member = blocked))
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "두번째 댓글", feed = feed, member = author))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = blocked))

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", board.id)
            .then()
            .statusCode(200)
            .body("data.feeds.size()", equalTo(1))
            .body("data.feeds[0].comment.content", equalTo("두번째 댓글"))
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - 나를 차단한 회원의 댓글만 있으면 미리보기가 비어 있다")
    fun `getFeedsByBoard - 나를 차단한 회원의 댓글만 있으면 미리보기가 비어 있다`() {
        val viewer = createFeedMember(memberId = "pvblockedme", socialId = "pvblockedme", email = "pvme@example.com")
        val author = createFeedMember(memberId = "pvauthor2", socialId = "pvauthor2", email = "pvauthor2@example.com")
        val blocker = createFeedMember(memberId = "pvblocker", socialId = "pvblocker", email = "pvblocker@example.com")
        val board = boardJpaRepository.save(BoardJpaEntity(title = "미리보기 게시판", logo = "test_logo.png"))
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "미리보기 피드", content = "미리보기 피드 내용", member = author, board = board)
        )
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "차단자 댓글", feed = feed, member = blocker))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = viewer))

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", board.id)
            .then()
            .statusCode(200)
            .body("data.feeds.size()", equalTo(1))
            .body("data.feeds[0].comment.content", equalTo(""))
            .body("data.feeds[0].comment.profileImage", equalTo(null))
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - 댓글 수에서 차단 관계 회원의 댓글·답글과 그 댓글의 답글은 빠진다")
    fun `getFeedsByBoard - 댓글 수에서 차단 관계 회원의 댓글과 그 답글은 빠진다`() {
        val viewer = createFeedMember(memberId = "cntviewer", socialId = "cntviewer", email = "cntviewer@example.com")
        val blocker = createFeedMember(memberId = "cntblocker", socialId = "cntblocker", email = "cntb@example.com")
        val board = boardJpaRepository.save(BoardJpaEntity(title = "댓글 수 게시판", logo = "test_logo.png"))
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "댓글 수 피드", content = "댓글 수 피드 내용", member = viewer, board = board)
        )
        val blockerTop = saveComment(feed, blocker, null)
        saveComment(feed, viewer, blockerTop)
        val viewerTop = saveComment(feed, viewer, null)
        saveComment(feed, blocker, viewerTop)
        val withdrawnTop = saveComment(feed, null, null)
        saveComment(feed, viewer, withdrawnTop)
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = viewer))

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", board.id)
            .then()
            .statusCode(200)
            .body("data.feeds.size()", equalTo(1))
            .body("data.feeds[0].commentCount", equalTo(3))
    }

    private fun saveComment(
        feed: FeedJpaEntity,
        member: MemberJpaEntity?,
        parent: FeedCommentJpaEntity?
    ): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = feed, member = member, parentComment = parent)
        )

    @Test
    @DisplayName("보드별 인기 피드 목록 조회 - 빈 목록")
    fun `getPopularFeedsByBoard - 인기 피드가 없으면 빈 목록을 반환한다`() {
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )

        RestAssured.given()
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds/popular", board.id)
            .then()
            .statusCode(200)
            .body("message", equalTo("인기 피드 목록을 성공적으로 조회했습니다."))
            .body("data.feeds.size()", equalTo(0))
    }

    private fun createFeedMember(
        memberId: String,
        socialId: String,
        email: String,
        nickname: String = "테스터"
    ): MemberJpaEntity {
        return memberJpaRepository.save(
            MemberJpaEntity(
                memberId = memberId,
                socialId = socialId,
                provider = SocialProvider.GOOGLE,
                email = email,
                nickname = nickname,
                role = null,
                profileImage = ""
            )
        )
    }

    @Test
    @DisplayName("보드별 피드 목록 조회 - 존재하지 않는 게시판이면 404")
    fun `getFeedsByBoard - 존재하지 않는 게시판이면 404를 반환한다`() {
        RestAssured.given()
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds", 999999L)
            .then()
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
    }

    @Test
    @DisplayName("보드별 인기 피드 목록 조회 - 존재하지 않는 게시판이면 404")
    fun `getPopularFeedsByBoard - 존재하지 않는 게시판이면 404를 반환한다`() {
        RestAssured.given()
            .`when`()
            .get("/api/v1/boards/{boardId}/feeds/popular", 999999L)
            .then()
            .statusCode(404)
            .body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
    }

    private companion object {
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        const val UPDATE_FEED_CREATED_AT = "UPDATE feed SET created_at = ? WHERE id = ?"
        const val BOARD_ID_TITLE_LOGO_ROWS = "data.boards.collect { [it.id, it.title, it.logo] }"
    }
}
