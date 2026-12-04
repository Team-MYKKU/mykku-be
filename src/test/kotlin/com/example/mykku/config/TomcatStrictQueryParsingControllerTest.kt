package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.util.Jackson2Mappers
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.net.Socket
import java.nio.charset.StandardCharsets

// Tomcat 11 규약 변화, bito 승인 U4-5: 깨진 쿼리는 파라미터를 읽는 앱 GET 엔드포인트에서 500 C402가 된다(Boot 3.5는 200·400)
@DisplayName("Tomcat 11 엄격한 쿼리 파싱 현재 동작 통합 테스트 (Tomcat 11 규약 변화, bito 승인 U4-5)")
class TomcatStrictQueryParsingControllerTest : BaseControllerTest() {

    @ParameterizedTest
    @ValueSource(strings = ["keyword=%FF", "keyword=100%", "keyword=%G1", "keyword=abc&=x", "keyword=abc&x=%ED%95"])
    fun `Tomcat 11 규약 변화 bito 승인 U4-5 - 필수 RequestParam 엔드포인트에 깨진 쿼리가 오면 500 C402다`(query: String) {
        val response = rawGet("$SEARCH_PATH?$query")

        assertThat(response.status).isEqualTo(500)
        assertThat(response.code()).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code)
    }

    @ParameterizedTest
    @ValueSource(strings = ["page=%FF", "page=1%", "page=%G1", "size=10&=x"])
    fun `Tomcat 11 규약 변화 bito 승인 U4-5 - 선택 RequestParam 엔드포인트에 깨진 쿼리가 오면 500 C402다`(query: String) {
        val response = rawGet("$COMMENTS_PATH?$query")

        assertThat(response.status).isEqualTo(500)
        assertThat(response.code()).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code)
    }

    @ParameterizedTest
    @ValueSource(strings = ["=x", "page=%FF"])
    fun `Tomcat 11 규약 변화 bito 승인 U4-5 - 회원 인자보다 RequestParam을 먼저 읽는 인증 엔드포인트는 토큰 없는 깨진 쿼리에 401 대신 500 C402다`(
        query: String
    ) {
        val response = rawGet("$CONTESTS_PATH?$query")

        assertThat(response.status).isEqualTo(500)
        assertThat(response.code()).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code)
    }

    @ParameterizedTest
    @ValueSource(strings = ["x=%FF", "x=100%", "=x"])
    fun `Tomcat 11 규약 변화 bito 승인 U4-5 - 파라미터를 읽지 않는 엔드포인트는 깨진 쿼리에도 쿼리 없는 요청과 같은 200이다`(
        query: String
    ) {
        val expected = rawGet(NO_PARAMETER_PATH)

        val response = rawGet("$NO_PARAMETER_PATH?$query")

        assertThat(response.status).isEqualTo(200)
        assertThat(response.body).isEqualTo(expected.body)
    }

    private fun rawGet(target: String): RawResponse {
        Socket("localhost", port).use { socket ->
            socket.getOutputStream().write(requestOf(target).toByteArray(StandardCharsets.ISO_8859_1))
            return RawResponse.parse(String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8))
        }
    }

    private fun requestOf(target: String): String = "GET $target HTTP/1.0\r\nHost: localhost\r\n\r\n"

    private class RawResponse(val status: Int, val body: String) {

        fun code(): String = MAPPER.readTree(body).path("code").asString()

        companion object {
            fun parse(text: String): RawResponse = RawResponse(
                text.substringBefore("\r\n").split(" ")[1].toInt(),
                text.substringAfter("\r\n\r\n")
            )
        }
    }

    private companion object {
        const val SEARCH_PATH = "/api/v1/search/feeds"
        const val COMMENTS_PATH = "/api/v1/daily-messages/1/comments"
        const val CONTESTS_PATH = "/api/v1/contests"
        const val NO_PARAMETER_PATH = "/api/error-codes/domains"
        val MAPPER = Jackson2Mappers.PLAIN
    }
}
