package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.role.adapter.output.persistence.entity.MemberRoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.role.exception.RoleErrorCode
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("AdminRoleApiController 음성 케이스 통합 테스트")
class AdminRoleApiNegativeTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("관리자 세션이 없으면 칭호 목록·생성·수정·삭제·부여 API가 모두 401 AD202이고 칭호·대표 칭호·보유 칭호는 그대로다")
    fun `미인증이면 매핑된 칭호 API 5개가 모두 401 AD202`() {
        val role = saveRole(ROLE_NAME)
        val member = createAndSaveMember()

        listOf(
            anonymous().get(ROLES_PATH),
            anonymous().body(roleBody("새칭호")).post(ROLES_PATH),
            anonymous().body(roleBody("바뀐칭호")).put(ROLE_PATH, role.id),
            anonymous().delete(ROLE_PATH, role.id),
            anonymous().post(ASSIGN_PATH, role.id, member.id)
        ).forEach { it.then().statusCode(401).body("code", equalTo(AdminErrorCode.UNAUTHORIZED.code)) }

        assertThat(roleJpaRepository.findAll().map { it.name to it.description })
            .containsExactly(ROLE_NAME to ROLE_DESCRIPTION)
        assertThat(memberRoleJpaRepository.count()).isZero()
        assertThat(representativeRoleIdOf(member)).isNull()
    }

    @Test
    @DisplayName("대표 칭호(member.role)로 쓰이는 칭호를 삭제하면 400 RL102이고 칭호와 대표 칭호는 그대로다")
    fun `대표 칭호로 쓰이는 칭호 삭제는 RL102`() {
        saveRole("미끼칭호")
        val role = saveRole(ROLE_NAME)
        val member = createAndSaveMember(role = role)

        deleteRole(role.id!!)
            .statusCode(400)
            .body("code", equalTo(RoleErrorCode.ROLE_IN_USE.code))

        assertThat(roleJpaRepository.existsById(role.id!!)).isTrue()
        assertThat(representativeRoleIdOf(member)).isEqualTo(role.id)
    }

    @Test
    @DisplayName("대표 칭호가 아니라 보유 칭호(member_role)로만 쓰이는 칭호를 삭제하면 400 RL102이고 칭호와 보유 칭호는 그대로다")
    fun `보유 칭호로만 쓰이는 칭호 삭제는 RL102`() {
        val representative = saveRole("대표칭호")
        val owned = saveRole(ROLE_NAME)
        val member = createAndSaveMember(role = representative)
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = owned))

        deleteRole(owned.id!!)
            .statusCode(400)
            .body("code", equalTo(RoleErrorCode.ROLE_IN_USE.code))

        assertThat(roleJpaRepository.existsById(owned.id!!)).isTrue()
        assertThat(memberRoleJpaRepository.existsByRoleId(owned.id!!)).isTrue()
        assertThat(representativeRoleIdOf(member)).isEqualTo(representative.id)
    }

    @Test
    @DisplayName("없는 roleId로 수정(유효한 본문)·삭제·부여하면 404 RL001이고, 회원도 없으면 칭호를 먼저 검사해 RL001이다")
    fun `없는 칭호의 수정·삭제·부여는 RL001`() {
        val role = saveRole(ROLE_NAME)
        val member = createAndSaveMember()

        listOf(
            admin().body(roleBody("바뀐칭호")).put(ROLE_PATH, MISSING_ID),
            admin().delete(ROLE_PATH, MISSING_ID),
            admin().post(ASSIGN_PATH, MISSING_ID, member.id),
            admin().post(ASSIGN_PATH, MISSING_ID, MISSING_ID + 1)
        ).forEach { it.then().statusCode(404).body("code", equalTo(RoleErrorCode.ROLE_NOT_FOUND.code)) }

        assertThat(roleJpaRepository.findAll().map { it.name }).containsExactly(role.name)
        assertThat(memberRoleJpaRepository.count()).isZero()
        assertThat(representativeRoleIdOf(member)).isNull()
    }

    @Test
    @DisplayName("칭호는 있는데 회원이 없으면 부여가 404 MB001이고 보유 칭호를 만들지 않는다")
    fun `없는 회원에게 부여하면 MB001`() {
        val role = saveRole(ROLE_NAME)
        createAndSaveMember()

        admin().post(ASSIGN_PATH, role.id, MISSING_ID).then()
            .statusCode(404)
            .body("code", equalTo(MemberErrorCode.MEMBER_NOT_FOUND.code))

        assertThat(memberRoleJpaRepository.count()).isZero()
    }

    private fun anonymous(): RequestSpecification {
        return RestAssured.given().contentType(ContentType.JSON)
    }

    private fun admin(): RequestSpecification {
        return RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON)
    }

    private fun deleteRole(roleId: Long): ValidatableResponse {
        return admin().delete(ROLE_PATH, roleId).then()
    }

    private fun roleBody(name: String): Map<String, String> {
        return mapOf("name" to name, "description" to ROLE_DESCRIPTION)
    }

    private fun saveRole(name: String): RoleJpaEntity {
        return roleJpaRepository.save(RoleJpaEntity(name = name, description = ROLE_DESCRIPTION))
    }

    private fun representativeRoleIdOf(member: MemberJpaEntity): Long? {
        return jdbcTemplate.queryForObject(
            "SELECT role_id FROM member WHERE id = ?",
            Long::class.javaObjectType,
            member.id
        )
    }

    companion object {
        private const val ROLES_PATH = "/admin/api/v1/roles"
        private const val ROLE_PATH = "/admin/api/v1/roles/{roleId}"
        private const val ASSIGN_PATH = "/admin/api/v1/roles/{roleId}/members/{memberId}"
        private const val ROLE_NAME = "관리칭호"
        private const val ROLE_DESCRIPTION = "설명"
        private const val MISSING_ID = 999999L
    }
}
