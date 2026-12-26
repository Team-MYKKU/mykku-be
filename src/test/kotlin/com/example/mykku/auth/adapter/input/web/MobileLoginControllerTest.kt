package com.example.mykku.auth.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.auth.adapter.output.oauth.client.AppleOauthClient
import com.example.mykku.auth.adapter.output.oauth.client.GoogleOauthClient
import com.example.mykku.auth.adapter.output.oauth.client.KakaoOauthClient
import com.example.mykku.auth.adapter.output.oauth.client.NaverOauthClient
import com.example.mykku.auth.application.port.output.TokenProvider
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.role.adapter.output.persistence.repository.MemberRoleJpaRepository
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.JwtTestTokens
import io.jsonwebtoken.Jwts
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withRawStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.io.IOException
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import java.util.Date

@DisplayName("모바일 소셜 로그인 실경로 통합 테스트")
class MobileLoginControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var restClient: RestClient

    @Autowired
    private lateinit var googleOauthClient: GoogleOauthClient

    @Autowired
    private lateinit var kakaoOauthClient: KakaoOauthClient

    @Autowired
    private lateinit var naverOauthClient: NaverOauthClient

    @Autowired
    private lateinit var appleOauthClient: AppleOauthClient

    @Autowired
    private lateinit var tokenProvider: TokenProvider

    @Autowired
    private lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

    @Autowired
    private lateinit var memberRoleJpaRepository: MemberRoleJpaRepository

    private lateinit var server: MockRestServiceServer

    @BeforeEach
    fun bindOauthClientsToMockServer() {
        val builder = restClient.mutate()
        server = MockRestServiceServer.bindTo(builder).build()
        replaceRestClient(builder.build())
        resetAppleKeyCache()
    }

    @AfterEach
    fun restoreOauthClients() {
        try {
            server.verify()
        } finally {
            replaceRestClient(restClient)
            resetAppleKeyCache()
        }
    }

    @Test
    fun `Google 신규 회원은 가입되고 isExistingUser false와 이번 Google 응답의 이메일·picture로 응답한다`() {
        val bystander = createBystander()
        expectUserInfo(SocialProvider.GOOGLE, googleUser("google-new", "new@gmail.com", GOOGLE_PICTURE))

        val response = login(SocialProvider.GOOGLE, ACCESS_TOKEN)
            .expectLogin(LoginExpectation("new@gmail.com", GOOGLE_PICTURE, isExistingUser = false))

        val created = savedMember(SocialProvider.GOOGLE, "google-new")
        assertNewSocialMember(created, "new@gmail.com", GOOGLE_PICTURE)
        response.assertTokensBelongTo(created.id, "new@gmail.com")
        assertThat(memberIds()).containsExactlyInAnyOrder(bystander.id, created.id)
    }

    @Test
    fun `Google 응답에 picture가 없으면 신규 회원 profileImage는 빈 문자열이다`() {
        expectUserInfo(SocialProvider.GOOGLE, googleUser("google-nopicture", "nopicture@gmail.com", picture = null))

        login(SocialProvider.GOOGLE, ACCESS_TOKEN)
            .expectLogin(LoginExpectation("nopicture@gmail.com", "", isExistingUser = false))

        assertNewSocialMember(savedMember(SocialProvider.GOOGLE, "google-nopicture"), "nopicture@gmail.com", "")
    }

    @Test
    fun `Google 기존 회원은 저장된 프로필과 이번 Google 응답 이메일로 응답하고 회원 행을 늘리지 않는다`() {
        val existing = createAndSaveMember(
            memberId = "googleuser", nickname = "구글유저", email = "stored@example.com",
            socialId = "google-existing", profileImage = STORED_IMAGE
        )
        val other = createAndSaveMember(memberId = "otheruser", email = "other@example.com", socialId = "google-other")
        expectUserInfo(SocialProvider.GOOGLE, googleUser("google-existing", "fresh@gmail.com", GOOGLE_PICTURE))

        val response = login(SocialProvider.GOOGLE, ACCESS_TOKEN).expectLogin(completeExistingGoogleUser())

        response.assertTokensBelongTo(existing.id, "fresh@gmail.com")
        assertThat(memberIds()).containsExactlyInAnyOrder(existing.id, other.id)
        val stored = memberJpaRepository.findById(existing.id).get()
        assertThat(listOf(stored.email, stored.profileImage)).containsExactly("stored@example.com", STORED_IMAGE)
    }

    @Test
    fun `신규 회원 로그인은 첫 만남 칭호를 지급하고 같은 계정으로 다시 로그인하면 기존 회원으로 응답하며 다시 지급하지 않는다`() {
        val firstMeeting = saveFirstMeetingRole()
        val oauthUser = googleUser("google-again", "again@gmail.com", GOOGLE_PICTURE)
        expectUserInfo(SocialProvider.GOOGLE, oauthUser, ExpectedCount.times(2))

        login(SocialProvider.GOOGLE, ACCESS_TOKEN)
            .expectLogin(LoginExpectation("again@gmail.com", GOOGLE_PICTURE, isExistingUser = false))
        login(SocialProvider.GOOGLE, ACCESS_TOKEN)
            .expectLogin(LoginExpectation("again@gmail.com", GOOGLE_PICTURE, isExistingUser = true))

        val member = savedMember(SocialProvider.GOOGLE, "google-again")
        assertThat(memberIds()).containsExactly(member.id)
        assertFirstMeetingAwardedOnce(member.id, firstMeeting)
    }

    @Test
    fun `이미 가입된 회원의 로그인은 첫 만남 칭호와 FIRST_LOGIN 활동 횟수를 남기지 않는다`() {
        saveFirstMeetingRole()
        val existing = createAndSaveMember(email = "existing@example.com", socialId = "google-existing")
        expectUserInfo(SocialProvider.GOOGLE, googleUser("google-existing", "existing@gmail.com", picture = null))

        login(SocialProvider.GOOGLE, ACCESS_TOKEN).statusCode(200).body("data.isExistingUser", equalTo(true))

        assertThat(firstLoginCount(existing.id)).isNull()
        assertThat(memberRoleJpaRepository.findByMemberIdWithRole(existing.id)).isEmpty()
        assertThat(memberJpaRepository.findById(existing.id).get().role).isNull()
    }

    @Test
    fun `Kakao 계정 이메일이 없으면 kakao_아이디 형식의 kakao 대체 이메일로 가입한다`() {
        expectUserInfo(SocialProvider.KAKAO, kakaoUser(3001L, properties = null, account = mapOf("has_email" to false)))

        login(SocialProvider.KAKAO, ACCESS_TOKEN)
            .expectLogin(LoginExpectation("kakao_3001@kakao.com", "", isExistingUser = false))

        assertNewSocialMember(savedMember(SocialProvider.KAKAO, "3001"), "kakao_3001@kakao.com", "")
    }

    @ParameterizedTest(name = "Kakao 프로필 이미지 - {0}")
    @MethodSource("kakaoProfileImages")
    fun `Kakao 프로필 이미지는 properties, kakao_account profile, 빈 문자열 순서로 고른다`(
        case: String,
        properties: Map<String, Any>?,
        account: Map<String, Any>?,
        expected: String
    ) {
        expectUserInfo(SocialProvider.KAKAO, kakaoUser(3002L, properties, account))

        login(SocialProvider.KAKAO, ACCESS_TOKEN).statusCode(200).body("data.member.profileImage", equalTo(expected))

        assertThat(savedMember(SocialProvider.KAKAO, "3002").profileImage).isEqualTo(expected)
    }

    @Test
    fun `Naver 응답에 이메일이 없으면 naver_아이디 형식의 naver 대체 이메일과 응답의 프로필 이미지로 가입한다`() {
        val response = mapOf("id" to "naver-4001", "nickname" to "네이버", "profile_image" to NAVER_IMAGE)
        expectUserInfo(SocialProvider.NAVER, naverUser("00", response))

        login(SocialProvider.NAVER, ACCESS_TOKEN)
            .expectLogin(LoginExpectation("naver_naver-4001@naver.com", NAVER_IMAGE, isExistingUser = false))

        val created = savedMember(SocialProvider.NAVER, "naver-4001")
        assertNewSocialMember(created, "naver_naver-4001@naver.com", NAVER_IMAGE)
    }

    @ParameterizedTest(name = "{0} 응답 이메일 {2}로 신규 가입")
    @MethodSource("socialAccountsWithEmail")
    fun `Kakao·Naver 응답에 이메일이 있으면 대체 이메일이 아니라 그 이메일로 가입하고 응답한다`(
        provider: SocialProvider,
        socialId: String,
        email: String,
        profileImage: String
    ) {
        val token = expectOauthLogin(provider, socialId, email)

        val response = login(provider, token).expectLogin(LoginExpectation(email, profileImage, isExistingUser = false))

        val created = savedMember(provider, socialId)
        assertNewSocialMember(created, email, profileImage)
        response.assertTokensBelongTo(created.id, email)
    }

    @Test
    fun `Naver resultcode가 00이 아니면 사용자 정보가 있어도 400 AU101이고 회원을 만들지 않는다`() {
        val bystander = createBystander()
        expectUserInfo(SocialProvider.NAVER, naverUser("024", mapOf("id" to "naver-4002")))

        login(SocialProvider.NAVER, ACCESS_TOKEN).expectError(400, AuthErrorCode.OAUTH_USER_INFO_FAILED)

        assertThat(memberIds()).containsExactly(bystander.id)
    }

    @Test
    fun `Apple 신규 회원은 idToken 이메일과 빈 프로필 이미지로 가입하고 회원 PK의 토큰을 받는다`() {
        expectJwks(appleJwks())

        val response = login(SocialProvider.APPLE, appleIdToken(sub = "apple-sub-1", email = APPLE_EMAIL))
            .expectLogin(LoginExpectation(APPLE_EMAIL, "", isExistingUser = false))

        val created = savedMember(SocialProvider.APPLE, "apple-sub-1")
        assertNewSocialMember(created, APPLE_EMAIL, "")
        response.assertTokensBelongTo(created.id, APPLE_EMAIL)
    }

    @Test
    fun `Google 요청에 idToken을 함께 보내도 accessToken으로만 사용자 정보를 받는다`() {
        expectUserInfo(SocialProvider.GOOGLE, googleUser("google-both", "both@gmail.com", GOOGLE_PICTURE))

        val response =
            loginWithBothTokens(SocialProvider.GOOGLE, accessToken = ACCESS_TOKEN, idToken = "ignored-id-token")
                .expectLogin(LoginExpectation("both@gmail.com", GOOGLE_PICTURE, isExistingUser = false))

        response.assertTokensBelongTo(savedMember(SocialProvider.GOOGLE, "google-both").id, "both@gmail.com")
    }

    @Test
    fun `Apple 요청에 accessToken을 함께 보내도 idToken으로만 검증한다`() {
        expectJwks(appleJwks())

        val response = loginWithBothTokens(
            SocialProvider.APPLE,
            accessToken = "ignored-access-token",
            idToken = appleIdToken(sub = "apple-sub-both", email = APPLE_EMAIL)
        ).expectLogin(LoginExpectation(APPLE_EMAIL, "", isExistingUser = false))

        response.assertTokensBelongTo(savedMember(SocialProvider.APPLE, "apple-sub-both").id, APPLE_EMAIL)
    }

    @Test
    fun `Apple idToken에 email 클레임이 없으면 apple_sub 형식의 privaterelay 대체 이메일로 가입한다`() {
        expectJwks(appleJwks())
        val fallbackEmail = "apple_apple-sub-2@privaterelay.appleid.com"

        login(SocialProvider.APPLE, appleIdToken(sub = "apple-sub-2", email = null))
            .expectLogin(LoginExpectation(fallbackEmail, "", isExistingUser = false))

        assertNewSocialMember(savedMember(SocialProvider.APPLE, "apple-sub-2"), fallbackEmail, "")
    }

    @ParameterizedTest(name = "{0} 기존 회원 - 이번 이메일 {2}")
    @MethodSource("nonGoogleSocialAccounts")
    fun `Kakao·Naver·Apple 기존 회원은 저장된 프로필과 이번 제공자 이메일로 응답하고 회원 행을 늘리지 않는다`(
        provider: SocialProvider,
        socialId: String,
        oauthEmail: String
    ) {
        saveFirstMeetingRole()
        val googleMember = createGoogleMemberWithSocialId(socialId)
        val existing = createAndSaveMember(
            memberId = "existinguser", nickname = "기존유저", email = STORED_EMAIL,
            socialId = socialId, provider = provider, profileImage = STORED_IMAGE
        )
        val token = expectOauthLogin(provider, socialId, oauthEmail)

        val response = login(provider, token).expectLogin(completeExistingMember(oauthEmail))

        response.assertTokensBelongTo(existing.id, oauthEmail)
        assertThat(memberIds()).containsExactlyInAnyOrder(googleMember.id, existing.id)
        assertStoredEmailAndImage(existing.id, STORED_EMAIL, STORED_IMAGE)
        assertNoFirstLoginReward(existing.id)
    }

    @ParameterizedTest(name = "{0} socialId {1} - 같은 socialId의 GOOGLE 회원은 쓰지 않음")
    @MethodSource("nonGoogleSocialAccounts")
    fun `같은 socialId의 Google 회원만 있으면 Kakao·Naver·Apple 로그인은 그 회원을 쓰지 않고 새 회원으로 가입한다`(
        provider: SocialProvider,
        socialId: String,
        oauthEmail: String
    ) {
        val googleMember = createGoogleMemberWithSocialId(socialId)
        val token = expectOauthLogin(provider, socialId, oauthEmail)

        val response = login(provider, token).statusCode(200).body("data.isExistingUser", equalTo(false))

        val created = savedMember(provider, socialId)
        response.assertTokensBelongTo(created.id, oauthEmail)
        assertThat(memberIds()).containsExactlyInAnyOrder(googleMember.id, created.id)
        assertThat(created.provider).isEqualTo(provider)
        assertStoredEmailAndImage(googleMember.id, GOOGLE_MEMBER_EMAIL, GOOGLE_PICTURE)
    }

    @ParameterizedTest(name = "{0} 응답 {1} -> {3}")
    @MethodSource("providerFailures")
    fun `Google·Kakao·Naver 오류 응답은 401 AU203, 403 AU204, 그 밖의 4xx 400 AU101, 5xx 503 AU402로 거부된다`(
        provider: SocialProvider,
        status: Int,
        expectedStatus: Int,
        expected: AuthErrorCode
    ) {
        val bystander = createBystander()
        expectUserInfo(provider, withRawStatus(status))

        login(provider, ACCESS_TOKEN).expectError(expectedStatus, expected)

        assertThat(memberIds()).containsExactly(bystander.id)
    }

    @ParameterizedTest(name = "현재 동작 - {0} 연결 실패 -> OAUTH_USER_INFO_FAILED")
    @EnumSource(value = SocialProvider::class, names = ["GOOGLE", "KAKAO", "NAVER"])
    fun `현재 동작 - Google·Kakao·Naver 연결 실패는 503 AU401이 아니라 400 AU101이고 회원을 만들지 않는다`(provider: SocialProvider) {
        val bystander = createBystander()
        expectUserInfo(provider, withException(IOException("connection refused")))

        login(provider, ACCESS_TOKEN).expectError(400, AuthErrorCode.OAUTH_USER_INFO_FAILED)

        assertThat(memberIds()).containsExactly(bystander.id)
    }

    @ParameterizedTest(name = "현재 동작 - Apple {0}")
    @MethodSource("appleRejections")
    fun `현재 동작 - Apple idToken 검증 실패는 지금 매핑대로 거부되고 회원을 만들지 않는다`(
        case: String,
        idToken: String,
        jwks: ResponseCreator?,
        expectedStatus: Int,
        expected: AuthErrorCode
    ) {
        val bystander = createBystander()
        expectJwksOrNone(jwks)

        login(SocialProvider.APPLE, idToken).expectError(expectedStatus, expected)

        assertThat(memberIds()).containsExactly(bystander.id)
    }

    @Test
    fun `현재 동작 - Apple idToken의 kid가 JWKS에 없으면 401 AU203이 아니라 503 AU402이고 회원을 만들지 않는다`() {
        val bystander = createBystander()
        expectJwks(appleJwks())

        login(SocialProvider.APPLE, appleIdToken(sub = "apple-sub-3", kid = "apple-kid-unknown"))
            .expectError(503, AuthErrorCode.OAUTH_SERVER_ERROR)

        assertThat(memberIds()).containsExactly(bystander.id)
    }

    @Test
    fun `같은 provider와 socialId의 두 번째 회원 행은 V49 UNIQUE가 막고 로그인은 남은 한 행으로 200 기존 회원이다 (BUG-01)`() {
        val first = createAndSaveMember(memberId = null, email = "duplicate1@example.com", socialId = DUPLICATE_ID)
        assertThrows<DataIntegrityViolationException> {
            createAndSaveMember(memberId = null, email = "duplicate2@example.com", socialId = DUPLICATE_ID)
        }
        expectUserInfo(SocialProvider.GOOGLE, googleUser(DUPLICATE_ID, "duplicate@gmail.com", picture = null))

        val accessToken = login(SocialProvider.GOOGLE, ACCESS_TOKEN).statusCode(200)
            .body("data.isExistingUser", equalTo(true))
            .extract().path<String>("data.accessToken")

        assertThat(tokenProvider.getMemberIdFromToken(accessToken)).isEqualTo(first.id)
        assertThat(memberIds()).containsExactly(first.id)
        assertThat(firstLoginCount(first.id)).isNull()
    }

    private fun replaceRestClient(client: RestClient) {
        listOf(googleOauthClient, kakaoOauthClient, naverOauthClient, appleOauthClient)
            .forEach { ReflectionTestUtils.setField(it, "restClient", client) }
    }

    private fun resetAppleKeyCache() {
        (ReflectionTestUtils.getField(appleOauthClient, "cachedAppleKeys") as MutableMap<*, *>).clear()
        ReflectionTestUtils.setField(appleOauthClient, "cacheTimestamp", null)
    }

    private fun login(provider: SocialProvider, token: String): ValidatableResponse {
        val tokenField = if (provider == SocialProvider.APPLE) "idToken" else "accessToken"
        return RestAssured.given()
            .contentType(ContentType.JSON)
            .body(mapOf("provider" to provider.name, tokenField to token))
            .`when`()
            .post("/api/v1/auth/mobile/login")
            .then()
    }

    private fun loginWithBothTokens(
        provider: SocialProvider,
        accessToken: String,
        idToken: String
    ): ValidatableResponse =
        RestAssured.given()
            .contentType(ContentType.JSON)
            .body(mapOf("provider" to provider.name, "accessToken" to accessToken, "idToken" to idToken))
            .`when`()
            .post("/api/v1/auth/mobile/login")
            .then()

    private fun ValidatableResponse.expectLogin(expected: LoginExpectation): ValidatableResponse =
        statusCode(200)
            .body("message", equalTo("로그인 성공"))
            .body("data.tokenType", equalTo("Bearer"))
            .body("data.accessTokenExpiresIn", equalTo(ACCESS_TOKEN_EXPIRES_IN))
            .body("data.refreshTokenExpiresIn", equalTo(REFRESH_TOKEN_EXPIRES_IN))
            .body("data.member.memberId", equalTo(expected.memberId))
            .body("data.member.email", equalTo(expected.email))
            .body("data.member.nickname", equalTo(expected.nickname))
            .body("data.member.profileImage", equalTo(expected.profileImage))
            .body("data.isExistingUser", equalTo(expected.isExistingUser))
            .body("data.isProfileComplete", equalTo(expected.isProfileComplete))

    private fun ValidatableResponse.expectError(status: Int, errorCode: DomainErrorCode): ValidatableResponse =
        statusCode(status).body("code", equalTo(errorCode.code))

    private fun ValidatableResponse.assertTokensBelongTo(memberPk: Long, oauthEmail: String) {
        val accessToken = extract().path<String>("data.accessToken")
        val refreshToken = extract().path<String>("data.refreshToken")
        assertThat(tokenProvider.isAccessToken(accessToken)).isTrue()
        assertThat(tokenProvider.isRefreshToken(refreshToken)).isTrue()
        assertThat(tokenProvider.getMemberIdFromToken(accessToken)).isEqualTo(memberPk)
        assertThat(tokenProvider.getMemberIdFromToken(refreshToken)).isEqualTo(memberPk)
        assertThat(JwtTestTokens.emailClaimOf(accessToken)).isEqualTo(oauthEmail)
    }

    private fun completeExistingGoogleUser(): LoginExpectation = LoginExpectation(
        email = "fresh@gmail.com",
        profileImage = STORED_IMAGE,
        isExistingUser = true,
        memberId = "googleuser",
        nickname = "구글유저",
        isProfileComplete = true
    )

    private fun completeExistingMember(email: String): LoginExpectation = LoginExpectation(
        email = email,
        profileImage = STORED_IMAGE,
        isExistingUser = true,
        memberId = "existinguser",
        nickname = "기존유저",
        isProfileComplete = true
    )

    private fun expectOauthLogin(provider: SocialProvider, socialId: String, email: String): String {
        if (provider == SocialProvider.APPLE) {
            expectJwks(appleJwks())
            return appleIdToken(sub = socialId, email = email)
        }
        expectUserInfo(provider, userInfoWithEmail(provider, socialId, email))
        return ACCESS_TOKEN
    }

    private fun userInfoWithEmail(provider: SocialProvider, socialId: String, email: String): ResponseCreator =
        when (provider) {
            SocialProvider.KAKAO -> kakaoUser(
                socialId.toLong(),
                properties = mapOf("profile_image" to KAKAO_PROPERTIES_IMAGE),
                account = mapOf("has_email" to true, "email" to email)
            )
            SocialProvider.NAVER -> naverUser(
                "00",
                mapOf("id" to socialId, "email" to email, "profile_image" to NAVER_IMAGE)
            )
            else -> throw IllegalArgumentException(provider.name)
        }

    private fun expectUserInfo(
        provider: SocialProvider,
        response: ResponseCreator,
        count: ExpectedCount = ExpectedCount.once()
    ) {
        server.expect(count, requestTo(USER_INFO_URLS.getValue(provider)))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer $ACCESS_TOKEN"))
            .andRespond(response)
    }

    private fun expectJwks(response: ResponseCreator) {
        server.expect(ExpectedCount.once(), requestTo(APPLE_KEYS_URL))
            .andExpect(method(HttpMethod.GET))
            .andRespond(response)
    }

    private fun expectJwksOrNone(response: ResponseCreator?) {
        if (response == null) {
            server.expect(ExpectedCount.never(), requestTo(APPLE_KEYS_URL))
            return
        }
        expectJwks(response)
    }

    private fun googleUser(id: String, email: String, picture: String?): ResponseCreator {
        val body = mutableMapOf<String, Any>("id" to id, "email" to email, "verified_email" to true, "name" to "구글")
        picture?.let { body["picture"] = it }
        return json(body)
    }

    private fun kakaoUser(id: Long, properties: Map<String, Any>?, account: Map<String, Any>?): ResponseCreator {
        val body = mutableMapOf<String, Any>("id" to id, "connected_at" to "2026-11-28T00:00:00Z")
        properties?.let { body["properties"] = it }
        account?.let { body["kakao_account"] = it }
        return json(body)
    }

    private fun naverUser(resultCode: String, response: Map<String, Any>): ResponseCreator =
        json(mapOf("resultcode" to resultCode, "message" to "success", "response" to response))

    private fun json(body: Map<String, Any>): ResponseCreator =
        withSuccess(MAPPER.writeValueAsString(body), MediaType.APPLICATION_JSON)

    private fun createBystander(): MemberJpaEntity =
        createAndSaveMember(memberId = "bystander", email = "bystander@example.com", socialId = "bystander-social")

    private fun createGoogleMemberWithSocialId(socialId: String): MemberJpaEntity = createAndSaveMember(
        memberId = "googlemember", email = GOOGLE_MEMBER_EMAIL, socialId = socialId, profileImage = GOOGLE_PICTURE
    )

    private fun saveFirstMeetingRole(): RoleJpaEntity =
        roleJpaRepository.save(RoleJpaEntity(name = TitleThreshold.FIRST_MEETING.roleName, description = "첫 로그인"))

    private fun memberIds(): List<Long> = memberJpaRepository.findAll().map { it.id }

    private fun savedMember(provider: SocialProvider, socialId: String): MemberJpaEntity {
        val member = memberJpaRepository.findByProviderAndSocialId(provider, socialId)
        assertThat(member).isNotNull()
        return member!!
    }

    private fun assertNewSocialMember(member: MemberJpaEntity, email: String, profileImage: String) {
        assertThat(listOf(member.email, member.profileImage)).containsExactly(email, profileImage)
        assertThat(listOf(member.memberId, member.nickname, member.password)).containsOnlyNulls()
        assertThat(member.emailVerified).isTrue()
        assertThat(firstLoginCount(member.id)).isEqualTo(1L)
    }

    private fun assertStoredEmailAndImage(memberPk: Long, email: String, profileImage: String) {
        val stored = memberJpaRepository.findById(memberPk).get()
        assertThat(listOf(stored.email, stored.profileImage)).containsExactly(email, profileImage)
    }

    private fun assertNoFirstLoginReward(memberPk: Long) {
        assertThat(firstLoginCount(memberPk)).isNull()
        assertThat(memberRoleJpaRepository.findByMemberIdWithRole(memberPk)).isEmpty()
        assertThat(memberJpaRepository.findById(memberPk).get().role).isNull()
    }

    private fun assertFirstMeetingAwardedOnce(memberPk: Long, firstMeeting: RoleJpaEntity) {
        assertThat(firstLoginCount(memberPk)).isEqualTo(1L)
        assertThat(memberRoleJpaRepository.findByMemberIdWithRole(memberPk).map { it.role.id })
            .containsExactly(firstMeeting.id)
        assertThat(memberJpaRepository.findById(memberPk).get().role?.id).isEqualTo(firstMeeting.id)
    }

    private fun firstLoginCount(memberPk: Long): Long? =
        memberActivityCountJpaRepository.findByMemberIdAndActivityType(memberPk, ActivityType.FIRST_LOGIN)?.count

    private data class LoginExpectation(
        val email: String,
        val profileImage: String,
        val isExistingUser: Boolean,
        val memberId: String? = null,
        val nickname: String? = null,
        val isProfileComplete: Boolean = false
    )

    companion object {
        private const val ACCESS_TOKEN = "provider-access-token"
        private const val ACCESS_TOKEN_EXPIRES_IN = 86400000
        private const val REFRESH_TOKEN_EXPIRES_IN = 1209600000
        private const val GOOGLE_PICTURE = "https://lh3.googleusercontent.com/google-new.png"
        private const val STORED_IMAGE = "https://cdn.example.com/stored-profile.png"
        private const val STORED_EMAIL = "stored@example.com"
        private const val GOOGLE_MEMBER_EMAIL = "google-member@example.com"
        private const val KAKAO_EMAIL = "kakao-user@daum.net"
        private const val NAVER_EMAIL = "naver-user@naver.com"
        private const val KAKAO_PROPERTIES_IMAGE = "https://k.kakaocdn.net/properties.png"
        private const val KAKAO_ACCOUNT_IMAGE = "https://k.kakaocdn.net/account.png"
        private const val NAVER_IMAGE = "https://phinf.pstatic.net/naver-4001.png"
        private const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        private const val APPLE_ISSUER = "https://appleid.apple.com"
        private const val APPLE_KID = "apple-kid-1"
        private const val APPLE_EMAIL = "apple-user@privaterelay.appleid.com"
        private const val DUPLICATE_ID = "google-duplicate"
        private val MAPPER = Jackson2Mappers.KOTLIN
        private val APPLE_KEY: KeyPair = rsaKeyPair()
        private val OTHER_APPLE_KEY: KeyPair = rsaKeyPair()
        private val USER_INFO_URLS = mapOf(
            SocialProvider.GOOGLE to "https://www.googleapis.com/oauth2/v2/userinfo",
            SocialProvider.KAKAO to "https://kapi.kakao.com/v2/user/me",
            SocialProvider.NAVER to "https://openapi.naver.com/v1/nid/me"
        )
        private val PROVIDER_FAILURES = listOf(
            Triple(401, 401, AuthErrorCode.OAUTH_INVALID_TOKEN),
            Triple(403, 403, AuthErrorCode.OAUTH_ACCESS_DENIED),
            Triple(400, 400, AuthErrorCode.OAUTH_USER_INFO_FAILED),
            Triple(404, 400, AuthErrorCode.OAUTH_USER_INFO_FAILED),
            Triple(500, 503, AuthErrorCode.OAUTH_SERVER_ERROR),
            Triple(503, 503, AuthErrorCode.OAUTH_SERVER_ERROR)
        )

        @JvmStatic
        fun providerFailures(): List<Arguments> = USER_INFO_URLS.keys.flatMap { provider ->
            PROVIDER_FAILURES.map { (status, httpStatus, code) -> Arguments.of(provider, status, httpStatus, code) }
        }

        @JvmStatic
        fun socialAccountsWithEmail(): List<Arguments> = listOf(
            Arguments.of(SocialProvider.KAKAO, "3003", KAKAO_EMAIL, KAKAO_PROPERTIES_IMAGE),
            Arguments.of(SocialProvider.NAVER, "naver-4003", NAVER_EMAIL, NAVER_IMAGE)
        )

        @JvmStatic
        fun nonGoogleSocialAccounts(): List<Arguments> = listOf(
            Arguments.of(SocialProvider.KAKAO, "3101", KAKAO_EMAIL),
            Arguments.of(SocialProvider.NAVER, "naver-4101", NAVER_EMAIL),
            Arguments.of(SocialProvider.APPLE, "apple-sub-11", APPLE_EMAIL)
        )

        @JvmStatic
        fun kakaoProfileImages(): List<Arguments> = listOf(
            Arguments.of(
                "properties profile_image가 있으면 그 값",
                mapOf("profile_image" to KAKAO_PROPERTIES_IMAGE),
                kakaoAccount(KAKAO_ACCOUNT_IMAGE),
                KAKAO_PROPERTIES_IMAGE
            ),
            Arguments.of(
                "properties에 없으면 kakao_account profile_image_url",
                mapOf("nickname" to "카카오"),
                kakaoAccount(KAKAO_ACCOUNT_IMAGE),
                KAKAO_ACCOUNT_IMAGE
            ),
            Arguments.of("둘 다 없으면 빈 문자열", null, null, "")
        )

        @JvmStatic
        fun appleRejections(): List<Arguments> =
            appleInvalidTokenCases() + appleUserInfoFailedCases() + appleServerErrorCases()

        private fun appleInvalidTokenCases(): List<Arguments> = listOf(
            Arguments.of("세 부분이 아닌 idToken 401 AU203", "header.payload", null, 401, AuthErrorCode.OAUTH_INVALID_TOKEN),
            Arguments.of(
                "Apple이 아닌 발급자 401 AU203",
                appleIdToken(sub = "apple-sub-9", issuer = "https://evil.example.com"),
                appleJwks(), 401, AuthErrorCode.OAUTH_INVALID_TOKEN
            )
        )

        private fun appleUserInfoFailedCases(): List<Arguments> = listOf(
            Arguments.of(
                "exp가 지난 idToken 400 AU101",
                appleIdToken(sub = "apple-sub-9", expiresAt = minutesFromNow(-1)),
                appleJwks(), 400, AuthErrorCode.OAUTH_USER_INFO_FAILED
            ),
            Arguments.of(
                "JWKS와 다른 키로 서명한 idToken 400 AU101",
                appleIdToken(sub = "apple-sub-9", signer = OTHER_APPLE_KEY.private),
                appleJwks(), 400, AuthErrorCode.OAUTH_USER_INFO_FAILED
            )
        )

        private fun appleServerErrorCases(): List<Arguments> = listOf(
            Arguments.of(
                "JWKS 조회 503 AU402",
                appleIdToken(sub = "apple-sub-9"),
                withRawStatus(503), 503, AuthErrorCode.OAUTH_SERVER_ERROR
            )
        )

        private fun kakaoAccount(profileImageUrl: String): Map<String, Any> = mapOf(
            "has_email" to false,
            "profile" to mapOf("nickname" to "카카오", "profile_image_url" to profileImageUrl)
        )

        private fun appleIdToken(
            sub: String,
            email: String? = APPLE_EMAIL,
            kid: String = APPLE_KID,
            issuer: String = APPLE_ISSUER,
            expiresAt: Date = minutesFromNow(10),
            signer: PrivateKey = APPLE_KEY.private
        ): String = Jwts.builder()
            .header().keyId(kid).and()
            .issuer(issuer)
            .subject(sub)
            .claim("email", email)
            .expiration(expiresAt)
            .signWith(signer)
            .compact()

        private fun appleJwks(): ResponseCreator {
            val publicKey = APPLE_KEY.public as RSAPublicKey
            val jwk = mapOf(
                "kty" to "RSA",
                "kid" to APPLE_KID,
                "use" to "sig",
                "alg" to "RS256",
                "n" to unsignedBase64Url(publicKey.modulus),
                "e" to unsignedBase64Url(publicKey.publicExponent)
            )
            return withSuccess(MAPPER.writeValueAsString(mapOf("keys" to listOf(jwk))), MediaType.APPLICATION_JSON)
        }

        private fun unsignedBase64Url(value: BigInteger): String {
            val bytes = value.toByteArray()
            val unsigned = if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
            return Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned)
        }

        private fun minutesFromNow(minutes: Long): Date = Date(System.currentTimeMillis() + minutes * 60_000)

        private fun rsaKeyPair(): KeyPair =
            KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    }
}
