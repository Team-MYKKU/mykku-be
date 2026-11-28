package com.example.mykku.auth.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.adapter.input.web.dto.LogoutRequest
import com.example.mykku.auth.adapter.input.web.dto.RefreshTokenRequest
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.notification.adapter.output.persistence.entity.FcmTokenJpaEntity
import com.example.mykku.notification.adapter.output.persistence.repository.FcmTokenJpaRepository
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.util.JwtTestTokens
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("AuthController 통합 테스트")
class AuthControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    @Autowired
    private lateinit var fcmTokenJpaRepository: FcmTokenJpaRepository

    @Test
    @DisplayName("리프레시 토큰으로 액세스 토큰 재발급 - 정상 케이스")
    fun `refreshToken - 유효한 리프레시 토큰으로 새로운 액세스 토큰을 발급받는다`() {
        // given
        val role = roleJpaRepository.save(RoleJpaEntity(name = "일반 덕후", description = "테스트용 칭호"))
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid1",
                socialId = "member1",
                provider = SocialProvider.GOOGLE,
                email = "member1@example.com",
                nickname = "Member1",
                role = role,
                profileImage = ""
            )
        )

        val refreshToken = tokenProvider.generateRefreshToken(member.id)
        val request = RefreshTokenRequest(refreshToken = refreshToken)

        // when & then
        val response = RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/auth/refresh")
            .then()
            .statusCode(200)
            .body("message", equalTo("토큰 갱신 성공"))
            .body("data.accessToken", notNullValue())
            .body("data.refreshToken", notNullValue())
            .body("data.tokenType", equalTo("Bearer"))
            .body("data.expiresIn", equalTo(86400000))
            .body("data.refreshTokenExpiresIn", equalTo(1209600000))
            .extract()

        val rotatedRefreshToken = response.path<String>("data.refreshToken")
        assertThat(tokenProvider.isRefreshToken(rotatedRefreshToken)).isTrue()
        assertThat(tokenProvider.getMemberIdFromToken(rotatedRefreshToken)).isEqualTo(member.id)
        assertThat(tokenProvider.isRefreshToken(response.path<String>("data.accessToken"))).isFalse()
        assertUsableAccessToken(response.path("data.accessToken"), member)
    }

    @Test
    @DisplayName("리프레시 토큰으로 액세스 토큰 재발급 - 유효하지 않은 리프레시 토큰")
    fun `refreshToken - 유효하지 않은 리프레시 토큰으로 요청시 실패한다`() {
        // given
        val invalidRefreshToken = "invalid.refresh.token"
        val request = RefreshTokenRequest(refreshToken = invalidRefreshToken)

        // when & then
        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/auth/refresh")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.INVALID_TOKEN.code))
    }

    @Test
    @DisplayName("리프레시 토큰으로 액세스 토큰 재발급 - 액세스 토큰으로 요청시 실패")
    fun `refreshToken - 액세스 토큰으로 리프레시 요청시 실패한다`() {
        // given
        val role = roleJpaRepository.save(RoleJpaEntity(name = "일반 덕후", description = "테스트용 칭호"))
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid2",
                socialId = "member2",
                provider = SocialProvider.GOOGLE,
                email = "member2@example.com",
                nickname = "Member2",
                role = role,
                profileImage = ""
            )
        )

        // 액세스 토큰 생성 (리프레시 토큰이 아님)
        val accessToken = tokenProvider.generateAccessToken(member.id, member.email)
        val request = RefreshTokenRequest(refreshToken = accessToken)

        // when & then
        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/auth/refresh")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.INVALID_TOKEN.code))
    }

    @Test
    @DisplayName("리프레시 토큰으로 액세스 토큰 재발급 - 서버 키로 서명한 만료 리프레시 토큰")
    fun `refreshToken - 서버 키로 서명한 만료 리프레시 토큰으로 요청하면 AU202로 실패한다`() {
        val member = createMember("expiredrefresh")
        val request = RefreshTokenRequest(refreshToken = jwtTestTokens.expiredRefresh(member.id))

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/auth/refresh")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.INVALID_TOKEN.code))
    }

    @Test
    @DisplayName("리프레시 토큰으로 액세스 토큰 재발급 - 존재하지 않는 회원")
    fun `refreshToken - 존재하지 않는 회원의 리프레시 토큰으로 요청시 실패한다`() {
        // given
        // 토큰 생성 후 회원 삭제 시나리오
        val role = roleJpaRepository.save(RoleJpaEntity(name = "일반 덕후", description = "테스트용 칭호"))
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "testmemberid3",
                socialId = "member_to_delete",
                provider = SocialProvider.GOOGLE,
                email = "delete@example.com",
                nickname = "ToDelete",
                role = role,
                profileImage = ""
            )
        )

        val refreshToken = tokenProvider.generateRefreshToken(member.id)
        memberJpaRepository.delete(member) // 회원 삭제

        val request = RefreshTokenRequest(refreshToken = refreshToken)

        // when & then
        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/auth/refresh")
            .then()
            .statusCode(404)
            .body("code", equalTo(MemberErrorCode.MEMBER_NOT_FOUND.code))
    }

    @Test
    @DisplayName("로그아웃 - 정상 케이스")
    fun `logout - 인증된 사용자가 로그아웃한다`() {
        val member = memberJpaRepository.save(
            MemberJpaEntity(
                memberId = "logoutuser",
                socialId = "logout1",
                provider = SocialProvider.GOOGLE,
                email = "logout@example.com",
                nickname = "로그아웃유저",
                role = null,
                profileImage = ""
            )
        )
        val authHeader = getBearerToken(member.id)
        val request = LogoutRequest(deviceId = "device-123")

        RestAssured.given()
            .header("Authorization", authHeader)
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/auth/logout")
            .then()
            .statusCode(200)
            .body("message", equalTo("로그아웃 되었습니다"))
    }

    @Test
    @DisplayName("로그아웃 - 요청 회원의 해당 기기 FCM 토큰만 삭제")
    fun `logout - 요청 회원의 그 deviceId 토큰만 지우고 다른 회원의 같은 deviceId 토큰과 본인의 다른 기기 토큰은 남긴다`() {
        val member = createMember("logoutowner")
        val otherMember = createMember("logoutother")
        val loggedOutDevice = saveFcmToken(member, "owner-token-123", "device-123")
        val ownOtherDevice = saveFcmToken(member, "owner-token-456", "device-456")
        val otherSameDevice = saveFcmToken(otherMember, "other-token-123", "device-123")

        postLogout(getBearerToken(member.id), "device-123")
            .statusCode(200)
            .body("message", equalTo("로그아웃 되었습니다"))

        assertThat(fcmTokenJpaRepository.findById(loggedOutDevice.id!!)).isEmpty()
        assertThat(fcmTokenIdsOf(member)).containsExactly(ownOtherDevice.id)
        assertThat(fcmTokenIdsOf(otherMember)).containsExactly(otherSameDevice.id)
    }

    @Test
    @DisplayName("로그아웃 - 만료된 액세스 토큰")
    fun `logout - 만료된 액세스 토큰이면 401 AU201이고 그 기기의 FCM 토큰은 남는다`() {
        val member = createMember("expiredlogout")
        val fcmToken = saveFcmToken(member, "expired-owner-token", "device-123")

        postLogout(JwtTestTokens.bearer(jwtTestTokens.expiredAccess(member.id)), "device-123")
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(fcmTokenIdsOf(member)).containsExactly(fcmToken.id)
    }

    @Test
    @DisplayName("로그아웃 - 인증되지 않은 사용자")
    fun `logout - 인증되지 않은 사용자는 로그아웃할 수 없다`() {
        val request = LogoutRequest(deviceId = "device-123")

        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/auth/logout")
            .then()
            .statusCode(401)
            .body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @Test
    @DisplayName("모바일 로그인 - Google accessToken 누락")
    fun `mobileLogin - Google 로그인 시 accessToken이 없으면 실패`() {
        postMobileLogin(mapOf("provider" to "GOOGLE", "accessToken" to null))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(memberJpaRepository.findAll()).isEmpty()
    }

    @Test
    @DisplayName("모바일 로그인 - Apple idToken 누락")
    fun `mobileLogin - Apple 로그인 시 idToken이 없으면 실패`() {
        postMobileLogin(mapOf("provider" to "APPLE", "idToken" to null))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(memberJpaRepository.findAll()).isEmpty()
    }

    @Test
    @DisplayName("모바일 로그인 - 잘못된 provider 값")
    fun `mobileLogin - 잘못된 provider 값으로 실패`() {
        postMobileLogin(mapOf("provider" to "INVALID_PROVIDER", "accessToken" to "token"))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))

        assertThat(memberJpaRepository.findAll()).isEmpty()
    }

    @Test
    @DisplayName("모바일 로그인 - EMAIL 제공자")
    fun `mobileLogin - EMAIL 제공자로 요청하면 AU102로 실패`() {
        postMobileLogin(mapOf("provider" to "EMAIL", "accessToken" to "token"))
            .statusCode(400)
            .body("code", equalTo(AuthErrorCode.MOBILE_LOGIN_NOT_SUPPORTED.code))

        assertThat(memberJpaRepository.findAll()).isEmpty()
    }

    private fun assertUsableAccessToken(accessToken: String, member: MemberJpaEntity) {
        assertThat(tokenProvider.isAccessToken(accessToken)).isTrue()
        assertThat(tokenProvider.getMemberIdFromToken(accessToken)).isEqualTo(member.id)
        assertThat(tokenProvider.getEmailFromToken(accessToken)).isEqualTo(member.email)
        RestAssured.given()
            .header("Authorization", JwtTestTokens.bearer(accessToken))
            .`when`()
            .get("/api/v1/members/me")
            .then()
            .statusCode(200)
            .body("data.memberId", equalTo(member.memberId))
    }

    private fun createMember(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = memberId)

    private fun saveFcmToken(member: MemberJpaEntity, token: String, deviceId: String): FcmTokenJpaEntity =
        fcmTokenJpaRepository.save(FcmTokenJpaEntity(member = member, token = token, deviceId = deviceId))

    private fun fcmTokenIdsOf(member: MemberJpaEntity): List<Long?> =
        fcmTokenJpaRepository.findAllByMemberId(member.id).map { it.id }

    private fun postLogout(authorization: String, deviceId: String): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", authorization)
            .contentType(ContentType.JSON)
            .body(LogoutRequest(deviceId = deviceId))
            .`when`()
            .post("/api/v1/auth/logout")
            .then()

    private fun postMobileLogin(request: Map<String, String?>): ValidatableResponse =
        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(request)
            .`when`()
            .post("/api/v1/auth/mobile/login")
            .then()
}
