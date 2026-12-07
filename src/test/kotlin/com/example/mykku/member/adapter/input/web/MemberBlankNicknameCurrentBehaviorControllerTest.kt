package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("현재 동작 - 닉네임 정규식의 공백은 Java \\s라 프로필 수정은 공백만 있는 닉네임도 저장하고, 프로필 설정은 공백만이면 C101이다 (BUG-29)")
class MemberBlankNicknameCurrentBehaviorControllerTest : BaseControllerTest() {

    private val objectMapper = Jackson2Mappers.PLAIN

    @ParameterizedTest(name = "{0} [{1}]")
    @MethodSource("blankNicknameUpdates")
    fun `현재 동작 - 프로필 수정으로 공백만 있는 닉네임을 보내면 JSON과 multipart 모두 200이고 그대로 저장된다`(
        format: String,
        nickname: String
    ) {
        val member = saveMember()

        val response = updateNickname(format, member, nickname)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.nickname")).isEqualTo(nickname)
        assertThat(storedNickname(member)).isEqualTo(nickname)
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = [JSON, MULTIPART])
    fun `현재 동작 - 프로필 수정으로 빈 문자열 닉네임을 보내면 400 MB102이고 닉네임이 그대로다`(format: String) {
        val member = saveMember()

        assertError(updateNickname(format, member, ""), MemberErrorCode.MEMBER_NICKNAME_INVALID_FORMAT)

        assertThat(storedNickname(member)).isEqualTo(ORIGINAL_NICKNAME)
    }

    @ParameterizedTest(name = "U+{0}")
    @ValueSource(strings = ["0009", "000A", "000B", "000C", "000D"])
    fun `현재 동작 - 프로필 수정은 Java 공백 문자 탭·LF·수직 탭·폼 피드·CR이 섞인 닉네임을 200으로 저장한다`(hex: String) {
        val member = saveMember()
        val nickname = "가" + charOf(hex) + "나"

        assertThat(updateNickname(JSON, member, nickname).statusCode).isEqualTo(200)

        assertThat(storedNickname(member)).isEqualTo(nickname)
    }

    @ParameterizedTest(name = "U+{0}")
    @ValueSource(strings = ["3000", "00A0"])
    fun `현재 동작 - 프로필 수정은 전각 공백·NBSP가 섞인 닉네임을 400 MB102로 거부하고 닉네임이 그대로다`(hex: String) {
        val member = saveMember()

        val response = updateNickname(JSON, member, "가" + charOf(hex) + "나")

        assertError(response, MemberErrorCode.MEMBER_NICKNAME_INVALID_FORMAT)
        assertThat(storedNickname(member)).isEqualTo(ORIGINAL_NICKNAME)
    }

    @ParameterizedTest(name = "{0} U+{1}")
    @MethodSource("spaceLookalikeUpdates")
    fun `현재 동작 - 다른 회원이 일반 공백 닉네임을 쓰면 그 공백을 전각 공백·NBSP로 바꾼 닉네임은 형식 검사 전에 409 MB301이다`(
        format: String,
        hex: String
    ) {
        val other = saveSpacedMember("spaceowner")
        val member = saveMember()

        assertError(updateNickname(format, member, spacedWith(hex)), MemberErrorCode.NICKNAME_ALREADY_EXISTS)

        assertThat(storedNickname(member)).isEqualTo(ORIGINAL_NICKNAME)
        assertThat(storedNickname(other)).isEqualTo(SPACED_NICKNAME)
    }

    @ParameterizedTest(name = "U+{0}")
    @ValueSource(strings = ["3000", "00A0"])
    fun `현재 동작 - 본인 닉네임의 일반 공백을 전각 공백·NBSP로 바꾼 닉네임도 본인 행과 겹쳐 409 MB301이고 닉네임이 그대로다`(hex: String) {
        val member = saveSpacedMember("spaceself")

        assertError(updateNickname(JSON, member, spacedWith(hex)), MemberErrorCode.NICKNAME_ALREADY_EXISTS)

        assertThat(storedNickname(member)).isEqualTo(SPACED_NICKNAME)
    }

    @Test
    fun `현재 동작 - 프로필 설정에 공백만 있는 닉네임을 보내면 400 C101이고 message는 닉네임 필수 문구 하나뿐이다`() {
        val member = createAndSaveEmailMember("setup-blank@example.com", "encoded-password")

        val response = setupProfile(member, "   ")

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(String(response.asByteArray(), UTF_8))
            .isEqualTo("""{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":"$NICKNAME_REQUIRED"}""")
        assertThat(storedNickname(member)).isNull()
    }

    @Test
    fun `현재 동작 - 프로필 설정에 개행이 섞인 닉네임을 보내면 200이고 그대로 저장된다`() {
        val member = createAndSaveEmailMember("setup-newline@example.com", "encoded-password")

        val response = setupProfile(member, NEWLINE_NICKNAME)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.nickname")).isEqualTo(NEWLINE_NICKNAME)
        assertThat(storedNickname(member)).isEqualTo(NEWLINE_NICKNAME)
    }

    @ParameterizedTest(name = "U+{0}")
    @ValueSource(strings = ["3000", "00A0"])
    fun `현재 동작 - 프로필 설정은 전각 공백·NBSP가 섞인 닉네임을 400 C101로 거부한다`(hex: String) {
        val member = createAndSaveEmailMember("setup-wide-$hex@example.com", "encoded-password")

        val response = setupProfile(member, "가" + charOf(hex) + "나")

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.path<String>("code")).isEqualTo(CommonErrorCode.INVALID_INPUT.code)
        assertThat(storedNickname(member)).isNull()
    }

    private fun saveMember(): MemberJpaEntity = createAndSaveMember(
        memberId = "blanknick",
        nickname = ORIGINAL_NICKNAME,
        email = "blanknick@example.com",
        socialId = "blanknick-social"
    )

    private fun saveSpacedMember(memberId: String): MemberJpaEntity = createAndSaveMember(
        memberId = memberId,
        nickname = SPACED_NICKNAME,
        email = "$memberId@example.com",
        socialId = "$memberId-social"
    )

    private fun spacedWith(hex: String): String = SPACED_NICKNAME.replace(" ", charOf(hex))

    private fun updateNickname(format: String, member: MemberJpaEntity, nickname: String): Response {
        val body = objectMapper.writeValueAsString(mapOf("nickname" to nickname))
        val spec = RestAssured.given().header("Authorization", getBearerToken(member.id))
        if (format == JSON) {
            return spec.contentType(ContentType.JSON).body(body).patch(ME)
        }
        return spec.contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder(body).controlName("request").mimeType("application/json").charset("UTF-8").build()
            )
            .patch(ME)
    }

    private fun setupProfile(member: MemberJpaEntity, nickname: String): Response =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .contentType(ContentType.JSON)
            .body(objectMapper.writeValueAsString(mapOf("memberId" to "setupblank", "nickname" to nickname)))
            .post("/api/v1/members/setup-profile")

    private fun assertError(response: Response, error: MemberErrorCode) {
        response.then()
            .statusCode(error.status.value())
            .body("code", equalTo(error.code))
            .body("message", equalTo(error.message))
    }

    private fun storedNickname(member: MemberJpaEntity): String? =
        memberJpaRepository.findById(member.id).orElseThrow().nickname

    private fun charOf(hex: String): String = hex.toInt(16).toChar().toString()

    companion object {
        private const val ME = "/api/v1/members/me"
        private const val JSON = "JSON"
        private const val MULTIPART = "multipart"
        private const val ORIGINAL_NICKNAME = "원래닉네임"
        private const val NICKNAME_REQUIRED = "닉네임은 필수입니다"
        private const val NEWLINE_NICKNAME = "가\n나"
        private const val SPACED_NICKNAME = "가 나"

        @JvmStatic
        fun blankNicknameUpdates(): List<Arguments> = listOf(JSON, MULTIPART).flatMap { format ->
            listOf(Arguments.of(format, "   "), Arguments.of(format, "\t"))
        }

        @JvmStatic
        fun spaceLookalikeUpdates(): List<Arguments> = listOf(JSON, MULTIPART).flatMap { format ->
            listOf(Arguments.of(format, "3000"), Arguments.of(format, "00A0"))
        }
    }
}
