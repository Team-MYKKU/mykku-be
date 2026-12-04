package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.domain.vo.NotificationType
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("알림 설정 - 지금 enum에 없는 타입 행이 남은 회원의 설정 조회 현재 동작 (BUG-40)")
class NotificationSettingResidualTypeControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("현재 동작 - 지금 enum에 없는 SYSTEM_NOTICE 행이 있으면 설정 조회가 매번 500 C402이고 누락 타입을 보충하지 않아 행이 그대로다")
    fun `getSettings - 현재 동작 - 잔존 타입 행이 있으면 매번 500 C402이고 저장된 행을 바꾸지 않는다`() {
        val member = createAndSaveMember()
        insertSetting(member, NotificationType.FEED_LIKE.name)
        insertSetting(member, RESIDUAL_TYPE)
        val rowsBefore = settingRows(member)

        repeat(2) { assertInternalServerError(getSettings(member)) }

        assertThat(settingRows(member)).isEqualTo(rowsBefore)
        assertThat(rowsBefore.map { it["notification_type"] })
            .containsExactly(NotificationType.FEED_LIKE.name, RESIDUAL_TYPE)
    }

    @Test
    @DisplayName("현재 동작 - 잔존 타입 행이 없는 다른 회원의 설정 조회는 그대로 200이다")
    fun `getSettings - 현재 동작 - 잔존 행은 그 회원 조회에만 영향이 있다`() {
        val residualMember = createAndSaveMember(memberId = "residual", email = "residual@example.com", socialId = "r1")
        val otherMember = createAndSaveMember(memberId = "plain", email = "plain@example.com", socialId = "p1")
        insertSetting(residualMember, RESIDUAL_TYPE)

        val response = getSettings(otherMember)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.jsonPath().getList<String>("data.notificationType"))
            .containsExactlyInAnyOrder(*NotificationType.entries.map { it.name }.toTypedArray())
    }

    private fun insertSetting(member: MemberJpaEntity, notificationType: String) {
        jdbcTemplate.update(INSERT_SETTING, member.id, notificationType)
    }

    private fun settingRows(member: MemberJpaEntity): List<Map<String, Any?>> =
        jdbcTemplate.queryForList(SELECT_SETTINGS, member.id)

    private fun getSettings(member: MemberJpaEntity): Response =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .`when`()
            .get("/api/v1/notification-settings")

    private fun assertInternalServerError(response: Response) {
        assertThat(response.statusCode).isEqualTo(500)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(C402_BODY)
    }

    private companion object {
        const val RESIDUAL_TYPE = "SYSTEM_NOTICE"
        const val INSERT_SETTING = "INSERT INTO notification_setting (member_id, notification_type, is_enabled, " +
            "created_at, updated_at) VALUES (?, ?, TRUE, '2026-03-10 10:00:00', '2026-03-10 10:00:00')"
        const val SELECT_SETTINGS = "SELECT id, member_id, notification_type, is_enabled, created_at, updated_at " +
            "FROM notification_setting WHERE member_id = ? ORDER BY id"
        val C402_BODY = CommonErrorCode.INTERNAL_SERVER_ERROR
            .let { """{"code":"${it.code}","message":"${it.message}"}""" }
    }
}
