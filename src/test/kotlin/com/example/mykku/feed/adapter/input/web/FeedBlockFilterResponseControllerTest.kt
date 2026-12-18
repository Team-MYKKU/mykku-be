package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedCommentRequest
import com.example.mykku.feed.adapter.input.web.dto.UpdateFeedCommentRequest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDateTime

@DisplayName("차단 관계가 있는 조회자의 피드 응답 본문 현재 동작 실서버 테스트 (ARCH-03 사전)")
class FeedBlockFilterResponseControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var likeFeedJpaRepository: LikeFeedJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var viewer: MemberJpaEntity
    private lateinit var iBlocked: MemberJpaEntity
    private lateinit var blocksMe: MemberJpaEntity
    private lateinit var normal: MemberJpaEntity
    private lateinit var board: BoardJpaEntity
    private lateinit var fixture: Fixture

    @BeforeEach
    fun setUp() {
        viewer = saveMember("viewer", "조회자")
        iBlocked = saveMember("iblocked", "내가차단")
        blocksMe = saveMember("blocksme", "나를차단")
        normal = saveMember("normal", "일반회원")
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = iBlocked))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocksMe, blocked = viewer))
        board = createAndSaveBoard(title = "차단 게시판")
        fixture = saveFixture()
    }

    @Test
    @DisplayName("현재 동작 - 내 피드 목록의 첫 댓글 미리보기와 commentCount는 양방향 차단 회원의 댓글·답글을 건너뛰고 센다")
    fun `getMyFeeds - 현재 동작 - 차단 관계가 있는 조회자의 내 피드 목록 본문 바이트`() {
        val response = request().get("/api/v1/members/me/feeds")

        assertBody(
            response,
            """{"message":"내 피드 목록을 성공적으로 조회했습니다.","data":{"feeds":[""" +
                """{"id":2,"author":$VIEWER,"board":"차단 게시판","createdAt":"<time>","title":"내 둘째 피드",""" +
                """"content":"평범한 본문","images":[],"tags":[],"likeCount":0,"isLiked":false,"commentCount":0,""" +
                """"comment":{"profileImage":null,"content":""}},""" +
                """{"id":1,"author":$VIEWER,"board":"차단 게시판","createdAt":"<time>","title":"내 첫 피드",""" +
                """"content":"검색어가 든 본문","images":[],"tags":[],"likeCount":2,"isLiked":false,"commentCount":3,""" +
                """"comment":{"profileImage":"https://cdn.example.com/normal.png","content":"일반 댓글"}}],""" +
                """"currentPage":0,"totalPages":1,"totalElements":2,"size":20,"hasNext":false,"hasPrevious":false}}"""
        )
    }

    @Test
    @DisplayName("현재 동작 - 피드 상세의 commentCount는 양방향 차단 회원의 댓글·답글과 그 댓글의 답글을 빼고 센다")
    fun `getFeedDetail - 현재 동작 - 차단 관계가 있는 조회자의 피드 상세 본문 바이트`() {
        val response = request().get("/api/v1/feeds/{feedId}", fixture.feed.id)

        assertBody(
            response,
            """{"message":"피드 상세 정보를 성공적으로 조회했습니다.","data":{"id":1,"author":$VIEWER,""" +
                """"boardId":1,"boardTitle":"차단 게시판","createdAt":"<time>","updatedAt":"<time>",""" +
                """"title":"내 첫 피드","content":"검색어가 든 본문","images":[],"tags":[],"likeCount":2,""" +
                """"isLiked":false,"commentCount":3}}"""
        )
    }

    @Test
    @DisplayName("현재 동작 - 댓글 수정 응답의 replies와 replyCount는 양방향 차단 회원의 답글을 뺀다")
    fun `updateComment - 현재 동작 - 차단 관계가 있는 작성자의 댓글 수정 응답 본문 바이트`() {
        val response = request()
            .contentType(ContentType.JSON)
            .body(UpdateFeedCommentRequest(content = "수정한 내 댓글"))
            .put("/api/v1/feeds/comments/{commentId}", fixture.myComment.id)

        assertBody(
            response,
            """{"message":"댓글이 성공적으로 수정되었습니다.","data":{"id":5,"content":"수정한 내 댓글",""" +
                """"author":$VIEWER,"likeCount":0,"isLiked":false,"replies":[{"id":8,"content":"내 댓글의 답글 2",""" +
                """"author":$NORMAL,"likeCount":0,"isLiked":false,"createdAt":"<time>","updatedAt":"<time>"}],""" +
                """"replyCount":1,"createdAt":"<time>","updatedAt":"<time>"}}"""
        )
    }

    @Test
    @DisplayName("현재 동작 - 차단 관계가 있는 회원의 댓글 작성 응답은 replies가 비어 있다")
    fun `createComment - 현재 동작 - 차단 관계가 있는 작성자의 댓글 작성 응답 본문 바이트`() {
        val response = request()
            .contentType(ContentType.JSON)
            .body(CreateFeedCommentRequest(content = "새 댓글"))
            .post("/api/v1/feeds/{feedId}/comments", fixture.feed.id)

        assertBody(
            response,
            """{"message":"댓글이 성공적으로 등록되었습니다.","data":{"id":10,"content":"새 댓글",""" +
                """"author":$VIEWER,"likeCount":0,"isLiked":false,"replies":[],"replyCount":0,""" +
                """"createdAt":"<time>","updatedAt":"<time>"}}"""
        )
    }

    @Test
    @DisplayName("현재 동작 - 게시판 안 피드 검색은 양방향 차단 회원의 피드를 빼고 찾는다")
    fun `searchBoardFeeds - 현재 동작 - 차단 관계가 있는 조회자의 게시판 안 검색 본문 바이트`() {
        val response = request()
            .queryParam("keyword", "검색어")
            .get("/api/v1/search/feeds/boards/{boardId}", board.id)

        assertBody(
            response,
            """{"message":"게시판 피드 검색 결과를 성공적으로 조회했습니다.","data":{"feeds":[""" +
                """{"id":5,"boardId":1,"boardTitle":"차단 게시판","title":"남의 피드 2",""" +
                """"content":"검색어가 든 남의 본문","thumbnailUrl":null,"createdAt":"<time>"},""" +
                """{"id":1,"boardId":1,"boardTitle":"차단 게시판","title":"내 첫 피드",""" +
                """"content":"검색어가 든 본문","thumbnailUrl":null,"createdAt":"<time>"}],""" +
                """"currentPage":0,"totalPages":1,"totalElements":2,"size":20,"hasNext":false,"hasPrevious":false}}"""
        )
    }

    private fun saveFixture(): Fixture {
        val feed = saveFeed(viewer, "내 첫 피드", "검색어가 든 본문", BASE)
        val otherFeed = saveFeed(viewer, "내 둘째 피드", "평범한 본문", BASE.plusDays(1))
        listOf(iBlocked, blocksMe, normal).forEachIndexed { index, author ->
            saveFeed(author, "남의 피드 $index", "검색어가 든 남의 본문", BASE.plusHours(index + 1L))
        }
        val normalComment = saveComments(feed)
        saveComment(otherFeed, iBlocked, "둘째 피드의 차단 댓글", null, 1)
        val myComment = saveComment(feed, viewer, "내 댓글", null, 4)
        listOf(iBlocked, blocksMe, normal).forEachIndexed { index, author ->
            saveComment(feed, author, "내 댓글의 답글 $index", myComment, 5L + index)
        }
        saveComment(feed, iBlocked, "일반 댓글의 차단 답글", normalComment, 8)
        listOf(iBlocked, normal).forEach { likeFeedJpaRepository.save(LikeFeedJpaEntity(member = it, feed = feed)) }
        return Fixture(feed, myComment)
    }

    private fun saveComments(feed: FeedJpaEntity): FeedCommentJpaEntity {
        saveComment(feed, iBlocked, "내가 차단한 회원 댓글", null, 1)
        saveComment(feed, blocksMe, "나를 차단한 회원 댓글", null, 2)
        return saveComment(feed, normal, "일반 댓글", null, 3)
    }

    private fun saveFeed(author: MemberJpaEntity, title: String, content: String, at: LocalDateTime): FeedJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = title, content = content, board = board, member = author)
        )
        jdbcTemplate.update("UPDATE feed SET created_at = ?, updated_at = ? WHERE id = ?", at, at, feed.id)
        return feed
    }

    private fun saveComment(
        feed: FeedJpaEntity,
        author: MemberJpaEntity,
        content: String,
        parent: FeedCommentJpaEntity?,
        hours: Long
    ): FeedCommentJpaEntity {
        val comment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = content, feed = feed, parentComment = parent, member = author)
        )
        val at = BASE.plusDays(2).plusHours(hours)
        jdbcTemplate.update("UPDATE feed_comment SET created_at = ?, updated_at = ? WHERE id = ?", at, at, comment.id)
        return comment
    }

    private fun saveMember(memberId: String, nickname: String): MemberJpaEntity =
        createAndSaveMember(
            memberId = memberId,
            nickname = nickname,
            email = "$memberId@example.com",
            socialId = "$memberId-social",
            profileImage = "https://cdn.example.com/$memberId.png"
        )

    private fun request(): RequestSpecification = RestAssured.given().headers(createAuthHeaders(viewer.id))

    private fun assertBody(response: Response, expected: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8).replace(TIME, "\"$1\":\"<time>\"")).isEqualTo(expected)
    }

    private data class Fixture(val feed: FeedJpaEntity, val myComment: FeedCommentJpaEntity)

    private companion object {
        val BASE: LocalDateTime = LocalDateTime.of(2026, 11, 1, 9, 0)
        val TIME = Regex("\"(createdAt|updatedAt)\":\"[^\"]*\"")
        const val VIEWER = """{"memberId":"viewer","nickname":"조회자",""" +
            """"profileImage":"https://cdn.example.com/viewer.png","role":null}"""
        const val NORMAL = """{"memberId":"normal","nickname":"일반회원",""" +
            """"profileImage":"https://cdn.example.com/normal.png","role":null}"""
    }
}
