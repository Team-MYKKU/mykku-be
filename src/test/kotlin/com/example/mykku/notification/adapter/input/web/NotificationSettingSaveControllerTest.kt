package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.notification.adapter.output.persistence.entity.NotificationSettingJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.NotificationSettingJpaRepository
import com.example.mykku.notification.domain.vo.NotificationType
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("알림 설정 변경·목록 조회의 DB 저장 값 통합 테스트")
class NotificationSettingSaveControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var notificationSettingJpaRepository: NotificationSettingJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity

    private lateinit var other: MemberJpaEntity

    @BeforeEach
    fun setUpMembers() {
        member = saveMember("nssavemember")
        other = saveMember("nssaveother")
    }

    @Test
    @DisplayName("알림 설정 변경 - 저장된 false 설정에 isEnabled true를 보내면 응답과 그 행이 true가 되고 행은 늘지 않는다")
    fun `updateSetting - 저장된 false 설정에 true를 보내면 응답과 DB 행이 true다`() {
        val decoy = saveSetting(other, NotificationType.FEED_LIKE, false)
        val stored = saveSetting(member, NotificationType.FEED_LIKE, false)

        patch("""{"notificationType":"FEED_LIKE","isEnabled":true}""")
            .statusCode(200)
            .body("data.id", equalTo(stored.id.toInt()))
            .body("data.notificationType", equalTo("FEED_LIKE"))
            .body("data.isEnabled", equalTo(true))

        assertThat(storedRows()).containsExactlyInAnyOrder(decoy, stored.copy(enabled = true))
    }

    @Test
    @DisplayName("알림 설정 변경 - 저장된 설정이 없는 타입에 isEnabled true를 보내면 그 회원·타입의 true 행을 하나 만든다")
    fun `updateSetting - 설정이 없는 타입에 true를 보내면 true 행을 새로 만든다`() {
        val decoy = saveSetting(other, NotificationType.FEED_COMMENT, false)
        val storedLike = saveSetting(member, NotificationType.FEED_LIKE, false)

        val createdId = patch("""{"notificationType":"FEED_COMMENT","isEnabled":true}""")
            .statusCode(200)
            .body("data.notificationType", equalTo("FEED_COMMENT"))
            .body("data.isEnabled", equalTo(true))
            .extract().jsonPath().getLong("data.id")

        assertThat(storedRows())
            .containsExactlyInAnyOrder(decoy, storedLike, memberRow(createdId, NotificationType.FEED_COMMENT, true))
    }

    @Test
    @DisplayName("알림 설정 변경 - 저장된 true 설정에 isEnabled false를 보내면 응답과 그 행이 false가 되고 행은 늘지 않는다")
    fun `updateSetting - 저장된 true 설정에 false를 보내면 응답과 DB 행이 false다`() {
        val decoy = saveSetting(other, NotificationType.FEED_LIKE, true)
        val stored = saveSetting(member, NotificationType.FEED_LIKE, true)

        patch("""{"notificationType":"FEED_LIKE","isEnabled":false}""")
            .statusCode(200)
            .body("data.id", equalTo(stored.id.toInt()))
            .body("data.notificationType", equalTo("FEED_LIKE"))
            .body("data.isEnabled", equalTo(false))

        assertThat(storedRows()).containsExactlyInAnyOrder(decoy, stored.copy(enabled = false))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(
        strings = [
            """{"notificationType":"FEED_LIKE"}""",
            """{"notificationType":"FEED_LIKE","isEnabled":null}"""
        ]
    )
    @DisplayName(
        "현재 동작 - 알림 설정 변경 - isEnabled를 빼거나 null로 보내면 400이 아니라 200이고 " +
            "저장된 true 설정이 false로 바뀐다 (BUG-52)"
    )
    fun `현재 동작 - updateSetting - isEnabled 생략·null이면 저장된 true 설정이 false가 된다`(body: String) {
        val decoy = saveSetting(other, NotificationType.FEED_LIKE, true)
        val stored = saveSetting(member, NotificationType.FEED_LIKE, true)

        patch(body)
            .statusCode(200)
            .body("data.id", equalTo(stored.id.toInt()))
            .body("data.notificationType", equalTo("FEED_LIKE"))
            .body("data.isEnabled", equalTo(false))

        assertThat(storedRows()).containsExactlyInAnyOrder(decoy, stored.copy(enabled = false))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(
        strings = [
            """{"notificationType":"FEED_COMMENT"}""",
            """{"notificationType":"FEED_COMMENT","isEnabled":null}"""
        ]
    )
    @DisplayName(
        "현재 동작 - 알림 설정 변경 - 설정이 없는 타입에 isEnabled를 빼거나 null로 보내면 200이고 " +
            "기본값 true가 아니라 false 행을 만든다 (BUG-52)"
    )
    fun `현재 동작 - updateSetting - isEnabled 생략·null이면 설정이 없는 타입은 false 행으로 만든다`(body: String) {
        val decoy = saveSetting(other, NotificationType.FEED_COMMENT, true)

        val createdId = patch(body)
            .statusCode(200)
            .body("data.notificationType", equalTo("FEED_COMMENT"))
            .body("data.isEnabled", equalTo(false))
            .extract().jsonPath().getLong("data.id")

        assertThat(storedRows())
            .containsExactlyInAnyOrder(decoy, memberRow(createdId, NotificationType.FEED_COMMENT, false))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @ValueSource(
        strings = [
            """{"isEnabled":true}""",
            """{"notificationType":null,"isEnabled":true}""",
            """{"notificationType":"feed_like","isEnabled":true}"""
        ]
    )
    @DisplayName(
        "알림 설정 변경 - notificationType이 없거나 null이거나 소문자 feed_like면 " +
            "400 C101 공통 메시지이고 저장된 설정은 그대로다"
    )
    fun `updateSetting - notificationType 누락·null·소문자는 400 C101이고 설정이 바뀌지 않는다`(body: String) {
        val decoy = saveSetting(other, NotificationType.FEED_LIKE, false)
        val stored = saveSetting(member, NotificationType.FEED_LIKE, false)

        patch(body)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
            .body("message", equalTo(CommonErrorCode.INVALID_INPUT.message))

        assertThat(storedRows()).containsExactlyInAnyOrder(decoy, stored)
    }

    @Test
    @DisplayName(
        "알림 설정 목록 조회 - 저장된 FEED_LIKE false는 그대로 내려오고 " +
            "없는 FEED_COMMENT는 true로 저장된 뒤 함께 내려온다"
    )
    fun `getSettings - 저장된 false 설정은 그대로 두고 없는 타입만 true로 보충해 저장한다`() {
        val decoy = saveSetting(other, NotificationType.FEED_COMMENT, false)
        val stored = saveSetting(member, NotificationType.FEED_LIKE, false)

        val response = getSettings()
            .statusCode(200)
            .body("data.notificationType", containsInAnyOrder("FEED_LIKE", "FEED_COMMENT"))
            .body("$LIKE_ITEM.id", equalTo(stored.id.toInt()))
            .body("$LIKE_ITEM.isEnabled", equalTo(false))
            .body("$COMMENT_ITEM.isEnabled", equalTo(true))
            .extract()

        val created = memberRow(response.path<Int>("$COMMENT_ITEM.id").toLong(), NotificationType.FEED_COMMENT, true)
        assertThat(storedRows()).containsExactlyInAnyOrder(decoy, stored, created)
    }

    private fun patch(body: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .patch(SETTINGS_PATH)
            .then()

    private fun getSettings(): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .get(SETTINGS_PATH)
            .then()

    private fun saveMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun saveSetting(owner: MemberJpaEntity, type: NotificationType, enabled: Boolean): SettingRow {
        val saved = notificationSettingJpaRepository.save(NotificationSettingJpaEntity(owner, type, enabled))
        return SettingRow(saved.id!!, owner.id, type.name, enabled)
    }

    private fun memberRow(id: Long, type: NotificationType, enabled: Boolean): SettingRow =
        SettingRow(id, member.id, type.name, enabled)

    private fun storedRows(): List<SettingRow> =
        jdbcTemplate.query(SETTING_ROWS_QUERY) { rs, _ ->
            SettingRow(
                rs.getLong("id"),
                rs.getLong("member_id"),
                rs.getString("notification_type"),
                rs.getBoolean("is_enabled")
            )
        }

    private data class SettingRow(val id: Long, val memberId: Long, val type: String, val enabled: Boolean)

    private companion object {
        const val SETTINGS_PATH = "/api/v1/notification-settings"
        const val SETTING_ROWS_QUERY = "SELECT id, member_id, notification_type, is_enabled FROM notification_setting"
        const val LIKE_ITEM = "data.find { it.notificationType == 'FEED_LIKE' }"
        const val COMMENT_ITEM = "data.find { it.notificationType == 'FEED_COMMENT' }"
    }
}
