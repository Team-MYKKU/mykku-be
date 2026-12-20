package com.example.mykku.role.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasKey
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * P34 ⑤(MAINT-79) 전에 고정한다. 칭호 응답은 어느 API에서나 키 세 개(id·name·description)뿐인 객체이고,
 * description이 없으면 null 값으로 키가 남는다. 대표 칭호가 없으면 role 자체가 null이다.
 * 회원 프로필 4종(MemberControllerTest)·덕담 댓글 목록(DailyMessageCommentControllerTest)·칭호 API
 * (RoleAutoAwardScenarioControllerTest·AdminRoleApiControllerTest)는 이미 고정돼 있어 여기서는 나머지를 본다.
 */
@DisplayName("칭호 응답 투영 현재 동작 - 피드 상세·수정·목록 3종과 피드·덕담 댓글 작성·수정·목록의 작성자 role (P34 MAINT-79 기준)")
class RoleProjectionCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired private lateinit var feedJpaRepository: FeedJpaRepository
    @Autowired private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository
    @Autowired private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository
    @Autowired private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository
    @Autowired private lateinit var contestJpaRepository: ContestJpaRepository
    @Autowired private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository
    @Autowired private lateinit var contestWinnerJpaRepository: ContestWinnerJpaRepository

    @Test
    @DisplayName("피드 상세·수정 응답의 author.role은 id·name·description 세 키 객체이고, description이 없으면 null로 남는다")
    fun `피드 상세와 수정`() {
        val fixture = saveFixture()

        getFeed(fixture.author, fixture.feed).body("data.author.role", equalTo(roleMap(fixture.describedRole)))
        getFeed(fixture.author, fixture.otherFeed).body("data.author.role", equalTo(roleMap(fixture.bareRole)))
        getFeed(fixture.author, fixture.plainFeed).hasNullRole("data.author")

        patchFeed(fixture.author, fixture.feed).body("data.author.role", equalTo(roleMap(fixture.describedRole)))
    }

    @Test
    @DisplayName("게시판·내 피드·내 수상 피드 목록의 feeds[].author.role은 같은 세 키 객체다")
    fun `피드 목록 3종`() {
        val fixture = saveFixture()
        saveAward(fixture.author, fixture.feed)

        get("/api/v1/boards/{boardId}/feeds", fixture.author, fixture.boardId)
            .body(
                "data.feeds.id",
                containsInAnyOrder(*listOf(fixture.feed, fixture.otherFeed, fixture.plainFeed).ids())
            )
            .body(feedRole(fixture.feed), equalTo(roleMap(fixture.describedRole)))
            .body(feedRole(fixture.otherFeed), equalTo(roleMap(fixture.bareRole)))
            .hasNullRole(feedAuthor(fixture.plainFeed))
        get("/api/v1/members/me/feeds", fixture.author)
            .body("data.feeds.id", equalTo(listOf(fixture.feed.id!!.toInt())))
            .body("data.feeds[0].author.role", equalTo(roleMap(fixture.describedRole)))
        get("/api/v1/contests/my-awards/feeds", fixture.author)
            .body("data.feeds.size()", equalTo(1))
            .body("data.feeds[0].author.role", equalTo(roleMap(fixture.describedRole)))
    }

    @Test
    @DisplayName("피드 댓글 목록·작성·수정 응답의 author.role(답글 포함)은 같은 세 키 객체다")
    fun `피드 댓글`() {
        val fixture = saveFixture()
        val parent = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "부모", feed = fixture.feed, member = fixture.author)
        )
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "답글", feed = fixture.feed, parentComment = parent, member = fixture.replier)
        )

        get("/api/v1/feeds/{feedId}/comments", fixture.author, fixture.feed.id!!)
            .body("data.comments[0].author.role", equalTo(roleMap(fixture.describedRole)))
            .body("data.comments[0].replies[0].author.role", equalTo(roleMap(fixture.bareRole)))
        writeComment("/api/v1/feeds/{id}/comments", fixture.replier, fixture.feed.id!!, parent.id)
            .body("data.author.role", equalTo(roleMap(fixture.bareRole)))
        updateComment("/api/v1/feeds/comments/{id}", fixture.author, parent.id!!)
            .body("data.author.role", equalTo(roleMap(fixture.describedRole)))
            .body("data.replies.author.role", equalTo(List(2) { roleMap(fixture.bareRole) }))
        writeComment("/api/v1/feeds/{id}/comments", fixture.plain, fixture.feed.id!!, null)
            .hasNullRole("data.author")
    }

    @Test
    @DisplayName("덕담 댓글 작성·수정 응답의 author.role(답글 포함)은 같은 세 키 객체다")
    fun `덕담 댓글`() {
        val fixture = saveFixture()
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "칭호 덕담", content = "내용", date = LocalDate.now())
        )
        val parent = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "부모", dailyMessage = dailyMessage, member = fixture.author)
        )

        writeComment("/api/v1/daily-messages/{id}/comments", fixture.replier, dailyMessage.id!!, parent.id)
            .body("data.author.role", equalTo(roleMap(fixture.bareRole)))
        updateComment("/api/v1/daily-messages/comments/{id}", fixture.author, parent.id!!)
            .body("data.author.role", equalTo(roleMap(fixture.describedRole)))
            .body("data.replies[0].author.role", equalTo(roleMap(fixture.bareRole)))
        writeComment("/api/v1/daily-messages/{id}/comments", fixture.plain, dailyMessage.id!!, null)
            .hasNullRole("data.author")
    }

    private fun saveFixture(): Fixture {
        // 칭호 id가 회원 PK와 겹치지 않게 순서를 엇갈린다(작성자 1↔칭호 2, 답글러 2↔칭호 1, 무칭호 3↔칭호 3).
        // 회원 PK로 칭호를 찾는 잘못된 투영이면 기대와 다른 칭호가 나온다.
        val bareRole = roleJpaRepository.save(RoleJpaEntity(name = "설명 없는 칭호", description = null))
        val describedRole = roleJpaRepository.save(RoleJpaEntity(name = "투영 칭호", description = "투영 설명"))
        roleJpaRepository.save(RoleJpaEntity(name = "아무도 안 쓰는 칭호", description = "미끼"))
        val author = createAndSaveMember(
            memberId = "projauthor", nickname = "작성자", email = "pa@example.com", socialId = "pa", role = describedRole
        )
        val replier = createAndSaveMember(
            memberId = "projreply", nickname = "답글러", email = "pr@example.com", socialId = "pr", role = bareRole
        )
        val plain = createAndSaveMember(
            memberId = "projplain", nickname = "무칭호", email = "pp@example.com", socialId = "pp"
        )
        val board = createAndSaveBoard()
        return Fixture(
            describedRole = describedRole,
            bareRole = bareRole,
            author = author,
            replier = replier,
            plain = plain,
            boardId = board.id!!,
            feed = saveFeed(author, board.id!!, "작성자 피드"),
            otherFeed = saveFeed(replier, board.id!!, "답글러 피드"),
            plainFeed = saveFeed(plain, board.id!!, "무칭호 피드")
        )
    }

    private fun saveFeed(member: MemberJpaEntity, boardId: Long, title: String): FeedJpaEntity = feedJpaRepository.save(
        FeedJpaEntity(
            title = title,
            content = "본문",
            member = member,
            board = boardJpaRepository.findById(boardId).orElseThrow()
        )
    )

    private fun saveAward(member: MemberJpaEntity, feed: FeedJpaEntity) {
        val contest = contestJpaRepository.save(
            ContestJpaEntity(
                title = "칭호 콘테스트",
                startedAt = CONTEST_EXPIRED_AT.minusDays(30),
                expiredAt = CONTEST_EXPIRED_AT,
                status = ContestStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/contests/role.jpg"
            )
        )
        val participation = contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        )
        contestWinnerJpaRepository.save(
            ContestWinnerJpaEntity(winnerRank = 1, contest = contest, participation = participation)
        )
    }

    private fun List<FeedJpaEntity>.ids(): Array<Int> = map { it.id!!.toInt() }.toTypedArray()

    private fun feedAuthor(feed: FeedJpaEntity): String = "data.feeds.find { it.id == ${feed.id} }.author"

    private fun feedRole(feed: FeedJpaEntity): String = "${feedAuthor(feed)}.role"

    // nullValue()만으로는 키가 없거나 author 자체가 null이어도 통과한다. 키가 있고 값이 null인지 본다.
    private fun ValidatableResponse.hasNullRole(authorPath: String): ValidatableResponse =
        body(authorPath, hasKey("role")).body("$authorPath.role", nullValue())
    private fun roleMap(role: RoleJpaEntity): Map<String, Any?> =
        mapOf("id" to role.id!!.toInt(), "name" to role.name, "description" to role.description)

    private fun get(path: String, member: MemberJpaEntity, vararg params: Any): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id!!))
            .`when`().get(path, *params)
            .then().statusCode(200)

    private fun getFeed(member: MemberJpaEntity, feed: FeedJpaEntity): ValidatableResponse =
        get("/api/v1/feeds/{feedId}", member, feed.id!!)

    private fun patchFeed(member: MemberJpaEntity, feed: FeedJpaEntity): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id!!))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder("""{"title":"수정 제목"}""")
                    .controlName("request").mimeType("application/json").charset(Charsets.UTF_8).build()
            )
            .`when`().patch("/api/v1/feeds/{feedId}", feed.id!!)
            .then().statusCode(200)

    private fun writeComment(
        path: String,
        member: MemberJpaEntity,
        targetId: Long,
        parentId: Long?
    ): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id!!))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to "새 댓글", "parentCommentId" to parentId))
            .`when`().post(path, targetId)
            .then().statusCode(200)

    private fun updateComment(path: String, member: MemberJpaEntity, commentId: Long): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id!!))
            .contentType(ContentType.JSON)
            .body(mapOf("content" to "수정 댓글"))
            .`when`().put(path, commentId)
            .then().statusCode(200)

    private data class Fixture(
        val describedRole: RoleJpaEntity,
        val bareRole: RoleJpaEntity,
        val author: MemberJpaEntity,
        val replier: MemberJpaEntity,
        val plain: MemberJpaEntity,
        val boardId: Long,
        val feed: FeedJpaEntity,
        val otherFeed: FeedJpaEntity,
        val plainFeed: FeedJpaEntity
    )

    private companion object {
        val CONTEST_EXPIRED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 31, 23, 59)
    }
}
