package com.example.mykku.role.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.role.adapter.output.persistence.entity.MemberRoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.role.exception.RoleErrorCode
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItems
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("RoleController 통합 테스트")
class RoleControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    private lateinit var role1: RoleJpaEntity
    private lateinit var role2: RoleJpaEntity

    @BeforeEach
    fun setUp() {
        role1 = roleJpaRepository.save(RoleJpaEntity(name = "칭호1", description = "설명1"))
        role2 = roleJpaRepository.save(RoleJpaEntity(name = "칭호2", description = "설명2"))
    }

    @Test
    @DisplayName("내 칭호 목록을 조회할 수 있다")
    fun `getMyRoles - 내 칭호 목록을 조회한다`() {
        // given
        val member = createAndSaveMember(
            nickname = "테스터",
            role = role1
        )
        saveOtherMemberRoles()
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role1))
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role2))

        // when & then
        RestAssured
            .given()
            .contentType(ContentType.JSON)
            .headers(createAuthHeaders(member.id))
            .`when`()
            .get("/api/v1/roles/me")
            .then()
            .statusCode(200)
            .body("message", equalTo("내 칭호 목록 조회 성공"))
            .body("data", hasSize<Any>(2))
            .body("data.find { it.role.name == '칭호1' }.isRepresentative", equalTo(true))
            .body("data.find { it.role.name == '칭호2' }.isRepresentative", equalTo(false))
    }

    @Test
    @DisplayName("새로 획득한 칭호를 조회할 수 있다")
    fun `getNewRoles - 새로 획득한 칭호를 조회한다`() {
        // given
        val member = createAndSaveMember(nickname = "테스터", role = role1)
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role1))

        // when & then
        requestNewRoles(member.id)
            .body("message", equalTo("새로 획득한 칭호 조회 성공"))
            .body("data", hasSize<Any>(1))
            .body("data[0].role.name", equalTo("칭호1"))
            .body("data[0].isRepresentative", equalTo(true))
    }

    @Test
    @DisplayName("한 번 조회한 칭호는 다시 조회되지 않는다")
    fun `getNewRoles - 재호출하면 빈 배열을 반환한다`() {
        // given
        val member = createAndSaveMember(nickname = "테스터", role = role1)
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role1))

        requestNewRoles(member.id)
            .body("data", hasSize<Any>(1))

        // when & then
        requestNewRoles(member.id)
            .body("data", hasSize<Any>(0))
    }

    @Test
    @DisplayName("이미 확인 처리된 칭호는 신규 목록에 나오지 않는다")
    fun `getNewRoles - 확인된 칭호는 제외된다`() {
        // given
        val member = createAndSaveMember(nickname = "테스터", role = role1)
        memberRoleJpaRepository.save(
            MemberRoleJpaEntity(memberId = member.id, role = role1, checkedAt = LocalDateTime.now())
        )
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role2))

        // when & then
        requestNewRoles(member.id)
            .body("data", hasSize<Any>(1))
            .body("data[0].role.name", equalTo("칭호2"))
    }

    @Test
    @DisplayName("인증되지 않은 사용자는 새로 획득한 칭호를 조회할 수 없다")
    fun `getNewRoles - 인증되지 않은 사용자는 401을 반환한다`() {
        // when & then
        RestAssured
            .given()
            .contentType(ContentType.JSON)
            .`when`()
            .get("/api/v1/roles/me/new")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("전체 칭호 목록을 조회할 수 있다")
    fun `getRoles - 전체 칭호 목록을 조회한다`() {
        // given
        val member = createAndSaveMember(nickname = "테스터")

        // when & then
        RestAssured
            .given()
            .contentType(ContentType.JSON)
            .headers(createAuthHeaders(member.id))
            .`when`()
            .get("/api/v1/roles")
            .then()
            .statusCode(200)
            .body("message", equalTo("칭호 목록 조회 성공"))
            .body("data.name", hasItems("칭호1", "칭호2"))
    }

    @Test
    @DisplayName("인증되지 않은 사용자는 전체 칭호 목록을 조회할 수 없다")
    fun `getRoles - 인증되지 않은 사용자는 401을 반환한다`() {
        // when & then
        RestAssured
            .given()
            .contentType(ContentType.JSON)
            .`when`()
            .get("/api/v1/roles")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("대표 칭호를 변경할 수 있다")
    fun `changeRepresentativeRole - 대표 칭호를 변경한다`() {
        // given
        val member = createAndSaveMember(
            nickname = "테스터",
            role = role1
        )
        val memberRole1 = memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role1))
        val memberRole2 = memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role2))

        // when & then
        RestAssured
            .given()
            .contentType(ContentType.JSON)
            .headers(createAuthHeaders(member.id))
            .`when`()
            .patch("/api/v1/roles/${memberRole2.id}/representative")
            .then()
            .statusCode(200)
            .body("message", equalTo("대표 칭호 변경 성공"))
    }

    @Test
    @DisplayName("대표 칭호를 바꾸면 member.role_id는 보유 칭호 ID가 아니라 그 보유 칭호의 role id로 바뀐다")
    fun `changeRepresentativeRole - 성공하면 회원의 role_id를 고른 보유 칭호의 role id로 바꾼다`() {
        val member = createAndSaveMember(nickname = "테스터", role = role1)
        saveOtherMemberRoles()
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role1))
        val memberRole2 = memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role2))

        requestChangeRepresentative(member.id, memberRole2.id!!)
            .statusCode(200)

        assertThat(memberJpaRepository.findById(member.id).get().role?.id).isEqualTo(role2.id)
    }

    @Test
    @DisplayName("다른 회원의 보유 칭호 ID로 대표 칭호를 바꾸면 403 RL201이고 요청자의 대표 칭호는 그대로다")
    fun `changeRepresentativeRole - 다른 회원의 보유 칭호면 403을 반환하고 대표 칭호를 바꾸지 않는다`() {
        val member = createAndSaveMember(nickname = "테스터", role = role1)
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role1))
        val otherMemberRole = saveOtherMemberRoles().last()

        requestChangeRepresentative(member.id, otherMemberRole.id!!)
            .statusCode(403)
            .body("code", equalTo(RoleErrorCode.MEMBER_ROLE_UNAUTHORIZED.code))
            .body("message", equalTo(RoleErrorCode.MEMBER_ROLE_UNAUTHORIZED.message))

        assertThat(memberJpaRepository.findById(member.id).get().role?.id).isEqualTo(role1.id)
    }

    @Test
    @DisplayName("없는 보유 칭호 ID로 대표 칭호를 바꾸면 404 RL002이고 대표 칭호는 그대로다")
    fun `changeRepresentativeRole - 없는 보유 칭호면 404를 반환하고 대표 칭호를 바꾸지 않는다`() {
        val member = createAndSaveMember(nickname = "테스터", role = role1)
        memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role1))
        val latest = memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = member.id, role = role2))

        requestChangeRepresentative(member.id, latest.id!! + 1)
            .statusCode(404)
            .body("code", equalTo(RoleErrorCode.MEMBER_ROLE_NOT_FOUND.code))
            .body("message", equalTo(RoleErrorCode.MEMBER_ROLE_NOT_FOUND.message))

        assertThat(memberJpaRepository.findById(member.id).get().role?.id).isEqualTo(role1.id)
    }

    private fun requestChangeRepresentative(memberPk: Long, memberRoleId: Long): ValidatableResponse =
        RestAssured
            .given()
            .contentType(ContentType.JSON)
            .headers(createAuthHeaders(memberPk))
            .`when`()
            .patch("/api/v1/roles/{memberRoleId}/representative", memberRoleId)
            .then()

    private fun saveOtherMemberRoles(): List<MemberRoleJpaEntity> {
        val other = createAndSaveMember(
            memberId = "otherholder",
            nickname = "다른회원",
            email = "other-holder@example.com",
            socialId = "other-holder-social",
            role = role1
        )
        return listOf(role1, role2).map {
            memberRoleJpaRepository.save(MemberRoleJpaEntity(memberId = other.id, role = it))
        }
    }
}
