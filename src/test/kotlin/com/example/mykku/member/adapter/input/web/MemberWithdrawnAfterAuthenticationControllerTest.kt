package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.adapter.input.web.MemberArgumentResolver
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.util.AfterAuthentication
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import java.time.LocalDate

@DisplayName(
    "인증 직후 같은 회원의 탈퇴가 먼저 커밋된 요청 - 유스케이스 트랜잭션이 회원을 다시 읽는 곳은 404 MB001·500 C402다 " +
        "(ARCH-02 OSIV 끔, 계획 5.1)"
)
class MemberWithdrawnAfterAuthenticationControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberArgumentResolver: MemberArgumentResolver

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    private val member: MemberJpaEntity by lazy { createMember("withdrawer", "탈퇴회원") }

    private val author: MemberJpaEntity by lazy { createMember("otherauthor", "작성자") }

    @BeforeEach
    fun warmUpPool() {
        fillConnectionPool(POOL_CONNECTIONS)
    }

    @Test
    fun `피드 좋아요 등록은 좋아요 저장이 회원을 다시 읽어 404 MB001이다`() {
        val feed = saveFeed()

        assertWithdrawnResponse(MemberErrorCode.MEMBER_NOT_FOUND) { given().post("/api/v1/likes/feeds/{id}", feed.id) }
    }

    @Test
    fun `게시판 즐겨찾기 등록은 404 MB001이다`() {
        val board = createAndSaveBoard()

        assertWithdrawnResponse(MemberErrorCode.MEMBER_NOT_FOUND) {
            given().post("/api/v1/likes/boards/{id}", board.id)
        }
    }

    @Test
    fun `피드 댓글 좋아요 등록은 404 MB001이다`() {
        val comment = feedCommentJpaRepository.save(
            FeedCommentJpaEntity(content = "댓글", feed = saveFeed(), member = author)
        )

        assertWithdrawnResponse(MemberErrorCode.MEMBER_NOT_FOUND) {
            given().post("/api/v1/likes/feed-comments/{id}", comment.id)
        }
    }

    @Test
    fun `하루 덕담 댓글 좋아요 등록은 404 MB001이다`() {
        val comment = saveDailyMessageComment()

        assertWithdrawnResponse(MemberErrorCode.MEMBER_NOT_FOUND) {
            given().post("/api/v1/likes/daily-message-comments/{id}", comment.id)
        }
    }

    @Test
    fun `내 이벤트 목록은 첫 회원 조회가 실패해 404 MB001이다`() {
        assertWithdrawnResponse(MemberErrorCode.MEMBER_NOT_FOUND) { given().get("/api/v1/members/me/events") }
    }

    @Test
    fun `하루 덕담 댓글 작성은 프로필 확인이 회원을 다시 읽어 404 MB001이다`() {
        val dailyMessage = saveDailyMessage()

        assertWithdrawnResponse(MemberErrorCode.MEMBER_NOT_FOUND) {
            jsonBody("""{"content":"덕담 댓글"}""").post("/api/v1/daily-messages/{id}/comments", dailyMessage.id)
        }
    }

    @Test
    fun `피드 작성은 피드 저장이 회원을 찾지 못해 500 C402다`() {
        val board = createAndSaveBoard()

        assertWithdrawnResponse(CommonErrorCode.INTERNAL_SERVER_ERROR) {
            given().contentType(ContentType.MULTIPART).multiPart(feedRequestPart(board.id!!)).post("/api/v1/feeds")
        }
    }

    @Test
    fun `회원 차단 등록은 500 C402다`() {
        val target = author

        assertWithdrawnResponse(CommonErrorCode.INTERNAL_SERVER_ERROR) {
            jsonBody("""{"memberId":"${target.memberId}"}""").post("/api/v1/blocks/members")
        }
    }

    @Test
    fun `키워드 차단 등록은 500 C402다`() {
        assertWithdrawnResponse(CommonErrorCode.INTERNAL_SERVER_ERROR) {
            jsonBody("""{"keyword":"스포일러"}""").post("/api/v1/blocks/keywords")
        }
    }

    @Test
    fun `FCM 토큰 등록은 500 C402다`() {
        assertWithdrawnResponse(CommonErrorCode.INTERNAL_SERVER_ERROR) {
            jsonBody("""{"token":"withdraw-race-token","deviceId":"withdraw-race-device"}""").post("/api/v1/fcm-tokens")
        }
    }

    @Test
    fun `알림 설정 조회는 기본 설정을 만들다 500 C402다`() {
        assertWithdrawnResponse(CommonErrorCode.INTERNAL_SERVER_ERROR) { given().get("/api/v1/notification-settings") }
    }

    @Test
    fun `알림 설정 변경은 500 C402다`() {
        assertWithdrawnResponse(CommonErrorCode.INTERNAL_SERVER_ERROR) {
            jsonBody("""{"notificationType":"FEED_LIKE","isEnabled":false}""").patch("/api/v1/notification-settings")
        }
    }

    @Test
    fun `장르 취향 저장은 500 C402다`() {
        assertWithdrawnResponse(CommonErrorCode.INTERNAL_SERVER_ERROR) {
            jsonBody("""{"genreTypes":["KPOP"]}""").post("/api/v1/preferences/genre")
        }
    }

    @Test
    fun `피드 댓글 작성은 회원을 다시 읽지 않아 지금처럼 저장의 FK 검사로 409 C302다`() {
        val feed = saveFeed()

        assertWithdrawnResponse(CommonErrorCode.DATA_INTEGRITY_VIOLATION) {
            jsonBody("""{"content":"피드 댓글"}""").post("/api/v1/feeds/{id}/comments", feed.id)
        }
    }

    private fun assertWithdrawnResponse(errorCode: DomainErrorCode, request: () -> Response) {
        val response = AfterAuthentication(memberArgumentResolver)
            .once(member.id, { withdrawOnAnotherThread() }, request)

        ErrorResponseBytes.assertExact(response, errorCode)
        assertThat(memberJpaRepository.existsById(member.id)).isFalse()
    }

    private fun withdrawOnAnotherThread() {
        val status = AfterAuthentication.onAnotherThread { given().delete("/api/v1/members/me").statusCode }
        check(status == WITHDRAWN) { "인증 뒤 끼워 넣은 탈퇴가 204가 아닙니다: $status" }
    }

    private fun given(): RequestSpecification = RestAssured.given().headers(createAuthHeaders(member.id))

    private fun jsonBody(json: String): RequestSpecification = given().contentType(ContentType.JSON).body(json)

    private fun feedRequestPart(boardId: Long) =
        MultiPartSpecBuilder("""{"title":"탈퇴 경합","content":"피드 내용","boardId":$boardId}""")
            .controlName("request").mimeType(MediaType.APPLICATION_JSON_VALUE).charset(Charsets.UTF_8).build()

    private fun createMember(memberId: String, nickname: String): MemberJpaEntity =
        createAndSaveMember(memberId, nickname, email = "$memberId@example.com", socialId = memberId)

    private fun saveFeed(): FeedJpaEntity = feedJpaRepository.save(
        FeedJpaEntity(title = "경합 피드", content = "경합 피드 내용", board = createAndSaveBoard(), member = author)
    )

    private fun saveDailyMessage(): DailyMessageJpaEntity = dailyMessageJpaRepository.save(
        DailyMessageJpaEntity(title = "오늘의 덕담", content = "좋은 하루", date = LocalDate.of(2026, 1, 15))
    )

    private fun saveDailyMessageComment(): DailyMessageCommentJpaEntity = dailyMessageCommentJpaRepository.save(
        DailyMessageCommentJpaEntity(content = "덕담 댓글", dailyMessage = saveDailyMessage(), member = author)
    )

    private companion object {
        const val POOL_CONNECTIONS = 4
        const val WITHDRAWN = 204
    }
}
