package com.example.mykku.event.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime

@DisplayName("이벤트 참여의 회원 매핑을 쓰는 경로의 SQL 원문과 결과 현재 동작 (P36-④ ARCH-10 기준)")
class EventParticipationMemberSqlCurrentBehaviorTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var environment: Environment

    private lateinit var adminSessionId: String
    private lateinit var members: List<MemberJpaEntity>
    private var eventId: Long = 0

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
        members = listOf("memberA", "memberB", "memberC").map {
            createAndSaveMember(memberId = it, email = "$it@example.com", socialId = "$it-social")
        }
        eventId = saveEvent()
        putWinners(listOf("memberA", "memberB")).statusCode(200)
    }

    @Test
    @DisplayName("당첨자 재지정(유지 1·추가 1·제거 1)의 SQL 원문이 지금과 같고 참여·당첨 행은 A·C다")
    fun `당첨자 재지정 SQL 원문`() {
        val sql = captureSql {
            putWinners(listOf("memberA", "memberC")).statusCode(200)
                .body("data.addedCount", equalTo(1)).body("data.removedCount", equalTo(1))
        }

        assertGolden("set-winners", sql)
        assertThat(participantMemberIds()).containsExactlyInAnyOrder(members[0].id, members[2].id)
    }

    @Test
    @DisplayName("회원 쪽 조회(내 참여 이벤트·내 수상 이벤트·당첨자 목록·내 당첨 상태)의 SQL 원문이 지금과 같다")
    fun `회원 쪽 조회 SQL 원문`() {
        val member = members[0]

        val sql = captureSql {
            get(member, "/api/v1/members/me/events")
            get(member, "/api/v1/events/my-awards")
            get(member, "/api/v1/events/$eventId/winners")
            get(member, "/api/v1/events/$eventId/my-winner-status")
        }

        assertGolden("member-reads", sql)
    }

    @Test
    @DisplayName("탈퇴한 당첨자의 참여는 member_id가 null로 남고 당첨자 목록 SQL 원문이 지금과 같다")
    fun `탈퇴 당첨자 SQL 원문`() {
        withdraw(members[1])

        val sql = captureSql { get(members[0], "/api/v1/events/$eventId/winners") }

        assertGolden("withdrawn-winners", sql)
        assertThat(participantMemberIds()).containsExactlyInAnyOrder(members[0].id, null)
    }

    private fun saveEvent(): Long {
        val event = EventJpaEntity(
            title = "이벤트",
            startedAt = LocalDateTime.of(2025, 1, 1, 0, 0),
            expiredAt = LocalDateTime.of(2025, 1, 31, 0, 0),
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            type = EventType.ATTENDANCE
        )
        return requirePersistedId(eventJpaRepository.save(event).id, "EventJpaEntity")
    }

    private fun putWinners(memberIds: List<String>): ValidatableResponse =
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON)
            .body(mapOf("memberIds" to memberIds, "dryRun" to false))
            .`when`().put("/admin/api/v1/events/{eventId}/winners", eventId).then()

    private fun get(member: MemberJpaEntity, path: String): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id)).`when`().get(path).then().statusCode(200)

    private fun participantMemberIds(): List<Long?> = jdbcTemplate.queryForList(
        "select member_id from event_participation where event_id = ?", Long::class.javaObjectType, eventId
    )

    private fun assertGolden(name: String, sql: List<String>) {
        val mode =
            if (environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)) "osiv" else "nosiv"
        val path = Path.of(GOLDEN_DIR, "$name-$mode.sql")
        if (System.getenv(RECORD_ENV) == "1") Files.write(path.also { Files.createDirectories(it.parent) }, sql)
        assertThat(sql).containsExactlyElementsOf(Files.readAllLines(path))
    }

    private fun captureSql(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger("org.hibernate.SQL") as Logger
        val appender = ThreadNamedListAppender().apply { start() }
        val (level, additive) = logger.level to logger.isAdditive
        logger.addAppender(appender)
        logger.isAdditive = false
        logger.level = Level.DEBUG
        try {
            action()
            val events = synchronized(appender) { appender.list.toList() }
            return events.filter { it.threadName.startsWith(REQUEST_THREAD) }
                .map { it.formattedMessage.trim().replace(WS, " ") }
                .filterNot { ADMIN_SESSION in it }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    private class ThreadNamedListAppender : ListAppender<ILoggingEvent>() {
        override fun append(event: ILoggingEvent) {
            event.threadName
            super.append(event)
        }
    }

    private companion object {
        const val GOLDEN_DIR = "src/test/resources/sql-golden/p36d"
        const val RECORD_ENV = "SQL_GOLDEN_RECORD"
        const val REQUEST_THREAD = "http-nio"
        const val ADMIN_SESSION = "admin_session"
        val WS = Regex("\\s+")
    }
}
