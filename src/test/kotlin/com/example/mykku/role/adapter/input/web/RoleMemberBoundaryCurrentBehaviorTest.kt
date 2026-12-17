package com.example.mykku.role.adapter.input.web

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.role.adapter.output.persistence.entity.MemberRoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.role.exception.RoleErrorCode
import io.restassured.RestAssured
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

@DisplayName("칭호가 회원을 쓰는 경로(대표 칭호 변경·어드민 부여·삭제)의 SQL 순서와 결과 현재 동작 (P36-③ ARCH-19 ⑤ 기준)")
class RoleMemberBoundaryCurrentBehaviorTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var environment: Environment

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("보유 칭호를 대표로 바꾸면 인증 회원 → 보유 칭호 → 칭호 → (OSIV off면 회원 재조회) → role_id 갱신 순서다")
    fun `대표 칭호 변경 SQL 순서`() {
        val role = saveRole("칭호A")
        val member = createAndSaveMember()
        val memberRole = memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role))
        val memberRoleId = requirePersistedId(memberRole.id, "MemberRoleJpaEntity")

        val sql = captureSql { changeRepresentative(member, memberRoleId).statusCode(200) }

        assertThat(sql).containsExactlyElementsOf(
            listOf("select member", "select member_role", "select role") + memberReload() + "update member"
        )
        assertThat(roleIdOf(member)).isEqualTo(idOf(role))
    }

    @Test
    @DisplayName("대표 칭호가 없는 회원에게 어드민이 칭호를 주면 대표로 정하고 보유 칭호를 넣는다")
    fun `대표 칭호 없는 회원 부여 SQL 순서`() {
        val role = saveRole("칭호A")
        val member = createAndSaveMember()

        val sql = captureSql { assign(role, member.id).statusCode(201) }

        assertThat(sql).containsExactly(
            "select role", "select member", "update member", "insert member_role", "select member_role"
        )
        assertThat(roleIdOf(member)).isEqualTo(idOf(role))
    }

    @Test
    @DisplayName("대표 칭호가 있는 회원에게 어드민이 칭호를 주면 대표는 그대로 두고 보유 칭호만 넣는다")
    fun `대표 칭호 있는 회원 부여 SQL 순서`() {
        val first = saveRole("칭호A")
        val second = saveRole("칭호B")
        val member = createAndSaveMember(role = first)

        val sql = captureSql { assign(second, member.id).statusCode(201) }

        assertThat(sql).containsExactly("select role", "select member", "insert member_role", "select member_role")
        assertThat(roleIdOf(member)).isEqualTo(idOf(first))
    }

    @Test
    @DisplayName("없는 회원에게 어드민이 칭호를 주면 칭호 → 회원 조회 뒤 404 MB001이고 보유 칭호는 생기지 않는다")
    fun `없는 회원 부여는 MB001`() {
        val role = saveRole("칭호A")

        val sql = captureSql {
            assign(role, 999_999L).statusCode(404).body("code", equalTo(MemberErrorCode.MEMBER_NOT_FOUND.code))
        }

        assertThat(sql).containsExactly("select role", "select member")
        assertThat(memberRoleJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("대표 칭호로 쓰는 칭호를 지우면 칭호 조회 → 회원 존재 확인 뒤 400 RL102이고 칭호는 남는다")
    fun `대표 칭호로 쓰는 칭호 삭제는 RL102`() {
        val role = saveRole("칭호A")
        createAndSaveMember(role = role)

        val sql = captureSql {
            delete(role).statusCode(400).body("code", equalTo(RoleErrorCode.ROLE_IN_USE.code))
        }

        assertThat(sql).containsExactly("select role", "select member")
        assertThat(roleJpaRepository.existsById(idOf(role))).isTrue()
    }

    @Test
    @DisplayName("아무도 쓰지 않는 칭호를 지우면 칭호 → 회원 → 보유 칭호 확인 뒤 지운다")
    fun `쓰지 않는 칭호 삭제 SQL 순서`() {
        val role = saveRole("칭호A")

        val sql = captureSql { delete(role).statusCode(200) }

        assertThat(sql).containsExactly("select role", "select member", "select member_role", "delete role")
        assertThat(roleJpaRepository.existsById(idOf(role))).isFalse()
    }

    private fun memberReload(): List<String> =
        if (environment.getProperty("spring.jpa.open-in-view", Boolean::class.java, true)) emptyList()
        else listOf("select member")

    private fun saveRole(name: String): RoleJpaEntity =
        roleJpaRepository.save(RoleJpaEntity(name = name, description = "설명"))

    private fun idOf(role: RoleJpaEntity): Long = requirePersistedId(role.id, "RoleJpaEntity")

    private fun roleIdOf(member: MemberJpaEntity): Long? =
        jdbcTemplate.queryForObject("select role_id from member where id = ?", Long::class.javaObjectType, member.id)

    private fun changeRepresentative(member: MemberJpaEntity, memberRoleId: Long): ValidatableResponse =
        RestAssured.given().headers(createAuthHeaders(member.id))
            .`when`().patch("/api/v1/roles/$memberRoleId/representative").then()

    private fun assign(role: RoleJpaEntity, memberPk: Long): ValidatableResponse =
        RestAssured.given().sessionId(adminSessionId)
            .`when`().post("/admin/api/v1/roles/${idOf(role)}/members/$memberPk").then()

    private fun delete(role: RoleJpaEntity): ValidatableResponse =
        RestAssured.given().sessionId(adminSessionId)
            .`when`().delete("/admin/api/v1/roles/${idOf(role)}").then()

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
            return events.filter { it.threadName.startsWith(REQUEST_THREAD) }.map { shape(it.formattedMessage) }
                .filterNot { it in IGNORED }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    private fun shape(sql: String): String {
        val lower = sql.trim().lowercase().replace(WS, " ")
        val table = TABLE.find(lower.substringAfter(TABLE_KEYWORD.find(lower)?.value ?: ""))?.value
        return "${lower.substringBefore(' ')} $table"
    }

    private class ThreadNamedListAppender : ListAppender<ILoggingEvent>() {
        override fun append(event: ILoggingEvent) {
            event.threadName
            super.append(event)
        }
    }

    private companion object {
        const val REQUEST_THREAD = "http-nio"
        val IGNORED = setOf("select admin_session", "insert admin_session", "update admin_session")
        val WS = Regex("\\s+")
        val TABLE_KEYWORD = Regex("\\b(from|into|update)\\s")
        val TABLE = Regex("[a-z_]+")
    }
}
