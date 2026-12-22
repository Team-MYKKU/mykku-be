package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.domain.vo.ActivityType.LIKE_PRESS
import com.example.mykku.auth.adapter.input.web.MemberArgumentResolver
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.util.AfterAuthentication
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.SqlShapes
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder

@DisplayName("회원 수정 4곳은 바꾼 컬럼만 UPDATE해 겹친 다른 요청의 변경을 되돌리지 않는다 (BUG-27, ARCH-02와 함께)")
class MemberUpdateLostUpdateControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberArgumentResolver: MemberArgumentResolver

    @Autowired
    private lateinit var awardTitlesUseCase: AwardTitlesUseCase

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val passwordEncoder = BCryptPasswordEncoder()

    private lateinit var first: RoleJpaEntity

    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        fillConnectionPool(POOL_CONNECTIONS)
        first = roleJpaRepository.save(RoleJpaEntity(name = "첫 칭호"))
        member = createAndSaveEmailMember(EMAIL, passwordEncoder.encode(OLD_PASSWORD)!!, OLD_ID, OLD_NICKNAME, first)
        saveMemberRole(member.id, first)
    }

    @Test
    fun `닉네임 수정 - 인증 직후 대표 칭호 변경이 커밋되면 둘 다 200이고 응답 role과 role_id는 바뀐 칭호다`() {
        val second = roleJpaRepository.save(RoleJpaEntity(name = "둘째 칭호"))
        val secondHeld = saveMemberRole(member.id, second).id.value

        val response = afterAuthentication({ patch("/api/v1/roles/$secondHeld/representative") }) { patchNickname() }

        response.then().statusCode(200).body("data.role.id", equalTo(second.id!!.toInt()))
            .body("data.nickname", equalTo(NEW_NICKNAME))
        assertThat(row()).isEqualTo(Row(OLD_ID, NEW_NICKNAME, second.id))
    }

    @Test
    fun `이미지만 수정 - 인증 직후 첫 칭호 부여가 커밋되면 응답 role은 부여된 칭호이고 role_id가 남는다`() {
        val newcomer = createAndSaveMember(memberId = "newcomer", nickname = "새회원", email = "new@example.com")
        val awarded = roleJpaRepository.save(RoleJpaEntity(name = LIKE_FIRST_TITLE))
        val award = { awardTitlesUseCase.handleActivity(newcomer.id, LIKE_PRESS) }

        val response = afterAuthentication(award, newcomer.id) {
            given(newcomer.id).contentType(ContentType.MULTIPART).multiPart(PROFILE_IMAGE, "p.png", IMAGE, "image/png")
                .patch(ME)
        }

        response.then().statusCode(200).body("data.role.id", equalTo(awarded.id!!.toInt()))
        assertThat(roleIdOf(newcomer.id)).isEqualTo(awarded.id)
    }

    @Test
    fun `닉네임 수정 - 인증 직후 아이디 변경이 커밋되면 두 변경이 모두 남는다`() {
        val response = afterAuthentication({ patchJson("$ME/member-id", """{"memberId":"$NEW_ID"}""") }) {
            patchNickname()
        }

        response.then().statusCode(200).body("data.memberId", equalTo(NEW_ID))
        assertThat(row()).isEqualTo(Row(NEW_ID, NEW_NICKNAME, first.id))
    }

    @Test
    fun `닉네임 수정 - 인증 직후 비밀번호 변경이 커밋되면 새 비밀번호가 남는다`() {
        val response = afterAuthentication({ changePassword() }) { patchNickname() }

        response.then().statusCode(200)
        assertThat(row().nickname).isEqualTo(NEW_NICKNAME)
        assertThat(passwordEncoder.matches(NEW_PASSWORD, passwordOf(member.id))).isTrue()
    }

    @Test
    fun `닉네임과 이미지 수정 - 업로드 중 아이디 변경이 커밋되면 두 변경이 모두 남는다`() {
        testImageUploadService.beforeNextUpload {
            AfterAuthentication.onAnotherThread { patchJson("$ME/member-id", """{"memberId":"$NEW_ID"}""") }
        }

        val response = given(member.id).contentType(ContentType.MULTIPART).multiPart(nicknamePart())
            .multiPart(PROFILE_IMAGE, "p.png", IMAGE, "image/png").patch(ME)

        response.then().statusCode(200).body("data.nickname", equalTo(NEW_NICKNAME))
        assertThat(row()).isEqualTo(Row(NEW_ID, NEW_NICKNAME, first.id))
    }

    @Test
    fun `아이디 변경 - 인증 직후 닉네임 수정이 커밋되면 두 변경이 모두 남는다`() {
        val response = afterAuthentication({ patchJson(ME, """{"nickname":"$NEW_NICKNAME"}""") }) {
            jsonBody(member.id, """{"memberId":"$NEW_ID"}""").patch("$ME/member-id")
        }

        response.then().statusCode(200).body("data.nickname", equalTo(NEW_NICKNAME))
        assertThat(row()).isEqualTo(Row(NEW_ID, NEW_NICKNAME, first.id))
    }

    @Test
    fun `프로필 설정 - 인증 직후 비밀번호 변경이 커밋되면 새 비밀번호와 설정한 아이디·닉네임이 남는다`() {
        val response = afterAuthentication({ changePassword() }) {
            jsonBody(member.id, """{"memberId":"$NEW_ID","nickname":"$NEW_NICKNAME"}""").post(SETUP_PROFILE)
        }

        response.then().statusCode(200)
        assertThat(row()).isEqualTo(Row(NEW_ID, NEW_NICKNAME, first.id))
        assertThat(passwordEncoder.matches(NEW_PASSWORD, passwordOf(member.id))).isTrue()
    }

    @Test
    fun `비밀번호 변경 - 인증 직후 닉네임 수정이 커밋되면 두 변경이 모두 남는다`() {
        val response = afterAuthentication({ patchJson(ME, """{"nickname":"$NEW_NICKNAME"}""") }) {
            jsonBody(member.id, PASSWORD_CHANGE).put(PASSWORD)
        }

        response.then().statusCode(200)
        assertThat(row().nickname).isEqualTo(NEW_NICKNAME)
        assertThat(passwordEncoder.matches(NEW_PASSWORD, passwordOf(member.id))).isTrue()
    }

    @Test
    fun `인증 직후 탈퇴가 커밋되면 닉네임 수정·프로필 설정·아이디 변경·비밀번호 변경은 지금처럼 500 C402다`() {
        val requests = listOf<(Long) -> Response>(
            { jsonBody(it, """{"nickname":"$NEW_NICKNAME"}""").patch(ME) },
            { jsonBody(it, """{"memberId":"$NEW_ID","nickname":"$NEW_NICKNAME"}""").post(SETUP_PROFILE) },
            { jsonBody(it, """{"memberId":"$NEW_ID"}""").patch("$ME/member-id") },
            { jsonBody(it, PASSWORD_CHANGE).put(PASSWORD) }
        )

        requests.forEachIndexed { index, request -> assertWithdrawnIsServerError(index, request) }
    }

    @Test
    fun `닉네임만 바꾸면 회원 UPDATE는 nickname과 updated_at만 쓴다`() {
        val sql = SqlShapes.captureOnRequestThreads { patchNickname().then().statusCode(200) }

        assertThat(SqlShapes.writes(sql)).containsExactly("update member set nickname=?,updated_at=? where id=?")
    }

    private fun assertWithdrawnIsServerError(index: Int, request: (Long) -> Response) {
        val password = passwordEncoder.encode(OLD_PASSWORD)!!
        val target = createAndSaveEmailMember("gone$index@example.com", password, "gone$index", "탈퇴$index")

        val response = AfterAuthentication(memberArgumentResolver)
            .once(target.id, { withdrawOnAnotherThread(target) }) { request(target.id) }

        ErrorResponseBytes.assertExact(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(memberJpaRepository.existsById(target.id)).isFalse()
    }

    private fun withdrawOnAnotherThread(target: MemberJpaEntity) {
        val status = AfterAuthentication.onAnotherThread { given(target.id).delete(ME).statusCode }
        check(status == WITHDRAWN) { "인증 뒤 끼워 넣은 탈퇴가 204가 아닙니다: $status" }
    }

    private fun afterAuthentication(
        competing: () -> Unit,
        memberPk: Long = member.id,
        request: () -> Response
    ): Response = AfterAuthentication(memberArgumentResolver)
        .once(memberPk, { AfterAuthentication.onAnotherThread(competing) }, request)

    private fun patchNickname(): Response = jsonBody(member.id, """{"nickname":"$NEW_NICKNAME"}""").patch(ME)

    private fun changePassword() = check(jsonBody(member.id, PASSWORD_CHANGE).put(PASSWORD).statusCode == OK)

    private fun patch(path: String) = check(given(member.id).patch(path).statusCode == OK) { "$path 가 200이 아닙니다" }

    private fun patchJson(path: String, json: String) =
        check(jsonBody(member.id, json).patch(path).statusCode == OK) { "$path $json 가 200이 아닙니다" }

    private fun given(memberPk: Long): RequestSpecification = RestAssured.given().headers(createAuthHeaders(memberPk))

    private fun jsonBody(memberPk: Long, json: String): RequestSpecification =
        given(memberPk).contentType(ContentType.JSON).body(json)

    private fun nicknamePart() = MultiPartSpecBuilder("""{"nickname":"$NEW_NICKNAME"}""").controlName("request")
        .mimeType(MediaType.APPLICATION_JSON_VALUE).charset(Charsets.UTF_8).build()

    private fun row(): Row = jdbcTemplate.queryForObject(ROW_QUERY, { rs, _ ->
        Row(rs.getString("member_id"), rs.getString("nickname"), rs.getObject("role_id", Long::class.javaObjectType))
    }, member.id)!!

    private fun roleIdOf(memberPk: Long): Long? =
        jdbcTemplate.queryForObject("SELECT role_id FROM member WHERE id = ?", Long::class.javaObjectType, memberPk)

    private fun passwordOf(memberPk: Long): String? =
        jdbcTemplate.queryForObject("SELECT password FROM member WHERE id = ?", String::class.java, memberPk)

    private data class Row(val memberId: String?, val nickname: String?, val roleId: Long?)

    private companion object {
        const val POOL_CONNECTIONS = 4
        const val OK = 200
        const val WITHDRAWN = 204
        const val ME = "/api/v1/members/me"
        const val SETUP_PROFILE = "/api/v1/members/setup-profile"
        const val PASSWORD = "/api/v1/members/password"
        const val PROFILE_IMAGE = "profileImage"
        const val EMAIL = "lostupdate@example.com"
        const val OLD_ID = "lostupdate"
        const val NEW_ID = "changedid"
        const val OLD_NICKNAME = "원래닉"
        const val NEW_NICKNAME = "새닉네임"
        const val OLD_PASSWORD = "oldPassword123!"
        const val NEW_PASSWORD = "newPassword456!"
        const val PASSWORD_CHANGE = """{"currentPassword":"$OLD_PASSWORD","newPassword":"$NEW_PASSWORD"}"""
        const val LIKE_FIRST_TITLE = "여름이었다"
        const val ROW_QUERY = "SELECT member_id, nickname, role_id FROM member WHERE id = ?"
        val IMAGE = "fake-image".toByteArray()
    }
}
