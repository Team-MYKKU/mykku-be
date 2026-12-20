package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.adapter.output.persistence.entity.NotificationSettingJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.NotificationSettingJpaRepository
import com.example.mykku.notification.domain.vo.NotificationType
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("알림 설정 목록 조회 응답 바이트와 행 현재 동작 - 신규·일부 누락·전부 있는 회원 (READ-27 기준)")
class NotificationSettingListBytesControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var notificationSettingJpaRepository: NotificationSettingJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("설정이 없는 회원은 NotificationType 선언 순서대로 켜진 설정을 만들어 그 순서로 준다")
    fun `신규 회원 - 선언 순서대로 켜진 설정을 만들어 준다`() {
        val member = createAndSaveMember()

        val response = list(member)

        assertBody(response, """[{"id":1,"notificationType":"FEED_LIKE","isEnabled":true},""" +
            """{"id":2,"notificationType":"FEED_COMMENT","isEnabled":true}]""")
        assertThat(storedRows(member)).containsExactly("1:FEED_LIKE:true", "2:FEED_COMMENT:true")
    }

    @Test
    @DisplayName("일부만 있는 회원은 기존 행을 먼저 주고 빠진 타입을 선언 순서대로 켜서 뒤에 붙인다")
    fun `일부 누락 회원 - 기존 행 다음에 빠진 타입을 붙인다`() {
        val member = createAndSaveMember()
        save(member, NotificationType.FEED_COMMENT, isEnabled = false)

        val response = list(member)

        assertBody(response, """[{"id":1,"notificationType":"FEED_COMMENT","isEnabled":false},""" +
            """{"id":2,"notificationType":"FEED_LIKE","isEnabled":true}]""")
        assertThat(storedRows(member)).containsExactly("1:FEED_COMMENT:false", "2:FEED_LIKE:true")
    }

    @Test
    @DisplayName("모든 타입이 있는 회원은 행을 더 만들지 않고 저장된 값을 그대로 준다 - 행 순서는 보장하지 않는다")
    fun `전부 있는 회원 - 행을 더 만들지 않는다`() {
        val member = createAndSaveMember()
        save(member, NotificationType.FEED_COMMENT, isEnabled = true)
        save(member, NotificationType.FEED_LIKE, isEnabled = false)

        val response = list(member)

        assertBodyIn(response, ROW_COMMENT + "," + ROW_LIKE, ROW_LIKE + "," + ROW_COMMENT)
        assertThat(storedRows(member)).containsExactly("1:FEED_COMMENT:true", "2:FEED_LIKE:false")
    }

    private fun list(member: MemberJpaEntity): Response =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .get("/api/v1/notification-settings")

    private fun assertBody(response: Response, data: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8))
            .isEqualTo("""{"message":"알림 설정을 성공적으로 조회했습니다.","data":$data}""")
    }

    private fun assertBodyIn(response: Response, vararg rows: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8))
            .isIn(rows.map { """{"message":"알림 설정을 성공적으로 조회했습니다.","data":[$it]}""" })
    }

    private fun save(member: MemberJpaEntity, type: NotificationType, isEnabled: Boolean) {
        notificationSettingJpaRepository.save(
            NotificationSettingJpaEntity(member = member, notificationType = type, isEnabled = isEnabled)
        )
    }

    private fun storedRows(member: MemberJpaEntity): List<String> =
        jdbcTemplate.queryForList(
            "SELECT CONCAT(id, ':', notification_type, ':', IF(is_enabled, 'true', 'false')) " +
                "FROM notification_setting WHERE member_id = ? ORDER BY id",
            String::class.java,
            member.id
        ).requireNoNulls()

    companion object {
        private const val ROW_COMMENT = """{"id":1,"notificationType":"FEED_COMMENT","isEnabled":true}"""
        private const val ROW_LIKE = """{"id":2,"notificationType":"FEED_LIKE","isEnabled":false}"""
    }
}
