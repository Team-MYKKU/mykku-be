package com.example.mykku.auth.adapter.output.oauth.client

import com.example.mykku.auth.adapter.output.oauth.dto.AppleUserInfo
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.auth.exception.AuthException
import com.example.mykku.auth.support.MutableClock
import com.example.mykku.util.Jackson2Mappers
import io.jsonwebtoken.Jwts
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist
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
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.util.Base64
import java.util.Date

@DisplayName("AppleOauthClient idToken 검증과 공개키 캐시 단위 테스트")
class AppleOauthClientTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val client = AppleOauthClient(builder.build(), MAPPER)

    @AfterEach
    fun verifyJwksRequests() {
        server.verify()
    }

    @Test
    fun `서명·발급자·만료가 맞는 idToken은 JWKS 공개키로 검증해 sub와 email을 돌려준다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))

        val result = client.verifyAndGetUserInfo(idToken())

        assertThat(result).isEqualTo(AppleUserInfo(sub = SUB, email = EMAIL))
    }

    @Test
    fun `email 클레임이 없는 idToken은 email을 null로 돌려준다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))

        val result = client.verifyAndGetUserInfo(idToken(email = null))

        assertThat(result).isEqualTo(AppleUserInfo(sub = SUB, email = null))
    }

    @ParameterizedTest(name = "{0} -> OAUTH_INVALID_TOKEN")
    @MethodSource("malformedTokens")
    fun `점으로 나눈 부분이 셋이 아니거나 헤더에 kid가 없으면 JWKS를 부르지 않고 401 AU203이다`(
        case: String,
        token: String
    ) {
        server.expect(ExpectedCount.never(), requestTo(APPLE_KEYS_URL))

        assertRejected(token, AuthErrorCode.OAUTH_INVALID_TOKEN)
    }

    @ParameterizedTest(name = "현재 동작 - {0} -> OAUTH_USER_INFO_FAILED")
    @MethodSource("undecodableHeaders")
    fun `현재 동작 - 헤더를 Base64 URL JSON으로 읽을 수 없으면 JWKS를 부르지 않고 401 AU203이 아니라 400 AU101이다`(
        case: String,
        token: String
    ) {
        server.expect(ExpectedCount.never(), requestTo(APPLE_KEYS_URL))

        assertRejected(token, AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @Test
    fun `발급자가 Apple이 아니면 401 AU203이다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))

        assertRejected(idToken(issuer = "https://evil.example.com"), AuthErrorCode.OAUTH_INVALID_TOKEN)
    }

    @Test
    fun `현재 동작 - 헤더 kid의 JWKS 공개키와 다른 키로 서명했으면 401 AU203이 아니라 400 AU101이다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))

        assertRejected(idToken(signer = OTHER_KEY.private), AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @Test
    fun `현재 동작 - exp가 지난 idToken은 401 AU203이 아니라 400 AU101이다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))

        assertRejected(idToken(expiresAt = minutesFromNow(-1)), AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @Test
    fun `현재 동작 - exp 클레임이 없는 서명 토큰은 만료 검사의 NPE가 일반 예외로 바뀌어 400 AU101이다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))

        assertRejected(idToken(expiresAt = null), AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @Test
    fun `sub 클레임이 없으면 400 AU101이다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))

        assertRejected(idToken(subject = null), AuthErrorCode.OAUTH_USER_INFO_FAILED)
    }

    @Test
    fun `헤더 kid가 JWKS에 없으면 401 AU203이 아니라 503 AU402이고 재조회 간격 안의 다음 요청은 JWKS를 다시 부르지 않는다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))

        repeat(2) { assertRejected(idToken(kid = UNKNOWN_KID), AuthErrorCode.OAUTH_SERVER_ERROR) }
    }

    @ParameterizedTest(name = "현재 동작 - 헤더 kid {0} -> OAUTH_SERVER_ERROR")
    @ValueSource(strings = ["{}", "[]", "[\"$KID\"]"])
    fun `현재 동작 - 헤더 kid가 객체나 배열이면 빈 문자열 kid로 JWKS를 조회해 503 AU402다`(kid: String) {
        expectJwks(jwksOf(KID to SIGNING_KEY))

        assertRejected(withHeader("""{"alg":"RS256","kid":$kid}"""), AuthErrorCode.OAUTH_SERVER_ERROR)
    }

    @ParameterizedTest(name = "JWKS {0} -> OAUTH_SERVER_ERROR")
    @MethodSource("jwksFailures")
    fun `JWKS 조회나 해석이 실패하면 503 AU402다`(case: String, response: ResponseCreator) {
        expectJwks(response)

        assertRejected(idToken(), AuthErrorCode.OAUTH_SERVER_ERROR)
    }

    @Test
    fun `캐시된 kid는 마지막 JWKS 조회 뒤 60분 안이면 JWKS를 다시 부르지 않는다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))
        client.verifyAndGetUserInfo(idToken())

        moveLastJwksFetch(minutesAgo = 59)

        assertThat(client.verifyAndGetUserInfo(idToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `마지막 JWKS 조회 뒤 60분이 지나면 캐시된 kid도 JWKS를 다시 조회한다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY), ExpectedCount.times(2))
        client.verifyAndGetUserInfo(idToken())

        moveLastJwksFetch(minutesAgo = 61)

        assertThat(client.verifyAndGetUserInfo(idToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `캐시에 없는 kid는 60분 안이라도 재조회 간격 30초가 지나면 JWKS를 다시 조회하고 그 뒤 두 kid 모두 다시 부르지 않는다`() {
        val clock = MutableClock(Instant.now())
        val clockedClient = AppleOauthClient(builder.build(), MAPPER, clock = clock)
        expectJwks(jwksOf(KID to SIGNING_KEY))
        expectJwks(jwksOf(KID to SIGNING_KEY, ROTATED_KID to OTHER_KEY))
        clockedClient.verifyAndGetUserInfo(idToken())
        clock.advance(Duration.ofSeconds(30))

        val rotated = clockedClient.verifyAndGetUserInfo(idToken(kid = ROTATED_KID, signer = OTHER_KEY.private))
        val rotatedAgain = clockedClient.verifyAndGetUserInfo(idToken(kid = ROTATED_KID, signer = OTHER_KEY.private))
        val cached = clockedClient.verifyAndGetUserInfo(idToken())

        assertThat(listOf(rotated.sub, rotatedAgain.sub, cached.sub)).containsOnly(SUB)
    }

    @Test
    fun `60분 뒤 다시 받은 JWKS에서 빠진 kid도 G가 지나기 전에는 캐시에 남은 키로 검증한다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))
        expectJwks(jwksOf(ROTATED_KID to OTHER_KEY))
        client.verifyAndGetUserInfo(idToken())

        moveLastJwksFetch(minutesAgo = 61)

        assertThat(client.verifyAndGetUserInfo(idToken()).sub).isEqualTo(SUB)
    }

    @Test
    fun `60분이 지나 다시 조회한 JWKS가 실패하면 캐시된 kid여도 503 AU402다`() {
        expectJwks(jwksOf(KID to SIGNING_KEY))
        expectJwks(withRawStatus(500))
        client.verifyAndGetUserInfo(idToken())

        moveLastJwksFetch(minutesAgo = 61)

        assertRejected(idToken(), AuthErrorCode.OAUTH_SERVER_ERROR)
    }

    private fun withHeader(json: String): String {
        val header = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())
        val signed = idToken()
        return header + signed.substring(signed.indexOf('.'))
    }

    private fun assertRejected(token: String, expected: AuthErrorCode) {
        val exception = assertThrows<AuthException> { client.verifyAndGetUserInfo(token) }
        assertThat(exception.errorCode).isEqualTo(expected)
    }

    private fun expectJwks(response: ResponseCreator, count: ExpectedCount = ExpectedCount.once()) {
        server.expect(count, requestTo(APPLE_KEYS_URL))
            .andExpect(method(HttpMethod.GET))
            .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
            .andRespond(response)
    }

    private fun moveLastJwksFetch(minutesAgo: Long) {
        ReflectionTestUtils.setField(client, "cacheTimestamp", LocalDateTime.now().minusMinutes(minutesAgo))
    }

    companion object {
        private const val APPLE_KEYS_URL = "https://appleid.apple.com/auth/keys"
        private const val APPLE_ISSUER = "https://appleid.apple.com"
        private const val KID = "apple-kid-1"
        private const val ROTATED_KID = "apple-kid-2"
        private const val UNKNOWN_KID = "apple-kid-unknown"
        private const val SUB = "001122.apple-sub.0001"
        private const val EMAIL = "apple-user@privaterelay.appleid.com"
        private val MAPPER = Jackson2Mappers.KOTLIN
        private val SIGNING_KEY: KeyPair = rsaKeyPair()
        private val OTHER_KEY: KeyPair = rsaKeyPair()

        @JvmStatic
        fun malformedTokens(): List<Arguments> = listOf(
            Arguments.of("두 부분", "header.payload"),
            Arguments.of("네 부분", idToken() + ".extra"),
            Arguments.of("헤더에 kid 없음", idToken(kid = null))
        )

        @JvmStatic
        fun undecodableHeaders(): List<Arguments> = listOf(
            Arguments.of("Base64 URL이 아닌 헤더", "!!!." + idToken().substringAfter(".")),
            Arguments.of("JSON이 아닌 헤더", base64Url("not-json".toByteArray()) + "." + idToken().substringAfter("."))
        )

        @JvmStatic
        fun jwksFailures(): List<Arguments> = listOf(
            Arguments.of("400", withRawStatus(400)),
            Arguments.of("404", withRawStatus(404)),
            Arguments.of("500", withRawStatus(500)),
            Arguments.of("503", withRawStatus(503)),
            Arguments.of("연결 실패", withException(IOException("connection reset"))),
            Arguments.of("본문 없음", withSuccess()),
            Arguments.of("JSON이 아닌 본문", withSuccess("not-json", MediaType.APPLICATION_JSON)),
            Arguments.of("keys 없는 본문", withSuccess("{}", MediaType.APPLICATION_JSON))
        )

        private fun idToken(
            kid: String? = KID,
            issuer: String? = APPLE_ISSUER,
            subject: String? = SUB,
            email: String? = EMAIL,
            expiresAt: Date? = minutesFromNow(10),
            signer: PrivateKey = SIGNING_KEY.private
        ): String = Jwts.builder()
            .header().keyId(kid).and()
            .issuer(issuer)
            .subject(subject)
            .claim("email", email)
            .expiration(expiresAt)
            .signWith(signer)
            .compact()

        private fun jwksOf(vararg keys: Pair<String, KeyPair>): ResponseCreator {
            val body = mapOf("keys" to keys.map { (kid, pair) -> jwk(kid, pair.public as RSAPublicKey) })
            return withSuccess(MAPPER.writeValueAsString(body), MediaType.APPLICATION_JSON)
        }

        private fun jwk(kid: String, key: RSAPublicKey): Map<String, String> = mapOf(
            "kty" to "RSA",
            "kid" to kid,
            "use" to "sig",
            "alg" to "RS256",
            "n" to unsignedBase64Url(key.modulus),
            "e" to unsignedBase64Url(key.publicExponent)
        )

        private fun unsignedBase64Url(value: BigInteger): String {
            val bytes = value.toByteArray()
            val unsigned = if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
            return base64Url(unsigned)
        }

        private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        private fun minutesFromNow(minutes: Long): Date = Date(System.currentTimeMillis() + minutes * 60_000)

        private fun rsaKeyPair(): KeyPair =
            KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    }
}
