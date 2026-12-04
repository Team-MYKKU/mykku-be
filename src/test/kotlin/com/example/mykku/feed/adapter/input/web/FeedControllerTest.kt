package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.input.web.dto.CreateFeedRequestDto
import com.example.mykku.feed.adapter.input.web.dto.UpdateFeedRequestDto
import com.example.mykku.feed.adapter.output.persistence.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.like.adapter.output.persistence.LikeFeedCommentJpaRepository
import com.example.mykku.like.adapter.output.persistence.entity.LikeFeedCommentJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("FeedController 통합 테스트")
class FeedControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var likeFeedCommentJpaRepository: LikeFeedCommentJpaRepository

    @Test
    @DisplayName("피드 생성 - 정상 케이스")
    fun `createFeed - 정상적으로 피드를 생성한다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid1",
                socialId = "member1",
                provider = SocialProvider.GOOGLE,
                email = "member1@example.com",
                nickname = "Member1",
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val authHeader = getBearerToken(member.id)
        val request = CreateFeedRequestDto(
            title = "테스트 피드",
            content = "테스트 내용",
            boardId = board.id!!,
            tags = listOf("tag1", "tag2")
        )
        val objectMapper = Jackson2Mappers.PLAIN
        val requestJson = objectMapper.writeValueAsString(request)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.MULTIPART)
            .multiPart("request", requestJson, "application/json")
            .`when`()
            .post("/api/v1/feeds")
            .then()
            .statusCode(200)
            .body("message", equalTo("피드가 성공적으로 작성되었습니다."))
            .body("data", notNullValue())
    }

    @Test
    @DisplayName("피드 생성 - 인증되지 않은 사용자")
    fun `createFeed - 인증되지 않은 사용자는 피드를 생성할 수 없다`() {
        // given
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val request = CreateFeedRequestDto(
            title = "테스트 피드",
            content = "테스트 내용",
            boardId = board.id!!,
            tags = listOf("tag1", "tag2")
        )

        val objectMapper = Jackson2Mappers.PLAIN
        val requestJson = objectMapper.writeValueAsString(request)

        // when & then
        RestAssured.given()
            .contentType(ContentType.MULTIPART)
            .multiPart("request", requestJson, "application/json")
            .`when`()
            .post("/api/v1/feeds")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(feedJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("피드 생성 - 아이디를 설정하지 않은 회원")
    fun `createFeed - memberId가 없는 회원은 피드를 생성할 수 없다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = null,
                socialId = "incomplete-member-id",
                provider = SocialProvider.GOOGLE,
                email = "incomplete-member-id@example.com",
                nickname = "Member1",
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val authHeader = getBearerToken(member.id)
        val request = CreateFeedRequestDto(
            title = "테스트 피드",
            content = "테스트 내용",
            boardId = board.id!!,
            tags = listOf("tag1", "tag2")
        )
        val requestJson = Jackson2Mappers.PLAIN.writeValueAsString(request)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.MULTIPART)
            .multiPart("request", requestJson, "application/json")
            .`when`()
            .post("/api/v1/feeds")
            .then()
            .statusCode(403)
            .body("code", equalTo(MemberErrorCode.PROFILE_NOT_COMPLETED.code))
    }

    @Test
    @DisplayName("피드 생성 - 닉네임을 설정하지 않은 회원")
    fun `createFeed - nickname이 없는 회원은 피드를 생성할 수 없다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "incompletenick",
                socialId = "incomplete-nickname",
                provider = SocialProvider.GOOGLE,
                email = "incomplete-nickname@example.com",
                nickname = null,
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val authHeader = getBearerToken(member.id)
        val request = CreateFeedRequestDto(
            title = "테스트 피드",
            content = "테스트 내용",
            boardId = board.id!!,
            tags = listOf("tag1", "tag2")
        )
        val requestJson = Jackson2Mappers.PLAIN.writeValueAsString(request)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.MULTIPART)
            .multiPart("request", requestJson, "application/json")
            .`when`()
            .post("/api/v1/feeds")
            .then()
            .statusCode(403)
            .body("code", equalTo(MemberErrorCode.PROFILE_NOT_COMPLETED.code))
    }

    @Test
    @DisplayName("피드 댓글 조회 - 정상 케이스")
    fun `getComments - 정상적으로 피드 댓글을 조회한다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid2",
                socialId = "member1",
                provider = SocialProvider.GOOGLE,
                email = "member1@example.com",
                nickname = "Member1",
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(
                title = "테스트 피드",
                content = "테스트 내용",
                member = member,
                board = board
            )
        )
        val authHeader = getBearerToken(member.id)
        val (comment, reply) = saveCommentAndReply(feed, member)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .queryParam("page", 0)
            .queryParam("size", 20)
            .`when`()
            .get("/api/v1/feeds/{feedId}/comments", feed.id)
            .then()
            .statusCode(200)
            .body("message", equalTo("댓글 목록을 성공적으로 조회했습니다."))
            .body("data", notNullValue())
            .body("data.totalElements", equalTo(1))
            .body("data.comments.id", contains(comment.id!!.toInt()))
            .body("data.comments[0].content", equalTo("정상 조회 댓글"))
            .body("data.comments[0].author.memberId", equalTo("testmemberid2"))
            .body("data.comments[0].author.nickname", equalTo("Member1"))
            .body("data.comments[0].replyCount", equalTo(1))
            .body("data.comments[0].replies.id", contains(reply.id!!.toInt()))
            .body("data.comments[0].replies[0].content", equalTo("정상 조회 답글"))
    }

    @Test
    @DisplayName("피드 댓글 조회 - 탈퇴한 회원의 댓글과 답글도 포함된다")
    fun `getComments - 탈퇴한 회원의 댓글과 답글도 포함된다`() {
        val member = saveCommentMember("aliveauthor", null)
        val feed = saveFeed(member)
        val aliveComment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "살아있는 댓글", feed = feed, member = member)
        )
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "탈퇴자 답글", feed = feed, member = null, parentComment = aliveComment)
        )
        val withdrawnComment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "탈퇴자 댓글", feed = feed, member = null)
        )
        val withdrawn = "data.comments.find { it.id == ${withdrawnComment.id} }"
        val alive = "data.comments.find { it.id == ${aliveComment.id} }"

        RestAssured.given()
            .`when`()
            .get("/api/v1/feeds/{feedId}/comments", feed.id)
            .then()
            .statusCode(200)
            .body("data.comments.size()", equalTo(2))
            .body("data.totalElements", equalTo(2))
            .body("$withdrawn.author.memberId", equalTo(null))
            .body("$withdrawn.author.nickname", equalTo("탈퇴한 회원"))
            .body("$withdrawn.author.profileImage", equalTo(null))
            .body("$withdrawn.author.role", equalTo(null))
            .body("$alive.replyCount", equalTo(1))
            .body("$alive.replies[0].author.nickname", equalTo("탈퇴한 회원"))
    }

    @Test
    @DisplayName("피드 댓글 조회 - 작성자 대표 칭호를 반환한다")
    fun `getComments - 작성자 칭호를 반환한다`() {
        val role = roleJpaRepository.save(RoleJpaEntity(name = "피드왕", description = "피드를 많이 쓴 사람"))
        val member = saveCommentMember("roleauthor", role)
        val feed = saveFeed(member)
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "칭호 댓글", feed = feed, member = member))

        RestAssured.given()
            .`when`()
            .get("/api/v1/feeds/{feedId}/comments", feed.id)
            .then()
            .statusCode(200)
            .body("data.comments[0].author.memberId", equalTo("roleauthor"))
            .body("data.comments[0].author.role.name", equalTo("피드왕"))
            .body("data.comments[0].author.role.description", equalTo("피드를 많이 쓴 사람"))
    }

    @Test
    @DisplayName("피드 댓글 조회 - 내가 차단한 회원의 댓글과 답글은 제외된다")
    fun `getComments - 내가 차단한 회원의 댓글과 답글은 제외된다`() {
        val viewer = saveCommentMember("blockviewer", null)
        val blocked = saveCommentMember("blockedauthor", null)
        val feed = saveFeed(viewer)
        val visibleComment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "보이는 댓글", feed = feed, member = viewer)
        )
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(
                content = "차단 답글",
                feed = feed,
                member = blocked,
                parentComment = visibleComment
            )
        )
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "차단 댓글", feed = feed, member = blocked))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = blocked))

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get("/api/v1/feeds/{feedId}/comments", feed.id)
            .then()
            .statusCode(200)
            .body("data.comments.size()", equalTo(1))
            .body("data.comments[0].id", equalTo(visibleComment.id!!.toInt()))
            .body("data.comments[0].replies.size()", equalTo(0))
            .body("data.comments[0].replyCount", equalTo(0))
    }

    @Test
    @DisplayName("피드 댓글 조회 - 나를 차단한 회원의 댓글은 제외된다")
    fun `getComments - 나를 차단한 회원의 댓글은 제외된다`() {
        val viewer = saveCommentMember("blockedviewer", null)
        val blocker = saveCommentMember("blockerauthor", null)
        val feed = saveFeed(viewer)
        val visibleComment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "보이는 댓글", feed = feed, member = viewer)
        )
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "차단자 댓글", feed = feed, member = blocker))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = viewer))

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get("/api/v1/feeds/{feedId}/comments", feed.id)
            .then()
            .statusCode(200)
            .body("data.comments.size()", equalTo(1))
            .body("data.comments[0].id", equalTo(visibleComment.id!!.toInt()))
    }

    @Test
    @DisplayName("피드 댓글 조회 - 차단 필터는 페이지를 자르기 전에 적용된다")
    fun `getComments - 차단 필터는 페이지를 자르기 전에 적용된다`() {
        val viewer = saveCommentMember("pageviewer", null)
        val blocked = saveCommentMember("pageblocked", null)
        val feed = saveFeed(viewer)
        val visible = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "보이는 댓글", feed = feed, member = viewer)
        )
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "차단 댓글 1", feed = feed, member = blocked))
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "차단 댓글 2", feed = feed, member = blocked))
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = blocked))

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .queryParam("size", 1)
            .`when`()
            .get("/api/v1/feeds/{feedId}/comments", feed.id)
            .then()
            .statusCode(200)
            .body("data.comments.size()", equalTo(1))
            .body("data.comments[0].id", equalTo(visible.id!!.toInt()))
            .body("data.totalElements", equalTo(1))
            .body("data.hasNext", equalTo(false))
    }

    @Test
    @DisplayName("피드 댓글 조회 - 나를 차단한 회원의 댓글에 단 내 답글도 함께 숨겨진다")
    fun `getComments - 나를 차단한 회원의 댓글에 단 내 답글도 함께 숨겨진다`() {
        val viewer = saveCommentMember("ownreplyviewer", null)
        val blocker = saveCommentMember("ownreplyblocker", null)
        val feed = saveFeed(viewer)
        val parent = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "차단자 댓글", feed = feed, member = blocker)
        )
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "내 답글", feed = feed, member = viewer, parentComment = parent)
        )
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = viewer))

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get("/api/v1/feeds/{feedId}/comments", feed.id)
            .then()
            .statusCode(200)
            .body("data.comments.size()", equalTo(0))
    }

    @Test
    @DisplayName("피드 상세 조회 - 댓글 수에서 차단 관계 회원의 댓글·답글과 그 댓글의 답글은 빠진다")
    fun `getFeedDetail - 댓글 수에서 차단 관계 회원의 댓글과 그 답글은 빠진다`() {
        val viewer = saveCommentMember("detailviewer", null)
        val blocked = saveCommentMember("detailblocked", null)
        val feed = saveFeed(viewer)
        saveMixedComments(feed, viewer, blocked)
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = blocked))

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .get("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(200)
            .body("data.commentCount", equalTo(3))
    }

    @Test
    @DisplayName("피드 상세 조회 - 비로그인 요청의 댓글 수는 전체 댓글 수다")
    fun `getFeedDetail - 비로그인 요청의 댓글 수는 전체 댓글 수다`() {
        val viewer = saveCommentMember("anonviewer", null)
        val blocked = saveCommentMember("anonblocked", null)
        val feed = saveFeed(viewer)
        saveMixedComments(feed, viewer, blocked)
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = blocked))

        RestAssured.given()
            .`when`()
            .get("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(200)
            .body("data.commentCount", equalTo(6))
    }

    @Test
    @DisplayName("피드 수정 - 응답의 댓글 수에서 차단 관계 회원의 댓글·답글과 그 댓글의 답글은 빠진다")
    fun `updateFeed - 응답의 댓글 수에서 차단 관계 회원의 댓글과 그 답글은 빠진다`() {
        val author = saveCommentMember("upfeedauthor", null)
        val blocker = saveCommentMember("upfeedblocker", null)
        val feed = saveFeed(author)
        saveMixedComments(feed, author, blocker)
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = author))
        val request = UpdateFeedRequestDto(
            title = "edited title",
            content = null,
            boardId = null,
            tags = null,
            deleteImageIds = null
        )

        RestAssured.given()
            .headers(createAuthHeaders(author.id))
            .contentType(ContentType.MULTIPART)
            .multiPart("request", Jackson2Mappers.PLAIN.writeValueAsString(request), "application/json")
            .`when`()
            .patch("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(200)
            .body("data.title", equalTo("edited title"))
            .body("data.commentCount", equalTo(3))
    }

    private fun saveMixedComments(feed: FeedJpaEntity, member: MemberJpaEntity, blocked: MemberJpaEntity) {
        val blockedTop = saveComment(feed, blocked, null)
        saveComment(feed, member, blockedTop)
        val memberTop = saveComment(feed, member, null)
        saveComment(feed, blocked, memberTop)
        val withdrawnTop = saveComment(feed, null, null)
        saveComment(feed, member, withdrawnTop)
    }

    private fun saveComment(
        feed: FeedJpaEntity,
        member: MemberJpaEntity?,
        parent: FeedCommentJpaEntity?
    ): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = feed, member = member, parentComment = parent)
        )

    private fun saveCommentAndReply(feed: FeedJpaEntity, member: MemberJpaEntity): List<FeedCommentJpaEntity> {
        val comment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "정상 조회 댓글", feed = feed, member = member)
        )
        val reply = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "정상 조회 답글", feed = feed, member = member, parentComment = comment)
        )
        return listOf(comment, reply)
    }

    private fun likeComment(member: MemberJpaEntity, comment: FeedCommentJpaEntity) {
        likeFeedCommentJpaRepository.save(LikeFeedCommentJpaEntity(member = member, feedComment = comment))
    }

    private fun saveCommentMember(memberId: String, role: RoleJpaEntity?): MemberJpaEntity =
        memberJpaRepository.save(
            MemberJpaEntity(
                memberId = memberId,
                socialId = memberId,
                provider = SocialProvider.GOOGLE,
                email = "$memberId@example.com",
                nickname = "댓글회원",
                role = role,
                profileImage = ""
            )
        )

    private fun saveFeed(member: MemberJpaEntity): FeedJpaEntity {
        val board = boardJpaRepository.save(BoardJpaEntity(title = "테스트 게시판", logo = "test_logo.png"))
        return feedJpaRepository.save(
            FeedJpaEntity(title = "테스트 피드", content = "테스트 내용", member = member, board = board)
        )
    }

    @Test
    @DisplayName("피드 상세 조회 - 정상 케이스")
    fun `getFeedDetail - 정상적으로 피드 상세 정보를 조회한다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid4",
                socialId = "member1",
                provider = SocialProvider.GOOGLE,
                email = "member1@example.com",
                nickname = "Member1",
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(
                title = "상세 피드",
                content = "상세 피드 내용",
                member = member,
                board = board
            )
        )
        val authHeader = getBearerToken(member.id)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .get("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(200)
            .body("message", equalTo("피드 상세 정보를 성공적으로 조회했습니다."))
            .body("data.id", equalTo(feed.id?.toInt()))
            .body("data.title", equalTo("상세 피드"))
            .body("data.content", equalTo("상세 피드 내용"))
            .body("data.boardTitle", equalTo("테스트 게시판"))
    }

    @Test
    @DisplayName("피드 상세 조회 - 인증 없이도 조회 가능")
    fun `getFeedDetail - 인증 없이도 피드 상세 정보를 조회할 수 있다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid5",
                socialId = "member1",
                provider = SocialProvider.GOOGLE,
                email = "member1@example.com",
                nickname = "Member1",
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(
                title = "공개 피드",
                content = "공개 피드 내용",
                member = member,
                board = board
            )
        )

        // when & then
        RestAssured.given()
            .`when`()
            .get("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(200)
            .body("message", equalTo("피드 상세 정보를 성공적으로 조회했습니다."))
            .body("data.id", equalTo(feed.id?.toInt()))
            .body("data.title", equalTo("공개 피드"))
            .body("data.isLiked", equalTo(false))
    }

    @Test
    @DisplayName("피드 삭제 - 정상 케이스")
    fun `deleteFeed - 작성자가 정상적으로 피드를 삭제한다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid6",
                socialId = "member1",
                provider = SocialProvider.GOOGLE,
                email = "member1@example.com",
                nickname = "Member1",
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(
                title = "삭제할 피드",
                content = "삭제할 피드 내용",
                member = member,
                board = board
            )
        )
        val authHeader = getBearerToken(member.id)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .delete("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(200)
            .body("message", equalTo("피드가 성공적으로 삭제되었습니다."))

        assertThat(feedJpaRepository.existsById(feed.id!!)).isFalse()
    }

    @Test
    @DisplayName("피드 삭제 - 지운 피드의 이미지 URL만 지운다")
    fun `deleteFeed - 지운 피드의 이미지만 지운다`() {
        val member = createAndSaveMember()
        val feed = saveFeed(member)
        val deletedImages = createAndSaveFeedImages(feed, "a.jpg", "b.jpg")
        createAndSaveFeedImages(saveFeed(member), "kept.jpg")

        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .`when`()
            .delete("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(200)

        assertThat(awaitDeletedImageUrls()).containsExactlyInAnyOrderElementsOf(deletedImages)
    }

    @Test
    @DisplayName("피드 삭제 - 답글이 달린 피드도 작성자가 지울 수 있고, 댓글·답글과 그 좋아요가 함께 지워진다")
    fun `deleteFeed - 답글이 있어도 200`() {
        val author = createAndSaveMember()
        val feed = saveFeed(author)
        saveCommentAndReply(feed, author).forEach { likeComment(author, it) }

        RestAssured.given()
            .header("Authorization", getBearerToken(author.id))
            .`when`()
            .delete("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(200)

        assertThat(feedCommentJpaRepository.count()).isZero()
        assertThat(likeFeedCommentJpaRepository.count()).isZero()
        assertThat(feedJpaRepository.existsById(feed.id!!)).isFalse()
    }

    @Test
    @DisplayName("피드 삭제 - 인증되지 않은 사용자")
    fun `deleteFeed - 인증되지 않은 사용자는 피드를 삭제할 수 없다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid7",
                socialId = "member1",
                provider = SocialProvider.GOOGLE,
                email = "member1@example.com",
                nickname = "Member1",
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(
                title = "삭제할 피드",
                content = "삭제할 피드 내용",
                member = member,
                board = board
            )
        )

        // when & then
        RestAssured.given()
            .`when`()
            .delete("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(feedJpaRepository.existsById(feed.id!!)).isTrue()
    }

    @Test
    @DisplayName("피드 삭제 - 다른 사용자의 피드 삭제 시도")
    fun `deleteFeed - 다른 사용자의 피드는 삭제할 수 없다`() {
        // given
        val owner = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid8",
                socialId = "owner-social",
                provider = SocialProvider.GOOGLE,
                email = "owner@example.com",
                nickname = "Owner",
                role = null,
                profileImage = ""
            )
        )
        val otherMember = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid9",
                socialId = "other-social",
                provider = SocialProvider.GOOGLE,
                email = "other@example.com",
                nickname = "Other",
                role = null,
                profileImage = ""
            )
        )
        val board = boardJpaRepository.save(
            BoardJpaEntity(
                title = "테스트 게시판",
                logo = "test_logo.png"
            )
        )
        val feed = feedJpaRepository.save(
            FeedJpaEntity(
                title = "삭제할 피드",
                content = "삭제할 피드 내용",
                member = owner,
                board = board
            )
        )
        val authHeader = getBearerToken(otherMember.id)

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .delete("/api/v1/feeds/{feedId}", feed.id)
            .then()
            .statusCode(403)
            .body("code", equalTo(FeedErrorCode.FEED_FORBIDDEN_ACCESS.code))

        assertThat(feedJpaRepository.existsById(feed.id!!)).isTrue()
    }

    @Test
    @DisplayName("피드 삭제 - 존재하지 않는 피드")
    fun `deleteFeed - 존재하지 않는 피드는 삭제할 수 없다`() {
        // given
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid10",
                socialId = "member1",
                provider = SocialProvider.GOOGLE,
                email = "member1@example.com",
                nickname = "Member1",
                role = null,
                profileImage = ""
            )
        )
        val authHeader = getBearerToken(member.id)
        val nonExistentFeedId = 99999L

        // when & then
        RestAssured.given()
            .header("Authorization", authHeader)
            .`when`()
            .delete("/api/v1/feeds/{feedId}", nonExistentFeedId)
            .then()
            .statusCode(404)
            .body("code", equalTo(FeedErrorCode.FEED_NOT_FOUND.code))
    }
}
