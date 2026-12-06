package com.example.mykku.preference.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.anEmptyMap
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("취향 전체 교체 통합 테스트")
class PreferenceReplaceControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("[A]가 저장된 회원이 [B]를 보내면 200·빈 data이고 조회 결과는 [B]다")
    fun `저장된 값과 다른 값으로 교체하면 그 값만 남는다`(kind: PreferenceKind) {
        saveExisting(kind, kind.first)

        post(kind, kind.body(kind.second))
            .statusCode(200)
            .body("message", equalTo(kind.saveMessage))
            .body("data", anEmptyMap<String, Any>())
        get(kind).body(kind.responsePath, containsInAnyOrder(kind.second))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("현재 동작 - [A]가 저장된 회원이 [A, B]를 보내면 409 C302이고 조회 결과는 [A] 그대로다(BUG-04)")
    fun `현재 동작 - 저장된 값을 포함해 다시 보내면 C302이고 저장값이 그대로다`(kind: PreferenceKind) {
        saveExisting(kind, kind.first)

        assertDataIntegrityViolation(post(kind, kind.body(kind.first, kind.second)))
        get(kind).body(kind.responsePath, containsInAnyOrder(kind.first))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("현재 동작 - [A]가 저장된 회원이 [A]를 다시 보내면 409 C302이고 조회 결과는 [A] 그대로다(BUG-04)")
    fun `현재 동작 - 같은 목록을 다시 보내면 C302이고 저장값이 그대로다`(kind: PreferenceKind) {
        saveExisting(kind, kind.first)

        assertDataIntegrityViolation(post(kind, kind.body(kind.first)))
        get(kind).body(kind.responsePath, containsInAnyOrder(kind.first))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("현재 동작 - [B]가 저장된 회원이 [A, A]를 보내면 409 C302이고 조회 결과는 [B] 그대로다(BUG-04)")
    fun `현재 동작 - 같은 값을 두 번 보내면 C302이고 저장값이 그대로다`(kind: PreferenceKind) {
        saveExisting(kind, kind.second)

        assertDataIntegrityViolation(post(kind, kind.body(kind.first, kind.first)))
        get(kind).body(kind.responsePath, containsInAnyOrder(kind.second))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("[A]가 저장된 회원이 빈 배열을 보내면 200이고 조회 결과는 빈 배열이다")
    fun `빈 배열로 교체하면 저장값이 모두 지워진다`(kind: PreferenceKind) {
        saveExisting(kind, kind.first)

        post(kind, kind.body()).statusCode(200).body("message", equalTo(kind.saveMessage))
        get(kind).body(kind.responsePath, empty<Any>())
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("현재 규약 - [A]가 저장된 회원이 빈 배열을 보낸 뒤 [A, B]를 보내면(문서의 2단계 흐름) 둘 다 200이고 조회 결과는 A·B다(BUG-04)")
    fun `현재 규약 - 빈 배열로 먼저 비우면 저장값을 포함한 최종 목록으로 바꿀 수 있다`(kind: PreferenceKind) {
        saveExisting(kind, kind.first)

        post(kind, kind.body()).statusCode(200).body("message", equalTo(kind.saveMessage))
        post(kind, kind.body(kind.first, kind.second)).statusCode(200).body("message", equalTo(kind.saveMessage))
        get(kind).body(kind.responsePath, containsInAnyOrder(kind.first, kind.second))
        assertThat(storedValues(kind)).containsExactlyInAnyOrder(kind.first, kind.second)
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("한 카테고리를 교체해도 나머지 두 카테고리의 저장값은 바뀌지 않는다")
    fun `카테고리마다 따로 교체된다`(kind: PreferenceKind) {
        PreferenceKind.entries.forEach { saveExisting(it, it.first) }

        post(kind, kind.body(kind.second)).statusCode(200)
        PreferenceKind.entries.forEach { other ->
            val expected = if (other == kind) kind.second else other.first
            get(other).body(other.responsePath, containsInAnyOrder(expected))
        }
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("현재 동작 - [B]가 저장된 회원이 [null]이나 [A, null]을 보내면 500 C402이고 DB 저장값은 [B] 그대로다(BUG-35)")
    fun `현재 동작 - null 원소를 보내면 C402이고 저장값이 그대로다`(kind: PreferenceKind) {
        saveExisting(kind, kind.second)

        listOf(kind.body(null), kind.body(kind.first, null)).forEach { body ->
            post(kind, body)
                .statusCode(500)
                .body("code", equalTo(CommonErrorCode.INTERNAL_SERVER_ERROR.code))
        }
        assertThat(storedValues(kind)).containsExactly(kind.second)
    }

    private fun assertDataIntegrityViolation(response: ValidatableResponse) {
        response.statusCode(409).body("code", equalTo(CommonErrorCode.DATA_INTEGRITY_VIOLATION.code))
    }

    private fun saveExisting(kind: PreferenceKind, vararg values: String) {
        post(kind, kind.body(*values)).statusCode(200)
    }

    private fun post(kind: PreferenceKind, body: Map<String, List<String?>>): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .post(kind.path)
            .then()

    private fun get(kind: PreferenceKind): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(member.id))
            .`when`()
            .get(kind.path)
            .then()
            .statusCode(200)

    private fun storedValues(kind: PreferenceKind): List<String> =
        jdbcTemplate.queryForList(kind.storedValuesSql, String::class.java, member.id).requireNoNulls()
}
