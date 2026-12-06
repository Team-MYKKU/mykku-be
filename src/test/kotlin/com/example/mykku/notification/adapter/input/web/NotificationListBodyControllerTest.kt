package com.example.mykku.notification.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.SessionFactory
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate
import tools.jackson.databind.JsonNode
import java.sql.Connection

@DisplayName("알림 목록·읽지 않은 알림 목록의 발신자 정보(content 배열 재직렬화·페이지 메타 값) 현재 동작 실서버 테스트 (BUG-44)")
class NotificationListBodyControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private lateinit var receiver: MemberJpaEntity
    private lateinit var ids: List<Long>

    @BeforeEach
    fun setUp() {
        receiver = createAndSaveMember(memberId = "receiver", email = "receiver@example.com", socialId = "receiver")
        ids = saveNotifications()
    }

    @Test
    @DisplayName(
        "현재 동작 - 알림 목록은 최신순으로 같은 발신자의 알림마다 같은 닉네임·프로필을 주고, 닉네임 없는 발신자는 닉네임 null, " +
            "탈퇴로 발신자가 비었거나 회원 행이 없는 발신자는 닉네임·프로필이 모두 null이다(content 배열 재직렬화·메타 값 비교)"
    )
    fun `getNotifications - 현재 동작 - 발신자 정보 content 배열과 페이지 메타`() {
        val data = dataOf(get("/api/v1/notifications"))

        assertThat(data.path("content").toString()).isEqualTo(
            "[${item(ids[5], ORPHAN)},${item(ids[4], NONE)},${item(ids[3], WITHDRAWN)}," +
                "${item(ids[2], NO_NICKNAME)},${item(ids[1], PROFILED, read = true)},${item(ids[0], PROFILED)}]"
        )
        assertPageMeta(data, elements = 6)
    }

    @Test
    @DisplayName("현재 동작 - 읽지 않은 알림 목록은 읽은 알림만 빼고 같은 발신자 정보를 최신순으로 준다(content 배열 재직렬화·메타 값 비교)")
    fun `getUnreadNotifications - 현재 동작 - 발신자 정보 content 배열과 페이지 메타`() {
        val data = dataOf(get("/api/v1/notifications/unread"))

        assertThat(data.path("content").toString()).isEqualTo(
            "[${item(ids[5], ORPHAN)},${item(ids[4], NONE)},${item(ids[3], WITHDRAWN)}," +
                "${item(ids[2], NO_NICKNAME)},${item(ids[0], PROFILED)}]"
        )
        assertPageMeta(data, elements = 5)
    }

    @Test
    @DisplayName("알림 목록·읽지 않은 알림 목록 조회의 SQL 문장 수는 발신자 수와 관계없이 같다(발신자는 findByIds 한 번)")
    fun `getNotifications - SQL 문장 수는 발신자 수와 관계없이 같다`() {
        val few = listOf(countStatements { get(LIST) }, countStatements { get(UNREAD) })
        repeat(4) { index -> insert(sender("more$index", "추가$index", "").id, read = false, minute = 10 + index) }
        val many = listOf(countStatements { get(LIST) }, countStatements { get(UNREAD) })

        assertThat(many).isEqualTo(few)
    }

    private fun countStatements(request: () -> Response): Long {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        statistics.clear()
        statistics.isStatisticsEnabled = true
        try {
            assertThat(request().statusCode).isEqualTo(200)
        } finally {
            statistics.isStatisticsEnabled = false
        }
        return statistics.prepareStatementCount
    }

    private fun saveNotifications(): List<Long> {
        val profiled = sender("profiled", "프로필발신자", "https://cdn.example.com/profiled.png")
        val noNickname = createAndSaveEmailMember(email = "nonick@example.com", password = "pw", memberId = "nonick")
        val withdrawn = sender("withdrawn", "탈퇴발신자", "https://cdn.example.com/withdrawn.png")
        val orphan = sender("orphan", "고아발신자", "https://cdn.example.com/orphan.png")
        val saved = listOf(
            insert(profiled.id, read = false, minute = 0),
            insert(profiled.id, read = true, minute = 1),
            insert(noNickname.id, read = false, minute = 2),
            insert(withdrawn.id, read = false, minute = 3),
            insert(null, read = false, minute = 4),
            insert(orphan.id, read = false, minute = 5)
        )
        withdraw(withdrawn)
        jdbcTemplate.execute(ConnectionCallback { connection -> deleteMember(connection, orphan.id) })
        return saved
    }

    private fun sender(memberId: String, nickname: String, profileImage: String): MemberJpaEntity =
        createAndSaveMember(
            memberId = memberId,
            nickname = nickname,
            email = "$memberId@example.com",
            socialId = "$memberId-social",
            profileImage = profileImage
        )

    private fun insert(senderId: Long?, read: Boolean, minute: Int): Long {
        val createdAt = "2026-11-20 10:%02d:00".format(minute)
        jdbcTemplate.update(INSERT_NOTIFICATION, senderId, receiver.id, "알림 $minute", read, createdAt, createdAt)
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM notification", Long::class.java)!!
    }

    private fun deleteMember(connection: Connection, memberId: Long) {
        connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = 0") }
        try {
            connection.prepareStatement("DELETE FROM member WHERE id = ?").use { statement ->
                statement.setLong(1, memberId)
                statement.executeUpdate()
            }
        } finally {
            connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = 1") }
        }
    }

    private fun get(path: String): Response =
        RestAssured.given()
            .headers(createAuthHeaders(receiver.id))
            .`when`()
            .get(path)

    private fun dataOf(response: Response): JsonNode {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo("application/json")
        return Jackson2Mappers.PLAIN.readTree(response.asByteArray()).path("data")
    }

    private fun assertPageMeta(data: JsonNode, elements: Int) {
        val meta = PAGE_META_KEYS.associateWith { data.path(it).toString() }
        assertThat(meta).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "totalElements" to "$elements", "totalPages" to "1", "size" to "20", "number" to "0",
                "numberOfElements" to "$elements", "first" to "true", "last" to "true", "empty" to "false"
            )
        )
    }

    private fun item(id: Long, sender: SenderView, read: Boolean = false): String {
        val minute = ids.indexOf(id)
        return """{"id":$id,"type":"FEED_LIKE","senderNickname":${sender.nickname},""" +
            """"senderProfileImage":${sender.profileImage},"content":"알림 $minute","isRead":$read,""" +
            """"relatedResourceId":7,"relatedResourceType":"FEED","createdAt":"2026-11-20T10:0$minute:00"}"""
    }

    private data class SenderView(val nickname: String, val profileImage: String)

    private companion object {
        const val LIST = "/api/v1/notifications"
        const val UNREAD = "/api/v1/notifications/unread"
        val PROFILED = SenderView("\"프로필발신자\"", "\"https://cdn.example.com/profiled.png\"")
        val NO_NICKNAME = SenderView("null", "\"\"")
        val WITHDRAWN = SenderView("null", "null")
        val NONE = SenderView("null", "null")
        val ORPHAN = SenderView("null", "null")
        val PAGE_META_KEYS =
            listOf("totalElements", "totalPages", "size", "number", "numberOfElements", "first", "last", "empty")
        const val INSERT_NOTIFICATION = "INSERT INTO notification (type, sender_id, receiver_id, content, is_read, " +
            "related_resource_id, related_resource_type, created_at, updated_at) " +
            "VALUES ('FEED_LIKE', ?, ?, ?, ?, 7, 'FEED', ?, ?)"
    }
}
