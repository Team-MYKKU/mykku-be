package com.example.mykku.email.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.config.RecordingEmailSender
import com.example.mykku.email.adapter.input.web.EmailAuthApi.login
import com.example.mykku.email.adapter.input.web.EmailAuthApi.resetPassword
import com.example.mykku.email.adapter.input.web.EmailAuthApi.sendCode
import com.example.mykku.email.adapter.input.web.EmailAuthApi.verifyCode
import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import com.example.mykku.email.domain.VerificationPurpose.SIGNUP
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.redisson.api.RedissonClient
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.crypto.password.PasswordEncoder
import java.time.Duration
import java.util.UUID

@DisplayName(
    "이메일 인증 코드 Redis 키 - email:verification:{요청 email 그대로}:{목적 이름}과 TTL 3분을 쓰고, 이 형식으로 저장된 코드가 통한다 (ARCH-09 기준)"
)
class VerificationCodeKeyFormatControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var redissonClient: RedissonClient

    @Autowired
    private lateinit var recordingEmailSender: RecordingEmailSender

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    private val email = "Key.Format-${UUID.randomUUID().toString().take(8)}@Example.com"

    @BeforeEach
    fun clearVerificationCodes() {
        redissonClient.keys.deleteByPattern("email:verification:*")
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(VerificationPurpose::class)
    @DisplayName("코드 발송 - 요청 email을 가공하지 않은 키에 보낸 코드를 3분 TTL로 저장한다")
    fun `코드 발송은 리터럴 키에 보낸 코드를 3분 TTL로 저장한다`(purpose: VerificationPurpose) {
        if (purpose == PASSWORD_RESET) {
            createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)
        }

        sendCode(email, purpose).then().statusCode(200)

        val sent = recordingEmailSender.sentCodes.last { it.to == email && it.purpose == purpose }
        val bucket = redissonClient.getBucket<String>(literalKey(purpose))
        assertThat(bucket.get()).isEqualTo(sent.code)
        // 하한은 3분보다 짧은 TTL을 잡되 느린 실행에도 흔들리지 않을 만큼 둔다
        assertThat(bucket.remainTimeToLive())
            .isBetween(Duration.ofMinutes(2).toMillis(), Duration.ofMinutes(3).toMillis())
        assertThat(redissonClient.keys.getKeysByPattern("email:verification:*").toList())
            .containsExactly(literalKey(purpose))
    }

    @Test
    fun `리터럴 키에 미리 저장한 회원가입 코드로 인증하면 200이고 키가 지워진다`() {
        seed(SIGNUP)

        verifyCode(email, CODE, SIGNUP).then().statusCode(200)

        assertThat(redissonClient.getBucket<String>(literalKey(SIGNUP)).isExists).isFalse()
    }

    @Test
    fun `리터럴 키에 미리 저장한 재설정 코드로 비밀번호를 재설정하면 200이고 새 비밀번호로 로그인된다`() {
        createAndSaveEmailMember(email, passwordEncoder.encode(OLD_PASSWORD)!!)
        seed(PASSWORD_RESET)

        resetPassword(email, CODE, NEW_PASSWORD).then().statusCode(200)

        assertThat(redissonClient.getBucket<String>(literalKey(PASSWORD_RESET)).isExists).isFalse()
        login(email, NEW_PASSWORD).then().statusCode(200)
    }

    private fun seed(purpose: VerificationPurpose) {
        redissonClient.getBucket<String>(literalKey(purpose)).set(CODE, Duration.ofMinutes(3))
    }

    private fun literalKey(purpose: VerificationPurpose): String =
        "email:verification:$email:" + if (purpose == SIGNUP) "SIGNUP" else "PASSWORD_RESET"

    private companion object {
        const val CODE = "135790"
        const val OLD_PASSWORD = "oldPassword123!"
        const val NEW_PASSWORD = "newPassword123!"
    }
}
