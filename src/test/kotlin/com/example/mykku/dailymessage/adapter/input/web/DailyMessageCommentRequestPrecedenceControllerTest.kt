package com.example.mykku.dailymessage.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ArgumentGrid
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.RejectedAuthorization
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("하루 덕담 댓글 작성·수정의 토큰·본문 오류 우선순위 현재 동작 통합 테스트 (MAINT-53)")
class DailyMessageCommentRequestPrecedenceControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    private lateinit var author: MemberJpaEntity
    private lateinit var dailyMessage: DailyMessageJpaEntity
    private lateinit var comment: DailyMessageCommentJpaEntity

    @BeforeEach
    fun setUp() {
        author = createAndSaveMember(memberId = "dmcprecedence", email = "dmcprecedence@example.com")
        dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "오늘의 덕담", content = "오늘도 좋은 하루!", date = LocalDate.now())
        )
        comment = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = ORIGINAL, dailyMessage = dailyMessage, member = author)
        )
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1} · {2}]")
    @MethodSource("rejectedTokensAndMalformedBodies")
    @DisplayName("현재 동작 - 토큰이 없거나 무효할 때 본문 해석에 실패하면 401이 아니라 400 C101이고 댓글 행이 그대로다(MAINT-53)")
    fun `현재 동작 - 토큰이 없거나 무효해도 잘못된 본문은 AU201보다 C101이 먼저다`(
        endpoint: Endpoint,
        token: RejectedAuthorization,
        body: MalformedBody
    ) {
        val response = send(endpoint, token.of(jwtTestTokens, author.id), ContentType.JSON, body.json)

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT)
        assertCommentsUnchanged()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(Endpoint::class)
    @DisplayName("현재 동작 - 토큰 없이 Content-Type text/plain으로 보내면 401이 아니라 415 C203이고 댓글 행이 그대로다(MAINT-53)")
    fun `현재 동작 - 토큰 없는 JSON 아닌 본문은 AU201보다 C203이 먼저다`(endpoint: Endpoint) {
        val response = send(endpoint, null, ContentType.TEXT, "content=plain")

        ErrorResponseBytes.assertExact(response, CommonErrorCode.UNSUPPORTED_MEDIA_TYPE)
        assertCommentsUnchanged()
    }

    private fun send(endpoint: Endpoint, authorization: String?, contentType: ContentType, body: String): Response {
        val spec = RestAssured.given().contentType(contentType).body(body)
        authorization?.let { spec.header("Authorization", it) }
        return when (endpoint) {
            Endpoint.CREATE -> spec.`when`().post("/api/v1/daily-messages/{dailyMessageId}/comments", dailyMessage.id)
            Endpoint.UPDATE -> spec.`when`().put("/api/v1/daily-messages/comments/{commentId}", comment.id)
        }
    }

    private fun assertCommentsUnchanged() {
        assertThat(dailyMessageCommentJpaRepository.findAll().map { it.id to it.content })
            .containsExactly(comment.id to ORIGINAL)
    }

    enum class Endpoint { CREATE, UPDATE }

    enum class MalformedBody(val json: String) {
        BROKEN_JSON("{"),
        EMPTY_BODY(""),
        MISSING_CONTENT("{}"),
        NULL_CONTENT("""{"content":null}"""),
        PARENT_ID_NOT_NUMBER("""{"content":"새 댓글","parentCommentId":"abc"}""")
    }

    companion object {
        private const val ORIGINAL = "원래 댓글"

        @JvmStatic
        fun rejectedTokensAndMalformedBodies(): List<Arguments> =
            ArgumentGrid.of(Endpoint.entries, RejectedAuthorization.entries, MalformedBody.entries)
                .filter { isNewCase(it.get()) }

        private fun isNewCase(values: Array<Any?>): Boolean {
            val (endpoint, token, body) = values
            if (token == RejectedAuthorization.NONE && body == MalformedBody.BROKEN_JSON) return false
            return endpoint == Endpoint.CREATE || body != MalformedBody.PARENT_ID_NOT_NUMBER
        }
    }
}
