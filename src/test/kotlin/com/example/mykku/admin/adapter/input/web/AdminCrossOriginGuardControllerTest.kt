package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.config.AdminSecurityProperties
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.contract.header.HeaderSummary
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("어드민 교차 출처 쓰기 거부 - 켜면 인증 세션이어도 미인증과 같은 401 AD202·302이고 세션과 데이터는 그대로다 (SEC-25(1))")
class AdminCrossOriginGuardControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var properties: AdminSecurityProperties

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    private lateinit var sessionId: String

    @BeforeEach
    fun enableGuard() {
        sessionId = getAdminSessionId()
        properties.crossOriginGuard.enabled = true
    }

    @AfterEach
    fun restoreGuard() {
        properties.crossOriginGuard.enabled = false
        properties.allowedOrigin = ""
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(CrossOrigin::class)
    fun `교차 출처 칭호 부여는 미인증과 바이트가 같은 401이고 부여되지 않으며 세션은 그대로다`(origin: CrossOrigin) {
        val (role, memberPk) = roleAndMember()

        val response = session().headers(origin.headers(port)).post(assignPath(role, memberPk))

        assertUnauthorizedLikeAnonymous(response)
        assertThat(memberRoleJpaRepository.count()).isZero()
        session().get(DASHBOARD).then().statusCode(200)
    }

    @Test
    fun `교차 출처 JSON 칭호 생성·수정·삭제도 401이고 칭호 행은 그대로다`() {
        val role = roleJpaRepository.save(RoleJpaEntity(name = "그대로칭호", description = "설명"))
        val body = """{"name":"새칭호","description":"설명"}"""

        listOf(
            cross().contentType(ContentType.JSON).body(body).post(ROLES),
            cross().contentType(ContentType.JSON).body(body).put("$ROLES/${role.id}"),
            cross().delete("$ROLES/${role.id}")
        ).forEach { assertUnauthorizedLikeAnonymous(it) }

        assertThat(roleJpaRepository.findAll().map { it.name }).containsExactly("그대로칭호")
    }

    @Test
    fun `교차 출처 multipart 게시판 생성도 401이고 게시판이 만들어지지 않는다`() {
        val before = boardJpaRepository.count()

        val response = cross().multiPart("title", "교차게시판").post("/admin/api/v1/boards")

        assertUnauthorizedLikeAnonymous(response)
        assertThat(boardJpaRepository.count()).isEqualTo(before)
    }

    @Test
    fun `교차 출처 로그아웃은 미인증과 같은 302 로그인 화면이고 세션은 끝나지 않는다`() {
        val response = cross().post(LOGOUT)

        assertThat(response.header("Location")).isEqualTo("http://localhost:$port/admin/login")
        assertThat(HeaderSummary.of(response, null)).isEqualTo(HeaderSummary.of(anonymous().post(LOGOUT), null))
        session().get(DASHBOARD).then().statusCode(200)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(SameOrigin::class)
    fun `같은 출처이거나 출처 헤더가 없는 쓰기는 지금처럼 처리된다`(origin: SameOrigin) {
        val (role, memberPk) = roleAndMember()

        session().headers(origin.headers(port)).post(assignPath(role, memberPk)).then().statusCode(201)

        assertThat(memberRoleJpaRepository.count()).isEqualTo(1)
    }

    @Test
    fun `교차 출처라도 GET 화면과 GET API는 지금처럼 200이다`() {
        cross().get(DASHBOARD).then().statusCode(200)
        cross().get(ROLES).then().statusCode(200)
    }

    @Test
    fun `허용 출처로 설정한 Origin은 Host와 달라도 처리된다`() {
        properties.allowedOrigin = "https://admin.mykku.kr"
        val (role, memberPk) = roleAndMember()

        session().header("Origin", "https://admin.mykku.kr").post(assignPath(role, memberPk)).then().statusCode(201)
    }

    @ParameterizedTest(name = "Sec-Fetch-Site [{0}]")
    @ValueSource(strings = ["same-site", "cross-site"])
    fun `허용 출처에서 브라우저가 Sec-Fetch-Site를 함께 보내도 처리되고 다른 출처는 401이다`(site: String) {
        properties.allowedOrigin = "https://admin.mykku.kr"
        val (role, memberPk) = roleAndMember()
        val otherRole = roleJpaRepository.save(RoleJpaEntity(name = "다른칭호", description = "설명"))

        session().header("Sec-Fetch-Site", site).header("Origin", "https://admin.mykku.kr")
            .post(assignPath(role, memberPk)).then().statusCode(201)
        val other = session().header("Sec-Fetch-Site", site).header("Origin", "https://x.mykku.kr")
            .post(assignPath(otherRole, memberPk))

        assertUnauthorizedLikeAnonymous(other)
        assertThat(memberRoleJpaRepository.count()).isEqualTo(1)
    }

    @Test
    fun `꺼져 있으면 교차 출처 쓰기도 지금처럼 처리된다`() {
        properties.crossOriginGuard.enabled = false
        val (role, memberPk) = roleAndMember()

        cross().post(assignPath(role, memberPk)).then().statusCode(201)
        cross().post(LOGOUT).then().statusCode(302)
        session().get(DASHBOARD).then().statusCode(302)
    }

    private fun assertUnauthorizedLikeAnonymous(response: Response) {
        val anonymous = anonymous().post(ROLES)
        assertThat(response.statusCode).isEqualTo(401)
        assertThat(response.asString()).isEqualTo(anonymous.asString()).isEqualTo(UNAUTHORIZED_BODY)
        assertThat(HeaderSummary.of(response, null)).isEqualTo(HeaderSummary.of(anonymous, null))
    }

    private fun roleAndMember(): Pair<RoleJpaEntity, Long?> {
        val role = roleJpaRepository.save(RoleJpaEntity(name = "교차칭호", description = "설명"))
        return role to createAndSaveMember().id
    }

    private fun anonymous(): RequestSpecification = RestAssured.given().redirects().follow(false)

    private fun session(): RequestSpecification = anonymous().sessionId(sessionId)

    private fun cross(): RequestSpecification = session().headers(CrossOrigin.CROSS_SITE.headers(port))

    private fun assignPath(role: RoleJpaEntity, memberPk: Long?): String = "$ROLES/${role.id}/members/$memberPk"

    enum class CrossOrigin(private val template: Map<String, String>) {
        CROSS_SITE(mapOf("Sec-Fetch-Site" to "cross-site", "Origin" to "https://evil.example")),
        SAME_SITE(mapOf("Sec-Fetch-Site" to "same-site", "Origin" to "https://x.mykku.kr")),
        OTHER_ORIGIN_ONLY(mapOf("Origin" to "https://x.mykku.kr")),
        SAME_HOST_OTHER_PORT_ONLY(mapOf("Origin" to "http://localhost:1")),
        NULL_ORIGIN(mapOf("Origin" to "null")),
        OTHER_REFERER_ONLY(mapOf("Referer" to "https://x.mykku.kr/page"));

        fun headers(port: Int): Map<String, String> = template.mapValues { it.value.replace(PORT, "$port") }
    }

    enum class SameOrigin(private val template: Map<String, String>) {
        NO_HEADERS(emptyMap()),
        SEC_FETCH_SAME_ORIGIN(mapOf("Sec-Fetch-Site" to "same-origin")),
        SEC_FETCH_NONE(mapOf("Sec-Fetch-Site" to "none")),
        ORIGIN_EQUALS_HOST(mapOf("Origin" to "http://localhost:$PORT")),
        REFERER_EQUALS_HOST(mapOf("Referer" to "http://localhost:$PORT/admin/member"));

        fun headers(port: Int): Map<String, String> = template.mapValues { it.value.replace(PORT, "$port") }
    }

    private companion object {
        const val PORT = "{port}"
        const val ROLES = "/admin/api/v1/roles"
        const val LOGOUT = "/admin/logout"
        const val DASHBOARD = "/admin"
        val UNAUTHORIZED_BODY =
            """{"code":"${AdminErrorCode.UNAUTHORIZED.code}","message":"${AdminErrorCode.UNAUTHORIZED.message}"}"""
    }
}
