package com.example.mykku.preference.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.http.Method
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("취향 API의 404·405·415 매핑과 저장·조회 SQL 순서 현재 동작 통합 테스트 (P35-① MAINT-52 기준)")
class PreferenceRouteSqlCurrentBehaviorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var environment: Environment

    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("유효한 토큰으로 PUT·PATCH·DELETE를 보내면 405 C202이고 Allow 헤더가 없으며 저장값은 그대로다")
    fun `정의되지 않은 메서드는 C202이고 저장값이 그대로다`(kind: PreferenceKind) {
        save(kind, kind.first).statusCode(200)

        listOf(Method.PUT, Method.PATCH, Method.DELETE).forEach { method ->
            send(method, kind.path, kind.body(kind.second))
                .statusCode(405)
                .header("Allow", nullValue())
                .body("code", equalTo(CommonErrorCode.METHOD_NOT_ALLOWED.code))
        }
        assertThat(storedValues(kind)).containsExactly(kind.first)
    }

    @Test
    @DisplayName("유효한 토큰으로 정의되지 않은 카테고리 경로나 카테고리 없는 경로에 GET·POST를 보내면 404 C201이다")
    fun `정의되지 않은 경로는 C201이다`() {
        listOf("/api/v1/preferences", "/api/v1/preferences/unknown", "/api/v1/preferences/GENRE").forEach { path ->
            listOf(Method.GET, Method.POST).forEach { method ->
                send(method, path, PreferenceKind.GENRE.body(PreferenceKind.GENRE.first))
                    .statusCode(404)
                    .body("code", equalTo(CommonErrorCode.ENDPOINT_NOT_FOUND.code))
            }
        }
        PreferenceKind.entries.forEach { assertThat(storedValues(it)).isEmpty() }
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("유효한 토큰으로 Content-Type text/plain 본문을 보내면 415 C203이고 저장값은 그대로다")
    fun `JSON 아닌 본문은 C203이고 저장값이 그대로다`(kind: PreferenceKind) {
        save(kind, kind.first).statusCode(200)

        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .contentType(ContentType.TEXT)
            .body("${kind.bodyField}=${kind.second}")
            .`when`()
            .post(kind.path)
            .then()
            .statusCode(415)
            .body("code", equalTo(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE.code))
        assertThat(storedValues(kind)).containsExactly(kind.first)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("빈 회원에 두 값을 저장하면 회원 조회 → 기존 행 조회 → (OSIV off면 회원 재조회) → 값마다 삽입 순서다")
    fun `빈 회원 저장 SQL 순서`(kind: PreferenceKind) {
        val sql = captureSql { save(kind, kind.first, kind.second).statusCode(200) }

        assertThat(sql.map(::shape)).containsExactlyElementsOf(
            listOf("select member", "select ${kind.table}") + memberReload() +
                listOf("insert ${kind.table}", "insert ${kind.table}")
        )
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("현재 동작 - 한 값이 있는 회원을 다른 값으로 교체하면 새 값 삽입이 기존 행 삭제보다 먼저 나가고 새 값만 남는다")
    fun `현재 동작 - 교체는 삽입이 삭제보다 먼저 나간다`(kind: PreferenceKind) {
        save(kind, kind.first).statusCode(200)

        val sql = captureSql { save(kind, kind.second).statusCode(200) }

        assertThat(sql.map(::shape)).containsExactlyElementsOf(
            listOf("select member", "select ${kind.table}") + memberReload() +
                listOf("insert ${kind.table}", "delete ${kind.table}")
        )
        assertThat(storedValues(kind)).containsExactly(kind.second)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("빈 배열로 교체할 때와 조회할 때의 SQL 순서")
    fun `빈 배열 교체와 조회 SQL 순서`(kind: PreferenceKind) {
        save(kind, kind.first).statusCode(200)

        val emptySql = captureSql { save(kind).statusCode(200) }
        val getSql = captureSql { send(Method.GET, kind.path, null).statusCode(200) }

        assertThat(emptySql.map(::shape)).containsExactly(
            "select member",
            "select ${kind.table}",
            "delete ${kind.table}"
        )
        assertThat(getSql.map(::shape)).containsExactly("select member", "select ${kind.table}")
    }

    private fun memberReload(): List<String> =
        if (environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)) emptyList()
        else listOf("select member")

    private fun save(kind: PreferenceKind, vararg values: String): ValidatableResponse =
        send(Method.POST, kind.path, kind.body(*values))

    private fun send(method: Method, path: String, body: Any?): ValidatableResponse {
        val request = RestAssured.given().headers(createAuthHeaders(member.id))
        if (body != null) request.contentType(ContentType.JSON).body(body)
        return request.`when`().request(method, path).then()
    }

    private fun storedValues(kind: PreferenceKind): List<String> =
        jdbcTemplate.queryForList(kind.storedValuesSql, String::class.java, member.id).requireNoNulls()

    private fun shape(sql: String): String {
        val lower = sql.lowercase()
        val verb = lower.substringBefore(' ')
        val table = TABLE.find(lower.substringAfter(TABLE_KEYWORD.find(lower)?.value ?: ""))?.value
        return "$verb $table"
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

    private companion object {
        val WS = Regex("\\s+")
        val TABLE_KEYWORD = Regex("\\b(from|into|update)\\s")
        val TABLE = Regex("[a-z_]+")
    }
}
