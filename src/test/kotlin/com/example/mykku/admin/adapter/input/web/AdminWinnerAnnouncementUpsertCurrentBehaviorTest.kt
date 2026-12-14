package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("어드민 당첨·수상 공지 upsert 현재 동작 테스트")
class AdminWinnerAnnouncementUpsertCurrentBehaviorTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    enum class Target(val path: String, val table: String, val fk: String, val idKey: String, val message: String) {
        EVENT(
            "/admin/api/v1/events/{id}/winner-announcement", "event_winner_announcement", "event_id",
            "eventId", "당첨자 발표 공지가 성공적으로 저장되었습니다."
        ),
        CONTEST(
            "/admin/api/v1/contests/{id}/winner-announcement", "contest_winner_announcement", "contest_id",
            "contestId", "수상자 발표 공지가 성공적으로 저장되었습니다."
        )
    }

    @ParameterizedTest
    @EnumSource(Target::class)
    @DisplayName("현재 동작: 최초 저장과 재저장 응답 본문이 바이트까지 고정이고 공지 행은 1개다")
    fun `최초 저장과 재저장 응답 바이트`(target: Target) {
        val adminSessionId = getAdminSessionId()
        val (id, title) = saveParent(target)

        val first = put(target, adminSessionId, id, "초안", "초안 본문", "2025-10-10")
        val second = put(target, adminSessionId, id, "수정본", "수정 본문", "2025-10-11")

        assertThat(first.statusCode()).isEqualTo(200)
        assertThat(first.body().asString()).isEqualTo(expectedBody(target, id, title, "초안", "초안 본문", "2025-10-10"))
        assertThat(second.statusCode()).isEqualTo(200)
        assertThat(second.body().asString())
            .isEqualTo(expectedBody(target, id, title, "수정본", "수정 본문", "2025-10-11"))
        assertThat(countOf(target, id)).isEqualTo(1)
        assertThat(storedTitle(target, id)).isEqualTo("수정본")
    }

    @ParameterizedTest
    @EnumSource(Target::class)
    @DisplayName("재저장은 공지 테이블 SELECT를 1번만 실행한다(UseCase·어댑터 중복 조회 제거, P32-4)")
    fun `재저장 공지 SELECT 1회`(target: Target) {
        val adminSessionId = getAdminSessionId()
        val (id, _) = saveParent(target)
        put(target, adminSessionId, id, "초안", "초안 본문", "2025-10-10")

        val sql = captureSql { put(target, adminSessionId, id, "수정본", "수정 본문", "2025-10-11") }

        assertThat(sql.filter { it.startsWith("select") && Regex("\\bfrom ${target.table}\\b").containsMatchIn(it) })
            .hasSize(1)
        assertThat(sql.filter { it.startsWith("update ${target.table}") }).hasSize(1)
        assertThat(sql.filter { it.startsWith("insert into ${target.table}") }).isEmpty()
    }

    @ParameterizedTest
    @EnumSource(Target::class)
    @DisplayName("현재 동작: 동시 최초 저장 2건은 500 없이 200 또는 409 C302이고 공지 행은 1개다")
    fun `동시 최초 저장`(target: Target) {
        val adminSessionId = getAdminSessionId()
        val (id, _) = saveParent(target)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        val responses = try {
            val futures = listOf("A", "B").map { name ->
                pool.submit<ExtractableResponse<Response>> {
                    start.await(5, TimeUnit.SECONDS)
                    put(target, adminSessionId, id, "제목$name", "본문$name", "2025-10-10")
                }
            }
            start.countDown()
            futures.map { it.get(30, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }

        assertThat(responses.map { it.statusCode() }).allMatch { it == 200 || it == 409 }.contains(200)
        responses.filter { it.statusCode() == 409 }.forEach { assertThat(it.path<String>("code")).isEqualTo("C302") }
        assertThat(countOf(target, id)).isEqualTo(1)
    }

    private fun captureSql(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger("org.hibernate.SQL") as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val (level, additive) = logger.level to logger.isAdditive
        logger.addAppender(appender)
        logger.isAdditive = false
        logger.level = Level.DEBUG
        try {
            action()
            return synchronized(appender) { appender.list.map { it.formattedMessage.trim().replace(WS, " ") } }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    private fun put(
        target: Target,
        sessionId: String,
        id: Long,
        title: String,
        content: String,
        announcedAt: String
    ): ExtractableResponse<Response> {
        return RestAssured.given()
            .sessionId(sessionId)
            .contentType(ContentType.JSON)
            .body(mapOf("title" to title, "content" to content, "announcedAt" to announcedAt))
            .`when`()
            .put(target.path, id)
            .then()
            .extract()
    }

    private fun expectedBody(
        target: Target,
        id: Long,
        parentTitle: String,
        title: String,
        content: String,
        announcedAt: String
    ): String {
        val parentKey = if (target == Target.EVENT) "eventTitle" else "contestTitle"
        return """{"message":"${target.message}","data":{"${target.idKey}":$id,"$parentKey":"$parentTitle",""" +
            """"title":"$title","content":"$content","announcedAt":"$announcedAt"}}"""
    }

    private fun saveParent(target: Target): Pair<Long, String> = when (target) {
        Target.EVENT -> eventJpaRepository.save(
            EventJpaEntity(
                title = "공지 이벤트",
                description = "설명",
                startedAt = LocalDateTime.now().minusDays(30),
                expiredAt = LocalDateTime.now().minusDays(1),
                status = EventStatusType.ACTIVE,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        ).let { it.id!! to it.title }
        Target.CONTEST -> contestJpaRepository.save(
            ContestJpaEntity(
                title = "공지 콘테스트",
                description = "설명",
                startedAt = LocalDateTime.now().minusDays(30),
                expiredAt = LocalDateTime.now().minusDays(1),
                status = ContestStatusType.WINNER_SELECTED,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        ).let { it.id!! to it.title }
    }

    private fun countOf(target: Target, id: Long): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ${target.table} WHERE ${target.fk} = ?", Int::class.java, id)!!

    private fun storedTitle(target: Target, id: Long): String =
        jdbcTemplate.queryForObject("SELECT title FROM ${target.table} WHERE ${target.fk} = ?", String::class.java, id)!!

    private companion object {
        val WS = Regex("\\s+")
    }
}
