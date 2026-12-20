package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedCommentJpaEntity
import com.example.mykku.like.adapter.output.persistence.repository.LikeFeedCommentJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("피드 댓글 목록 조회 통합 테스트")
class FeedCommentListControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var likeFeedCommentJpaRepository: LikeFeedCommentJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("피드 댓글 조회 - 최상위 댓글은 id 순서가 아니라 작성 시각 최신순으로 size 2씩 page 0·1·2를 나눈다")
    fun `getComments - 최상위 댓글을 createdAt 최신순으로 size 2씩 page 0·1·2로 나눈다`() {
        val author = saveMember("orderauthor")
        val feed = saveFeed(author)
        val comments = (0..4).map { saveComment(feed, author, "최상위 댓글 $it") }
        saveComment(feed, author, "답글", comments[2])
        spreadCreatedAt(comments, listOf(3L, 1L, 5L, 2L, 4L))
        val totals = PageTotals(totalElements = 5, totalPages = 3)

        assertTopLevelPage(feed, 0, listOf(comments[2], comments[4]), totals, hasNext = true)
            .body("data.comments.createdAt", contains("2026-01-01T14:00:00", "2026-01-01T13:00:00"))
        assertTopLevelPage(feed, 1, listOf(comments[0], comments[3]), totals, hasNext = true)
        assertTopLevelPage(feed, 2, listOf(comments[1]), totals, hasNext = false)
    }

    @Test
    @DisplayName("피드 댓글 조회 - 차단한 회원이 있는 조회자도 남은 최상위 댓글을 작성 시각 최신순으로 size 2씩 나눈다")
    fun `getComments - 차단 관계가 있는 조회자도 남은 최상위 댓글을 createdAt 최신순으로 나눈다`() {
        val viewer = saveMember("orderviewer")
        val blocked = saveMember("orderblocked")
        val feed = saveFeed(viewer)
        val comments = listOf(viewer, blocked, viewer, viewer, viewer).mapIndexed { index, author ->
            saveComment(feed, author, "최상위 댓글 $index")
        }
        saveComment(feed, viewer, "답글", comments[3])
        spreadCreatedAt(comments, listOf(3L, 5L, 1L, 4L, 2L))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = blocked))
        val totals = PageTotals(totalElements = 4, totalPages = 2)

        assertTopLevelPage(feed, 0, listOf(comments[3], comments[0]), totals, hasNext = true, viewer = viewer)
        assertTopLevelPage(feed, 1, listOf(comments[4], comments[2]), totals, hasNext = false, viewer = viewer)
    }

    @Test
    @DisplayName("피드 댓글 조회 - 답글은 id 순서가 아니라 작성 시각 오래된 순이고 작성 시각이 같으면 id 오름차순이다")
    fun `getComments - 답글은 createdAt 오래된 순이고 같은 시각이면 id 오름차순이다`() {
        val author = saveMember("replyorderauthor")
        val feed = saveFeed(author)
        val parent = saveComment(feed, author, "부모 댓글")
        val replies = (0..3).map { saveComment(feed, author, "답글 $it", parent) }
        spreadCreatedAt(replies, listOf(2L, 3L, 1L, 2L))
        val expected = listOf(replies[2], replies[0], replies[3], replies[1])

        requestComments(feed.id!!)
            .statusCode(200)
            .body("data.comments.id", contains(parent.id!!.toInt()))
            .body("data.comments[0].replies.id", contains(*idsOf(expected)))
            .body("data.comments[0].replyCount", equalTo(4))
    }

    @Test
    @DisplayName("피드 댓글 조회 - likeCount는 차단 관계 회원을 포함한 좋아요 행 수이고 isLiked는 조회자 본인 좋아요만 반영한다")
    fun `getComments - likeCount는 차단 관계 회원의 좋아요도 세고 isLiked는 조회자 본인 좋아요만 반영한다`() {
        val scenario = saveLikeScenario()
        val expected = idsOf(listOf(scenario.popular, scenario.plain))

        requestComments(scenario.feed.id!!, viewer = scenario.viewer)
            .statusCode(200)
            .body("data.comments.id", containsInAnyOrder(*expected))
            .hasLikes(commentPath(scenario.popular), count = 4, liked = true)
            .hasLikes(replyPath(scenario.popular, scenario.othersLikedReply), count = 2, liked = false)
            .hasLikes(replyPath(scenario.popular, scenario.viewerLikedReply), count = 1, liked = true)
            .hasLikes(commentPath(scenario.plain), count = 0, liked = false)
    }

    @Test
    @DisplayName("피드 댓글 조회 - 비로그인 조회도 likeCount는 같고 댓글·답글의 isLiked는 모두 false다")
    fun `getComments - 비로그인 조회도 likeCount는 같고 isLiked는 모두 false다`() {
        val scenario = saveLikeScenario()
        val expected = idsOf(listOf(scenario.popular, scenario.plain, scenario.hidden))

        requestComments(scenario.feed.id!!)
            .statusCode(200)
            .body("data.comments.id", containsInAnyOrder(*expected))
            .hasLikes(commentPath(scenario.popular), count = 4, liked = false)
            .hasLikes(replyPath(scenario.popular, scenario.othersLikedReply), count = 2, liked = false)
            .hasLikes(replyPath(scenario.popular, scenario.viewerLikedReply), count = 1, liked = false)
            .hasLikes(commentPath(scenario.plain), count = 0, liked = false)
            .hasLikes(commentPath(scenario.hidden), count = 1, liked = false)
    }

    @Test
    @DisplayName("피드 댓글 조회 - 없는 피드면 유효한 page·size여도 404 FD001")
    fun `getComments - 없는 피드면 404 FD001을 반환한다`() {
        requestComments(MISSING_FEED_ID, page = 0, size = 20)
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))
    }

    @Test
    @DisplayName("피드 댓글 조회 - page가 음수면 400 C103")
    fun `getComments - page가 음수면 400 C103을 반환한다`() {
        val feed = saveFeed(saveMember("pageauthor"))

        requestComments(feed.id!!, page = -1, size = 20)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_NUMBER.code))
    }

    @ParameterizedTest(name = "피드 댓글 조회 - size={0}이면 400 C104")
    @ValueSource(ints = [0, 1001])
    @DisplayName("피드 댓글 조회 - size가 1 미만이거나 1000을 넘으면 400 C104")
    fun `getComments - size가 1 미만이거나 1000을 넘으면 400 C104를 반환한다`(size: Int) {
        val feed = saveFeed(saveMember("sizeauthor"))

        requestComments(feed.id!!, page = 0, size = size)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_SIZE.code))
    }

    @Test
    @DisplayName("피드 댓글 조회 - 없는 피드에 음수 page를 주면 피드 조회보다 페이지 검증이 먼저라 400 C103")
    fun `getComments - 없는 피드에 음수 page를 주면 404가 아니라 400 C103을 반환한다`() {
        requestComments(MISSING_FEED_ID, page = -1, size = 20)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_PAGE_NUMBER.code))
    }

    @Test
    @DisplayName("피드 댓글 조회 - page·size를 보내지 않으면 page 0·size 20으로 조회한다")
    fun `getComments - page와 size를 보내지 않으면 currentPage 0·pageSize 20으로 조회한다`() {
        val author = saveMember("defaultpaging")
        val feed = saveFeed(author)
        val comment = saveComment(feed, author, "최상위 댓글")

        RestAssured.given().`when`().get("/api/v1/feeds/{feedId}/comments", feed.id).then()
            .statusCode(200)
            .body("data.comments.id", contains(comment.id!!.toInt()))
            .body("data.currentPage", equalTo(0))
            .body("data.pageSize", equalTo(20))
    }

    private fun assertTopLevelPage(
        feed: FeedJpaEntity,
        page: Int,
        expected: List<FeedCommentJpaEntity>,
        totals: PageTotals,
        hasNext: Boolean,
        viewer: MemberJpaEntity? = null
    ): ValidatableResponse = requestComments(feed.id!!, page = page, size = 2, viewer = viewer)
        .statusCode(200)
        .body("data.comments.id", contains(*idsOf(expected)))
        .body("data.currentPage", equalTo(page))
        .body("data.pageSize", equalTo(2))
        .body("data.totalElements", equalTo(totals.totalElements))
        .body("data.totalPages", equalTo(totals.totalPages))
        .body("data.hasNext", equalTo(hasNext))

    private fun requestComments(
        feedId: Long,
        page: Int = 0,
        size: Int = 20,
        viewer: MemberJpaEntity? = null
    ): ValidatableResponse {
        val request = RestAssured.given().queryParam("page", page).queryParam("size", size)
        viewer?.let { request.headers(createAuthHeaders(it.id)) }
        return request.`when`().get("/api/v1/feeds/{feedId}/comments", feedId).then()
    }

    private fun saveMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = name)

    private fun saveFeed(author: MemberJpaEntity): FeedJpaEntity = feedJpaRepository.save(
        FeedJpaEntity(title = "댓글 목록 피드", content = "본문", board = createAndSaveBoard(), member = author)
    )

    private fun saveComment(
        feed: FeedJpaEntity,
        author: MemberJpaEntity?,
        content: String,
        parent: FeedCommentJpaEntity? = null
    ): FeedCommentJpaEntity = feedCommentJpaRepository.save(
        FeedCommentJpaEntity(content = content, feed = feed, member = author, parentComment = parent)
    )

    private fun spreadCreatedAt(comments: List<FeedCommentJpaEntity>, hours: List<Long>) {
        comments.zip(hours).forEach { (comment, hour) ->
            assertThat(jdbcTemplate.update(UPDATE_CREATED_AT, BASE_TIME.plusHours(hour), comment.id)).isEqualTo(1)
        }
    }

    private fun idsOf(comments: List<FeedCommentJpaEntity>): Array<Int> =
        comments.map { it.id!!.toInt() }.toTypedArray()

    private fun saveLikeScenario(): LikeScenario {
        val members = saveLikeMembers()
        val scenario = saveLikeComments(members)
        like(scenario.popular, members.viewer, members.liker, members.blocked, members.blocker)
        like(scenario.othersLikedReply, members.blocked, members.blocker)
        like(scenario.viewerLikedReply, members.viewer)
        like(scenario.hidden, members.liker)
        return scenario
    }

    private fun saveLikeMembers(): LikeMembers {
        val members = LikeMembers(
            viewer = saveMember("likeviewer"),
            author = saveMember("likeauthor"),
            liker = saveMember("likeliker"),
            blocked = saveMember("likeblocked"),
            blocker = saveMember("likeblocker")
        )
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = members.viewer, blocked = members.blocked))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = members.blocker, blocked = members.viewer))
        return members
    }

    private fun saveLikeComments(members: LikeMembers): LikeScenario {
        val feed = saveFeed(members.author)
        val popular = saveComment(feed, members.author, "좋아요 많은 댓글")
        return LikeScenario(
            feed = feed,
            viewer = members.viewer,
            popular = popular,
            othersLikedReply = saveComment(feed, members.liker, "다른 회원들이 좋아요한 답글", popular),
            viewerLikedReply = saveComment(feed, members.author, "조회자가 좋아요한 답글", popular),
            plain = savePlainComment(feed, members.author),
            hidden = saveComment(feed, members.blocked, "조회자가 차단한 회원의 댓글")
        )
    }

    private fun savePlainComment(feed: FeedJpaEntity, author: MemberJpaEntity): FeedCommentJpaEntity {
        val comment = FeedCommentJpaEntity(content = "좋아요 없는 댓글", feed = feed, member = author)
        comment.likeCount = UNUSED_LIKE_COUNT_COLUMN
        return feedCommentJpaRepository.save(comment)
    }

    private fun like(comment: FeedCommentJpaEntity, vararg members: MemberJpaEntity) {
        members.forEach { member ->
            likeFeedCommentJpaRepository.save(LikeFeedCommentJpaEntity(member = member, feedComment = comment))
        }
    }

    private fun ValidatableResponse.hasLikes(path: String, count: Int, liked: Boolean): ValidatableResponse =
        body("$path.likeCount", equalTo(count)).body("$path.isLiked", equalTo(liked))

    private fun commentPath(comment: FeedCommentJpaEntity): String = "data.comments.find { it.id == ${comment.id} }"

    private fun replyPath(parent: FeedCommentJpaEntity, reply: FeedCommentJpaEntity): String =
        "${commentPath(parent)}.replies.find { it.id == ${reply.id} }"

    private data class PageTotals(val totalElements: Int, val totalPages: Int)

    private data class LikeMembers(
        val viewer: MemberJpaEntity,
        val author: MemberJpaEntity,
        val liker: MemberJpaEntity,
        val blocked: MemberJpaEntity,
        val blocker: MemberJpaEntity
    )

    private data class LikeScenario(
        val feed: FeedJpaEntity,
        val viewer: MemberJpaEntity,
        val popular: FeedCommentJpaEntity,
        val othersLikedReply: FeedCommentJpaEntity,
        val viewerLikedReply: FeedCommentJpaEntity,
        val plain: FeedCommentJpaEntity,
        val hidden: FeedCommentJpaEntity
    )

    private companion object {
        const val MISSING_FEED_ID = 999_999L
        const val UPDATE_CREATED_AT = "UPDATE feed_comment SET created_at = ? WHERE id = ?"
        const val UNUSED_LIKE_COUNT_COLUMN = 7
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
    }
}
