package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.KeywordBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.KeywordBlockJpaRepository
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import java.net.Socket
import java.nio.charset.StandardCharsets

@DisplayName("'/'·'\\'·'.'·'..' 키워드의 등록과 경로 변수 해제 현재 동작 실서버 테스트 (BUG-10)")
class KeywordUnblockPathControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var keywordBlockJpaRepository: KeywordBlockJpaRepository

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(strings = ["a/s", "a\\s", ".", ".."])
    @DisplayName("현재 동작 - '/'·'\\'가 든 키워드와 '.'·'..'만으로 된 키워드도 등록은 201이고 입력 그대로 저장된다")
    fun `blockKeyword - 현재 동작 - 경로 구분자와 점만으로 된 키워드도 201로 저장한다`(keyword: String) {
        val viewer = member()

        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .contentType(ContentType.JSON)
            .body(BlockKeywordRequest(keyword = keyword))
            .`when`()
            .post("/api/v1/blocks/keywords")
            .then()
            .statusCode(201)
            .body("data.keyword", equalTo(keyword))
        assertThat(storedKeywords(viewer)).containsExactly(keyword)
    }

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("endpointNotFoundTargets")
    @DisplayName(
        "현재 동작 - '/'를 원문으로 보내 경로가 나뉘거나 점 세그먼트를 지운 경로로 오면 " +
            "키워드 해제 API에 닿지 않아 404 C201이고 키워드가 남는다"
    )
    fun `unblockKeyword - 현재 동작 - 원문 슬래시와 점을 지운 경로는 404 C201이다`(keyword: String, target: String) {
        val viewer = memberWith(keyword)

        val response = rawDelete(viewer, target)

        assertThat(response.status).isEqualTo(404)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(response.body).isEqualTo(errorBody(CommonErrorCode.ENDPOINT_NOT_FOUND))
        assertThat(storedKeywords(viewer)).containsExactly(keyword)
    }

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("rejectedTargets")
    @DisplayName("현재 동작 - '/'를 %2F로, '\\'를 원문이나 %5C로 보내면 앱에 닿기 전에 JSON이 아닌 400이고 키워드가 남는다")
    fun `unblockKeyword - 현재 동작 - 인코딩한 슬래시와 역슬래시는 JSON이 아닌 400이다`(keyword: String, target: String) {
        val viewer = memberWith(keyword)

        val response = rawDelete(viewer, target)

        assertThat(response.status).isEqualTo(400)
        assertThat(response.contentType).isEqualTo(TOMCAT_ERROR_CONTENT_TYPE)
        assertThat(runCatching { Jackson2Mappers.PLAIN.readTree(response.body) }.isFailure).isTrue()
        assertThat(storedKeywords(viewer)).containsExactly(keyword)
    }

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("dotTargets")
    @DisplayName("현재 동작 - '.'·'..'만으로 된 키워드는 점 세그먼트를 지우지 않은 원시 요청이면 원문이나 %2E로 보내도 200으로 해제된다")
    fun `unblockKeyword - 현재 동작 - 점 세그먼트를 그대로 보내면 점 키워드를 해제한다`(keyword: String, target: String) {
        val viewer = memberWith(keyword)

        val response = rawDelete(viewer, target)

        assertThat(response.status).isEqualTo(200)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(response.body).isEqualTo(UNBLOCKED_BODY)
        assertThat(storedKeywords(viewer)).isEmpty()
    }

    @ParameterizedTest(name = "{displayName} [{1}]")
    @MethodSource("collationEquivalentTargets")
    @DisplayName(
        "현재 동작 - '/'·'\\'·'.'·'..' 키워드는 DB 콜레이션(CI 기본 utf8mb4_0900_ai_ci)이 같은 글자로 보는 " +
            "전각 '／'·'＼'·'．'로 바꿔 보내면 200으로 해제되고 키워드가 지워진다"
    )
    fun `unblockKeyword - 현재 동작 - 콜레이션이 같게 보는 전각 표기로 보내면 해제한다`(keyword: String, target: String) {
        val viewer = memberWith(keyword)

        val response = rawDelete(viewer, target)

        assertThat(response.status).isEqualTo(200)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(response.body).isEqualTo(UNBLOCKED_BODY)
        assertThat(storedKeywords(viewer)).isEmpty()
    }

    private fun member(): MemberJpaEntity =
        createAndSaveMember(memberId = "viewer", email = "viewer@example.com", socialId = "viewer-social")

    private fun memberWith(keyword: String): MemberJpaEntity {
        val viewer = member()
        keywordBlockJpaRepository.save(KeywordBlockJpaEntity(member = viewer, keyword = keyword))
        return viewer
    }

    private fun storedKeywords(owner: MemberJpaEntity): List<String> =
        keywordBlockJpaRepository.findKeywordsByMemberId(owner.id)

    private fun rawDelete(viewer: MemberJpaEntity, target: String): RawResponse {
        val request = "DELETE $target HTTP/1.0\r\nHost: localhost\r\n" +
            "Authorization: ${getBearerToken(viewer.id)}\r\n\r\n"
        Socket("localhost", port).use { socket ->
            socket.soTimeout = READ_TIMEOUT_MILLIS
            socket.getOutputStream().write(request.toByteArray(StandardCharsets.ISO_8859_1))
            return RawResponse.parse(String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8))
        }
    }

    private fun errorBody(errorCode: CommonErrorCode): String =
        """{"code":"${errorCode.code}","message":"${errorCode.message}"}"""

    private class RawResponse(val status: Int, val contentType: String?, val body: String) {
        companion object {
            fun parse(text: String): RawResponse {
                val head = text.substringBefore("\r\n\r\n").split("\r\n")
                val contentType = head.firstOrNull { it.startsWith("Content-Type:", ignoreCase = true) }
                return RawResponse(
                    head.first().split(" ")[1].toInt(),
                    contentType?.substringAfter(":")?.trim(),
                    text.substringAfter("\r\n\r\n")
                )
            }
        }
    }

    private companion object {
        const val KEYWORDS = "/api/v1/blocks/keywords"
        const val TOMCAT_ERROR_CONTENT_TYPE = "text/html;charset=utf-8"
        const val UNBLOCKED_BODY = """{"message":"키워드 차단을 해제했습니다.","data":{}}"""
        const val READ_TIMEOUT_MILLIS = 10_000
        const val FULL_WIDTH_SLASH = "%EF%BC%8F"
        const val FULL_WIDTH_BACKSLASH = "%EF%BC%BC"
        const val FULL_WIDTH_DOT = "%EF%BC%8E"

        @JvmStatic
        fun endpointNotFoundTargets(): List<Arguments> = listOf(
            Arguments.of("a/s", "$KEYWORDS/a/s"),
            Arguments.of(".", "$KEYWORDS/"),
            Arguments.of("..", "/api/v1/blocks/")
        )

        @JvmStatic
        fun rejectedTargets(): List<Arguments> = listOf(
            Arguments.of("a/s", "$KEYWORDS/a%2Fs"),
            Arguments.of("a/s", "$KEYWORDS/a%2fs"),
            Arguments.of("a\\s", "$KEYWORDS/a%5Cs"),
            Arguments.of("a\\s", "$KEYWORDS/a%5cs"),
            Arguments.of("a\\s", "$KEYWORDS/a\\s")
        )

        @JvmStatic
        fun collationEquivalentTargets(): List<Arguments> = listOf(
            Arguments.of("a/s", "$KEYWORDS/a${FULL_WIDTH_SLASH}s"),
            Arguments.of("a\\s", "$KEYWORDS/a${FULL_WIDTH_BACKSLASH}s"),
            Arguments.of(".", "$KEYWORDS/$FULL_WIDTH_DOT"),
            Arguments.of("..", "$KEYWORDS/$FULL_WIDTH_DOT$FULL_WIDTH_DOT")
        )

        @JvmStatic
        fun dotTargets(): List<Arguments> = listOf(
            Arguments.of(".", "$KEYWORDS/."),
            Arguments.of("..", "$KEYWORDS/.."),
            Arguments.of(".", "$KEYWORDS/%2E"),
            Arguments.of("..", "$KEYWORDS/%2E%2E")
        )
    }
}
