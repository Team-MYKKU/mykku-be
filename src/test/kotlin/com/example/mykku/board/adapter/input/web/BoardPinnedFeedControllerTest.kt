package com.example.mykku.board.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestTagJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestTagJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedTagJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedTagJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("게시판 고정 글 조회(GET /api/v1/boards/{boardId}/feeds/pinned) 통합 테스트")
class BoardPinnedFeedControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedTagJpaRepository: FeedTagJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var likeFeedJpaRepository: LikeFeedJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestTagJpaRepository: ContestTagJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var board: BoardJpaEntity
    private lateinit var otherBoard: BoardJpaEntity
    private lateinit var author: MemberJpaEntity
    private lateinit var viewer: MemberJpaEntity
    private lateinit var blockedCommenter: MemberJpaEntity
    private lateinit var pinned: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        otherBoard = createAndSaveBoard(title = "다른 게시판")
        board = createAndSaveBoard(title = "공지 게시판")
        val role = roleJpaRepository.save(RoleJpaEntity(name = "마이꾸 공식", description = "공식 계정"))
        author = createAndSaveMember(memberId = "official", email = "o@example.com", socialId = "o", role = role)
        viewer = createAndSaveMember(memberId = "viewer", email = "v@example.com", socialId = "v")
        blockedCommenter = createAndSaveMember(memberId = "blocked", email = "b@example.com", socialId = "b")
        feedJpaRepository.save(FeedJpaEntity(title = "일반 글", content = "본문", board = board, member = viewer))
        pinned = saveRichFeed()
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = blockedCommenter))
    }

    @Test
    @DisplayName("고정 글이 없으면 200에 feeds가 빈 배열이고 data에는 feeds만 있다")
    fun `고정 글이 없으면 빈 배열`() {
        pinFeed(otherBoard, feedJpaRepository.save(FeedJpaEntity(title = "다른", content = "본문", board = otherBoard)))

        requestPinned(board.id!!)
            .statusCode(200)
            .body("message", equalTo("고정 피드 목록을 성공적으로 조회했습니다."))
            .body("data.keySet()", contains("feeds"))
            .body("data.feeds", empty<Any>())
    }

    @Test
    @DisplayName("비로그인 - 고정 글 1개는 같은 게시판 글 목록의 같은 글 항목과 키 순서·값까지 같다")
    fun `비로그인 고정 글 항목은 목록 항목과 같다`() {
        pinFeed(board, pinned)

        val pinnedItems = pinnedItems(requestPinned(board.id!!))
        val listed = listItem(requestFeeds(board.id!!), pinned.id!!)

        assertThat(pinnedItems).hasSize(1)
        assertThat(pinnedItems.single()).isEqualTo(listed)
        assertThat(pinnedItems.single().keys).containsExactlyElementsOf(listed.keys)
    }

    @Test
    @DisplayName("로그인 - 좋아요 여부, 차단한 회원을 뺀 댓글 수·첫 댓글 미리보기까지 목록 항목과 같다")
    fun `로그인 고정 글 항목은 목록 항목과 같다`() {
        pinFeed(board, pinned)
        val auth = createAuthHeaders(viewer.id)

        val item = pinnedItems(requestPinned(board.id!!, auth)).single()

        assertThat(item).isEqualTo(listItem(requestFeeds(board.id!!, auth), pinned.id!!))
        assertThat(item["isLiked"]).isEqualTo(true)
        assertThat(item["commentCount"]).isEqualTo(1)
        assertThat((item["comment"] as Map<*, *>)["content"]).isEqualTo("보이는 댓글")
    }

    @Test
    @DisplayName("차단 필터를 적용하지 않는다 - 작성자를 차단한 회원의 글 목록에서는 빠져도 고정 글로는 받는다")
    fun `작성자를 차단해도 고정 글은 받는다`() {
        pinFeed(board, pinned)
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = author))
        val auth = createAuthHeaders(viewer.id)

        requestFeeds(board.id!!, auth).statusCode(200).body("data.feeds.id", contains(otherFeedIdOf(board)))
        requestPinned(board.id!!, auth).statusCode(200).body("data.feeds.id", contains(pinned.id!!.toInt()))
    }

    @Test
    @DisplayName("차단 필터를 적용하지 않는다 - 작성자가 나를 차단했거나 제목·본문에 내 차단 키워드가 있어도 고정 글로는 받는다")
    fun `작성자가 나를 차단했거나 차단 키워드가 있어도 고정 글은 받는다`() {
        pinFeed(board, pinned)
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = author, blocked = viewer))
        val auth = createAuthHeaders(viewer.id)
        requestPinned(board.id!!, auth).statusCode(200).body("data.feeds.id", contains(pinned.id!!.toInt()))

        memberBlockJpaRepository.deleteAll()
        registerBlockedKeyword("공지")

        requestFeeds(board.id!!, auth).statusCode(200).body("data.feeds.id", contains(otherFeedIdOf(board)))
        requestPinned(board.id!!, auth).statusCode(200).body("data.feeds.id", contains(pinned.id!!.toInt()))
    }

    @Test
    @DisplayName("없는 게시판은 글 목록과 같은 404 BO001이다")
    fun `없는 게시판은 404 BO001`() {
        requestPinned(999999L).statusCode(404).body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
        requestFeeds(999999L).statusCode(404).body("code", equalTo(BoardErrorCode.BOARD_NOT_FOUND.code))
    }

    @Test
    @DisplayName("고정 글 ID가 다른 게시판의 글을 가리키면(어긋난 데이터) 고정 글이 없는 것으로 본다")
    fun `다른 게시판 글을 가리키는 고정은 없는 것으로 본다`() {
        val elsewhere = feedJpaRepository.save(FeedJpaEntity(title = "남의 글", content = "본문", board = otherBoard))
        pinFeed(board, elsewhere)

        requestPinned(board.id!!).statusCode(200).body("data.feeds", empty<Any>())
    }

    private fun saveRichFeed(): FeedJpaEntity {
        val feed = feedJpaRepository.save(FeedJpaEntity(title = "공지", content = "본문", board = board, member = author))
        createAndSaveFeedImages(feed, "pin-1.jpg", "pin-2.jpg")
        saveContestTag("콘테스트태그")
        listOf("공지", "콘테스트태그").forEach { feedTagJpaRepository.save(FeedTagJpaEntity(feed = feed, title = it)) }
        likeFeedJpaRepository.save(LikeFeedJpaEntity(member = viewer, feed = feed))
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "가린 댓글", feed = feed, member = blockedCommenter))
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "보이는 댓글", feed = feed, member = viewer))
        jdbcTemplate.update("UPDATE feed SET created_at = ? WHERE id = ?", CREATED_AT, feed.id)
        return feed
    }

    private fun saveContestTag(title: String) {
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "콘테스트",
                startedAt = CREATED_AT.minusDays(1),
                expiredAt = CREATED_AT.plusDays(7),
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
        contestTagJpaRepository.save(ContestTagJpaEntity(title = title, contest = contest))
    }

    private fun registerBlockedKeyword(keyword: String) {
        RestAssured.given().headers(createAuthHeaders(viewer.id)).contentType(ContentType.JSON)
            .body(mapOf("keyword" to keyword))
            .`when`().post("/api/v1/blocks/keywords")
            .then().statusCode(201)
    }

    private fun pinFeed(target: BoardJpaEntity, feed: FeedJpaEntity) {
        jdbcTemplate.update("UPDATE board SET pinned_feed_id = ? WHERE id = ?", feed.id, target.id)
    }

    private fun otherFeedIdOf(target: BoardJpaEntity): Int = jdbcTemplate.queryForObject(
        "SELECT id FROM feed WHERE board_id = ? AND id <> ?",
        Int::class.java,
        target.id,
        pinned.id
    )!!

    private fun requestPinned(boardId: Long, headers: Map<String, String> = emptyMap()): ValidatableResponse =
        RestAssured.given().headers(headers).`when`().get("/api/v1/boards/$boardId/feeds/pinned").then()

    private fun requestFeeds(boardId: Long, headers: Map<String, String> = emptyMap()): ValidatableResponse =
        RestAssured.given().headers(headers).`when`().get("/api/v1/boards/$boardId/feeds").then()

    private fun pinnedItems(response: ValidatableResponse): List<Map<String, Any?>> =
        response.statusCode(200).extract().jsonPath().getList("data.feeds")

    private fun listItem(response: ValidatableResponse, feedId: Long): Map<String, Any?> =
        response.statusCode(200).extract().jsonPath().getList<Map<String, Any?>>("data.feeds")
            .single { (it["id"] as Int).toLong() == feedId }

    private companion object {
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 12, 1, 9, 0)
    }
}
