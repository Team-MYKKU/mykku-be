package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.admin.dto.role.CreateRoleRequest
import com.example.mykku.admin.dto.role.UpdateRoleRequest
import com.example.mykku.admin.service.AdminRoleService
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.application.port.output.MemberRoleRepository
import com.example.mykku.role.domain.vo.RoleId
import com.example.mykku.role.exception.RoleErrorCode
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.greaterThanOrEqualTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("AdminRoleApiController 통합 테스트")
class AdminRoleApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberRoleRepository: MemberRoleRepository

    @Autowired
    private lateinit var adminRoleService: AdminRoleService

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private lateinit var role1: RoleJpaEntity
    private lateinit var role2: RoleJpaEntity
    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        role1 = roleJpaRepository.save(RoleJpaEntity(name = "칭호1", description = "설명1"))
        role2 = roleJpaRepository.save(RoleJpaEntity(name = "칭호2", description = "설명2"))
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("모든 칭호를 조회할 수 있다")
    fun `getAllRoles - 모든 칭호를 조회한다`() {
        // when & then
        RestAssured
            .given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .`when`()
            .get("/admin/api/v1/roles")
            .then()
            .statusCode(200)
            .body("message", equalTo("칭호 목록 조회 성공"))
            .body("data", hasSize<Any>(greaterThanOrEqualTo(2)))
    }

    @Test
    @DisplayName("새로운 칭호를 생성할 수 있다")
    fun `createRole - 새로운 칭호를 생성한다`() {
        // given
        val request = CreateRoleRequest(name = "새로운칭호", description = "새로운 설명")

        // when & then
        RestAssured
            .given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/admin/api/v1/roles")
            .then()
            .statusCode(201)
            .body("message", equalTo("칭호 생성 성공"))
            .body("data.name", equalTo("새로운칭호"))
            .body("data.description", equalTo("새로운 설명"))
    }

    @Test
    @DisplayName("칭호를 수정할 수 있다")
    fun `updateRole - 칭호를 수정한다`() {
        // given
        val request = UpdateRoleRequest(name = "수정된칭호", description = "수정된 설명")

        // when & then
        RestAssured
            .given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .put("/admin/api/v1/roles/${role1.id}")
            .then()
            .statusCode(200)
            .body("message", equalTo("칭호 수정 성공"))
            .body("data.name", equalTo("수정된칭호"))
    }

    @Test
    @DisplayName("자동 획득 조건이 걸린 칭호는 이름을 변경할 수 없다")
    fun `updateRole - 자동 획득 조건 칭호의 이름은 변경할 수 없다`() {
        val awardRole = roleJpaRepository.save(
            RoleJpaEntity(name = TitleThreshold.FEED_FIRST.roleName, description = "게시글 1회 업로드")
        )
        val request = UpdateRoleRequest(name = "바뀐이름", description = "설명")

        RestAssured
            .given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .put("/admin/api/v1/roles/${awardRole.id}")
            .then()
            .statusCode(400)
            .body("code", equalTo(RoleErrorCode.ROLE_NAME_IS_AWARD_CONDITION_KEY.code))
    }

    @Test
    @DisplayName("자동 획득 조건이 걸린 칭호는 이름을 유지하면 설명만 수정할 수 있다")
    fun `updateRole - 자동 획득 조건 칭호도 설명은 수정할 수 있다`() {
        val awardRole = roleJpaRepository.save(
            RoleJpaEntity(name = TitleThreshold.LIKE_FIRST.roleName, description = "이전 설명")
        )
        val request = UpdateRoleRequest(name = TitleThreshold.LIKE_FIRST.roleName, description = "새 설명")

        RestAssured
            .given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .put("/admin/api/v1/roles/${awardRole.id}")
            .then()
            .statusCode(200)
            .body("data.description", equalTo("새 설명"))
    }

    @Test
    @DisplayName("자동 획득 조건이 걸린 칭호는 삭제할 수 없다")
    fun `deleteRole - 자동 획득 조건 칭호는 삭제할 수 없다`() {
        val awardRole = roleJpaRepository.save(
            RoleJpaEntity(name = TitleThreshold.COMMENT_FIRST.roleName, description = "설명")
        )

        RestAssured
            .given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .`when`()
            .delete("/admin/api/v1/roles/${awardRole.id}")
            .then()
            .statusCode(400)
            .body("code", equalTo(RoleErrorCode.ROLE_NAME_IS_AWARD_CONDITION_KEY.code))
    }

    @Test
    @DisplayName("칭호를 삭제할 수 있다")
    fun `deleteRole - 칭호를 삭제한다`() {
        // given
        val roleToDelete = roleJpaRepository.save(RoleJpaEntity(name = "삭제될칭호", description = "설명"))

        // when & then
        RestAssured
            .given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .`when`()
            .delete("/admin/api/v1/roles/${roleToDelete.id}")
            .then()
            .statusCode(200)
            .body("message", equalTo("칭호 삭제 성공"))

        assertThat(roleJpaRepository.findAll().map { it.id }).containsExactlyInAnyOrder(role1.id, role2.id)
    }

    @Test
    @DisplayName("회원에게 칭호를 부여할 수 있다")
    fun `assignRoleToMember - 회원에게 칭호를 부여한다`() {
        // given
        val member = createAndSaveMember(
            nickname = "테스터",
            role = role1
        )

        // when & then
        RestAssured
            .given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .`when`()
            .post("/admin/api/v1/roles/${role2.id}/members/${member.id}")
            .then()
            .statusCode(201)
            .body("message", equalTo("칭호 부여 성공"))
            .body("data.role.name", equalTo(role2.name))
    }

    @Test
    @DisplayName("같은 칭호를 두 번 부여해도 실패하지 않는다")
    fun `assignRoleToMember - 중복 부여는 멱등하게 처리된다`() {
        // given
        val member = createAndSaveMember(nickname = "테스터", role = role1)

        // when & then
        repeat(2) {
            RestAssured
                .given()
                .sessionId(adminSessionId)
                .contentType(ContentType.JSON)
                .`when`()
                .post("/admin/api/v1/roles/${role2.id}/members/${member.id}")
                .then()
                .statusCode(201)
                .body("data.role.name", equalTo(role2.name))
        }
    }

    @Test
    @DisplayName("이미 있는 칭호 이름으로 생성하면 지금은 RL101이 아니라 409 C302이고 칭호 행 수·이름은 그대로다 (BUG-41)")
    fun `createRole - 지금은 이미 있는 이름이면 409 C302이고 칭호 행은 그대로다`() {
        val request = CreateRoleRequest(name = role1.name, description = "다른 설명")

        val response = adminJson().body(request).post(ROLES_PATH)

        assertDataIntegrityViolation(response)
        assertThat(storedRoles()).containsExactlyInAnyOrder("칭호1" to "설명1", "칭호2" to "설명2")
    }

    @Test
    @DisplayName("자동 획득 조건이 아닌 칭호를 다른 칭호의 이름으로 바꾸면 지금은 409 C302이고 두 칭호의 이름·설명은 그대로다 (BUG-41)")
    fun `updateRole - 지금은 다른 칭호의 이름으로 바꾸면 409 C302이고 칭호 행은 그대로다`() {
        val request = UpdateRoleRequest(name = role1.name, description = "바뀐 설명")

        val response = adminJson().body(request).put(ROLE_PATH, role2.id)

        assertDataIntegrityViolation(response)
        assertThat(storedRoles()).containsExactlyInAnyOrder("칭호1" to "설명1", "칭호2" to "설명2")
    }

    @Test
    @DisplayName("칭호 부여 응답은 지금 201이고 본문은 data의 id·role(id·name·description)·isRepresentative·earnedAt 순서다 (MAINT-05)")
    fun `assignRoleToMember - 지금 응답 바이트`() {
        val member = createAndSaveMember(nickname = "테스터", role = role1)

        val response = adminJson().post(ASSIGN_PATH, role2.id, member.id)

        val memberRoleId = memberRoleRepository.findByMemberIdAndRoleId(member.id, RoleId.of(role2.id!!))!!.id.value
        val earnedAt = response.path<String>("data.earnedAt")
        assertThat(earnedAt).matches(LOCAL_DATE_TIME)
        assertJsonBody(
            response,
            HttpStatus.CREATED,
            """{"message":"칭호 부여 성공","data":{"id":$memberRoleId,"role":{"id":${role2.id},""" +
                """"name":"칭호2","description":"설명2"},"isRepresentative":false,"earnedAt":"$earnedAt"}}"""
        )
    }

    @Test
    @DisplayName("칭호 부여 경로의 {memberId}는 지금 회원 PK라, 그 숫자를 String memberId로 가진 다른 회원이 아니라 그 PK의 회원에게 부여한다 (MAINT-05)")
    fun `assignRoleToMember - 지금 경로 값은 String memberId가 아니라 회원 PK다`() {
        val target = createAndSaveMember(memberId = "pkTarget", email = "target@example.com", socialId = "target")
        val lookalike = createAndSaveMember(memberId = "${target.id}", email = "look@example.com", socialId = "look")

        adminJson().post(ASSIGN_PATH, role2.id, target.id).then().statusCode(201)

        assertThat(memberRoleRepository.findByMemberIdWithRole(target.id).map { it.memberRole.roleId.value })
            .containsExactly(role2.id!!)
        assertThat(memberRoleRepository.findByMemberIdWithRole(lookalike.id)).isEmpty()
    }

    @Test
    @DisplayName("칭호 부여 경로의 {memberId}에 숫자가 아닌 String memberId를 넣으면 지금은 400 C106이고 보유 칭호를 만들지 않는다 (MAINT-05)")
    fun `assignRoleToMember - 지금 숫자가 아닌 경로 값은 400 C106`() {
        val member = createAndSaveMember(memberId = "memberA")

        val response = adminJson().post(ASSIGN_PATH, role2.id, member.memberId)

        assertErrorBody(response, HttpStatus.BAD_REQUEST, CommonErrorCode.INVALID_PARAMETER_TYPE)
        assertThat(memberRoleRepository.findByMemberIdWithRole(member.id)).isEmpty()
    }

    @Test
    @DisplayName("칭호를 부여하면 roleId·memberPk·acquired를 INFO 로그로 남기고, 이미 가진 칭호를 다시 부여하면 acquired=false다 (MAINT-05)")
    fun `assignRoleToMember - 부여 로그에 roleId·memberPk·acquired를 남긴다`() {
        val member = createAndSaveMember(nickname = "테스터", role = role1)

        val messages = LogCapture(AdminRoleService::class.java).use { logs ->
            repeat(2) { adminJson().post(ASSIGN_PATH, role2.id, member.id).then().statusCode(201) }
            logs.messages(Level.INFO)
        }

        val grant = "admin assign role roleId=${role2.id}, memberPk=${member.id}"
        assertThat(messages).containsExactly("$grant, acquired=true", "$grant, acquired=false")
    }

    @Test
    @DisplayName("칭호 부여 INFO 로그는 부여한 트랜잭션이 커밋되기 전에는 없고 커밋된 뒤 한 줄 남는다 (MAINT-05, 교차 리뷰 3)")
    fun `assignRoleToMember - 부여 로그는 커밋된 뒤 한 줄 남는다`() {
        val member = createAndSaveMember(memberId = "commitTarget", email = "commit@example.com", socialId = "commit")

        val (beforeCommit, afterCommit) = LogCapture(AdminRoleService::class.java).use { logs ->
            val inside = assignInTransaction(member.id, rollback = false) { logs.messages(Level.INFO) }
            inside to logs.messages(Level.INFO)
        }

        assertThat(beforeCommit).isEmpty()
        assertThat(afterCommit)
            .containsExactly("admin assign role roleId=${role2.id}, memberPk=${member.id}, acquired=true")
    }

    @Test
    @DisplayName("칭호를 부여한 뒤 그 트랜잭션이 롤백되면 부여 INFO 로그가 남지 않고 칭호도 생기지 않는다 (MAINT-05, 교차 리뷰 3)")
    fun `assignRoleToMember - 부여 뒤 롤백되면 부여 로그가 남지 않는다`() {
        val member = createAndSaveMember(memberId = "rollbackTarget", email = "rollback@example.com", socialId = "rb")

        val messages = LogCapture(AdminRoleService::class.java).use { logs ->
            assignInTransaction(member.id, rollback = true) { }
            logs.messages(Level.INFO)
        }

        assertThat(messages).isEmpty()
        assertThat(memberRoleRepository.findByMemberIdWithRole(member.id)).isEmpty()
    }

    @Test
    @DisplayName("대표 칭호가 없는 회원에게 부여하면 대표 칭호로 지정된다")
    fun `assignRoleToMember - 대표 칭호가 없으면 대표로 지정한다`() {
        // given
        val member = createAndSaveMember(nickname = "테스터", role = null)

        // when & then
        RestAssured
            .given()
            .sessionId(adminSessionId)
            .contentType(ContentType.JSON)
            .`when`()
            .post("/admin/api/v1/roles/${role1.id}/members/${member.id}")
            .then()
            .statusCode(201)
            .body("data.isRepresentative", equalTo(true))

        assertThat(memberJpaRepository.findById(member.id).get().role?.id).isEqualTo(role1.id)
    }

    private fun <T> assignInTransaction(memberPk: Long, rollback: Boolean, inside: () -> T): T =
        transactionTemplate.execute { status ->
            adminRoleService.assignRoleToMember(role2.id!!, memberPk)
            if (rollback) status.setRollbackOnly()
            inside()
        }!!

    private fun adminJson(): RequestSpecification {
        return RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON)
    }

    private fun assertDataIntegrityViolation(response: Response) {
        assertErrorBody(response, HttpStatus.CONFLICT, CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        assertThat(response.path<String>("code")).isEqualTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.code)
    }

    private fun assertErrorBody(response: Response, status: HttpStatus, errorCode: DomainErrorCode) {
        assertJsonBody(response, status, """{"code":"${errorCode.code}","message":"${errorCode.message}"}""")
    }

    private fun assertJsonBody(response: Response, status: HttpStatus, expected: String) {
        assertThat(response.statusCode).isEqualTo(status.value())
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private fun storedRoles(): List<Pair<String, String?>> {
        return roleJpaRepository.findAll().map { it.name to it.description }
    }

    companion object {
        private const val ROLES_PATH = "/admin/api/v1/roles"
        private const val ROLE_PATH = "/admin/api/v1/roles/{roleId}"
        private const val ASSIGN_PATH = "/admin/api/v1/roles/{roleId}/members/{memberId}"
        private const val LOCAL_DATE_TIME = """\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?"""
    }
}
