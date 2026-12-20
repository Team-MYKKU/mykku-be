package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName(
    "알림 요청 본문 검증 - FCM 토큰 등록·알림 설정 변경의 400 C101 본문 message와, C101이 나지 않는 " +
        "isEnabled 누락·null을 바이트까지 고정한다 (READ-14 기준)"
)
class NotificationRequestValidationMessageControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember()
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        delimiter = '|',
        textBlock = """
        {"token":"","deviceId":"device-1"}           | FCM 토큰은 필수입니다
        {"token":"   ","deviceId":"device-1"}        | FCM 토큰은 필수입니다
        {"token":"fcm-token","deviceId":""}          | 디바이스 ID는 필수입니다
        {"token":"fcm-token","deviceId":"   "}       | 디바이스 ID는 필수입니다"""
    )
    fun `FCM 토큰 등록의 빈 값은 필드 검증 message의 C101이다`(body: String, message: String) {
        assertInvalidInputWithMessage(send("POST", FCM_TOKENS, body), message)
        assertThat(jdbcTemplate.queryForObject(COUNT_FCM_TOKENS, Long::class.java)).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = [MISSING_DEVICE_ID, NULL_TOKEN])
    fun `FCM 토큰 등록의 누락·null은 기본 message의 C101이다`(body: String) {
        ErrorResponseBytes.assertExact(send("POST", FCM_TOKENS, body), CommonErrorCode.INVALID_INPUT)
        assertThat(jdbcTemplate.queryForObject(COUNT_FCM_TOKENS, Long::class.java)).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = [NULL_TYPE, MISSING_TYPE, UNKNOWN_TYPE])
    fun `알림 설정 변경의 notificationType null·누락·모르는 값은 기본 message의 C101이다`(body: String) {
        ErrorResponseBytes.assertExact(send("PATCH", NOTIFICATION_SETTINGS, body), CommonErrorCode.INVALID_INPUT)
        assertThat(jdbcTemplate.queryForObject(COUNT_SETTINGS, Long::class.java)).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = [MISSING_IS_ENABLED, NULL_IS_ENABLED])
    fun `알림 설정 변경의 isEnabled 누락·null은 C101이 아니라 false로 받아 200이다`(body: String) {
        val response = send("PATCH", NOTIFICATION_SETTINGS, body)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(disabledFeedLikeBody())
        assertThat(jdbcTemplate.queryForObject(FEED_LIKE_ENABLED, Boolean::class.java, member.id)).isFalse()
    }

    private fun send(method: String, path: String, body: String): Response =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .request(method, path)

    private fun assertInvalidInputWithMessage(response: Response, message: String) {
        val error = CommonErrorCode.INVALID_INPUT
        assertThat(response.statusCode).isEqualTo(error.status.value())
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo("""{"code":"${error.code}","message":"$message"}""")
    }

    private fun disabledFeedLikeBody(): String {
        val id = jdbcTemplate.queryForObject(FEED_LIKE_ID, Long::class.java, member.id)
        return """{"message":"알림 설정이 성공적으로 변경되었습니다.",""" +
            """"data":{"id":$id,"notificationType":"FEED_LIKE","isEnabled":false}}"""
    }

    private companion object {
        const val FCM_TOKENS = "/api/v1/fcm-tokens"
        const val NOTIFICATION_SETTINGS = "/api/v1/notification-settings"
        const val COUNT_FCM_TOKENS = "SELECT COUNT(*) FROM fcm_token"
        const val COUNT_SETTINGS = "SELECT COUNT(*) FROM notification_setting"
        const val FEED_LIKE_WHERE = "FROM notification_setting WHERE member_id = ? AND notification_type = 'FEED_LIKE'"
        const val FEED_LIKE_ID = "SELECT id $FEED_LIKE_WHERE"
        const val FEED_LIKE_ENABLED = "SELECT is_enabled $FEED_LIKE_WHERE"
        const val MISSING_DEVICE_ID = """{"token":"fcm-token"}"""
        const val NULL_TOKEN = """{"token":null,"deviceId":"device-1"}"""
        const val NULL_TYPE = """{"notificationType":null,"isEnabled":true}"""
        const val MISSING_TYPE = """{"isEnabled":true}"""
        const val UNKNOWN_TYPE = """{"notificationType":"UNKNOWN","isEnabled":true}"""
        const val MISSING_IS_ENABLED = """{"notificationType":"FEED_LIKE"}"""
        const val NULL_IS_ENABLED = """{"notificationType":"FEED_LIKE","isEnabled":null}"""
    }
}
